package com.elongatedorange.ophone.core.ui.widgets;

import com.elongatedorange.ophone.core.ui.Canvas;
import com.elongatedorange.ophone.core.ui.Widget;
import java.util.List;

public class ListView extends Widget {
    private final List<Widget> rows;
    private float offset;

    public ListView(List<Widget> rows) { this.rows = rows; }

    public float offset() { return offset; }

    private float contentHeight() {
        float total = 0f;
        for (Widget r : rows) total += r.h;
        return total;
    }

    private void clampOffset() {
        float max = Math.max(0f, contentHeight() - h);
        offset = Math.max(0f, Math.min(max, offset));
    }

    private void layout() {
        clampOffset();
        float ry = y - offset;
        for (Widget r : rows) {
            r.x = x;
            r.y = ry;
            r.w = w;
            ry += r.h;
        }
    }

    @Override
    public void draw(Canvas c) {
        layout();
        c.pushClip(x, y, w, h);
        for (Widget r : rows) {
            if (r.y + r.h > y && r.y < y + h) r.draw(c);
        }
        c.popClip();
    }

    @Override
    public boolean onTap(float px, float py) {
        if (!contains(px, py)) return false;
        layout();
        for (Widget r : rows) {
            if (r.contains(px, py)) return r.onTap(px, py);
        }
        return false;
    }

    @Override
    public boolean onScroll(float px, float py, float amount) {
        if (!contains(px, py)) return false;
        offset -= amount;
        clampOffset();
        return true;
    }
}
