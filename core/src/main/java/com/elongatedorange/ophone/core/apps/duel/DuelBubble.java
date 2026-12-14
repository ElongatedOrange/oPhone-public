package com.elongatedorange.ophone.core.apps.duel;

import com.elongatedorange.ophone.core.apps.MessagesApp;
import com.elongatedorange.ophone.core.apps.maps.MapText;
import com.elongatedorange.ophone.core.duel.DuelKinds;
import com.elongatedorange.ophone.core.duel.DuelView;
import com.elongatedorange.ophone.core.ui.Align;
import com.elongatedorange.ophone.core.ui.Canvas;
import com.elongatedorange.ophone.core.ui.FontWeight;
import com.elongatedorange.ophone.core.ui.Theme;
import java.util.List;

public final class DuelBubble {
    public static final float W = 244;
    public static final String ACCEPT = "Accept", DECLINE = "Decline", RETRY = "Retry";
    public static final String NOT_SENT = "Not sent";

    private static final float PAD = 12, MINI = 72, RADIUS = 16, INNER = W - 2 * PAD;
    private static final float TEXT_W = INNER - MINI - PAD;
    private static final float TITLE_SIZE = 16, TITLE_H = 24, STATUS_SIZE = 13, STATUS_H = 17;
    private static final float ACTION_H = 34, ACTION_GAP = 6, ACTION_SIZE = 15;
    private static final int BUTTON = 0xFF2C2C2E;

    public record View(DuelView duel, String title, String status, List<String> actions) {
        public boolean unsent() {
            return duel.unsent();
        }
    }

    private DuelBubble() {}

    public static View view(DuelView v, String peerName) {
        List<String> actions = v.status() == DuelView.Status.INVITED_BY_PEER ? List.of(ACCEPT, DECLINE)
                : v.unsent() ? List.of(RETRY) : List.of();
        return new View(v, DuelKinds.title(v.kind()), status(v, peerName), actions);
    }

    public static String status(DuelView v, String peerName) {
        return switch (v.status()) {
            case INVITED_BY_ME -> "You invited " + peerName;
            case INVITED_BY_PEER -> peerName + " invited you";
            case ACTIVE -> v.myTurn() ? "Your move" : "Waiting for " + peerName;
            case WON -> "You won";
            case LOST -> "You lost";
            case DRAW -> "Draw";
            case DECLINED -> "Declined";
            case VOID -> "Game void";
            case EXPIRED -> "Expired";
        };
    }

    static int statusColour(DuelView v) {
        return switch (v.status()) {
            case INVITED_BY_PEER -> Theme.ACCENT;
            case ACTIVE -> v.myTurn() ? Theme.ACCENT : Theme.TEXT_DIM;
            case WON -> Theme.OK;
            default -> Theme.TEXT_DIM;
        };
    }

    public static float height(View v) {
        return PAD + MINI + (v.actions().isEmpty() ? 0 : ACTION_GAP + 2 + ACTION_H) + PAD;
    }

    public static float[] actionBox(View v, float x, float y, String action) {
        int n = v.actions().size(), i = v.actions().indexOf(action);
        if (i < 0) return null;
        float w = (INNER - (n - 1) * ACTION_GAP) / n;
        return new float[] {x + PAD + i * (w + ACTION_GAP), y + PAD + MINI + ACTION_GAP + 2, w, ACTION_H};
    }

    public static void draw(Canvas c, float x, float y, View v, DuelBoard board) {
        c.fillRoundRect(x, y, W, height(v), RADIUS, Theme.SURFACE);
        float ty = y + PAD;
        c.text(MapText.ellipsize(c, v.title(), TITLE_SIZE, FontWeight.SEMIBOLD, TEXT_W), x + PAD,
                ty + (TITLE_H - TITLE_SIZE) / 2 - 2, TITLE_SIZE, FontWeight.SEMIBOLD, Theme.TEXT, Align.LEFT);
        ty += TITLE_H;
        List<String> lines = MessagesApp.wrapLine(c, v.status(), STATUS_SIZE, FontWeight.REGULAR, TEXT_W);
        boolean waiting = statusColour(v.duel()) == Theme.ACCENT;
        for (int i = 0; i < lines.size() && i < 2; i++) {
            String line = i == 1 && lines.size() > 2 ? MapText.ellipsize(c, lines.get(1) + "…", STATUS_SIZE,
                    FontWeight.REGULAR, TEXT_W) : lines.get(i);
            c.text(line, x + PAD, ty + (STATUS_H - STATUS_SIZE) / 2, STATUS_SIZE,
                    waiting ? FontWeight.SEMIBOLD : FontWeight.REGULAR, statusColour(v.duel()), Align.LEFT);
            ty += STATUS_H;
        }
        if (v.unsent()) {
            c.text(NOT_SENT, x + PAD, y + PAD + MINI - STATUS_SIZE - 1, STATUS_SIZE, FontWeight.REGULAR,
                    Theme.DANGER, Align.LEFT);
        }
        if (board != null) {
            try {
                board.drawMini(c, v.duel(), x + W - PAD - MINI, y + PAD, MINI);
            } catch (RuntimeException e) {
                c.fillRoundRect(x + W - PAD - MINI, y + PAD, MINI, MINI, 8, BUTTON);
            }
        }
        for (String action : v.actions()) {
            float[] box = actionBox(v, x, y, action);
            c.fillRoundRect(box[0], box[1], box[2], box[3], 10, BUTTON);
            c.text(action, box[0] + box[2] / 2, box[1] + (box[3] - ACTION_SIZE) / 2, ACTION_SIZE,
                    FontWeight.SEMIBOLD, DECLINE.equals(action) ? Theme.DANGER : Theme.ACCENT, Align.CENTER);
        }
    }
}
