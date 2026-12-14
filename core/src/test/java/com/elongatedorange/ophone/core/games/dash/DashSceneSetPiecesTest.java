package com.elongatedorange.ophone.core.games.dash;

import static com.elongatedorange.ophone.core.games.dash.DashGame.CHASE_CLOSE;
import static com.elongatedorange.ophone.core.games.dash.DashGame.CHASE_FAR;
import static com.elongatedorange.ophone.core.games.dash.DashGame.FLIGHT_Y;
import static com.elongatedorange.ophone.core.games.dash.DashGame.ROLL;
import static com.elongatedorange.ophone.core.games.dash.DashGame.ROOF_Y;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.elongatedorange.ophone.core.games.dash.DashGame.Kind;
import com.elongatedorange.ophone.core.games.dash.DashGame.Obstacle;
import com.elongatedorange.ophone.core.games.dash.DashScene.Shown;
import com.elongatedorange.ophone.core.ui.FigureLayout.Overlay;
import com.elongatedorange.ophone.core.ui.SkinInfo;
import com.elongatedorange.ophone.core.ui.Theme;
import com.elongatedorange.ophone.core.ui.scene.Box;
import com.elongatedorange.ophone.core.ui.scene.Camera;
import com.elongatedorange.ophone.core.ui.scene.Face;
import com.elongatedorange.ophone.core.ui.scene.FaceUv;
import com.elongatedorange.ophone.core.ui.scene.Mat4;
import com.elongatedorange.ophone.core.ui.scene.PlayerModel;
import com.elongatedorange.ophone.core.ui.scene.PlayerModel.Limbs;
import com.elongatedorange.ophone.core.ui.scene.Scene3D;
import com.elongatedorange.ophone.core.ui.scene.TextureRef;
import com.elongatedorange.ophone.core.ui.scene.Vec3;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import org.junit.jupiter.api.Test;

import static com.elongatedorange.ophone.core.games.dash.DashSceneTest.*;

class DashSceneSetPiecesTest {
    @Test
    void theSceneDrawsTheScenery() {
        DashWorld world = new DashWorld(WORLD_SEED);
        DashScenery scenery = new DashScenery(WORLD_SEED);
        List<Float> spots = new ArrayList<>();
        DashWorld.Region r = world.regionAt(0f);
        while (spots.size() < Biome.values().length + 3 && r.from() < 20_000f) {
            for (float d = r.from() + 50f; d < r.to() - 80f; d += 20f) {
                if (world.setPieces(d - 10f, d + 70f).isEmpty()) {
                    spots.add(d);
                    break;
                }
            }
            r = world.regionAt(r.to());
        }
        int drawn = 0;
        for (float d : spots) {
            for (float ahead : new float[] {0f, 0.4f}) {
                Scene3D scene = build(inWorld(world, d), ahead, 1);
                float runner = d + ahead;
                List<Box> props = new ArrayList<>();
                float from = DashScene.propsFrom(scene.camera().eye().z());
                scenery.props(world, runner + from, runner + DashScene.PROPS_TO, runner, props);
                assertFalse(props.isEmpty(), "props beside the track at " + runner + " in the " + world.biomeAt(runner));
                assertTrue(draws(scene, props), "the scene draws the scenery at " + runner + " in the " + world.biomeAt(runner));
                drawn += props.size();
            }
        }
        assertTrue(drawn > 500, "prop boxes drawn: " + drawn);
        Scene3D flat = build(game(0f), 0f, 1);
        List<Box> props = new ArrayList<>();
        new DashScenery(DashWorld.flat().seed()).props(DashWorld.flat(), DashScene.propsFrom(flat.camera().eye().z()),
                DashScene.PROPS_TO, 0f, props);
        assertFalse(props.isEmpty());
        assertTrue(draws(flat, props), "a fixed course's scenery");
    }

