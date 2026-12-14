package com.elongatedorange.ophone.core.games.dash;

import static com.elongatedorange.ophone.core.games.dash.DashGame.BEAM_TOP;
import static com.elongatedorange.ophone.core.games.dash.DashGame.BEAM_UNDER;
import static com.elongatedorange.ophone.core.games.dash.DashGame.CAR_LENGTH;
import static com.elongatedorange.ophone.core.games.dash.DashGame.MINECART_HALF_LENGTH;
import static com.elongatedorange.ophone.core.games.dash.DashGame.RAMP_LENGTH;
import static com.elongatedorange.ophone.core.games.dash.DashGame.ROOF_Y;
import static com.elongatedorange.ophone.core.games.dash.DashGame.WALL_TOP;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.elongatedorange.ophone.core.ui.FigureLayout.Overlay;
import com.elongatedorange.ophone.core.ui.FigurePose;
import com.elongatedorange.ophone.core.ui.SkinInfo;
import com.elongatedorange.ophone.core.ui.scene.Box;
import com.elongatedorange.ophone.core.ui.scene.Face;
import com.elongatedorange.ophone.core.ui.scene.FaceUv;
import com.elongatedorange.ophone.core.ui.scene.Mat4;
import com.elongatedorange.ophone.core.ui.scene.PlayerModel;
import com.elongatedorange.ophone.core.ui.scene.TextureRef;
import com.elongatedorange.ophone.core.ui.scene.Vec3;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;

