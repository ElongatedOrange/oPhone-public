package com.elongatedorange.ophone.core.phone;

import com.elongatedorange.ophone.core.ui.ImageRef;
import java.util.Locale;

public final class CameraZoom {
    public static final float MIN = 0.5f, MAX = 8f;
    public static final float UNITS_PER_NOTCH = 40f;
    public static final float STEP = 1.15f;
    static final float SNAP = 0.04f;
    static final float FOV_MIN = 1f, FOV_MAX = 140f;

    public static final CameraZoom FIXED = new CameraZoom(true);

    private final boolean fixed;
    private volatile float rear = 1f;
    private volatile float selfie = 1f;

    public CameraZoom() {
        this(false);
    }

    private CameraZoom(boolean fixed) {
        this.fixed = fixed;
    }

    public float zoom(ImageRef.Feed feed) {
        return feed == ImageRef.Feed.SELFIE ? selfie : rear;
    }

    public void scroll(ImageRef.Feed feed, float amount) {
        if (fixed || feed == null || amount == 0f || !Float.isFinite(amount)) return;
        float next = zoom(feed) * (float) Math.pow(STEP, amount / UNITS_PER_NOTCH);
        set(feed, next);
    }

    public void set(ImageRef.Feed feed, float zoom) {
        if (fixed || feed == null || !Float.isFinite(zoom)) return;
        float z = Math.max(MIN, Math.min(MAX, zoom));
        if (Math.abs(z - 1f) < SNAP) z = 1f;
        if (feed == ImageRef.Feed.SELFIE) selfie = z; else rear = z;
    }

    public void reset() {
        if (fixed) return;
        rear = 1f;
        selfie = 1f;
    }

    public String label(ImageRef.Feed feed) {
        float z = Math.round(zoom(feed) * 10f) / 10f;
        return (z == Math.rint(z) ? String.valueOf((int) z) : String.format(Locale.ROOT, "%.1f", z)) + "x";
    }

    public static float zoomedFov(float fovDeg, float zoom) {
        if (zoom == 1f || !(zoom > 0f) || !Float.isFinite(fovDeg)) return fovDeg;
        double half = Math.toRadians(fovDeg / 2.0);
        float out = (float) Math.toDegrees(2.0 * Math.atan(Math.tan(half) / zoom));
        return Math.max(FOV_MIN, Math.min(FOV_MAX, out));
    }
}
