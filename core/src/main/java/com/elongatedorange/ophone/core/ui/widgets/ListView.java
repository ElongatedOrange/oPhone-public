package com.elongatedorange.ophone.core.ui.widgets;

import com.elongatedorange.ophone.core.ui.Canvas;
import com.elongatedorange.ophone.core.ui.Motion;
import com.elongatedorange.ophone.core.ui.Widget;
import java.util.List;

public class ListView extends Widget {
    private final List<Widget> rows;
    private float offset;
    private final Motion.Tween glide = new Motion.Tween(220f);
    private long scrolledAt;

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
        glide.target(offset);
        float ry = y - glide.value();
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
        drawThumb(c);
    }

    private void drawThumb(Canvas c) {
        if (!Motion.enabled() || scrolledAt == 0) return;
        float content = contentHeight();
        float age = (Motion.now() - scrolledAt) / 1_000_000f;
        if (content <= h || age > 1100f) return;
        float alpha = age < 700f ? 1f : 1f - (age - 700f) / 400f;
        float bar = Math.max(28f, h * h / content);
        float at = y + (h - bar) * (glide.value() / (content - h));
        c.fillRoundRect(x + w - 5f, at, 3f, bar, 1.5f, Motion.fade(0x99FFFFFF, alpha));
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
        scrolledAt = Motion.now();
        return true;
    }
}
