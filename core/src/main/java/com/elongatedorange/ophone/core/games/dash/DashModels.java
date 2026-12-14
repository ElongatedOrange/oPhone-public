package com.elongatedorange.ophone.core.games.dash;

import static com.elongatedorange.ophone.core.games.dash.DashGame.BEAM_TOP;
import static com.elongatedorange.ophone.core.games.dash.DashGame.BEAM_UNDER;
import static com.elongatedorange.ophone.core.games.dash.DashGame.CAR_LENGTH;
import static com.elongatedorange.ophone.core.games.dash.DashGame.MINECART_HALF_LENGTH;
import static com.elongatedorange.ophone.core.games.dash.DashGame.RAMP_LENGTH;
import static com.elongatedorange.ophone.core.games.dash.DashGame.ROOF_Y;
import static com.elongatedorange.ophone.core.games.dash.DashGame.WALL_TOP;

import com.elongatedorange.ophone.core.ui.FigurePose;
import com.elongatedorange.ophone.core.ui.SkinInfo;
import com.elongatedorange.ophone.core.ui.scene.Box;
import com.elongatedorange.ophone.core.ui.scene.BoxUv;
import com.elongatedorange.ophone.core.ui.scene.Face;
import com.elongatedorange.ophone.core.ui.scene.FaceUv;
import com.elongatedorange.ophone.core.ui.scene.Mat4;
import com.elongatedorange.ophone.core.ui.scene.PlayerModel;
import com.elongatedorange.ophone.core.ui.scene.TextureRef;
import com.elongatedorange.ophone.core.ui.scene.Vec3;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;

public final class DashModels {
    public static final float LANE_SPACING = 1.5f;

    static final float PX = 1f / 16f;
    static final int WHITE = 0xFFFFFFFF;
    static final int PIT_FLOOR = 0xFF202020;
    static final int GRASS = 0xFF79C05A;

    private static final TextureRef.Entity MINECART = new TextureRef.Entity("minecraft:textures/entity/minecart.png", 64, 32);
    private static final TextureRef.Block TNT_SIDE = block("tnt_side");
    private static final TextureRef.Block TNT_TOP = block("tnt_top");
    private static final TextureRef.Block TNT_BOTTOM = block("tnt_bottom");
    private static final TextureRef.Block PLANKS = block("oak_planks");
    static final TextureRef.Block DIRT = block("dirt");
    private static final TextureRef.Block DIAMOND = block("diamond_block");
    private static final TextureRef.Block RAIL = block("rail");
    static final TextureRef.Block GRAVEL = block("gravel");
    static final TextureRef.Block GRASS_TOP = block("grass_block_top");
    private static final TextureRef.Block FURNACE_FRONT = block("furnace_front_on");
    private static final TextureRef.Block GLASS = block("glass");
    private static final TextureRef.Block POTION = block("white_concrete");
    private static final TextureRef.Entity BOOK =
            new TextureRef.Entity("minecraft:textures/entity/enchanting_table_book.png", 64, 32);

    static final float TNT_SIZE = 0.875f;
    private static final float CART_SCALE = 2 * MINECART_HALF_LENGTH / (20 * PX);
    static final float BARRIER_DEPTH = 0.2f;
    static final float CROSSBAR = 6 * PX, BAR = 2 * PX;
    static final float[] BEAM_RAILS = {BEAM_UNDER, BEAM_UNDER + 0.625f, BEAM_UNDER + 1.25f};
    private static final float POST = 0.25f, POST_DEPTH = 0.3f;
    static final float PIT_DEPTH = 4f;
    static final float PIT_WALL = 0.1f;
    private static final float DIAMOND_SIZE = 0.4f;
    private static final float DIAMOND_RAIL_GAP = 0.5f;
    public static final float PICKUP_HOVER = PX + DIAMOND_RAIL_GAP;

    private static final float CAR_HALF_W = 0.6f;
    private static final float WALL_U = 2, WALL_V = 2, WALL_W = 16, WALL_H = 8;
    private static final float DECK = 2 * PX, RAMP_POST = 2 * PX;
    private static final float RAMP_ANGLE = (float) Math.atan2(ROOF_Y, RAMP_LENGTH);
    private static final float RAMP_SLOPE_LENGTH = (float) Math.hypot(ROOF_Y, RAMP_LENGTH);
    private static final float DECK_FROM = (PX + DECK) * RAMP_LENGTH / ROOF_Y;
    private static final float DECK_TO = RAMP_SLOPE_LENGTH - (PX + DECK) * ROOF_Y / RAMP_LENGTH;
    static final Face[] ALL_FACES = Face.values();
    private static final Face[] SIDES = {Face.NORTH, Face.SOUTH, Face.WEST, Face.EAST};
    static final Face[] UP_ONLY = {Face.UP};
    private static final int LEAPING_TINT = 0xFF8BD3F8;
    private static final float PICKUP_ELYTRA_SCALE = 0.5f, PICKUP_ALLAY_SCALE = 0.75f, BOOK_OPEN = 1.0f;

