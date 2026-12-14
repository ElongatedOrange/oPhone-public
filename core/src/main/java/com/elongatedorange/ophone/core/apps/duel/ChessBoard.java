package com.elongatedorange.ophone.core.apps.duel;

import com.elongatedorange.ophone.core.apps.maps.Shapes;
import com.elongatedorange.ophone.core.duel.DuelView;
import com.elongatedorange.ophone.core.duel.chess.ChessMove;
import com.elongatedorange.ophone.core.duel.chess.ChessState;
import com.elongatedorange.ophone.core.ui.Align;
import com.elongatedorange.ophone.core.ui.Canvas;
import com.elongatedorange.ophone.core.ui.FontWeight;
import com.elongatedorange.ophone.core.ui.Theme;

public final class ChessBoard implements DuelBoard {
    static final int LIGHT = 0xFFAEB6C4, DARK = 0xFF5D6B82;
    static final int IVORY = 0xFFF5F5F7, INK = 0xFF26262B;
    static final int LAST_LIGHT = mix(LIGHT, 0xFFFFD60A, 0.5f), LAST_DARK = mix(DARK, 0xFFFFD60A, 0.42f);
    static final int PICKED = mix(DARK, Theme.OK, 0.65f), TARGET = 0xFF1F9D45, CHECK = mix(DARK, Theme.DANGER, 0.85f);
    static final int PANEL = Theme.SURFACE, PANEL_EDGE = 0xFF48484A, CHOICE = 0xFF3A3A3C;
    static final String PROMOTE = "Promote to";
    static final String CHOICES = "qrbn";

    private static final float TRAY = 22, TRAY_GAP = 7, CAPTION_SIZE = 15;

    private float bx, by, side;
    private Object shown;
    private int picked = -1;
    private int promoting = -1;

    @Override
    public void draw(Canvas c, DuelView v, float x, float y, float w, float h) {
        side = Math.min(w, h);
        bx = x + (w - side) / 2;
        by = y + (h - side) / 2;
        ChessState s = sync(v);
        boolean flipped = v != null && v.mySide() == 1;
        squares(c, s, flipped, bx, by, side, true);
        Shapes.corners(c, bx, by, side, side, 6, Theme.BG);
        if (s == null) return;
        float cell = side / 8;
        if (picked >= 0) {
            for (ChessMove m : s.legalFrom(picked)) {
                if (m.promotion() != 0 && m.promotion() != CHOICES.charAt(0)) continue;
                float cx = bx + col(m.to(), flipped) * cell + cell / 2, cy = by + row(m.to(), flipped) * cell + cell / 2;
                boolean takes = s.at(m.to()) != ChessState.EMPTY;
                if (takes) Shapes.ring(c, cx, cy, cell * 0.47f, cell * 0.39f, TARGET);
                else Shapes.disc(c, cx, cy, cell * 0.15f, TARGET);
            }
        }
        float strip = (h - side) / 2;
        if (strip >= TRAY + TRAY_GAP) {
            boolean iAmWhite = !flipped;
            tray(c, s, iAmWhite, bx, by - TRAY_GAP - TRAY);
            tray(c, s, !iAmWhite, bx, by + side + TRAY_GAP);
        }
        String caption = caption(s);
        if (!caption.isEmpty() && strip >= TRAY_GAP + TRAY + 4 + CAPTION_SIZE) {
            c.text(caption, bx + side / 2, by + side + TRAY_GAP + TRAY + 4, CAPTION_SIZE, FontWeight.SEMIBOLD,
                    captionColour(s, !flipped), Align.CENTER);
        }
        if (promoting >= 0) picker(c, !flipped);
    }

    @Override
    public void drawMini(Canvas c, DuelView v, float x, float y, float size) {
        ChessState s = v != null && v.state() instanceof ChessState state ? state : null;
        squares(c, s, v != null && v.mySide() == 1, x, y, size, false);
        Shapes.corners(c, x, y, size, size, size / 18, Theme.SURFACE);
    }

