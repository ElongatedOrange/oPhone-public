package com.elongatedorange.ophone.core.games.dash;

import static com.elongatedorange.ophone.core.games.dash.DashWorld.TRACK_CLEAR_X;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.elongatedorange.ophone.core.games.GameShell;
import com.elongatedorange.ophone.core.games.GameShell.State;
import com.elongatedorange.ophone.core.games.dash.DashScene.Shown;
import com.elongatedorange.ophone.core.games.dash.DashWorld.SetPiece;
import com.elongatedorange.ophone.core.games.dash.DashWorld.SetPiece.Kind;
import com.elongatedorange.ophone.core.testing.FakePhoneContext;
import com.elongatedorange.ophone.core.testing.RecordingCanvas;
import com.elongatedorange.ophone.core.ui.scene.Box;
import com.elongatedorange.ophone.core.ui.scene.Mat4;
import com.elongatedorange.ophone.core.ui.scene.Scene3D;
import com.elongatedorange.ophone.core.ui.scene.TextureRef;
import com.elongatedorange.ophone.core.ui.scene.Vec3;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

class DashSetPiecesTest {
    private static final float EPS = 1e-3f;
    private static final float Y0 = -1f / 16f;
    private static final long[] SEEDS = {1L, 3L, 7L, 42L, 2026L};
    private static final float SCAN = 20_000f;
    private static final TextureRef OBSIDIAN = new TextureRef.Block("minecraft:block/obsidian");
    private static final TextureRef PORTAL_RING = new TextureRef.Block("minecraft:block/purple_concrete");

    static float[] bounds(Box b) {
        return DashModels.bounds(List.of(b));
    }

    private static List<Box> whole(DashWorld world, SetPiece p) {
        return at(world, p, 0f);
    }

    private static List<Box> at(DashWorld world, SetPiece p, float z) {
        List<Box> out = new ArrayList<>();
        DashSetPieces.boxes(p, DashSetPieces.biomeOf(world, p), z, -1e6f, 1e6f, out);
        return out;
    }

    private static boolean painted(Box b, TextureRef texture) {
        return b.faces().values().stream().anyMatch(f -> f.texture().equals(texture));
    }

    @Test
    void setPiecesKeepClearOfTheTrackBelowTheirCover() {
        Map<Kind, Integer> seen = new EnumMap<>(Kind.class);
        int checked = 0;
        for (long seed : SEEDS) {
            DashWorld world = new DashWorld(seed);
            for (SetPiece p : world.setPieces(0f, SCAN)) {
                List<Box> boxes = whole(world, p);
                assertFalse(boxes.isEmpty(), "seed " + seed + ": " + p + " draws something");
                seen.merge(p.kind(), 1, Integer::sum);
                float length = p.to() - p.from(), pad = DashSetPieces.pad(p.kind());
                for (Box b : boxes) {
                    float[] r = bounds(b);
                    boolean beside = r[0] >= TRACK_CLEAR_X - EPS || r[3] <= -TRACK_CLEAR_X + EPS;
                    boolean above = r[1] >= p.cover() - EPS;
                    assertTrue(beside || above, "seed " + seed + ": " + p + " has a box over the track at x "
                            + r[0] + ".." + r[3] + ", y " + r[1] + ".." + r[4]);
                    assertTrue(r[2] >= -pad - EPS && r[5] <= length + pad + EPS, "seed " + seed + ": " + p
                            + " has a box at z " + r[2] + ".." + r[5] + ", outside its span and pad " + pad);
                    checked++;
                }
            }
        }
        assertEquals(EnumSet.allOf(Kind.class), seen.keySet(), "every kind is drawn: " + seen);
        assertTrue(checked > 50_000, "boxes checked: " + checked);
    }

    @Test
    void aPortalLeavesTheMiddleOpen() {
        int portals = 0;
        for (long seed : SEEDS) {
            DashWorld world = new DashWorld(seed);
            for (SetPiece p : world.setPieces(0f, SCAN)) {
                if (p.kind() != Kind.PORTAL_IN && p.kind() != Kind.PORTAL_OUT) continue;
                portals++;
                List<Box> boxes = whole(world, p);
                int left = 0, right = 0, top = 0;
                for (Box b : boxes) {
                    float[] r = bounds(b);
                    boolean middle = r[0] < TRACK_CLEAR_X - EPS && r[3] > -TRACK_CLEAR_X + EPS
                            && r[1] < p.cover() - EPS && r[4] > Y0 + EPS;
                    assertFalse(middle, p + " has a box in its opening at x " + r[0] + ".." + r[3] + ", y " + r[1]);
                    if (!painted(b, PORTAL_RING)) continue;
                    if (r[0] >= TRACK_CLEAR_X - EPS && r[3] <= TRACK_CLEAR_X + 0.5f + EPS) right++;
                    else if (r[3] <= -TRACK_CLEAR_X + EPS && r[0] >= -TRACK_CLEAR_X - 0.5f - EPS) left++;
                    else if (r[1] >= p.cover() - EPS && r[4] <= p.cover() + 0.5f + EPS) top++;
                    else throw new AssertionError(p + " has a ring particle away from the frame's edge: x " + r[0] + ", y " + r[1]);
                }
                assertTrue(left >= 8 && right >= 8 && top >= 6, p + ": ring particles " + left + ", " + right + ", " + top);
                for (float x = -TRACK_CLEAR_X; x <= TRACK_CLEAR_X; x += 0.25f) {
                    float fx = x;
                    assertTrue(boxes.stream().anyMatch(b -> {
                        float[] r = bounds(b);
                        return painted(b, OBSIDIAN) && r[1] >= p.cover() - EPS && r[0] <= fx + EPS && r[3] >= fx - EPS;
                    }), p + ": the frame's top spans x " + x);
                }
            }
        }
        assertTrue(portals >= 10, "portals checked: " + portals);
    }