class DashModelsTest {
    private static final Set<TextureRef> KNOWN = Set.of(
            new TextureRef.Skin(),
            new TextureRef.Entity("minecraft:textures/entity/minecart.png", 64, 32),
            new TextureRef.Block("minecraft:block/tnt_side"),
            new TextureRef.Block("minecraft:block/tnt_top"),
            new TextureRef.Block("minecraft:block/tnt_bottom"),
            new TextureRef.Block("minecraft:block/oak_planks"),
            new TextureRef.Block("minecraft:block/dirt"),
            new TextureRef.Block("minecraft:block/diamond_block"),
            new TextureRef.Block("minecraft:block/rail"),
            new TextureRef.Block("minecraft:block/gravel"),
            new TextureRef.Block("minecraft:block/grass_block_top"),
            new TextureRef.Block("minecraft:block/furnace_front_on"),
            new TextureRef.Block("minecraft:block/glass"),
            new TextureRef.Block("minecraft:block/white_concrete"),
            new TextureRef.Entity("minecraft:textures/entity/elytra.png", 64, 32),
            new TextureRef.Entity("minecraft:textures/entity/enchanting_table_book.png", 64, 32),
            new TextureRef.Entity("minecraft:textures/entity/zombie/zombie.png", 64, 64),
            new TextureRef.Entity("minecraft:textures/entity/allay/allay.png", 32, 32),
            new TextureRef.Entity("minecraft:textures/entity/pig/pig.png", 64, 64),
            new TextureRef.Entity("minecraft:textures/entity/skeleton/skeleton.png", 64, 32),
            new TextureRef.Entity("minecraft:textures/item/bow.png", 16, 16),
            new TextureRef.Entity("minecraft:textures/entity/creeper/creeper.png", 64, 32),
            new TextureRef.Entity("minecraft:textures/entity/enderman/enderman.png", 64, 32),
            new TextureRef.Entity("minecraft:textures/entity/enderman/enderman_eyes.png", 64, 32),
            new TextureRef.Entity("minecraft:textures/entity/wither/wither.png", 64, 64),
            new TextureRef.Entity("minecraft:textures/entity/warden/warden.png", 128, 128),
            new TextureRef.Entity("minecraft:textures/entity/horse/horse_brown.png", 64, 64),
            new TextureRef.Entity("minecraft:textures/entity/strider/strider.png", 64, 128),
            new TextureRef.Entity("minecraft:textures/entity/camel/camel.png", 128, 128),
            new TextureRef.Block("minecraft:block/dirt_path_top"),
            new TextureRef.Block("minecraft:block/sand"),
            new TextureRef.Block("minecraft:block/sandstone"),
            new TextureRef.Block("minecraft:block/sandstone_top"),
            new TextureRef.Block("minecraft:block/cut_sandstone"),
            new TextureRef.Block("minecraft:block/snow"),
            new TextureRef.Block("minecraft:block/red_sand"),
            new TextureRef.Block("minecraft:block/terracotta"),
            new TextureRef.Block("minecraft:block/netherrack"),
            new TextureRef.Block("minecraft:block/blackstone"),
            new TextureRef.Block("minecraft:block/hay_block_side"),
            new TextureRef.Block("minecraft:block/hay_block_top"),
            new TextureRef.Block("minecraft:block/packed_ice"),
            new TextureRef.Block("minecraft:block/mossy_cobblestone"),
            new TextureRef.Block("minecraft:block/magma"),
            new TextureRef.Block("minecraft:block/spruce_planks"),
            new TextureRef.Block("minecraft:block/spruce_log"),
            new TextureRef.Block("minecraft:block/jungle_log"),
            new TextureRef.Block("minecraft:block/jungle_log_top"),
            new TextureRef.Block("minecraft:block/vine"),
            new TextureRef.Block("minecraft:block/dark_oak_planks"),
            new TextureRef.Block("minecraft:block/dark_oak_log"),
            new TextureRef.Block("minecraft:block/dark_oak_log_top"),
            new TextureRef.Block("minecraft:block/nether_bricks"),
            new TextureRef.Block("minecraft:block/oak_log"),
            new TextureRef.Block("minecraft:block/oak_leaves"),
            new TextureRef.Block("minecraft:block/birch_log"),
            new TextureRef.Block("minecraft:block/birch_leaves"),
            new TextureRef.Block("minecraft:block/poppy"),
            new TextureRef.Block("minecraft:block/dandelion"),
            new TextureRef.Block("minecraft:block/cornflower"),
            new TextureRef.Block("minecraft:block/short_grass"),
            new TextureRef.Block("minecraft:block/tall_grass_bottom"),
            new TextureRef.Block("minecraft:block/tall_grass_top"),
            new TextureRef.Block("minecraft:block/cobblestone"),
            new TextureRef.Block("minecraft:block/oak_door_bottom"),
            new TextureRef.Block("minecraft:block/oak_door_top"),
            new TextureRef.Block("minecraft:block/cactus_side"),
            new TextureRef.Block("minecraft:block/cactus_top"),
            new TextureRef.Block("minecraft:block/dead_bush"),
            new TextureRef.Block("minecraft:block/spruce_leaves"),
            new TextureRef.Block("minecraft:block/jungle_leaves"),
            new TextureRef.Block("minecraft:block/melon_side"),
            new TextureRef.Block("minecraft:block/melon_top"),
            new TextureRef.Block("minecraft:block/orange_terracotta"),
            new TextureRef.Block("minecraft:block/yellow_terracotta"),
            new TextureRef.Block("minecraft:block/white_terracotta"),
            new TextureRef.Block("minecraft:block/glowstone"),
            new TextureRef.Block("minecraft:block/crimson_stem"),
            new TextureRef.Block("minecraft:block/nether_wart_block"),
            new TextureRef.Block("minecraft:block/shroomlight"),
            new TextureRef.Block("minecraft:block/water_still"),
            new TextureRef.Block("minecraft:block/lava_still"),
            new TextureRef.Entity("minecraft:textures/entity/chest/normal.png", 64, 64));

    private static float[] bounds(List<Box> boxes) {
        float[] r = {Float.MAX_VALUE, Float.MAX_VALUE, Float.MAX_VALUE, -Float.MAX_VALUE, -Float.MAX_VALUE, -Float.MAX_VALUE};
        for (Box b : boxes) {
            for (int i = 0; i < 8; i++) {
                Vec3 p = b.transform().transformPoint(new Vec3(
                        (i & 1) == 0 ? b.from().x() : b.to().x(),
                        (i & 2) == 0 ? b.from().y() : b.to().y(),
                        (i & 4) == 0 ? b.from().z() : b.to().z()));
                r[0] = Math.min(r[0], p.x());
                r[1] = Math.min(r[1], p.y());
                r[2] = Math.min(r[2], p.z());
                r[3] = Math.max(r[3], p.x());
                r[4] = Math.max(r[4], p.y());
                r[5] = Math.max(r[5], p.z());
            }
        }
        return r;
    }

