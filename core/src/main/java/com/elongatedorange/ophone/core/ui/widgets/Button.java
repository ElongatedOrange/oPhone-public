package com.elongatedorange.ophone.core.ui.widgets;

import com.elongatedorange.ophone.core.ui.Align;
import com.elongatedorange.ophone.core.ui.Canvas;
import com.elongatedorange.ophone.core.ui.FontWeight;
import com.elongatedorange.ophone.core.ui.Theme;
import com.elongatedorange.ophone.core.ui.Widget;

public class Button extends Widget {
    private static final float TEXT_SIZE = 17f;

    private final String label;
    private final Runnable onPress;

    public Button(String label, Runnable onPress) {
        this.label = label;
        this.onPress = onPress;
    }

    @Override
    public void draw(Canvas c) {
        c.fillRoundRect(x, y, w, h, 12f, Theme.ACCENT);
        c.text(label, x + w / 2, y + (h - TEXT_SIZE) / 2, TEXT_SIZE, FontWeight.SEMIBOLD, Theme.TEXT, Align.CENTER);
    }

    @Override
    public boolean onTap(float px, float py) {
        if (!contains(px, py)) return false;
        onPress.run();
        return true;
    }
}
