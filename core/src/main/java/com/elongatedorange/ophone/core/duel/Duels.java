package com.elongatedorange.ophone.core.duel;

import com.elongatedorange.ophone.core.duel.DuelRules.Result;
import com.elongatedorange.ophone.core.duel.DuelStore.Op;
import com.elongatedorange.ophone.core.duel.DuelView.Status;
import com.elongatedorange.ophone.core.online.Messenger;
import com.elongatedorange.ophone.core.os.Notification;
import com.elongatedorange.ophone.core.os.NotificationCenter;
import com.elongatedorange.ophone.protocol.Card;
import com.elongatedorange.ophone.protocol.Cards;
import com.elongatedorange.ophone.protocol.DuelKind;
import com.elongatedorange.ophone.protocol.DuelOp;
import com.elongatedorange.ophone.protocol.Limits;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.function.LongSupplier;
import java.util.function.Predicate;

public final class Duels implements Messenger.DuelSink {
    @FunctionalInterface
    public interface Sender {
        void send(UUID to, Card card, Consumer<Boolean> accepted);
    }

    public static final int OPEN_MAX = 20, FINISHED_MAX = 50;
    public static final int OWED_PER_PEER_MAX = 4;
    static final int OWED_RESEND_MAX = 8;
    static final long QUEUE_TTL = Limits.QUEUE_TTL_DAYS * 24L * 60 * 60 * 1000;
    static final long RESEND_GAP = 5_000;
    public static final long DAY = 24L * 60 * 60 * 1000;
    public static final long INVITE_TTL = 7 * DAY, IDLE_TTL = 14 * DAY, FINISHED_TTL = 30 * DAY;
    public static final String VOID = "void";

    static final String APP_ID = "messages";
    static final String TITLE = "Games";
    static final String UNKNOWN_PLAYER = "Unknown player";
    static final String DAMAGED = "Your games could not be loaded.";
    static final String SAVE_FAILED = "Couldn't save your games. Check disk space.";
    static final String BROKEN = "A saved game could not be read and is void.";
    static final long DECLINE_EVERY = 60_000;
    private static final int HOUSEKEEPING_TICKS = 20;

    private final Sender sender;
    private final Predicate<UUID> friend;
    private final Function<UUID, Optional<String>> nameOf;
    private final NotificationCenter notifications;
    private final LongSupplier nowMillis;
    private final BooleanSupplier allowed;

    private DuelStore store;
    private final Map<String, Game> games = new LinkedHashMap<>();
    private long version;
    private long ticks;
    private String openDuel;
    private UUID openThread;
    private long lastResendAt;
    private boolean saveFailureShown;
    private boolean contactsSeen;
    private final Map<String, Long> declinedAt = new HashMap<>();
    private final Set<String> lostInvites = new HashSet<>();

    private static final class Game {
        final String id;
        final DuelKind kind;
        final UUID peer;
        final int mySide;
        String secret;
        boolean expired;
        long resentAt;
        final List<Op> ops = new ArrayList<>();

        Object state;
        Result result = Result.ONGOING;
        int turn = -1;
        boolean started, declined, voided;
        final boolean[] resigned = new boolean[2];

        boolean inFlight;
        boolean behind;

        Game(String id, DuelKind kind, UUID peer, int mySide, String secret) {
            this.id = id;
            this.kind = kind;
            this.peer = peer;
            this.mySide = mySide;
            this.secret = secret;
        }

        boolean terminated() {
            return declined || voided || resigned[0] || resigned[1];
        }

        long lastAt() {
            return ops.getLast().at();
        }
    }

    public Duels(Sender sender, Predicate<UUID> friend, Function<UUID, Optional<String>> nameOf,
                 NotificationCenter notifications, LongSupplier nowMillis, BooleanSupplier allowed) {
        this.sender = sender;
        this.friend = friend;
        this.nameOf = nameOf;
        this.notifications = notifications;
        this.nowMillis = nowMillis;
        this.allowed = allowed;
    }

    public List<DuelView> forPeer(UUID peer) {
        return all().stream().filter(v -> v.peer().equals(peer)).toList();
    }