    private record Key(int x0, int y0, int z0, int x1, int y1, int z1, int faces) {
        static Key of(float[] r, float dz, Box b) {
            return new Key(q(r[0]), q(r[1]), q(r[2] + dz), q(r[3]), q(r[4]), q(r[5] + dz), b.faces().hashCode());
        }

        private static int q(float v) { return Math.round(v * 256f); }
    }

    @Test
    void setPiecesFirstAppearFullyFogged() {
        Vec3 eye = DashCamera.chase(0f, 0f, 0f, 0f, 0f, 0f, 0f, Float.POSITIVE_INFINITY).eye();
        float tick = DashGame.MAX_SPEED_AFTER_NETHER;
        int totalAppeared = 0, totalDropped = 0;
        for (long seed : new long[] {1L, 7L}) {
            DashWorld world = new DashWorld(seed);
            for (float step : new float[] {tick, 0.37f}) {
                float scan = step == tick ? 5000f : 1500f;
                Map<Key, float[]> before = new HashMap<>();
                int appeared = 0, dropped = 0;
                for (float runner = 0f; runner < scan; runner += step) {
                    List<Box> boxes = new ArrayList<>();
                    DashScene.setPieceBoxes(world, runner, eye.z(), boxes);
                    Map<Key, float[]> now = new HashMap<>();
                    for (Box b : boxes) {
                        float[] r = bounds(b);
                        Key k = Key.of(r, runner, b);
                        now.put(k, r);
                        if (before.containsKey(k) || runner == 0f) continue;
                        appeared++;
                        float dx = Math.max(0f, Math.max(r[0] - eye.x(), eye.x() - r[3]));
                        float dy = Math.max(0f, Math.max(r[1] - eye.y(), eye.y() - r[4]));
                        float dz = Math.max(0f, r[2] - eye.z());
                        assertTrue(Math.sqrt(dx * dx + dy * dy + dz * dz) >= DashScene.FOG_END, "seed " + seed
                                + ": a box at z " + r[2] + ".." + r[5] + " (runner " + runner + ") is in the fog when it appears");
                    }
                    for (Map.Entry<Key, float[]> e : before.entrySet()) {
                        if (now.containsKey(e.getKey())) continue;
                        dropped++;
                        float maxZ = e.getValue()[5] - step;
                        assertTrue(maxZ <= eye.z() + EPS, "seed " + seed + ": a box dropped at z ..." + maxZ
                                + " (runner " + runner + "), before it is behind the eye");
                    }
                    before = now;
                }
                totalAppeared += appeared;
                totalDropped += dropped;
            }
        }
        assertTrue(totalAppeared > 2000 && totalDropped > 2000, "appeared " + totalAppeared + ", dropped " + totalDropped);
    }

    @Test
    void everyBiomeSeamIsFramed() {
        int seams = 0;
        for (long seed : SEEDS) {
            DashWorld world = new DashWorld(seed);
            for (DashWorld.Region r = world.regionAt(0f); r.to() < SCAN; r = world.regionAt(r.to())) {
                float b = r.to();
                SetPiece passage = null;
                for (SetPiece p : world.setPieces(b - 10f, b + 10f)) {
                    boolean at = switch (p.kind()) {
                        case GATEWAY -> Math.abs((p.from() + p.to()) / 2 - b) < 0.01f;
                        case PORTAL_IN -> Math.abs(p.to() - b) < 0.01f;
                        case PORTAL_OUT -> Math.abs(p.from() - b) < 0.01f;
                        default -> false;
                    };
                    if (at) passage = p;
                }
                assertNotNull(passage, "seed " + seed + ": a gateway or portal at " + b);
                List<Box> boxes = at(world, passage, passage.from() - b);
                float seam = (float) Math.ceil(b) - 0.5f - b;
                for (int side = -1; side <= 1; side += 2) {
                    for (float x = TRACK_CLEAR_X; x <= DashScene.GROUND_EDGE; x += 0.25f) {
                        for (float z : new float[] {0f, seam}) {
                            float px = side * x;
                            boolean covered = boxes.stream().anyMatch(box -> {
                                float[] q = bounds(box);
                                return q[0] <= px + EPS && q[3] >= px - EPS && q[1] <= 0.25f && q[4] >= 0.25f
                                        && q[2] <= z + EPS && q[5] >= z - EPS;
                            });
                            assertTrue(covered, "seed " + seed + ": the seam at " + b + " (" + passage.kind()
                                    + ") is open at x " + px + ", z " + z);
                        }
                    }
                }
                seams++;
            }
        }
        assertTrue(seams > 100, "seams checked: " + seams);
    }

