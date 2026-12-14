package com.elongatedorange.ophone.core.games.dash;

import static com.elongatedorange.ophone.core.games.dash.DashModels.GRASS;
import static com.elongatedorange.ophone.core.games.dash.DashModels.WHITE;
import static com.elongatedorange.ophone.core.games.dash.DashModels.block;

import com.elongatedorange.ophone.core.games.dash.DashScenery.Kind;
import com.elongatedorange.ophone.core.ui.scene.Box;
import com.elongatedorange.ophone.core.ui.scene.Face;
import com.elongatedorange.ophone.core.ui.scene.FaceUv;
import com.elongatedorange.ophone.core.ui.scene.Mat4;
import com.elongatedorange.ophone.core.ui.scene.TextureRef;
import com.elongatedorange.ophone.core.ui.scene.Vec3;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;

final class DashProps {
    private static final TextureRef.Block OAK_LOG = block("oak_log");
    private static final TextureRef.Block OAK_LEAVES = block("oak_leaves");
    private static final TextureRef.Block BIRCH_LOG = block("birch_log");
    private static final TextureRef.Block BIRCH_LEAVES = block("birch_leaves");
    private static final TextureRef.Block POPPY = block("poppy");
    private static final TextureRef.Block DANDELION = block("dandelion");
    private static final TextureRef.Block CORNFLOWER = block("cornflower");
    private static final TextureRef.Block SHORT_GRASS = block("short_grass");
    private static final TextureRef.Block TALL_GRASS_BOTTOM = block("tall_grass_bottom");
    private static final TextureRef.Block TALL_GRASS_TOP = block("tall_grass_top");
    private static final TextureRef.Block COBBLESTONE = block("cobblestone");
    private static final TextureRef.Block OAK_PLANKS = block("oak_planks");
    private static final TextureRef.Block SPRUCE_PLANKS = block("spruce_planks");
    private static final TextureRef.Block DOOR_BOTTOM = block("oak_door_bottom");
    private static final TextureRef.Block DOOR_TOP = block("oak_door_top");
    private static final TextureRef.Block HAY_SIDE = block("hay_block_side");
    private static final TextureRef.Block HAY_TOP = block("hay_block_top");
    private static final TextureRef.Block CACTUS_SIDE = block("cactus_side");
    private static final TextureRef.Block CACTUS_TOP = block("cactus_top");
    private static final TextureRef.Block DEAD_BUSH = block("dead_bush");
    private static final TextureRef.Block CUT_SANDSTONE = block("cut_sandstone");
    private static final TextureRef.Block SPRUCE_LOG = block("spruce_log");
    private static final TextureRef.Block SPRUCE_LEAVES = block("spruce_leaves");
    private static final TextureRef.Block JUNGLE_LOG = block("jungle_log");
    private static final TextureRef.Block JUNGLE_LEAVES = block("jungle_leaves");
    private static final TextureRef.Block VINE = block("vine");
    private static final TextureRef.Block MELON_SIDE = block("melon_side");
    private static final TextureRef.Block MELON_TOP = block("melon_top");
    private static final TextureRef.Block TERRACOTTA = block("terracotta");
    private static final TextureRef.Block ORANGE_TERRACOTTA = block("orange_terracotta");
    private static final TextureRef.Block YELLOW_TERRACOTTA = block("yellow_terracotta");
    private static final TextureRef.Block WHITE_TERRACOTTA = block("white_terracotta");
    private static final TextureRef.Block NETHERRACK = block("netherrack");
    private static final TextureRef.Block GLOWSTONE = block("glowstone");
    private static final TextureRef.Block CRIMSON_STEM = block("crimson_stem");
    private static final TextureRef.Block NETHER_WART_BLOCK = block("nether_wart_block");
    private static final TextureRef.Block SHROOMLIGHT = block("shroomlight");