    @Test
    void minecartIsTallerThanTheJumpPeak() {
        float[] b = bounds(DashModels.tntMinecart(0, 5));
        assertTrue(b[4] >= 1.4f && b[4] < 1.6f, "top " + b[4]);
        assertTrue(b[1] > 0f && b[1] < 0.1f, "the wheels' bottom " + b[1]);
        assertEquals(2 * MINECART_HALF_LENGTH, b[5] - b[2], 1e-3f);
        assertEquals(2 * MINECART_HALF_LENGTH * 16 / 20, b[3] - b[0], 1e-3f);
        assertEquals(5f, (b[2] + b[5]) / 2, 1e-3f);
    }

    @Test
    void modelsUseTheRuleHeights() {
        float[] cart = bounds(DashModels.tntMinecart(0, 5));
        assertEquals(WALL_TOP, cart[4], 1e-4f, "the minecart's top");
        assertEquals(5 - MINECART_HALF_LENGTH, cart[2], 1e-4f, "the minecart's front");
        assertEquals(5 + MINECART_HALF_LENGTH, cart[5], 1e-4f, "the minecart's rear");
        float under = Float.MAX_VALUE, top = -Float.MAX_VALUE;
        for (Box b : DashModels.lowBeam(0, 3)) {
            float[] r = bounds(List.of(b));
            if (r[0] < 0.5f - 1e-4f && r[3] > -0.5f + 1e-4f) {
                under = Math.min(under, r[1]);
                top = Math.max(top, r[4]);
            }
        }
        assertEquals(BEAM_UNDER, under, 1e-4f, "the beam's underside");
        assertEquals(BEAM_TOP, top, 1e-4f, "the beam's top");
        assertEquals(ROOF_Y, bounds(DashModels.train(0, 10, 2, false, false))[4], 1e-4f, "the train's roof");
        assertEquals(ROOF_Y, bounds(DashModels.train(0, 10, 2, true, false))[4], 1e-4f, "the ramped train's roof");
    }

    @Test
    void theBarrierIsOpenOnlyBelowNineTenthsOverTheTrack() {
        List<Box> beam = DashModels.lowBeam(0, 3);
        float[] all = bounds(beam);
        assertEquals(0f, all[1], 1e-4f, "the posts stand on the ground");
        assertEquals(BEAM_TOP, all[4], 1e-4f);
        assertEquals(-0.75f, all[0], 1e-4f, "the posts are at the lane's edges");
        assertEquals(0.75f, all[3], 1e-4f);
        float overTrack = Float.MAX_VALUE, top = -Float.MAX_VALUE;
        for (Box b : beam) {
            float[] r = bounds(List.of(b));
            if (r[0] < 0.5f - 1e-4f && r[3] > -0.5f + 1e-4f) {
                overTrack = Math.min(overTrack, r[1]);
                top = Math.max(top, r[4]);
            }
        }
        assertEquals(BEAM_UNDER, overTrack, 1e-4f, "the underside over the track");
        assertEquals(BEAM_TOP, top, 1e-4f, "closed up to the top over the track");
    }

    @Test
    void aJumpCannotClearTheBarrier() {
        float[] peak = bounds(DashModels.runner(0, 1.1f, FigurePose.JUMP, 0f, new SkinInfo(false, EnumSet.allOf(Overlay.class))));
        assertTrue(peak[4] < BEAM_TOP, "the head at the peak, " + peak[4] + ", is under the barrier's top");
        assertTrue(peak[1] > 0.9f, "and the feet above its underside: the runner meets the barrier");
    }

