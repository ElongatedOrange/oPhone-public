package com.elongatedorange.ophone.core.apps;

import com.elongatedorange.ophone.core.ui.Canvas;

public final class MenuDots {
    public static final float SIZE = 4, STEP = 7;

    private MenuDots() {}

    public static void draw(Canvas c, float cx, float cy, int argb) {
        for (int i = -1; i <= 1; i++) {
            c.fillRoundRect(cx + i * STEP - SIZE / 2, cy - SIZE / 2, SIZE, SIZE, SIZE / 2, argb);
        }
    }
}
