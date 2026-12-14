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

class DashSceneTest {
    static final SkinInfo SKIN = new SkinInfo(false, EnumSet.allOf(Overlay.class));
    static final float ASPECT = (float) Theme.SCREEN_W / Theme.SCREEN_H;

    static DashGame game(float distance, Obstacle... course) {
        return new DashGame(List.of(course), distance);
    }

    static Scene3D build(DashGame game, float lane) {
        return build(game, 0f, lane);
    }

    static Scene3D build(DashGame game, float ahead, float lane) {
        return DashScene.build(game, ahead, shown(lane, 0f, Limbs.stand()), SKIN);
    }

    static Shown shown(float lane, float y, Limbs limbs) {
        return new Shown(lane, y, 0f, limbs, 0f, CHASE_FAR, lane, 0f, 0f, 0f);
    }

    static final TextureRef ZOMBIE = new TextureRef.Entity("minecraft:textures/entity/zombie/zombie.png", 64, 64);
    static final TextureRef PIG = new TextureRef.Entity("minecraft:textures/entity/pig/pig.png", 64, 64);
    static final TextureRef ALLAY = new TextureRef.Entity("minecraft:textures/entity/allay/allay.png", 32, 32);
    static final TextureRef ELYTRA = new TextureRef.Entity("minecraft:textures/entity/elytra.png", 64, 32);
    static final TextureRef MINECART = new TextureRef.Entity("minecraft:textures/entity/minecart.png", 64, 32);

    static List<Box> painted(Scene3D scene, TextureRef texture) {
        return scene.boxes().stream().filter(b -> b.faces().values().stream().anyMatch(f -> f.texture().equals(texture))).toList();
    }

    static List<Box> runner(Scene3D scene) {
        return scene.boxes().stream()
                .filter(b -> b.faces().values().stream().anyMatch(f -> f.texture() instanceof TextureRef.Skin)).toList();
    }

    static Vec3 origin(Box b) {
        return b.transform().transformPoint(new Vec3(0, 0, 0));
    }

    static boolean textured(Box b, String block) {
        return b.faces().values().stream().anyMatch(f -> f.texture().equals(new TextureRef.Block("minecraft:block/" + block)));
    }

    static List<Float> trackZ(Scene3D scene, float x) {
        List<Float> out = new ArrayList<>();
        for (Box b : scene.boxes()) {
            Vec3 o = origin(b);
            if (textured(b, "gravel") && Math.abs(o.x() - x) < 0.01f) out.add(o.z());
        }
        return out;
    }

    static List<Box> boxesWith(Scene3D scene, String block) {
        return scene.boxes().stream().filter(b -> textured(b, block)).toList();
    }

    static float runnerX(Scene3D scene) {
        float sum = 0;
        int n = 0;
        for (Box b : scene.boxes()) {
            if (b.faces().values().stream().anyMatch(f -> f.texture() instanceof TextureRef.Skin)) {
                sum += origin(b).x();
                n++;
            }
        }
        assertTrue(n > 0, "the runner is drawn");
        return sum / n;
    }

    @Test
    void runnerIsInItsLane() {
        for (int lane = 0; lane < 3; lane++) {
            assertEquals((1 - lane) * 1.5f, runnerX(build(game(0f), lane)), 0.3f, "lane " + lane);
        }
        assertEquals(0.75f, runnerX(build(game(0f), 0.5f)), 0.3f, "between lanes while changing");
    }

    @Test
    void aMinecartAheadIsDrawnAtItsLaneAndDistance() {
        Scene3D scene = build(game(0f, Obstacle.of(Kind.MINECART, 0, 12f)), 1);
        List<Box> tnt = boxesWith(scene, "tnt_side");
        assertEquals(1, tnt.size());
        assertEquals(1.5f, origin(tnt.get(0)).x(), 0.01f);
        assertEquals(12f, origin(tnt.get(0)).z(), 0.01f);
    }