    @Test
    void everyTextureIsKnown() {
        SkinInfo skin = new SkinInfo(true, EnumSet.allOf(Overlay.class));
        List<Box> all = new ArrayList<>();
        all.addAll(DashModels.runner(0, 0, FigurePose.RUN_A, 0.5f, skin));
        all.addAll(DashModels.tntMinecart(0, 4));
        all.addAll(DashModels.lowBeam(0, 4));
        all.addAll(DashModels.gapPit(0, 4, 3));
        all.addAll(DashModels.diamond(0, 0, 4, 0.7f));
        all.addAll(DashModels.trackTile(1, 4));
        all.addAll(DashModels.groundTile(3, 4));
        all.addAll(DashModels.train(0, 4, 3, true, false));
        all.addAll(DashModels.train(0, 4, 2, false, true));
        for (PowerUp p : PowerUp.values()) all.addAll(DashModels.pickup(p, 0, 0, 4, 0.7f));
        Mat4 root = Mat4.translation(0, 0, 4);
        all.addAll(DashMobs.zombie(root, 0.5f));
        all.addAll(DashMobs.allay(root, 0.3f));
        all.addAll(DashMobs.pig(root, 0.5f));
        for (Chaser c : Chaser.values()) {
            for (float grab = 0f; grab <= 1f; grab += 0.05f) all.addAll(DashChasers.boxes(c, root, 0.5f, grab));
        }
        for (Mount m : Mount.values()) {
            all.addAll(DashMounts.boxes(m, root, 0.5f));
            all.addAll(DashMounts.ducked(m, root));
        }
        all.addAll(DashMobs.elytraWorn(root, 0.5f));
        all.addAll(PlayerModel.boxes(root, PlayerModel.Limbs.glide(), new TextureRef.Skin(), false, true));
        for (Biome biome : Biome.values()) {
            DashTheme theme = DashTheme.of(biome);
            all.addAll(theme.wall(0, 4));
            all.addAll(theme.beam(0, 4));
            all.addAll(theme.gap(0, 4, DashScene.GAP_LENGTH));
            all.addAll(DashModels.trackTile(theme.bedFaces(), 1, 4, 3.5f, 4.5f));
            all.addAll(DashModels.trackTile(theme.bedFaces(), 1, 4, 3.7f, 4.2f));
            all.addAll(DashModels.flatTop(theme.groundFaces(), 2.5f, 3.5f, 4));
            all.addAll(DashModels.flatTop(theme.stripFaces(), 0.5f, 1f, 4));
            for (DashTheme.Tex tex : new DashTheme.Tex[] {theme.groundTop(), theme.groundSide(), theme.trackBed(), theme.strip()}) {
                assertTrue(KNOWN.contains(tex.sprite()), biome + ": unknown texture " + tex.sprite());
            }
        }
        for (DashScenery.Kind kind : DashScenery.Kind.values()) {
            for (int side : new int[] {1, -1}) {
                all.addAll(DashScenery.model(kind, side, false));
                all.addAll(DashScenery.model(kind, side, true));
            }
        }
        assertTrue(!all.isEmpty());
        for (Box b : all) {
            assertTrue(!b.faces().isEmpty(), "a box with no faces");
            for (FaceUv uv : b.faces().values()) {
                assertTrue(KNOWN.contains(uv.texture()), "unknown texture " + uv.texture());
                if (uv.texture() instanceof TextureRef.Block) {
                    for (float c : new float[] {uv.u0(), uv.u1(), uv.v0(), uv.v1()}) {
                        assertTrue(c >= -1e-4f && c <= 16.0001f, "a block UV outside its sprite: " + uv);
                    }
                }
            }
        }
    }

    @Test
    void laneTilesSitAtTheirLanes() {
        float[] left = bounds(DashModels.trackTile(0, 2));
        float[] right = bounds(DashModels.trackTile(2, 2));
        assertEquals(1.5f, (left[0] + left[3]) / 2, 1e-4f);
        assertEquals(-1.5f, (right[0] + right[3]) / 2, 1e-4f);
        assertEquals(0f, (bounds(DashModels.trackTile(1, 2))[0] + bounds(DashModels.trackTile(1, 2))[3]) / 2, 1e-4f);
    }

    @Test
    void pitIsFourBlocksDeepOverItsLength() {
        float[] b = bounds(DashModels.gapPit(0, 10, 3));
        assertTrue(b[1] < -4f && b[1] > -4.2f, "floor " + b[1]);
        assertEquals(0f, b[4], 1e-4f);
        assertEquals(10f, (b[2] + b[5]) / 2, 1e-4f);
    }

