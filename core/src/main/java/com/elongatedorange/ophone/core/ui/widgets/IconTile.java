package com.elongatedorange.ophone.core.ui.widgets;

import com.elongatedorange.ophone.core.ui.Align;
import com.elongatedorange.ophone.core.ui.Canvas;
import com.elongatedorange.ophone.core.ui.FontWeight;
import com.elongatedorange.ophone.core.ui.ImageRef;
import com.elongatedorange.ophone.core.ui.Theme;
import com.elongatedorange.ophone.core.ui.Widget;

public class IconTile extends Widget {
    private static final float LABEL_SIZE = 12f;
    private static final float LABEL_H = 16f;
    private static final float BADGE_H = 22f, BADGE_OUT = 6f, BADGE_PAD = 6f, BADGE_TEXT = 14f;
    public static final int MAX_BADGE = 99;

    public final String appId;
    private final String label;
    private final ImageRef icon;
    private final Runnable open;

    public IconTile(String appId, String label, ImageRef icon, Runnable open) {
        this.appId = appId;
        this.label = label;
        this.icon = icon;
        this.open = open;
    }

    @Override
    public void draw(Canvas c) {
        float side = Math.min(w, h - LABEL_H);
        c.image(icon, x + (w - side) / 2, y, side, side, 14f);
        c.text(label, x + w / 2, y + h - LABEL_H, LABEL_SIZE, FontWeight.REGULAR, Theme.TEXT, Align.CENTER);
    }

    public void draw(Canvas c, int count) {
        draw(c);
        if (count <= 0) return;
        String text = badgeText(count);
        float side = Math.min(w, h - LABEL_H);
        float bw = Math.max(BADGE_H, c.textWidth(text, BADGE_TEXT, FontWeight.SEMIBOLD) + 2 * BADGE_PAD);
        float bx = x + (w + side) / 2 + BADGE_OUT - bw, by = y - BADGE_OUT;
        c.fillRoundRect(bx, by, bw, BADGE_H, BADGE_H / 2, Theme.DANGER);
        c.text(text, bx + bw / 2, by + (BADGE_H - BADGE_TEXT) / 2, BADGE_TEXT, FontWeight.SEMIBOLD, Theme.TEXT,
                Align.CENTER);
    }

    public static String badgeText(int count) {
        return count > MAX_BADGE ? MAX_BADGE + "+" : Integer.toString(count);
    }

    @Override
    public boolean onTap(float px, float py) {
        if (!contains(px, py)) return false;
        open.run();
        return true;
    }
}