    @Test
    void aGapRemovesTheTrackOverItsLength() {
        Scene3D solid = build(game(0f), 1);
        Scene3D gapped = build(game(0f, Obstacle.of(Kind.GAP, 2, 10f)), 1);
        float laneX = -1.5f;
        List<Float> before = trackZ(solid, laneX), after = trackZ(gapped, laneX);
        assertFalse(before.isEmpty());
        for (Box b : gapped.boxes()) {
            if (!textured(b, "gravel") || Math.abs(origin(b).x() - laneX) > 0.01f) continue;
            assertFalse(worldMax(b).z() > 10f + 1e-4f && worldMin(b).z() < 10f + DashScene.GAP_LENGTH - 1e-4f,
                    "track at z " + worldMin(b).z() + ".." + worldMax(b).z() + " is left over the gap");
        }
        assertEquals(trackZ(solid, 0f), trackZ(gapped, 0f), "the other lanes keep their track");
        List<Box> pit = boxesWith(gapped, "dirt");
        assertFalse(pit.isEmpty(), "the pit is drawn");
        for (Box b : pit) assertEquals(laneX, origin(b).x(), 0.01f, "the pit is in the gap's lane");
    }

    @Test
    void aheadMovesTheWorldOnAsTheDistanceWould() {
        Obstacle cart = Obstacle.of(Kind.MINECART, 0, 12f);
        Scene3D between = build(game(0.2f, cart), 0.3f, 1), later = build(game(0.5f, cart), 0f, 1);
        List<Float> a = trackZ(between, 0f), b = trackZ(later, 0f);
        assertEquals(b.size(), a.size());
        for (int i = 0; i < a.size(); i++) assertEquals(b.get(i), a.get(i), 0.001f, "the track scrolls by distance + ahead");
        assertEquals(12f - 0.3f, origin(boxesWith(between, "tnt_side").get(0)).z(), 0.001f, "obstacles come nearer by ahead");
    }

    @Test
    void tilesScrollWithDistance() {
        List<Float> at0 = trackZ(build(game(0f), 1), 0f);
        List<Float> at04 = trackZ(build(game(0.4f), 1), 0f);
        assertEquals(at0.size(), at04.size());
        for (int i = 0; i < at0.size(); i++) {
            assertEquals(at0.get(i) - 0.4f, at04.get(i), 0.001f);
        }
    }

    @Test
    void nothingBeyondTheFogIsIncluded() {
        Scene3D scene = build(game(0f, Obstacle.of(Kind.MINECART, 1, 59f)), 1);
        float eyeZ = scene.camera().eye().z();
        List<Box> scenery = new ArrayList<>();
        new DashScenery(DashWorld.flat().seed()).props(DashWorld.flat(), DashScene.propsFrom(eyeZ), DashScene.PROPS_TO,
                0f, scenery);
        assertFalse(scenery.isEmpty());
        int props = 0;
        for (Box b : scene.boxes()) {
            Vec3 o = origin(b);
            if (scenery.stream().anyMatch(m -> sameBox(b, m))) {
                props++;
                assertTrue(boundsOf(b)[2] <= DashScene.PROPS_TO + DashScenery.MOST_FORWARD, "a prop at z " + o.z());
            } else {
                assertTrue(o.z() - eyeZ < scene.fogEnd() + 1f, "a box at z " + o.z());
            }
        }
        assertEquals(scenery.size(), props, "the scenery is all drawn");
        assertEquals(35f, scene.fogStart());
        assertEquals(58f, scene.fogEnd());
        assertEquals(0xFFE39A62, scene.fogColor());
    }

    @Test
    void cameraLooksAtTheRunnerFromBehind() {
        Scene3D scene = build(game(0f), 1);
        Vec3 p = scene.camera().project(new Vec3(0, 0.9f, 0), ASPECT);
        assertEquals(0.5f, p.x(), 0.05f);
        assertTrue(p.y() > 0.55f && p.y() < 0.9f, "y " + p.y());
    }

    static Vec3 worldMin(Box b) {
        float[] m = {Float.MAX_VALUE, Float.MAX_VALUE, Float.MAX_VALUE};
        float[] x = {-Float.MAX_VALUE, -Float.MAX_VALUE, -Float.MAX_VALUE};
        for (int i = 0; i < 8; i++) {
            Vec3 p = b.transform().transformPoint(new Vec3(
                    (i & 1) == 0 ? b.from().x() : b.to().x(), (i & 2) == 0 ? b.from().y() : b.to().y(),
                    (i & 4) == 0 ? b.from().z() : b.to().z()));
            m[0] = Math.min(m[0], p.x()); m[1] = Math.min(m[1], p.y()); m[2] = Math.min(m[2], p.z());
            x[0] = Math.max(x[0], p.x()); x[1] = Math.max(x[1], p.y()); x[2] = Math.max(x[2], p.z());
        }
        return new Vec3(m[0], m[1], m[2]);
    }