    private static final Map<Face, FaceUv> GRAVEL_FACES = bedFaces(GRAVEL, WHITE);
    private static final Map<Face, FaceUv> RAIL_FACES = cropZ(only(BoxUv.block(RAIL, RAIL, RAIL, WHITE), Face.UP), 0f, 1f);
    private static final Map<Face, FaceUv> GRASS_BLOCK_TOP = topFaces(GRASS_TOP, GRASS, 1f);
    private static final Map<Face, FaceUv> CART_FLOOR = BoxUv.faces(MINECART, 0, 10, 20, 16, 2, false);
    private static final Map<Face, FaceUv> CART_WALL = BoxUv.faces(MINECART, 0, 0, 16, 8, 2, false);
    private static final Map<Face, FaceUv> TNT_FACES = BoxUv.block(TNT_SIDE, TNT_TOP, TNT_BOTTOM, WHITE);
    private static final Map<Face, FaceUv> DIAMOND_FACES = BoxUv.block(DIAMOND, DIAMOND, DIAMOND, WHITE);
    private static final Map<Face, FaceUv> CAR_FACES = carFaces(true);
    private static final Map<Face, FaceUv> FURNACE_FACE = Map.of(Face.NORTH, new FaceUv(FURNACE_FRONT, 0, 0, 16, 16, WHITE));
    private static final Map<Face, FaceUv> CAR_FACES_NO_FRONT = carFaces(false);

    private static final Map<Face, FaceUv> BOOK_LEFT_LID = DashMobs.flat(BoxUv.faces(BOOK, 0, 0, 6, 10, 0, false));
    private static final Map<Face, FaceUv> BOOK_RIGHT_LID = DashMobs.flat(BoxUv.faces(BOOK, 16, 0, 6, 10, 0, false));
    private static final Map<Face, FaceUv> BOOK_SEAM = DashMobs.flat(BoxUv.faces(BOOK, 12, 0, 2, 10, 0, false));
    private static final Map<Face, FaceUv> BOOK_LEFT_PAGES = BoxUv.faces(BOOK, 0, 10, 5, 8, 1, false);
    private static final Map<Face, FaceUv> BOOK_RIGHT_PAGES = BoxUv.faces(BOOK, 12, 10, 5, 8, 1, false);

    private static final List<Box> ELYTRA_PICKUP = centred(elytraPickup());
    private static final List<Box> BOTTLE_PICKUP = centred(bottle());
    private static final List<Box> BOOK_PICKUP = centred(book());
    private static final Mat4 ALLAY_PICKUP = allayPickup();

    static final TextureRef.Block DIAMOND_ORE = block("diamond_ore");
    static final TextureRef.Entity DIAMOND_PICKAXE =
            new TextureRef.Entity("minecraft:textures/item/diamond_pickaxe.png", 16, 16);
    private static final TextureRef.Block[] CRACKS = new TextureRef.Block[DashCast.LAST_CRACK + 1];
    private static final Map<Face, FaceUv> ORE_FACES = without(BoxUv.block(DIAMOND_ORE, DIAMOND_ORE, DIAMOND_ORE, WHITE), Face.EAST);
    private static final List<Map<Face, FaceUv>> CRACK_FACES = new ArrayList<>();
    private static final float CRACK_LIFT = 0.005f;
    private static final float PICK_SIZE = 0.85f, GRIP_U = 4.5f, GRIP_V = 12.5f;
    private static final float HAND_X = -PX, HAND_Y = -9.5f * PX;
    private static final Map<Face, FaceUv> PICK_FACES = Map.of(
            Face.WEST, new FaceUv(DIAMOND_PICKAXE, 0, 0, 16, 16, WHITE),
            Face.EAST, new FaceUv(DIAMOND_PICKAXE, 16, 0, 0, 16, WHITE));

    static {
        for (int i = 0; i < CRACKS.length; i++) {
            CRACKS[i] = block("destroy_stage_" + i);
            CRACK_FACES.add(without(BoxUv.block(CRACKS[i], CRACKS[i], CRACKS[i], WHITE), Face.EAST));
        }
    }