    static final int OAK_FOLIAGE = 0xFF48B518, BIRCH_FOLIAGE = 0xFF80A755, SPRUCE_FOLIAGE = 0xFF619961,
            JUNGLE_FOLIAGE = 0xFF30BB0B;
    private static final float SHEET_OUT = 0.02f;
    static final float POOL_Y = -0.01f;
    static final float POOL_HALF_X = 1f, POOL_HALF_Z = 1.5f;
    static final float POOL_RIM = 0.5f;

    private DashProps() {}

    static List<Box> model(Kind kind, int side, boolean far) {
        Model m = new Model(side);
        switch (kind) {
            case OAK -> tree(m, far, OAK_LOG, OAK_LEAVES, OAK_FOLIAGE, 3);
            case BIRCH -> tree(m, far, BIRCH_LOG, BIRCH_LEAVES, BIRCH_FOLIAGE, 4);
            case FLOWERS -> {
                m.cross(-0.6f, -0.5f, 0f, POPPY, WHITE);
                m.cross(0.5f, 0.1f, 0f, DANDELION, WHITE);
                m.cross(-0.3f, 0.9f, 0f, CORNFLOWER, WHITE);
            }
            case TALL_GRASS -> {
                m.cross(0f, 0f, 0f, TALL_GRASS_BOTTOM, GRASS);
                m.cross(0f, 0f, 1f, TALL_GRASS_TOP, GRASS);
                m.cross(0.9f, 0.8f, 0f, SHORT_GRASS, GRASS);
            }
            case HOUSE -> house(m, far);
            case HAY -> {
                m.box(-0.5f, 0f, -1f, 0.5f, 1f, 0f, HAY_SIDE, WHITE, HAY_TOP, WHITE, 1f, 1f, true, false);
                m.box(-0.5f, 0f, 0f, 0.5f, 1f, 1f, HAY_SIDE, WHITE, HAY_TOP, WHITE, 1f, 1f, true, false);
                m.box(-0.5f, 1f, -0.5f, 0.5f, 2f, 0.5f, HAY_SIDE, WHITE, HAY_TOP, WHITE, 1f, 1f, true, false);
            }
            case WELL -> {
                m.box(-1f, 0f, -1f, 1f, 1f, 1f, COBBLESTONE, WHITE, DashThemeModels.WATER, DashThemeModels.WATER_TINT,
                        2f, 2f, true, false);
                m.box(-1f, 1f, -0.125f, -0.75f, 2.5f, 0.125f, OAK_PLANKS, WHITE, OAK_PLANKS, WHITE, 1f, 1f, false, false);
                m.box(0.75f, 1f, -0.125f, 1f, 2.5f, 0.125f, OAK_PLANKS, WHITE, OAK_PLANKS, WHITE, 1f, 1f, false, false);
                m.box(-1.2f, 2.5f, -1.2f, 1.2f, 3f, 1.2f, COBBLESTONE, WHITE, COBBLESTONE, WHITE, 3f, 3f, true, true);
            }
            case CACTUS -> cactus(m, far);
            case DEAD_BUSH -> {
                m.cross(-0.4f, -0.3f, 0f, DEAD_BUSH, WHITE);
                m.cross(0.6f, 0.8f, 0f, DEAD_BUSH, WHITE);
            }
            case RUBBLE -> {
                m.box(-0.5f, 0f, -0.5f, 0.5f, 1f, 0.5f, DashThemeModels.SANDSTONE, WHITE, DashThemeModels.SANDSTONE_TOP,
                        WHITE, 1f, 1f, true, false);
                m.box(0.5f, 0f, 0f, 1.5f, 0.5f, 1f, CUT_SANDSTONE, WHITE, DashThemeModels.SANDSTONE_TOP, WHITE, 1f, 1f,
                        true, false);
                m.box(-1.2f, 0f, 0.4f, -0.7f, 0.5f, 0.9f, DashThemeModels.SANDSTONE, WHITE, DashThemeModels.SANDSTONE_TOP,
                        WHITE, 1f, 1f, true, false);
            }
            case SPRUCE -> spruce(m, far);
            case SNOW_LAYER -> {
                m.box(-1.5f, 0f, -1f, 1.5f, 0.25f, 1f, DashThemeModels.SNOW, WHITE, DashThemeModels.SNOW, WHITE, 2f, 2f,
                        true, false);
                m.box(-0.75f, 0.25f, -0.5f, 0.75f, 0.5f, 0.5f, DashThemeModels.SNOW, WHITE, DashThemeModels.SNOW, WHITE,
                        2f, 2f, true, false);
            }
            case JUNGLE_TREE -> jungleTree(m, far);
            case BUSH -> {
                m.box(-1f, 0f, -1f, 1f, 1.25f, 1f, JUNGLE_LEAVES, JUNGLE_FOLIAGE, JUNGLE_LEAVES, JUNGLE_FOLIAGE, 2f, 2f,
                        true, false);
                m.box(-0.5f, 1.25f, -0.5f, 0.5f, 1.75f, 0.5f, JUNGLE_LEAVES, JUNGLE_FOLIAGE, JUNGLE_LEAVES,
                        JUNGLE_FOLIAGE, 2f, 2f, true, false);
            }
            case MELON -> {
                m.box(-1.1f, 0f, -0.5f, -0.1f, 1f, 0.5f, MELON_SIDE, WHITE, MELON_TOP, WHITE, 1f, 1f, true, false);
                m.box(0.2f, 0f, 0.1f, 1.2f, 1f, 1.1f, MELON_SIDE, WHITE, MELON_TOP, WHITE, 1f, 1f, true, false);
            }
            case MESA -> {
                m.box(-2f, 0f, -2.5f, 2f, 2f, 2.5f, ORANGE_TERRACOTTA, WHITE, ORANGE_TERRACOTTA, WHITE, 4f, 4f, false, false);
                m.box(-2f, 2f, -2.5f, 2f, 3f, 2.5f, TERRACOTTA, WHITE, TERRACOTTA, WHITE, 4f, 4f, true, false);
                m.box(-1.5f, 3f, -2f, 1.5f, 4.5f, 2f, YELLOW_TERRACOTTA, WHITE, YELLOW_TERRACOTTA, WHITE, 4f, 4f, false,
                        false);
                m.box(-1.5f, 4.5f, -2f, 1.5f, 5f, 2f, WHITE_TERRACOTTA, WHITE, WHITE_TERRACOTTA, WHITE, 4f, 4f, true, false);
            }
            case NETHER_SPIRE -> {
                m.box(-1f, 0f, -1f, 1f, 2f, 1f, NETHERRACK, WHITE, NETHERRACK, WHITE, 2f, 2f, true, false);
                if (far) {
                    m.box(-0.6f, 2f, -0.6f, 0.6f, 5f, 0.6f, NETHERRACK, WHITE, NETHERRACK, WHITE, 2f, 3f, true, false);
                } else {
                    m.box(-0.6f, 2f, -0.6f, 0.6f, 4f, 0.6f, NETHERRACK, WHITE, NETHERRACK, WHITE, 2f, 2f, true, false);
                    m.box(-0.3f, 4f, -0.3f, 0.3f, 6f, 0.3f, NETHERRACK, WHITE, NETHERRACK, WHITE, 2f, 2f, true, false);
                }
            }
            case GLOWSTONE -> {
                m.box(-0.75f, 0f, -0.75f, 0.75f, 0.75f, 0.75f, NETHERRACK, WHITE, NETHERRACK, WHITE, 1.5f, 1.5f, true, false);
                m.box(-0.5f, 0.75f, -0.5f, 0.5f, 1.75f, 0.5f, GLOWSTONE, WHITE, GLOWSTONE, WHITE, 1f, 1f, true, false);
                m.box(0.4f, 0f, 0.5f, 0.9f, 0.5f, 1f, GLOWSTONE, WHITE, GLOWSTONE, WHITE, 1f, 1f, true, false);
            }
            case CRIMSON_FUNGUS -> fungus(m, far);
            case LAVA_POOL -> DashModels.tiled(m.out, Mat4.IDENTITY, -POOL_HALF_X - POOL_RIM, POOL_Y, -POOL_HALF_Z - POOL_RIM,
                    2 * (POOL_HALF_X + POOL_RIM), 0f, 2 * (POOL_HALF_Z + POOL_RIM), DashThemeModels.LAVA, WHITE,
                    DashModels.UP_ONLY);
        }
        return List.copyOf(m.out);
    }

