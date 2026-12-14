package com.elongatedorange.ophone.core.maps;

import java.util.Arrays;

public final class SurfaceGrid {
    public static final int CHUNKS = 10;
    public static final int SIZE = CHUNKS * 16;
    public static final int SLOTS = CHUNKS * CHUNKS;
    public static final int WANTED_TICKS = 20;
    public static final int RESAMPLE_TICKS = 100;
    public static final int ABSENT_RETRY_TICKS = 20;
    public static final int UPLOAD_TICKS = 10;
    public static final int FLAT = 0xFF1C1F24;

    private static final int PIXELS = SIZE * SIZE;
    private static final int NO_HEIGHT = Integer.MIN_VALUE;
    private static final int[] BRIGHTNESS = {158, 190, 220, 238, 255};

    private int[] pixels = new int[PIXELS];
    private int[] colours = new int[PIXELS];
    private int[] heights = new int[PIXELS];
    private long[] dueAt = new long[SLOTS];
    private boolean[] filled = new boolean[SLOTS];
    private int[] sparePixels = new int[PIXELS];
    private int[] spareColours = new int[PIXELS];
    private int[] spareHeights = new int[PIXELS];
    private long[] spareDueAt = new long[SLOTS];
    private boolean[] spareFilled = new boolean[SLOTS];

    private boolean centred;
    private int originChunkX;
    private int originChunkZ;
    private boolean everWanted;
    private long wantedAt;
    private boolean changed = true;
    private boolean everUploaded;
    private long uploadedAt;

    public SurfaceGrid() {
        reset(pixels, colours, heights, dueAt, filled);
    }

    public void wanted(long now) {
        everWanted = true;
        wantedAt = now;
    }

    public boolean active(long now) {
        return everWanted && now - wantedAt <= WANTED_TICKS;
    }

    public boolean takeUpload(long now) {
        if (!changed || (everUploaded && now - uploadedAt < UPLOAD_TICKS)) {
            return false;
        }
        changed = false;
        everUploaded = true;
        uploadedAt = now;
        return true;
    }

    public void recentre(double x, double z) {
        if (!Double.isFinite(x) || !Double.isFinite(z)) {
            return;
        }
        int cx = (int) Math.clamp(Math.round(x / 16.0), -3_000_000L, 3_000_000L) - CHUNKS / 2;
        int cz = (int) Math.clamp(Math.round(z / 16.0), -3_000_000L, 3_000_000L) - CHUNKS / 2;
        if (!centred) {
            centred = true;
            originChunkX = cx;
            originChunkZ = cz;
            return;
        }
        if (cx == originChunkX && cz == originChunkZ) {
            return;
        }
        move(cx - originChunkX, cz - originChunkZ);
        originChunkX = cx;
        originChunkZ = cz;
        changed = true;
    }

    public int originX() {
        return originChunkX * 16;
    }

    public int originZ() {
        return originChunkZ * 16;
    }

    public int chunkX(int slot) {
        return slot < 0 || slot >= SLOTS ? 0 : originChunkX + slot % CHUNKS;
    }

    public int chunkZ(int slot) {
        return slot < 0 || slot >= SLOTS ? 0 : originChunkZ + slot / CHUNKS;
    }

    public int nextDue(long now, double x, double z) {
        int best = -1;
        double bestDistance = Double.MAX_VALUE;
        for (int slot = 0; slot < SLOTS; slot++) {
            if (dueAt[slot] > now) {
                continue;
            }
            double dx = (originChunkX + slot % CHUNKS) * 16 + 8 - x;
            double dz = (originChunkZ + slot / CHUNKS) * 16 + 8 - z;
            double distance = dx * dx + dz * dz;
            if (distance < bestDistance) {
                bestDistance = distance;
                best = slot;
            }
        }
        return best;
    }

    public void put(int slot, int[] columnColours, int[] columnHeights, long now) {
        if (slot < 0 || slot >= SLOTS || columnColours == null || columnHeights == null
                || columnColours.length != 256 || columnHeights.length != 256) {
            return;
        }
        int first = firstPixel(slot);
        for (int z = 0; z < 16; z++) {
            for (int x = 0; x < 16; x++) {
                int colour = columnColours[x + 16 * z];
                int p = first + x + z * SIZE;
                if (colour >>> 24 == 0) {
                    colours[p] = 0;
                    heights[p] = NO_HEIGHT;
                } else {
                    colours[p] = colour | 0xFF000000;
                    heights[p] = columnHeights[x + 16 * z];
                }
            }
        }
        filled[slot] = true;
        dueAt[slot] = now + RESAMPLE_TICKS;
        shadeChunk(slot);
    }

