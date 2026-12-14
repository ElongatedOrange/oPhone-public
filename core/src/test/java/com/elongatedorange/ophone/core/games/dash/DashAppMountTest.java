package com.elongatedorange.ophone.core.games.dash;

import static com.elongatedorange.ophone.core.games.dash.DashDirector.END_TICKS;
import static com.elongatedorange.ophone.core.games.dash.DashSight.*;
import static com.elongatedorange.ophone.core.games.dash.DashDirector.MOUNT_SHOT;
import static com.elongatedorange.ophone.core.games.dash.DashDirector.REVIVE_SHOT;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.elongatedorange.ophone.core.games.GameShell;
import com.elongatedorange.ophone.core.games.GameShell.State;
import com.elongatedorange.ophone.core.games.dash.DashDirector.Shot;
import com.elongatedorange.ophone.core.games.dash.DashGame.Kind;
import com.elongatedorange.ophone.core.games.dash.DashGame.Obstacle;
import com.elongatedorange.ophone.core.input.GameInput;
import com.elongatedorange.ophone.core.testing.FakePhoneContext;
import com.elongatedorange.ophone.core.ui.Theme;
import com.elongatedorange.ophone.core.ui.scene.Box;
import com.elongatedorange.ophone.core.ui.scene.Camera;
import com.elongatedorange.ophone.core.ui.scene.Mat4;
import com.elongatedorange.ophone.core.ui.scene.Scene3D;
import com.elongatedorange.ophone.core.ui.scene.Vec3;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Supplier;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class DashAppMountTest {
    @TempDir Path dir;
    private int opened;

    private DashApp running(Supplier<DashGame> games) {
        DashApp app = new DashApp(games);
        app.onOpen(new FakePhoneContext(dir.resolve("run" + opened++)));
        assertTrue(app.onTap(GameShell.START_X, GameShell.START_Y));
        assertEquals(State.PLAYING, app.state());
        return app;
    }

    @Test
    void thePigTrotsInDuringTheMountShot() {
        int[][] setups = {{0}, {2}, {1}, {1, 2}, {1, 0}, {1, 0, 2}, {-1}, {-3}, {-2, 0, 2}};
        for (Mount m : Mount.values()) for (int[] setup : setups) {
            boolean slide = setup[0] < 0;
            int lane = slide ? -setup[0] - 1 : setup[0];
            List<Obstacle> course = new ArrayList<>();
            for (int k = 1; k < setup.length; k++) course.add(Obstacle.train(setup[k], -3f, 3, false, false));
            DashApp app = running(() -> new DashGame(course, 200f, loadout(1, 0, m, Chaser.ZOMBIE), DashWorld.flat()));
            toLane(app, lane);
            for (int i = 0; i < 4; i++) play(app);
            if (slide) {
                press(app, GameInput.SNEAK);
                play(app);
            }
            press(app, GameInput.FORWARD);
            assertEquals(Shot.MOUNT, app.director().shot(), "setup " + java.util.Arrays.toString(setup));
            assertEquals(slide, app.current().sliding());
            float runnerX = DashScene.laneX(lane);
            Float startX = null, startZ = null;
            float settled = Math.max(settledRide(app, false, m), slide ? settledRide(app, true, m) : 0f);
            for (int tick = 0; tick <= MOUNT_SHOT; tick++) {
                for (int f = 0; f < FRAMES; f++) {
                    Scene3D s = scene(app, f / (float) FRAMES);
                    List<Box> pig = withTexture(s, mountTexture(m)), runner = withTexture(s, "skin"), trains = trainBoxes(s);
                    assertFalse(pig.isEmpty(), "the pig is drawn from the shot's start");
                    float[] at = DashModels.bounds(pig);
                    float px = (at[0] + at[3]) / 2, pz = (at[2] + at[5]) / 2;
                    if (startX == null) {
                        startX = px;
                        startZ = pz;
                    }
                    String where = m + ", setup " + java.util.Arrays.toString(setup) + ", tick " + tick + "+" + f;
                    assertTrue(drawnAway(s, app.lastShown()) < 0.3f, where + ": the rider drawn away from its place, "
                            + drawnAway(s, app.lastShown()));
                    int age = app.director().age();
                    if (age >= DashDirector.MOUNT_BLEND && age < MOUNT_SHOT - DashDirector.MOUNT_BLEND) {
                        assertNull(unseen(s, app.lastShown()), where);
                    }
                    for (Box p : pig) {
                        for (Box t : trains) assertTrue(penetration(p, t) < 0.01f, where + ": the pig inside a train");
                        for (Box r : runner) {
                            assertTrue(penetration(p, r) <= settled + 0.01f, where + ": the pig inside the runner, "
                                    + penetration(p, r) + " against " + settled + " seated");
                        }
                    }
                }
                app.tick();
            }
            assertTrue(Math.abs(startX - runnerX) > 1f || startZ < -2f, "the pig came from away: " + startX + ", " + startZ);
            if (setup.length < 3) assertTrue(Math.abs(startX - runnerX) > 1f, "from beside the track: " + startX);
            Scene3D after = scene(app, 0f);
            float[] at = DashModels.bounds(withTexture(after, mountTexture(m)));
            assertEquals(runnerX, (at[0] + at[3]) / 2, 0.05f, "under the runner at the shot's end");
            assertTrue(app.current().riding());
        }
    }

    @Test
    void aMountFromTheChaseKeepsTheRunnerInView() {
        List<String> failed = new ArrayList<>();
        int frames = 0;
        for (Mount m : Mount.values()) for (int lane = 0; lane < DashGame.LANES; lane++) {
            for (int pre : new int[] {1, 2, 4, 50, 55, 57, 59, 61, 63, 65, 67, 70, 75, 100}) {
                DashApp app = running(() -> new DashGame(new ArrayList<>(), 0f, loadout(1, 0, m, Chaser.ZOMBIE)));
                toLane(app, lane);
                if (app.director().shot() == Shot.INTRO) press(app, GameInput.FORWARD);
                for (int i = 0; i < pre; i++) play(app);
                press(app, GameInput.FORWARD);
                String what = m + ", lane " + lane + ", a saddle after " + pre;
                assertEquals(Shot.MOUNT, app.director().shot(), what);
                Camera last = null;
                for (int tick = 0; tick <= MOUNT_SHOT && app.director().shot() == Shot.MOUNT; tick++) {
                    for (int f = 0; f < FRAMES; f++) {
                        Scene3D s = scene(app, f / (float) FRAMES);
                        String when = what + ", mount " + app.director().age() + "+" + f;
                        String unseen = unseen(s, app.lastShown());
                        if (unseen != null) failed.add(when + ": " + unseen);
                        if (last != null && cut(last, s.camera()) != null) failed.add(when + ": " + cut(last, s.camera()));
                        last = s.camera();
                        frames++;
                    }
                    app.tick();
                }
            }
        }
        assertTrue(failed.isEmpty(), failed.size() + " frames:\n" + String.join("\n", failed.subList(0, Math.min(30, failed.size()))));
        assertTrue(frames > 2000, "frames " + frames);
    }

    @Test
    void aRiddenMountDucksAndGetsUpSmoothly() {
        float worstGraze = 0f;
        for (float start : new float[] {0f, 15_000f}) for (Mount m : Mount.values()) {
            float[] span = duckSpan(m);
            for (float lead : new float[] {4f, 3f, 2f, 1.5f, 1f, 0.6f, 0.3f}) {
                DashApp app = running(() -> new DashGame(List.of(Obstacle.of(Kind.LOW_BEAM, 1, 60f)), start,
                        loadout(1, 0, m, Chaser.ZOMBIE), DashWorld.flat()));
                if (app.director().shot() == Shot.INTRO) press(app, GameInput.FORWARD);
                press(app, GameInput.FORWARD);
                for (int i = 0; i < MOUNT_SHOT + 2; i++) play(app);
                assertTrue(app.current().riding(), m + " ridden");
                float v = app.current().speed();
                String what = m + " at speed " + v + ", sliding " + lead + " ticks before the beam";
                float[] last = null, down = new float[4], up = new float[4], walk = new float[4];
                boolean slid = false;
                int ducked = 0, grazed = 0;
                float early = Float.NaN;
                for (int tick = 0; tick < 250 && (!slid || app.current().sliding() || app.lastShown().duck() > 0f); tick++) {
                    Obstacle beam = app.current().visible().stream().filter(o -> o.kind() == Kind.LOW_BEAM).findFirst().orElse(null);
                    for (int f = 0; f < FRAMES; f++) {
                        float before = beam == null ? Float.NaN
                                : (beam.z() - DashCamera.BEAM_HALF_Z - DashDuck.ahead(m)) / v - f / (float) FRAMES;
                        Scene3D s = scene(app, f / (float) FRAMES);
                        String when = what + ", tick " + tick + "+" + f;
                        List<Box> mount = withTexture(s, mountTexture(m)), both = new ArrayList<>(mount);
                        both.addAll(withTexture(s, "skin"));
                        float[] at = DashModels.bounds(mount);
                        float runnerZ = app.lastShown().runnerZ();
                        float[] here = {at[4] - at[1], at[5] - at[2], (at[2] + at[5]) / 2 - runnerZ, (at[1] + at[4]) / 2};
                        float[] most = !slid ? walk : app.current().sliding() ? down : up;
                        if (last != null) for (int i = 0; i < 4; i++) most[i] = Math.max(most[i], Math.abs(here[i] - last[i]));
                        last = here;
                        if (app.lastShown().duck() > 0.99f) ducked++;
                        if (slid) {
                            float in = 0f;
                            for (Box over : overTheTrack(s, app.lastShown())) for (Box b : both) in = Math.max(in, penetration(b, over));
                            if (in >= 0.01f) {
                                grazed++;
                                worstGraze = Math.max(worstGraze, in);
                                assertTrue(early < DashDuck.LEAST_TICKS + 1e-3f, when + ": into the beam by " + in + ", pressed "
                                        + early + " ticks before");
                            }
                        }
                        if (!slid && before <= lead) {
                            press(app, GameInput.SNEAK);
                            slid = true;
                            early = before;
                        }
                    }
                    app.tick();
                    assertEquals(State.PLAYING, app.state(), what + ": through, tick " + tick);
                }
                assertTrue(slid && ducked > 0, what + ": down");
                assertTrue(grazed <= 1, what + ": grazes the beam on " + grazed + " frames");
                System.out.printf("%s (%.2f): most a frame going down %s, getting up %s, of %s; grazed %d%n", what, early,
                        java.util.Arrays.toString(down), java.util.Arrays.toString(up), java.util.Arrays.toString(span), grazed);
                assertTrue(down[0] <= span[0] / 2 + strideSpread(m) + walk[0] + 0.02f, what + ": half its height in a frame "
                        + down[0] + " of " + span[0] + ", its stride moving it " + strideSpread(m) + ", walking " + walk[0]);
                for (int i = 0; i < 4; i++) {
                    assertTrue(up[i] <= DUCK_STEP * span[i] + walk[i] + 0.02f, what + ": getting up a step a frame "
                            + java.util.Arrays.toString(up) + " of " + java.util.Arrays.toString(span) + ", walking "
                            + java.util.Arrays.toString(walk));
                }
            }
        }
        System.out.printf("the deepest graze of a beam's face: %.3f%n", worstGraze);
    }

    private static final float DUCK_STEP = 0.2f, STRIDE = 0.05f;

    private static float strideSpread(Mount m) {
        float most = 0f;
        for (int i = 0; i <= 24; i++) {
            float lo = Float.MAX_VALUE, hi = -Float.MAX_VALUE;
            for (int k = -4; k <= 4; k++) {
                float[] b = DashModels.bounds(DashMounts.ducking(m, Mat4.IDENTITY, DashScene.SWING_SIZE * k / 8f, 0f, i / 24f));
                lo = Math.min(lo, b[4] - b[1]);
                hi = Math.max(hi, b[4] - b[1]);
            }
            most = Math.max(most, hi - lo);
        }
        return most;
    }

    private static float[] duckSpan(Mount m) {
        float[] lo = {Float.MAX_VALUE, Float.MAX_VALUE, Float.MAX_VALUE, Float.MAX_VALUE}, hi = new float[4];
        java.util.Arrays.fill(hi, -Float.MAX_VALUE);
        for (int i = 0; i <= 24; i++) {
            float d = i / 24f;
            float[] b = DashModels.bounds(DashMounts.ducking(m, Mat4.translation(0f, 0f, -DashMounts.seatZ(m) * (1f - d)), 0f, 0f, d));
            float[] at = {b[4] - b[1], b[5] - b[2], (b[2] + b[5]) / 2, (b[1] + b[4]) / 2};
            for (int k = 0; k < 4; k++) {
                lo[k] = Math.min(lo[k], at[k]);
                hi[k] = Math.max(hi[k], at[k]);
            }
        }
        return new float[] {hi[0] - lo[0], hi[1] - lo[1], hi[2] - lo[2], hi[3] - lo[3]};
    }

    private static List<Box> overTheTrack(Scene3D s, DashScene.Shown shown) {
        List<Box> out = new ArrayList<>();
        float x = DashScene.laneX(shown.lane());
        for (Box b : s.boxes()) {
            float[] r = DashModels.bounds(List.of(b));
            if (r[1] >= DashGame.BEAM_UNDER - 1e-3f && r[0] < x + 0.5f && r[3] > x - 0.5f && r[5] - r[2] < 2f
                    && b.faces().values().iterator().next().texture() instanceof com.elongatedorange.ophone.core.ui.scene.TextureRef.Block) {
                out.add(b);
            }
        }
        return out;
    }

    private float settledRide(DashApp app, boolean ducked, Mount m) {
        DashApp seated = running(() -> new DashGame(List.of(), 200f, loadout(1, 0, m, Chaser.ZOMBIE), DashWorld.flat()));
        toLane(seated, app.current().lane());
        press(seated, GameInput.FORWARD);
        float most = 0f;
        for (int tick = 0; tick < MOUNT_SHOT + 12; tick++) {
            if (ducked && tick == MOUNT_SHOT + 2) press(seated, GameInput.SNEAK);
            for (int f = 0; f < FRAMES; f++) {
                Scene3D s = scene(seated, f / (float) FRAMES);
                if (seated.director().shot() == Shot.MOUNT || ducked && !seated.current().sliding()) continue;
                for (Box p : withTexture(s, mountTexture(m))) for (Box r : withTexture(s, "skin")) most = Math.max(most, penetration(p, r));
            }
            seated.tick();
        }
        return most;
    }
}
