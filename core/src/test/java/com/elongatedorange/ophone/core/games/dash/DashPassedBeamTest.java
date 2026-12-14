package com.elongatedorange.ophone.core.games.dash;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.elongatedorange.ophone.core.games.GameShell;
import com.elongatedorange.ophone.core.games.GameShell.State;
import com.elongatedorange.ophone.core.games.dash.DashGame.Kind;
import com.elongatedorange.ophone.core.games.dash.DashGame.Obstacle;
import com.elongatedorange.ophone.core.testing.FakePhoneContext;
import com.elongatedorange.ophone.core.testing.RecordingCanvas;
import com.elongatedorange.ophone.core.ui.Theme;
import com.elongatedorange.ophone.core.ui.scene.Box;
import com.elongatedorange.ophone.core.ui.scene.Camera;
import com.elongatedorange.ophone.core.ui.scene.Mat4;
import com.elongatedorange.ophone.core.ui.scene.Scene3D;
import com.elongatedorange.ophone.core.ui.scene.TextureRef;
import com.elongatedorange.ophone.core.ui.scene.Vec3;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class DashPassedBeamTest {
    private static final int TARGET = 6;
    private static final int FRAMES = 3;
    private static final int[] LEADS = {1, DashSteer.LEAD_TICKS, DashGame.SLIDE_TICKS - 1};
    private static final float[] SPEEDS = {DashGame.START_SPEED, 0.6f, 0.9f, DashGame.MAX_SPEED_AFTER_NETHER};
    private static final int GRID = 3;

    @TempDir Path dir;

    private static final int[][] FLOORS = {{6, 6, 5}, {4, 4, 3}, {2, 2, 2}, {2, 2, 2}};

    @Test
    void aPassedBeamHidesTheRunnerOnlyBriefly() {
        StringBuilder table = new StringBuilder();
        for (Biome biome : Biome.values()) {
            for (int s = 0; s < SPEEDS.length; s++) {
                for (int lane = 0; lane < DashGame.LANES; lane++) {
                    for (int l = 0; l < LEADS.length; l++) {
                        int hidden = hiddenFrames(biome, SPEEDS[s], lane, LEADS[l]);
                        table.append(biome).append(' ').append(SPEEDS[s]).append(" lane ").append(lane).append(" lead ")
                                .append(LEADS[l]).append(": ").append(hidden).append('\n');
                        assertTrue(hidden <= FLOORS[s][l] && hidden <= TARGET, "frames hidden:\n" + table);
                    }
                }
            }
        }
    }

    private int hiddenFrames(Biome biome, float speed, int lane, int lead) {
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
        float beamZ = 120f * speed;
        DashWorld w = world;
        float s0 = start;
        DashApp app = new DashApp(() -> new DashGame(List.of(Obstacle.of(Kind.LOW_BEAM, lane, beamZ)), s0, DashLoadout.STARTER, w));
        app.onOpen(new FakePhoneContext(dir.resolve(biome + "-" + speed + "-" + lane + "-" + lead)));
        assertTrue(app.onTap(GameShell.START_X, GameShell.START_Y));
        DashGame g = app.current();
        assertEquals(speed, g.speed(), 1e-4f);
        while (g.lane() < lane) g.right();
        while (g.lane() > lane) g.left();
        List<Box> look = DashThemeModels.beam(biome);
        int hidden = 0;
        boolean slid = false, passed = false;
        for (int tick = 0; tick < 200 && !passed; tick++) {
            if (!slid && beam(app.current()) != null && beam(app.current()).z() <= lead * speed) {
                app.current().slide();
                slid = true;
            }
            app.tick();
            assertEquals(State.PLAYING, app.state(), "the runner slid under the beam");
            Obstacle beam = beam(app.current());
            for (int f = 0; f < FRAMES; f++) {
                RecordingCanvas c = new RecordingCanvas();
                app.draw(c, f / (float) FRAMES);
                if (hidden(c.scenes().get(0), beam, look)) hidden++;
            }
            passed = slid && (beam == null || beam.z() < -DashGame.BEHIND_DISTANCE);
        }
        assertTrue(slid && passed, "the beam came and went");
        return hidden;
    }

    private static Obstacle beam(DashGame g) {
        for (Obstacle o : g.visible()) if (o.kind() == Kind.LOW_BEAM) return o;
        return null;
    }

    private static boolean hidden(Scene3D scene, Obstacle beam, List<Box> look) {
        List<Box> boxes = new ArrayList<>(scene.boxes());
        if (beam != null) {
            float z = Float.NaN;
            for (Box b : boxes) {
                float[] r = DashSetPiecesTest.bounds(b);
                if (beamBox(b) && r[1] < 1e-4f && r[4] > 0.9f && Math.abs(r[3] - r[0] - 0.25f) < 1e-4f) z = (r[2] + r[5]) / 2;
            }
            if (Float.isNaN(z)) return hidden(scene.camera().eye(), boxes, torso(scene));
            float x = DashScene.laneX(beam.lane()), zc = z;
            boxes.removeIf(b -> {
                float[] r = DashSetPiecesTest.bounds(b);
                return beamBox(b) && r[0] > x - 0.8f && r[3] < x + 0.8f && r[2] > zc - 0.5f && r[5] < zc + 0.5f;
            });
            Mat4 at = Mat4.translation(x, 0f, z);
            for (Box b : look) boxes.add(new Box(b.from(), b.to(), at.times(b.transform()), b.faces()));
        }
        return hidden(scene.camera().eye(), boxes, torso(scene));
    }

    private static boolean beamBox(Box b) {
        String t = DashSetPiecesTest.texture(b);
        return BEAM_TEXTURES.contains(t);
    }

    private static final java.util.Set<String> BEAM_TEXTURES = beamTextures();

    private static java.util.Set<String> beamTextures() {
        java.util.Set<String> out = new java.util.HashSet<>();
        for (Biome b : Biome.values()) for (Box box : DashThemeModels.beam(b)) out.add(DashSetPiecesTest.texture(box));
        return out;
    }

    private static List<Vec3> backGrid(Box torso, Vec3 eye) {
        List<Vec3> out = new ArrayList<>();
        Vec3 from = torso.from(), to = torso.to();
        Mat4 m = torso.transform();
        Vec3 near = m.transformPoint(new Vec3((from.x() + to.x()) / 2, (from.y() + to.y()) / 2, from.z()));
        Vec3 far = m.transformPoint(new Vec3((from.x() + to.x()) / 2, (from.y() + to.y()) / 2, to.z()));
        float z = near.minus(eye).length() < far.minus(eye).length() ? from.z() - 1e-3f : to.z() + 1e-3f;
        for (int i = 0; i < GRID; i++) {
            for (int j = 0; j < GRID; j++) {
                float u = (i + 0.5f) / GRID, v = (j + 0.5f) / GRID;
                out.add(m.transformPoint(new Vec3(from.x() + u * (to.x() - from.x()), from.y() + v * (to.y() - from.y()), z)));
            }
        }
        return out;
    }

    private static boolean hidden(Vec3 eye, List<Box> boxes, Box torso) {
        if (torso == null) return false;
        Map<Mat4, float[]> inverses = new IdentityHashMap<>();
        List<Box> solid = new ArrayList<>();
        for (Box b : boxes) {
            if (!DashSetPiecesTest.body(b) && DashSetPiecesTest.bounds(b)[4] >= 0.3f) solid.add(b);
        }
        for (Vec3 p : backGrid(torso, eye)) {
            boolean blocked = false;
            for (Box b : solid) {
                if (DashSetPiecesTest.crosses(b, eye, p, inverses)) {
                    blocked = true;
                    break;
                }
            }
            if (!blocked) return false;
        }
        return true;
    }

    private static Box torso(Scene3D scene) {
        for (Box b : scene.boxes()) {
            Vec3 size = b.to().minus(b.from());
            if (Math.abs(size.x() - 0.5f) > 1e-4f || Math.abs(size.y() - 0.75f) > 1e-4f || Math.abs(size.z() - 0.25f) > 1e-4f) continue;
            if (b.faces().values().stream().noneMatch(f -> f.texture() instanceof TextureRef.Skin)) continue;
            return b;
        }
        return null;
    }

    @Test
    void passedBeamsOnSeededRunsHideTheRunnerBriefly() {
        Map<Float, int[]> bySpeed = new TreeMap<>();
        for (long seed = 1; seed <= 6; seed++) {
            long sd = seed;
            DashApp app = new DashApp(() -> new DashGame(sd, DashLoadout.STARTER));
            app.onOpen(new FakePhoneContext(dir.resolve("s" + seed)));
            assertTrue(app.onTap(GameShell.START_X, GameShell.START_Y));
            int run = 0;
            float runSpeed = 0f;
            boolean boxed = false, behind = false;
            for (int tick = 0; tick < 9000 && app.state() == State.PLAYING; tick++) {
                DashSteer.dodge(app.current());
                app.tick();
                if (app.state() != State.PLAYING) break;
                DashGame g = app.current();
                Obstacle passing = null;
                for (Obstacle o : g.visible()) {
                    if (o.kind() == Kind.LOW_BEAM && o.lane() == g.lane() && o.z() < 1.5f && o.z() > -DashGame.BEHIND_DISTANCE) {
                        passing = o;
                    }
                }
                if (passing == null) {
                    if (runSpeed > 0f) {
                        int[] a = bySpeed.computeIfAbsent(Math.round(runSpeed * 10f) / 10f, k -> new int[7]);
                        if (behind) {
                            a[5]++;
                            a[6] = Math.max(a[6], run);
                        } else if (boxed) {
                            a[3]++;
                            a[4] = Math.max(a[4], run);
                        } else {
                            a[0]++;
                            a[1] += run;
                            a[2] = Math.max(a[2], run);
                        }
                    }
                    run = 0;
                    runSpeed = 0f;
                    continue;
                }
                if (runSpeed == 0f) {
                    boxed = boxedIn(g, passing);
                    behind = passing.z() < 0f;
                }
                runSpeed = g.speed();
                for (int f = 0; f < FRAMES; f++) {
                    RecordingCanvas c = new RecordingCanvas();
                    app.draw(c, f / (float) FRAMES);
                    Scene3D scene = c.scenes().get(0);
                    if (hidden(scene.camera().eye(), scene.boxes(), torso(scene))) run++;
                }
            }
        }
        List<String> report = new ArrayList<>();
        bySpeed.forEach((speed, a) -> report.add(speed + ": " + a[0] + " free beams, mean " + (float) a[1] / Math.max(1, a[0])
                + ", most " + a[2] + "; " + a[3] + " boxed in, most " + a[4] + "; " + a[5] + " come up behind, most " + a[6]));
        int passes = 0;
        for (Map.Entry<Float, int[]> e : bySpeed.entrySet()) {
            int[] a = e.getValue();
            float[] floor = SEEDED_FLOORS.get(e.getKey());
            assertTrue(floor != null, "a band measured: " + report);
            passes += a[0] + a[3] + a[5];
            assertTrue(a[1] <= floor[0] * a[0], "the mean frames hidden per free beam at " + e.getKey() + ": " + report);
            assertTrue(a[2] <= floor[1], "the most frames hidden by a free beam at " + e.getKey() + ": " + report);
            assertTrue(a[2] <= TARGET, "a free beam within the ruling's target at " + e.getKey() + ": " + report);
            assertTrue(a[4] <= floor[2], "the most frames hidden by a boxed-in beam at " + e.getKey() + ": " + report);
            assertTrue(a[6] <= floor[3], "the most frames hidden by a beam come up behind at " + e.getKey() + ": " + report);
        }
        assertTrue(passes > 100, "beams passed: " + report);
    }

    private static final Map<Float, float[]> SEEDED_FLOORS = Map.of(
            0.5f, new float[] {3.6f, 6, 7, 5},
            0.6f, new float[] {1.45f, 4, 5, 4},
            0.7f, new float[] {2.4f, 5, 4, 5},
            0.8f, new float[] {2.4f, 4, 3, 4},
            0.9f, new float[] {1.6f, 5, 6, 4},
            1.0f, new float[] {1.7f, 5, 6, 4});

    private static boolean boxedIn(DashGame g, Obstacle beam) {
        for (int lane = 0; lane < DashGame.LANES; lane++) {
            if (lane == beam.lane()) continue;
            boolean held = false;
            for (Obstacle o : g.visible()) {
                if (o.lane() != lane) continue;
                float from, to;
                switch (o.kind()) {
                    case LOW_BEAM, MINECART -> { from = o.z() - 1f; to = o.z() + 1f; }
                    case TRAIN -> { from = o.z(); to = o.z() + o.length(); }
                    default -> { continue; }
                }
                held |= from <= beam.z() + 1f && to >= beam.z() - 1f;
            }
            if (!held) return false;
        }
        return true;
    }

    private static final float ASPECT = (float) Theme.SCREEN_W / Theme.SCREEN_H;
    private static final int ACROSS = 36, DOWN = 78;

    @Test
    void theChaseSeesGroundToTheScreensEdges() {
        float widest = DashDirector.chaseFov(DashGame.MAX_SPEED_AFTER_NETHER, 1f);
        int cameras = 0;
        for (int quarter = 0; quarter <= 4 * (DashGame.LANES - 1); quarter++) {
            float x = DashScene.laneX(quarter / 4f);
            for (float fov = DashDirector.FOV_SLOW; fov <= widest; fov += 2f) {
                for (float level : new float[] {0f, DashGame.ROOF_Y}) {
                    for (float jump : new float[] {0f, DashGame.JUMP_PEAK, DashGame.LEAP_PEAK}) {
                        for (float lift = 0f; lift <= 1f; lift++) {
                            for (float near = 0f; near <= 1f; near++) {
                                assertGround(DashCamera.chase(x, 0f, level, jump, 0f, near, lift, Float.POSITIVE_INFINITY, fov));
                                cameras++;
                            }
                        }
                    }
                }
                for (float flight = 0.25f; flight <= 1f; flight += 0.25f) {
                    for (float level = 0f; level <= DashGame.FLIGHT_Y; level += 1f) {
                        assertGround(DashCamera.chase(x, 0f, level, 0f, flight, 0f, 0f, Float.POSITIVE_INFINITY, fov));
                        cameras++;
                    }
                }
            }
        }
        assertTrue(cameras > 2000, "cameras: " + cameras);
    }

    private static void assertGround(Camera c) {
        Vec3 f = c.target().minus(c.eye()).normalized();
        Vec3 side = f.cross(new Vec3(0f, 1f, 0f)).normalized();
        Vec3 up = side.cross(f);
        float half = (float) Math.tan(Math.toRadians(c.fovYDegrees()) / 2);
        for (int i = 0; i <= ACROSS; i++) {
            for (int j = 0; j <= DOWN; j++) {
                float sx = 2f * i / ACROSS - 1f, sy = 1f - 2f * j / DOWN;
                Vec3 d = f.plus(side.times(sx * half * ASPECT)).plus(up.times(sy * half));
                if (d.y() >= 0f) continue;
                Vec3 hit = c.eye().plus(d.times(-c.eye().y() / d.y()));
                if (hit.minus(c.eye()).length() >= DashScene.FOG_END) continue;
                float edge = DashScene.groundEdge(Math.round(hit.z()));
                assertTrue(Math.abs(hit.x()) <= edge, "the screen at (" + i + ", " + j + ") shows " + hit + ", past the ground's edge "
                        + edge + ", from " + c);
            }
        }
    }
}