    public void absent(int slot, long now) {
        if (slot < 0 || slot >= SLOTS) {
            return;
        }
        dueAt[slot] = now + ABSENT_RETRY_TICKS;
        if (!filled[slot]) {
            return;
        }
        filled[slot] = false;
        int first = firstPixel(slot);
        for (int z = 0; z < 16; z++) {
            Arrays.fill(colours, first + z * SIZE, first + z * SIZE + 16, 0);
            Arrays.fill(heights, first + z * SIZE, first + z * SIZE + 16, NO_HEIGHT);
        }
        shadeChunk(slot);
    }

    public void clear() {
        reset(pixels, colours, heights, dueAt, filled);
        changed = true;
        everUploaded = false;
    }

    public int[] pixels() {
        return pixels;
    }

    public static int shade(int argb, int stepUpFromNorth) {
        int brightness = BRIGHTNESS[Math.clamp(stepUpFromNorth, -2, 2) + 2];
        int r = ((argb >> 16) & 0xFF) * brightness / 255;
        int g = ((argb >> 8) & 0xFF) * brightness / 255;
        int b = (argb & 0xFF) * brightness / 255;
        return 0xFF000000 | r << 16 | g << 8 | b;
    }

    private static int firstPixel(int slot) {
        return slot % CHUNKS * 16 + slot / CHUNKS * 16 * SIZE;
    }

    private void shadeChunk(int slot) {
        int first = firstPixel(slot);
        int rows = slot / CHUNKS < CHUNKS - 1 ? 17 : 16;
        for (int z = 0; z < rows; z++) {
            for (int p = first + z * SIZE, end = p + 16; p < end; p++) {
                int colour = colours[p];
                int shown;
                if (colour == 0) {
                    shown = FLAT;
                } else {
                    int north = p - SIZE;
                    int step = north >= 0 && heights[north] != NO_HEIGHT
                            ? (int) Math.clamp((long) heights[p] - heights[north], -2, 2) : 0;
                    shown = shade(colour, step);
                }
                if (pixels[p] != shown) {
                    pixels[p] = shown;
                    changed = true;
                }
            }
        }
    }

    private void move(int chunksEast, int chunksSouth) {
        reset(sparePixels, spareColours, spareHeights, spareDueAt, spareFilled);
        if (Math.abs((long) chunksEast) < CHUNKS && Math.abs((long) chunksSouth) < CHUNKS) {
            int across = CHUNKS - Math.abs(chunksEast);
            int fromX = Math.max(0, chunksEast);
            int toX = Math.max(0, -chunksEast);
            for (int toZ = 0; toZ < CHUNKS; toZ++) {
                int fromZ = toZ + chunksSouth;
                if (fromZ < 0 || fromZ >= CHUNKS) {
                    continue;
                }
                System.arraycopy(dueAt, fromX + fromZ * CHUNKS, spareDueAt, toX + toZ * CHUNKS, across);
                System.arraycopy(filled, fromX + fromZ * CHUNKS, spareFilled, toX + toZ * CHUNKS, across);
                for (int row = 0; row < 16; row++) {
                    int from = fromX * 16 + (fromZ * 16 + row) * SIZE;
                    int to = toX * 16 + (toZ * 16 + row) * SIZE;
                    System.arraycopy(pixels, from, sparePixels, to, across * 16);
                    System.arraycopy(colours, from, spareColours, to, across * 16);
                    System.arraycopy(heights, from, spareHeights, to, across * 16);
                }
            }
        }
        int[] p = pixels;
        pixels = sparePixels;
        sparePixels = p;
        int[] c = colours;
        colours = spareColours;
        spareColours = c;
        int[] h = heights;
        heights = spareHeights;
        spareHeights = h;
        long[] d = dueAt;
        dueAt = spareDueAt;
        spareDueAt = d;
        boolean[] f = filled;
        filled = spareFilled;
        spareFilled = f;
    }

    private static void reset(int[] pixels, int[] colours, int[] heights, long[] dueAt, boolean[] filled) {
        Arrays.fill(pixels, FLAT);
        Arrays.fill(colours, 0);
        Arrays.fill(heights, NO_HEIGHT);
        Arrays.fill(dueAt, Long.MIN_VALUE);
        Arrays.fill(filled, false);
    }
}
