package com.elongatedorange.ophone.core.apps.duel;

import com.elongatedorange.ophone.core.apps.maps.Shapes;
import com.elongatedorange.ophone.core.duel.DuelView;
import com.elongatedorange.ophone.core.duel.boats.Boats;
import com.elongatedorange.ophone.core.duel.boats.BoatsState;
import com.elongatedorange.ophone.core.duel.boats.Fleet;
import com.elongatedorange.ophone.core.ui.Align;
import com.elongatedorange.ophone.core.ui.Canvas;
import com.elongatedorange.ophone.core.ui.FontWeight;
import com.elongatedorange.ophone.core.ui.Theme;
import java.util.ArrayList;
import java.util.List;

public final class BoatsBoard implements DuelBoard {
    static final int WATER = 0xFF15385C, WATER_DEEP = 0xFF102C4A, PLATE = Theme.SURFACE;
    static final int HULL = 0xFFB98A52, WELL = 0xFF7A5630, SEAT = 0xFFD6AC74;
    static final int WRECK = 0xFF6E5A45, WRECK_WELL = 0xFF3A2E24, WRECK_SEAT = 0xFF57473A;
    static final int SPLASH = 0xFF7DB7E8, FLAME = 0xFFFF6B2C, EMBER = 0xFFFFD60A, AIMED = 0xFFFFFFFF;

    public static final String THEIRS = "Their pond", MINE = "Your pond";
    public static final String THEIR_FLEET = "Their boats", MY_FLEET = "Your boats";
    public static final String FIRE = "Tap a square of their pond to fire";
    public static final String SETTLING = "Comparing the fleets…";
    public static final String NO_MATCH = "The boards did not match";
    public static final String SHOWN = "Both fleets are shown";

    static final float LABEL_H = 18, LABEL_SIZE = 13, TOP_SQUARE = 28, OWN_SQUARE = 22, BETWEEN = 8;
    private static final float PANEL_GAP = 14, UNIT = 12, UNIT_H = 9, NOTE_SIZE = 14;

    private float px, py, side;

    @Override
    public DuelSetup setup() {
        return new BoatsSetup();
    }

    @Override
    public void draw(Canvas c, DuelView v, float x, float y, float w, float h) {
        try {
            paint(c, v, x, y, w, h);
        } catch (RuntimeException e) {
        }
    }

    private void paint(Canvas c, DuelView v, float x, float y, float w, float h) {
        BoatsState s = state(v);
        int me = v == null ? 0 : v.mySide();
        side = 8 * TOP_SQUARE;
        px = x + (w - side) / 2;
        py = y + LABEL_H;
        c.text(THEIRS, px, y + 1, LABEL_SIZE, FontWeight.SEMIBOLD, Theme.TEXT_DIM, Align.LEFT);
        if (s != null) {
            c.text(s.shotsBy(me).size() + " shots", px + side, y + 1, LABEL_SIZE, FontWeight.REGULAR, Theme.TEXT_DIM,
                    Align.RIGHT);
        }
        target(c, s, me, px, py, side);

        float ownSide = 8 * OWN_SQUARE, ownY = py + side + BETWEEN + LABEL_H;
        c.text(MINE, x, ownY - LABEL_H + 1, LABEL_SIZE, FontWeight.SEMIBOLD, Theme.TEXT_DIM, Align.LEFT);
        own(c, v, s, me, x, ownY, ownSide);

        float panelX = x + ownSide + PANEL_GAP;
        c.text(THEIR_FLEET, panelX, ownY + 6, LABEL_SIZE, FontWeight.SEMIBOLD, Theme.TEXT_DIM, Align.LEFT);
        tally(c, panelX, ownY + 28, s == null ? List.of() : s.sunkLengths(me), s != null && lost(s, 1 - me));
        c.text(MY_FLEET, panelX, ownY + 92, LABEL_SIZE, FontWeight.SEMIBOLD, Theme.TEXT_DIM, Align.LEFT);
        tally(c, panelX, ownY + 114, s == null ? List.of() : s.sunkLengths(1 - me), s != null && lost(s, me));

        String note = note(v, s);
        if (note != null) {
            c.text(note, x + w / 2, ownY + ownSide + 8, NOTE_SIZE, FontWeight.REGULAR,
                    note.equals(NO_MATCH) ? Theme.DANGER : Theme.TEXT_DIM, Align.CENTER);
        }
    }