    private static final float NEAR = 20f;
    private static final float SWEEP = 20_000f;
    private static final int SWEEP_SEEDS = 20;
    private static final int TALL_SEEDS = 4;

    private static final class Sweep {
        final List<String> hidden = new ArrayList<>(), inside = new ArrayList<>(), uncovered = new ArrayList<>(),
                steps = new ArrayList<>(), flights = new ArrayList<>(), overCover = new ArrayList<>();
        int seeds, reached, samples, covered, roofs, leaps, rides, allays, roofLeaps;
        int held;
        int chests, coveredBodies;
        int coveredRoofLeaps, coveredRides, coveredKnocks, portalCrossings, revivesNear;
        float fastestCovered;
        final EnumSet<Kind> kinds = EnumSet.noneOf(Kind.class);
        final List<String> runs = new ArrayList<>();

        void fail(List<String> list, String what) {
            if (list.size() < 10) list.add(what);
        }
    }

    private static final Map<Chaser, Sweep> sweeps = new EnumMap<>(Chaser.class);
    @TempDir
    static Path sweepDir;

    private static synchronized Sweep sweep(Chaser chaser) {
        return sweeps.computeIfAbsent(chaser, c -> runSweep(sweepDir.resolve(c.name()), c));
    }

    private static Sweep runSweep(Path dir, Chaser chaser) {
        Sweep s = new Sweep();
        s.seeds = DashChasers.back(chaser) > 0f ? TALL_SEEDS : SWEEP_SEEDS;
        DashLoadout loadout = new DashLoadout(DashLoadout.FULL.levels(), 3, 3, DashLoadout.FULL.mount(), chaser);
        for (long seed = 1; seed <= s.seeds; seed++) {
            long sd = seed;
            DashApp app = new DashApp(() -> new DashGame(sd, loadout));
            app.onOpen(new FakePhoneContext(dir.resolve("s" + seed)));
            assertTrue(app.onTap(GameShell.START_X, GameShell.START_Y));
            DashWorld world = app.current().world();
            DashScenery scenery = new DashScenery(world.seed());
            List<SetPiece> pieces = world.setPieces(0f, SWEEP + 100f);
            int next = 0;
            int tick = 0;
            SetPiece letGo = null;
            for (SetPiece p : pieces) {
                if (p.from() > LET_GO_AFTER && p.cover() < Float.POSITIVE_INFINITY) {
                    letGo = p;
                    break;
                }
            }
            boolean revived = false;
            float last = app.current().distance();
            while (app.state() == State.PLAYING && app.current().distance() < SWEEP) {
                DashGame before = app.current();
                boolean letting = !revived && letGo != null && before.distance() > letGo.from() - LET_GO_BEFORE
                        && before.distance() < letGo.to();
                if (before.offering()) {
                    if (letting) {
                        revived = true;
                        if (nearAPiece(pieces, before.distance())) s.revivesNear++;
                    }
                    DashSteer.steer(before);
                } else if (!letting) {
                    DashSteer.steer(before);
                }
                app.tick();
                tick++;
                if (app.state() != State.PLAYING) break;
                DashGame game = app.current();
                float d = game.distance();
                for (SetPiece p : pieces) {
                    float b = p.kind() == Kind.PORTAL_IN ? p.to() : p.kind() == Kind.PORTAL_OUT ? p.from() : Float.NaN;
                    if (last < b && b <= d) s.portalCrossings++;
                }
                last = d;
                if (Math.abs(app.coverCap() - app.prevCoverCap()) > DashCamera.COVER_RATE + 1e-4f) {
                    s.fail(s.steps, "seed " + seed + " at " + d + ": the cover cap steps " + app.prevCoverCap() + " to "
                            + app.coverCap());
                }
                while (next < pieces.size() && pieces.get(next).to() + NEAR < d) next++;
                if (next >= pieces.size() || pieces.get(next).from() - NEAR > d) continue;
                s.kinds.add(pieces.get(next).kind());
                float t = (tick % 4) / 4f;
                RecordingCanvas c = new RecordingCanvas();
                app.draw(c, t);
                check(s, seed, world, scenery, game, c.scenes().get(0), app.lastShown(), t);
            }
            s.runs.add("seed " + seed + ": " + app.current().distance() + " in " + tick + " ticks, " + app.state());
            if (app.current().distance() >= SWEEP) s.reached++;
        }
        roofLeapsUnderACover(s, dir, loadout);
        return s;
    }

