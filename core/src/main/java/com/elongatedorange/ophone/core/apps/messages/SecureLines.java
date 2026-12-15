package com.elongatedorange.ophone.core.apps.messages;

import com.elongatedorange.ophone.core.apps.MessagesApp;
import com.elongatedorange.ophone.core.apps.maps.Shapes;
import com.elongatedorange.ophone.core.ui.Align;
import com.elongatedorange.ophone.core.ui.Canvas;
import com.elongatedorange.ophone.core.ui.FontWeight;
import com.elongatedorange.ophone.core.ui.Theme;
import java.util.List;

public final class SecureLines {
    public static final float W = Theme.SCREEN_W - 48;
    public static final String NOT_ENCRYPTED_WITH = "Messages with ";
    public static final String MAY_NEED_UPDATE = " are not end-to-end encrypted. They may need to update oPhone.";
    public static final String NOT_EVERYONE = "Not everyone here has end-to-end encryption yet: ";
    public static final String NOT_ENCRYPTED = "Not encrypted";

    private static final float SIZE = 12, STEP = 16, PAD_Y = 4, CAPTION_SIZE = 13;

    private SecureLines() {}

    public static String banner(List<String> without, boolean group, String name) {
        if (without.isEmpty()) {
            return null;
        }
        return group ? NOT_EVERYONE + String.join(", ", without) + "." : NOT_ENCRYPTED_WITH + name + MAY_NEED_UPDATE;
    }

    public static List<String> wrap(Canvas c, String text) {
        return MessagesApp.wrapLine(c, text, SIZE, FontWeight.REGULAR, W);
    }

    public static float height(List<String> lines) {
        return lines.size() * STEP + 2 * PAD_Y;
    }

    public static void draw(Canvas c, float top, List<String> lines) {
        float y = top + PAD_Y + (STEP - SIZE) / 2;
        for (String line : lines) {
            c.text(line, Theme.SCREEN_W / 2f, y, SIZE, FontWeight.REGULAR, Theme.TEXT_DIM, Align.CENTER);
            y += STEP;
        }
    }

    public static float drawBanner(Canvas c, float top, String banner) {
        List<String> lines = wrap(c, banner);
        draw(c, top, lines);
        return top + height(lines);
    }

    public static final float TICK_ROOM = 14;

    public static void tick(Canvas c, float x, float y, float size) {
        float mid = y + size * 0.62f;
        Shapes.line(c, x, mid, x + 4, mid + 4, 2, Theme.OK);
        Shapes.line(c, x + 4, mid + 4, x + 11, mid - 5, 2, Theme.OK);
    }

    public static List<String> wrapNote(Canvas c, String note) {
        return MessagesApp.wrapLine(c, note, CAPTION_SIZE, FontWeight.REGULAR, Theme.SCREEN_W - 24);
    }
}
