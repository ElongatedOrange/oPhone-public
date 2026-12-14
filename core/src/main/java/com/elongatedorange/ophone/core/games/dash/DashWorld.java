package com.elongatedorange.ophone.core.games.dash;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Random;

public final class DashWorld {
    public static final float BIOME_MIN = 500f;
    public static final float BIOME_MAX = 800f;
    public static final float NETHER_EVERY = 3000f;
    public static final float NETHER_LENGTH = 600f;
    public static final float START_TUNNEL = 40f;
    public static final float GATEWAY_LENGTH = 8f;
    public static final float PORTAL_LENGTH = 6f;
    public static final float MINESHAFT_MIN = 80f;
    public static final float MINESHAFT_MAX = 150f;
    public static final float VILLAGE_STREET_MIN = 60f;
    public static final float VILLAGE_STREET_MAX = 120f;
    public static final float TEMPLE_PASS = 24f;
    public static final float RAVINE_BRIDGE_MIN = 40f;
    public static final float RAVINE_BRIDGE_MAX = 80f;
    public static final float RAVINE_CHANCE = 0.5f;
    public static final float SET_PIECE_MARGIN = 30f;
    public static final float TRACK_CLEAR_X = 3.0f;
    public static final float TUNNEL_COVER = 7.5f;
    public static final float PORTAL_COVER = 9f;
    public static final float ELYTRA_REACH = DashGame.LANDING_AHEAD + DashGame.MAX_SPEED_AFTER_NETHER
            * (DashLoadout.ELYTRA_TICKS + DashLoadout.ELYTRA_TICKS_A_LEVEL * (DashLoadout.MAX_LEVEL - 1));

    private static final float LOOKAHEAD = PORTAL_LENGTH + 2f;
    private static final long WORLD_SALT = 0x5DEECE66DA11CE5BL;

    public record Region(Biome biome, float from, float to) {}

    public record SetPiece(Kind kind, float from, float to, float cover) {
        public enum Kind {
            START_TUNNEL, GATEWAY, PORTAL_IN, PORTAL_OUT,
            VILLAGE_STREET, TEMPLE_PASS, RAVINE_BRIDGE, MINESHAFT
        }
    }

    private final long seed;
    private final Random rng;
    private final List<Region> regions = new ArrayList<>();
    private final List<SetPiece> pieces = new ArrayList<>();
    private final List<Biome> bag = new ArrayList<>();
    private Biome lastOverworld;
    private float resetAt;
    private boolean portalOutPending;
    private float firstExitEnd = -1f;

    public DashWorld(long seed) {
        this.seed = seed;
        this.rng = new Random(seed ^ WORLD_SALT);
        pieces.add(new SetPiece(SetPiece.Kind.START_TUNNEL, 0f, START_TUNNEL, TUNNEL_COVER));
    }

    private DashWorld() {
        this.seed = 0L;
        this.rng = null;
        regions.add(new Region(Biome.PLAINS, 0f, Float.POSITIVE_INFINITY));
        firstExitEnd = Float.POSITIVE_INFINITY;
    }

    public static DashWorld flat() {
        return new DashWorld();
    }

    public long seed() {
        return seed;
    }

    public Biome biomeAt(float d) {
        return regionAt(d).biome();
    }

    public Region regionAt(float d) {
        float x = clamp(d);
        extendTo(x);
        int lo = 0;
        int hi = regions.size() - 1;
        while (lo < hi) {
            int mid = (lo + hi) >>> 1;
            if (regions.get(mid).to() <= x) lo = mid + 1;
            else hi = mid;
        }
        return regions.get(lo);
    }

    public List<SetPiece> setPieces(float from, float to) {
        check(from);
        float end = clamp(to);
        extendTo(end);
        List<SetPiece> out = new ArrayList<>();
        int lo = 0;
        int hi = pieces.size();
        while (lo < hi) {
            int mid = (lo + hi) >>> 1;
            if (pieces.get(mid).to() <= from) lo = mid + 1;
            else hi = mid;
        }
        for (int i = lo; i < pieces.size() && pieces.get(i).from() < to; i++) out.add(pieces.get(i));
        return out;
    }