    private void squares(Canvas c, ChessState s, boolean flipped, float x, float y, float size, boolean full) {
        float cell = size / 8;
        ChessMove last = s == null ? null : s.lastMove();
        int checked = s != null && s.inCheck() ? s.kingSquare(s.whiteToMove()) : -1;
        for (int square = 0; square < 64; square++) {
            boolean dark = (square % 8 + square / 8) % 2 == 0;
            int colour = dark ? DARK : LIGHT;
            if (last != null && (square == last.from() || square == last.to())) colour = dark ? LAST_DARK : LAST_LIGHT;
            if (square == checked) colour = CHECK;
            if (full && square == picked) colour = PICKED;
            float sx = x + col(square, flipped) * cell, sy = y + row(square, flipped) * cell;
            c.fillRect(sx, sy, cell, cell, colour);
            if (full) {
                int ink = dark ? LIGHT : DARK;
                float size9 = cell * 0.22f;
                if (row(square, flipped) == 7) {
                    c.text(String.valueOf((char) ('a' + square % 8)), sx + cell - 2, sy + cell - size9 - 1, size9,
                            FontWeight.SEMIBOLD, ink, Align.RIGHT);
                }
                if (col(square, flipped) == 0) {
                    c.text(String.valueOf((char) ('1' + square / 8)), sx + 2, sy + 1, size9, FontWeight.SEMIBOLD, ink,
                            Align.LEFT);
                }
            }
            char piece = s == null ? ChessState.EMPTY : s.at(square);
            if (piece != ChessState.EMPTY) piece(c, piece, sx, sy, cell);
        }
    }

    private static void tray(Canvas c, ChessState s, boolean ofWhite, float x, float y) {
        String taken = s.taken(ofWhite);
        float at = x;
        for (int i = 0; i < taken.length(); i++) {
            char piece = taken.charAt(i);
            if (i > 0 && piece != taken.charAt(i - 1)) at += TRAY * 0.15f;
            piece(c, piece, at, y, TRAY);
            at += piece == 'P' || piece == 'p' ? TRAY * 0.5f : TRAY * 0.7f;
        }
    }

    static int captionColour(ChessState s, boolean iAmWhite) {
        boolean mine = s.whiteToMove() == iAmWhite;
        return switch (s.ending()) {
            case NONE -> mine ? Theme.DANGER : Theme.TEXT_DIM;
            case CHECKMATE -> mine ? Theme.DANGER : Theme.OK;
            default -> Theme.TEXT_DIM;
        };
    }

    static String caption(ChessState s) {
        return switch (s.ending()) {
            case NONE -> s.inCheck() ? "Check" : "";
            case CHECKMATE -> "Checkmate";
            case STALEMATE -> "Stalemate";
            case REPETITION -> "Threefold repetition";
            case FIFTY_MOVES -> "Fifty-move rule";
            case MATERIAL -> "Insufficient material";
            case MOVE_LIMIT -> "Move limit reached";
        };
    }

    private float[] pickerBox() {
        float cell = side / 8, option = cell * 1.3f, pad = cell * 0.25f, title = cell * 0.62f;
        float w = 4 * option + 5 * pad, h = title + option + 2 * pad;
        return new float[] {bx + (side - w) / 2, by + (side - h) / 2, w, h};
    }

    private float[] optionBox(int i) {
        float cell = side / 8, option = cell * 1.3f, pad = cell * 0.25f, title = cell * 0.62f;
        float[] box = pickerBox();
        return new float[] {box[0] + pad + i * (option + pad), box[1] + pad + title, option};
    }

    private void picker(Canvas c, boolean white) {
        float[] box = pickerBox();
        float cell = side / 8;
        c.fillRoundRect(box[0] - 1, box[1] - 1, box[2] + 2, box[3] + 2, cell * 0.36f + 1, PANEL_EDGE);
        c.fillRoundRect(box[0], box[1], box[2], box[3], cell * 0.36f, PANEL);
        float size = cell * 0.36f;
        c.text(PROMOTE, box[0] + box[2] / 2, box[1] + cell * 0.25f + (cell * 0.62f - size) / 2 - 2, size,
                FontWeight.SEMIBOLD, Theme.TEXT, Align.CENTER);
        for (int i = 0; i < CHOICES.length(); i++) {
            float[] o = optionBox(i);
            c.fillRoundRect(o[0], o[1], o[2], o[2], cell * 0.22f, CHOICE);
            char piece = white ? Character.toUpperCase(CHOICES.charAt(i)) : CHOICES.charAt(i);
            piece(c, piece, o[0], o[1], o[2]);
        }
    }

