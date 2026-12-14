package com.elongatedorange.ophone.core.ui.widgets;

import com.elongatedorange.ophone.core.ui.Align;
import com.elongatedorange.ophone.core.ui.Canvas;
import com.elongatedorange.ophone.core.ui.FontWeight;
import com.elongatedorange.ophone.core.ui.Widget;

public class Label extends Widget {
    private static final String ELLIPSIS = "…";

    public String text;
    private final float size;
    private final FontWeight weight;
    private final int argb;
    private final Align align;

    public Label(String text, float size, FontWeight weight, int argb, Align align) {
        this.text = text;
        this.size = size;
        this.weight = weight;
        this.argb = argb;
        this.align = align;
    }

    @Override
    public void draw(Canvas c) {
        float tx = switch (align) {
            case LEFT -> x;
            case CENTER -> x + w / 2;
            case RIGHT -> x + w;
        };
        c.text(fit(c), tx, y + (h - size) / 2, size, weight, argb, align);
    }

    private String fit(Canvas c) {
        if (c.textWidth(text, size, weight) <= w) return text;
        String s = text;
        while (!s.isEmpty() && c.textWidth(s + ELLIPSIS, size, weight) > w) {
            s = s.substring(0, s.length() - 1);
        }
        return s + ELLIPSIS;
    }
}