    private static void roofLeapsUnderACover(Sweep s, Path dir, DashLoadout loadout) {
        DashWorld world = null;
        SetPiece shaft = null;
        for (long seed = 1; seed <= 40 && shaft == null; seed++) {
            DashWorld w = new DashWorld(seed);
            for (SetPiece p : w.setPieces(w.firstExitPortalEnd(), SWEEP)) {
                if (p.kind() == Kind.MINESHAFT && p.from() > w.firstExitPortalEnd() + 100f && p.to() - p.from() > 40f) {
                    world = w;
                    shaft = p;
                    break;
                }
            }
        }
        assertNotNull(shaft, "a long mineshaft at full speed");
        DashWorld w = world;
        float mouth = shaft.from(), start = mouth - 40f;
        DashApp app = new DashApp(() -> {
            DashGame g = new DashGame(List.of(DashGame.Obstacle.train(1, 20f, 4, true, false),
                    DashGame.Obstacle.train(1, 40f, 8, false, false)), start, loadout, w);
            g.startPower(PowerUp.LEAPING);
            return g;
        });
        app.onOpen(new FakePhoneContext(dir.resolve("roof")));
        assertTrue(app.onTap(GameShell.START_X, GameShell.START_Y));
        DashScenery scenery = new DashScenery(w.seed());
        int tick = 0;
        while (app.state() == State.PLAYING && app.current().distance() < mouth + 30f) {
            DashGame g = app.current();
            if (g.grounded() && g.surface() >= DashGame.ROOF_Y - 1e-3f && g.distance() > mouth - 2f) {
                app.onGameInput(com.elongatedorange.ophone.core.input.GameInput.JUMP, true);
                app.onGameInput(com.elongatedorange.ophone.core.input.GameInput.JUMP, false);
            }
            app.tick();
            tick++;
            if (app.state() != State.PLAYING) break;
            float t = (tick % 4) / 4f;
            RecordingCanvas c = new RecordingCanvas();
            app.draw(c, t);
            check(s, 0L, w, scenery, app.current(), c.scenes().get(0), app.lastShown(), t);
        }
        assertEquals(State.PLAYING, app.state(), "the scripted run goes on: " + app.current().distance());
    }

    private static final float LET_GO_AFTER = 1_000f, LET_GO_BEFORE = 15f;

    private static boolean nearAPiece(List<SetPiece> pieces, float d) {
        for (SetPiece p : pieces) if (p.from() - NEAR <= d && d <= p.to() + NEAR) return true;
        return false;
    }

    private static void check(Sweep s, long seed, DashWorld world, DashScenery scenery, DashGame game, Scene3D scene,
                              Shown shown, float t) {
        s.samples++;
        float runnerD = game.distance() + (game.offering() ? 0f : game.speed() * t);
        Vec3 eye = scene.camera().eye();
        String at = "seed " + seed + " at " + runnerD + " (" + world.biomeAt(runnerD) + ")";
        Map<Mat4, float[]> inverses = new IdentityHashMap<>();
        List<Box> world3 = new ArrayList<>();
        DashScene.setPieceBoxes(world, runnerD, eye.z(), world3);
        scenery.props(world, runnerD + DashScene.propsFrom(eye.z()), runnerD + DashScene.PROPS_TO, runnerD, world3);
        for (Box b : scene.boxes()) {
            if (inside(b, eye, inverses)) s.fail(s.inside, at + ": the eye " + eye + " is inside " + Math.round(bounds(b)[0] * 100) / 100f
                    + ", " + Math.round(bounds(b)[1] * 100) / 100f + ", " + Math.round(bounds(b)[2] * 100) / 100f + " "
                    + b.faces().values().iterator().next().texture() + "; the runner at " + shown.runnerZ() + ", up " + game.y()
                    + ", " + game.visible().stream().filter(o -> Math.abs(o.z() + 4.5f) < 1.5f).toList());
        }
        Vec3 chest = torso(scene);
        if (chest != null) {
            s.chests++;
            for (Box b : world3) {
                if (crosses(b, eye, chest, inverses)) {
                    float[] r = bounds(b);
                    s.fail(s.hidden, at + ": a box at " + r[0] + ", " + r[1] + ", " + r[2] + " .. " + r[3] + ", " + r[4] + ", "
                            + r[5] + " hides the runner from the eye " + eye);
                }
            }
        }
        float eyeD = runnerD + eye.z(), runD = runnerD + shown.runnerZ();
        float cover = Float.POSITIVE_INFINITY;
        for (SetPiece p : world.setPieces(Math.min(eyeD, runD), Math.max(eyeD, runD) + 1e-3f)) cover = Math.min(cover, p.cover());
        if (cover != Float.POSITIVE_INFINITY) {
            s.covered++;
            s.fastestCovered = Math.max(s.fastestCovered, game.speed());
            if (eye.y() > cover - DashCamera.COVER_CLEARANCE + 1e-4f) {
                s.fail(s.uncovered, at + ": the eye at " + eye.y() + " under a cover at " + cover);
            }
            if (game.flight() > 0f) s.fail(s.flights, at + ": a flight meets a cover");
            if (game.riding()) s.coveredRides++;
            if (shown.runnerZ() < -1e-3f) s.coveredKnocks++;
            if (game.powerTicks(PowerUp.LEAPING) > 0 && game.y() > DashGame.ROOF_Y + 1f) s.coveredRoofLeaps++;
            if (DashCamera.eyeHeight(shown.levelY(), Math.max(0f, shown.y() - shown.levelY()), shown.flight(), shown.chaserLift(),
                    shown.beamLift(), game.loadout().chaser()) > shown.coverCap() - DashCamera.COVER_CLEARANCE + 0.5f) s.held++;
        }
        for (Box b : scene.boxes()) {
            if (!body(b)) continue;
            float[] r = bounds(b);
            float top = Float.POSITIVE_INFINITY;
            for (SetPiece p : world.setPieces(runnerD + r[2], runnerD + r[5] + 1e-3f)) top = Math.min(top, p.cover());
            if (top == Float.POSITIVE_INFINITY) continue;
            s.coveredBodies++;
            if (r[4] > top + 1e-4f) {
                s.fail(s.overCover, at + ": a " + texture(b) + " box reaches " + r[4] + ", over the cover at " + top
                        + "; up " + game.y() + (game.riding() ? ", riding" : "") + (game.flight() > 0f ? ", flying" : ""));
            }
        }
        if (game.riding()) s.rides++;
        if (game.powerTicks(PowerUp.LEAPING) > 0) s.leaps++;
        if (game.powerTicks(PowerUp.ALLAY) > 0) s.allays++;
        if (game.surface() >= DashGame.ROOF_Y - 1e-3f) {
            s.roofs++;
            if (game.powerTicks(PowerUp.LEAPING) > 0) s.roofLeaps++;
        }
    }