    private DashModels() {}

    static TextureRef.Block crack(int stage) {
        return CRACKS[stage];
    }

    static List<Box> ore(float x, float y, float z, int crack) {
        Box ore = cube(Mat4.IDENTITY, x, y, z, 1f, 1f, 1f, ORE_FACES);
        if (crack < 0) return List.of(ore);
        float l = CRACK_LIFT;
        return List.of(ore, cube(Mat4.IDENTITY, x - l, y - l, z - l, 1f + l, 1f + 2 * l, 1f + 2 * l,
                CRACK_FACES.get(Math.min(crack, DashCast.LAST_CRACK))));
    }

    static Box pickaxe(Mat4 arm) {
        return pickaxe(arm, 1f);
    }

    static Box pickaxe(Mat4 arm, float size) {
        float s = PICK_SIZE * size, z0 = -GRIP_U / 16f * s, y1 = HAND_Y + GRIP_V / 16f * s;
        return new Box(new Vec3(HAND_X, y1 - s, z0), new Vec3(HAND_X, y1, z0 + s), arm, PICK_FACES);
    }

    static final TextureRef.Entity TOTEM = new TextureRef.Entity("minecraft:textures/item/totem_of_undying.png", 16, 16);
    private static final float TOTEM_SIZE = 0.55f, TOTEM_GRIP = 0.25f;
    private static final Map<Face, FaceUv> TOTEM_FACES = Map.of(
            Face.SOUTH, new FaceUv(TOTEM, 0, 0, 16, 16, WHITE),
            Face.NORTH, new FaceUv(TOTEM, 16, 0, 0, 16, WHITE));
    static final TextureRef.Block SWIRL = POTION;
    static final int SWIRL_GREEN = 0xFF8BD12E, SWIRL_GOLD = 0xFFF4D73F;
    private static final Map<Face, FaceUv> SWIRL_GREEN_FACES = BoxUv.block(SWIRL, SWIRL, SWIRL, SWIRL_GREEN);
    private static final Map<Face, FaceUv> SWIRL_GOLD_FACES = BoxUv.block(SWIRL, SWIRL, SWIRL, SWIRL_GOLD);
    private static final int SWIRL_COUNT = 28;
    private static final float SWIRL_PARTICLE = 0.1f, SWIRL_SPIN = 0.32f, SWIRL_RISE = 0.085f, SWIRL_GROW = 2f, SWIRL_FADE = 6f;
    private static final float[] SWIRL_PHASE = new float[SWIRL_COUNT], SWIRL_START = new float[SWIRL_COUNT],
            SWIRL_RADIUS = new float[SWIRL_COUNT];
    private static final boolean[] SWIRL_GOLDEN = new boolean[SWIRL_COUNT];

    static {
        java.util.Random seeded = new java.util.Random(0x70_7E_3L);
        for (int i = 0; i < SWIRL_COUNT; i++) {
            SWIRL_PHASE[i] = (float) (2 * Math.PI * i / SWIRL_COUNT) + seeded.nextFloat() * 0.6f;
            SWIRL_START[i] = seeded.nextFloat() * 0.9f;
            SWIRL_RADIUS[i] = 1f + seeded.nextFloat() * 0.2f;
            SWIRL_GOLDEN[i] = seeded.nextBoolean();
        }
    }

    static Box totem(Mat4 arm, float size) {
        Vec3 hand = arm.transformPoint(new Vec3(HAND_X, HAND_Y, 0f));
        float s = TOTEM_SIZE * size, below = s * TOTEM_GRIP;
        return new Box(new Vec3(hand.x() - s / 2, hand.y() - below, hand.z()), new Vec3(hand.x() + s / 2, hand.y() - below + s,
                hand.z()), Mat4.IDENTITY, TOTEM_FACES);
    }

    static final TextureRef.Entity BOW = new TextureRef.Entity("minecraft:textures/item/bow.png", 16, 16);
    private static final float BOW_SIZE = 0.8f, BOW_GRIP = 6f;
    private static final Map<Face, FaceUv> BOW_FACES = Map.of(
            Face.WEST, new FaceUv(BOW, 0, 0, 16, 16, WHITE),
            Face.EAST, new FaceUv(BOW, 16, 0, 0, 16, WHITE));
    private static final Mat4 BOW_UPRIGHT = Mat4.rotationY((float) Math.PI).times(Mat4.rotationX((float) (-Math.PI / 4)));