    @Test
    void pickupsAreSmallAndStandOnTheirBase() {
        List<List<Box>> models = new ArrayList<>();
        models.add(DashModels.diamond(1.5f, 2f, 7f, 0f));
        for (PowerUp p : PowerUp.values()) models.add(DashModels.pickup(p, 1.5f, 2f, 7f, 0f));
        for (List<Box> m : models) {
            float[] b = bounds(m);
            assertEquals(2f, b[1], 1e-3f, "the base is at y");
            assertEquals(1.5f, (b[0] + b[3]) / 2, 1e-3f, "centred on x");
            assertEquals(7f, (b[2] + b[5]) / 2, 1e-3f, "centred on z");
            assertTrue(b[4] - b[1] < 0.8f && b[3] - b[0] < 0.8f && b[5] - b[2] < 0.8f, "small: " + java.util.Arrays.toString(b));
            assertTrue(b[4] - b[1] > 0.25f, "but not tiny");
        }
        float[] spun = bounds(DashModels.pickup(PowerUp.FORTUNE, 1.5f, 2f, 7f, 1.1f));
        assertEquals(1.5f, (spun[0] + spun[3]) / 2, 0.15f);
        assertEquals(7f, (spun[2] + spun[5]) / 2, 0.15f);
    }

    @Test
    void aTrainsRoofIsAtRoofYAndItsFrontAtZ() {
        for (boolean ramp : new boolean[] {false, true}) {
            for (boolean rolling : ramp ? new boolean[] {false} : new boolean[] {false, true}) {
                List<Box> train = DashModels.train(-1.5f, 12f, 2, ramp, rolling);
                float[] b = bounds(train);
                String at = "ramp " + ramp + " rolling " + rolling;
                assertEquals(ROOF_Y, b[4], 1e-4f, at);
                assertEquals(12f, b[2], 1e-4f, "the front, " + at);
                assertEquals(-1.5f, (b[0] + b[3]) / 2, 1e-4f, at);
                boolean planks = false;
                for (Box box : train) {
                    FaceUv up = box.faces().get(Face.UP);
                    float[] r = bounds(List.of(box));
                    if (up != null && up.texture().equals(new TextureRef.Block("minecraft:block/oak_planks"))
                            && r[2] >= 12f + (ramp ? RAMP_LENGTH : 0f) - 1e-4f) {
                        assertEquals(ROOF_Y, r[4], 1e-4f, "a roof plank, " + at);
                        planks = true;
                    }
                }
                assertTrue(planks, "a planks roof, " + at);
            }
        }
        boolean furnace = false;
        for (Box box : DashModels.train(0, 12f, 2, false, true)) {
            FaceUv front = box.faces().get(Face.NORTH);
            if (front != null && front.texture().equals(new TextureRef.Block("minecraft:block/furnace_front_on"))) {
                assertEquals(12f, bounds(List.of(box))[2], 1e-4f);
                float[] b = bounds(List.of(box));
                assertEquals(1.2f, b[3] - b[0], 1e-4f, "as wide as the car");
                assertEquals(1f, b[4] - b[1], 1e-4f, "a block high");
                assertEquals(0f, front.u0(), 1e-4f, "the whole furnace face across it, no second tile");
                assertEquals(16f, front.u1(), 1e-4f);
                assertEquals(16f, front.v1() - front.v0(), 1e-4f);
                furnace = true;
            }
        }
        assertTrue(furnace, "a furnace front");
        for (Box box : DashModels.train(0, 12f, 2, false, false)) {
            for (FaceUv uv : box.faces().values()) {
                assertTrue(!uv.texture().equals(new TextureRef.Block("minecraft:block/furnace_front_on")), "a standing train has no furnace");
            }
        }
    }

