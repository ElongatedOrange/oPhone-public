package com.elongatedorange.ophone.core.games.dash;

import static com.elongatedorange.ophone.core.games.dash.DashModels.WHITE;
import static com.elongatedorange.ophone.core.games.dash.DashModels.block;
import static com.elongatedorange.ophone.core.games.dash.DashWorld.TRACK_CLEAR_X;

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

final class DashSetPieceModels {
    static final TextureRef.Block STONE = block("stone");
    private static final TextureRef.Block COAL_ORE = block("coal_ore");
    private static final TextureRef.Block IRON_ORE = block("iron_ore");
    private static final TextureRef.Block COPPER_ORE = block("copper_ore");
    private static final TextureRef.Block OAK_PLANKS = block("oak_planks");
    private static final TextureRef.Block OAK_LOG = block("oak_log");
    private static final TextureRef.Block OAK_LOG_TOP = block("oak_log_top");
    private static final TextureRef.Block DARK_OAK_PLANKS = block("dark_oak_planks");
    private static final TextureRef.Block DARK_OAK_LOG = block("dark_oak_log");
    private static final TextureRef.Block SPRUCE_PLANKS = block("spruce_planks");
    private static final TextureRef.Block SPRUCE_LOG = block("spruce_log");
    private static final TextureRef.Block SPRUCE_LOG_TOP = block("spruce_log_top");
    private static final TextureRef.Block JUNGLE_PLANKS = block("jungle_planks");
    private static final TextureRef.Block JUNGLE_LOG = block("jungle_log");
    private static final TextureRef.Block JUNGLE_LOG_TOP = block("jungle_log_top");
    private static final TextureRef.Block TERRACOTTA = block("terracotta");
    private static final TextureRef.Block ORANGE_TERRACOTTA = block("orange_terracotta");
    private static final TextureRef.Block YELLOW_TERRACOTTA = block("yellow_terracotta");
    private static final TextureRef.Block BLUE_TERRACOTTA = block("blue_terracotta");
    private static final TextureRef.Block COBWEB = block("cobweb");
    private static final TextureRef.Block RAIL = block("rail");
    static final TextureRef.Block OBSIDIAN = block("obsidian");
    static final TextureRef.Block PORTAL_GLOW = block("purple_concrete");
    private static final TextureRef.Block NETHERRACK = block("netherrack");
    private static final TextureRef.Block NETHER_BRICKS = block("nether_bricks");
    private static final TextureRef.Block MOSS_BLOCK = block("moss_block");
    private static final TextureRef.Block COBBLESTONE = block("cobblestone");
    private static final TextureRef.Block MOSSY_COBBLESTONE = block("mossy_cobblestone");
    private static final TextureRef.Block CUT_SANDSTONE = block("cut_sandstone");
    private static final TextureRef.Block DIRT = DashModels.DIRT;

    static final float Y0 = -DashModels.PX;
    static final float EDGE = DashScene.GROUND_EDGE;

    static final float SECTION = 4f;
    static final float POST_IN = 3.5f, WALL_IN = 4f, WALL_OUT = 5f, BEAM = 0.5f, ROOF = 0.5f;
    static final float HILL_TOP = 12f;
    private static final float WEB_X = TRACK_CLEAR_X + 0.45f;

    private static final float TOWER_OUT = 6f, TOWER_HALF = 1.5f, TOWER_TOP = 7f, BOUNDARY_WALL_HALF = 0.75f,
            BOUNDARY_WALL_HIGH = 2f;

    private static final float FOOT_TOP = 0.5f, PILLAR_OUT = 4.5f, FRAME_DEPTH = 1f;
    private static final float WALL_CELL = 3.5f;
    static final float PILLAR_IN = 3.5f;
    private static final float GLOW = 0.18f, GLOW_STEP = 0.55f;

    static final float RAVINE_FLOOR = -20f;
    private static final float POST = 0.4f, RAIL_HIGH = 0.5f, EDGE_RAIL = 0.25f;
    private static final int DARK = 0xFF3A3A3A, FLOOR_DARK = DashModels.PIT_FLOOR;
    static final int BRIDGE_BLOCK = 4;

    static final float HOUSE_X = 7f, HOUSE_EVERY = 6f;

    record Model(List<Box> boxes, float[] minZ, float[] maxZ) {
        static Model of(List<Box> boxes) {
            List<Box> copy = List.copyOf(boxes);
            float[] lo = new float[copy.size()], hi = new float[copy.size()];
            for (int i = 0; i < copy.size(); i++) {
                float[] r = DashModels.bounds(List.of(copy.get(i)));
                lo[i] = r[2];
                hi[i] = r[5];
            }
            return new Model(copy, lo, hi);
        }
    }

