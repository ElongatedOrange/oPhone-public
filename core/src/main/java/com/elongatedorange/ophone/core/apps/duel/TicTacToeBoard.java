package com.elongatedorange.ophone.core.apps.duel;

import com.elongatedorange.ophone.core.apps.maps.Shapes;
import com.elongatedorange.ophone.core.duel.DuelView;
import com.elongatedorange.ophone.core.duel.tictactoe.TicTacToe;
import com.elongatedorange.ophone.core.ui.Canvas;
import com.elongatedorange.ophone.core.ui.Theme;

public final class TicTacToeBoard implements DuelBoard {
    static final int PLATE = Theme.SURFACE, CELL = 0xFF2C2C2E, WON_CELL = 0xFF3A3A3C;
    static final int CROSS = Theme.ACCENT, RING = 0xFFFF9F0A;

    private float bx, by, side;

    @Override
    public void draw(Canvas c, DuelView v, float x, float y, float w, float h) {
        side = Math.min(w, h);
        bx = x + (w - side) / 2;
        by = y + (h - side) / 2;
        paint(c, v, bx, by, side);
    }

    @Override
    public void drawMini(Canvas c, DuelView v, float x, float y, float size) {
        paint(c, v, x, y, size);
    }

    @Override
    public String onTap(DuelView v, float x, float y) {
        if (side <= 0 || v == null || !v.myTurn() || !(v.state() instanceof TicTacToe.State s)) return null;
        int cell = cellAt(x, y);
        return cell >= 0 && s.at(cell) == TicTacToe.EMPTY ? String.valueOf(cell) : null;
    }

    int cellAt(float x, float y) {
        float gap = gap(side), cell = (side - 4 * gap) / 3;
        for (int i = 0; i < 9; i++) {
            float cx = bx + gap + (i % 3) * (cell + gap), cy = by + gap + (i / 3) * (cell + gap);
            if (x >= cx && x < cx + cell && y >= cy && y < cy + cell) return i;
        }
        return -1;
    }

    public float[] cellCentre(int i) {
        float gap = gap(side), cell = (side - 4 * gap) / 3;
        return new float[] {bx + gap + (i % 3) * (cell + gap) + cell / 2, by + gap + (i / 3) * (cell + gap) + cell / 2};
    }

    private static float gap(float side) {
        return Math.max(1.5f, side / 40);
    }

    private static void paint(Canvas c, DuelView v, float x, float y, float side) {
        TicTacToe.State s = v != null && v.state() instanceof TicTacToe.State state ? state : null;
        int[] line = s == null ? null : s.winningLine();
        float gap = gap(side), cell = (side - 4 * gap) / 3;
        c.fillRoundRect(x, y, side, side, side / 14, PLATE);
        for (int i = 0; i < 9; i++) {
            float cx = x + gap + (i % 3) * (cell + gap), cy = y + gap + (i / 3) * (cell + gap);
            boolean won = line != null && (line[0] == i || line[1] == i || line[2] == i);
            c.fillRoundRect(cx, cy, cell, cell, cell / 7, won ? WON_CELL : CELL);
            char mark = s == null ? TicTacToe.EMPTY : s.at(i);
            float mx = cx + cell / 2, my = cy + cell / 2, r = cell * 0.28f, thick = Math.max(1.5f, cell * 0.11f);
            if (mark == TicTacToe.X) {
                Shapes.line(c, mx - r, my - r, mx + r, my + r, thick, CROSS);
                Shapes.line(c, mx - r, my + r, mx + r, my - r, thick, CROSS);
            } else if (mark == TicTacToe.O) {
                Shapes.ring(c, mx, my, r * 1.12f, r * 1.12f - thick, RING);
            }
        }
    }
}
