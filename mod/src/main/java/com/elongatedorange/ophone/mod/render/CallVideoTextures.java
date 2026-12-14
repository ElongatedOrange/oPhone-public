package com.elongatedorange.ophone.mod.render;

import com.elongatedorange.ophone.mod.compat.Compat;
import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.renderpearl.api.textures.GpuTextureView;
import com.elongatedorange.ophone.core.call.VideoSink;
import com.elongatedorange.ophone.mod.OPhoneClient;
import java.nio.ByteBuffer;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import net.minecraft.client.renderer.texture.DynamicTexture;
import org.jspecify.annotations.Nullable;

public final class CallVideoTextures implements VideoSink {
    static final int MAX_SIDE = 1280;

    private final Map<UUID, Peer> peers = new HashMap<>();
    private final Set<UUID> broken = new HashSet<>();
    private boolean failureLogged;

    @Override
    public void frame(UUID peer, ByteBuffer rgba, int width, int height) {
        if (peer == null || rgba == null || broken.contains(peer) || width <= 0 || height <= 0
                || width > MAX_SIDE || height > MAX_SIDE || rgba.remaining() < width * height * 4) {
            return;
        }
        Peer p = peers.computeIfAbsent(peer, u -> new Peer());
        try {
            p.store(rgba, width, height);
        } catch (RuntimeException | OutOfMemoryError e) {
            fail(peer, e);
        }
    }

    public @Nullable GpuTextureView view(UUID peer) {
        Peer p = peers.get(peer);
        if (p == null) return null;
        try {
            return p.upload();
        } catch (RuntimeException e) {
            fail(peer, e);
            return null;
        }
    }

    @Override
    public void gone(UUID peer) {
        Peer p = peers.remove(peer);
        if (p != null) p.close();
        broken.remove(peer);
    }

    @Override
    public void clear() {
        peers.values().forEach(Peer::close);
        peers.clear();
        broken.clear();
    }

    public int size() {
        return peers.size();
    }

    public void close() {
        clear();
    }

    private void fail(UUID peer, Throwable e) {
        Peer p = peers.remove(peer);
        if (p != null) p.close();
        broken.add(peer);
        if (!failureLogged) {
            failureLogged = true;
            OPhoneClient.LOGGER.error("oPhone: a call video could not be shown and stays off for that player in this "
                    + "call; later failures are not logged", e);
        }
    }

    private static final class Peer {
        @Nullable NativeImage latest;
        @Nullable DynamicTexture texture;
        boolean dirty;

        void store(ByteBuffer rgba, int width, int height) {
            if (latest == null || latest.getWidth() != width || latest.getHeight() != height) {
                if (latest != null) latest.close();
                latest = null;
                latest = new NativeImage(NativeImage.Format.RGBA, width, height, false);
            }
            ByteBuffer src = rgba.duplicate();
            src.limit(src.position() + width * height * 4);
            Compat.pixelBytes(latest).put(src);
            dirty = true;
        }

        @Nullable GpuTextureView upload() {
            NativeImage frame = latest;
            if (dirty && frame != null) {
                dirty = false;
                int w = frame.getWidth(), h = frame.getHeight();
                if (texture == null || texture.getPixels().getWidth() != w || texture.getPixels().getHeight() != h) {
                    if (texture != null) texture.close();
                    texture = null;
                    texture = new DynamicTexture(() -> "oPhone call video", w, h, false);
                }
                Compat.pixelBytes(texture.getPixels()).put(Compat.pixelBytes(frame));
                texture.upload();
            }
            return texture == null ? null : texture.getTextureView();
        }

        void close() {
            if (texture != null) texture.close();
            texture = null;
            if (latest != null) latest.close();
            latest = null;
            dirty = false;
        }
    }
}