    static Vec3 worldMax(Box b) {
        Vec3 min = worldMin(b);
        Vec3 size = new Vec3(b.to().x() - b.from().x(), b.to().y() - b.from().y(), b.to().z() - b.from().z());
        return min.plus(size);
    }

    static final Obstacle PIT = Obstacle.of(Kind.GAP, 2, 10.3f);

    @Test
    void thePitsWallsAndFloorSpanExactlyTheGap() {
        for (float ahead : new float[] {0f, 0.2f, 0.45f}) pitSpansTheGap(ahead);
    }

    static void pitSpansTheGap(float ahead) {
        Scene3D scene = build(game(0.37f, PIT), ahead, 1);
        float z0 = PIT.z() - ahead;
        List<Box> walls = boxesWith(scene, "dirt").stream()
                .filter(b -> b.faces().containsKey(Face.EAST) || b.faces().containsKey(Face.WEST)).toList();
        List<Box> water = boxesWith(scene, "water_still").stream().filter(b -> b.faces().containsKey(Face.UP)).toList();
        for (Face face : new Face[] {Face.EAST, Face.WEST, Face.UP}) {
            List<Box> pieces = (face == Face.UP ? water : walls).stream().filter(b -> b.faces().containsKey(face)).toList();
            assertFalse(pieces.isEmpty(), "no " + face + " wall");
            float lo = Float.MAX_VALUE, hi = -Float.MAX_VALUE;
            for (Box b : pieces) {
                assertTrue(worldMax(b).z() - worldMin(b).z() <= 1.0001f, "a piece longer than a block");
                lo = Math.min(lo, worldMin(b).z());
                hi = Math.max(hi, worldMax(b).z());
            }
            assertEquals(z0, lo, 0.001f, face + " wall start, ahead " + ahead);
            assertEquals(z0 + DashScene.GAP_LENGTH, hi, 0.001f, face + " wall end, ahead " + ahead);
        }
    }

    @Test
    void noTileSurfaceCoversThePitsOpening() {
        for (int lane = 0; lane < 3; lane++) {
            for (float distance : new float[] {0f, 0.37f, 0.5f, 0.9f}) {
                for (float ahead : new float[] {0f, 0.3f}) {
                    Obstacle gap = Obstacle.of(Kind.GAP, lane, 10.3f);
                    Scene3D scene = build(game(distance, gap), ahead, 1);
                    float x0 = (1 - lane) * 1.5f - 0.5f, x1 = x0 + 1f, z0 = gap.z() - ahead, z1 = z0 + DashScene.GAP_LENGTH;
                    for (Box b : scene.boxes()) {
                        boolean tileTop = (textured(b, "gravel") || textured(b, "rail") || textured(b, "grass_block_top"))
                                && b.faces().containsKey(Face.UP);
                        if (!tileTop) continue;
                        Vec3 lo = worldMin(b), hi = worldMax(b);
                        boolean overlaps = lo.x() < x1 - 1e-4f && hi.x() > x0 + 1e-4f && lo.z() < z1 - 1e-4f && hi.z() > z0 + 1e-4f;
                        assertFalse(overlaps, "lane " + lane + " distance " + distance + " ahead " + ahead
                                + ": a tile covers the pit at x " + lo.x() + ".." + hi.x() + " z " + lo.z() + ".." + hi.z());
                    }
                }
            }
        }
    }

    @Test
    void aTileCutByThePitKeepsItsTextureDensity() {
        Scene3D scene = build(game(0f, PIT), 1);
        int cut = 0;
        for (Box b : scene.boxes()) {
            if (!textured(b, "gravel") || Math.abs(origin(b).x() + 1.5f) > 0.01f) continue;
            float length = worldMax(b).z() - worldMin(b).z();
            var up = b.faces().get(Face.UP);
            assertEquals(16f * length, up.v1() - up.v0(), 0.001f, "v span is proportional to the length at z " + origin(b).z());
            if (length < 0.99f) cut++;
        }
        assertEquals(2, cut, "one piece before the pit and one after it");
    }