    static Box bow(Mat4 grip, float yaw, float size) {
        float s = BOW_SIZE * size, z0 = -BOW_GRIP / 16f * s, y1 = BOW_GRIP / 16f * s;
        return new Box(new Vec3(0f, y1 - s, z0), new Vec3(0f, y1, z0 + s),
                grip.times(Mat4.rotationY(yaw)).times(BOW_UPRIGHT), BOW_FACES);
    }

    static List<Box> swirl(float x, float y, float z, float clock) {
        if (!(clock >= 0f && clock < DashDirector.REVIVE_SHOT)) return List.of();
        float fade = Math.min(1f, clock / SWIRL_GROW) * Math.min(1f, (DashDirector.REVIVE_SHOT - clock) / SWIRL_FADE);
        float half = SWIRL_PARTICLE * fade / 2;
        List<Box> out = new ArrayList<>(SWIRL_COUNT);
        for (int i = 0; i < SWIRL_COUNT; i++) {
            float a = SWIRL_PHASE[i] + SWIRL_SPIN * clock, r = SWIRL_RADIUS[i];
            float px = x + r * (float) Math.cos(a), py = y + SWIRL_START[i] + SWIRL_RISE * clock, pz = z + r * (float) Math.sin(a);
            out.add(new Box(new Vec3(px - half, py - half, pz - half), new Vec3(px + half, py + half, pz + half), Mat4.IDENTITY,
                    SWIRL_GOLDEN[i] ? SWIRL_GOLD_FACES : SWIRL_GREEN_FACES));
        }
        return out;
    }

    static TextureRef.Block block(String name) {
        return new TextureRef.Block("minecraft:block/" + name);
    }

    public static List<Box> runner(float x, float lift, FigurePose pose, float swing, SkinInfo skin) {
        return PlayerModel.boxes(Mat4.translation(x, lift, 0), pose, swing, skin);
    }

    public static List<Box> tntMinecart(float x, float z) {
        Mat4 root = Mat4.translation(x, 0, z);
        List<Box> out = new ArrayList<>(6);
        minecartBody(out, root);
        out.add(cube(root, -TNT_SIZE / 2, WALL_TOP - TNT_SIZE, -TNT_SIZE / 2, TNT_SIZE, TNT_SIZE, TNT_SIZE, TNT_FACES));
        return out;
    }

    static void minecartBody(List<Box> out, Mat4 root) {
        minecart(out, root.times(Mat4.scale(CART_SCALE, CART_SCALE, CART_SCALE)));
    }

    public static List<Box> train(float x, float z, int cars, boolean ramp, boolean rolling) {
        Mat4 root = Mat4.translation(x, 0, z);
        List<Box> out = new ArrayList<>(cars * 12 + (ramp ? 24 : 0));
        if (ramp) ramp(out, root);
        float first = ramp ? RAMP_LENGTH : 0f;
        for (int i = 0; i < cars; i++) {
            float z0 = first + i * CAR_LENGTH;
            boolean furnace = rolling && i == 0;
            Map<Face, FaceUv> faces = furnace || i > 0 ? CAR_FACES_NO_FRONT : CAR_FACES;
            if (i < cars - 1) faces = without(faces, Face.SOUTH);
            out.add(cube(root, -CAR_HALF_W, 0, z0, 2 * CAR_HALF_W, ROOF_Y, CAR_LENGTH, faces));
            if (furnace) furnaceFront(out, root, z0);
            tiled(out, root, -CAR_HALF_W, ROOF_Y, z0, 2 * CAR_HALF_W, 0, CAR_LENGTH, PLANKS, WHITE, UP_ONLY);
        }
        return out;
    }

    private static void furnaceFront(List<Box> out, Mat4 root, float z) {
        for (float y0 = 0f; y0 < ROOF_Y - 1e-4f; y0 += 1f) {
            float y1 = Math.min(y0 + 1f, ROOF_Y);
            Map<Face, FaceUv> face = y1 - y0 == 1f ? FURNACE_FACE
                    : Map.of(Face.NORTH, new FaceUv(FURNACE_FRONT, 0, 16 * (1 - (y1 - y0)), 16, 16, WHITE));
            out.add(new Box(new Vec3(-CAR_HALF_W, y0, z), new Vec3(CAR_HALF_W, y1, z), root, face));
        }
    }