    @Override
    public String onTap(DuelView v, float x, float y) {
        ChessState s = sync(v);
        if (side <= 0 || s == null) return null;
        if (!v.myTurn() || s.whiteToMove() != (v.mySide() == 0)) {
            picked = promoting = -1;
            return null;
        }
        if (promoting >= 0) {
            int from = picked, to = promoting;
            picked = promoting = -1;
            for (int i = 0; i < CHOICES.length(); i++) {
                float[] o = optionBox(i);
                if (x >= o[0] && x < o[0] + o[2] && y >= o[1] && y < o[1] + o[2]) {
                    ChessMove move = new ChessMove(from, to, CHOICES.charAt(i));
                    return s.legalMoves().contains(move) ? move.text() : null;
                }
            }
            return null;
        }
        int square = squareAt(x, y, v.mySide() == 1);
        if (square < 0) {
            picked = -1;
            return null;
        }
        if (picked >= 0 && picked != square) {
            for (ChessMove m : s.legalFrom(picked)) {
                if (m.to() != square) continue;
                if (m.promotion() != 0) {
                    promoting = square;
                    return null;
                }
                picked = -1;
                return m.text();
            }
        }
        char piece = s.at(square);
        boolean mine = piece != ChessState.EMPTY && ChessState.isWhite(piece) == s.whiteToMove();
        picked = mine && picked != square ? square : -1;
        return null;
    }

    private ChessState sync(DuelView v) {
        Object state = v == null ? null : v.state();
        if (state != shown) {
            shown = state;
            picked = promoting = -1;
        }
        return state instanceof ChessState s ? s : null;
    }

    private static int col(int square, boolean flipped) {
        return flipped ? 7 - square % 8 : square % 8;
    }

    private static int row(int square, boolean flipped) {
        return flipped ? square / 8 : 7 - square / 8;
    }

    int squareAt(float x, float y, boolean flipped) {
        float cell = side / 8;
        if (!(cell > 0) || !(x >= bx) || !(y >= by) || !(x < bx + side) || !(y < by + side)) return -1;
        int col = Math.min(7, (int) ((x - bx) / cell)), row = Math.min(7, (int) ((y - by) / cell));
        return flipped ? (7 - col) + 8 * row : col + 8 * (7 - row);
    }

    public float[] squareCentre(int square, int mySide) {
        float cell = side / 8;
        boolean flipped = mySide == 1;
        return new float[] {bx + col(square, flipped) * cell + cell / 2, by + row(square, flipped) * cell + cell / 2};
    }

    public float[] choiceCentre(char promotion) {
        float[] o = optionBox(Math.max(0, CHOICES.indexOf(promotion)));
        return new float[] {o[0] + o[2] / 2, o[1] + o[2] / 2};
    }

    int picked() {
        return picked;
    }

    boolean choosing() {
        return promoting >= 0;
    }

    static void piece(Canvas c, char piece, float x, float y, float s) {
        boolean white = ChessState.isWhite(piece);
        int fill = white ? IVORY : INK, edge = white ? INK : IVORY;
        char kind = Character.toLowerCase(piece);
        Pen pen = new Pen(c, x, y, s);
        pen.grow = Math.max(0.5f, s * 0.028f);
        pen.argb = edge;
        figure(pen, kind);
        pen.grow = 0;
        pen.argb = fill;
        figure(pen, kind);
        pen.argb = edge;
        switch (kind) {
            case 'n' -> pen.disc(0.42f, 0.33f, 0.032f);
            case 'b' -> Shapes.line(c, x + 0.50f * s, y + 0.29f * s, x + 0.565f * s, y + 0.40f * s, s * 0.035f, edge);
            case 'r' -> pen.rect(0.36f, 0.42f, 0.28f, 0.03f);
            case 'q' -> pen.rect(0.345f, 0.60f, 0.31f, 0.03f);
            case 'k' -> pen.rect(0.33f, 0.54f, 0.34f, 0.03f);
            default -> { }
        }
    }