    @Test
    void theLaneAheadStaysInViewAtTheJumpsPeak() {
        Scene3D scene = DashScene.build(game(0f), 0f, shown(1, 1.1f, Limbs.jump()), SKIN);
        float top = -Float.MAX_VALUE, far = -Float.MAX_VALUE;
        for (Box b : scene.boxes()) {
            if (b.faces().values().stream().noneMatch(f -> f.texture() instanceof TextureRef.Skin)) continue;
            top = Math.max(top, worldMax(b).y());
            far = Math.max(far, worldMax(b).z());
        }
        Vec3 eye = scene.camera().eye();
        float z = 12f;
        float y = eye.y() - eye.y() * (far - eye.z()) / (z - eye.z());
        assertTrue(y > top, "the sight line is at " + y + " over the runner, whose top is at " + top);
    }

    @Test
    void theSkyMeetsTheFoggedTrackAtTheHorizon() {
        for (float lift : new float[] {0f, 1.1f}) {
            Scene3D scene = DashScene.build(game(0f), 0f, shown(1, lift, Limbs.jump()), SKIN);
            float horizon = DashCamera.horizonY(scene.camera(), ASPECT);
            assertTrue(horizon > 0.2f && horizon < 0.6f, "horizon " + horizon);
            Vec3 farEnd = scene.camera().project(new Vec3(0, 0, DashScene.FOG_END - 4.5f), ASPECT);
            assertTrue(farEnd.y() >= horizon && farEnd.y() - horizon < 0.07f, "far end " + farEnd.y() + " horizon " + horizon);
        }
    }

    @Test
    void aTrainsRoofIsDrawnAtRoofY() {
        Scene3D scene = build(game(0f, Obstacle.train(0, 12f, 2, false, false)), 1);
        List<Box> roof = boxesWith(scene, "oak_planks").stream().filter(b -> b.faces().containsKey(Face.UP)).toList();
        assertFalse(roof.isEmpty(), "the roof is drawn");
        for (Box b : roof) {
            assertEquals(ROOF_Y, worldMax(b).y(), 1e-4f, "a roof plank");
            assertTrue(worldMin(b).x() >= 1.5f - 0.6f - 1e-4f && worldMax(b).x() <= 1.5f + 0.6f + 1e-4f, "in the train's lane");
        }
        List<Box> cars = painted(scene, MINECART);
        assertFalse(cars.isEmpty(), "the cars are drawn");
        float front = Float.MAX_VALUE;
        for (Box b : cars) front = Math.min(front, worldMin(b).z());
        assertEquals(12f, front, 1e-4f, "the front is where the rules put it");
        assertTrue(boxesWith(build(game(0f, Obstacle.train(0, 12f, 1, true, false)), 1), "rail").stream()
                .anyMatch(b -> DashModels.bounds(List.of(b))[4] > 1f), "a ramp's rail climbs in front of a ramped train");
    }

    static float furnaceFront(Scene3D scene) {
        float front = Float.MAX_VALUE;
        for (Box b : scene.boxes()) {
            var north = b.faces().get(Face.NORTH);
            if (north != null && north.texture().equals(new TextureRef.Block("minecraft:block/furnace_front_on"))) {
                front = Math.min(front, worldMin(b).z());
            }
        }
        assertTrue(front < Float.MAX_VALUE, "a furnace front is drawn");
        return front;
    }

    @Test
    void aRollingTrainIsDrawnWhereTheRulesPutIt() {
        float start = 0.2f, meet = start + 30f;
        for (float ahead : new float[] {0f, 0.3f, 0.6f}) {
            DashGame g = game(start, Obstacle.train(2, 30f, 1, false, true));
            float d = start + ahead;
            float expected = meet + ROLL * (meet - d) - d;
            assertEquals(expected, furnaceFront(build(g, ahead, 1)), 1e-3f, "ahead " + ahead);
        }
        assertEquals(furnaceFront(build(game(0.5f, Obstacle.train(2, 29.7f, 1, false, true)), 0f, 1)),
                furnaceFront(build(game(0.2f, Obstacle.train(2, 30f, 1, false, true)), 0.3f, 1)), 1e-3f);
    }

