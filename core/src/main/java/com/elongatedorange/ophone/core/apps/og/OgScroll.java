package com.elongatedorange.ophone.core.apps.og;

import com.elongatedorange.ophone.core.ui.Canvas;
import com.elongatedorange.ophone.core.ui.Motion;
import com.elongatedorange.ophone.core.ui.Theme;

final class OgScroll {
    private final Motion.Tween glide = new Motion.Tween(220f);
    private float offset;
    private float max;
    private long scrolledAt;

    float offset() {
        return offset;
    }

    float max() {
        return max;
    }

    float shown(float limit) {
        max = Math.max(0f, limit);
        offset = Math.max(0f, Math.min(max, offset));
        glide.target(offset);
        return glide.value();
    }

    void by(float amount) {
        offset = Math.max(0f, Math.min(max, offset - amount));
        scrolledAt = Motion.now();
    }

    void reset() {
        offset = 0f;
        glide.snap(0f);
    }

    void thumb(Canvas c, float y, float h, float content) {
        if (!Motion.enabled() || scrolledAt == 0 || content <= h) {
            return;
        }
        float age = (Motion.now() - scrolledAt) / 1_000_000f;
        if (age > 1100f) {
            return;
        }
        float alpha = age < 700f ? 1f : 1f - (age - 700f) / 400f;
        float bar = Math.max(28f, h * h / content);
        float at = y + (h - bar) * (glide.value() / (content - h));
        c.fillRoundRect(Theme.SCREEN_W - 5f, at, 3f, bar, 1.5f, Motion.fade(0x99FFFFFF, alpha));
    }
}