    static boolean body(Box b) {
        String t = texture(b);
        return t.equals("skin") || t.contains("/zombie/") || t.contains("/pig/") || t.contains("/allay/")
                || t.endsWith("/elytra.png");
    }

    static String texture(Box b) {
        TextureRef t = b.faces().values().iterator().next().texture();
        return t instanceof TextureRef.Skin ? "skin" : t instanceof TextureRef.Entity e ? e.path() : t.toString();
    }

    static Vec3 torso(Scene3D scene) {
        for (Box b : scene.boxes()) {
            Vec3 size = b.to().minus(b.from());
            if (Math.abs(size.x() - 0.5f) > 1e-4f || Math.abs(size.y() - 0.75f) > 1e-4f || Math.abs(size.z() - 0.25f) > 1e-4f) continue;
            if (b.faces().values().stream().noneMatch(f -> f.texture() instanceof TextureRef.Skin)) continue;
            return b.transform().transformPoint(b.from().plus(b.to()).times(0.5f));
        }
        return null;
    }

    private static float[] inverse(Mat4 m, Map<Mat4, float[]> cache) {
        float[] inv = cache.get(m);
        if (inv != null) return inv;
        float[] a = m.toArray();
        float a00 = a[0], a10 = a[1], a20 = a[2], a01 = a[4], a11 = a[5], a21 = a[6], a02 = a[8], a12 = a[9], a22 = a[10];
        float c00 = a11 * a22 - a12 * a21, c01 = a02 * a21 - a01 * a22, c02 = a01 * a12 - a02 * a11;
        float c10 = a12 * a20 - a10 * a22, c11 = a00 * a22 - a02 * a20, c12 = a02 * a10 - a00 * a12;
        float c20 = a10 * a21 - a11 * a20, c21 = a01 * a20 - a00 * a21, c22 = a00 * a11 - a01 * a10;
        float det = a00 * c00 + a01 * c10 + a02 * c20;
        float[] r = {c00 / det, c10 / det, c20 / det, c01 / det, c11 / det, c21 / det, c02 / det, c12 / det, c22 / det};
        float tx = a[12], ty = a[13], tz = a[14];
        inv = new float[12];
        System.arraycopy(r, 0, inv, 0, 9);
        inv[9] = -(r[0] * tx + r[3] * ty + r[6] * tz);
        inv[10] = -(r[1] * tx + r[4] * ty + r[7] * tz);
        inv[11] = -(r[2] * tx + r[5] * ty + r[8] * tz);
        cache.put(m, inv);
        return inv;
    }

    private static float[] local(float[] inv, Vec3 p) {
        return new float[] {
                inv[0] * p.x() + inv[3] * p.y() + inv[6] * p.z() + inv[9],
                inv[1] * p.x() + inv[4] * p.y() + inv[7] * p.z() + inv[10],
                inv[2] * p.x() + inv[5] * p.y() + inv[8] * p.z() + inv[11]};
    }

    private static float[] lo(Box b) { return new float[] {b.from().x(), b.from().y(), b.from().z()}; }

    private static float[] hi(Box b) { return new float[] {b.to().x(), b.to().y(), b.to().z()}; }