    @Test
    void pickupsAreDrawnAtTheirHeights() {
        DashGame g = game(0f, Obstacle.diamond(0, 10f, 0f), Obstacle.diamond(1, 12f, ROOF_Y), Obstacle.diamond(2, 14f, FLIGHT_Y),
                Obstacle.powerUp(0, 16f, PowerUp.LEAPING));
        Scene3D scene = build(g, 0f, 1);
        float[] heights = {0f, ROOF_Y, FLIGHT_Y};
        for (int lane = 0; lane < 3; lane++) {
            float x = (1 - lane) * 1.5f;
            List<Box> diamond = boxesWith(scene, "diamond_block").stream().filter(b -> Math.abs(origin(b).x() - x) < 0.01f).toList();
            assertEquals(1, diamond.size(), "lane " + lane);
            assertEquals(heights[lane] + DashModels.PICKUP_HOVER, DashModels.bounds(diamond)[1], 1e-4f, "lane " + lane);
        }
        List<Box> bottle = boxesWith(scene, "glass");
        assertFalse(bottle.isEmpty(), "the potion is drawn");
        float[] b = DashModels.bounds(bottle);
        assertEquals(DashModels.PICKUP_HOVER, b[1], 1e-4f, "the potion's base");
        assertEquals(16f, (b[2] + b[5]) / 2, 0.01f);
    }

    @Test
    void aFlyingRunnerWearsElytraAndTheCameraPullsBack() {
        DashGame g = game(0f);
        g.startPower(PowerUp.ELYTRA);
        Shown flying = new Shown(1, FLIGHT_Y, FLIGHT_Y, Limbs.glide(), 0f, CHASE_FAR, 1, 0f, 0f, 1f);
        Scene3D scene = DashScene.build(g, 0f, flying, SKIN);
        Mat4 root = Mat4.translation(0f, FLIGHT_Y, 0f);
        assertEquals(PlayerModel.boxes(root, Limbs.glide(), SKIN), runner(scene), "gliding at its height");
        assertEquals(DashMobs.elytraWorn(PlayerModel.bodyRoot(root, Limbs.glide()), 1f), painted(scene, ELYTRA), "elytra spread on its back");
        Camera ground = build(game(0f), 1).camera(), air = scene.camera();
        assertEquals(ground.eye().z() - 2f, air.eye().z(), 1e-4f, "pulled back");
        assertEquals(ground.eye().y() + FLIGHT_Y + 4f, air.eye().y(), 1e-4f, "and up");
        assertEquals(ground.target().y() + FLIGHT_Y, air.target().y(), 1e-4f);
        assertTrue(painted(build(game(0f), 1), ELYTRA).isEmpty(), "no elytra on the ground");
    }

    @Test
    void theCameraRisesWithTheRoof() {
        Camera ground = build(game(0f), 1).camera();
        assertEquals(2.8f, ground.eye().y(), 1e-4f);
        assertEquals(-4.5f, ground.eye().z(), 1e-4f);
        assertEquals(1.0f, ground.target().y(), 1e-4f);
        Camera roof = DashScene.build(game(0f), 0f, new Shown(1, ROOF_Y, ROOF_Y, Limbs.stand(), 0f, CHASE_FAR, 1, 0f, 0f, 0f), SKIN).camera();
        assertEquals(2.8f + ROOF_Y, roof.eye().y(), 1e-4f, "the eye rises with the level");
        assertEquals(1.0f + ROOF_Y, roof.target().y(), 1e-4f);
        assertEquals(ground.eye().z(), roof.eye().z(), 1e-4f);
        Camera jump = DashScene.build(game(0f), 0f, new Shown(1, ROOF_Y + 1f, ROOF_Y, Limbs.jump(), 0f, CHASE_FAR, 1, 0f, 0f, 0f), SKIN).camera();
        assertEquals(2.8f + ROOF_Y + 1.5f, jump.eye().y(), 1e-4f, "a jump from the roof lifts it as a jump from the ground");
        assertEquals(1.0f + ROOF_Y + 0.8f, jump.target().y(), 1e-4f);
    }