    public float coverAt(float d) {
        float x = clamp(d);
        extendTo(x);
        int lo = 0;
        int hi = pieces.size();
        while (lo < hi) {
            int mid = (lo + hi) >>> 1;
            if (pieces.get(mid).from() <= x) lo = mid + 1;
            else hi = mid;
        }
        if (lo == 0) return Float.POSITIVE_INFINITY;
        SetPiece p = pieces.get(lo - 1);
        return x < p.to() ? p.cover() : Float.POSITIVE_INFINITY;
    }

    public float firstExitPortalEnd() {
        while (firstExitEnd < 0f) addNext();
        return firstExitEnd;
    }

    private static void check(float d) {
        if (!Float.isFinite(d)) throw new IllegalArgumentException("distance must be finite: " + d);
    }

    private static float clamp(float d) {
        check(d);
        return Math.max(0f, d);
    }

    private void extendTo(float d) {
        if (rng == null) return;
        float reach = d + LOOKAHEAD;
        while (regions.isEmpty() || regions.get(regions.size() - 1).to() <= reach) addNext();
    }

    private void addNext() {
        float start = regions.isEmpty() ? 0f : regions.get(regions.size() - 1).to();
        boolean first = regions.isEmpty();
        if (!first && !portalOutPending && start - resetAt >= NETHER_EVERY) {
            pieces.add(new SetPiece(SetPiece.Kind.PORTAL_IN, start - PORTAL_LENGTH, start, PORTAL_COVER));
            regions.add(new Region(Biome.NETHER, start, start + NETHER_LENGTH));
            portalOutPending = true;
            return;
        }
        Biome biome = nextBiome();
        float end = start + BIOME_MIN + rng.nextFloat() * (BIOME_MAX - BIOME_MIN);
        regions.add(new Region(biome, start, end));
        if (portalOutPending) {
            pieces.add(new SetPiece(SetPiece.Kind.PORTAL_OUT, start, start + PORTAL_LENGTH, PORTAL_COVER));
            resetAt = start + PORTAL_LENGTH;
            if (firstExitEnd < 0f) firstExitEnd = resetAt;
            portalOutPending = false;
        } else if (!first) {
            float half = GATEWAY_LENGTH / 2f;
            pieces.add(new SetPiece(SetPiece.Kind.GATEWAY, start - half, start + half, Float.POSITIVE_INFINITY));
        }
        addRegionPiece(biome, start, end, first);
    }

    private void addRegionPiece(Biome biome, float start, float end, boolean first) {
        SetPiece.Kind kind;
        float min;
        float max;
        float cover = Float.POSITIVE_INFINITY;
        switch (biome) {
            case VILLAGE -> {
                kind = SetPiece.Kind.VILLAGE_STREET;
                min = VILLAGE_STREET_MIN;
                max = VILLAGE_STREET_MAX;
            }
            case DESERT -> {
                kind = SetPiece.Kind.TEMPLE_PASS;
                min = TEMPLE_PASS;
                max = TEMPLE_PASS;
            }
            case BADLANDS -> {
                kind = SetPiece.Kind.MINESHAFT;
                min = MINESHAFT_MIN;
                max = MINESHAFT_MAX;
                cover = TUNNEL_COVER;
            }
            default -> {
                if (rng.nextFloat() >= RAVINE_CHANCE) return;
                kind = SetPiece.Kind.RAVINE_BRIDGE;
                min = RAVINE_BRIDGE_MIN;
                max = RAVINE_BRIDGE_MAX;
            }
        }
        float length = min + rng.nextFloat() * (max - min);
        float lo = start + SET_PIECE_MARGIN;
        if (first) lo = Math.max(lo, START_TUNNEL);
        float hi = end - SET_PIECE_MARGIN - length;
        float from = lo + rng.nextFloat() * (hi - lo);
        pieces.add(new SetPiece(kind, from, from + length, cover));
    }

    private Biome nextBiome() {
        if (bag.isEmpty()) {
            Collections.addAll(bag, Biome.OVERWORLD);
            Collections.shuffle(bag, rng);
        }
        if (bag.get(0) == lastOverworld) Collections.swap(bag, 0, 1);
        lastOverworld = bag.remove(0);
        return lastOverworld;
    }
}