    @Test
    void theGroundOpensUnderALavaPool() {
        DashWorld world = new DashWorld(WORLD_SEED);
        DashScenery scenery = new DashScenery(WORLD_SEED);
        List<DashScenery.Prop> all = new ArrayList<>();
        scenery.slots(world, 0f, 10_000f, all);
        List<DashScenery.Prop> pools = DashScenery.pools(all);
        assertFalse(pools.isEmpty(), "the Nether has lava pools");
        TextureRef netherrack = new TextureRef.Block("minecraft:block/netherrack");
        int checked = 0;
        for (DashScenery.Prop p : pools.subList(0, Math.min(6, pools.size()))) {
            for (float ahead : new float[] {0f, 0.6f}) {
                float d = p.z() - 15f;
                Scene3D scene = build(inWorld(world, d), ahead, 1);
                List<Box> lava = new ArrayList<>();
                scenery.props(world, p.z(), p.z(), d + ahead, lava);
                assertTrue(draws(scene, lava), "the pool at " + p + " is drawn");
                float[] pool = DashModels.bounds(lava);
                float rim = DashProps.POOL_RIM;
                pool = new float[] {pool[0] + rim, pool[1], pool[2] + rim, pool[3] - rim, pool[4], pool[5] - rim};
                int around = 0;
                for (Box b : scene.boxes()) {
                    FaceUv up = b.faces().get(Face.UP);
                    if (up == null || !up.texture().equals(netherrack) || b.faces().size() != 1) continue;
                    float[] g = boundsOf(b);
                    if (Math.abs(g[4] + 1f / 16f) > 1e-4f) continue;
                    boolean over = g[0] < pool[3] - 1e-3f && g[3] > pool[0] + 1e-3f
                            && g[2] < pool[5] - 1e-3f && g[5] > pool[2] + 1e-3f;
                    assertFalse(over, "ground over the pool " + p + " at " + g[0] + ", " + g[2]);
                    boolean touches = g[0] <= pool[3] + 1e-3f && g[3] >= pool[0] - 1e-3f
                            && g[2] <= pool[5] + 1e-3f && g[5] >= pool[2] - 1e-3f;
                    if (touches) around++;
                }
                assertTrue(around >= 6, "the ground runs right up to the pool " + p + ": " + around);
                checked++;
            }
        }
        assertTrue(checked > 0);
    }

    private static Object[] firstOf(DashWorld.SetPiece.Kind kind, float after) {
        for (long seed = 1; seed <= 20; seed++) {
            DashWorld world = new DashWorld(seed);
            for (DashWorld.SetPiece p : world.setPieces(after, 20_000f)) {
                if (p.kind() == kind && p.from() >= after) return new Object[] {world, p};
            }
        }
        throw new AssertionError("no " + kind);
    }

    @Test
    void theSceneDrawsTheSetPieces() {
        for (DashWorld.SetPiece.Kind kind : DashWorld.SetPiece.Kind.values()) {
            Object[] found = firstOf(kind, 0f);
            DashWorld world = (DashWorld) found[0];
            DashWorld.SetPiece p = (DashWorld.SetPiece) found[1];
            for (float d : new float[] {Math.max(0f, p.from() - 30f), (p.from() + p.to()) / 2}) {
                for (float ahead : new float[] {0f, 0.4f}) {
                    Scene3D scene = build(inWorld(world, d), ahead, 1);
                    List<Box> pieces = new ArrayList<>();
                    DashScene.setPieceBoxes(world, d + ahead, scene.camera().eye().z(), pieces);
                    assertFalse(pieces.isEmpty(), kind + " at " + d + " is in view");
                    assertTrue(draws(scene, pieces), "the scene draws the " + kind + " at " + d);
                }
            }
        }
    }

    private static boolean covers(List<Box> boxes, java.util.function.Predicate<Box> which, float x, float y, float z) {
        for (Box b : boxes) {
            if (!which.test(b)) continue;
            float[] r = boundsOf(b);
            if (r[0] <= x + 1e-3f && r[3] >= x - 1e-3f && r[1] <= y + 1e-3f && r[4] >= y - 1e-3f
                    && r[2] <= z + 1e-3f && r[5] >= z - 1e-3f) return true;
        }
        return false;
    }

    private static final float GROUND_TOP = -1f / 16f, RAVINE_FLOOR = -20f;