    static float[] boundsOf(Box b) {
        float[] r = {Float.MAX_VALUE, Float.MAX_VALUE, Float.MAX_VALUE, -Float.MAX_VALUE, -Float.MAX_VALUE, -Float.MAX_VALUE};
        for (int i = 0; i < 8; i++) {
            Vec3 p = b.transform().transformPoint(new Vec3((i & 1) == 0 ? b.from().x() : b.to().x(),
                    (i & 2) == 0 ? b.from().y() : b.to().y(), (i & 4) == 0 ? b.from().z() : b.to().z()));
            r[0] = Math.min(r[0], p.x()); r[1] = Math.min(r[1], p.y()); r[2] = Math.min(r[2], p.z());
            r[3] = Math.max(r[3], p.x()); r[4] = Math.max(r[4], p.y()); r[5] = Math.max(r[5], p.z());
        }
        return r;
    }

    static boolean sameBox(Box a, Box b) {
        if (!a.faces().equals(b.faces())) return false;
        float[] ra = boundsOf(a), rb = boundsOf(b);
        for (int i = 0; i < 6; i++) if (Math.abs(ra[i] - rb[i]) > 1e-4f) return false;
        return true;
    }

    static boolean draws(Scene3D scene, List<Box> model) {
        for (Box m : model) {
            if (scene.boxes().stream().noneMatch(b -> sameBox(b, m))) return false;
        }
        return true;
    }

    static boolean drawsAnyOf(Scene3D scene, List<Box> model) {
        for (Box m : model) {
            if (scene.boxes().stream().anyMatch(b -> sameBox(b, m))) return true;
        }
        return false;
    }

    static final long WORLD_SEED = 3L;

    static float[] boundaries(DashWorld world) {
        float gateway = world.regionAt(0f).to();
        DashWorld.Region r = world.regionAt(0f);
        while (r.biome() != Biome.NETHER) r = world.regionAt(r.to());
        return new float[] {gateway, r.from(), r.to()};
    }

    static DashGame inWorld(DashWorld world, float distance, Obstacle... course) {
        return new DashGame(List.of(course), distance, DashLoadout.STARTER, world);
    }

    static List<Box> themed(DashWorld world, float at, Obstacle o, float ahead) {
        DashTheme theme = DashTheme.of(world.biomeAt(at));
        float x = (1 - o.lane()) * 1.5f, z = o.z() - ahead;
        return switch (o.kind()) {
            case MINECART -> theme.wall(x, z);
            case LOW_BEAM -> theme.beam(x, z);
            case GAP -> theme.gap(x, z, DashScene.GAP_LENGTH);
            default -> throw new IllegalArgumentException(o.kind().toString());
        };
    }

    @Test
    void anObstacleTakesTheThemeAtItsOwnDistance() {
        DashWorld world = new DashWorld(WORLD_SEED);
        for (float boundary : boundaries(world)) {
            assertTrue(world.biomeAt(boundary - 3f) != world.biomeAt(boundary + 3f), "a boundary at " + boundary);
            float start = boundary - 20f;
            Obstacle[] course = {
                    Obstacle.of(Kind.MINECART, 0, 20f - 3f), Obstacle.of(Kind.MINECART, 0, 20f + 3f),
                    Obstacle.of(Kind.LOW_BEAM, 1, 20f - 3f), Obstacle.of(Kind.LOW_BEAM, 1, 20f + 3f),
                    Obstacle.of(Kind.GAP, 2, 20f - 5f), Obstacle.of(Kind.GAP, 2, 20f + 3f)};
            DashGame game = inWorld(world, start, course);
            for (float ahead : new float[] {0f, 0.3f}) {
                Scene3D scene = build(game, ahead, 1);
                for (Obstacle o : game.visible()) {
                    float at = game.distance() + o.z();
                    assertTrue(draws(scene, themed(world, at, o, ahead)), o.kind() + " at " + at + " near " + boundary
                            + " is drawn in the " + world.biomeAt(at) + " theme, ahead " + ahead);
                }
            }
        }
    }