    private DashSetPieceModels() {}

    static void cells(List<Box> out, int side, float x0, float y0, float z0, float x1, float y1, float z1, float scale,
                      TextureRef.Block tex, TextureRef.Block top, int tint, Face... faces) {
        float a = side > 0 ? x0 : -x1, b = side > 0 ? x1 : -x0;
        Face[] mapped = new Face[faces.length];
        for (int i = 0; i < faces.length; i++) mapped[i] = side > 0 ? faces[i] : mirror(faces[i]);
        for (float xa = a; xa == a || xa < b - 1e-4f; xa += scale) {
            float xb = Math.min(xa + scale, b);
            for (float ya = y0; ya == y0 || ya < y1 - 1e-4f; ya += scale) {
                float yb = Math.min(ya + scale, y1);
                for (float za = z0; za == z0 || za < z1 - 1e-4f; za += scale) {
                    float zb = Math.min(za + scale, z1);
                    Map<Face, FaceUv> piece = new EnumMap<>(Face.class);
                    float cw = uv(xb - xa, scale), ch = uv(yb - ya, scale), cd = uv(zb - za, scale);
                    for (Face f : mapped) {
                        boolean outside = switch (f) {
                            case WEST -> xa == a;
                            case EAST -> xb == b;
                            case DOWN -> ya == y0;
                            case UP -> yb == y1;
                            case NORTH -> za == z0;
                            case SOUTH -> zb == z1;
                        };
                        boolean flat = switch (f) {
                            case UP, DOWN -> cw == 0 || cd == 0;
                            case NORTH, SOUTH -> cw == 0 || ch == 0;
                            case WEST, EAST -> cd == 0 || ch == 0;
                        };
                        if (!outside || flat) continue;
                        piece.put(f, switch (f) {
                            case UP -> new FaceUv(top, 0, 0, cw, cd, tint);
                            case DOWN -> new FaceUv(tex, 0, 0, cw, cd, tint);
                            case NORTH, SOUTH -> new FaceUv(tex, 0, 0, cw, ch, tint);
                            case WEST, EAST -> new FaceUv(tex, 0, 0, cd, ch, tint);
                        });
                    }
                    if (!piece.isEmpty()) out.add(new Box(new Vec3(xa, ya, za), new Vec3(xb, yb, zb), Mat4.IDENTITY, piece));
                }
            }
        }
    }

    private static Face mirror(Face f) {
        return f == Face.WEST ? Face.EAST : f == Face.EAST ? Face.WEST : f;
    }

    private static float uv(float blocks, float scale) {
        return Math.min(16f, 16f * blocks / scale);
    }

    private static int hash(int a, int b, int c) {
        int h = a * 73856093 ^ b * 19349663 ^ c * 83492791;
        h ^= h >>> 13;
        h *= 0x5bd1e995;
        return (h ^ (h >>> 15)) & 0x7fffffff;
    }

    static Model tunnelSection(boolean mine, int variant, float cover) {
        return tunnelSection(mine, variant, cover, false);
    }

    static Model tunnelSection(boolean mine, int variant, float cover, boolean behind) {
        List<Box> out = new ArrayList<>();
        TextureRef.Block log = mine ? DARK_OAK_LOG : OAK_LOG, planks = mine ? DARK_OAK_PLANKS : OAK_PLANKS;
        Face[] post = behind ? new Face[] {Face.NORTH, Face.WEST, Face.SOUTH} : new Face[] {Face.NORTH, Face.WEST};
        Face[] beam = behind ? new Face[] {Face.DOWN, Face.SOUTH} : new Face[] {Face.DOWN};
        for (int side = 1; side >= -1; side -= 2) {
            cells(out, side, POST_IN, Y0, 0f, WALL_IN, cover, BEAM, 4f, log, log, WHITE, post);
            int row = 0;
            for (float y = Y0; y < cover - 1e-4f; y += 2f, row++) {
                for (float z = 0f; z < SECTION - 1e-4f; z += 2f) {
                    TextureRef.Block tex = mine ? band(row) : ore(hash(variant, side * 7 + row, (int) z));
                    cells(out, side, WALL_IN, y, z, WALL_OUT, Math.min(y + 2f, cover), z + 2f, 2f, tex, tex, WHITE, Face.WEST);
                }
            }
            if (mine) {
                boolean low = (variant + (side > 0 ? 0 : 1)) % 2 == 0;
                web(out, side * WEB_X, low ? Y0 : cover - 1f, SECTION / 2);
                float rx = side > 0 ? TRACK_CLEAR_X : -TRACK_CLEAR_X - 1f;
                DashModels.tiled(out, Mat4.IDENTITY, rx, Y0 + 0.01f, BEAM, 1f, 0f, SECTION - BEAM, RAIL, WHITE, DashModels.UP_ONLY);
            }
        }
        cells(out, 1, -WALL_OUT, cover, 0f, WALL_OUT, cover + ROOF, BEAM, 2f, log, log, WHITE, beam);
        cells(out, 1, -WALL_OUT, cover, BEAM, WALL_OUT, cover + ROOF, SECTION, 2f, planks, planks, WHITE, Face.DOWN);
        return Model.of(out);
    }