    public List<DuelView> all() {
        if (!usable()) return List.of();
        return games.values().stream().map(this::view).sorted(Comparator.comparingLong(DuelView::lastAt)).toList();
    }

    public Optional<DuelView> get(String duelId) {
        Game g = usable() && duelId != null ? games.get(duelId) : null;
        return g == null ? Optional.empty() : Optional.of(view(g));
    }

    public boolean canInvite(UUID peer, DuelKind kind) {
        return usable() && peer != null && kind != null && DuelKinds.rules(kind) != null && friend.test(peer)
                && !hasOpen(peer, kind) && openCount() < OPEN_MAX;
    }

    public long version() {
        return version;
    }

    public void setOpenDuel(String duelIdOrNull) {
        openDuel = duelIdOrNull;
    }

    public void setOpenThread(UUID peerOrNull) {
        openThread = peerOrNull;
    }

    public Optional<String> invite(UUID peer, DuelKind kind, String inviteData, String secretOrNull) {
        String data = setup(kind, inviteData);
        if (!canInvite(peer, kind) || !fits(data) || !secretFits(secretOrNull)) return Optional.empty();
        Game g = new Game(UUID.randomUUID().toString().replace("-", ""), kind, peer, 0, secretOrNull);
        if (!legal(g, 0, DuelOp.INVITE, data)) return Optional.empty();
        games.put(g.id, g);
        if (!append(g, 0, DuelOp.INVITE, data, false)) {
            games.remove(g.id);
            return Optional.empty();
        }
        pump(g);
        return Optional.of(g.id);
    }

    public boolean accept(String duelId, String acceptData, String secretOrNull) {
        Game g = mine(duelId);
        String data = setup(g == null ? null : g.kind, acceptData);
        if (g == null || status(g) != Status.INVITED_BY_PEER || !fits(data) || !secretFits(secretOrNull)
                || !legal(g, 1, DuelOp.ACCEPT, data)) {
            return false;
        }
        String before = g.secret;
        g.secret = secretOrNull;
        if (!append(g, 1, DuelOp.ACCEPT, data, false)) {
            g.secret = before;
            return false;
        }
        reveal(g);
        pump(g);
        return true;
    }

    public void decline(String duelId) {
        Game g = mine(duelId);
        if (g == null || (status(g) != Status.INVITED_BY_PEER && status(g) != Status.INVITED_BY_ME)) return;
        if (append(g, g.mySide, DuelOp.DECLINE, "", false)) pump(g);
    }

    public boolean move(String duelId, String uiMove) {
        Game g = mine(duelId);
        if (g == null || uiMove == null || status(g) != Status.ACTIVE || g.turn != g.mySide) return false;
        String data;
        try {
            data = rules(g.kind).compose(g.state, g.mySide, g.secret, uiMove);
        } catch (RuntimeException e) {
            return false;
        }
        if (data == null || !fits(data) || !legal(g, g.mySide, DuelOp.MOVE, data)
                || !append(g, g.mySide, DuelOp.MOVE, data, false)) {
            return false;
        }
        reveal(g);
        pump(g);
        return true;
    }

    public void resign(String duelId) {
        Game g = mine(duelId);
        if (g == null) return;
        if (status(g) != Status.ACTIVE) {
            decline(duelId);
        } else if (append(g, g.mySide, DuelOp.RESIGN, "", false)) {
            pump(g);
        }
    }

    public void forgetFinished(UUID peer) {
        if (!usable() || peer == null) return;
        if (games.values().removeIf(g -> g.peer.equals(peer) && !open(g) && !g.inFlight && !owes(g))) {
            version++;
            save();
        }
    }

    public void retry(String duelId) {
        Game g = mine(duelId);
        if (g == null) return;
        reveal(g);
        pump(g);
    }

