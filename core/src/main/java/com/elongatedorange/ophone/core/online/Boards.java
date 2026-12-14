package com.elongatedorange.ophone.core.online;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.google.gson.JsonPrimitive;
import com.elongatedorange.ophone.core.data.FileStoreIO;
import com.elongatedorange.ophone.core.data.ScoreStore;
import com.elongatedorange.ophone.protocol.C2S;
import com.elongatedorange.ophone.protocol.ErrorCode;
import com.elongatedorange.ophone.protocol.Game;
import com.elongatedorange.ophone.protocol.Limits;
import com.elongatedorange.ophone.protocol.S2C;
import com.elongatedorange.ophone.protocol.S2C.Board;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.BooleanSupplier;
import java.util.function.LongSupplier;
import java.util.function.Supplier;

public final class Boards {
    public enum Load { IDLE, LOADING, READY, FAILED }

    public enum GlobalBoards { UNASKED, LISTED, HIDDEN }

    public record View(Load load, List<S2C.ScoreRow> rows, int myRank, int myBest) {}

    static final long FRESH_MS = 30_000;
    static final long ANSWER_TIMEOUT_MS = 30_000;
    static final long RETRY_MS = 10_000;
    static final long SUBMIT_BACKOFF_MS = 5 * 60_000;
    static final long SUBMIT_RETRY_MS = 60_000;
    static final long VISIBILITY_RETRY_MS = 60_000;
    static final String FILE = "boards.json";

    private static final View NOTHING = new View(Load.IDLE, List.of(), 0, 0);

    private record Key(Game game, Board board) {}

    private static final class Slot {
        View view = NOTHING;
        long at;
        boolean stale;
        int requestId;
        long sentAt;
        long retryAt;
    }

    private final OnlineClient client;
    private final BooleanSupplier allowed;
    private final ScoreStore scores;
    private final Supplier<String> playerName;
    private final LongSupplier nowMillis;
    private final Map<Key, Slot> slots = new HashMap<>();

    private int submitId;
    private long submitSentAt;
    private ScoreStore.Unsent submitting;
    private long submitAfter;

    private Path accountDir;
    private GlobalBoards answer = GlobalBoards.UNASKED;
    private boolean pending;
    private int visibilityId;
    private long visibilitySentAt;
    private boolean visibilitySent;
    private long visibilityAfter;

    Boards(OnlineClient client, BooleanSupplier allowed, ScoreStore scores, Supplier<String> playerName,
           LongSupplier nowMillis) {
        this.client = client;
        this.allowed = allowed;
        this.scores = scores;
        this.playerName = playerName;
        this.nowMillis = nowMillis;
    }

    public View view(Game game, Board board) {
        if (!allowed.getAsBoolean()) {
            return NOTHING;
        }
        Slot s = slots.get(new Key(game, board));
        return s == null ? NOTHING : s.view;
    }

    public void refresh(Game game, Board board) {
        ask(game, board, false);
    }

    public void retry(Game game, Board board) {
        ask(game, board, true);
    }

    private void ask(Game game, Board board, boolean now) {
        if (game == null || board == null || !usable()) {
            return;
        }
        Slot s = slots.computeIfAbsent(new Key(game, board), k -> new Slot());
        if (s.requestId != 0) {
            return;
        }
        long time = nowMillis.getAsLong();
        if (s.view.load() == Load.READY && !s.stale && time - s.at < FRESH_MS) {
            return;
        }
        if (s.view.load() == Load.FAILED && !now && time < s.retryAt) {
            return;
        }
        int id = client.nextId();
        if (!client.send(new C2S.ScoresGet(id, game, board))) {
            return;
        }
        s.requestId = id;
        s.sentAt = time;
        s.view = new View(Load.LOADING, s.view.rows(), s.view.myRank(), s.view.myBest());
    }

    public GlobalBoards listed() {
        return canAnswer() ? answer : GlobalBoards.UNASKED;
    }

    public boolean canAnswer() {
        return accountDir != null && allowed.getAsBoolean();
    }

    public boolean setListed(boolean listed) {
        if (!canAnswer()) {
            return true;
        }
        answer = listed ? GlobalBoards.LISTED : GlobalBoards.HIDDEN;
        pending = true;
        visibilityAfter = 0;
        boolean saved = save();
        sendVisibility();
        return saved;
    }

