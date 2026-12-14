package com.elongatedorange.ophone.core.ui;

import java.util.function.LongSupplier;

public final class Motion {
    public enum Nav { NONE, PUSH, POP, FADE }

    private static LongSupplier nanos;
    private static Nav requested = Nav.NONE;

    private Motion() {}

    public static void enable(LongSupplier clock) {
        nanos = clock;
    }

    public static void disable() {
        nanos = null;
        requested = Nav.NONE;
    }

    public static boolean enabled() {
        return nanos != null;
    }

    public static long now() {
        return nanos == null ? 0L : nanos.getAsLong();
    }

    public static void push() {
        if (enabled()) requested = Nav.PUSH;
    }

    public static void pop() {
        if (enabled()) requested = Nav.POP;
    }

    public static void fade() {
        if (enabled()) requested = Nav.FADE;
    }

    public static Nav takeRequest() {
        Nav r = requested;
        requested = Nav.NONE;
        return r;
    }

    public static float easeOut(float t) {
        float u = 1f - clamp(t);
        return 1f - u * u * u * u;
    }

    public static float easeInOut(float t) {
        float c = clamp(t);
        return c < 0.5f ? 4f * c * c * c : 1f - (float) Math.pow(-2f * c + 2f, 3) / 2f;
    }

    public static float clamp(float t) {
        return Math.max(0f, Math.min(1f, t));
    }

    public static float lerp(float a, float b, float t) {
        return a + (b - a) * t;
    }

    public static int fade(int argb, float alpha) {
        int a = Math.round((argb >>> 24) * clamp(alpha));
        return (a << 24) | (argb & 0x00FFFFFF);
    }

    public static int mix(int a, int b, float t) {
        float c = clamp(t);
        int out = 0;
        for (int shift = 0; shift <= 24; shift += 8) {
            int ca = (a >>> shift) & 0xFF, cb = (b >>> shift) & 0xFF;
            out |= Math.round(ca + (cb - ca) * c) << shift;
        }
        return out;
    }

    public static final class Tween {
        private final float millis;
        private float from, to;
        private long start;
        private boolean set;

        public Tween(float millis) {
            this.millis = millis;
        }

        public void snap(float value) {
            from = to = value;
            set = true;
        }

        public void target(float value) {
            if (!set || !enabled()) {
                snap(value);
                return;
            }
            if (value == to) return;
            from = value();
            to = value;
            start = now();
        }

        public float target() {
            return to;
        }

        public float value() {
            if (!enabled() || from == to) return to;
            float t = (now() - start) / (millis * 1_000_000f);
            if (t >= 1f) {
                from = to;
                return to;
            }
            return lerp(from, to, easeOut(t));
        }

        public boolean moving() {
            return enabled() && value() != to;
        }
    }
}