    public void bind(Path accountDirOrNull) {
        games.clear();
        openDuel = null;
        openThread = null;
        lastResendAt = 0;
        saveFailureShown = false;
        contactsSeen = false;
        declinedAt.clear();
        lostInvites.clear();
        store = accountDirOrNull == null ? null : new DuelStore(accountDirOrNull);
        version++;
        if (store == null) return;
        DuelStore.Loaded loaded = store.load();
        if (loaded.damaged()) {
            notifications.post(new Notification(APP_ID, TITLE, DAMAGED, nowMillis.getAsLong()));
        }
        boolean broken = false;
        for (DuelStore.Saved s : loaded.games()) {
            Game g = new Game(s.id(), s.kind(), s.peer(), s.mySide(), s.secret());
            g.expired = s.expired();
            g.resentAt = s.resentAt();
            g.ops.addAll(s.ops());
            if (games.containsKey(g.id) || DuelKinds.rules(g.kind) == null) continue;
            if (played(g) < g.ops.size()) {
                if (!salvage(g)) continue;
                broken = true;
            }
            games.put(g.id, g);
        }
        if (broken) {
            save();
            notifications.post(new Notification(APP_ID, TITLE, BROKEN, nowMillis.getAsLong()));
        }
        housekeeping();
        for (Game g : List.copyOf(games.values())) reveal(g);
    }

    public void tick() {
        if (++ticks % HOUSEKEEPING_TICKS == 0 && store != null) housekeeping();
    }

    public void friendsChanged() {
        if (store == null) return;
        contactsSeen = true;
        boolean changed = false;
        for (Game g : games.values()) {
            if (open(g) && !friend.test(g.peer)) {
                g.expired = true;
                changed = true;
            }
        }
        if (changed) {
            version++;
            save();
        }
        if (!allowed.getAsBoolean()) return;
        List<Game> all = new ArrayList<>(games.values());
        all.sort(Comparator.comparingLong(Game::lastAt).reversed());
        int finished = 0;
        for (Game g : all) {
            if (open(g)) {
                reveal(g);
                pump(g);
            } else if (!g.inFlight && owes(g) && finished < OWED_RESEND_MAX) {
                finished++;
                pump(g);
            }
        }
    }

    @Override
    public boolean receive(UUID from, long at, Card.Duel card) {
        try {
            return received(from, card);
        } catch (RuntimeException e) {
            return true;
        }
    }

    private boolean received(UUID from, Card.Duel card) {
        if (!usable()) return false;
        if (from == null || card == null || card.duelId() == null || card.kind() == null || card.op() == null
                || !friend.test(from)) {
            return true;
        }
        String data = card.data() == null ? "" : card.data();
        if (!fits(data) || card.seq() < 0 || card.seq() > Limits.DUEL_SEQ_MAX) return true;
        Game g = games.get(card.duelId());
        if (g == null) {
            if (card.op() != DuelOp.INVITE || card.seq() != 0) {
                return !lostInvites.contains(card.duelId());
            }
            return invited(from, card, data);
        }
        if (!g.peer.equals(from)) return true;
        int peer = 1 - g.mySide;
        int next = g.ops.size();
        Status before = status(g);
        boolean isVoid = card.op() == DuelOp.RESIGN && VOID.equals(data);
        if (!open(before)) g.behind = false;
        if (g.behind && !isVoid && card.seq() > next) return false;
        if (isVoid) {
            boolean mineEnded = !g.expired && !g.voided && !g.resigned[peer]
                    && (g.resigned[g.mySide] || (g.declined && g.ops.getLast().side() == g.mySide));
            if (!open(before) && !mineEnded) return true;
            return taken(g, peer, DuelOp.RESIGN, VOID, before);
        }
        if (!open(before)) {
            boolean repeat = card.seq() < next && g.ops.get(card.seq()).side() == peer
                    && g.ops.get(card.seq()).op() == card.op() && g.ops.get(card.seq()).data().equals(data);
            if (g.expired && !g.voided && !repeat) {
                if (!append(g, g.mySide, DuelOp.RESIGN, VOID, false)) return false;
                pump(g);
                return true;
            }
            if (card.op() == DuelOp.RESIGN && !g.expired && g.resigned[g.mySide]
                    && legal(g, peer, DuelOp.RESIGN, data)) {
                return taken(g, peer, DuelOp.RESIGN, data, before);
            }
            if (card.op() == DuelOp.REVEAL && card.seq() == next && card.kind() == g.kind && !g.expired
                    && !g.terminated() && legal(g, peer, DuelOp.REVEAL, data)) {
                return taken(g, peer, DuelOp.REVEAL, data, before);
            }
            return true;
        }
        if (card.kind() != g.kind) return fellOutOfStep(g, before);
        if (card.seq() < next) {
            Op held = g.ops.get(card.seq());
            if (held.side() == peer && held.op() == card.op() && held.data().equals(data)) return true;
            if (card.op() == DuelOp.RESIGN && legal(g, peer, DuelOp.RESIGN, data)) {
                return taken(g, peer, DuelOp.RESIGN, data, before);
            }
            return fellOutOfStep(g, before);
        }
        if (card.seq() > next || card.op() == DuelOp.INVITE || !legal(g, peer, card.op(), data)) {
            return fellOutOfStep(g, before);
        }
        return taken(g, peer, card.op(), data, before);
    }

