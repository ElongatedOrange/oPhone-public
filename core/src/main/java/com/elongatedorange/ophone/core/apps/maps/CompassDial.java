package com.elongatedorange.ophone.core.apps.maps;

import com.elongatedorange.ophone.core.ui.Align;
import com.elongatedorange.ophone.core.ui.Canvas;
import com.elongatedorange.ophone.core.ui.FontWeight;
import com.elongatedorange.ophone.core.ui.Theme;

public final class CompassDial {
    private static final int RIM = 0xFF3A3A3C, FACE = 0xFF141416, TICK = 0xFF636366;
    private static final String[] LETTERS = {"N", "E", "S", "W"};
    private static final float LETTER_SIZE = 22, TEXT_SIZE = 15;

    private CompassDial() {}

    public static float northDegrees(float yaw) {
        if (!Float.isFinite(yaw)) return 0f;
        float turn = (180f - yaw) % 360f;
        return turn < 0 ? turn + 360f : turn;
    }

    public static void draw(Canvas c, float cx, float cy, float radius, float north, float arrow, String centre) {
        Shapes.disc(c, cx, cy, radius, RIM);
        Shapes.disc(c, cx, cy, radius - 3, FACE);
        Shapes.polygon(c, new float[] {cx - 8, cy - radius - 16, cx + 8, cy - radius - 16, cx, cy - radius - 3},
                Theme.ACCENT);
        for (int i = 0; i < 24; i++) {
            double a = Math.toRadians(north + 15.0 * i);
            float sin = (float) Math.sin(a), cos = (float) Math.cos(a);
            boolean cardinal = i % 6 == 0;
            float from = radius - 9, to = from - (cardinal ? 13 : i % 2 == 0 ? 9 : 5);
            int colour = i == 0 ? Theme.DANGER : cardinal ? Theme.TEXT : TICK;
            Shapes.line(c, cx + sin * from, cy - cos * from, cx + sin * to, cy - cos * to, cardinal ? 3 : 2,
                    colour);
            if (cardinal) {
                float at = radius - 40;
                c.text(LETTERS[i / 6], cx + sin * at, cy - cos * at - LETTER_SIZE / 2, LETTER_SIZE,
                        FontWeight.SEMIBOLD, i == 0 ? Theme.DANGER : Theme.TEXT, Align.CENTER);
            }
        }
        if (!Float.isNaN(arrow)) {
            float[] outer = Shapes.needle(cx, cy, radius * 0.56f, arrow);
            Shapes.polygon(c, outer, Theme.TEXT);
            Shapes.polygon(c, Shapes.inset(outer, 3f), Theme.ACCENT);
        } else if (centre != null) {
            String line = MapText.ellipsize(c, centre, TEXT_SIZE, FontWeight.REGULAR, 2 * (radius - 50));
            c.text(line, cx, cy - TEXT_SIZE / 2, TEXT_SIZE, FontWeight.REGULAR, Theme.TEXT_DIM, Align.CENTER);
        }
    }
}