    private static TextureRef.Block ore(int h) {
        return switch (h % 11) {
            case 0 -> COAL_ORE;
            case 1 -> IRON_ORE;
            case 2 -> COPPER_ORE;
            default -> STONE;
        };
    }

    private static TextureRef.Block band(int row) {
        return switch (row % 3) {
            case 0 -> TERRACOTTA;
            case 1 -> ORANGE_TERRACOTTA;
            default -> YELLOW_TERRACOTTA;
        };
    }

    private static void web(List<Box> out, float x, float y, float z) {
        Map<Face, FaceUv> faces = new EnumMap<>(Face.class);
        faces.put(Face.NORTH, new FaceUv(COBWEB, 0, 0, 16, 16, WHITE));
        faces.put(Face.SOUTH, new FaceUv(COBWEB, 16, 0, 0, 16, WHITE));
        for (float turn : new float[] {(float) (Math.PI / 4), (float) (-Math.PI / 4)}) {
            Mat4 at = Mat4.translation(x, y, z).times(Mat4.rotationY(turn));
            out.add(new Box(new Vec3(-0.5f, 0f, 0f), new Vec3(0.5f, 1f, 0f), at, faces));
        }
    }

    static Model hill(boolean mine, float cover) {
        List<Box> out = new ArrayList<>();
        float[] rows = {Y0, 4f, 8f, HILL_TOP};
        for (int r = 0; r < rows.length - 1; r++) {
            TextureRef.Block tex = mine ? band(r) : r == rows.length - 2 ? DIRT : STONE;
            for (int side = 1; side >= -1; side -= 2) {
                cells(out, side, WALL_IN, rows[r], 0f, EDGE, rows[r + 1], 0f, 4f, tex, tex, WHITE, Face.NORTH);
            }
            float lo = Math.max(rows[r], cover);
            if (lo < rows[r + 1]) cells(out, 1, -WALL_IN, lo, 0f, WALL_IN, rows[r + 1], 0f, 4f, tex, tex, WHITE, Face.NORTH);
        }
        return Model.of(out);
    }

    static Model gateway(Biome biome) {
        TextureRef.Block[] b = gatewayBlocks(biome);
        TextureRef.Block towerSide = b[0], towerTop = b[1], wall = b[2];
        float c = DashWorld.GATEWAY_LENGTH / 2;
        List<Box> out = new ArrayList<>();
        for (int side = 1; side >= -1; side -= 2) {
            cells(out, side, TRACK_CLEAR_X, Y0, c - TOWER_HALF, TOWER_OUT, TOWER_TOP, c + TOWER_HALF, 3f, towerSide, towerTop,
                    WHITE, Face.NORTH, Face.WEST, Face.UP);
            for (float x : new float[] {TRACK_CLEAR_X, TOWER_OUT - 1f}) {
                for (float z : new float[] {c - TOWER_HALF, c + TOWER_HALF - 1f}) {
                    cells(out, side, x, TOWER_TOP, z, x + 1f, TOWER_TOP + 1f, z + 1f, 1f, towerSide, towerTop, WHITE,
                            Face.NORTH, Face.WEST, Face.EAST, Face.UP);
                }
            }
            cells(out, side, TOWER_OUT, Y0, c - BOUNDARY_WALL_HALF, EDGE, Y0 + BOUNDARY_WALL_HIGH, c + BOUNDARY_WALL_HALF,
                    2f, wall, wall, WHITE, Face.NORTH, Face.UP);
        }
        return Model.of(out);
    }

