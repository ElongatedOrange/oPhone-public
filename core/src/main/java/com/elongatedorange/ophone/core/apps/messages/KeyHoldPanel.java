package com.elongatedorange.ophone.core.apps.messages;

import com.elongatedorange.ophone.core.apps.MessagesApp;
import com.elongatedorange.ophone.core.ui.Align;
import com.elongatedorange.ophone.core.ui.Canvas;
import com.elongatedorange.ophone.core.ui.FontWeight;
import com.elongatedorange.ophone.core.ui.Theme;
import java.util.List;

public final class KeyHoldPanel {
    public static final String COMPARE = "Compare the new code";
    public static final String CONTINUE = "Continue without checking";

    private static final float X = 12, W = Theme.SCREEN_W - 2 * X, PAD = 10, RADIUS = 14;
    private static final float SIZE = 13, STEP = 17, ACTION_H = 36, ACTION_SIZE = 15;
    private static final int SEPARATOR = 0xFF2C2C2E;

    private boolean shown;
    private float compareY, continueY;

    public static String notice(String name) {
        return name + "'s security code changed. Messages and calls wait until you choose.";
    }

    public void hide() {
        shown = false;
    }

    public float draw(Canvas c, float top, String name) {
        List<String> lines = MessagesApp.wrapLine(c, notice(name), SIZE, FontWeight.REGULAR, W - 2 * PAD);
        float height = 2 * PAD + lines.size() * STEP + 2 * ACTION_H;
        c.fillRoundRect(X, top, W, height, RADIUS, Theme.SURFACE);
        float y = top + PAD + (STEP - SIZE) / 2;
        for (String line : lines) {
            c.text(line, Theme.SCREEN_W / 2f, y, SIZE, FontWeight.REGULAR, Theme.TEXT, Align.CENTER);
            y += STEP;
        }
        compareY = top + PAD + lines.size() * STEP + PAD / 2;
        continueY = compareY + ACTION_H;
        action(c, compareY, COMPARE, Theme.ACCENT);
        action(c, continueY, CONTINUE, Theme.DANGER);
        shown = true;
        return top + height;
    }

    public String tapped(float x, float y) {
        if (!shown || x < X || x >= X + W) {
            return null;
        }
        if (y >= compareY && y < compareY + ACTION_H) {
            return COMPARE;
        }
        return y >= continueY && y < continueY + ACTION_H ? CONTINUE : null;
    }

    public float[] box(String action) {
        if (!shown) {
            return null;
        }
        return new float[] {X, COMPARE.equals(action) ? compareY : continueY, W, ACTION_H};
    }

    private static void action(Canvas c, float y, String label, int colour) {
        c.fillRect(X + PAD, y, W - 2 * PAD, 1, SEPARATOR);
        c.text(label, Theme.SCREEN_W / 2f, y + (ACTION_H - ACTION_SIZE) / 2, ACTION_SIZE, FontWeight.SEMIBOLD, colour,
                Align.CENTER);
    }
}
