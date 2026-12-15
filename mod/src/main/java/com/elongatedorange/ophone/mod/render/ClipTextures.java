package com.elongatedorange.ophone.mod.render;

import com.elongatedorange.ophone.core.data.ClipFile;
import com.elongatedorange.ophone.core.ui.PixelFilter;
import com.elongatedorange.ophone.mod.OPhoneClient;
import com.elongatedorange.ophone.mod.compat.Compat;
import com.mojang.renderpearl.api.textures.GpuTextureView;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.file.Path;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.function.Function;
import javax.imageio.ImageIO;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.util.Util;
import org.jspecify.annotations.Nullable;

public final class ClipTextures {
    static final int MAX_SIDE = 1280;

    private final Function<String, Optional<Path>> files;
    private final boolean withSound;
    private @Nullable Player player;
    private boolean failureLogged;
    private long viewedNanos;

    public ClipTextures(Function<String, Optional<Path>> files) {
        this(files, true);
    }

    public ClipTextures(Function<String, Optional<Path>> files, boolean withSound) {
        this.files = files;
        this.withSound = withSound;
    }

    public @Nullable GpuTextureView view(String id, int frame) {
        return view(id, frame, null);
    }

    public @Nullable GpuTextureView view(String id, int frame, @Nullable PixelFilter filter) {
        Player p = player;
        if (p == null || !p.id.equals(id)) {
            if (p != null) p.close();
            p = new Player(id);
            player = p;
            open(p);
        }
        viewedNanos = System.nanoTime();
        p.filter = filter;
        p.want(frame);
        return p.texture == null ? null : p.texture.getTextureView();
    }

    public void releaseUnseenFor(long nanos) {
        if (player != null && System.nanoTime() - viewedNanos > nanos) close();
    }

    public void release(String id) {
        Player p = player;
        if (p != null && p.id.equals(id)) {
            p.close();
            player = null;
        }
    }

    public void close() {
        if (player != null) player.close();
        player = null;
    }

    private void open(Player p) {
        Optional<Path> path;
        try {
            path = files.apply(p.id);
        } catch (RuntimeException e) {
            path = Optional.empty();
        }
        if (path.isEmpty()) {
            p.broken = true;
            return;
        }
        Path file = path.get();
        CompletableFuture.supplyAsync(() -> {
            try {
                return ClipFile.Reader.open(file);
            } catch (IOException | RuntimeException e) {
                return null;
            }
        }, Util.ioPool()).whenComplete((reader, error) -> Minecraft.getInstance().schedule(() -> {
            if (p.closed || reader == null) {
                p.broken = true;
                closeQuietly(reader);
                return;
            }
            p.reader = reader;
            if (withSound) p.startSound();
            p.pump();
        }));
    }

    private static void closeQuietly(ClipFile.@Nullable Reader reader) {
        if (reader == null) return;
        try {
            reader.close();
        } catch (IOException e) {
            OPhoneClient.LOGGER.debug("oPhone: could not close a video", e);
        }
    }

    private void failed(Player p, Throwable e) {
        p.broken = true;
        if (!failureLogged) {
            failureLogged = true;
            OPhoneClient.LOGGER.warn("oPhone: a video could not be played; later failures are not logged", e);
        }
    }

    private record Decoded(int frame, int width, int height, byte[] rgba, @Nullable PixelFilter filter) {}

    private final class Player {
        final String id;
        ClipFile.@Nullable Reader reader;
        @Nullable DynamicTexture texture;
        @Nullable ClipAudio audio;
        int wanted;
        int shown = -1;
        @Nullable PixelFilter filter;
        @Nullable PixelFilter shownFilter;
        boolean decoding;
        boolean broken;
        boolean closed;

        Player(String id) {
            this.id = id;
        }

        void want(int frame) {
            wanted = Math.max(0, frame);
            ClipFile.Reader r = reader;
            ClipAudio a = audio;
            if (r != null && a != null) {
                a.sync(wanted, (long) wanted * r.microsPerFrame() / 1000, Minecraft.getInstance().options
                        .getFinalSoundSourceVolume(net.minecraft.sounds.SoundSource.MASTER));
            }
            pump();
        }

        void startSound() {
            ClipFile.Reader r = reader;
            if (r == null) return;
            CompletableFuture.supplyAsync(() -> {
                try {
                    return r.sound();
                } catch (IOException | RuntimeException e) {
                    return new short[0];
                }
            }, Util.ioPool()).whenComplete((pcm, error) -> Minecraft.getInstance().schedule(() -> {
                if (closed || pcm == null || !audible(pcm)) return;
                audio = new ClipAudio(pcm);
            }));
        }

        private static boolean audible(short[] pcm) {
            for (short s : pcm) {
                if (s != 0) return true;
            }
            return false;
        }

        void pump() {
            ClipFile.Reader r = reader;
            if (r == null || decoding || broken || closed || r.frames() == 0) return;
            int frame = Math.min(wanted, r.frames() - 1);
            PixelFilter look = filter;
            if (frame == shown && look == shownFilter) return;
            decoding = true;
            CompletableFuture.supplyAsync(() -> decode(r, frame, look), Util.backgroundExecutor())
                    .whenComplete((decoded, error) -> Minecraft.getInstance().schedule(() -> {
                        decoding = false;
                        if (closed) return;
                        if (decoded == null) {
                            failed(this, error != null ? error : new IOException("frame " + frame + " unreadable"));
                            return;
                        }
                        try {
                            show(decoded);
                        } catch (RuntimeException | OutOfMemoryError e) {
                            failed(this, e);
                            return;
                        }
                        pump();
                    }));
        }

        void show(Decoded d) {
            if (texture == null || texture.getPixels().getWidth() != d.width()
                    || texture.getPixels().getHeight() != d.height()) {
                if (texture != null) texture.close();
                texture = null;
                texture = new DynamicTexture(() -> "oPhone video", d.width(), d.height(), false);
            }
            Compat.pixelBytes(texture.getPixels()).put(0, d.rgba());
            texture.upload();
            shown = d.frame();
            shownFilter = d.filter();
        }

        void close() {
            closed = true;
            if (audio != null) audio.close();
            audio = null;
            if (texture != null) texture.close();
            texture = null;
            closeQuietly(reader);
            reader = null;
        }
    }

    private static @Nullable Decoded decode(ClipFile.Reader reader, int frame, @Nullable PixelFilter filter) {
        try {
            BufferedImage image = ImageIO.read(new ByteArrayInputStream(reader.frame(frame)));
            if (image == null) return null;
            int w = image.getWidth(), h = image.getHeight();
            if (w <= 0 || h <= 0 || w > MAX_SIDE || h > MAX_SIDE) return null;
            int[] row = new int[w];
            byte[] rgba = new byte[w * h * 4];
            for (int y = 0, p = 0; y < h; y++) {
                image.getRGB(0, y, w, 1, row, 0, w);
                for (int x = 0; x < w; x++, p += 4) {
                    int argb = filter == null ? row[x] : filter.apply(row[x]);
                    rgba[p] = (byte) (argb >> 16);
                    rgba[p + 1] = (byte) (argb >> 8);
                    rgba[p + 2] = (byte) argb;
                    rgba[p + 3] = (byte) 0xFF;
                }
            }
            return new Decoded(frame, w, h, rgba, filter);
        } catch (IOException | RuntimeException e) {
            return null;
        }
    }
}