    private boolean invited(UUID from, Card.Duel card, String data) {
        Game g = new Game(card.duelId(), card.kind(), from, 1, null);
        if (DuelKinds.rules(card.kind()) == null) return true;
        if (!legal(g, 0, DuelOp.INVITE, data) || hasOpen(from, card.kind()) || openCount() >= OPEN_MAX) {
            long now = nowMillis.getAsLong();
            String key = from + "/" + card.kind();
            Long last = declinedAt.get(key);
            if (last == null || now < last || now - last >= DECLINE_EVERY) {
                if (declinedAt.size() >= 256) declinedAt.clear();
                declinedAt.put(key, now);
                sender.send(from, new Card.Duel(card.duelId(), card.kind(), DuelOp.DECLINE, 1, ""), null);
            }
            return true;
        }
        games.put(g.id, g);
        if (!append(g, 0, DuelOp.INVITE, data, true)) {
            games.remove(g.id);
            if (lostInvites.size() >= 64) lostInvites.clear();
            lostInvites.add(g.id);
            return false;
        }
        lostInvites.remove(g.id);
        notify(g, name(g) + " invited you to " + DuelKinds.title(g.kind));
        return true;
    }

    private boolean taken(Game g, int peer, DuelOp op, String data, Status before) {
        if (!append(g, peer, op, data, true)) {
            g.behind = true;
            return false;
        }
        g.behind = false;
        if (op == DuelOp.ACCEPT || op == DuelOp.MOVE || op == DuelOp.REVEAL) reveal(g);
        pump(g);
        Status now = status(g);
        String title = DuelKinds.title(g.kind);
        if (now == Status.ACTIVE) {
            if (view(g).myTurn()) notify(g, "Your move in " + title + " with " + name(g));
        } else if (now != before) {
            notify(g, switch (now) {
                case WON -> "You won " + title + " against " + name(g);
                case LOST -> "You lost " + title + " against " + name(g);
                case DRAW -> title + " with " + name(g) + " ended in a draw";
                case DECLINED -> g.mySide == 0 ? name(g) + " declined " + title
                        : name(g) + " took back the invitation to " + title;
                default -> title + " with " + name(g) + " is void";
            });
        }
        return true;
    }

    private boolean fellOutOfStep(Game g, Status before) {
        if (!append(g, g.mySide, DuelOp.RESIGN, VOID, false)) return false;
        pump(g);
        if (before != Status.VOID) notify(g, DuelKinds.title(g.kind) + " with " + name(g) + " is void");
        return true;
    }

    @SuppressWarnings("unchecked")
    private static DuelRules<Object> rules(DuelKind kind) {
        return (DuelRules<Object>) DuelKinds.rules(kind);
    }

    private static boolean legal(Game g, int side, DuelOp op, String data) {
        return next(g, g.ops.size(), side, op, data, false);
    }