    public boolean mine(S2C.ScoreRow row) {
        return row != null && row.uuid() != null && client.self().map(row.uuid()::equals).orElse(false);
    }

    public boolean report(Game game, S2C.ScoreRow row, String reason) {
        if (game == null || row == null || row.uuid() == null || reason == null || mine(row) || !usable()) {
            return false;
        }
        String r = reason.strip();
        if (r.isEmpty()) {
            return false;
        }
        if (r.length() > Limits.REPORT_REASON_MAX) {
            r = r.substring(0, Limits.REPORT_REASON_MAX);
        }
        return client.send(new C2S.ReportScore(client.nextId(), row.uuid(), game, row.score(), r));
    }

    void tick() {
        if (!usable()) {
            return;
        }
        expire();
        sendVisibility();
        submitNext();
    }

    private void expire() {
        long now = nowMillis.getAsLong();
        if (submitId != 0 && now - submitSentAt >= ANSWER_TIMEOUT_MS) {
            submitId = 0;
            submitting = null;
            submitAfter = now + SUBMIT_BACKOFF_MS;
        }
        if (visibilityId != 0 && now - visibilitySentAt >= ANSWER_TIMEOUT_MS) {
            visibilityId = 0;
            visibilityAfter = now + VISIBILITY_RETRY_MS;
        }
        for (Slot s : slots.values()) {
            if (s.requestId != 0 && now - s.sentAt >= ANSWER_TIMEOUT_MS) {
                fail(s, now);
            }
        }
    }

    void handle(S2C m) {
        switch (m) {
            case S2C.Scores sc when sc.re() != 0 -> scoresArrived(sc);
            case S2C.Ok ok when ok.re() != 0 -> {
                if (ok.re() == submitId) {
                    submitSettled(true);
                } else if (ok.re() == visibilityId) {
                    visibilityConfirmed();
                }
            }
            case S2C.Error e when e.re() != 0 -> {
                if (e.re() == submitId) {
                    if (e.code() == ErrorCode.BAD_REQUEST) {
                        submitSettled(false);
                    } else {
                        submitId = 0;
                        submitting = null;
                        submitAfter = nowMillis.getAsLong()
                                + (e.code() == ErrorCode.RATE_LIMITED ? SUBMIT_BACKOFF_MS : SUBMIT_RETRY_MS);
                    }
                } else if (e.re() == visibilityId) {
                    visibilityId = 0;
                    visibilityAfter = nowMillis.getAsLong() + VISIBILITY_RETRY_MS;
                } else {
                    boardFailed(e.re());
                }
            }
            default -> { }
        }
    }

    void connectionChanged(OnlineStatus status) {
        if (status == OnlineStatus.ONLINE) {
            visibilityAfter = 0;
            for (Slot s : slots.values()) {
                s.stale = true;
            }
            return;
        }
        submitId = 0;
        submitting = null;
        visibilityId = 0;
        long now = nowMillis.getAsLong();
        for (Slot s : slots.values()) {
            if (s.requestId != 0) {
                fail(s, now);
            }
        }
    }

    void bind(Path accountDirOrNull) {
        slots.clear();
        submitId = 0;
        submitting = null;
        submitAfter = 0;
        visibilityId = 0;
        visibilityAfter = 0;
        accountDir = accountDirOrNull;
        answer = GlobalBoards.UNASKED;
        pending = false;
        if (accountDir != null) {
            load();
        }
    }

    private boolean usable() {
        return allowed.getAsBoolean() && client.status() == OnlineStatus.ONLINE;
    }

    private void submitNext() {
        long now = nowMillis.getAsLong();
        if (submitId != 0 || now < submitAfter) {
            return;
        }
        String name;
        try {
            name = playerName.get();
        } catch (RuntimeException e) {
            return;
        }
        String account = client.selfName().orElse(null);
        if (name == null || account == null || !name.strip().equalsIgnoreCase(account.strip())) {
            return;
        }
        List<ScoreStore.Unsent> waiting = scores.unsent(name);
        if (waiting.isEmpty()) {
            return;
        }
        ScoreStore.Unsent u = waiting.getFirst();
        int id = client.nextId();
        if (client.send(new C2S.ScoreSubmit(id, u.game(), u.score(), u.seconds()))) {
            submitId = id;
            submitSentAt = now;
            submitting = u;
        }
    }

