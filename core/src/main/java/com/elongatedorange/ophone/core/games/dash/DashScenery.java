package com.elongatedorange.ophone.core.games.dash;

import static com.elongatedorange.ophone.core.games.dash.DashWorld.TRACK_CLEAR_X;

import com.elongatedorange.ophone.core.games.dash.DashWorld.SetPiece;
import com.elongatedorange.ophone.core.ui.scene.Box;
import com.elongatedorange.ophone.core.ui.scene.Mat4;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;

final class DashScenery {
    static final float SLOT = 4f;
    static final float SLOT_FROM_X = TRACK_CLEAR_X + 0.5f, SLOT_TO_X = 14f;
    static final float LOD_FAR = DashScene.FOG_START + 0.5f * (DashScene.FOG_END - DashScene.FOG_START);

    private static final float GROUND_Y = -DashModels.PX;
    private static final long SALT = 0x6A09E667F3BCC909L;
    private static final long GOLDEN = 0x9E3779B97F4A7C15L;
    private static final float POOL_FIRST_X =
            (float) Math.ceil(TRACK_CLEAR_X + DashProps.POOL_RIM + DashProps.POOL_HALF_X);
    private static final int POOL_PLACES = 10;

    enum Kind {
        OAK, BIRCH, FLOWERS, TALL_GRASS,
        HOUSE, HAY, WELL,
        CACTUS, DEAD_BUSH, RUBBLE,
        SPRUCE, SNOW_LAYER,
        JUNGLE_TREE, BUSH, MELON,
        MESA,
        NETHER_SPIRE, GLOWSTONE, CRIMSON_FUNGUS, LAVA_POOL
    }

    record Prop(Kind kind, float x, float z) {}

    private record Choice(float fill, Kind[] kinds, int[] weights, int total) {
        static Choice of(float fill, Kind[] kinds, int[] weights) {
            if (kinds.length != weights.length || kinds.length == 0) throw new IllegalArgumentException("a weight a kind");
            int total = 0;
            for (int w : weights) total += w;
            return new Choice(fill, kinds.clone(), weights.clone(), total);
        }

        Kind pick(float u) {
            float at = u * total;
            for (int i = 0; i < kinds.length - 1; i++) {
                at -= weights[i];
                if (at < 0f) return kinds[i];
            }
            return kinds[kinds.length - 1];
        }
    }

    private static final Map<Biome, Choice> CHOICES = new EnumMap<>(Biome.class);

    static {
        CHOICES.put(Biome.PLAINS, Choice.of(0.8f,
                new Kind[] {Kind.OAK, Kind.BIRCH, Kind.FLOWERS, Kind.TALL_GRASS}, new int[] {3, 2, 3, 3}));
        CHOICES.put(Biome.VILLAGE, Choice.of(0.7f, new Kind[] {Kind.HOUSE, Kind.HAY, Kind.WELL}, new int[] {4, 2, 1}));
        CHOICES.put(Biome.DESERT, Choice.of(0.55f,
                new Kind[] {Kind.CACTUS, Kind.DEAD_BUSH, Kind.RUBBLE}, new int[] {4, 3, 2}));
        CHOICES.put(Biome.SNOWY_TAIGA, Choice.of(0.85f, new Kind[] {Kind.SPRUCE, Kind.SNOW_LAYER}, new int[] {5, 2}));
        CHOICES.put(Biome.JUNGLE, Choice.of(0.95f,
                new Kind[] {Kind.JUNGLE_TREE, Kind.BUSH, Kind.MELON}, new int[] {5, 3, 1}));
        CHOICES.put(Biome.BADLANDS, Choice.of(0.6f, new Kind[] {Kind.MESA, Kind.DEAD_BUSH}, new int[] {3, 2}));
        CHOICES.put(Biome.NETHER, Choice.of(0.7f,
                new Kind[] {Kind.NETHER_SPIRE, Kind.GLOWSTONE, Kind.CRIMSON_FUNGUS, Kind.LAVA_POOL}, new int[] {3, 1, 3, 2}));
    }

    private static final List<Box>[][][] MODELS = models();
    private static final float[][][] REACH = new float[Kind.values().length][2][];
    private static final float MOST_Z;
    static final float MOST_FORWARD;
    static final float MOST_BACK;
    static final float TALLEST, WIDEST;

    static {
        float most = 0f, forward = 0f, backMost = 0f, tallest = 0f, across = 0f;
        for (Kind k : Kind.values()) {
            for (int s = 0; s < 2; s++) {
                float[] near = DashModels.bounds(MODELS[k.ordinal()][s][0]), far = DashModels.bounds(MODELS[k.ordinal()][s][1]);
                float inward = s == 0 ? -Math.min(near[0], far[0]) : Math.max(near[3], far[3]);
                float back = -Math.min(near[2], far[2]), ahead = Math.max(near[5], far[5]);
                REACH[k.ordinal()][s] = new float[] {inward, back, ahead};
                most = Math.max(most, Math.max(back, ahead));
                forward = Math.max(forward, ahead);
                backMost = Math.max(backMost, back);
                tallest = Math.max(tallest, Math.max(near[4], far[4]));
                across = Math.max(across, Math.max(Math.max(-near[0], near[3]), Math.max(-far[0], far[3])));
            }
        }
        MOST_Z = most;
        MOST_FORWARD = forward;
        MOST_BACK = backMost;
        TALLEST = GROUND_Y + tallest;
        WIDEST = Math.max(SLOT_TO_X, POOL_FIRST_X + POOL_PLACES) + across;
    }

