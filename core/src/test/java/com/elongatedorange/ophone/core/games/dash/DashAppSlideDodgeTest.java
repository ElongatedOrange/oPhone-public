package com.elongatedorange.ophone.core.games.dash;

import static com.elongatedorange.ophone.core.games.dash.DashSight.FRAMES;
import static com.elongatedorange.ophone.core.games.dash.DashSight.cut;
import static com.elongatedorange.ophone.core.games.dash.DashSight.loadout;
import static com.elongatedorange.ophone.core.games.dash.DashSight.press;
import static com.elongatedorange.ophone.core.games.dash.DashSight.scene;
import static com.elongatedorange.ophone.core.games.dash.DashSight.toLane;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.elongatedorange.ophone.core.games.GameShell;
import com.elongatedorange.ophone.core.games.dash.DashGame.Kind;
import com.elongatedorange.ophone.core.games.dash.DashGame.Obstacle;
import com.elongatedorange.ophone.core.input.GameInput;
import com.elongatedorange.ophone.core.testing.FakePhoneContext;
import com.elongatedorange.ophone.core.ui.scene.Camera;
import com.elongatedorange.ophone.core.ui.scene.Scene3D;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class DashAppSlideDodgeTest {
    @TempDir Path dir;
    private int opened;

    private static final float[] SPEEDS = {DashGame.START_SPEED, 0.6f, 0.9f, DashGame.MAX_SPEED_AFTER_NETHER};
    private static final float[] LEADS = {0.5f, 1f, 2f, 3f, 4f};
    private static final float SLIDE_LEAD = 6f;
    private static final float MOST_PITCH = 0.45f, MOST_Z = DashDirector.MAX_EYE_STEP;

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

    private static float[] face(DashGame g, int lane) {
        for (Obstacle o : g.visible()) {
            if (o.lane() != lane) continue;
            if (o.kind() == Kind.MINECART) return new float[] {o.z() - DashGame.MINECART_HALF_LENGTH, g.speed()};
            if (o.kind() == Kind.TRAIN) return new float[] {o.z(), g.speed() * (1 + o.roll())};
        }
        return null;
    }

    @Test
    void aSlideThatDodgesPastACartOrTrainNeitherHoldsNorPops() {
        List<String> failed = new ArrayList<>();
        float worstEye = 0f, worstPitch = 0f, worstZ = 0f;
        for (float speed : SPEEDS) {
            for (int kind = 0; kind < 3; kind++) {
                for (int lane : new int[] {0, 1}) {
                    for (float lead : LEADS) {
                        float z = 80f * speed;
                        Obstacle o = switch (kind) {
                            case 0 -> Obstacle.of(Kind.MINECART, lane, z + DashGame.MINECART_HALF_LENGTH);
                            case 1 -> Obstacle.train(lane, z, 2, false, false);
                            default -> Obstacle.train(lane, z * (1 + DashGame.ROLL), 2, false, true);
                        };
                        DashApp app = running(o, speed);
                        toLane(app, lane);
                        String what = new String[] {"cart", "train", "rolling train"}[kind] + " in lane " + lane
                                + " at speed " + speed + ", dodged " + lead + " ticks ahead";
                        boolean slid = false, dodged = false;
                        int after = 0;
                        float lastZ = Float.NaN, lastPitch = Float.NaN;
                        boolean wasSliding = false;
                        Camera last = null;
                        for (int tick = 0; tick < 400 && after < 20; tick++) {
                            DashGame g = app.current();
                            float[] f = face(g, lane);
                            if (!slid && f != null && f[0] > 0f && f[0] <= f[1] * SLIDE_LEAD) {
                                press(app, GameInput.SNEAK);
                                slid = true;
                            }
                            for (int fr = 0; fr < FRAMES; fr++) {
                                if (slid && !dodged && f != null && f[0] - f[1] * fr / FRAMES <= f[1] * lead) {
                                    press(app, lane == 0 ? GameInput.RIGHT : GameInput.LEFT);
                                    dodged = true;
                                }
                                Scene3D s = scene(app, fr / (float) FRAMES);
                                if (!slid) continue;
                                float rz = app.lastShown().runnerZ(), p = app.lastShown().limbs().bodyPitch();
                                String at = what + ", tick " + tick + "+" + fr + ": ";
                                if (last != null) {
                                    worstEye = Math.max(worstEye, s.camera().eye().minus(last.eye()).length());
                                    boolean both = wasSliding && app.current().sliding();
                                    if (both) worstPitch = Math.max(worstPitch, Math.abs(p - lastPitch));
                                    worstZ = Math.max(worstZ, Math.abs(rz - lastZ));
                                    String c = cut(last, s.camera());
                                    if (c != null) failed.add(at + c);
                                    if (both && Math.abs(p - lastPitch) > MOST_PITCH) failed.add(at + "the pitch steps " + lastPitch + " to " + p);
                                    if (Math.abs(rz - lastZ) > MOST_Z) failed.add(at + "the z steps " + lastZ + " to " + rz);
                                }
                                last = s.camera();
                                lastZ = rz;
                                lastPitch = p;
                                wasSliding = app.current().sliding();
                            }
                            app.tick();
                            if (dodged) after++;
                            if (app.current().offering() || app.current().over()) break;
                        }
                        if (!dodged || app.current().offering() || app.current().over()) failed.add(what + ": not dodged");
                    }
                }
            }
        }
        assertTrue(failed.isEmpty(), failed.size() + " frames (worst eye step " + worstEye + ", pitch step " + worstPitch
                + ", z step " + worstZ + "):\n" + String.join("\n", failed.subList(0, Math.min(30, failed.size()))));
    }
}