    private static void ramp(List<Box> out, Mat4 root) {
        Mat4 slope = root.times(Mat4.rotationX(-RAMP_ANGLE));
        tiled(out, slope, -0.5f, 0, 0, 1, 0, RAMP_SLOPE_LENGTH, RAIL, WHITE, UP_ONLY);
        tiled(out, slope, -0.5f, -PX - DECK, DECK_FROM, 1, DECK, DECK_TO - DECK_FROM, PLANKS, WHITE, ALL_FACES);
        float drop = (PX + DECK) / (float) Math.cos(RAMP_ANGLE);
        for (int k = 1; k < RAMP_LENGTH; k++) {
            float zFront = k - RAMP_POST / 2;
            float top = ROOF_Y * zFront / RAMP_LENGTH - drop;
            if (top <= 0f) continue;
            tiled(out, root, -0.5f, 0, zFront, RAMP_POST, top, RAMP_POST, PLANKS, WHITE, SIDES);
            tiled(out, root, 0.5f - RAMP_POST, 0, zFront, RAMP_POST, top, RAMP_POST, PLANKS, WHITE, SIDES);
        }
    }

    public static List<Box> lowBeam(float x, float z) {
        List<Box> out = new ArrayList<>();
        beam(out, Mat4.translation(x, 0, z), PLANKS, PLANKS, PLANKS, PLANKS);
        return out;
    }

    static void beam(List<Box> out, Mat4 root, TextureRef.Block barrier, TextureRef.Block barrierTop,
                     TextureRef.Block post, TextureRef.Block postTop) {
        float inner = LANE_SPACING / 2 - POST, crossbar = BEAM_TOP - CROSSBAR;
        tiled(out, root, -inner, crossbar, -BARRIER_DEPTH / 2, 2 * inner, CROSSBAR, BARRIER_DEPTH,
                barrier, barrierTop, WHITE, Face.NORTH, Face.SOUTH, Face.UP, Face.DOWN);
        for (float y : BEAM_RAILS) {
            tiled(out, root, -inner, y, -BAR / 2, 2 * inner, BAR, BAR, barrier, WHITE, Face.NORTH, Face.SOUTH, Face.UP, Face.DOWN);
        }
        tiled(out, root, -inner - POST, 0, -POST_DEPTH / 2, POST, BEAM_TOP, POST_DEPTH, post, postTop, WHITE, ALL_FACES);
        tiled(out, root, inner, 0, -POST_DEPTH / 2, POST, BEAM_TOP, POST_DEPTH, post, postTop, WHITE, ALL_FACES);
    }

    public static List<Box> gapPit(float x, float z, float length) {
        List<Box> out = new ArrayList<>();
        Mat4 root = Mat4.translation(x, 0, z);
        pit(out, root, length, PIT_DEPTH, DIRT);
        floor(out, root, length, -PIT_DEPTH - PIT_WALL, PIT_WALL, DIRT, PIT_FLOOR);
        return out;
    }

    static void pit(List<Box> out, Mat4 root, float length, float depth, TextureRef.Block wall) {
        float halfW = 0.5f, halfL = length / 2;
        tiled(out, root, -halfW - PIT_WALL, -depth, -halfL, PIT_WALL, depth, length, wall, WHITE, Face.EAST);
        tiled(out, root, halfW, -depth, -halfL, PIT_WALL, depth, length, wall, WHITE, Face.WEST);
        tiled(out, root, -halfW, -depth, -halfL - PIT_WALL, 2 * halfW, depth - PX, PIT_WALL, wall, WHITE, Face.SOUTH);
        tiled(out, root, -halfW, -depth, halfL, 2 * halfW, depth - PX, PIT_WALL, wall, WHITE, Face.NORTH);
    }

    static void floor(List<Box> out, Mat4 root, float length, float y, float h, TextureRef.Block tex, int tint) {
        tiled(out, root, -0.5f, y, -length / 2, 1, h, length, tex, tint, UP_ONLY);
    }

    public static List<Box> diamond(float x, float y, float z, float spin) {
        float h = DIAMOND_SIZE / 2;
        Mat4 root = Mat4.translation(x, y + h, z).times(Mat4.rotationY(spin));
        return List.of(cube(root, -h, -h, -h, DIAMOND_SIZE, DIAMOND_SIZE, DIAMOND_SIZE, DIAMOND_FACES));
    }

    public static List<Box> pickup(PowerUp power, float x, float y, float z, float spin) {
        Mat4 root = Mat4.translation(x, y, z).times(Mat4.rotationY(spin));
        return switch (power) {
            case ELYTRA -> placed(root, ELYTRA_PICKUP);
            case LEAPING -> placed(root, BOTTLE_PICKUP);
            case FORTUNE -> placed(root, BOOK_PICKUP);
            case ALLAY -> DashMobs.allay(root.times(ALLAY_PICKUP), (float) (Math.sin(4 * spin) * Math.PI * 0.15));
        };
    }