    private static TextureRef.Block[] gatewayBlocks(Biome biome) {
        return switch (biome) {
            case PLAINS -> new TextureRef.Block[] {OAK_LOG, OAK_LOG_TOP, MOSS_BLOCK};
            case VILLAGE -> new TextureRef.Block[] {COBBLESTONE, COBBLESTONE, OAK_PLANKS};
            case DESERT -> new TextureRef.Block[] {CUT_SANDSTONE, DashThemeModels.SANDSTONE_TOP, DashThemeModels.SANDSTONE};
            case SNOWY_TAIGA -> new TextureRef.Block[] {SPRUCE_LOG, SPRUCE_LOG_TOP, DashThemeModels.SNOW};
            case JUNGLE -> new TextureRef.Block[] {JUNGLE_LOG, JUNGLE_LOG_TOP, MOSSY_COBBLESTONE};
            case BADLANDS -> new TextureRef.Block[] {TERRACOTTA, TERRACOTTA, ORANGE_TERRACOTTA};
            case NETHER -> new TextureRef.Block[] {NETHER_BRICKS, NETHER_BRICKS, NETHERRACK};
        };
    }

    static float portalTop(float cover) {
        return cover + 1.5f;
    }

    static Model portal(boolean in, float cover) {
        float bz = in ? DashWorld.PORTAL_LENGTH : 0f, f0 = in ? bz - FRAME_DEPTH : bz, mid = f0 + FRAME_DEPTH / 2;
        float beam = cover + 0.5f;
        List<Box> out = new ArrayList<>();
        for (int side = 1; side >= -1; side -= 2) {
            cells(out, side, TRACK_CLEAR_X, Y0, bz - 1f, PILLAR_OUT, FOOT_TOP, bz + 1f, 2f, OBSIDIAN, OBSIDIAN, WHITE,
                    Face.NORTH, Face.WEST, Face.UP);
            cells(out, side, PILLAR_IN, FOOT_TOP, f0, PILLAR_OUT, beam, f0 + FRAME_DEPTH, 1f, OBSIDIAN, OBSIDIAN, WHITE,
                    Face.NORTH, Face.WEST);
            cells(out, side, PILLAR_OUT, Y0, bz - 1f, EDGE, portalTop(cover), bz + 1f, WALL_CELL, NETHERRACK, NETHERRACK,
                    WHITE, Face.NORTH, Face.UP, Face.WEST);
            int i = 0;
            for (float y = FOOT_TOP + 0.3f; y < cover - GLOW; y += GLOW_STEP, i++) {
                float x = TRACK_CLEAR_X + 0.06f + (hash(i, side, 1) % 3) * 0.08f;
                glow(out, side * x + (side > 0 ? 0f : -GLOW), y, mid + ((hash(i, side, 2) % 3) - 1) * 0.15f - GLOW / 2);
            }
        }
        int i = 0;
        for (float x = -PILLAR_IN + 0.1f; x < PILLAR_IN - GLOW - 0.05f; x += GLOW_STEP, i++) {
            float y = cover + 0.04f + (hash(i, 3, 3) % 3) * 0.08f;
            glow(out, x, y, mid + ((hash(i, 4, 4) % 3) - 1) * 0.15f - GLOW / 2);
        }
        cells(out, 1, -PILLAR_OUT, beam, f0, PILLAR_OUT, beam + 1f, f0 + FRAME_DEPTH, 1f, OBSIDIAN, OBSIDIAN, WHITE,
                Face.NORTH, Face.DOWN, Face.UP);
        return Model.of(out);
    }

    private static final Map<Face, FaceUv> GLOW_FACES = glowFaces();

    private static Map<Face, FaceUv> glowFaces() {
        Map<Face, FaceUv> faces = new EnumMap<>(Face.class);
        for (Face f : new Face[] {Face.NORTH, Face.WEST, Face.EAST, Face.UP, Face.DOWN}) {
            faces.put(f, new FaceUv(PORTAL_GLOW, 0, 0, 3, 3, WHITE));
        }
        return faces;
    }

    private static void glow(List<Box> out, float x, float y, float z) {
        out.add(new Box(new Vec3(x, y, z), new Vec3(x + GLOW, y + GLOW, z + GLOW), Mat4.IDENTITY, GLOW_FACES));
    }

