package com.elongatedorange.ophone.core.games.dash;

import com.elongatedorange.ophone.core.games.dash.DashWorld.SetPiece;
import com.elongatedorange.ophone.core.ui.scene.Camera;
import com.elongatedorange.ophone.core.ui.scene.Vec3;
import java.util.List;

final class DashCamera {
    private static final float NEAR = 0.05f, FAR = 120f;
    static final float EYE_Y = 2.8f;
    private static final float TARGET_Y = 1.0f, EYE_BEHIND = 4.5f, TARGET_AHEAD = 6.0f;
    private static final float EYE_LIFT = 1.5f, TARGET_LIFT = 0.8f;
    private static final float FLIGHT_RISE = 4f, FLIGHT_BACK = 2f;
    static final float CHASER_RISE = 2f;
    static final float TALL_RISE = 1.75f, TALL_PULL = 0.5f;
    static final float TALL_LOOK = 1.5f;
    static final float COVER_PULL = 1f;

    static final float COVER_CLEARANCE = 0.75f;
    static final float HIGHEST_EYE = EYE_Y + EYE_LIFT * (DashGame.ROOF_Y + DashGame.LEAP_PEAK);
    static final float OPEN_COVER = HIGHEST_EYE + COVER_CLEARANCE;
    static final float LOWEST_COVER = Math.min(DashWorld.TUNNEL_COVER, DashWorld.PORTAL_COVER);
    static final float COVER_RATE = 0.3f;
    static final int COVER_LOOK_TICKS = (int) Math.ceil((OPEN_COVER - LOWEST_COVER) / COVER_RATE) + 1;
    static final float COVER_LOOK_BEHIND = 2f;
    static final float FLIGHT_FREE = 20f;

    static final float EYE_X = 0.6f, TARGET_X = 0.4f;
    static final float EYE_OUT_X = DashWorld.TRACK_CLEAR_X - 0.3f;

    static final float BEAM_HALF_X, BEAM_HALF_Z, BEAM_HIGH;
    static final float BEAM_CLEARANCE = 0.25f;
    static final float BEAM_RISE;

    static {
        float halfX = 0f, halfZ = 0f, high = 0f;
        for (Biome b : Biome.values()) {
            float[] r = DashModels.bounds(DashTheme.of(b).beam(0f, 0f));
            halfX = Math.max(halfX, Math.max(-r[0], r[3]));
            halfZ = Math.max(halfZ, Math.max(-r[2], r[5]));
            high = Math.max(high, r[4]);
        }
        BEAM_HALF_X = halfX;
        BEAM_HALF_Z = halfZ;
        BEAM_HIGH = high;
        BEAM_RISE = Math.max(0f, high + BEAM_CLEARANCE - EYE_Y);
        float half = 0f;
        float[] diamond = {Float.POSITIVE_INFINITY, 0f}, power = {Float.POSITIVE_INFINITY, 0f};
        for (int k = 0; k < 8; k++) {
            float spin = (float) (k * Math.PI / 16);
            for (int p = -1; p < PowerUp.values().length; p++) {
                float[] r = DashModels.bounds(p < 0 ? DashModels.diamond(0f, DashModels.PICKUP_HOVER, 0f, spin)
                        : DashModels.pickup(PowerUp.values()[p], 0f, DashModels.PICKUP_HOVER, 0f, spin));
                float[] span = p < 0 ? diamond : power;
                half = Math.max(half, Math.max(Math.max(-r[0], r[3]), Math.max(-r[2], r[5])));
                span[0] = Math.min(span[0], r[1]);
                span[1] = Math.max(span[1], r[4]);
            }
        }
        PICKUP_HALF = half;
        DIAMOND_SPAN = diamond;
        POWER_SPAN = power;
    }

    static final float PICKUP_HALF;
    private static final float[] DIAMOND_SPAN, POWER_SPAN;

    static boolean pickupAtTheEye(DashGame.Kind kind, float y) {
        float[] span = kind == DashGame.Kind.DIAMOND ? DIAMOND_SPAN : POWER_SPAN;
        return y + span[0] < EYE_Y && y + span[1] > EYE_Y && y + span[1] < EYE_Y + BEAM_RISE;
    }

    static final float ENTRY = DashScene.PROPS_TO - DashGame.MAX_SPEED_AFTER_NETHER;

    private DashCamera() {}

    static Camera chase(float runnerX, float runnerZ, float levelY, float jumpLift, float flight, float chaserNear,
                        float beamLift, float cover) {
        return chase(runnerX, runnerZ, levelY, jumpLift, flight, chaserNear, beamLift, cover, DashDirector.FOV_SLOW);
    }