    static List<Box> placed(Mat4 root, List<Box> local) {
        List<Box> out = new ArrayList<>(local.size());
        Mat4 from = null, to = null;
        for (Box b : local) {
            if (b.transform() != from) {
                from = b.transform();
                to = from == Mat4.IDENTITY ? root : root.times(from);
            }
            out.add(new Box(b.from(), b.to(), to, b.faces()));
        }
        return out;
    }

    private static List<Box> elytraPickup() {
        List<Box> out = new ArrayList<>(2);
        DashMobs.elytraWings(out, Mat4.scale(PICKUP_ELYTRA_SCALE, PICKUP_ELYTRA_SCALE, PICKUP_ELYTRA_SCALE), 0f);
        return out;
    }

    private static List<Box> bottle() {
        float body = 6 * PX, liquid = 5 * PX, neck = 2 * PX;
        Mat4 at = Mat4.IDENTITY;
        return List.of(
                cube(at, -body / 2, 0, -body / 2, body, body, body, BoxUv.block(GLASS, GLASS, GLASS, WHITE)),
                cube(at, -liquid / 2, PX / 2, -liquid / 2, liquid, liquid, liquid, BoxUv.block(POTION, POTION, POTION, LEAPING_TINT)),
                cube(at, -neck / 2, body, -neck / 2, neck, neck, neck, BoxUv.block(PLANKS, PLANKS, PLANKS, WHITE)));
    }

    private static List<Box> book() {
        float o = BOOK_OPEN;
        float pagesX = (float) Math.sin(o);
        List<Box> out = new ArrayList<>(5);
        DashMobs.cube(out, DashMobs.pose(Mat4.IDENTITY, 0, 0, -1, 0, (float) Math.PI + o, 0), -6, -5, -0.005f, 6, 10, 0.005f, 0f, BOOK_LEFT_LID);
        DashMobs.cube(out, DashMobs.pose(Mat4.IDENTITY, 0, 0, 1, 0, -o, 0), 0, -5, -0.005f, 6, 10, 0.005f, 0f, BOOK_RIGHT_LID);
        DashMobs.cube(out, DashMobs.pose(Mat4.IDENTITY, 0, 0, 0, 0, (float) (Math.PI / 2), 0), -1, -5, 0, 2, 10, 0.005f, 0f, BOOK_SEAM);
        DashMobs.cube(out, DashMobs.pose(Mat4.IDENTITY, pagesX, 0, 0, 0, o, 0), 0, -4, -0.99f, 5, 8, 1, 0f, BOOK_LEFT_PAGES);
        DashMobs.cube(out, DashMobs.pose(Mat4.IDENTITY, pagesX, 0, 0, 0, -o, 0), 0, -4, -0.01f, 5, 8, 1, 0f, BOOK_RIGHT_PAGES);
        return out;
    }

    private static Mat4 allayPickup() {
        Mat4 small = Mat4.scale(PICKUP_ALLAY_SCALE, PICKUP_ALLAY_SCALE, PICKUP_ALLAY_SCALE);
        return centring(DashMobs.allay(small, 0f)).times(small);
    }

    private static List<Box> centred(List<Box> boxes) {
        return List.copyOf(placed(centring(boxes), boxes));
    }

    private static Mat4 centring(List<Box> boxes) {
        float[] b = bounds(boxes);
        return Mat4.translation(-(b[0] + b[3]) / 2, -b[1], -(b[2] + b[5]) / 2);
    }

    static float[] bounds(List<Box> boxes) {
        float[] r = {Float.MAX_VALUE, Float.MAX_VALUE, Float.MAX_VALUE, -Float.MAX_VALUE, -Float.MAX_VALUE, -Float.MAX_VALUE};
        float[] p = new float[3];
        for (Box b : boxes) {
            for (int i = 0; i < 8; i++) {
                b.transform().transformPoint((i & 1) == 0 ? b.from().x() : b.to().x(), (i & 2) == 0 ? b.from().y() : b.to().y(),
                        (i & 4) == 0 ? b.from().z() : b.to().z(), p, 0);
                for (int k = 0; k < 3; k++) {
                    r[k] = Math.min(r[k], p[k]);
                    r[k + 3] = Math.max(r[k + 3], p[k]);
                }
            }
        }
        return r;
    }