    public static String note(DuelView v, BoatsState s) {
        if (v == null || s == null) return null;
        if (s.cheat() >= 0) return NO_MATCH;
        if (v.status() == DuelView.Status.WON || v.status() == DuelView.Status.LOST) {
            return s.fleet(0).isPresent() && s.fleet(1).isPresent() ? SHOWN : null;
        }
        if (v.status() != DuelView.Status.ACTIVE) return null;
        return s.loser() >= 0 ? SETTLING : v.myTurn() ? FIRE : null;
    }

    private static boolean lost(BoatsState s, int side) {
        return s.loser() == side && s.cheat() != side && s.fleet(side).isPresent();
    }

    @Override
    public void drawMini(Canvas c, DuelView v, float x, float y, float size) {
        try {
            target(c, state(v), v == null ? 0 : v.mySide(), x, y, size);
        } catch (RuntimeException e) {
        }
    }

    @Override
    public String onTap(DuelView v, float x, float y) {
        try {
            BoatsState s = state(v);
            if (side <= 0 || s == null || !v.myTurn()) return null;
            int square = squareAt(px, py, side, x, y);
            if (square < 0 || s.mark(v.mySide(), square) != ' ') return null;
            return "" + square % Fleet.SIZE + square / Fleet.SIZE;
        } catch (RuntimeException e) {
            return null;
        }
    }

    public float[] squareCentre(int square) {
        float pad = pad(side), pitch = (side - 2 * pad) / Fleet.SIZE;
        return new float[] {px + pad + (square % Fleet.SIZE + 0.5f) * pitch,
                py + pad + (square / Fleet.SIZE + 0.5f) * pitch};
    }

    private static BoatsState state(DuelView v) {
        return v != null && v.state() instanceof BoatsState s && (v.mySide() == 0 || v.mySide() == 1) ? s : null;
    }

    private static void target(Canvas c, BoatsState s, int me, float x, float y, float side) {
        water(c, x, y, side);
        if (s == null) return;
        Fleet shown = s.fleet(1 - me).orElse(null);
        List<Fleet.Boat> sunk = s.sunkBy(me);
        if (shown != null) {
            for (Fleet.Boat b : shown.boats()) boat(c, x, y, side, b, sunk.contains(b) ? 1 : 0);
        } else {
            for (Fleet.Boat b : sunk) boat(c, x, y, side, b, 1);
        }
        List<Integer> shots = s.shotsBy(me);
        for (int k = 0; k < shots.size(); k++) {
            char mark = s.mark(me, shots.get(k));
            if (mark == '?') mark = shown == null ? '?' : shown.boatAt(shots.get(k)) < 0 ? Fleet.MISS : Fleet.HIT;
            shot(c, x, y, side, shots.get(k), mark, k == shots.size() - 1 && !s.settling());
        }
    }

    private static void own(Canvas c, DuelView v, BoatsState s, int me, float x, float y, float side) {
        water(c, x, y, side);
        if (s == null) return;
        Fleet fleet = s.fleet(me).orElseGet(() -> v.mySecret().flatMap(Boats::fleetOf).filter(Fleet::legal)
                .orElse(null));
        List<Integer> shots = s.shotsBy(1 - me);
        if (fleet != null) {
            for (Fleet.Boat b : fleet.boats()) {
                boolean sunk = true;
                for (int square : b.squares()) sunk &= shots.contains(square);
                boat(c, x, y, side, b, sunk ? 1 : 0);
            }
        }
        for (int k = 0; k < shots.size(); k++) {
            char mark = s.mark(1 - me, shots.get(k));
            if (mark == '?' && fleet != null) mark = fleet.boatAt(shots.get(k)) < 0 ? Fleet.MISS : Fleet.HIT;
            shot(c, x, y, side, shots.get(k), mark, k == shots.size() - 1 && !s.settling());
        }
    }

    static float pad(float side) {
        return Math.max(1f, side / 60);
    }

    static int squareAt(float x, float y, float side, float atX, float atY) {
        float pad = pad(side), pitch = (side - 2 * pad) / Fleet.SIZE;
        if (!(pitch > 0) || !(atX >= x + pad) || !(atY >= y + pad)) return -1;
        int col = (int) ((atX - x - pad) / pitch), row = (int) ((atY - y - pad) / pitch);
        return col < 0 || col >= Fleet.SIZE || row < 0 || row >= Fleet.SIZE ? -1 : row * Fleet.SIZE + col;
    }