    @Test
    void anObstacleStraddlingABoundaryIsNotSplit() {
        DashWorld world = new DashWorld(WORLD_SEED);
        for (float boundary : boundaries(world)) {
            float start = boundary - 20f;
            Obstacle[] course = {
                    Obstacle.of(Kind.MINECART, 0, 20f - 0.3f),
                    Obstacle.of(Kind.GAP, 2, 20f - 0.8f),
                    Obstacle.of(Kind.LOW_BEAM, 1, 20f)};
            DashGame game = inWorld(world, start, course);
            Scene3D scene = build(game, 0f, 1);
            for (Obstacle o : game.visible()) {
                float at = game.distance() + o.z();
                Biome front = world.biomeAt(at);
                Biome other = front == world.biomeAt(boundary - 3f) ? world.biomeAt(boundary + 3f) : world.biomeAt(boundary - 3f);
                List<Box> own = themed(world, at, o, 0f);
                assertTrue(draws(scene, own), o.kind() + " over " + boundary + " is wholly in its front's " + front + " theme");
                List<Box> split = switch (o.kind()) {
                    case MINECART -> DashTheme.of(other).wall((1 - o.lane()) * 1.5f, o.z());
                    case LOW_BEAM -> DashTheme.of(other).beam((1 - o.lane()) * 1.5f, o.z());
                    default -> DashTheme.of(other).gap((1 - o.lane()) * 1.5f, o.z(), DashScene.GAP_LENGTH);
                };
                List<Box> foreign = split.stream().filter(b -> own.stream().noneMatch(m -> sameBox(b, m))).toList();
                assertFalse(drawsAnyOf(scene, foreign), o.kind() + " over " + boundary + " has no part in the " + other + " theme");
            }
        }
    }

    @Test
    void groundAndBedTakeTheBiomeAtTheirOwnDistance() {
        DashWorld world = new DashWorld(WORLD_SEED);
        for (float boundary : boundaries(world)) {
            for (float ahead : new float[] {0f, 0.45f}) {
                DashGame game = inWorld(world, boundary - 20f);
                Scene3D scene = build(game, ahead, 1);
                int ground = 0, bed = 0;
                for (Box b : scene.boxes()) {
                    Vec3 o = origin(b);
                    FaceUv up = b.faces().get(Face.UP);
                    if (up == null) continue;
                    float at = Math.round(game.distance() + ahead + o.z());
                    DashTheme theme = DashTheme.of(world.biomeAt(at));
                    if (Math.abs(o.y() + 1f / 16f) < 1e-4f && o.x() == 0f) {
                        float w = b.to().x() - b.from().x();
                        DashTheme.Tex tex = w == 1f ? theme.groundTop() : theme.strip();
                        assertEquals(tex.sprite(), up.texture(), "ground at " + at + " near " + boundary);
                        assertEquals(tex.tint(), up.tint(), "ground at " + at);
                        ground++;
                    } else if (o.y() == 0f && Math.abs(b.from().y() + 1f / 16f) < 1e-4f && b.from().x() == -0.5f
                            && b.to().x() == 0.5f) {
                        assertEquals(theme.trackBed().sprite(), up.texture(), "bed at " + at + " near " + boundary);
                        bed++;
                    }
                }
                assertTrue(ground > 100 && bed > 100, "tiles found: " + ground + ", " + bed);
            }
        }
    }

    @Test
    void theSkyAndFogAreTheRunnersBiomes() {
        DashWorld world = new DashWorld(WORLD_SEED);
        for (float boundary : boundaries(world)) {
            for (float d : new float[] {boundary - 30f, boundary - 1f, boundary, boundary + 2.5f, boundary + 30f}) {
                for (float ahead : new float[] {0f, 0.4f}) {
                    DashGame game = inWorld(world, d);
                    Scene3D scene = build(game, ahead, 1);
                    float runner = game.distance() + ahead;
                    assertEquals(DashTheme.horizon(world, runner), scene.fogColor(), "the fog is the horizon's at " + runner);
                    assertEquals(DashScene.horizon(game, runner), scene.fogColor());
                    assertEquals(DashTheme.skyTop(world, runner), DashScene.skyTop(game, runner));
                    assertEquals(DashScene.FOG_START, scene.fogStart(), "the fog's reach never changes");
                    assertEquals(DashScene.FOG_END, scene.fogEnd());
                }
            }
        }
    }