    private void submitSettled(boolean counted) {
        ScoreStore.Unsent u = submitting;
        submitId = 0;
        submitting = null;
        if (u == null) {
            return;
        }
        if (!counted) {
            scores.refused(u);
        } else {
            scores.sent(u);
            for (Map.Entry<Key, Slot> e : slots.entrySet()) {
                if (e.getKey().game() == u.game()) {
                    e.getValue().stale = true;
                }
            }
        }
    }

    private void scoresArrived(S2C.Scores sc) {
        Slot s = sc.game() == null || sc.board() == null ? null : slots.get(new Key(sc.game(), sc.board()));
        if (s == null || s.requestId != sc.re()) {
            return;
        }
        s.requestId = 0;
        s.stale = false;
        s.at = nowMillis.getAsLong();
        s.view = new View(Load.READY, sc.rows() == null ? List.of() : List.copyOf(sc.rows()), sc.myRank(), sc.myBest());
        adopt(sc.listed());
    }

    private void boardFailed(int requestId) {
        for (Slot s : slots.values()) {
            if (s.requestId == requestId) {
                fail(s, nowMillis.getAsLong());
                return;
            }
        }
    }

    private static void fail(Slot s, long now) {
        s.requestId = 0;
        s.retryAt = now + RETRY_MS;
        s.view = new View(Load.FAILED, s.view.rows(), s.view.myRank(), s.view.myBest());
    }

    private void adopt(boolean serverListed) {
        if (accountDir == null || pending || visibilityId != 0) {
            return;
        }
        GlobalBoards theirs = serverListed ? GlobalBoards.LISTED
                : answer == GlobalBoards.LISTED ? GlobalBoards.HIDDEN : answer;
        if (theirs != answer) {
            answer = theirs;
            save();
        }
    }

    private void sendVisibility() {
        if (!pending || visibilityId != 0 || accountDir == null || !usable()) {
            return;
        }
        long now = nowMillis.getAsLong();
        if (now < visibilityAfter) {
            return;
        }
        if (answer == GlobalBoards.UNASKED) {
            pending = false;
            return;
        }
        int id = client.nextId();
        boolean global = answer == GlobalBoards.LISTED;
        if (client.send(new C2S.BoardVisibility(id, global))) {
            visibilityId = id;
            visibilitySentAt = now;
            visibilitySent = global;
        }
    }

    private void visibilityConfirmed() {
        visibilityId = 0;
        if (visibilitySent == (answer == GlobalBoards.LISTED)) {
            pending = false;
            save();
        }
        for (Map.Entry<Key, Slot> e : slots.entrySet()) {
            if (e.getKey().board() == Board.GLOBAL) {
                e.getValue().stale = true;
            }
        }
    }

    private void load() {
        try {
            Path file = accountDir.resolve(FILE);
            if (!Files.exists(file)) {
                return;
            }
            JsonObject o = JsonParser.parseString(Files.readString(file)).getAsJsonObject();
            if (o.get("global") instanceof JsonPrimitive g && g.isString()) {
                for (GlobalBoards v : GlobalBoards.values()) {
                    if (v.name().equals(g.getAsString())) {
                        answer = v;
                    }
                }
            }
            pending = answer != GlobalBoards.UNASKED
                    && o.get("pending") instanceof JsonPrimitive p && p.isBoolean() && p.getAsBoolean();
        } catch (IOException | RuntimeException e) {
            answer = GlobalBoards.UNASKED;
            pending = false;
        }
    }

    private boolean save() {
        JsonObject o = new JsonObject();
        o.addProperty("global", answer.name());
        if (pending) {
            o.addProperty("pending", true);
        }
        try {
            FileStoreIO.writeAtomically(accountDir.resolve(FILE), o.toString().getBytes(StandardCharsets.UTF_8));
            return true;
        } catch (IOException | RuntimeException e) {
            return false;
        }
    }
}