    private static void figure(Pen p, char kind) {
        switch (kind) {
            case 'p' -> {
                p.disc(0.5f, 0.35f, 0.125f);
                p.poly(0.43f, 0.45f, 0.57f, 0.45f, 0.66f, 0.78f, 0.34f, 0.78f);
                p.round(0.27f, 0.76f, 0.46f, 0.10f, 0.04f);
            }
            case 'r' -> {
                p.rect(0.27f, 0.19f, 0.11f, 0.13f);
                p.rect(0.445f, 0.19f, 0.11f, 0.13f);
                p.rect(0.62f, 0.19f, 0.11f, 0.13f);
                p.rect(0.27f, 0.28f, 0.46f, 0.10f);
                p.poly(0.33f, 0.37f, 0.67f, 0.37f, 0.70f, 0.78f, 0.30f, 0.78f);
                p.round(0.22f, 0.76f, 0.56f, 0.10f, 0.04f);
            }
            case 'n' -> {
                p.poly(0.50f, 0.15f, 0.62f, 0.24f, 0.73f, 0.46f, 0.72f, 0.78f, 0.33f, 0.78f, 0.45f, 0.57f, 0.44f, 0.47f,
                        0.29f, 0.53f, 0.22f, 0.43f, 0.40f, 0.24f);
                p.round(0.22f, 0.76f, 0.56f, 0.10f, 0.04f);
            }
            case 'b' -> {
                p.disc(0.5f, 0.155f, 0.05f);
                p.poly(0.5f, 0.19f, 0.63f, 0.40f, 0.58f, 0.58f, 0.42f, 0.58f, 0.37f, 0.40f);
                p.round(0.35f, 0.56f, 0.30f, 0.07f, 0.02f);
                p.poly(0.43f, 0.62f, 0.57f, 0.62f, 0.65f, 0.78f, 0.35f, 0.78f);
                p.round(0.22f, 0.76f, 0.56f, 0.10f, 0.04f);
            }
            case 'q' -> {
                p.disc(0.24f, 0.26f, 0.055f);
                p.disc(0.5f, 0.20f, 0.055f);
                p.disc(0.76f, 0.26f, 0.055f);
                p.poly(0.21f, 0.29f, 0.27f, 0.29f, 0.38f, 0.47f, 0.47f, 0.23f, 0.53f, 0.23f, 0.62f, 0.47f, 0.73f, 0.29f,
                        0.79f, 0.29f, 0.69f, 0.78f, 0.31f, 0.78f);
                p.round(0.22f, 0.76f, 0.56f, 0.10f, 0.04f);
            }
            case 'k' -> {
                p.rect(0.47f, 0.10f, 0.06f, 0.21f);
                p.rect(0.40f, 0.155f, 0.20f, 0.06f);
                p.round(0.29f, 0.30f, 0.42f, 0.24f, 0.10f);
                p.poly(0.31f, 0.44f, 0.69f, 0.44f, 0.66f, 0.78f, 0.34f, 0.78f);
                p.round(0.22f, 0.76f, 0.56f, 0.10f, 0.04f);
            }
            default -> { }
        }
    }

    private static final class Pen {
        final Canvas c;
        final float x, y, s;
        float grow;
        int argb;

        Pen(Canvas c, float x, float y, float s) {
            this.c = c;
            this.x = x;
            this.y = y;
            this.s = s;
        }

        void rect(float ux, float uy, float uw, float uh) {
            c.fillRect(x + ux * s - grow, y + uy * s - grow, uw * s + 2 * grow, uh * s + 2 * grow, argb);
        }

        void round(float ux, float uy, float uw, float uh, float ur) {
            c.fillRoundRect(x + ux * s - grow, y + uy * s - grow, uw * s + 2 * grow, uh * s + 2 * grow,
                    ur * s + grow, argb);
        }

        void disc(float ucx, float ucy, float ur) {
            Shapes.disc(c, x + ucx * s, y + ucy * s, ur * s + grow, argb);
        }

        void poly(float... u) {
            float[] p = new float[u.length];
            for (int i = 0; i < u.length; i += 2) {
                p[i] = x + u[i] * s;
                p[i + 1] = y + u[i + 1] * s;
            }
            Shapes.polygon(c, grow > 0 ? Shapes.inset(p, -grow) : p, argb);
        }
    }

    private static int mix(int a, int b, float t) {
        int out = 0xFF000000;
        for (int shift = 0; shift <= 16; shift += 8) {
            int ca = (a >> shift) & 0xFF, cb = (b >> shift) & 0xFF;
            out |= Math.round(ca + (cb - ca) * t) << shift;
        }
        return out;
    }
}
