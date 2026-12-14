package com.elongatedorange.ophone.core.games.dash;

import static com.elongatedorange.ophone.core.games.dash.DashDirector.END_TICKS;
import static com.elongatedorange.ophone.core.games.dash.DashSight.FRAMES;
import static com.elongatedorange.ophone.core.games.dash.DashSight.loadout;
import static com.elongatedorange.ophone.core.games.dash.DashSight.penetration;
import static com.elongatedorange.ophone.core.games.dash.DashSight.press;
import static com.elongatedorange.ophone.core.games.dash.DashSight.runners;
import static com.elongatedorange.ophone.core.games.dash.DashSight.scene;
import static com.elongatedorange.ophone.core.games.dash.DashSight.toLane;
import static com.elongatedorange.ophone.core.games.dash.DashSight.withTexture;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.elongatedorange.ophone.core.games.GameShell;
import com.elongatedorange.ophone.core.games.dash.DashGame.Kind;
import com.elongatedorange.ophone.core.games.dash.DashGame.Obstacle;
import com.elongatedorange.ophone.core.input.GameInput;
import com.elongatedorange.ophone.core.testing.FakePhoneContext;
import com.elongatedorange.ophone.core.ui.scene.Box;
import com.elongatedorange.ophone.core.ui.scene.Scene3D;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class DashAppSlideCrashTest {
    @TempDir Path dir;
    private int opened;

    private static final float[] SPEEDS = {DashGame.START_SPEED, 0.6f, 0.9f, DashGame.MAX_SPEED_AFTER_NETHER};
    private static final float[] LEADS = {8f, 5f, 3f, 1.5f};
    private static final float MOST_STEP = DashDirector.MAX_EYE_STEP;

    private DashApp running(Obstacle o, float speed) {
        DashWorld world;
        float start;
        if (speed > DashGame.MAX_SPEED) {
            world = new DashWorld(1L);
            start = Math.max(world.firstExitPortalEnd() + 100f, 6000f);
            while (!world.setPieces(start - 80f, start + 200f).isEmpty()) start += 50f;
        } else {
            world = DashWorld.flat();
            start = (speed - DashGame.START_SPEED) / DashGame.SPEED_STEP * DashGame.SPEED_STEP_DISTANCE + 1f;
        }
        DashWorld w = world;
        float s0 = start;
        DashApp app = new DashApp(() -> new DashGame(List.of(o), s0, loadout(0, 1), w));
        app.onOpen(new FakePhoneContext(dir.resolve("run" + opened++)));
        assertTrue(app.onTap(GameShell.START_X, GameShell.START_Y));
        assertTrue(Math.abs(app.current().speed() - speed) < 1e-4f, "speed " + app.current().speed());
        return app;
    }

    private static float[] face(DashGame g) {
        for (Obstacle o : g.visible()) {
            if (o.lane() != g.lane()) continue;
            if (o.kind() == Kind.MINECART) return new float[] {o.z() - DashGame.MINECART_HALF_LENGTH, g.speed()};
            if (o.kind() == Kind.TRAIN) return new float[] {o.z(), g.speed() * (1 + o.roll())};
        }
        return null;
    }

    private static List<Box> solids(Scene3D s) {
        List<Box> out = new ArrayList<>();
        for (Box b : s.boxes()) {
            String t = DashSetPiecesTest.texture(b);
            if (runners(b) || t.contains("zombie") || DashSetPiecesTest.bounds(b)[4] < 0.1f) continue;
            out.add(b);
        }
        return out;
    }

    private static boolean near(Box a, float[] r) {
        float[] q = DashSetPiecesTest.bounds(a);
        return q[0] < r[3] && q[3] > r[0] && q[1] < r[4] && q[4] > r[1] && q[2] < r[5] && q[5] > r[2];
    }

    @Test
    void aSlidingRunnerIsNeverDrawnInWhatItSlidesInto() {
        List<String> failed = new ArrayList<>();
        int crashes = 0;
        float worstStep = 0f;
        for (float speed : SPEEDS) {
            for (Kind kind : new Kind[] {Kind.MINECART, Kind.TRAIN}) {
                for (boolean rolling : new boolean[] {false, true}) {
                    if (rolling && kind != Kind.TRAIN) continue;
                    for (int lane : new int[] {0, 1}) {
                        for (float lead : LEADS) {
                            float z = 80f * speed;
                            Obstacle o = kind == Kind.MINECART ? Obstacle.of(Kind.MINECART, lane, z + DashGame.MINECART_HALF_LENGTH)
                                    : Obstacle.train(lane, rolling ? z * (1 + DashGame.ROLL) : z, 2, false, rolling);
                            DashApp app = running(o, speed);
                            toLane(app, lane);
                            String what = (rolling ? "rolling " : "") + kind + " in lane " + lane + " at speed " + speed
                                    + ", slid " + lead + " ticks ahead";
                            boolean slid = false;
                            float lastZ = Float.NaN;
                            int afterEnd = -1;
                            for (int tick = 0; tick < 400 && afterEnd < END_TICKS - 1; tick++) {
                                DashGame g = app.current();
                                float[] f = face(g);
                                if (!slid && f != null && f[0] > 0f && f[0] <= f[1] * lead) {
                                    press(app, GameInput.SNEAK);
                                    slid = true;
                                }
                                for (int fr = 0; fr < FRAMES; fr++) {
                                    Scene3D s = scene(app, fr / (float) FRAMES);
                                    if (!slid) continue;
                                    float rz = app.lastShown().runnerZ();
                                    if (!Float.isNaN(lastZ)) {
                                        worstStep = Math.max(worstStep, Math.abs(rz - lastZ));
                                        if (Math.abs(rz - lastZ) > MOST_STEP) {
                                            failed.add(what + ", tick " + tick + "+" + fr + ": the runner's z steps " + lastZ + " to " + rz);
                                        }
                                    }
                                    lastZ = rz;
                                    List<Box> skin = withTexture(s, "skin");
                                    float[] r = DashModels.bounds(skin);
                                    for (Box b : solids(s)) {
                                        if (!near(b, r)) continue;
                                        for (Box k : skin) {
                                            float p = penetration(b, k);
                                            if (p > 0.01f) {
                                                failed.add(what + ", " + app.director().shot() + " tick " + tick + "+" + fr
                                                        + ": the runner " + p + " inside " + DashSetPiecesTest.texture(b));
                                                break;
                                            }
                                        }
                                    }
                                }
                                app.tick();
                                if (afterEnd >= 0 || app.current().offering() || app.current().over()) afterEnd++;
                            }
                            assertTrue(app.current().offering() && app.current().sliding(), what + ": crashed sliding");
                            crashes++;
                        }
                    }
                }
            }
        }
        assertTrue(failed.isEmpty(), failed.size() + " frames:\n" + String.join("\n", failed.subList(0, Math.min(30, failed.size()))));
        assertTrue(crashes == SPEEDS.length * 3 * 2 * LEADS.length, "crashes " + crashes + ", worst step " + worstStep);
    }
}