    static Model temple() {
        List<Box> out = new ArrayList<>();
        float in = TRACK_CLEAR_X + 0.05f, front = 0.05f, towerOut = 8f, towerBack = 5f, wallOut = 6f;
        float length = DashWorld.TEMPLE_PASS;
        TextureRef.Block stone = DashThemeModels.SANDSTONE, top = DashThemeModels.SANDSTONE_TOP;
        for (int side = 1; side >= -1; side -= 2) {
            float[] tower = {Y0, 3f, 3.5f, 7f, 7.5f, 10f};
            for (int r = 0; r < tower.length - 1; r++) {
                boolean stripe = r % 2 == 1, last = r == tower.length - 2;
                TextureRef.Block tex = stripe ? ORANGE_TERRACOTTA : r == 0 ? CUT_SANDSTONE : stone;
                Face[] faces = last ? new Face[] {Face.NORTH, Face.WEST, Face.UP} : new Face[] {Face.NORTH, Face.WEST};
                cells(out, side, in, tower[r], front, towerOut, tower[r + 1], towerBack, 3f, tex, top, WHITE, faces);
            }
            cells(out, side, 5f, 4.5f, 0f, 6.5f, 6f, front, 1.5f, BLUE_TERRACOTTA, BLUE_TERRACOTTA, WHITE, Face.NORTH);
            float[] wall = {Y0, 3f, 3.5f, 6.5f};
            for (int r = 0; r < wall.length - 1; r++) {
                boolean last = r == wall.length - 2;
                TextureRef.Block tex = r == 1 ? ORANGE_TERRACOTTA : stone;
                Face[] faces = last ? new Face[] {Face.WEST, Face.UP} : new Face[] {Face.WEST};
                cells(out, side, in, wall[r], towerBack, wallOut, wall[r + 1], length, 3f, tex, top, WHITE, faces);
            }
            for (float z = towerBack + 3f; z < length - 1f; z += 6f) {
                cells(out, side, TRACK_CLEAR_X, 4.25f, z, in, 5.25f, z + 1f, 1f, BLUE_TERRACOTTA, BLUE_TERRACOTTA, WHITE,
                        Face.WEST, Face.NORTH);
            }
        }
        return Model.of(out);
    }

    static Model bridge(Biome biome, int rows) {
        List<Box> out = new ArrayList<>();
        TextureRef.Block wood = deckWood(biome);
        for (int side = 1; side >= -1; side -= 2) {
            cells(out, side, TRACK_CLEAR_X, RAVINE_FLOOR, 0f, TRACK_CLEAR_X + POST, Y0, POST, 4f, OAK_LOG, OAK_LOG, WHITE,
                    Face.NORTH, Face.WEST);
            cells(out, side, TRACK_CLEAR_X, Y0, 0f, TRACK_CLEAR_X + EDGE_RAIL, Y0 + RAIL_HIGH, rows, 4f, wood, wood, WHITE,
                    Face.WEST, Face.UP);
            cells(out, side, TRACK_CLEAR_X, RAVINE_FLOOR, 0f, EDGE, RAVINE_FLOOR, rows, 8f, STONE, STONE, FLOOR_DARK, Face.UP);
        }
        return Model.of(out);
    }

    static Model ravineWall() {
        List<Box> out = new ArrayList<>();
        for (int side = 1; side >= -1; side -= 2) {
            cells(out, side, TRACK_CLEAR_X, RAVINE_FLOOR, 0f, EDGE, Y0 - 1f, 0f, 5f, STONE, STONE, DARK, Face.NORTH);
            cells(out, side, TRACK_CLEAR_X, Y0 - 1f, 0f, EDGE, Y0, 0f, 5f, DIRT, DIRT, WHITE, Face.NORTH);
        }
        return Model.of(out);
    }

    private static TextureRef.Block deckWood(Biome biome) {
        return switch (biome) {
            case SNOWY_TAIGA -> SPRUCE_PLANKS;
            case JUNGLE -> JUNGLE_PLANKS;
            default -> OAK_PLANKS;
        };
    }

    private static final Map<Biome, Map<Face, FaceUv>> DECK_STRIP = new EnumMap<>(Biome.class),
            DECK_COLUMN = new EnumMap<>(Biome.class);

    static {
        for (Biome b : Biome.values()) {
            DECK_STRIP.put(b, DashModels.topFaces(deckWood(b), WHITE, DashScene.STRIP_WIDTH));
            DECK_COLUMN.put(b, DashModels.topFaces(deckWood(b), WHITE, 1f));
        }
    }

    static Map<Face, FaceUv> deck(Biome biome, boolean strip) {
        return (strip ? DECK_STRIP : DECK_COLUMN).get(biome);
    }

    static final Map<Face, FaceUv> PATH = DashModels.topFaces(DashModels.GRAVEL, WHITE, 1f);

    static Model house(int side) {
        return Model.of(DashModels.placed(Mat4.translation(side * HOUSE_X, Y0, 0f),
                DashScenery.model(DashScenery.Kind.HOUSE, side, false)));
    }
}