    @Test
    void aRampRisesFromTheGroundToTheRoof() {
        float front = 10f;
        float lo = Float.MAX_VALUE, hi = -Float.MAX_VALUE;
        int rails = 0;
        for (Box b : DashModels.train(0, front, 1, true, false)) {
            FaceUv up = b.faces().get(Face.UP);
            if (up == null || !up.texture().equals(new TextureRef.Block("minecraft:block/rail"))) continue;
            rails++;
            for (int i = 0; i < 4; i++) {
                Vec3 p = b.transform().transformPoint(new Vec3(
                        (i & 1) == 0 ? b.from().x() : b.to().x(), b.to().y(), (i & 2) == 0 ? b.from().z() : b.to().z()));
                float rule = ROOF_Y * Math.max(0f, Math.min(1f, (p.z() - front) / RAMP_LENGTH));
                assertEquals(rule, p.y(), 1e-3f, "the rail at z " + p.z());
                assertTrue(p.z() >= front - 1e-4f && p.z() <= front + RAMP_LENGTH + 1e-4f, "the rail stays on the ramp");
                lo = Math.min(lo, p.y());
                hi = Math.max(hi, p.y());
            }
        }
        assertTrue(rails >= (int) Math.ceil(RAMP_LENGTH), "the rail is tiled a block at a time: " + rails);
        assertEquals(0f, lo, 1e-4f);
        assertEquals(ROOF_Y, hi, 1e-4f);
        int parts = 0;
        for (Box b : DashModels.train(0, front, 1, true, false)) {
            float[] r = bounds(List.of(b));
            if (r[5] <= front + RAMP_LENGTH - 1e-4f) {
                assertTrue(r[4] <= ROOF_Y * (r[5] - front) / RAMP_LENGTH + 1e-3f, "a ramp part above the rail");
            }
            if (r[2] >= front + RAMP_LENGTH - 1e-4f) continue;
            parts++;
            assertTrue(r[1] >= -1e-4f, "a ramp part under the ground, at y " + r[1] + " z " + r[2] + ".." + r[5]);
            assertTrue(r[5] <= front + RAMP_LENGTH + 1e-4f, "a ramp part into the first car, to z " + r[5]);
        }
        assertTrue(parts > rails, "the deck and posts are checked too: " + parts);
    }

    @Test
    void aTrainIsAsLongAsItsCars() {
        for (int cars = 1; cars <= 4; cars++) {
            float[] plain = bounds(DashModels.train(0, 3f, cars, false, false));
            assertEquals(cars * CAR_LENGTH, plain[5] - plain[2], 1e-4f, cars + " cars");
            assertEquals(1.2f, plain[3] - plain[0], 1e-4f, "a car is 1.2 wide");
            assertEquals(0f, plain[1], 1e-4f, "on the ground");
            float[] rolling = bounds(DashModels.train(0, 3f, cars, false, true));
            assertEquals(cars * CAR_LENGTH, rolling[5] - rolling[2], 1e-4f, cars + " rolling cars");
            float[] ramped = bounds(DashModels.train(0, 3f, cars, true, false));
            assertEquals(3f + RAMP_LENGTH + cars * CAR_LENGTH, ramped[5], 1e-4f, cars + " cars behind a ramp");
        }
    }

    @Test
    void beamAndPitTileTheirTexturesABlockAtATime() {
        List<Box> all = new ArrayList<>(DashModels.lowBeam(0, 4));
        all.addAll(DashModels.gapPit(0, 4, 1.6f));
        for (Box b : all) {
            float w = 16 * (b.to().x() - b.from().x()), h = 16 * (b.to().y() - b.from().y()), d = 16 * (b.to().z() - b.from().z());
            assertTrue(w <= 16.001f && h <= 16.001f && d <= 16.001f, "a piece bigger than a block");
            for (var e : b.faces().entrySet()) {
                FaceUv uv = e.getValue();
                float[] span = switch (e.getKey()) {
                    case UP, DOWN -> new float[] {w, d};
                    case NORTH, SOUTH -> new float[] {w, h};
                    case WEST, EAST -> new float[] {d, h};
                };
                assertEquals(span[0], Math.abs(uv.u1() - uv.u0()), 0.001f, e.getKey() + " u");
                assertEquals(span[1], Math.abs(uv.v1() - uv.v0()), 0.001f, e.getKey() + " v");
            }
        }
    }
}