    private static void tree(Model m, boolean far, TextureRef.Block log, TextureRef.Block leaves, int foliage, int trunk) {
        if (far) {
            m.box(-0.5f, 0f, -0.5f, 0.5f, trunk, 0.5f, log, WHITE, log, WHITE, 1f, trunk, false, false);
            m.box(-1.5f, trunk, -1.5f, 1.5f, trunk + 3f, 1.5f, leaves, foliage, leaves, foliage, 3f, 3f, true, true);
            return;
        }
        m.column(log, trunk);
        m.box(-1.5f, trunk, -1.5f, 1.5f, trunk + 2f, 1.5f, leaves, foliage, leaves, foliage, 3f, 3f, true, true);
        m.box(-1f, trunk + 2f, -1f, 1f, trunk + 3f, 1f, leaves, foliage, leaves, foliage, 3f, 3f, true, false);
    }

    private static void spruce(Model m, boolean far) {
        TextureRef.Block snow = DashThemeModels.SNOW;
        if (far) {
            m.box(-0.5f, 0f, -0.5f, 0.5f, 2f, 0.5f, SPRUCE_LOG, WHITE, SPRUCE_LOG, WHITE, 1f, 2f, false, false);
            m.box(-1.25f, 2f, -1.25f, 1.25f, 6f, 1.25f, SPRUCE_LEAVES, SPRUCE_FOLIAGE, snow, WHITE, 4f, 4f, true, true);
            return;
        }
        m.column(SPRUCE_LOG, 2);
        m.box(-1.5f, 2f, -1.5f, 1.5f, 3f, 1.5f, SPRUCE_LEAVES, SPRUCE_FOLIAGE, snow, WHITE, 3f, 3f, true, true);
        m.box(-1f, 3f, -1f, 1f, 4.5f, 1f, SPRUCE_LEAVES, SPRUCE_FOLIAGE, snow, WHITE, 3f, 3f, true, false);
        m.box(-0.5f, 4.5f, -0.5f, 0.5f, 6f, 0.5f, SPRUCE_LEAVES, SPRUCE_FOLIAGE, snow, WHITE, 3f, 3f, true, false);
    }