    private static boolean next(Game g, int n, int side, DuelOp op, String data, boolean apply) {
        DuelRules<Object> rules = rules(g.kind);
        if (rules == null || data == null || (side != 0 && side != 1)) return false;
        try {
            switch (op) {
                case INVITE -> {
                    return n == 0 && side == 0 && rules.setupOk(data);
                }
                case ACCEPT -> {
                    if (n != 1 || side != 1 || g.terminated() || !rules.setupOk(data)) return false;
                    Object first = rules.start(g.ops.getFirst().data(), data);
                    if (first == null) return false;
                    if (apply) {
                        g.started = true;
                        position(g, rules, first);
                    }
                    return true;
                }
                case DECLINE -> {
                    if (n != 1 || g.terminated()) return false;
                    if (apply) g.declined = true;
                    return true;
                }
                case RESIGN -> {
                    if (n == 0 || g.voided) return false;
                    boolean isVoid = VOID.equals(data);
                    if (!isVoid && (!data.isEmpty() || g.declined || g.resigned[side] || !g.started
                            || (!g.resigned[1 - side] && (over(g) || n >= Limits.DUEL_SEQ_MAX)))) {
                        return false;
                    }
                    if (apply) {
                        if (isVoid) g.voided = true;
                        else g.resigned[side] = true;
                    }
                    return true;
                }
                case MOVE, REVEAL -> {
                    if (!g.started || g.terminated() || n >= Limits.DUEL_SEQ_MAX) return false;
                    if (op == DuelOp.MOVE && (over(g) || g.turn != side)) return false;
                    Optional<Object> after = rules.apply(g.state, side, op, data);
                    if (after == null || after.isEmpty()) return false;
                    if (apply) position(g, rules, after.get());
                    return true;
                }
                default -> {
                    return false;
                }
            }
        } catch (RuntimeException e) {
            return false;
        }
    }

    private static boolean over(Game g) {
        return g.started && g.result != Result.ONGOING;
    }

    private static void position(Game g, DuelRules<Object> rules, Object state) {
        g.state = state;
        try {
            Result result = rules.result(state);
            g.result = result == null ? Result.VOID : result;
            g.turn = g.result == Result.ONGOING ? rules.turn(state) : -1;
        } catch (RuntimeException e) {
            g.result = Result.VOID;
            g.turn = -1;
        }
    }

    private static boolean play(Game g) {
        return played(g) == g.ops.size();
    }

    private boolean salvage(Game g) {
        int good = played(g);
        if (good == 0) return false;
        while (g.ops.size() > good) g.ops.removeLast();
        play(g);
        if (open(g) && next(g, g.ops.size(), g.mySide, DuelOp.RESIGN, VOID, true)) {
            g.ops.add(new Op(g.mySide, DuelOp.RESIGN, VOID, nowMillis.getAsLong(), false));
        }
        return true;
    }

    private static int played(Game g) {
        g.state = null;
        g.result = Result.ONGOING;
        g.turn = -1;
        g.started = false;
        g.declined = false;
        g.voided = false;
        g.resigned[0] = false;
        g.resigned[1] = false;
        for (int i = 0; i < g.ops.size(); i++) {
            Op op = g.ops.get(i);
            if (!next(g, i, op.side(), op.op(), op.data(), true)) return i;
        }
        return g.ops.size();
    }

    private boolean append(Game g, int side, DuelOp op, String data, boolean sent) {
        if (!sent && !sendable(g, op, g.ops.size(), data)) return false;
        if (!next(g, g.ops.size(), side, op, data, true)) return false;
        g.ops.add(new Op(side, op, data, nowMillis.getAsLong(), sent));
        if (save()) {
            version++;
            return true;
        }
        g.ops.removeLast();
        play(g);
        if (!saveFailureShown) {
            saveFailureShown = true;
            notifications.post(new Notification(APP_ID, TITLE, SAVE_FAILED, nowMillis.getAsLong()));
        }
        return false;
    }

    private boolean reveal(Game g) {
        if (!g.started || g.terminated() || g.expired) return false;
        Optional<String> owed;
        try {
            owed = rules(g.kind).reveal(g.state, g.mySide, g.secret);
        } catch (RuntimeException e) {
            return false;
        }
        if (owed == null || owed.isEmpty() || !fits(owed.get())
                || !legal(g, g.mySide, DuelOp.REVEAL, owed.get())) {
            return false;
        }
        return append(g, g.mySide, DuelOp.REVEAL, owed.get(), false);
    }