    static Camera chase(float runnerX, float runnerZ, float levelY, float jumpLift, float flight, float chaserNear,
                        float beamLift, float cover, float fovYDegrees) {
        return chase(runnerX, runnerZ, levelY, jumpLift, flight, chaserNear, beamLift, cover, fovYDegrees, Chaser.ZOMBIE);
    }

    static Camera chase(float runnerX, float runnerZ, float levelY, float jumpLift, float flight, float chaserNear,
                        float beamLift, float cover, float fovYDegrees, Chaser chaser) {
        float[] eye = new float[2];
        eye(levelY, jumpLift, flight, chaserNear, beamLift, cover, chaser, eye);
        return new Camera(
                new Vec3(EYE_X * runnerX, eye[0], runnerZ - eye[1]),
                new Vec3(TARGET_X * runnerX, TARGET_Y + levelY + TARGET_LIFT * jumpLift,
                        runnerZ + TARGET_AHEAD - TALL_LOOK * DashChasers.back(chaser) * chaserNear),
                fovYDegrees, NEAR, FAR);
    }

    static void eye(float levelY, float jumpLift, float flight, float chaserNear, float beamLift, float cover,
                    Chaser chaser, float[] out) {
        float natural = eyeHeight(levelY, jumpLift, flight, chaserNear, beamLift, chaser);
        out[0] = Math.min(natural, cover - COVER_CLEARANCE + FLIGHT_FREE * flight);
        float tallRise = (chaserRise(chaser) - CHASER_RISE) * chaserNear;
        out[1] = -eyeZ(0f, flight) + chaserPull(chaser) * chaserNear
                + COVER_PULL * Math.min(Math.max(0f, natural - out[0]), tallRise);
    }

    static float eyeHeight(float levelY, float jumpLift, float flight, float chaserNear, float beamLift) {
        return eyeHeight(levelY, jumpLift, flight, chaserNear, beamLift, Chaser.ZOMBIE);
    }

    static float eyeHeight(float levelY, float jumpLift, float flight, float chaserNear, float beamLift, Chaser chaser) {
        float lift = Math.max(Math.max(EYE_LIFT * jumpLift, chaserRise(chaser) * chaserNear), BEAM_RISE * beamLift);
        return EYE_Y + levelY + lift + FLIGHT_RISE * flight;
    }

    static float chaserRise(Chaser chaser) {
        return DashChasers.back(chaser) > 0f ? CHASER_RISE + TALL_RISE : CHASER_RISE;
    }

    static float chaserPull(Chaser chaser) {
        return TALL_PULL * DashChasers.back(chaser);
    }

    static float mostPull(Chaser chaser) {
        return chaserPull(chaser) + COVER_PULL * (chaserRise(chaser) - CHASER_RISE);
    }

    static float eyeZ(float runnerZ, float flight) {
        return runnerZ - EYE_BEHIND - FLIGHT_BACK * flight;
    }

    static float coverAhead(DashWorld world, float eyeD, float runnerD, float speed, boolean knocked) {
        float lowest = OPEN_COVER, closing = speed + (knocked ? DashApp.KNOCK_EASE : 0f);
        List<SetPiece> pieces = world.setPieces(Math.max(0f, eyeD - COVER_LOOK_BEHIND),
                Math.max(0f, runnerD + 1f + closing * COVER_LOOK_TICKS));
        for (int i = 0, n = pieces.size(); i < n; i++) lowest = Math.min(lowest, pieces.get(i).cover());
        return lowest;
    }

    static float hazeY(Camera camera, float aspect) {
        float y = horizonY(camera, aspect);
        y = Math.min(y, highest(camera, aspect, DashSetPieces.TALLEST, ENTRY, DashSetPieces.WIDEST));
        return Math.min(y, highest(camera, aspect, DashScenery.TALLEST, ENTRY - DashScenery.MOST_BACK, DashScenery.WIDEST));
    }

    private static float highest(Camera camera, float aspect, float top, float z, float wide) {
        float y = Float.POSITIVE_INFINITY;
        for (float x : new float[] {-wide, 0f, wide}) y = Math.min(y, camera.project(new Vec3(x, top, z), aspect).y());
        return y;
    }

    static float horizonY(Camera camera, float aspect) {
        Vec3 look = camera.target().minus(camera.eye());
        Vec3 far = camera.eye().plus(new Vec3(look.x(), 0, look.z()).normalized().times(1000f));
        return Math.max(0f, Math.min(1f, camera.project(far, aspect).y()));
    }
}
