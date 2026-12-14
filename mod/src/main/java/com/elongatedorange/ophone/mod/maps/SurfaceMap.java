package com.elongatedorange.ophone.mod.maps;

import com.mojang.renderpearl.api.textures.GpuTextureView;
import com.elongatedorange.ophone.core.maps.SurfaceGrid;
import com.elongatedorange.ophone.core.maps.WorldPos;
import com.elongatedorange.ophone.core.ui.CoverCrop;
import com.elongatedorange.ophone.mod.OPhoneClient;
import java.util.Optional;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientChunkCache;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.status.ChunkStatus;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.material.MapColor;
import org.jspecify.annotations.Nullable;

public final class SurfaceMap {
    private static final int NO_COLOUR = 0xFF8A9099;
    private static final int MAX_OVERHANG = 16;

    public record Picture(GpuTextureView view, CoverCrop.UvRect crop) {}

    public record Stats(long activeTicks, long totalNanos, long worstNanos, long chunks, long uploads) {}

    private final SurfaceGrid grid = new SurfaceGrid();
    private final int[] colours = new int[256];
    private final int[] heights = new int[256];
    private final int[] abgr = new int[SurfaceGrid.SIZE * SurfaceGrid.SIZE];
    private final BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos();

    private long now;
    private @Nullable ClientLevel level;
    private @Nullable WorldPos position;
    private @Nullable DynamicTexture texture;
    private int textureX, textureZ;
    private boolean broken;

    private long activeTicks, totalNanos, worstNanos, chunks, uploads;

    public @Nullable Picture picture(int blocksAcross, float boxW, float boxH) {
        grid.wanted(now);
        WorldPos at = position;
        DynamicTexture shown = texture;
        if (at == null || shown == null || !at.surface() || !(boxW > 0) || !(boxH > 0)) return null;
        double halfW = blocksAcross * Math.min(1.0, boxW / boxH) / 2;
        double halfH = blocksAcross * Math.min(1.0, boxH / boxW) / 2;
        double west = at.x() - halfW - textureX, east = at.x() + halfW - textureX;
        double north = at.z() - halfH - textureZ, south = at.z() + halfH - textureZ;
        double overhang = Math.max(Math.max(-west, east - SurfaceGrid.SIZE), Math.max(-north, south - SurfaceGrid.SIZE));
        if (!(overhang <= MAX_OVERHANG)) return null;
        float size = SurfaceGrid.SIZE;
        return new Picture(shown.getTextureView(), new CoverCrop.UvRect((float) (west / size), (float) (north / size),
                (float) (east / size), (float) (south / size)));
    }

    public void tick(Minecraft mc, Optional<WorldPos> where) {
        now++;
        try {
            ClientLevel current = mc.level;
            if (current != level) {
                level = current;
                broken = false;
                grid.clear();
                release();
            }
            position = where.orElse(null);
            WorldPos at = position;
            if (current == null || at == null || broken || !grid.active(now)) return;
            long start = System.nanoTime();
            if (at.surface()) {
                grid.recentre(at.x(), at.z());
                sampleOne(current, at);
                if (grid.takeUpload(now)) upload();
            }
            long took = System.nanoTime() - start;
            activeTicks++;
            totalNanos += took;
            worstNanos = Math.max(worstNanos, took);
        } catch (RuntimeException e) {
            broken = true;
            release();
            OPhoneClient.LOGGER.error("oPhone: the map picture failed and stays off until the world changes", e);
        }
    }

    public void close() {
        release();
    }

    public Stats stats() {
        return new Stats(activeTicks, totalNanos, worstNanos, chunks, uploads);
    }

    public void resetStats() {
        activeTicks = totalNanos = worstNanos = chunks = uploads = 0;
    }

    private void sampleOne(ClientLevel in, WorldPos at) {
        ClientChunkCache held = in.getChunkSource();
        for (int slot; (slot = grid.nextDue(now, at.x(), at.z())) >= 0; ) {
            LevelChunk chunk = held.getChunk(grid.chunkX(slot), grid.chunkZ(slot), ChunkStatus.FULL, false);
            if (chunk == null || !chunk.hasPrimedHeightmap(Heightmap.Types.WORLD_SURFACE)) {
                grid.absent(slot, now);
                continue;
            }
            read(chunk);
            grid.put(slot, colours, heights, now);
            chunks++;
            return;
        }
    }

    private void read(LevelChunk chunk) {
        Heightmap surface = chunk.getOrCreateHeightmapUnprimed(Heightmap.Types.WORLD_SURFACE);
        int minY = chunk.getMinY();
        int baseX = chunk.getPos().getMinBlockX(), baseZ = chunk.getPos().getMinBlockZ();
        for (int z = 0; z < 16; z++) {
            for (int x = 0; x < 16; x++) {
                int i = x + 16 * z;
                int top = surface.getFirstAvailable(x, z) - 1;
                heights[i] = top;
                if (top < minY) {
                    colours[i] = 0;
                    continue;
                }
                cursor.set(baseX + x, top, baseZ + z);
                BlockState state = chunk.getBlockState(cursor);
                if (state.isAir()) {
                    colours[i] = 0;
                    continue;
                }
                MapColor colour = state.getMapColor(chunk, cursor);
                colours[i] = colour == MapColor.NONE ? NO_COLOUR : 0xFF000000 | colour.col;
            }
        }
    }

    private void upload() {
        if (texture == null) {
            texture = new DynamicTexture(() -> "oPhone map", SurfaceGrid.SIZE, SurfaceGrid.SIZE, false);
        }
        int[] argb = grid.pixels();
        for (int i = 0; i < abgr.length; i++) {
            int c = argb[i];
            abgr[i] = (c & 0xFF00FF00) | (c & 0xFF) << 16 | (c >> 16) & 0xFF;
        }
        com.elongatedorange.ophone.mod.compat.Compat.putPixelsABGR(texture.getPixels(), abgr);
        texture.upload();
        textureX = grid.originX();
        textureZ = grid.originZ();
        uploads++;
    }

    private void release() {
        if (texture != null) texture.close();
        texture = null;
    }
}