    private static void jungleTree(Model m, boolean far) {
        if (far) {
            m.box(-0.5f, 0f, -0.5f, 0.5f, 4f, 0.5f, JUNGLE_LOG, WHITE, JUNGLE_LOG, WHITE, 1f, 4f, false, false);
            m.box(-2f, 4f, -2f, 2f, 7f, 2f, JUNGLE_LEAVES, JUNGLE_FOLIAGE, JUNGLE_LEAVES, JUNGLE_FOLIAGE, 4f, 4f, true, true);
            return;
        }
        m.column(JUNGLE_LOG, 4);
        m.box(-2f, 4f, -2f, 2f, 6f, 2f, JUNGLE_LEAVES, JUNGLE_FOLIAGE, JUNGLE_LEAVES, JUNGLE_FOLIAGE, 4f, 4f, true, true);
        m.box(-1.5f, 6f, -1.5f, 1.5f, 7f, 1.5f, JUNGLE_LEAVES, JUNGLE_FOLIAGE, JUNGLE_LEAVES, JUNGLE_FOLIAGE, 4f, 4f, true,
                false);
        m.front(-1.5f, 2.5f, -2f - SHEET_OUT, 1.5f, 6f, VINE, JUNGLE_FOLIAGE, 3.5f);
        m.inner(2f + SHEET_OUT, 2.5f, -1.5f, 6f, 1.5f, VINE, JUNGLE_FOLIAGE, 3.5f);
    }