    @Test
    void aRavineBridgeReplacesTheGroundBesideTheTrack() {
        Object[] found = firstOf(DashWorld.SetPiece.Kind.RAVINE_BRIDGE, 0f);
        DashWorld world = (DashWorld) found[0];
        DashWorld.SetPiece p = (DashWorld.SetPiece) found[1];
        DashTheme theme = DashTheme.of(world.biomeAt(p.from()));
        float firstRow = (float) Math.ceil(p.from()), lastRow = (float) Math.ceil(p.to()) - 1f;
        for (float d : new float[] {firstRow - 15f, (firstRow + lastRow) / 2, lastRow - 30f}) {
            for (float ahead : new float[] {0f, 0.4f}) {
                Scene3D scene = build(inWorld(world, d), ahead, 1);
                float runner = d + ahead;
                float near = firstRow - 0.5f - runner, far = lastRow + 0.5f - runner;
                List<Box> boxes = scene.boxes();
                java.util.function.Predicate<Box> top = b -> b.faces().containsKey(Face.UP) && Math.abs(boundsOf(b)[4] - GROUND_TOP) < 1e-4f;
                java.util.function.Predicate<Box> groundTop = b -> top.test(b) && b.faces().get(Face.UP).texture().equals(theme.groundTop().sprite());
                java.util.function.Predicate<Box> floor = b -> b.faces().containsKey(Face.UP) && Math.abs(boundsOf(b)[4] - RAVINE_FLOOR) < 1e-4f;
                java.util.function.Predicate<Box> wall = b -> b.faces().containsKey(Face.NORTH) && Math.abs(boundsOf(b)[2] - far) < 1e-4f;
                for (float row = Math.max(firstRow, (float) Math.ceil(runner - 5f)); row <= Math.min(lastRow, runner + 50f); row++) {
                    float z = row - runner;
                    float reach = DashScene.groundEdge(z);
                    for (int side = -1; side <= 1; side += 2) {
                        for (float x = 2.25f; x < reach; x += 0.5f) {
                            assertFalse(covers(boxes, groundTop, side * x, GROUND_TOP, z), "ground at " + side * x + " in row " + row);
                        }
                        for (float x : new float[] {0.75f, 2.25f, 2.75f}) {
                            assertTrue(covers(boxes, top, side * x, GROUND_TOP, z), "the bridge's deck at " + side * x + " in row " + row);
                        }
                        for (float x = 3.25f; x < reach; x += 1f) {
                            assertTrue(covers(boxes, floor, side * x, RAVINE_FLOOR, z), "the ravine's floor at " + side * x + " in row " + row);
                        }
                    }
                    for (int lane = 0; lane < 3; lane++) {
                        assertTrue(covers(boxes, b -> textured(b, "rail"), (1 - lane) * 1.5f, 1f / 32f, z), "the track over row " + row);
                    }
                }
                if (far < 45f && far > 0f) {
                    for (int side = -1; side <= 1; side += 2) {
                        for (float x = 3.25f; x < DashScene.GROUND_EDGE; x += 1f) {
                            for (float y : new float[] {RAVINE_FLOOR + 0.1f, -10f, GROUND_TOP - 0.01f}) {
                                assertTrue(covers(boxes, wall, side * x, y, far), "the far wall at " + side * x + ", " + y);
                            }
                        }
                        assertTrue(covers(boxes, groundTop, side * 3.5f, GROUND_TOP, far + 0.25f), "the ground starts at the wall");
                    }
                }
                if (near > -4f) {
                    for (int side = -1; side <= 1; side += 2) {
                        assertTrue(covers(boxes, floor, side * 3.5f, RAVINE_FLOOR, near + 0.01f), "the floor starts at the near edge");
                        assertTrue(covers(boxes, groundTop, side * 3.5f, GROUND_TOP, near - 0.25f), "the ground runs to the near edge");
                    }
                }
            }
        }
    }