    private static Map<Face, FaceUv> carFaces(boolean front) {
        Map<Face, FaceUv> out = new EnumMap<>(Face.class);
        out.put(Face.WEST, new FaceUv(MINECART, WALL_U, WALL_V, WALL_U + WALL_W, WALL_V + WALL_H, WHITE));
        out.put(Face.EAST, new FaceUv(MINECART, WALL_U, WALL_V, WALL_U + WALL_W, WALL_V + WALL_H, WHITE));
        float endW = WALL_H * (2 * CAR_HALF_W) / ROOF_Y;
        float u0 = WALL_U + (WALL_W - endW) / 2;
        FaceUv end = new FaceUv(MINECART, u0, WALL_V, u0 + endW, WALL_V + WALL_H, WHITE);
        if (front) out.put(Face.NORTH, end);
        out.put(Face.SOUTH, end);
        return out;
    }

    public static List<Box> trackTile(int lane, float z) {
        return trackTile(lane, z, z - 0.5f, z + 0.5f);
    }

    public static List<Box> trackTile(int lane, float z, float zFrom, float zTo) {
        return trackTile(GRAVEL_FACES, lane, z, zFrom, zTo);
    }

    static List<Box> trackTile(Map<Face, FaceUv> bed, int lane, float z, float zFrom, float zTo) {
        float lo = Math.max(zFrom, z - 0.5f), hi = Math.min(zTo, z + 0.5f);
        if (hi - lo <= 1e-4f) return List.of();
        float f0 = lo - (z - 0.5f), f1 = hi - (z - 0.5f);
        float x = (1 - lane) * LANE_SPACING;
        Mat4 root = Mat4.translation(x, 0, z);
        boolean whole = f0 == 0f && f1 == 1f;
        return List.of(
                cube(root, -0.5f, -PX, lo - z, 1, PX, hi - lo, whole ? bed : cropZ(bed, f0, f1)),
                cube(root, -0.5f, 0, lo - z, 1, PX, hi - lo, whole ? RAIL_FACES : cropZ(RAIL_FACES, f0, f1)));
    }

    public static List<Box> groundTile(float x, float z) {
        return groundStrip(x - 0.5f, x + 0.5f, z);
    }

    public static List<Box> groundStrip(float xFrom, float xTo, float z) {
        float w = xTo - xFrom;
        return flatTop(w == 1f ? GRASS_BLOCK_TOP : topFaces(GRASS_TOP, GRASS, w), xFrom, xTo, z);
    }

    static List<Box> flatTop(Map<Face, FaceUv> top, float xFrom, float xTo, float z) {
        return List.of(cube(Mat4.translation(0, -PX, z), xFrom, 0, -0.5f, xTo - xFrom, 0, 1, top));
    }

    static Map<Face, FaceUv> topFaces(TextureRef.Block tex, int tint, float w) {
        return Map.of(Face.UP, new FaceUv(tex, 0, 0, 16 * w, 16, tint));
    }

    static Map<Face, FaceUv> bedFaces(TextureRef.Block tex, int tint) {
        return cropZ(without(BoxUv.block(tex, tex, tex, tint), Face.DOWN), 0f, 1f);
    }

    private static Map<Face, FaceUv> cropZ(Map<Face, FaceUv> faces, float f0, float f1) {
        Map<Face, FaceUv> out = new EnumMap<>(faces);
        crop(out, Face.UP, f0, f1, false);
        crop(out, Face.WEST, f0, f1, true);
        FaceUv east = out.get(Face.EAST);
        if (east != null) out.put(Face.EAST, new FaceUv(east.texture(), 16 * f1, east.v0(), 16 * f0, east.v1(), east.tint()));
        return out;
    }

    private static void crop(Map<Face, FaceUv> faces, Face face, float f0, float f1, boolean alongU) {
        FaceUv uv = faces.get(face);
        if (uv == null) return;
        faces.put(face, alongU
                ? new FaceUv(uv.texture(), 16 * f0, uv.v0(), 16 * f1, uv.v1(), uv.tint())
                : new FaceUv(uv.texture(), uv.u0(), 16 * f0, uv.u1(), 16 * f1, uv.tint()));
    }

    static void tiled(
            List<Box> out, Mat4 root, float x, float y, float z, float w, float h, float d,
            TextureRef.Block tex, int tint, Face... faces) {
        tiled(out, root, x, y, z, w, h, d, tex, tex, tint, faces);
    }

