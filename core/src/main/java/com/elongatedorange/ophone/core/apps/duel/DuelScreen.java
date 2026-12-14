package com.elongatedorange.ophone.core.apps.duel;

import com.elongatedorange.ophone.core.apps.maps.MapText;
import com.elongatedorange.ophone.core.duel.DuelKinds;
import com.elongatedorange.ophone.core.duel.DuelView;
import com.elongatedorange.ophone.core.duel.Duels;
import com.elongatedorange.ophone.core.ui.Align;
import com.elongatedorange.ophone.core.ui.Canvas;
import com.elongatedorange.ophone.core.ui.FontWeight;
import com.elongatedorange.ophone.core.ui.Theme;
import com.elongatedorange.ophone.protocol.DuelKind;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public final class DuelScreen {
    public static final float BOARD_X = 12, BOARD_Y = 146, BOARD_W = Theme.SCREEN_W - 2 * BOARD_X, BOARD_H = 470;

    public static final String RESIGN = "Resign", RESIGN_CONFIRM = "Tap again to resign", ACCEPT = "Accept",
            DECLINE = "Decline", CANCEL_INVITATION = "Cancel invitation", RETRY = "Retry";
    public static final String NOT_SENT = "Not sent.";
    public static final String COULD_NOT_START = "Couldn't start the game. Try again.";
    public static final String SET_UP = "Set up your side";
    public static final String MOVE_FAILED = "Couldn't make that move.";
    public static final String CANT_SHOW = "Can't show this game";

    private static final float PAD = 16, BACK_Y = 54, BACK_SIZE = 17, TITLE_Y = 88, TITLE_SIZE = 20, NAME_Y = 116,
            NAME_SIZE = 15;
    private static final float STATUS_Y = BOARD_Y + BOARD_H + 10, STATUS_SIZE = 17;
    private static final float BUTTON_Y = STATUS_Y + 32, BUTTON_H = 46, BUTTON_GAP = 8, BUTTON_SIZE = 17;

    public interface Host {
        Duels duels();

        String name(UUID peer);

        default void couldNotStart() { }
    }

    private final Host host;
    private final DuelBoard board;
    private final UUID peer;
    private final DuelKind kind;
    private String duelId;
    private DuelSetup setup;
    private boolean failed;
    private boolean moveFailed;
    private boolean startFailed;
    private boolean resignArmed;
    private boolean closed;
    private List<String> buttons = List.of();

    DuelScreen(Host host, DuelBoard board, UUID peer, DuelKind kind, String duelId, DuelSetup setup) {
        this.host = host;
        this.board = board;
        this.peer = peer;
        this.kind = kind;
        this.duelId = duelId;
        this.setup = setup;
    }

    public static DuelScreen play(Host host, String duelId) {
        DuelView v = host.duels().get(duelId).orElse(null);
        DuelBoard board = v == null ? null : boardOf(v.kind());
        return board == null ? null : new DuelScreen(host, board, v.peer(), v.kind(), duelId, null);
    }

    public static DuelScreen invite(Host host, UUID peer, DuelKind kind) {
        DuelBoard board = boardOf(kind);
        if (board == null) return null;
        return invite(host, board, peer, kind);
    }

    static DuelScreen invite(Host host, DuelBoard board, UUID peer, DuelKind kind) {
        DuelSetup setup;
        try {
            setup = board.setup();
        } catch (RuntimeException e) {
            host.couldNotStart();
            return null;
        }
        if (setup == null) {
            if (host.duels().invite(peer, kind, "", null).isEmpty()) host.couldNotStart();
            return null;
        }
        return new DuelScreen(host, board, peer, kind, null, setup);
    }

    public static DuelScreen accept(Host host, String duelId) {
        DuelView v = host.duels().get(duelId).orElse(null);
        DuelBoard board = v == null ? null : boardOf(v.kind());
        if (board == null || v.status() != DuelView.Status.INVITED_BY_PEER) return null;
        return accept(host, board, v);
    }

    static DuelScreen accept(Host host, DuelBoard board, DuelView v) {
        DuelSetup setup;
        try {
            setup = board.setup();
        } catch (RuntimeException e) {
            host.couldNotStart();
            return null;
        }
        if (setup == null) {
            if (!host.duels().accept(v.duelId(), "", null)) host.couldNotStart();
            return null;
        }
        return new DuelScreen(host, board, v.peer(), v.kind(), v.duelId(), setup);
    }

    public String duelId() {
        return duelId;
    }

    public boolean closed() {
        return closed || (duelId != null && host.duels().get(duelId).isEmpty());
    }

    public boolean settingUp() {
        return setup != null;
    }

    public DuelBoard board() {
        return board;
    }

    private DuelView view() {
        return duelId == null ? null : host.duels().get(duelId).orElse(null);
    }

    private static DuelBoard boardOf(DuelKind kind) {
        try {
            return DuelKinds.board(kind);
        } catch (RuntimeException e) {
            return null;
        }
    }

    private void dropStaleSetup() {
        if (setup == null || duelId == null) return;
        DuelView v = view();
        if (v == null || v.status() != DuelView.Status.INVITED_BY_PEER) setup = null;
    }

    private void settle() {
        dropStaleSetup();
        if (setup == null) return;
        Optional<String> data;
        String secret;
        try {
            data = setup.data();
            if (failed || data == null || data.isEmpty()) return;
            Optional<String> kept = setup.secret();
            secret = kept == null ? null : kept.orElse(null);
        } catch (RuntimeException e) {
            failed = true;
            return;
        }
        if (duelId == null) {
            Optional<String> made = host.duels().invite(peer, kind, data.get(), secret);
            if (made.isPresent()) {
                duelId = made.get();
                setup = null;
            } else {
                failed = true;
            }
        } else if (host.duels().accept(duelId, data.get(), secret)) {
            setup = null;
        } else {
            failed = true;
        }
    }

    public void draw(Canvas c) {
        dropStaleSetup();
        c.fillRect(0, 0, Theme.SCREEN_W, Theme.SCREEN_H, Theme.BG);
        c.text("‹ Back", PAD, BACK_Y, BACK_SIZE, FontWeight.REGULAR, Theme.ACCENT, Align.LEFT);
        c.text(DuelKinds.title(kind), Theme.SCREEN_W / 2f, TITLE_Y, TITLE_SIZE, FontWeight.SEMIBOLD, Theme.TEXT,
                Align.CENTER);
        String name = host.name(peer);
        c.text(MapText.ellipsize(c, setup != null ? SET_UP + " · " + name : name, NAME_SIZE, FontWeight.REGULAR,
                Theme.SCREEN_W - 2 * PAD), Theme.SCREEN_W / 2f, NAME_Y, NAME_SIZE, FontWeight.REGULAR, Theme.TEXT_DIM,
                Align.CENTER);
        buttons = List.of();
        if (setup != null) {
            try {
                setup.draw(c);
            } catch (RuntimeException e) {
                cantShow(c);
            }
            if (failed) status(c, COULD_NOT_START, Theme.DANGER);
            return;
        }
        DuelView v = view();
        if (v == null) return;
        try {
            board.draw(c, v, BOARD_X, BOARD_Y, BOARD_W, BOARD_H);
        } catch (RuntimeException e) {
            cantShow(c);
        }
        if (v.unsent()) {
            status(c, NOT_SENT, Theme.DANGER);
        } else if (moveFailed) {
            status(c, MOVE_FAILED, Theme.DANGER);
        } else if (startFailed) {
            status(c, COULD_NOT_START, Theme.DANGER);
        } else {
            status(c, DuelBubble.status(v, name), DuelBubble.statusColour(v));
        }
        buttons = buttons(v);
        for (int i = 0; i < buttons.size(); i++) {
            float[] box = box(i, buttons.size());
            String label = buttons.get(i);
            boolean danger = label.equals(RESIGN) || label.equals(RESIGN_CONFIRM) || label.equals(DECLINE)
                    || label.equals(CANCEL_INVITATION);
            c.fillRoundRect(box[0], box[1], box[2], box[3], 12, Theme.SURFACE);
            c.text(label, box[0] + box[2] / 2, box[1] + (box[3] - BUTTON_SIZE) / 2, BUTTON_SIZE, FontWeight.SEMIBOLD,
                    danger ? Theme.DANGER : Theme.ACCENT, Align.CENTER);
        }
    }

    private static void cantShow(Canvas c) {
        c.fillRoundRect(BOARD_X, BOARD_Y + (BOARD_H - BOARD_W) / 2, BOARD_W, BOARD_W, 24, Theme.SURFACE);
        c.text(CANT_SHOW, Theme.SCREEN_W / 2f, BOARD_Y + (BOARD_H - STATUS_SIZE) / 2, STATUS_SIZE, FontWeight.REGULAR,
                Theme.TEXT_DIM, Align.CENTER);
    }

    private static void status(Canvas c, String line, int colour) {
        c.text(MapText.ellipsize(c, line, STATUS_SIZE, FontWeight.SEMIBOLD, Theme.SCREEN_W - 2 * PAD),
                Theme.SCREEN_W / 2f, STATUS_Y, STATUS_SIZE, FontWeight.SEMIBOLD, colour, Align.CENTER);
    }

    private List<String> buttons(DuelView v) {
        List<String> out = new ArrayList<>();
        if (v.unsent()) out.add(RETRY);
        switch (v.status()) {
            case INVITED_BY_PEER -> {
                out.add(ACCEPT);
                out.add(DECLINE);
            }
            case INVITED_BY_ME -> out.add(CANCEL_INVITATION);
            case ACTIVE -> out.add(resignArmed ? RESIGN_CONFIRM : RESIGN);
            default -> { }
        }
        return out;
    }

    private static float[] box(int i, int n) {
        float w = (BOARD_W - (n - 1) * BUTTON_GAP) / n;
        return new float[] {BOARD_X + i * (w + BUTTON_GAP), BUTTON_Y, w, BUTTON_H};
    }

    public float[] buttonCentre(String label) {
        int i = buttons.indexOf(label);
        if (i < 0) return null;
        float[] box = box(i, buttons.size());
        return new float[] {box[0] + box[2] / 2, box[1] + box[3] / 2};
    }

    public boolean onTap(float x, float y) {
        moveFailed = false;
        startFailed = false;
        dropStaleSetup();
        if (setup != null) {
            failed = false;
            boolean taken;
            try {
                taken = setup.onTap(x, y);
            } catch (RuntimeException e) {
                failed = true;
                return true;
            }
            settle();
            return taken;
        }
        DuelView v = view();
        if (v == null) return false;
        Duels duels = host.duels();
        List<String> now = buttons(v);
        for (int i = 0; i < buttons.size(); i++) {
            float[] box = box(i, buttons.size());
            if (x < box[0] || x >= box[0] + box[2] || y < box[1] || y >= box[1] + box[3]) continue;
            String label = buttons.get(i);
            if (!now.contains(label)) return true;
            boolean arming = label.equals(RESIGN);
            resignArmed = arming;
            switch (label) {
                case RETRY -> duels.retry(v.duelId());
                case ACCEPT -> {
                    try {
                        DuelSetup wanted = board.setup();
                        if (wanted == null) startFailed = !duels.accept(v.duelId(), "", null);
                        else setup = wanted;
                    } catch (RuntimeException e) {
                        startFailed = true;
                    }
                }
                case DECLINE, CANCEL_INVITATION -> duels.decline(v.duelId());
                case RESIGN_CONFIRM -> duels.resign(v.duelId());
                default -> { }
            }
            return true;
        }
        resignArmed = false;
        if (x < BOARD_X || x >= BOARD_X + BOARD_W || y < BOARD_Y || y >= BOARD_Y + BOARD_H) return false;
        String move;
        try {
            move = board.onTap(v, x, y);
        } catch (RuntimeException e) {
            return true;
        }
        if (move != null && v.myTurn()) moveFailed = !duels.move(v.duelId(), move);
        return true;
    }

    public boolean abandonSetup() {
        if (setup == null) return false;
        setup = null;
        failed = false;
        if (duelId == null) closed = true;
        return true;
    }
}