    private void pump(Game g) {
        if (g.inFlight || (g.expired && !g.voided) || games.get(g.id) != g) return;
        for (int i = 0; i < g.ops.size() && i <= Limits.DUEL_SEQ_MAX; i++) {
            Op op = g.ops.get(i);
            if (op.side() != g.mySide || op.sent()) continue;
            int seq = i;
            g.inFlight = true;
            version++;
            sender.send(g.peer, new Card.Duel(g.id, g.kind, op.op(), seq, op.data()), ok -> {
                g.inFlight = false;
                version++;
                if (games.get(g.id) != g || !Boolean.TRUE.equals(ok)) return;
                g.ops.set(seq, g.ops.get(seq).asSent());
                save();
                pump(g);
            });
            return;
        }
    }

    private boolean usable() {
        return store != null && allowed.getAsBoolean();
    }

    private Game mine(String duelId) {
        return usable() && duelId != null ? games.get(duelId) : null;
    }

    private static boolean fits(String data) {
        return data.length() <= Limits.DUEL_DATA_MAX;
    }

    private static String setup(DuelKind kind, String given) {
        if (given != null && !given.isEmpty()) return given;
        DuelRules<Object> rules = kind == null ? null : rules(kind);
        if (rules == null) return "";
        try {
            String fixed = rules.fixedSetup();
            return fixed == null ? "" : fixed;
        } catch (RuntimeException e) {
            return "";
        }
    }

    private static boolean sendable(Game g, DuelOp op, int seq, String data) {
        try {
            return seq <= Limits.DUEL_SEQ_MAX
                    && Cards.encode(new Card.Duel(g.id, g.kind, op, seq, data)).length() <= Limits.CARD_MAX;
        } catch (RuntimeException e) {
            return false;
        }
    }

    private boolean owes(Game g) {
        if (g.expired && !g.voided) return false;
        if (g.ops.stream().allMatch(op -> op.side() != g.mySide || op.sent())) return false;
        return !contactsSeen || friend.test(g.peer);
    }

    private static boolean secretFits(String secret) {
        return secret == null || secret.length() <= DuelStore.SECRET_MAX;
    }

    private static boolean open(Status s) {
        return s == Status.INVITED_BY_ME || s == Status.INVITED_BY_PEER || s == Status.ACTIVE;
    }

    private static boolean open(Game g) {
        return open(status(g));
    }

    private boolean hasOpen(UUID peer, DuelKind kind) {
        return games.values().stream().anyMatch(g -> g.kind == kind && g.peer.equals(peer) && open(g));
    }

    private long openCount() {
        return games.values().stream().filter(Duels::open).count();
    }

    private static Status status(Game g) {
        if (g.expired) return Status.EXPIRED;
        if (g.voided) return Status.VOID;
        if (g.declined) return Status.DECLINED;
        if (g.resigned[0] && g.resigned[1]) return Status.DRAW;
        if (g.resigned[g.mySide]) return Status.LOST;
        if (g.resigned[1 - g.mySide]) return Status.WON;
        if (!g.started) return g.mySide == 0 ? Status.INVITED_BY_ME : Status.INVITED_BY_PEER;
        return switch (g.result) {
            case ONGOING -> g.ops.size() >= Limits.DUEL_SEQ_MAX ? Status.DRAW : Status.ACTIVE;
            case WON_0 -> g.mySide == 0 ? Status.WON : Status.LOST;
            case WON_1 -> g.mySide == 1 ? Status.WON : Status.LOST;
            case DRAW -> Status.DRAW;
            case VOID -> Status.VOID;
        };
    }

    private DuelView view(Game g) {
        Status status = status(g);
        boolean myTurn = status == Status.ACTIVE && g.turn == g.mySide;
        boolean unsent = !g.inFlight && owes(g);
        return new DuelView(g.id, g.kind, g.peer, g.mySide, status, g.state, myTurn, g.lastAt(), unsent,
                Optional.ofNullable(g.secret));
    }

