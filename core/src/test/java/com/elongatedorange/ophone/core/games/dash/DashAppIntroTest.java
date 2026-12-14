package com.elongatedorange.ophone.core.games.dash;

import static com.elongatedorange.ophone.core.games.dash.DashDirector.INTRO_CHASER_FROM;
import static com.elongatedorange.ophone.core.games.dash.DashDirector.INTRO_MINE;
import static com.elongatedorange.ophone.core.games.dash.DashDirector.INTRO_TICKS;
import static com.elongatedorange.ophone.core.games.dash.DashDirector.SKIP_BLEND;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.elongatedorange.ophone.core.games.GameShell;
import com.elongatedorange.ophone.core.games.GameShell.State;
import com.elongatedorange.ophone.core.games.dash.DashDirector.Shot;
import com.elongatedorange.ophone.core.games.dash.DashGame.Kind;
import com.elongatedorange.ophone.core.games.dash.DashGame.Obstacle;
import com.elongatedorange.ophone.core.input.GameInput;
import com.elongatedorange.ophone.core.testing.FakePhoneContext;
import com.elongatedorange.ophone.core.testing.RecordingCanvas;
import com.elongatedorange.ophone.core.ui.Theme;
import com.elongatedorange.ophone.core.ui.scene.Box;
import com.elongatedorange.ophone.core.ui.scene.Camera;
import com.elongatedorange.ophone.core.ui.scene.FaceUv;
import com.elongatedorange.ophone.core.ui.scene.Scene3D;
import com.elongatedorange.ophone.core.ui.scene.TextureRef;
import com.elongatedorange.ophone.core.ui.scene.PlayerModel.Limbs;
import com.elongatedorange.ophone.core.ui.scene.Vec3;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Supplier;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class DashAppIntroTest {
    private static final float ASPECT = (float) Theme.SCREEN_W / Theme.SCREEN_H;
    private static final int FRAMES = 3;
    private static final long SEED = 7L;

    @TempDir Path dir;
    FakePhoneContext ctx;

    @BeforeEach
    void setUp() {
        ctx = new FakePhoneContext(dir);
    }

    private DashApp running(Supplier<DashGame> games) {
        DashApp app = new DashApp(games, true);
        app.onOpen(ctx);
        assertTrue(app.onTap(GameShell.START_X, GameShell.START_Y));
        assertEquals(State.PLAYING, app.state());
        return app;
    }

    private static DashApp app() {
        return new DashApp(DashAppIntroTest::seeded, true);
    }

    private static DashGame seeded() {
        return new DashGame(SEED);
    }

    private static Scene3D scene(DashApp app, float partialTick) {
        RecordingCanvas c = new RecordingCanvas();
        app.draw(c, partialTick);
        return c.scenes().get(0);
    }

    private static void press(DashApp app, GameInput input) {
        app.onGameInput(input, true);
        app.onGameInput(input, false);
    }

    private static boolean seen(Camera c, Vec3 p) {
        if (c.view().transformPoint(p).z() >= -c.near()) return false;
        Vec3 s = c.project(p, ASPECT);
        return s.x() >= 0f && s.x() <= 1f && s.y() >= 0f && s.y() <= 1f;
    }

    private static Vec3 corner(Box b, int i) {
        return b.transform().transformPoint(new Vec3(
                (i & 1) == 0 ? b.from().x() : b.to().x(),
                (i & 2) == 0 ? b.from().y() : b.to().y(),
                (i & 4) == 0 ? b.from().z() : b.to().z()));
    }

    private static float[] bounds(Box b) {
        float[] r = {Float.MAX_VALUE, Float.MAX_VALUE, Float.MAX_VALUE, -Float.MAX_VALUE, -Float.MAX_VALUE, -Float.MAX_VALUE};
        for (int i = 0; i < 8; i++) {
            Vec3 c = corner(b, i);
            r[0] = Math.min(r[0], c.x());
            r[1] = Math.min(r[1], c.y());
            r[2] = Math.min(r[2], c.z());
            r[3] = Math.max(r[3], c.x());
            r[4] = Math.max(r[4], c.y());
            r[5] = Math.max(r[5], c.z());
        }
        return r;
    }

    private static boolean painted(Box b, String sprite) {
        for (FaceUv uv : b.faces().values()) {
            TextureRef t = uv.texture();
            if (t instanceof TextureRef.Block k && k.sprite().equals(sprite)) return true;
            if (t instanceof TextureRef.Entity e && e.path().equals(sprite)) return true;
        }
        return false;
    }

    private static List<Box> painted(Scene3D s, String sprite) {
        List<Box> out = new ArrayList<>();
        for (Box b : s.boxes()) if (painted(b, sprite)) out.add(b);
        return out;
    }

    private static void assertSameScene(Scene3D expected, Scene3D actual, float within) {
        Camera a = expected.camera(), b = actual.camera();
        assertEquals(0f, a.eye().minus(b.eye()).length(), within, "the eye: " + a.eye() + " vs " + b.eye());
        assertEquals(0f, a.target().minus(b.target()).length(), within, "the target");
        assertEquals(a.fovYDegrees(), b.fovYDegrees(), within, "the field of view");
        assertEquals(expected.boxes().size(), actual.boxes().size(), "as many boxes");
        for (int i = 0; i < expected.boxes().size(); i++) {
            Box x = expected.boxes().get(i), y = actual.boxes().get(i);
            assertEquals(x.faces(), y.faces(), "box " + i + "'s faces");
            for (int k = 0; k < 8; k++) {
                assertEquals(0f, corner(x, k).minus(corner(y, k)).length(), within, "box " + i + ", corner " + k);
            }
        }
    }

    private static void assertSameRun(DashGame expected, DashGame actual, String what) {
        assertEquals(expected.distance(), actual.distance(), 0f, what + ": distance");
        assertEquals(expected.lane(), actual.lane(), what + ": lane");
        assertEquals(expected.y(), actual.y(), 0f, what + ": height");
        assertEquals(expected.score(), actual.score(), what + ": score");
        assertEquals(expected.chaserGap(), actual.chaserGap(), 0f, what + ": chaser");
        assertEquals(expected.visible(), actual.visible(), what + ": the course");
    }

    @Test
    void introEndsExactlyWhereTheRunStarts() {
        DashApp app = running(DashAppIntroTest::seeded);
        assertEquals(Shot.INTRO, app.director().shot(), "a run opens on the intro");
        for (int i = 0; i < INTRO_TICKS - 1; i++) {
            app.tick();
            assertEquals(0f, app.current().distance(), "the world is held at tick " + i);
        }
        Scene3D last = scene(app, 0.99999f);
        app.tick();
        assertEquals(Shot.CHASE, app.director().shot(), "the intro is over after INTRO_TICKS");
        assertEquals(0f, app.current().distance(), "and the world has not moved yet");
        Scene3D first = scene(app, 0f);
        assertSameScene(first, last, 1e-3f);
        app.tick();
        assertEquals(DashGame.START_SPEED, app.current().distance(), 1e-6f, "the world's first tick");
    }

    @Test
    void theOreCracksButNeverBreaks() {
        DashApp app = running(DashAppIntroTest::seeded);
        int last = -1;
        for (int tick = 0; tick < INTRO_TICKS + 20; tick++) {
            for (int f = 0; f < FRAMES; f++) {
                Scene3D s = scene(app, f / (float) FRAMES);
                assertEquals(1, painted(s, DashModels.DIAMOND_ORE.sprite()).size(), "the ore, whole, at " + tick + "+" + f);
                int crack = -1;
                for (int stage = 0; stage <= DashCast.LAST_CRACK; stage++) {
                    if (!painted(s, DashModels.crack(stage).sprite()).isEmpty()) {
                        assertEquals(-1, crack, "one stage at a time");
                        crack = stage;
                    }
                }
                assertTrue(crack >= last && crack >= 0, "cracking on at " + tick + "+" + f + ": " + crack + " after " + last);
                last = crack;
            }
            app.tick();
        }
        assertEquals(DashCast.LAST_CRACK, last, "it is left at the last stage when the runner bolts");
    }

    @Test
    void aTapSkipsTheIntroAndDoesNotChangeLane() {
        for (float[] tap : new float[][] {{10f, 400f}, {350f, 400f}, {180f, 100f}, {180f, 700f}, {DashHud.SADDLE.x() + 1f,
                DashHud.SADDLE.y() + 1f}}) {
            DashApp app = running(DashAppIntroTest::seeded);
            for (int i = 0; i < 10; i++) {
                scene(app, 0.5f);
                app.tick();
            }
            assertTrue(app.onTap(tap[0], tap[1]));
            assertEquals(Shot.CHASE, app.director().shot(), "a tap at " + tap[0] + ", " + tap[1] + " skips the intro");
            assertEquals(1, app.current().lane(), "and does not change lane");
            assertFalse(app.current().riding(), "or ride");
            for (int i = 0; i < 5; i++) app.tick();
            assertEquals(5 * DashGame.START_SPEED, app.current().distance(), 1e-4f, "the world starts at once");
            assertEquals(1, app.current().lane());
            assertFalse(app.current().airborne() || app.current().sliding(), "no jump, no slide");
            scene(app, 0f);
            assertEquals(1f, app.lastShown().lane(), 1e-6f, "the drawn runner is back in its lane");
        }
    }

    @Test
    void aJumpSkipsTheIntroAndDoesNotJump() {
        for (GameInput input : app().gameInputs()) {
            DashApp app = running(DashAppIntroTest::seeded);
            for (int i = 0; i < 20; i++) app.tick();
            press(app, input);
            assertEquals(Shot.CHASE, app.director().shot(), input + " skips the intro");
            DashGame reference = seeded();
            for (int i = 0; i < 12; i++) {
                app.tick();
                reference.tick();
                assertSameRun(reference, app.current(), input + " then " + (i + 1) + " ticks");
            }
        }
    }

    @Test
    void skippingOnTheFirstTickWorks() {
        for (int ticks = 0; ticks <= 1; ticks++) {
            DashApp app = running(DashAppIntroTest::seeded);
            for (int i = 0; i < ticks; i++) app.tick();
            press(app, GameInput.SNEAK);
            assertEquals(Shot.CHASE, app.director().shot());
            Scene3D first = scene(app, 0f);
            assertTrue(first.camera().eye().z() < 0f, "straight onto the chase, or blending to it: " + first.camera().eye());
            DashGame reference = seeded();
            for (int i = 0; i < 30; i++) {
                app.tick();
                reference.tick();
                scene(app, 0.5f);
            }
            assertSameRun(reference, app.current(), "skipped after " + ticks + " ticks");
            assertFalse(app.current().sliding(), "the skip did not slide");
        }
    }

    @Test
    void everyRunPlaysTheIntro() {
        DashApp phone = DashApp.withLoadout(() -> DashLoadout.STARTER);
        phone.onOpen(ctx);
        assertTrue(phone.onTap(GameShell.START_X, GameShell.START_Y));
        assertEquals(Shot.INTRO, phone.director().shot());
        phone.tick();
        assertEquals(0f, phone.current().distance(), "held");
        DashApp app = running(() -> new DashGame(List.of(Obstacle.of(Kind.MINECART, 1, 3f + DashGame.MINECART_HALF_LENGTH)), 0f));
        press(app, GameInput.JUMP);
        for (int i = 0; i < 100 && app.state() == State.PLAYING; i++) app.tick();
        assertEquals(State.OVER, app.state());
        for (int i = 0; i < GameShell.OVER_GUARD_TICKS; i++) app.tick();
        assertTrue(app.onTap(GameShell.START_X, GameShell.START_Y));
        assertEquals(State.PLAYING, app.state());
        assertEquals(Shot.INTRO, app.director().shot(), "play again opens on the intro");
        for (int i = 0; i < INTRO_TICKS; i++) {
            assertEquals(0f, app.current().distance(), "held at " + i);
            app.tick();
        }
        app.tick();
        assertTrue(app.current().distance() > 0f, "then the run");
    }

    @Test
    void pausingFreezesTheIntro() {
        DashApp app = running(DashAppIntroTest::seeded);
        for (int i = 0; i < 10; i++) app.tick();
        Scene3D before = scene(app, 0f);
        app.onPause();
        assertEquals(State.PAUSED, app.state());
        for (int i = 0; i < 40; i++) app.tick();
        Scene3D paused = scene(app, 0.3f);
        assertSame(paused, scene(app, 0.9f), "the scene under the card is built once");
        assertSameScene(before, paused, 1e-5f);
        assertEquals(Shot.INTRO, app.director().shot(), "the intro waits");
        assertEquals(10, app.director().age());
        assertTrue(app.onTap(180f, 400f));
        assertEquals(State.PLAYING, app.state());
        assertEquals(Shot.INTRO, app.director().shot(), "continuing does not skip");
        assertTrue(app.onBack());
        assertEquals(State.PAUSED, app.state(), "back pauses");
        assertEquals(Shot.INTRO, app.director().shot(), "and does not skip");
        assertTrue(app.onTap(180f, 400f));
        for (int i = 10; i < INTRO_TICKS; i++) {
            assertEquals(0f, app.current().distance(), "held at " + i);
            app.tick();
        }
        app.tick();
        assertTrue(app.current().distance() > 0f, "the intro ran on from where it stopped");
    }

    @Test
    void theOreIsInViewWhileTheRunnerMines() {
        DashApp app = running(DashAppIntroTest::seeded);
        int checked = 0;
        for (int tick = 0; tick <= INTRO_MINE; tick++) {
            for (int f = 0; f < FRAMES; f++) {
                Scene3D s = scene(app, f / (float) FRAMES);
                List<Box> ore = painted(s, DashModels.DIAMOND_ORE.sprite());
                assertEquals(1, ore.size());
                float[] r = bounds(ore.get(0));
                assertEquals(DashWorld.TRACK_CLEAR_X, r[0], 1e-4f, "set into the wall beside lane 0");
                float y = (r[1] + r[4]) / 2, z = (r[2] + r[5]) / 2;
                for (Vec3 p : new Vec3[] {new Vec3(r[0], y, z), new Vec3(r[0], r[1], z), new Vec3(r[0], r[4], z)}) {
                    assertTrue(seen(s.camera(), p), "the ore in view at " + tick + "+" + f + ": " + p + " from " + s.camera());
                }
                List<Box> pick = painted(s, DashModels.DIAMOND_PICKAXE.path());
                assertEquals(1, pick.size(), "the pickaxe in hand");
                checked++;
            }
            app.tick();
        }
        assertTrue(checked > 60);
    }

    @Test
    void theRunnerIsInShotThroughoutTheIntro() {
        DashApp app = running(DashAppIntroTest::seeded);
        List<String> missed = new ArrayList<>();
        for (int tick = 0; tick < INTRO_TICKS; tick++) {
            for (int f = 0; f < FRAMES; f++) {
                Scene3D s = scene(app, f / (float) FRAMES);
                float[] r = DashModels.bounds(DashSight.withTexture(s, "skin"));
                float x = (r[0] + r[3]) / 2, z = (r[2] + r[5]) / 2;
                for (float y : new float[] {r[1], r[1] + 1.1f, r[1] + 1.9f}) {
                    if (!seen(s.camera(), new Vec3(x, y, z))) missed.add(tick + "+" + f + "@" + y);
                }
            }
            app.tick();
        }
        assertTrue(missed.isEmpty(), "the runner out of shot: " + missed);
    }

    @Test
    void theLookBackSeesTheTunnelNotTheVoid() {
        DashApp app = running(DashAppIntroTest::seeded);
        float deepest = 0f;
        int rays = 0;
        for (int tick = 0; tick < INTRO_TICKS; tick++) {
            for (int f = 0; f < FRAMES; f++) {
                Scene3D s = scene(app, f / (float) FRAMES);
                Camera c = s.camera();
                Vec3 look = c.target().minus(c.eye()).normalized();
                Vec3 right = look.cross(new Vec3(0f, 1f, 0f)).normalized(), up = right.cross(look);
                float tanV = (float) Math.tan(Math.toRadians(c.fovYDegrees() / 2)), tanH = tanV * ASPECT;
                for (int i = 0; i <= 8; i++) {
                    for (int j = 0; j <= 16; j++) {
                        Vec3 d = look.plus(right.times((i / 4f - 1f) * tanH)).plus(up.times((1f - j / 8f) * tanV)).normalized();
                        Vec3 hit = firstHit(c.eye(), d);
                        if (hit == null || hit.minus(c.eye()).length() > s.fogEnd()
                                || hit.z() > DashWorld.START_TUNNEL - DashSetPieceModels.SECTION) continue;
                        deepest = Math.min(deepest, hit.z());
                        assertTrue(inABox(s, hit), "the ray to " + hit + " at " + tick + "+" + f + " finds the tunnel, from " + c);
                        rays++;
                    }
                }
            }
            app.tick();
        }
        assertTrue(deepest < -45f, "the intro looks well back down the tunnel: " + deepest);
        assertTrue(rays > 10_000, "rays " + rays);
    }

    private static Vec3 firstHit(Vec3 eye, Vec3 d) {
        float best = Float.MAX_VALUE;
        float floor = DashSetPieceModels.Y0, wall = DashSetPieceModels.WALL_IN, roof = DashWorld.TUNNEL_COVER;
        if (d.y() < 0f) best = Math.min(best, (floor - eye.y()) / d.y());
        if (d.y() > 0f) best = Math.min(best, (roof - eye.y()) / d.y());
        if (d.x() > 0f) best = Math.min(best, (wall - eye.x()) / d.x());
        if (d.x() < 0f) best = Math.min(best, (-wall - eye.x()) / d.x());
        return best == Float.MAX_VALUE ? null : eye.plus(d.times(best));
    }

    private static boolean inABox(Scene3D s, Vec3 p) {
        float e = 0.02f;
        for (Box b : s.boxes()) {
            float[] r = bounds(b);
            if (p.x() >= r[0] - e && p.x() <= r[3] + e && p.y() >= r[1] - e && p.y() <= r[4] + e && p.z() >= r[2] - e
                    && p.z() <= r[5] + e) {
                return true;
            }
        }
        return false;
    }

    @Test
    void theRunAfterTheIntroIsTheSeedsOwn() {
        DashApp app = running(DashAppIntroTest::seeded);
        DashGame reference = seeded();
        for (int i = 0; i < INTRO_TICKS; i++) {
            scene(app, 0.5f);
            app.tick();
        }
        for (int i = 0; i < 200; i++) {
            if (i == 30) {
                press(app, GameInput.LEFT);
                reference.left();
            }
            if (i == 60) {
                press(app, GameInput.JUMP);
                reference.jump();
            }
            app.tick();
            reference.tick();
            reference.drainEvents();
            assertSameRun(reference, app.current(), "world tick " + (i + 1));
        }
    }

    @Test
    void aSkipOnAnyFrameNeverCuts() {
        float worstStep = 0f, worstTurn = 0f;
        for (long seed : new long[] {1L, 3L}) {
            for (int at = 0; at < INTRO_TICKS; at++) {
                for (int af = 0; af < FRAMES; af++) {
                    DashApp app = running(() -> new DashGame(seed));
                    Camera previous = null;
                    for (int tick = 0; tick <= at + SKIP_BLEND + 2; tick++) {
                        for (int f = 0; f < FRAMES; f++) {
                            Camera c = scene(app, f / (float) FRAMES).camera();
                            if (previous != null) {
                                float step = c.eye().minus(previous.eye()).length(), turn = turn(previous, c);
                                String where = "seed " + seed + ", skipped at " + at + "+" + af + ", frame " + tick + "+" + f;
                                assertTrue(step <= DashDirector.MAX_EYE_STEP, where + ": eye step " + step);
                                assertTrue(turn <= DashDirector.MAX_TURN, where + ": turn " + turn);
                                assertTrue(Math.abs(c.fovYDegrees() - previous.fovYDegrees()) <= DashDirector.MAX_FOV_STEP, where);
                                worstStep = Math.max(worstStep, step);
                                worstTurn = Math.max(worstTurn, turn);
                            }
                            previous = c;
                            if (tick == at && f == af) press(app, GameInput.RIGHT);
                        }
                        app.tick();
                    }
                    assertEquals(Shot.CHASE, app.director().shot());
                }
            }
        }
        assertTrue(worstStep > 0.3f && worstTurn > 5f, "measured: eye step " + worstStep + ", turn " + worstTurn);
    }

    private static float turn(Camera a, Camera b) {
        Vec3 la = a.target().minus(a.eye()).normalized(), lb = b.target().minus(b.eye()).normalized();
        return (float) Math.toDegrees(Math.acos(Math.max(-1f, Math.min(1f, la.dot(lb)))));
    }

    @Test
    void theSkipBlendMeetsNothingWhileTheLaneIsOutOfView() {
        float reach = SKIP_BLEND * DashGame.START_SPEED + 20f;
        for (long seed = 1; seed <= 1000; seed++) {
            for (DashLoadout loadout : new DashLoadout[] {DashLoadout.STARTER, DashLoadout.FULL}) {
                for (Obstacle o : new DashGame(seed, loadout).visible()) {
                    if (o.kind() == Kind.DIAMOND || o.kind() == Kind.POWER_UP) continue;
                    assertTrue(o.z() > reach, "seed " + seed + ": " + o + " within the skip blend's reach " + reach);
                }
            }
        }
        int lost = 0, frames = 0;
        for (long seed = 1; seed <= 6; seed++) {
            long s = seed;
            for (int at : new int[] {0, 5, 14, 22, 28, 33, 41, 48}) {
                DashApp app = running(() -> new DashGame(s));
                for (int i = 0; i < at; i++) {
                    for (int f = 0; f < FRAMES; f++) scene(app, f / (float) FRAMES);
                    app.tick();
                }
                press(app, GameInput.RIGHT);
                assertEquals(Shot.CHASE, app.director().shot());
                for (int tick = 0; tick <= SKIP_BLEND + 2; tick++) {
                    for (int f = 0; f < FRAMES; f++) {
                        Scene3D sc = scene(app, f / (float) FRAMES);
                        DashScene.Shown shown = app.lastShown();
                        Vec3 runner = new Vec3(DashScene.laneX(shown.lane()), shown.y(), shown.runnerZ());
                        boolean lane = true;
                        for (float z = 1f; z <= 20f; z += 1f) lane &= seen(sc.camera(), runner.plus(new Vec3(0f, 0f, z)));
                        if (!lane) {
                            lost++;
                            assertTrue(tick < SKIP_BLEND, "seed " + s + ", skipped at " + at + ": back in view after the blend");
                            for (Obstacle o : app.current().visible()) {
                                if (o.kind() == Kind.DIAMOND || o.kind() == Kind.POWER_UP) continue;
                                assertTrue(o.z() > 20f + (SKIP_BLEND - tick) * app.current().speed(), "seed " + s + ": " + o);
                            }
                        }
                        frames++;
                    }
                    app.tick();
                }
            }
        }
        assertTrue(frames > 1000, "frames " + frames + ", lost the lane in " + lost);
    }

    private static Limbs drawnLimbs(DashApp app) {
        DashCast.Frame f = app.lastCast();
        return f != null && f.runner() != null && f.runner().limbs() != null ? f.runner().limbs() : app.lastShown().limbs();
    }

    private static float drawnYaw(DashApp app) {
        DashCast.Frame f = app.lastCast();
        return f != null && f.runner() != null ? f.runner().yaw() : 0f;
    }

    private static float most(Limbs a, Limbs b) {
        float[] x = {a.head(), a.rightArm(), a.leftArm(), a.rightLeg(), a.leftLeg(), a.bodyPitch(), a.legSpread(), a.headYaw()};
        float[] y = {b.head(), b.rightArm(), b.leftArm(), b.rightLeg(), b.leftLeg(), b.bodyPitch(), b.legSpread(), b.headYaw()};
        float m = 0f;
        for (int i = 0; i < x.length; i++) m = Math.max(m, Math.abs(x[i] - y[i]));
        return m;
    }

    @Test
    void afterASkipTheRunnerTurnsSmoothly() {
        float worstTurn = 0f, worstLimb = 0f;
        for (int at = 0; at < INTRO_TICKS; at += 2) {
            for (int af = 0; af < FRAMES; af++) {
                DashApp app = running(DashAppIntroTest::seeded);
                Limbs limbs = null;
                float yaw = 0f;
                for (int tick = 0; tick <= at + DashCast.SKIP_EASE + 3; tick++) {
                    for (int f = 0; f < FRAMES; f++) {
                        scene(app, f / (float) FRAMES);
                        Limbs l = drawnLimbs(app);
                        float y = drawnYaw(app);
                        if (limbs != null) {
                            String where = "skipped at " + at + "+" + af + ", frame " + tick + "+" + f;
                            assertTrue(Math.abs(y - yaw) <= 0.45f, where + ": the body turns " + (y - yaw));
                            assertTrue(most(limbs, l) <= 0.45f, where + ": the limbs move " + most(limbs, l));
                            worstTurn = Math.max(worstTurn, Math.abs(y - yaw));
                            worstLimb = Math.max(worstLimb, most(limbs, l));
                        }
                        limbs = l;
                        yaw = y;
                        if (tick == at && f == af) press(app, GameInput.SNEAK);
                    }
                    app.tick();
                }
                assertNull(app.lastCast(), "the run's own runner once eased");
            }
        }
        assertTrue(worstTurn > 0.05f, "measured: turn " + worstTurn + ", limbs " + worstLimb);
    }

    @Test
    void aJumpRightAfterASkipShows() {
        DashApp app = running(DashAppIntroTest::seeded);
        for (int i = 0; i < 10; i++) app.tick();
        press(app, GameInput.RIGHT);
        app.tick();
        press(app, GameInput.JUMP);
        assertTrue(app.current().airborne());
        for (int i = 0; i < DashCast.SKIP_EASE; i++) app.tick();
        scene(app, 0f);
        assertTrue(app.current().airborne());
        assertEquals(0f, most(Limbs.jump(), drawnLimbs(app)), 1e-4f, "the jump's pose");
    }

    @Test
    void aSkipPutsThePickaxeAwayOverFrames() {
        DashApp app = running(DashAppIntroTest::seeded);
        for (int i = 0; i < 10; i++) app.tick();
        scene(app, 0.5f);
        press(app, GameInput.RIGHT);
        int with = 0;
        for (int tick = 0; tick < DashCast.SKIP_EASE + 2; tick++) {
            for (int f = 0; f < FRAMES; f++) if (!painted(scene(app, f / (float) FRAMES), DashModels.DIAMOND_PICKAXE.path()).isEmpty()) with++;
            app.tick();
        }
        assertTrue(with >= FRAMES * 2, "still in hand for a while after the skip: " + with + " frames");
        assertTrue(painted(scene(app, 0f), DashModels.DIAMOND_PICKAXE.path()).isEmpty(), "and then put away");
    }

    @Test
    void aSaddleRightAfterASkipEasesTheRunnerOnto()  {
        List<String> failed = new ArrayList<>();
        for (Mount m : Mount.values()) for (int at : new int[] {5, 12, 26, 33, 40}) {
            for (int after = 0; after < DashCast.SKIP_EASE; after++) {
                DashApp app = running(() -> new DashGame(SEED, DashSight.loadout(3, 0, m, Chaser.ZOMBIE)));
                for (int i = 0; i < at; i++) {
                    for (int f = 0; f < FRAMES; f++) scene(app, f / (float) FRAMES);
                    app.tick();
                }
                String what = m + ", skipped at " + at + ", the saddle " + after + " ticks on";
                Limbs limbs = null;
                float yaw = 0f, pickaxe = 0f;
                Camera last = null;
                Boolean pigAway = null;
                for (int tick = 0; tick <= after + DashDirector.MOUNT_SHOT; tick++) {
                    for (int f = 0; f < FRAMES; f++) {
                        Scene3D s = scene(app, f / (float) FRAMES);
                        Limbs l = drawnLimbs(app);
                        DashCast.Frame cast = app.lastCast();
                        float y = drawnYaw(app), p = cast != null && cast.runner() != null ? cast.runner().pickaxe() : 0f;
                        String where = what + ", frame " + tick + "+" + f;
                        if (limbs != null) {
                            if (Math.abs(y - yaw) > 0.45f) failed.add(where + ": the body turns " + (y - yaw));
                            if (most(limbs, l) > 0.45f) failed.add(where + ": the limbs move " + most(limbs, l));
                            if (Math.abs(p - pickaxe) > 0.25f) failed.add(where + ": the pickaxe goes from " + pickaxe + " to " + p);
                            String cut = DashSight.cut(last, s.camera());
                            if (cut != null) failed.add(where + ": " + cut);
                        }
                        List<Box> pig = DashSight.withTexture(s, DashSight.mountTexture(m));
                        if (pigAway == null && !pig.isEmpty()) {
                            float[] r = DashModels.bounds(pig);
                            float x = DashScene.laneX(app.lastShown().lane());
                            pigAway = Math.abs((r[0] + r[3]) / 2 - x) > 1f || (r[2] + r[5]) / 2 < -2f;
                        }
                        limbs = l;
                        yaw = y;
                        pickaxe = p;
                        last = s.camera();
                        if (tick == 0 && f == 0) press(app, GameInput.RIGHT);
                        if (tick == after && f == (after == 0 ? 0 : 1)) {
                            press(app, GameInput.FORWARD);
                            if (app.director().shot() != Shot.MOUNT) failed.add(where + ": no mount shot");
                        }
                    }
                    app.tick();
                }
                if (pigAway == null || !pigAway) failed.add(what + ": the mount popped in under the rider");
                assertTrue(app.current().riding(), what);
            }
        }
        assertTrue(failed.isEmpty(), failed.size() + ":\n" + String.join("\n", failed.subList(0, Math.min(30, failed.size()))));
    }

    @Test
    void theSaddleButtonWaitsForTheIntro() {
        DashApp app = running(() -> new DashGame(SEED, DashSight.loadout(3, 0)));
        for (int i = 0; i < 10; i++) app.tick();
        assertFalse(DashSight.calls(app, 0.5f).stream().anyMatch(s -> s.startsWith("text(3,")), "no saddle button in the intro");
        assertTrue(app.onTap(DashHud.SADDLE.x() + 5, DashHud.SADDLE.y() + 5));
        assertEquals(Shot.CHASE, app.director().shot(), "the tap skips");
        assertFalse(app.current().riding(), "and does no more");
        assertTrue(DashSight.calls(app, 0.5f).stream().anyMatch(s -> s.startsWith("text(3,")), "then the button");
    }

    private int growls() {
        return (int) ctx.played.stream().filter(s -> s.equals("dash.chaser.zombie")).count();
    }

    @Test
    void theChaserGrowlsAsItComesOn() {
        DashApp app = running(DashAppIntroTest::seeded);
        for (int i = 0; i < INTRO_CHASER_FROM - 1; i++) {
            app.tick();
            assertEquals(0, growls(), "not yet at " + (i + 1));
        }
        app.tick();
        assertEquals(1, growls(), "as it starts to walk in");
        for (int i = 0; i < 100; i++) app.tick();
        assertEquals(1, growls(), "once");
        ctx.played.clear();
        DashApp early = running(DashAppIntroTest::seeded);
        for (int i = 0; i < 5; i++) early.tick();
        press(early, GameInput.LEFT);
        assertEquals(1, growls(), "at the skip");
        for (int i = 0; i < 60; i++) early.tick();
        assertEquals(1, growls(), "and not again");
        ctx.played.clear();
        DashApp late = running(DashAppIntroTest::seeded);
        for (int i = 0; i < INTRO_CHASER_FROM + 5; i++) late.tick();
        assertEquals(1, growls());
        press(late, GameInput.LEFT);
        for (int i = 0; i < 60; i++) late.tick();
        assertEquals(1, growls(), "the skip after the walk-in does not growl again");
    }

    @Test
    void theStillSceneFollowsTheDirectorNotTheLastFrame() {
        DashApp app = running(DashAppIntroTest::seeded);
        scene(app, 0f);
        for (int i = 0; i < 12; i++) app.tick();
        app.onPause();
        Scene3D first = scene(app, 0f);
        assertSame(first, scene(app, 0f), "built once");
        int crack = DashCast.intro(12, 0f).crack();
        assertEquals(1, painted(first, DashModels.crack(crack).sprite()).size(), "the ore cracked to " + crack);
    }
}
