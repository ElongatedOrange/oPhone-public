package com.elongatedorange.ophone.core.apps.og;

import com.elongatedorange.ophone.core.ui.Align;
import com.elongatedorange.ophone.core.ui.Canvas;
import com.elongatedorange.ophone.core.ui.FontWeight;
import com.elongatedorange.ophone.core.ui.Theme;
import java.util.Locale;

final class OgTrimBar {
    enum Handle { START, END }

    static final String SELECTED = "Selected ", UP_TO = " · up to ";
    static final float X = 24, W = Theme.SCREEN_W - 2 * X;

    private static final float TRACK_DY = 4, TRACK_H = 24, LABEL_DY = 33, LABEL_SIZE = 12, HANDLE_W = 6, REACH = 30;

    private OgTrimBar() {
    }

    static float at(OgComposition draft, int millis) {
        int whole = draft.clipMillis();
        return whole <= 0 ? X : X + W * millis / whole;
    }

    static int millis(OgComposition draft, float x) {
        float fraction = Math.max(0f, Math.min(1f, (x - X) / W));
        return Math.round(fraction * draft.clipMillis());
    }

    static Handle grab(OgComposition draft, float x) {
        float start = Math.abs(x - at(draft, draft.trimStart())), end = Math.abs(x - at(draft, draft.trimEnd()));
        if (Math.min(start, end) > REACH) {
            return null;
        }
        return start < end ? Handle.START : Handle.END;
    }

    static void move(OgComposition draft, Handle handle, float x) {
        if (handle == Handle.START) {
            draft.trimStart(millis(draft, x));
        } else if (handle == Handle.END) {
            draft.trimEnd(millis(draft, x));
        }
    }

    static String label(OgComposition draft) {
        String selected = SELECTED + seconds(draft.trimMillis());
        if (draft.clipMillis() <= draft.longestMillis()) {
            return selected;
        }
        return selected + UP_TO + draft.longestMillis() / 1000 + " s";
    }

    private static String seconds(int millis) {
        return String.format(Locale.ROOT, "%.1f s", millis / 1000f);
    }

    static void draw(Canvas c, OgComposition draft, float y) {
        float from = at(draft, draft.trimStart()), to = at(draft, draft.trimEnd());
        c.fillRoundRect(X, y + TRACK_DY, W, TRACK_H, 6, Theme.SURFACE);
        c.fillRoundRect(from, y + TRACK_DY, Math.max(HANDLE_W, to - from), TRACK_H, 6, OgUi.ACCENT);
        c.fillRoundRect(from - HANDLE_W / 2, y + TRACK_DY - 2, HANDLE_W, TRACK_H + 4, 3, Theme.TEXT);
        c.fillRoundRect(to - HANDLE_W / 2, y + TRACK_DY - 2, HANDLE_W, TRACK_H + 4, 3, Theme.TEXT);
        c.text(label(draft), Theme.SCREEN_W / 2f, y + LABEL_DY, LABEL_SIZE, FontWeight.REGULAR, Theme.TEXT_DIM,
                Align.CENTER);
    }
}