    private String name(Game g) {
        return nameOf.apply(g.peer).filter(n -> !n.isBlank()).orElse(UNKNOWN_PLAYER);
    }

    private void notify(Game g, String body) {
        if (g.id.equals(openDuel) || g.peer.equals(openThread)) return;
        notifications.post(new Notification(APP_ID, name(g), body, nowMillis.getAsLong(), Notification.thread(g.peer)));
    }

    private boolean save() {
        if (store == null) return false;
        List<DuelStore.Saved> out = new ArrayList<>();
        for (Game g : games.values()) {
            out.add(new DuelStore.Saved(g.id, g.kind, g.peer, g.mySide, g.secret, g.expired, List.copyOf(g.ops),
                    g.resentAt));
        }
        return store.save(out);
    }

    private void housekeeping() {
        long now = nowMillis.getAsLong();
        boolean changed = false;
        List<Game> finished = new ArrayList<>();
        for (Game g : games.values()) {
            Status s = status(g);
            if (open(s) && now - g.lastAt() > (s == Status.ACTIVE ? IDLE_TTL : INVITE_TTL)) {
                g.expired = true;
                changed = true;
            }
            if (!open(g)) finished.add(g);
        }
        finished.sort(Comparator.comparingLong(Game::lastAt));
        Set<Game> kept = new HashSet<>();
        Map<UUID, Integer> owedWith = new HashMap<>();
        for (int i = finished.size() - 1; i >= 0; i--) {
            Game g = finished.get(i);
            if (!owes(g)) continue;
            if (owedWith.merge(g.peer, 1, Integer::sum) <= OWED_PER_PEER_MAX) {
                kept.add(g);
            } else if (!g.inFlight && owesOnlyVoid(g)) {
                games.remove(g.id);
                finished.remove(i);
                changed = true;
            }
        }
        int extra = finished.size() - FINISHED_MAX;
        for (Game g : finished) {
            if (g.inFlight || kept.contains(g)) continue;
            if (extra > 0 || now - g.lastAt() > FINISHED_TTL) {
                games.remove(g.id);
                extra--;
                changed = true;
            }
        }
        for (Game g : finished) {
            if (extra <= 0) break;
            if (g.inFlight || !kept.contains(g)) continue;
            games.remove(g.id);
            extra--;
            changed = true;
        }
        if (changed) {
            version++;
            save();
        }
        if (!usable()) return;
        for (Game g : List.copyOf(games.values())) {
            if (reveal(g)) pump(g);
        }
        resendWaiting(now);
    }

    private static boolean owesOnlyVoid(Game g) {
        return g.ops.stream().filter(op -> op.side() == g.mySide && !op.sent())
                .allMatch(op -> op.op() == DuelOp.RESIGN && VOID.equals(op.data()));
    }

    private void resendWaiting(long now) {
        if (!contactsSeen || (lastResendAt != 0 && now >= lastResendAt && now - lastResendAt < RESEND_GAP)) return;
        for (Game g : games.values()) {
            Op last = g.ops.getLast();
            if (!open(g) || g.expired || g.inFlight || last.side() != g.mySide || now - last.at() <= QUEUE_TTL
                    || now - last.at() > (g.started ? IDLE_TTL : INVITE_TTL)
                    || g.resentAt >= last.at() || !friend.test(g.peer)
                    || g.ops.stream().anyMatch(op -> op.side() == g.mySide && !op.sent())) {
                continue;
            }
            List<Op> before = List.copyOf(g.ops);
            long resentBefore = g.resentAt;
            for (int i = g.ops.size() - 1; i >= 0 && g.ops.get(i).side() == g.mySide; i--) {
                Op op = g.ops.get(i);
                g.ops.set(i, new Op(op.side(), op.op(), op.data(), op.at(), false));
            }
            g.resentAt = now;
            if (!save()) {
                g.ops.clear();
                g.ops.addAll(before);
                g.resentAt = resentBefore;
                return;
            }
            lastResendAt = now;
            version++;
            pump(g);
            return;
        }
    }
}