    private static boolean inside(Box b, Vec3 p, Map<Mat4, float[]> cache) {
        float[] q = local(inverse(b.transform(), cache), p), l = lo(b), h = hi(b);
        for (int k = 0; k < 3; k++) {
            if (!(q[k] > l[k] + 1e-4f && q[k] < h[k] - 1e-4f)) return false;
        }
        return true;
    }

    static boolean crosses(Box b, Vec3 p, Vec3 q, Map<Mat4, float[]> cache) {
        float[] inv = inverse(b.transform(), cache);
        float[] a = local(inv, p), c = local(inv, q), l = lo(b), h = hi(b);
        float t0 = 0f, t1 = 1f;
        for (int k = 0; k < 3; k++) {
            float from = l[k], to = h[k];
            if (to - from > 1e-3f) {
                from += 1e-4f;
                to -= 1e-4f;
            }
            float dir = c[k] - a[k];
            if (Math.abs(dir) < 1e-9f) {
                if (a[k] < from || a[k] > to || to - from <= 1e-3f) return false;
                continue;
            }
            float ta = (from - a[k]) / dir, tb = (to - a[k]) / dir;
            t0 = Math.max(t0, Math.min(ta, tb));
            t1 = Math.min(t1, Math.max(ta, tb));
            if (t0 > t1) return false;
        }
        return true;
    }

    private static void assertNoFailures(List<String> failures, String what) {
        assertTrue(failures.isEmpty(), what + ": " + String.join("\n", failures));
    }

    @Test
    void theRunnerIsNeverHidden() {
        Sweep s = sweep(Chaser.ZOMBIE);
        assertNoFailures(s.hidden, "the runner is hidden");
        assertTrue(s.chests >= s.samples * 0.9, "frames whose chest was checked: " + s.chests + " of " + s.samples);
        sweptEverything(s);
    }

    @ParameterizedTest
    @EnumSource(value = Chaser.class, names = {"ZOMBIE", "WITHER", "WARDEN"})
    void theRunnerAndItsCompanyStayUnderACover(Chaser chaser) {
        Sweep s = sweep(chaser);
        assertNoFailures(s.overCover, "a box of the runner, its mount, the allay or the chaser is over a cover");
        assertTrue(s.coveredBodies > 5_000 * s.seeds, "their boxes checked under a cover: " + s.coveredBodies);
    }

    @ParameterizedTest
    @EnumSource(value = Chaser.class, names = {"ZOMBIE", "WITHER", "WARDEN"})
    void theEyeIsNeverInsideABox(Chaser chaser) {
        Sweep s = sweep(chaser);
        assertNoFailures(s.inside, "the eye is inside a box");
        sweptEverything(s);
    }

    @ParameterizedTest
    @EnumSource(value = Chaser.class, names = {"ZOMBIE", "WITHER", "WARDEN"})
    void theCameraEasesUnderACover(Chaser chaser) {
        Sweep s = sweep(chaser);
        assertNoFailures(s.steps, "the cover cap jumps");
        assertNoFailures(s.uncovered, "the eye is not under its cover");
        assertNoFailures(s.flights, "a flight meets a cover");
        assertTrue(s.covered > 500 * s.seeds, "frames under a cover: " + s.covered);
        assertTrue(DashChasers.back(chaser) == 0f || s.held > 4 * s.seeds, "frames whose chaser's rise the cover holds down: " + s.held);
        assertEquals(DashGame.MAX_SPEED_AFTER_NETHER, s.fastestCovered, 1e-4f, "covers are met at the fastest speed");
    }

    private static void sweptEverything(Sweep s) {
        assertEquals(EnumSet.allOf(Kind.class), s.kinds, "every kind of set piece is swept: " + s.runs);
        int n = s.seeds;
        assertTrue(s.samples > 2_500 * n, "frames checked: " + s.samples + "; " + s.runs);
        assertTrue(s.rides > 50 * n && s.leaps > 50 * n && s.allays > 50 * n && s.roofs > 50 * n && s.roofLeaps > 5 * n,
                "rides " + s.rides + ", leaps " + s.leaps + ", allays " + s.allays + ", roofs " + s.roofs + ", leaps on roofs "
                        + s.roofLeaps);
        assertEquals(n, s.reached, "every run reaches the sweep's end: " + s.runs);
        assertTrue(s.coveredRoofLeaps > 0 && s.coveredRides > 0 && s.coveredKnocks > 0 && s.portalCrossings > 0
                        && s.revivesNear > 0, "under a cover: leaps off a roof " + s.coveredRoofLeaps + ", rides " + s.coveredRides
                        + ", knock-backs " + s.coveredKnocks + "; portals crossed " + s.portalCrossings + ", revives near a piece "
                        + s.revivesNear);
    }