    private static void house(Model m, boolean far) {
        if (far) {
            m.box(-1.5f, 0f, -1.5f, 1.5f, 3f, 1.5f, OAK_PLANKS, WHITE, OAK_PLANKS, WHITE, 3f, 3f, false, false);
            m.box(-1.8f, 3f, -1.8f, 1.8f, 4.5f, 1.8f, SPRUCE_PLANKS, WHITE, SPRUCE_PLANKS, WHITE, 4f, 4f, true, true);
            return;
        }
        m.box(-1.5f, 0f, -1.5f, 1.5f, 1f, 1.5f, COBBLESTONE, WHITE, COBBLESTONE, WHITE, 3f, 3f, false, false);
        m.box(-1.5f, 1f, -1.5f, 1.5f, 3f, 1.5f, OAK_PLANKS, WHITE, OAK_PLANKS, WHITE, 3f, 3f, false, false);
        m.box(-1.8f, 3f, -1.8f, 1.8f, 3.5f, 1.8f, SPRUCE_PLANKS, WHITE, SPRUCE_PLANKS, WHITE, 4f, 4f, true, true);
        m.box(-1.2f, 3.5f, -1.8f, 1.2f, 4f, 1.8f, SPRUCE_PLANKS, WHITE, SPRUCE_PLANKS, WHITE, 4f, 4f, true, false);
        m.box(-0.6f, 4f, -1.8f, 0.6f, 4.5f, 1.8f, SPRUCE_PLANKS, WHITE, SPRUCE_PLANKS, WHITE, 4f, 4f, true, false);
        m.inner(1.5f + SHEET_OUT, 0f, -0.5f, 1f, 0.5f, DOOR_BOTTOM, WHITE, 1f);
        m.inner(1.5f + SHEET_OUT, 1f, -0.5f, 2f, 0.5f, DOOR_TOP, WHITE, 1f);
    }

    private static void cactus(Model m, boolean far) {
        float h = 7f / 16f;
        Map<Face, FaceUv> tile = new EnumMap<>(Face.class);
        tile.put(Face.NORTH, new FaceUv(CACTUS_SIDE, 1, 0, 15, 16, WHITE));
        tile.put(m.in, new FaceUv(CACTUS_SIDE, 1, 0, 15, 16, WHITE));
        Map<Face, FaceUv> top = new EnumMap<>(tile);
        top.put(Face.UP, new FaceUv(CACTUS_TOP, 1, 1, 15, 15, WHITE));
        if (far) {
            m.out.add(new Box(new Vec3(-h, 0f, -h), new Vec3(h, 3f, h), Mat4.IDENTITY, top));
            return;
        }
        for (int y = 0; y < 3; y++) {
            m.out.add(new Box(new Vec3(-h, y, -h), new Vec3(h, y + 1, h), Mat4.IDENTITY, y == 2 ? top : tile));
        }
    }

    private static void fungus(Model m, boolean far) {
        if (far) {
            m.box(-0.5f, 0f, -0.5f, 0.5f, 3f, 0.5f, CRIMSON_STEM, WHITE, CRIMSON_STEM, WHITE, 1f, 3f, false, false);
            m.box(-1.5f, 3f, -1.5f, 1.5f, 5f, 1.5f, NETHER_WART_BLOCK, WHITE, NETHER_WART_BLOCK, WHITE, 3f, 3f, true, true);
            return;
        }
        m.column(CRIMSON_STEM, 3);
        m.box(-1.5f, 3f, -1.5f, 1.5f, 4.5f, 1.5f, NETHER_WART_BLOCK, WHITE, NETHER_WART_BLOCK, WHITE, 3f, 3f, true, true);
        m.box(-1f, 4.5f, -1f, 1f, 5f, 1f, NETHER_WART_BLOCK, WHITE, NETHER_WART_BLOCK, WHITE, 3f, 3f, true, false);
        m.box(0.6f, 2.5f, -1.4f, 1.1f, 3f, -0.9f, SHROOMLIGHT, WHITE, SHROOMLIGHT, WHITE, 1f, 1f, false, true);
    }

