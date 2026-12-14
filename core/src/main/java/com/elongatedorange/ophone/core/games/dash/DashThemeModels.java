package com.elongatedorange.ophone.core.games.dash;

import static com.elongatedorange.ophone.core.games.dash.DashGame.BEAM_TOP;
import static com.elongatedorange.ophone.core.games.dash.DashGame.BEAM_UNDER;
import static com.elongatedorange.ophone.core.games.dash.DashGame.MINECART_HALF_LENGTH;
import static com.elongatedorange.ophone.core.games.dash.DashGame.WALL_TOP;
import static com.elongatedorange.ophone.core.games.dash.DashModels.BARRIER_DEPTH;
import static com.elongatedorange.ophone.core.games.dash.DashModels.PIT_DEPTH;
import static com.elongatedorange.ophone.core.games.dash.DashModels.PIT_FLOOR;
import static com.elongatedorange.ophone.core.games.dash.DashModels.PIT_WALL;
import static com.elongatedorange.ophone.core.games.dash.DashModels.WHITE;
import static com.elongatedorange.ophone.core.games.dash.DashModels.block;

import com.elongatedorange.ophone.core.ui.scene.Box;
import com.elongatedorange.ophone.core.ui.scene.BoxUv;
import com.elongatedorange.ophone.core.ui.scene.Face;
import com.elongatedorange.ophone.core.ui.scene.FaceUv;
import com.elongatedorange.ophone.core.ui.scene.Mat4;
import com.elongatedorange.ophone.core.ui.scene.TextureRef;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

final class DashThemeModels {
    private static final TextureRef.Block HAY_SIDE = block("hay_block_side");
    private static final TextureRef.Block HAY_TOP = block("hay_block_top");
    static final TextureRef.Block SANDSTONE = block("sandstone");
    static final TextureRef.Block SANDSTONE_TOP = block("sandstone_top");
    private static final TextureRef.Block CUT_SANDSTONE = block("cut_sandstone");
    static final TextureRef.Block PACKED_ICE = block("packed_ice");
    private static final TextureRef.Block MOSSY_COBBLESTONE = block("mossy_cobblestone");
    private static final TextureRef.Block MAGMA = block("magma");
    private static final TextureRef.Block SPRUCE_PLANKS = block("spruce_planks");
    private static final TextureRef.Block SPRUCE_LOG = block("spruce_log");
    static final TextureRef.Block SNOW = block("snow");
    private static final TextureRef.Block JUNGLE_LOG = block("jungle_log");
    private static final TextureRef.Block JUNGLE_LOG_TOP = block("jungle_log_top");
    private static final TextureRef.Block VINE = block("vine");
    private static final TextureRef.Block DARK_OAK_PLANKS = block("dark_oak_planks");
    private static final TextureRef.Block DARK_OAK_LOG = block("dark_oak_log");
    private static final TextureRef.Block DARK_OAK_LOG_TOP = block("dark_oak_log_top");
    private static final TextureRef.Block NETHER_BRICKS = block("nether_bricks");
    static final TextureRef.Block WATER = block("water_still");
    static final TextureRef.Block LAVA = block("lava_still");
    private static final TextureRef.Entity CHEST = new TextureRef.Entity("minecraft:textures/entity/chest/normal.png", 64, 64);

    static final int WATER_TINT = 0xFF3F76E4;
    private static final int JUNGLE_FOLIAGE = 0xFF30BB0B;

    static final float LIQUID_Y = -0.1f;
    private static final float WALL_HALF_W = 0.6f;
    private static final float BALE_HALF = 0.5f, BALE_Y = 1f;
    private static final Face[] ABOVE_GROUND = {Face.NORTH, Face.SOUTH, Face.WEST, Face.EAST, Face.UP};
    private static final float VINE_OUT = 0.02f;

    private static final Map<Face, FaceUv> CHEST_BOTTOM = BoxUv.faces(CHEST, 0, 19, 14, 10, 14, false);
    private static final Map<Face, FaceUv> CHEST_LID = BoxUv.faces(CHEST, 0, 0, 14, 5, 14, false);
    private static final Map<Face, FaceUv> CHEST_LOCK = BoxUv.faces(CHEST, 0, 0, 2, 4, 1, false);

    private DashThemeModels() {}

    static List<Box> wall(Biome biome) {
        return switch (biome) {
            case PLAINS -> DashModels.tntMinecart(0f, 0f);
            case VILLAGE -> hayStack();
            case DESERT -> blockWall(SANDSTONE, SANDSTONE_TOP);
            case SNOWY_TAIGA -> blockWall(PACKED_ICE, PACKED_ICE);
            case JUNGLE -> blockWall(MOSSY_COBBLESTONE, MOSSY_COBBLESTONE);
            case BADLANDS -> chestMinecart();
            case NETHER -> blockWall(MAGMA, MAGMA);
        };
    }