    @Test
    void aGapsFarEdgeShowsOneFace() {
        for (int lane = 0; lane < 3; lane++) {
            for (float distance : new float[] {0f, 0.37f, 0.9f}) {
                for (float ahead : new float[] {0f, 0.3f}) {
                    Obstacle gap = Obstacle.of(Kind.GAP, lane, 10.3f);
                    Scene3D scene = build(game(distance, gap), ahead, 1);
                    float edge = gap.z() - ahead + DashScene.GAP_LENGTH, x0 = (1 - lane) * 1.5f - 0.5f, x1 = x0 + 1f;
                    List<float[]> faces = new ArrayList<>();
                    for (Box b : scene.boxes()) {
                        if (!b.faces().containsKey(Face.NORTH)) continue;
                        float[] r = boundsOf(b);
                        if (Math.abs(r[2] - edge) > 1e-4f || r[3] <= x0 + 1e-4f || r[0] >= x1 - 1e-4f) continue;
                        for (float[] f : faces) {
                            float w = Math.min(f[3], r[3]) - Math.max(f[0], r[0]), h = Math.min(f[4], r[4]) - Math.max(f[1], r[1]);
                            assertFalse(w > 1e-4f && h > 1e-4f, "lane " + lane + ": two faces at the gap's far edge overlap over y "
                                    + Math.max(f[1], r[1]) + ".." + Math.min(f[4], r[4]));
                        }
                        faces.add(r);
                    }
                    assertTrue(faces.size() >= 2, "the bed's and the rim's faces at the far edge: " + faces.size());
                }
            }
        }
    }

    @Test
    void aLavaPoolNeverHangsOverNothing() {
        DashWorld world = new DashWorld(WORLD_SEED);
        DashScenery scenery = new DashScenery(WORLD_SEED);
        List<DashScenery.Prop> all = new ArrayList<>();
        scenery.slots(world, 0f, 20_000f, all);
        List<DashScenery.Prop> far = DashScenery.pools(all).stream().filter(p -> Math.abs(p.x()) >= 11f).toList();
        assertFalse(far.isEmpty(), "pools far out beside the track");
        TextureRef netherrack = new TextureRef.Block("minecraft:block/netherrack");
        int checked = 0;
        for (DashScenery.Prop p : far.subList(0, Math.min(6, far.size()))) {
            for (float before : new float[] {0f, 2f, 6f}) {
                float d = p.z() - before;
                Scene3D scene = build(inWorld(world, d), 0f, 1);
                List<Box> lava = new ArrayList<>();
                scenery.props(world, p.z(), p.z(), d, lava);
                assertTrue(draws(scene, lava), "the pool at " + p + " is drawn");
                java.util.function.Predicate<Box> ground = b -> b.faces().containsKey(Face.UP) && b.faces().size() == 1
                        && b.faces().get(Face.UP).texture().equals(netherrack) && Math.abs(boundsOf(b)[4] - GROUND_TOP) < 1e-4f;
                for (Box b : lava) {
                    float[] r = boundsOf(b);
                    for (float x = r[0] + 0.01f; x < r[3]; x += 0.25f) {
                        for (float z = r[2] + 0.01f; z < r[5]; z += 0.25f) {
                            float column = Math.signum(x) * ((float) Math.floor(Math.abs(x)) + 0.5f);
                            boolean opening = DashScenery.poolCovers(List.of(p), Math.round(d + z), column);
                            assertTrue(opening || covers(scene.boxes(), ground, x, GROUND_TOP, z),
                                    "the pool " + p + " shows lava over nothing at " + x + ", " + z + " (runner " + d + ")");
                            checked++;
                        }
                    }
                }
            }
        }
        assertTrue(checked > 100);
    }

    @Test
    void theTunnelBehindTheMouthShowsItsFramesFromBehind() {
        List<Box> behind = new ArrayList<>();
        DashSetPieces.startTunnelBehind(0f, -DashScene.LOOK_BACK, behind);
        int frames = 0;
        for (Box b : behind) {
            if (!DashSetPiecesTest.texture(b).contains("block/oak_log")) continue;
            frames++;
            assertTrue(b.faces().containsKey(Face.SOUTH),
                    "a frame seen from behind shows its south side: " + java.util.Arrays.toString(DashSetPiecesTest.bounds(b)));
        }
        assertTrue(frames > 0, "the frames behind the mouth");
        List<Box> ahead = new ArrayList<>(DashSetPieceModels.tunnelSection(false, 0, DashWorld.TUNNEL_COVER).boxes());
        List<Box> back = DashSetPieceModels.tunnelSection(false, 0, DashWorld.TUNNEL_COVER, true).boxes();
        assertEquals(ahead.size(), back.size(), "the same boxes");
        for (int i = 0; i < ahead.size(); i++) {
            assertEquals(ahead.get(i).from(), back.get(i).from());
            assertEquals(ahead.get(i).to(), back.get(i).to());
            assertTrue(back.get(i).faces().keySet().containsAll(ahead.get(i).faces().keySet()));
        }
    }
}
