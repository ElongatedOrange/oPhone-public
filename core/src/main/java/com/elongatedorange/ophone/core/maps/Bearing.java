package com.elongatedorange.ophone.core.maps;

public final class Bearing {
    private Bearing() {}

    public static float arrowDegrees(double fromX, double fromZ, float yaw, double toX, double toZ) {
        double dx = toX - fromX;
        double dz = toZ - fromZ;
        if (!Double.isFinite(dx) || !Double.isFinite(dz) || !Float.isFinite(yaw) || (dx == 0 && dz == 0)) {
            return 0f;
        }
        double yawTo = Math.toDegrees(Math.atan2(-dx, dz));
        double turn = (yawTo - yaw) % 360.0;
        if (turn < 0) {
            turn += 360.0;
        }
        float out = (float) turn;
        return out >= 360f ? 0f : out;
    }

    public static int blocks(double fromX, double fromZ, double toX, double toZ) {
        double distance = Math.hypot(toX - fromX, toZ - fromZ);
        if (Double.isNaN(distance)) {
            return 0;
        }
        return (int) Math.min(Integer.MAX_VALUE, Math.round(distance));
    }
}