    private final long salted;

    DashScenery(long seed) {
        this.salted = mix(seed ^ SALT);
    }

    @SuppressWarnings("unchecked")
    private static List<Box>[][][] models() {
        List<Box>[][][] out = new List[Kind.values().length][2][2];
        for (Kind k : Kind.values()) {
            for (int s = 0; s < 2; s++) {
                for (int lod = 0; lod < 2; lod++) out[k.ordinal()][s][lod] = DashProps.model(k, s == 0 ? 1 : -1, lod == 1);
            }
        }
        return out;
    }

    static List<Box> model(Kind kind, int side, boolean far) {
        return MODELS[kind.ordinal()][side > 0 ? 0 : 1][far ? 1 : 0];
    }

    static float slotZ(long slot, int side) {
        return slot * SLOT + (side > 0 ? 0f : SLOT / 2);
    }

    Prop propAt(DashWorld world, long slot, int side) {
        float z = slotZ(slot, side);
        return choose(world, slot, side, world.setPieces(Math.max(0f, z - MOST_Z - 1f), Math.max(0f, z + MOST_Z + 1f)));
    }

    void slots(DashWorld world, float from, float to, List<Prop> out) {
        List<SetPiece> pieces = world.setPieces(Math.max(0f, from - MOST_Z - 1f), Math.max(0f, to + MOST_Z + 1f));
        for (int side = 1; side >= -1; side -= 2) {
            for (long slot = first(from, side), last = last(to, side); slot <= last; slot++) {
                Prop p = choose(world, slot, side, pieces);
                if (p != null) out.add(p);
            }
        }
    }

    void props(DashWorld world, float from, float to, float runnerZ, List<Box> out) {
        List<Prop> props = new ArrayList<>();
        slots(world, from, to, props);
        place(props, runnerZ, out);
    }

    static void place(List<Prop> props, float runnerZ, List<Box> out) {
        for (int i = 0, n = props.size(); i < n; i++) {
            Prop p = props.get(i);
            float z = p.z() - runnerZ;
            place(Mat4.translation(p.x(), GROUND_Y, z), model(p.kind(), p.x() > 0 ? 1 : -1, z > LOD_FAR), out);
        }
    }

    static List<Prop> pools(List<Prop> props) {
        List<Prop> out = null;
        for (int i = 0, n = props.size(); i < n; i++) {
            Prop p = props.get(i);
            if (p.kind() != Kind.LAVA_POOL) continue;
            if (out == null) out = new ArrayList<>();
            out.add(p);
        }
        return out == null ? List.of() : out;
    }

    static boolean poolCovers(List<Prop> pools, float at, float x) {
        for (int i = 0, n = pools.size(); i < n; i++) {
            Prop p = pools.get(i);
            if (Math.abs(at - p.z()) < DashProps.POOL_HALF_Z && Math.abs(x - p.x()) < DashProps.POOL_HALF_X) return true;
        }
        return false;
    }

    private static long first(float from, int side) {
        return (long) Math.ceil((from - slotZ(0, side)) / SLOT);
    }

    private static long last(float to, int side) {
        return (long) Math.floor((to - slotZ(0, side)) / SLOT);
    }

    private Prop choose(DashWorld world, long slot, int side, List<SetPiece> pieces) {
        float z = slotZ(slot, side);
        if (z < 0f) return null;
        Choice choice = CHOICES.get(world.biomeAt(z));
        long h = mix(salted ^ mix(2 * slot + (side > 0 ? 0 : 1)));
        if (unit(h, 0) >= choice.fill()) return null;
        Kind kind = choice.pick(unit(h, 1));
        float[] reach = REACH[kind.ordinal()][side > 0 ? 0 : 1];
        for (int i = 0, n = pieces.size(); i < n; i++) {
            SetPiece piece = pieces.get(i);
            float pad = DashSetPieces.pad(piece.kind());
            if (piece.from() - pad <= z + reach[2] && piece.to() + pad >= z - reach[1]) return null;
        }
        float x = kind == Kind.LAVA_POOL
                ? POOL_FIRST_X + (int) (unit(h, 2) * POOL_PLACES)
                : Math.max(SLOT_FROM_X + unit(h, 2) * (SLOT_TO_X - SLOT_FROM_X), TRACK_CLEAR_X + reach[0]);
        return new Prop(kind, side * x, z);
    }

    private static void place(Mat4 root, List<Box> local, List<Box> out) {
        Mat4 from = null, to = null;
        for (int i = 0, n = local.size(); i < n; i++) {
            Box b = local.get(i);
            if (b.transform() != from) {
                from = b.transform();
                to = from == Mat4.IDENTITY ? root : root.times(from);
            }
            out.add(new Box(b.from(), b.to(), to, b.faces()));
        }
    }

    private static float unit(long h, int k) {
        return (mix(h + k * GOLDEN) >>> 40) * 0x1.0p-24f;
    }

    private static long mix(long z) {
        z = (z ^ (z >>> 30)) * 0xBF58476D1CE4E5B9L;
        z = (z ^ (z >>> 27)) * 0x94D049BB133111EBL;
        return z ^ (z >>> 31);
    }
}
