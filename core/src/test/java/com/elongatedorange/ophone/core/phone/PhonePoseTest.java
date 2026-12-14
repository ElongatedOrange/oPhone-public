package com.elongatedorange.ophone.core.phone;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.junit.jupiter.api.Test;

class PhonePoseTest {
    private static final float FOV = 70f;
    private static final float[] ASPECTS = {4f / 3f, 16f / 9f, 21f / 9f, 32f / 9f};

    private static float[][] bodyCorners() {
        float x = PhonePose.BODY_W / 2, y = PhonePose.BODY_H / 2, z = PhonePose.BODY_D / 2;
        return new float[][] {
                {-x, -y, -z}, {x, -y, -z}, {x, y, -z}, {-x, y, -z},
                {-x, -y, z}, {x, -y, z}, {x, y, z}, {-x, y, z}};
    }

    private static float[] ndc(float[] p, float aspect) {
        float tanHalf = (float) Math.tan(Math.toRadians(FOV / 2));
        assertTrue(p[2] < 0, "point must be in front of the camera");
        return new float[] {p[0] / (-p[2] * tanHalf * aspect), p[1] / (-p[2] * tanHalf)};
    }

    private static float[][] projectedCorners(PhonePose.Pose pose, float aspect) {
        float[][] corners = bodyCorners();
        float[][] out = new float[corners.length][];
        for (int i = 0; i < corners.length; i++) {
            out[i] = ndc(pose.apply(corners[i][0], corners[i][1], corners[i][2]), aspect);
        }
        return out;
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void fullyBelowTheScreenAtRaiseZero(boolean leftMainHand) {
        for (float aspect : ASPECTS) {
            PhonePose.Pose pose = PhonePose.firstPerson(0f, 0f, aspect, FOV, leftMainHand);
            for (float[] c : projectedCorners(pose, aspect)) {
                assertTrue(c[1] < -1f, "corner y " + c[1] + " must be below the viewport at aspect " + aspect);
            }
        }
    }

    @ParameterizedTest
    @ValueSource(floats = {0f, 1f})
    void fullyOnScreenWhenRaisedForEveryAspect(float focus) {
        for (boolean left : new boolean[] {false, true}) {
            for (float aspect : ASPECTS) {
                PhonePose.Pose pose = PhonePose.firstPerson(1f, focus, aspect, FOV, left);
                for (float[] c : projectedCorners(pose, aspect)) {
                    String where = "aspect " + aspect + " focus " + focus + " left " + left;
                    assertTrue(c[0] > -1f && c[0] < 1f, "corner x " + c[0] + " off-screen, " + where);
                    assertTrue(c[1] > -1f && c[1] < 1f, "corner y " + c[1] + " off-screen, " + where);
                }
            }
        }
    }

    @Test
    void focusedScreenFillsAboutEightyPercentOfTheHeight() {
        for (float aspect : ASPECTS) {
            PhonePose.Pose pose = PhonePose.firstPerson(1f, 1f, aspect, FOV, false);
            float z = PhonePose.BODY_D / 2;
            float top = ndc(pose.apply(0, PhonePose.SCREEN_H / 2, z), aspect)[1];
            float bottom = ndc(pose.apply(0, -PhonePose.SCREEN_H / 2, z), aspect)[1];
            assertEquals(0.8f, (top - bottom) / 2f, 0.02f, "screen height fraction at aspect " + aspect);
        }
    }

    @Test
    void focusedPhoneSitsLeftOfCentreForRightHandedPlayers() {
        for (float aspect : ASPECTS) {
            assertTrue(PhonePose.firstPerson(1f, 1f, aspect, FOV, false).x() < 0f);
            assertTrue(PhonePose.firstPerson(1f, 0f, aspect, FOV, false).x() < 0f);
        }
    }

    @Test
    void leftMainHandMirrorsX() {
        float[][] progress = {{0f, 0f}, {0.5f, 0f}, {1f, 0f}, {1f, 0.4f}, {1f, 1f}};
        for (float aspect : ASPECTS) {
            for (float[] p : progress) {
                PhonePose.Pose right = PhonePose.firstPerson(p[0], p[1], aspect, FOV, false);
                PhonePose.Pose left = PhonePose.firstPerson(p[0], p[1], aspect, FOV, true);
                assertEquals(-right.x(), left.x(), 1e-6f);
                assertEquals(right.y(), left.y(), 1e-6f);
                assertEquals(right.z(), left.z(), 1e-6f);
                assertEquals(-right.yawDeg(), left.yawDeg(), 1e-6f);
                assertEquals(right.pitchDeg(), left.pitchDeg(), 1e-6f);
                assertEquals(-right.rollDeg(), left.rollDeg(), 1e-6f);
                assertEquals(right.scale(), left.scale(), 1e-6f);
                float[] r = right.apply(0.01f, 0.02f, 0.003f);
                float[] l = left.apply(-0.01f, 0.02f, 0.003f);
                assertEquals(-r[0], l[0], 1e-5f);
                assertEquals(r[1], l[1], 1e-5f);
                assertEquals(r[2], l[2], 1e-5f);
            }
        }
    }

    @Test
    void noJumpAnywhereAcrossTheProgressRange() {
        int steps = 400;
        float maxStep = 0.01f;
        for (float aspect : ASPECTS) {
            float[][][] paths = {
                    {{0f, 0f}, {1f, 0f}},
                    {{1f, 0f}, {1f, 1f}},
                    {{0f, 0f}, {1f, 1f}}};
            for (float[][] path : paths) {
                PhonePose.Pose prev = null;
                for (int i = 0; i <= steps; i++) {
                    float t = i / (float) steps;
                    float raise = path[0][0] + (path[1][0] - path[0][0]) * t;
                    float focus = path[0][1] + (path[1][1] - path[0][1]) * t;
                    PhonePose.Pose pose = PhonePose.firstPerson(raise, focus, aspect, FOV, false);
                    if (prev != null) {
                        for (float[] c : bodyCorners()) {
                            float[] a = prev.apply(c[0], c[1], c[2]);
                            float[] b = pose.apply(c[0], c[1], c[2]);
                            float d = (float) Math.sqrt(sq(a[0] - b[0]) + sq(a[1] - b[1]) + sq(a[2] - b[2]));
                            assertTrue(d < maxStep, "jump of " + d + " at t=" + t + " aspect " + aspect);
                        }
                    }
                    prev = pose;
                }
            }
        }
    }

    @Test
    void progressOutsideTheUnitRangeIsClamped() {
        assertEquals(PhonePose.firstPerson(1f, 1f, 16f / 9f, FOV, false),
                PhonePose.firstPerson(1.5f, 2f, 16f / 9f, FOV, false));
        assertEquals(PhonePose.firstPerson(0f, 0f, 16f / 9f, FOV, false),
                PhonePose.firstPerson(-1f, -1f, 16f / 9f, FOV, false));
    }

    @Test
    void screenFitsInsideTheBody() {
        assertTrue(PhonePose.SCREEN_W < PhonePose.BODY_W);
        assertTrue(PhonePose.SCREEN_H < PhonePose.BODY_H);
        assertEquals(360f / 780f, PhonePose.SCREEN_W / PhonePose.SCREEN_H, 1e-4f);
    }

    private static final float FOCUS_HEAD = (float) Math.toRadians(PhonePose.FOCUS_HEAD_PITCH_DEG);

    @Test
    void headPitchFollowsFocusWhenUpright() {
        float vanilla = -0.6f;
        assertEquals(vanilla, PhonePose.thirdPersonHeadPitch(vanilla, 0f, 0f, false), 1e-6f);
        assertEquals(FOCUS_HEAD, PhonePose.thirdPersonHeadPitch(vanilla, 1f, 0f, false), 1e-6f);
        float half = PhonePose.thirdPersonHeadPitch(vanilla, 0.5f, 0f, false);
        assertEquals((vanilla + FOCUS_HEAD) / 2, half, 1e-6f);
        assertEquals(FOCUS_HEAD, PhonePose.thirdPersonHeadPitch(vanilla, 3f, -1f, false), 1e-6f);
    }

    @Test
    void headPitchLeavesFallFlyingToVanilla() {
        float vanilla = (float) (-Math.PI / 4);
        assertEquals(vanilla, PhonePose.thirdPersonHeadPitch(vanilla, 1f, 0f, true), 0f);
        assertEquals(vanilla, PhonePose.thirdPersonHeadPitch(vanilla, 1f, 0.7f, true), 0f);
    }

    @Test
    void headPitchFadesOutWithSwimAmount() {
        float vanilla = (float) (-Math.PI / 4);
        assertEquals(vanilla, PhonePose.thirdPersonHeadPitch(vanilla, 1f, 1f, false), 1e-6f);
        assertEquals(vanilla, PhonePose.thirdPersonHeadPitch(vanilla, 1f, 2f, false), 1e-6f);
        float partway = PhonePose.thirdPersonHeadPitch(vanilla, 1f, 0.25f, false);
        assertEquals(vanilla + (FOCUS_HEAD - vanilla) * 0.75f, partway, 1e-6f);
    }

    private static float[] rotX(float a, float[] v) {
        float c = (float) Math.cos(a), s = (float) Math.sin(a);
        return new float[] {v[0], v[1] * c - v[2] * s, v[1] * s + v[2] * c};
    }

    @ParameterizedTest
    @ValueSource(floats = {0f, -0.6f, PhonePose.OUT_ARM_PITCH, (float) (-Math.PI / 2), PhonePose.FOCUS_ARM_PITCH, -2.6f})
    void thePhoneStandsUprightWhateverTheArmPitch(float armPitch) {
        float[] up = rotX(armPitch, rotX(PhonePose.uprightTilt(armPitch), new float[] {0f, 0f, -1f}));
        assertEquals(0f, up[0], 1e-5f);
        assertEquals(-1f, up[1], 1e-5f, "points straight up");
        assertEquals(0f, up[2], 1e-5f);
    }

    @Test
    void focusedArmHoldsTheHandInFrontOfTheFaceNearEyeHeight() {
        float[] hand = rotX(PhonePose.FOCUS_ARM_PITCH, new float[] {0f, 1f, 0f});
        assertTrue(hand[2] < -0.5f, "well in front");
        assertTrue(hand[1] < -0.2f && hand[1] > -0.7f, "above the shoulder, not overhead: " + hand[1]);
        assertTrue(PhonePose.FOCUS_ARM_PITCH < PhonePose.OUT_ARM_PITCH, "focused is held higher than Out");
    }

    @Test
    void selfieArmReachesAlongTheHeadsFacingJustBelowIt() {
        float level = PhonePose.selfieArmPitch(0f);
        assertEquals(-Math.PI / 2 + PhonePose.SELFIE_ARM_DROP, level, 1e-6f);
        assertEquals(level + 0.4f, PhonePose.selfieArmPitch(0.4f), 1e-6f);
        assertTrue(PhonePose.SELFIE_ARM_DROP > 0f, "below the lens, never across the face");
    }

    @Test
    void selfieArmSwingsOutToTheSideNotAcrossTheBody() {
        double yaw = -1 * PhonePose.SELFIE_ARM_SPREAD;
        double handX = -Math.sin(yaw);
        assertTrue(handX > 0.3, "well out to the side: " + handX);
        assertTrue(PhonePose.SELFIE_ARM_SPREAD < 0.9f, "still reaching forward toward the lens");
    }

    private static float sq(float v) { return v * v; }
}