    @Test
    void aTallThingEntersInsideTheHaze() {
        float aspect = (float) com.elongatedorange.ophone.core.ui.Theme.SCREEN_W / com.elongatedorange.ophone.core.ui.Theme.SCREEN_H;
        float entry = DashScene.PROPS_TO - DashGame.MAX_SPEED_AFTER_NETHER;
        List<com.elongatedorange.ophone.core.ui.scene.Camera> eyes = new ArrayList<>();
        for (float x : new float[] {-1.5f, 0f, 1.5f}) {
            eyes.add(DashCamera.chase(x, 0f, 0f, 0f, 0f, 0f, 0f, Float.POSITIVE_INFINITY));
            eyes.add(DashCamera.chase(x, 0f, 0f, 0f, 0f, 0f, 1f, Float.POSITIVE_INFINITY));
            eyes.add(DashCamera.chase(x, 0f, DashGame.ROOF_Y, 0f, 0f, 0f, 0f, Float.POSITIVE_INFINITY));
            eyes.add(DashCamera.chase(x, 0f, DashGame.ROOF_Y, DashGame.LEAP_PEAK, 0f, 0f, 0f, Float.POSITIVE_INFINITY));
            eyes.add(DashCamera.chase(x, -6f, 0f, 0f, 0f, 1f, 0f, Float.POSITIVE_INFINITY));
            eyes.add(DashCamera.chase(x, 0f, DashGame.FLIGHT_Y, 0f, 1f, 0f, 0f, Float.POSITIVE_INFINITY));
            eyes.add(DashCamera.chase(x, 0f, 0f, 0f, 0f, 0f, 1f, Float.POSITIVE_INFINITY,
                    DashDirector.chaseFov(DashGame.MAX_SPEED_AFTER_NETHER, 0f)));
            eyes.add(DashCamera.chase(x, 0f, DashGame.FLIGHT_Y, 0f, 1f, 0f, 0f, Float.POSITIVE_INFINITY,
                    DashDirector.chaseFov(DashGame.MAX_SPEED_AFTER_NETHER, 1f)));
        }
        float[] haze = new float[eyes.size()];
        for (int i = 0; i < haze.length; i++) {
            haze[i] = DashCamera.hazeY(eyes.get(i), aspect);
            assertTrue(haze[i] <= DashCamera.horizonY(eyes.get(i), aspect) + 1e-6f, "the haze is over the horizon");
        }
        Map<String, Integer> checked = new HashMap<>();
        java.util.Set<String> seen = new java.util.HashSet<>();
        for (long seed : SEEDS) {
            DashWorld world = new DashWorld(seed);
            for (SetPiece p : world.setPieces(0f, SCAN)) {
                if (!seen.add(p.kind() + "/" + DashSetPieces.biomeOf(world, p))) continue;
                for (Box b : whole(world, p)) {
                    float[] r = bounds(b);
                    inHaze(eyes, haze, aspect, r, entry - r[2], p.kind().toString(), checked);
                }
            }
            DashScenery scenery = new DashScenery(seed);
            List<DashScenery.Prop> props = new ArrayList<>();
            scenery.slots(world, 0f, SCAN, props);
            for (DashScenery.Prop prop : props) {
                if (!seen.add(prop.kind() + "/" + (prop.x() > 0) + "/" + Math.round(Math.abs(prop.x())))) continue;
                List<Box> boxes = new ArrayList<>();
                DashScenery.place(List.of(prop), prop.z() - entry, boxes);
                for (Box b : boxes) inHaze(eyes, haze, aspect, bounds(b), 0f, prop.kind().toString(), checked);
            }
        }
        for (Kind k : Kind.values()) assertTrue(checked.containsKey(k.toString()), "set pieces checked: " + checked);
        for (DashScenery.Kind k : DashScenery.Kind.values()) assertTrue(checked.containsKey(k.toString()), "props checked: " + checked);
    }

    private static void inHaze(List<com.elongatedorange.ophone.core.ui.scene.Camera> eyes, float[] haze, float aspect, float[] r, float dz,
                               String what, Map<String, Integer> checked) {
        for (int i = 0; i < eyes.size(); i++) {
            for (float x : new float[] {r[0], r[3]}) {
                for (float z : new float[] {r[2] + dz, r[5] + dz}) {
                    float y = eyes.get(i).project(new Vec3(x, r[4], z), aspect).y();
                    assertTrue(y >= haze[i] - 1e-5f, what + "'s top at " + x + ", " + r[4] + ", " + z + " shows at " + y
                            + " over the haze at " + haze[i] + ", from the eye " + eyes.get(i).eye());
                }
            }
        }
        checked.merge(what, 1, Integer::sum);
    }