    static List<Box> beam(Biome biome) {
        List<Box> out = new ArrayList<>();
        Mat4 at = Mat4.IDENTITY;
        switch (biome) {
            case PLAINS -> out.addAll(DashModels.lowBeam(0f, 0f));
            case VILLAGE -> DashModels.beam(out, at, SPRUCE_PLANKS, SPRUCE_PLANKS, SPRUCE_PLANKS, SPRUCE_PLANKS);
            case DESERT -> DashModels.beam(out, at, CUT_SANDSTONE, SANDSTONE_TOP, CUT_SANDSTONE, SANDSTONE_TOP);
            case SNOWY_TAIGA -> DashModels.beam(out, at, SPRUCE_LOG, SNOW, SPRUCE_LOG, SNOW);
            case JUNGLE -> {
                DashModels.beam(out, at, JUNGLE_LOG, JUNGLE_LOG, JUNGLE_LOG, JUNGLE_LOG_TOP);
                float inner = DashModels.LANE_SPACING / 2 - 0.25f, crossbar = BEAM_TOP - DashModels.CROSSBAR;
                DashModels.tiled(out, at, -inner, crossbar, -BARRIER_DEPTH / 2 - VINE_OUT, 2 * inner, DashModels.CROSSBAR,
                        0f, VINE, VINE, JUNGLE_FOLIAGE, Face.NORTH);
                for (float y : DashModels.BEAM_RAILS) {
                    DashModels.tiled(out, at, -inner, y, -DashModels.BAR / 2 - VINE_OUT, 2 * inner, DashModels.BAR,
                            0f, VINE, VINE, JUNGLE_FOLIAGE, Face.NORTH);
                }
            }
            case BADLANDS -> DashModels.beam(out, at, DARK_OAK_PLANKS, DARK_OAK_PLANKS, DARK_OAK_LOG, DARK_OAK_LOG_TOP);
            case NETHER -> DashModels.beam(out, at, NETHER_BRICKS, NETHER_BRICKS, NETHER_BRICKS, NETHER_BRICKS);
        }
        return out;
    }

    static List<Box> gap(Biome biome, float length, TextureRef.Block rim) {
        List<Box> out = new ArrayList<>();
        Mat4 root = Mat4.translation(0f, 0f, length / 2);
        switch (biome) {
            case DESERT, BADLANDS -> {
                DashModels.pit(out, root, length, PIT_DEPTH, rim);
                DashModels.floor(out, root, length, -PIT_DEPTH - PIT_WALL, PIT_WALL, rim, PIT_FLOOR);
            }
            case NETHER -> liquid(out, root, length, rim, LAVA, WHITE);
            default -> liquid(out, root, length, rim, WATER, WATER_TINT);
        }
        return out;
    }

    private static void liquid(List<Box> out, Mat4 root, float length, TextureRef.Block rim, TextureRef.Block surface, int tint) {
        DashModels.pit(out, root, length, -LIQUID_Y, rim);
        DashModels.floor(out, root, length, LIQUID_Y, 0f, surface, tint);
    }

    private static List<Box> blockWall(TextureRef.Block side, TextureRef.Block top) {
        List<Box> out = new ArrayList<>();
        DashModels.tiled(out, Mat4.IDENTITY, -WALL_HALF_W, 0f, -MINECART_HALF_LENGTH, 2 * WALL_HALF_W, WALL_TOP,
                2 * MINECART_HALF_LENGTH, side, top, WHITE, ABOVE_GROUND);
        return out;
    }

    private static List<Box> hayStack() {
        List<Box> out = new ArrayList<>();
        DashModels.tiled(out, Mat4.IDENTITY, -WALL_HALF_W, 0f, -MINECART_HALF_LENGTH, 2 * WALL_HALF_W, BALE_Y,
                2 * MINECART_HALF_LENGTH, HAY_SIDE, HAY_TOP, WHITE, ABOVE_GROUND);
        DashModels.tiled(out, Mat4.IDENTITY, -BALE_HALF, BALE_Y, -BALE_HALF, 2 * BALE_HALF, WALL_TOP - BALE_Y, 2 * BALE_HALF,
                HAY_SIDE, HAY_TOP, WHITE, ABOVE_GROUND);
        return out;
    }

    private static List<Box> chestMinecart() {
        List<Box> out = new ArrayList<>(8);
        DashModels.minecartBody(out, Mat4.IDENTITY);
        Mat4 chest = Mat4.translation(0f, WALL_TOP - DashModels.TNT_SIZE, 0f)
                .times(Mat4.rotationY((float) Math.PI))
                .times(Mat4.translation(-0.5f, 0f, -0.5f))
                .times(Mat4.rotationX((float) Math.PI));
        DashMobs.cube(out, chest, 1, 0, 1, 14, 10, 14, 0f, CHEST_BOTTOM);
        DashMobs.cube(out, chest, 1, 9, 1, 14, 5, 14, 0f, CHEST_LID);
        DashMobs.cube(out, chest, 7, 7, 15, 2, 4, 1, 0f, CHEST_LOCK);
        return out;
    }
}