    @Test
    void aNetherGapIsDrawnAsLavaExactlyWhereAStriderWalksIt() {
        DashWorld world = new DashWorld(WORLD_SEED);
        float[] b = boundaries(world);
        TextureRef lava = new TextureRef.Block("minecraft:block/lava_still");
        DashLoadout strider = new DashLoadout(null, 1, 0, Mount.STRIDER, Chaser.ZOMBIE);
        float[] offsets = {-2f, -1f, -1e-2f, -1e-3f, -5e-4f, -2.5e-4f, -1e-4f, -1e-5f, 0f, 1e-5f, 1e-4f, 2.5e-4f, 5e-4f, 1e-3f, 1e-2f, 1f, 2f};
        int lavas = 0, pits = 0;
        for (float boundary : new float[] {b[1], b[2]}) {
            java.util.Random rng = new java.util.Random(7);
            List<float[]> trials = new ArrayList<>();
            for (float start : new float[] {boundary - 20f, boundary - 20.1f, boundary - 19.9f}) {
                for (float offset : offsets) trials.add(new float[] {start, offset});
            }
            for (int i = 0; i < 400; i++) {
                trials.add(new float[] {boundary - 20f + rng.nextFloat() * 4f, (rng.nextFloat() - 0.5f) * 2e-3f});
            }
            for (float[] trial : trials) {
                float start = trial[0], offset = trial[1];
                {
                    float front = boundary + offset - start;
                    DashGame game = new DashGame(List.of(Obstacle.of(Kind.GAP, 1, front)), start, strider, world);
                    assertTrue(game.useSaddle());
                    List<Boolean> drawn = new ArrayList<>();
                    double passed = game.distance() + front + DashScene.GAP_LENGTH;
                    for (int i = 0; i < 100 && game.distance() < passed && game.riding(); i++) {
                        Obstacle o = game.visible().get(0);
                        if (o.z() > 0f) {
                            Scene3D scene = build(game, 0f, 1);
                            drawn.add(scene.boxes().stream().anyMatch(box -> {
                                float[] r = boundsOf(box);
                                return r[2] >= o.z() - 1e-3f && r[5] <= o.z() + DashScene.GAP_LENGTH + 1e-3f
                                        && box.faces().values().stream().anyMatch(f -> f.texture().equals(lava));
                            }));
                        }
                        game.tick();
                    }
                    boolean walked = game.riding() && !game.over();
                    assertTrue(drawn.size() > 5, "the gap was in view for a while");
                    for (int i = 0; i < drawn.size(); i++) {
                        assertEquals(walked, drawn.get(i), "frame " + i + " of the gap at " + (start + front) + " (boundary "
                                + boundary + " + " + offset + ")");
                    }
                    if (walked) lavas++;
                    else pits++;
                }
            }
        }
        assertTrue(lavas > 0 && pits > 0, "both kinds were tried: " + lavas + " lava, " + pits + " pits");
    }

    @Test
    void theRunnerBlinksWhileInvulnerable() {
        DashGame even = game(0f), odd = game(0f);
        even.protect(DashGame.INVULN_TICKS);
        odd.protect(DashGame.INVULN_TICKS - 1);
        assertFalse(runner(build(even, 0f, 1)).isEmpty(), "drawn on even ticks");
        assertTrue(runner(build(odd, 0f, 1)).isEmpty(), "not on odd ones");
        assertFalse(runner(build(game(0f), 0f, 1)).isEmpty(), "drawn when not protected");
        DashGame riding = new DashGame(List.of(), 0f, new DashLoadout(null, 1, 0, Mount.PIG, Chaser.ZOMBIE));
        riding.useSaddle();
        riding.protect(DashGame.INVULN_TICKS - 1);
        Scene3D scene = DashScene.build(riding, 0f, new Shown(1, 0f, 0f, Limbs.ride(), 0f, CHASE_FAR, 1, 0f, 0f, 0f), SKIN);
        assertTrue(painted(scene, PIG).isEmpty(), "its mount blinks with it");
    }
}