    @Test
    void theOtherSideShowsOnlyThroughThePortal() {
        List<com.elongatedorange.ophone.core.ui.scene.Camera> eyes = new ArrayList<>();
        for (float x : new float[] {-1.5f, 0f, 1.5f}) {
            eyes.add(DashCamera.chase(x, 0f, 0f, 0f, 0f, 0f, 0f, Float.POSITIVE_INFINITY));
            eyes.add(DashCamera.chase(x, 0f, 0f, 0f, 0f, 0f, 1f, Float.POSITIVE_INFINITY));
            eyes.add(DashCamera.chase(x, 0f, DashGame.ROOF_Y, 0f, 0f, 0f, 0f, Float.POSITIVE_INFINITY));
            eyes.add(DashCamera.chase(x, 0f, DashGame.ROOF_Y, DashGame.LEAP_PEAK, 0f, 0f, 0f, Float.POSITIVE_INFINITY));
        }
        float top = DashSetPieceModels.portalTop(DashWorld.PORTAL_COVER), edge = DashSetPieceModels.EDGE;
        int portals = 0, checked = 0, props = 0;
        Map<Kind, float[][]> frames = new EnumMap<>(Kind.class);
        for (long seed : SEEDS) {
            DashWorld world = new DashWorld(seed);
            DashScenery scenery = new DashScenery(seed);
            for (SetPiece p : world.setPieces(0f, SCAN)) {
                if (p.kind() != Kind.PORTAL_IN && p.kind() != Kind.PORTAL_OUT) continue;
                portals++;
                boolean in = p.kind() == Kind.PORTAL_IN;
                float[][] frame = frames.computeIfAbsent(p.kind(), k -> whole(world, p).stream().map(b -> bounds(b))
                        .toArray(float[][]::new));
                float boundary = in ? p.to() : p.from(), face = boundary - (in ? 1f : 0f), beyond = boundary + 1f;
                for (float runner = face - DashScene.FOG_END; runner < face + 4f; runner += 1.5f) {
                    List<Box> far = new ArrayList<>();
                    List<DashScenery.Prop> slots = new ArrayList<>();
                    scenery.slots(world, beyond, runner + DashScene.PROPS_TO, slots);
                    props += slots.size();
                    DashScenery.place(slots, runner, far);
                    for (SetPiece q : world.setPieces(beyond, runner + DashScene.FOG_END)) {
                        if (q != p) far.addAll(at(world, q, q.from() - runner));
                    }
                    float faceZ = face - runner;
                    for (Box b : far) {
                        float[] r = bounds(b);
                        if (r[2] < beyond - runner - EPS) continue;
                        for (com.elongatedorange.ophone.core.ui.scene.Camera eye : eyes) {
                            Vec3 e = eye.eye();
                            if (e.z() >= faceZ) continue;
                            for (int c = 0; c < 8; c++) {
                                float x = (c & 1) == 0 ? r[0] : r[3], y = (c & 2) == 0 ? r[1] : r[4], z = (c & 4) == 0 ? r[2] : r[5];
                                float t = (faceZ - e.z()) / (z - e.z());
                                float cx = e.x() + t * (x - e.x()), cy = e.y() + t * (y - e.y());
                                assertTrue(inFrame(frame, faceZ + runner - p.from(), cx, cy), "seed " + seed + " " + p + ": a box beyond, "
                                        + java.util.Arrays.toString(r) + " with the runner at " + runner + ", crosses the frame's "
                                        + "face at " + cx + ", " + cy + " from the eye " + e + ": outside the frame and its walls (top "
                                        + top + ", edge " + edge + ")");
                            }
                            checked++;
                        }
                    }
                }
            }
        }
        assertTrue(portals >= 10 && props > 1000 && checked > 100_000, portals + " portals, " + props + " props, " + checked);
    }

    private static boolean inFrame(float[][] frame, float z, float x, float y) {
        if (Math.abs(x) < DashSetPieceModels.PILLAR_IN && y < DashWorld.PORTAL_COVER + 0.5f) return true;
        if (y < Y0) return true;
        for (float[] r : frame) {
            if (r[2] - EPS <= z && z <= r[5] + EPS && r[0] - EPS <= x && x <= r[3] + EPS && r[1] - EPS <= y && y <= r[4] + EPS) {
                return true;
            }
        }
        return false;
    }

    @Test
    void aKnockedBackRunnerLooksFurtherForACover() {
        float speed = DashGame.MAX_SPEED_AFTER_NETHER, closing = speed + DashApp.KNOCK_EASE;
        int needed = (int) Math.ceil((DashCamera.OPEN_COVER - DashCamera.LOWEST_COVER) / DashCamera.COVER_RATE);
        int shafts = 0;
        for (long seed : SEEDS) {
            DashWorld world = new DashWorld(seed);
            for (SetPiece p : world.setPieces(1_000f, SCAN)) {
                if (p.kind() != Kind.MINESHAFT) continue;
                shafts++;
                float runner = p.from() - 1.5f - closing * needed;
                assertTrue(p.from() - runner > 1f + speed * DashCamera.COVER_LOOK_TICKS, "out of the plain look-ahead");
                assertEquals(DashCamera.OPEN_COVER, DashCamera.coverAhead(world, runner - 4.5f, runner, speed, false), 1e-6f);
                assertEquals(p.cover(), DashCamera.coverAhead(world, runner - 4.5f, runner, speed, true), 1e-6f,
                        "a knocked-back runner " + (p.from() - runner) + " before " + p);
            }
        }
        assertTrue(shafts > 5, "mineshafts: " + shafts);
    }
}
