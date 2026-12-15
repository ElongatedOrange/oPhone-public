package com.elongatedorange.ophone.core.apps.og;

import com.elongatedorange.ophone.core.ui.Align;
import com.elongatedorange.ophone.core.ui.Canvas;
import com.elongatedorange.ophone.core.ui.FontWeight;
import com.elongatedorange.ophone.core.ui.Theme;

final class OgSheets {
    static final float TITLE_DY = 19, TITLE_SIZE = 16, KNOB = 20;

    private static final int TRACK = 0xFF3A3A3C;

    private OgSheets() {
    }

    static void panel(Canvas c, float top) {
        c.fillRect(0, 0, Theme.SCREEN_W, Theme.SCREEN_H, OgUi.SCRIM);
        c.fillRoundRect(0, top, Theme.SCREEN_W, 40, 18, OgUi.BAR);
        c.fillRect(0, top + 20, Theme.SCREEN_W, Theme.SCREEN_H - top - 20, OgUi.BAR);
        c.fillRoundRect(Theme.SCREEN_W / 2f - 18, top + 7, 36, 4, 2, OgUi.CHIP);
    }

    static void titled(Canvas c, float top, String title) {
        panel(c, top);
        c.text(title, Theme.SCREEN_W / 2f, top + TITLE_DY, TITLE_SIZE, FontWeight.SEMIBOLD, Theme.TEXT, Align.CENTER);
    }

    static void slider(Canvas c, float x, float cy, float w, float fraction) {
        float v = Math.max(0f, Math.min(1f, fraction));
        c.fillRoundRect(x, cy - 2, w, 4, 2, TRACK);
        c.fillRoundRect(x, cy - 2, w * v, 4, 2, OgUi.ACCENT);
        float kx = Math.max(x, Math.min(x + w - KNOB, x + w * v - KNOB / 2));
        c.fillRoundRect(kx, cy - KNOB / 2, KNOB, KNOB, KNOB / 2, Theme.TEXT);
    }

    static int sliderValue(float x, float sliderX, float w, int steps, int full) {
        float v = Math.max(0f, Math.min(1f, (x - sliderX) / w));
        return Math.round(v * steps) * full / steps;
    }
}
