package com.elongatedorange.ophone.core.input;

import com.elongatedorange.ophone.core.ui.Theme;

public final class PointerMapper {
    public static final float WIDTH = Theme.SCREEN_W;
    public static final float HEIGHT = Theme.SCREEN_H;
    public static final float DEFAULT_SENSITIVITY = 0.6f;

    private final float sensitivity;
    private float x = WIDTH / 2;
    private float y = HEIGHT / 2;

    public PointerMapper() { this(DEFAULT_SENSITIVITY); }

    public PointerMapper(float sensitivity) { this.sensitivity = sensitivity; }

    public void move(double dx, double dy) {
        x = clamp(x + (float) (dx * sensitivity), WIDTH);
        y = clamp(y + (float) (dy * sensitivity), HEIGHT);
    }

    public float x() { return x; }

    public float y() { return y; }

    public void center() {
        x = WIDTH / 2;
        y = HEIGHT / 2;
    }

    private static float clamp(float v, float max) { return Math.max(0f, Math.min(max, v)); }
}