    static void water(Canvas c, float x, float y, float side) {
        float pad = pad(side), pitch = (side - 2 * pad) / Fleet.SIZE, gap = Math.max(0.5f, pitch / 16);
        c.fillRoundRect(x, y, side, side, Math.max(2f, side / 28), PLATE);
        for (int i = 0; i < Fleet.SQUARES; i++) {
            int col = i % Fleet.SIZE, row = i / Fleet.SIZE;
            c.fillRect(x + pad + col * pitch + gap / 2, y + pad + row * pitch + gap / 2, pitch - gap, pitch - gap,
                    (col + row) % 2 == 0 ? WATER : WATER_DEEP);
        }
    }

    static void boat(Canvas c, float x, float y, float side, Fleet.Boat b, int look) {
        float pad = pad(side), pitch = (side - 2 * pad) / Fleet.SIZE, in = pitch * 0.12f;
        float bx = x + pad + b.col() * pitch + in, by = y + pad + b.row() * pitch + in;
        float bw = (b.across() ? b.length() : 1) * pitch - 2 * in, bh = (b.across() ? 1 : b.length()) * pitch - 2 * in;
        float round = pitch * 0.2f, rim = Math.max(1f, pitch * 0.12f);
        if (look >= 2) {
            float o = Math.max(1.5f, pitch * 0.07f);
            c.fillRoundRect(bx - o, by - o, bw + 2 * o, bh + 2 * o, round + o, look == 2 ? Theme.ACCENT : Theme.DANGER);
        }
        c.fillRoundRect(bx, by, bw, bh, round, look == 1 ? WRECK : HULL);
        c.fillRoundRect(bx + rim, by + rim, bw - 2 * rim, bh - 2 * rim, round * 0.6f, look == 1 ? WRECK_WELL : WELL);
        float seat = Math.max(1f, pitch * 0.1f);
        for (int i = 0; i < b.length(); i++) {
            float mid = (i + 0.5f) * pitch - in;
            if (b.across()) c.fillRect(bx + mid - seat / 2, by + rim, seat, bh - 2 * rim, look == 1 ? WRECK_SEAT : SEAT);
            else c.fillRect(bx + rim, by + mid - seat / 2, bw - 2 * rim, seat, look == 1 ? WRECK_SEAT : SEAT);
        }
    }

    private static void shot(Canvas c, float x, float y, float side, int square, char mark, boolean latest) {
        float pad = pad(side), pitch = (side - 2 * pad) / Fleet.SIZE;
        float cx = x + pad + (square % Fleet.SIZE + 0.5f) * pitch, cy = y + pad + (square / Fleet.SIZE + 0.5f) * pitch;
        if (mark == Fleet.MISS) {
            Shapes.ring(c, cx, cy, pitch * 0.26f, pitch * 0.15f, SPLASH);
        } else if (mark == '?') {
            Shapes.ring(c, cx, cy, pitch * 0.3f, pitch * 0.2f, AIMED);
        } else {
            Shapes.disc(c, cx, cy, pitch * 0.3f, FLAME);
            Shapes.disc(c, cx, cy, pitch * 0.14f, EMBER);
        }
        if (latest && pitch >= 16) {
            float half = pitch * 0.44f, arm = pitch * 0.2f, thick = Math.max(1f, pitch * 0.06f);
            for (int i = 0; i < 4; i++) {
                float sx = i % 2 == 0 ? -1 : 1, sy = i < 2 ? -1 : 1;
                float ex = cx + sx * half, ey = cy + sy * half;
                c.fillRect(Math.min(ex, ex - sx * arm), Math.min(ey, ey - sy * thick), arm, thick, AIMED);
                c.fillRect(Math.min(ex, ex - sx * thick), Math.min(ey, ey - sy * arm), thick, arm, AIMED);
            }
        }
    }

    private static void tally(Canvas c, float x, float y, List<Integer> sunk, boolean all) {
        List<Integer> left = new ArrayList<>(sunk);
        float bx = x, by = y;
        for (int i = 0; i < Fleet.LENGTHS.size(); i++) {
            Integer length = Fleet.LENGTHS.get(i);
            if (i == 2) {
                bx = x;
                by += UNIT_H + 9;
            }
            boolean gone = left.remove(length) || all;
            float w = length * UNIT - 2;
            c.fillRoundRect(bx, by, w, UNIT_H, 2.5f, gone ? WRECK : HULL);
            c.fillRoundRect(bx + 2, by + 2, w - 4, UNIT_H - 4, 1.5f, gone ? WRECK_WELL : WELL);
            if (gone) c.fillRect(bx - 1, by + UNIT_H / 2 - 0.75f, w + 2, 1.5f, Theme.DANGER);
            bx += w + 8;
        }
    }
}
