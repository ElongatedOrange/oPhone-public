package com.elongatedorange.ophone.core.phone;

public final class SelfieCamera {
    public static final float DISTANCE = 1.4f;
    public static final float WALL_MARGIN = 0.1f;
    public static final float RAY_LENGTH = DISTANCE + WALL_MARGIN;

    private SelfieCamera() {}

    public static float distance(double hitDistance) {
        if (Double.isNaN(hitDistance) || hitDistance >= RAY_LENGTH) {
            return DISTANCE;
        }
        return (float) Math.max(0.0, Math.min(DISTANCE, hitDistance - WALL_MARGIN));
    }
}
