package com.elongatedorange.ophone.core.phone;

import com.elongatedorange.ophone.core.ui.Theme;

public final class PhonePose {
    public static final float BODY_W = 0.080f;
    public static final float BODY_H = 0.16f;
    public static final float BODY_D = 0.009f;
    public static final float SCREEN_W = 0.069f;
    public static final float SCREEN_H = SCREEN_W * Theme.SCREEN_H / Theme.SCREEN_W;

    private static final float DISTANCE = 0.5f;
    private static final float MARGIN = 0.1f;

    private static final float OUT_FILL = 0.5f;
    private static final float OUT_YAW = 14f;
    private static final float OUT_PITCH = -12f;
    private static final float OUT_ROLL = -4f;
    private static final float FOCUS_FILL = 0.8f;
    private static final float FOCUS_X = -0.42f;

    public static final float FOCUS_HEAD_PITCH_DEG = 12f;

    public static final float THIRD_PERSON_SCALE = 2.0f;

    public static final float OUT_ARM_PITCH = -1.25f;
    public static final float FOCUS_ARM_PITCH = -2.0f;
    public static final float OUT_ARM_YAW = 0.35f;
    public static final float FOCUS_ARM_YAW = 0.45f;

    public static final float SELFIE_ARM_DROP = 0.1f;
    public static final float SELFIE_ARM_SPREAD = 0.5f;

    private PhonePose() {}

    public static float uprightTilt(float armPitchRad) {
        return (float) (-Math.PI / 2) - armPitchRad;
    }

    public static float selfieArmPitch(float headPitchRad) {
        return (float) (-Math.PI / 2) + headPitchRad + SELFIE_ARM_DROP;
    }

    public static float thirdPersonHeadPitch(float vanillaRad, float focus, float swimAmount, boolean fallFlying) {
        if (fallFlying) return vanillaRad;
        float upright = 1f - Math.clamp(swimAmount, 0f, 1f);
        float w = smooth(focus) * upright;
        return vanillaRad + ((float) Math.toRadians(FOCUS_HEAD_PITCH_DEG) - vanillaRad) * w;
    }

    public record Pose(float x, float y, float z, float yawDeg, float pitchDeg, float rollDeg, float scale) {
        public float[] apply(float px, float py, float pz) {
            double sx = px * scale, sy = py * scale, sz = pz * scale;
            double r = Math.toRadians(rollDeg);
            double x1 = sx * Math.cos(r) - sy * Math.sin(r);
            double y1 = sx * Math.sin(r) + sy * Math.cos(r);
            double p = Math.toRadians(pitchDeg);
            double y2 = y1 * Math.cos(p) - sz * Math.sin(p);
            double z2 = y1 * Math.sin(p) + sz * Math.cos(p);
            double w = Math.toRadians(yawDeg);
            double x3 = x1 * Math.cos(w) + z2 * Math.sin(w);
            double z3 = -x1 * Math.sin(w) + z2 * Math.cos(w);
            return new float[] {(float) (x3 + x), (float) (y2 + y), (float) (z3 + z)};
        }
    }

    public static Pose firstPerson(float raise, float focus, float aspect, float fovYDeg, boolean leftMainHand) {
        float tanHalf = (float) Math.tan(Math.toRadians(fovYDeg / 2));
        Params out = outPose(aspect, tanHalf);
        Params hidden = new Params(out.cx, -1f - bodyHalfHeight(out.fill) * 1.3f - MARGIN, out.fill,
                out.yaw, out.pitch, out.roll);
        Params focused = focusedPose(aspect);
        Params p = hidden.lerp(out, smooth(raise)).lerp(focused, smooth(focus));
        return toPose(p, tanHalf, leftMainHand ? -1f : 1f);
    }

    private static Pose toPose(Params p, float tanHalf, float mirror) {
        float unit = DISTANCE * tanHalf;
        float scale = 2f * p.fill * unit / (SCREEN_H + p.fill * tanHalf * BODY_D);
        return new Pose(mirror * p.cx * unit, p.cy * unit, -DISTANCE, mirror * p.yaw, p.pitch, mirror * p.roll, scale);
    }

    private static Params outPose(float aspect, float tanHalf) {
        float fill = fitFill(OUT_FILL, aspect);
        float cx = -aspect + MARGIN + bodyHalfWidth(fill);
        float cy = -1f + MARGIN + bodyHalfHeight(fill);
        for (int i = 0; i < 6; i++) {
            Pose pose = toPose(new Params(cx, cy, fill, OUT_YAW, OUT_PITCH, OUT_ROLL), tanHalf, 1f);
            float minX = Float.MAX_VALUE, minY = Float.MAX_VALUE;
            for (int c = 0; c < 8; c++) {
                float[] v = pose.apply(
                        (c & 1) == 0 ? -BODY_W / 2 : BODY_W / 2,
                        (c & 2) == 0 ? -BODY_H / 2 : BODY_H / 2,
                        (c & 4) == 0 ? -BODY_D / 2 : BODY_D / 2);
                minX = Math.min(minX, v[0] / (-v[2] * tanHalf));
                minY = Math.min(minY, v[1] / (-v[2] * tanHalf));
            }
            cx += (-aspect + MARGIN) - minX;
            cy += (-1f + MARGIN) - minY;
        }
        return new Params(cx, cy, fill, OUT_YAW, OUT_PITCH, OUT_ROLL);
    }

    private static Params focusedPose(float aspect) {
        float fill = fitFill(FOCUS_FILL, aspect);
        float halfW = bodyHalfWidth(fill);
        float minX = -aspect + MARGIN + halfW;
        float maxX = aspect - MARGIN - halfW;
        float cx = Math.min(Math.max(FOCUS_X, minX), Math.max(minX, maxX));
        return new Params(cx, 0f, fill, 0f, 0f, 0f);
    }

    private static float fitFill(float fill, float aspect) {
        float maxHalfW = aspect - 2 * MARGIN;
        float halfWPerFill = bodyHalfWidth(1f);
        return Math.max(0.05f, Math.min(fill, maxHalfW / halfWPerFill / 1.15f));
    }

    private static float bodyHalfHeight(float fill) { return fill * BODY_H / SCREEN_H; }

    private static float bodyHalfWidth(float fill) { return bodyHalfHeight(fill) * BODY_W / BODY_H; }

    private static float smooth(float t) {
        float c = Math.clamp(t, 0f, 1f);
        return c * c * (3f - 2f * c);
    }

    private record Params(float cx, float cy, float fill, float yaw, float pitch, float roll) {
        Params lerp(Params to, float t) {
            return new Params(mix(cx, to.cx, t), mix(cy, to.cy, t), mix(fill, to.fill, t),
                    mix(yaw, to.yaw, t), mix(pitch, to.pitch, t), mix(roll, to.roll, t));
        }

        private static float mix(float a, float b, float t) { return a + (b - a) * t; }
    }
}