    static void tiled(
            List<Box> out, Mat4 root, float x, float y, float z, float w, float h, float d,
            TextureRef.Block tex, TextureRef.Block top, int tint, Face... faces) {
        for (float x0 = x; x0 == x || x0 < x + w - 1e-4f; x0 += 1f) {
            float x1 = Math.min(x0 + 1f, x + w);
            for (float y0 = y; y0 == y || y0 < y + h - 1e-4f; y0 += 1f) {
                float y1 = Math.min(y0 + 1f, y + h);
                for (float z0 = z; z0 == z || z0 < z + d - 1e-4f; z0 += 1f) {
                    float z1 = Math.min(z0 + 1f, z + d);
                    float cw = 16 * (x1 - x0), ch = 16 * (y1 - y0), cd = 16 * (z1 - z0);
                    Map<Face, FaceUv> piece = new EnumMap<>(Face.class);
                    for (Face f : faces) {
                        boolean outside = switch (f) {
                            case WEST -> x0 == x;
                            case EAST -> x1 == x + w;
                            case DOWN -> y0 == y;
                            case UP -> y1 == y + h;
                            case NORTH -> z0 == z;
                            case SOUTH -> z1 == z + d;
                        };
                        if (!outside) continue;
                        boolean flat = switch (f) {
                            case UP, DOWN -> cw == 0 || cd == 0;
                            case NORTH, SOUTH -> cw == 0 || ch == 0;
                            case WEST, EAST -> cd == 0 || ch == 0;
                        };
                        if (flat) continue;
                        piece.put(f, switch (f) {
                            case UP -> new FaceUv(top, 0, 0, cw, cd, tint);
                            case DOWN -> new FaceUv(tex, 0, 0, cw, cd, tint);
                            case NORTH, SOUTH -> new FaceUv(tex, 0, 0, cw, ch, tint);
                            case WEST, EAST -> new FaceUv(tex, 0, 0, cd, ch, tint);
                        });
                    }
                    if (!piece.isEmpty()) out.add(new Box(new Vec3(x0, y0, z0), new Vec3(x1, y1, z1), root, piece));
                }
            }
        }
    }

    static Box cube(Mat4 root, float x, float y, float z, float w, float h, float d, Map<Face, FaceUv> faces) {
        return new Box(new Vec3(x, y, z), new Vec3(x + w, y + h, z + d), root, faces);
    }

    private static Map<Face, FaceUv> without(Map<Face, FaceUv> faces, Face drop) {
        Map<Face, FaceUv> out = new EnumMap<>(faces);
        out.remove(drop);
        return out;
    }

    private static Map<Face, FaceUv> only(Map<Face, FaceUv> faces, Face... keep) {
        Map<Face, FaceUv> out = new EnumMap<>(Face.class);
        for (Face f : keep) {
            out.put(f, faces.get(f));
        }
        return out;
    }

    private static void minecart(List<Box> out, Mat4 root) {
        Mat4 cart = root.times(Mat4.translation(0, 0.375f, 0)).times(Mat4.rotationY((float) (Math.PI / 2)));
        float half = (float) (Math.PI / 2);
        out.add(cartPart(cart, 0, 4, 0, half, 0, -10, -8, -1, 20, 16, 2, 0, 10));
        out.add(cartPart(cart, -9, 4, 0, 0, 3 * half, -8, -9, -1, 16, 8, 2, 0, 0));
        out.add(cartPart(cart, 9, 4, 0, 0, half, -8, -9, -1, 16, 8, 2, 0, 0));
        out.add(cartPart(cart, 0, 4, -7, 0, 2 * half, -8, -9, -1, 16, 8, 2, 0, 0));
        out.add(cartPart(cart, 0, 4, 7, 0, 0, -8, -9, -1, 16, 8, 2, 0, 0));
    }

    private static Box cartPart(
            Mat4 cart, float px, float py, float pz, float rotX, float rotY,
            float x, float y, float z, int w, int h, int d, int u, int v) {
        Mat4 flip = Mat4.scale(1, -1, -1);
        Mat4 rotation = flip.times(Mat4.rotationY(rotY).times(Mat4.rotationX(rotX))).times(flip);
        Mat4 t = cart.times(Mat4.translation(px * PX, -py * PX, -pz * PX)).times(rotation);
        Vec3 from = new Vec3(x * PX, -(y + h) * PX, -(z + d) * PX);
        Vec3 to = new Vec3((x + w) * PX, -y * PX, -z * PX);
        return new Box(from, to, t, u == 0 && v == 10 ? CART_FLOOR : CART_WALL);
    }
}