    private static final class Model {
        final List<Box> out = new ArrayList<>();
        final int side;
        final Face in;

        Model(int side) {
            this.side = side;
            this.in = side > 0 ? Face.WEST : Face.EAST;
        }

        void box(float x0, float y0, float z0, float x1, float y1, float z1, TextureRef.Block sideTex, int sideTint,
                 TextureRef.Block topTex, int topTint, float hScale, float vScale, boolean top, boolean bottom) {
            float w = x1 - x0, h = y1 - y0, d = z1 - z0;
            Map<Face, FaceUv> faces = new EnumMap<>(Face.class);
            faces.put(Face.NORTH, new FaceUv(sideTex, 0, 0, uv(w, hScale), uv(h, vScale), sideTint));
            faces.put(in, new FaceUv(sideTex, 0, 0, uv(d, hScale), uv(h, vScale), sideTint));
            if (top) faces.put(Face.UP, new FaceUv(topTex, 0, 0, uv(w, hScale), uv(d, hScale), topTint));
            if (bottom) faces.put(Face.DOWN, new FaceUv(sideTex, 0, 0, uv(w, hScale), uv(d, hScale), sideTint));
            float a = side > 0 ? x0 : -x1, b = side > 0 ? x1 : -x0;
            out.add(new Box(new Vec3(a, y0, z0), new Vec3(b, y1, z1), Mat4.IDENTITY, faces));
        }

        void column(TextureRef.Block log, int height) {
            for (int y = 0; y < height; y++) box(-0.5f, y, -0.5f, 0.5f, y + 1, 0.5f, log, WHITE, log, WHITE, 1f, 1f, false, false);
        }

        void front(float x0, float y0, float z, float x1, float y1, TextureRef.Block tex, int tint, float scale) {
            float a = side > 0 ? x0 : -x1, b = side > 0 ? x1 : -x0;
            Map<Face, FaceUv> f = Map.of(Face.NORTH, new FaceUv(tex, 0, 0, uv(x1 - x0, scale), uv(y1 - y0, scale), tint));
            out.add(new Box(new Vec3(a, y0, z), new Vec3(b, y1, z), Mat4.IDENTITY, f));
        }

        void inner(float outX, float y0, float z0, float y1, float z1, TextureRef.Block tex, int tint, float scale) {
            float x = -side * outX;
            Map<Face, FaceUv> f = Map.of(in, new FaceUv(tex, 0, 0, uv(z1 - z0, scale), uv(y1 - y0, scale), tint));
            out.add(new Box(new Vec3(x, y0, z0), new Vec3(x, y1, z1), Mat4.IDENTITY, f));
        }

        void cross(float x, float z, float y, TextureRef.Block tex, int tint) {
            Map<Face, FaceUv> faces = new EnumMap<>(Face.class);
            faces.put(Face.NORTH, new FaceUv(tex, 0, 0, 16, 16, tint));
            faces.put(Face.SOUTH, new FaceUv(tex, 16, 0, 0, 16, tint));
            float mx = side > 0 ? x : -x;
            for (float turn : new float[] {(float) (Math.PI / 4), (float) (-Math.PI / 4)}) {
                Mat4 at = Mat4.translation(mx, y, z).times(Mat4.rotationY(turn));
                out.add(new Box(new Vec3(-0.5f, 0f, 0f), new Vec3(0.5f, 1f, 0f), at, faces));
            }
        }

        private static float uv(float blocks, float scale) {
            return Math.min(16f, 16f * blocks / scale);
        }
    }
}
