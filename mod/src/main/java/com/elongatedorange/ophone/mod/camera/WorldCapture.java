package com.elongatedorange.ophone.mod.camera;

import com.elongatedorange.ophone.mod.compat.CameraPass;
import com.elongatedorange.ophone.mod.compat.Gpu;
import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.renderpearl.api.buffers.GpuBuffer;
import com.mojang.renderpearl.api.device.GpuDevice;
import com.mojang.renderpearl.api.pipeline.RenderPipeline;
import com.mojang.renderpearl.api.textures.GpuTexture;
import com.mojang.renderpearl.api.textures.GpuTextureView;
import com.elongatedorange.ophone.core.os.DistinctFailures;
import com.elongatedorange.ophone.core.ui.ImageRef.Feed;
import com.elongatedorange.ophone.mod.OPhoneClient;
import com.elongatedorange.ophone.mod.mixin.NativeImageAccessor;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.channels.Channels;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Consumer;
import net.minecraft.client.Minecraft;
import net.minecraft.util.Util;
import org.jspecify.annotations.Nullable;

public final class WorldCapture {
    public static final int LIVE_WIDTH = 360, LIVE_HEIGHT = 640;
    public static final int PHOTO_WIDTH = 1080, PHOTO_HEIGHT = 1920;
    static final long LIVE_INTERVAL_MS = 50;
    static final long CAPTURE_TIMEOUT_MS = 5000;

    private static final RenderPipeline BLIT = Gpu.blitPipeline("camera_blit", "core/camera_crop");

    private static final RenderPipeline STREAM_BLIT = Gpu.blitPipeline("camera_stream", "core/camera_stream");

    public static final int STREAM_MAX_IN_FLIGHT = 2;
    static final long STREAM_LATE_NS = 250_000_000L;
    static final long STREAM_STUCK_NS = 4 * STREAM_LATE_NS;
    static final long LIVE_IDLE_MS = 1000;

    private static @Nullable Feed passFeed;

    private final Map<Feed, LiveFeed> live = new EnumMap<>(Feed.class);
    private final Map<Feed, CaptureJob> captures = new EnumMap<>(Feed.class);
    private final List<CaptureJob> outstanding = new ArrayList<>();
    private final DistinctFailures failures = new DistinctFailures();
    private @Nullable VideoStream stream;
    private @Nullable StreamSpec failedStream;
    private long failedAtNs;
    static final long STREAM_RETRY_NS = 3_000_000_000L;
    private @Nullable Object lastLevel;
    private final List<VideoStream> draining = new ArrayList<>();
    private final List<GpuBuffer> abandoned = new ArrayList<>();
    private boolean hadLevel;
    private final StreamStats stats = new StreamStats();
    private long frames;
    private final long[] liveDraws = new long[Feed.values().length];

    public static @Nullable Feed passFeed() {
        return passFeed;
    }

    public static boolean inCameraPass() {
        return passFeed != null;
    }

    public void requestLive(Feed feed) {
        LiveFeed f = live.computeIfAbsent(feed, k -> new LiveFeed());
        f.requested = true;
        f.askedMs = Util.getMillis();
    }

    public @Nullable GpuTextureView liveTexture(Feed feed) {
        LiveFeed f = live.get(feed);
        return f != null && f.hasImage ? f.view : null;
    }

    public void capturePng(Feed feed, Consumer<Optional<byte[]>> result) {
        CaptureJob job = new CaptureJob(result, Util.getMillis());
        outstanding.add(job);
        CaptureJob superseded = captures.put(feed, job);
        if (superseded != null) superseded.complete(Optional.empty());
    }

    public void requestStream(Feed feed, int width, int height, int fps, Consumer<ByteBuffer> frames) {
        if (width <= 0 || height <= 0 || fps <= 0) throw new IllegalArgumentException("bad stream " + width + "x" + height + "@" + fps);
        StreamSpec spec = new StreamSpec(feed, width, height, fps);
        VideoStream s = stream;
        if (s != null && s.spec.equals(spec)) {
            s.frames = frames;
            return;
        }
        if (spec.equals(failedStream) && System.nanoTime() - failedAtNs < STREAM_RETRY_NS) return;
        failedStream = null;
        releaseStream();
        stream = new VideoStream(spec, frames);
    }

    private void restartStreamForNewWorld() {
        failedStream = null;
        VideoStream s = stream;
        if (s == null) return;
        releaseStream();
        stream = new VideoStream(s.spec, s.frames);
    }

    public void stopStream() {
        failedStream = null;
        releaseStream();
    }

    public @Nullable StreamSpec streamSpec() {
        VideoStream s = stream;
        return s == null ? null : s.spec;
    }

    public StreamStats streamStats() {
        return stats;
    }

    public long frames() {
        return frames;
    }

    public long liveDraws(Feed feed) {
        return liveDraws[feed.ordinal()];
    }

    public void tick() {
        long now = Util.getMillis();
        outstanding.removeIf(job -> {
            if (!job.isDone() && now - job.requestedMs > CAPTURE_TIMEOUT_MS) {
                captures.values().remove(job);
                job.complete(Optional.empty());
            }
            return job.isDone();
        });
    }

    public void beforeFrame(Minecraft mc, boolean advanceGameTime) {
        frames++;
        boolean hasLevel = mc.level != null;
        if (hadLevel && !hasLevel) releaseLiveFeeds(Long.MAX_VALUE);
        hadLevel = hasLevel;
        if (mc.level != lastLevel) {
            lastLevel = mc.level;
            restartStreamForNewWorld();
        }
        if (captures.isEmpty() && stream == null && live.values().stream().noneMatch(f -> f.requested)) return;
        if (!levelShowing(mc, advanceGameTime)) {
            live.values().forEach(f -> f.requested = false);
            failAll();
            return;
        }
        boolean rearInMainView = rearInMainView(mc);
        long now = Util.getMillis();
        for (Feed feed : Feed.values()) {
            CaptureJob job = captures.remove(feed);
            boolean inMainView = feed == Feed.REAR && rearInMainView;
            boolean viewfinder = !inMainView && takeLiveRequest(mc, feed, now);
            boolean streamFrame = !inMainView && streamSlot(mc, feed);
            boolean refreshLive = viewfinder || streamFrame;
            if (job == null && !refreshLive) continue;
            try {
                renderCameraPass(mc, feed);
                publish(mc.gameRenderer.mainRenderTarget(), feed, refreshLive, streamFrame, job, now);
            } catch (RuntimeException | LinkageError e) {
                failed("drawing the " + feed + " camera", e);
                if (job != null) job.complete(Optional.empty());
                if (streamFrame) streamFailed();
            }
        }
    }

    public void afterMainLevel(Minecraft mc) {
        if (inCameraPass() || mc.gameRenderer.mainCamera().isPanoramicMode() || !rearInMainView(mc)) return;
        long now = Util.getMillis();
        boolean viewfinder = takeLiveRequest(mc, Feed.REAR, now);
        boolean streamFrame = streamSlot(mc, Feed.REAR);
        if (!viewfinder && !streamFrame) return;
        try {
            publish(mc.gameRenderer.mainRenderTarget(), Feed.REAR, true, streamFrame, null, now);
        } catch (RuntimeException | LinkageError e) {
            failed("copying the rear camera", e);
            if (streamFrame) streamFailed();
        }
    }

    private static boolean levelShowing(Minecraft mc, boolean advanceGameTime) {
        return advanceGameTime && mc.isGameLoadFinished() && mc.level != null && mc.player != null
                && mc.getCameraEntity() == mc.player && !mc.getWindow().isIconified()
                && CameraPass.levelRendered(mc)
                && mc.gameRenderer.mainCamera().isInitialized();
    }

    private static boolean rearInMainView(Minecraft mc) {
        return OPhoneClient.cameraZoom().zoom(Feed.REAR) == 1f && mc.options.getCameraType().isFirstPerson() && mc.player != null && mc.getCameraEntity() == mc.player
                && !mc.gameRenderer.mainCamera().isDetached();
    }

    private boolean takeLiveRequest(Minecraft mc, Feed feed, long now) {
        LiveFeed f = live.get(feed);
        if (f == null || !f.requested) return false;
        f.requested = false;
        return !streaming(mc, feed) && now - f.lastDrawnMs >= LIVE_INTERVAL_MS;
    }

    private boolean streaming(Minecraft mc, Feed feed) {
        VideoStream s = stream;
        return s != null && s.spec.feed() == feed && !mc.isPaused();
    }

    private boolean streamSlot(Minecraft mc, Feed feed) {
        return streaming(mc, feed) && stream.due(System.nanoTime());
    }

    private static void renderCameraPass(Minecraft mc, Feed feed) {
        passFeed = feed;
        try {
            CameraPass.render(mc);
        } finally {
            passFeed = null;
        }
    }

    private void publish(RenderTarget source, Feed feed, boolean refreshLive, boolean streamFrame,
                         @Nullable CaptureJob job, long now) {
        GpuTextureView cropped = source.getColorTextureView();
        if (cropped == null) throw new IllegalStateException("main target has no colour texture");
        GpuDevice device = RenderSystem.getDevice();
        if (refreshLive) {
            LiveFeed f = live.computeIfAbsent(feed, k -> new LiveFeed());
            if (f.view == null) {
                f.texture = Gpu.createColorTexture("oPhone " + feed + " feed", LIVE_WIDTH, LIVE_HEIGHT);
                f.view = device.createTextureView(f.texture);
            }
            blit(BLIT, cropped, f.view);
            f.hasImage = true;
            f.lastDrawnMs = now;
            liveDraws[feed.ordinal()]++;
            if (streamFrame) sendStreamFrame(f.view);
        }
        if (job != null) {
            GpuTexture photo = Gpu.createColorTexture("oPhone photo", PHOTO_WIDTH, PHOTO_HEIGHT);
            GpuTextureView photoView = device.createTextureView(photo);
            try {
                blit(BLIT, cropped, photoView);
            } catch (RuntimeException e) {
                photoView.close();
                photo.close();
                throw e;
            }
            readBack(photo, photoView, job);
        }
    }

    private static void blit(RenderPipeline pipeline, GpuTextureView from, GpuTextureView to) {
        Gpu.blit(pipeline, from, to);
    }

    private void readBack(GpuTexture photo, GpuTextureView photoView, CaptureJob job) {
        GpuBuffer buffer = Gpu.createReadBuffer("oPhone photo read-back", photo);
        Gpu.copyToBuffer(photo, buffer, () -> {
            int[] pixels = null;
            try {
                int[] read = new int[PHOTO_WIDTH * PHOTO_HEIGHT];
                Gpu.read(buffer, data -> data.asIntBuffer().get(read));
                pixels = read;
            } catch (RuntimeException e) {
                failed("reading back a photo", e);
            } finally {
                buffer.close();
                photoView.close();
                photo.close();
            }
            if (pixels == null) {
                job.complete(Optional.empty());
                return;
            }
            int[] rows = pixels;
            CompletableFuture.supplyAsync(() -> encodePng(rows), Util.ioPool())
                    .whenComplete((png, error) -> {
                        if (error != null) {
                            OPhoneClient.LOGGER.warn("oPhone: could not encode a photo", error);
                        }
                        job.complete(Optional.ofNullable(png));
                    });
        });
    }

    private static byte[] encodePng(int[] abgr) {
        try (NativeImage image = new NativeImage(PHOTO_WIDTH, PHOTO_HEIGHT, false)) {
            for (int y = 0; y < PHOTO_HEIGHT; y++) {
                for (int x = 0; x < PHOTO_WIDTH; x++) {
                    image.setPixelABGR(x, PHOTO_HEIGHT - y - 1, abgr[x + y * PHOTO_WIDTH] | 0xFF000000);
                }
            }
            ByteArrayOutputStream out = new ByteArrayOutputStream(4 << 20);
            if (!((NativeImageAccessor) (Object) image).ophone$writeToChannel(Channels.newChannel(out))) {
                throw new IOException("PNG encoder failed");
            }
            return out.toByteArray();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private void sendStreamFrame(GpuTextureView liveView) {
        VideoStream s = stream;
        if (s == null) return;
        long start = System.nanoTime();
        try {
            if (!giveUpStuckReadBacks(s, start)) return;
            int slot = s.freeSlot();
            if (slot < 0) {
                stats.skippedBusy++;
                return;
            }
            GpuDevice device = RenderSystem.getDevice();
            StreamSpec spec = s.spec;
            if (s.view == null) {
                s.texture = Gpu.createColorTexture("oPhone call camera", spec.width(), spec.height());
                s.view = device.createTextureView(s.texture);
            }
            blit(STREAM_BLIT, liveView, s.view);
            if (s.buffers[slot] == null) {
                s.buffers[slot] = Gpu.createReadBuffer("oPhone call camera read-back", s.texture);
            }
            long issuedNs = System.nanoTime();
            GpuBuffer buffer = s.buffers[slot];
            s.busy[slot] = true;
            s.issuedNs[slot] = issuedNs;
            s.inFlight++;
            try {
                Gpu.copyToBuffer(s.texture, buffer, () -> streamArrived(s, slot, buffer, issuedNs));
            } catch (RuntimeException | LinkageError e) {
                s.busy[slot] = false;
                s.inFlight--;
                throw e;
            }
            stats.issued++;
            stats.maxInFlight = Math.max(stats.maxInFlight, s.inFlight);
        } catch (RuntimeException | LinkageError e) {
            streamFailed("sending a call camera frame", e);
        } finally {
            stats.renderThreadNanos += System.nanoTime() - start;
        }
    }

    private boolean giveUpStuckReadBacks(VideoStream s, long now) {
        int stuck = 0;
        for (int i = 0; i < s.busy.length; i++) {
            if (s.busy[i] && now - s.issuedNs[i] > STREAM_STUCK_NS) {
                abandoned.add(s.buffers[i]);
                s.buffers[i] = null;
                s.busy[i] = false;
                s.inFlight--;
                stuck++;
            }
        }
        if (stuck == 0) return true;
        stats.abandoned += stuck;
        IllegalStateException e = new IllegalStateException("call camera read-backs did not complete within "
                + STREAM_STUCK_NS / 1_000_000 + " ms");
        if (++s.abandons > 1) {
            streamFailed("waiting for call camera read-backs", e);
            return false;
        }
        failed("waiting for call camera read-backs (given up; the stream goes on)", e);
        return true;
    }

    private void streamArrived(VideoStream s, int slot, GpuBuffer buffer, long issuedNs) {
        long start = System.nanoTime();
        try {
            if (s.buffers[slot] != buffer || !s.busy[slot]) {
                if (abandoned.remove(buffer)) buffer.close();
                return;
            }
            s.busy[slot] = false;
            s.inFlight--;
            if (s != stream) {
                s.freeIfIdle();
                if (s.inFlight == 0) draining.remove(s);
                stats.droppedStopped++;
                return;
            }
            if (start - issuedNs > STREAM_LATE_NS) {
                stats.droppedLate++;
                return;
            }
            int bytes = s.spec.width() * s.spec.height() * 4;
            Gpu.read(buffer, data -> {
                ByteBuffer frame = data.duplicate().order(ByteOrder.nativeOrder());
                frame.position(0).limit(bytes);
                s.frames.accept(frame);
            });
            stats.delivered++;
            stats.latencyNanos += start - issuedNs;
        } catch (RuntimeException | LinkageError e) {
            if (s == stream) streamFailed("reading back a call camera frame", e);
        } finally {
            stats.renderThreadNanos += System.nanoTime() - start;
        }
    }

    private void streamFailed(String what, Throwable e) {
        failed(what, e);
        streamFailed();
    }

    private void streamFailed() {
        VideoStream s = stream;
        if (s == null) return;
        stats.failures++;
        failedStream = s.spec;
        failedAtNs = System.nanoTime();
        releaseStream();
    }

    private void releaseStream() {
        VideoStream s = stream;
        stream = null;
        if (s == null) return;
        s.freeIfIdle();
        if (s.inFlight > 0) draining.add(s);
        releaseLiveFeeds(LIVE_IDLE_MS);
    }

    private void releaseLiveFeeds(long idleMs) {
        long now = Util.getMillis();
        live.entrySet().removeIf(e -> {
            LiveFeed f = e.getValue();
            boolean streamed = stream != null && stream.spec.feed() == e.getKey();
            if (streamed || now - f.askedMs <= idleMs) return false;
            f.free();
            return true;
        });
    }

    public void onResourceReload() {
        stopStream();
        releaseLiveFeeds(LIVE_IDLE_MS);
    }

    private void failAll() {
        for (CaptureJob job : captures.values()) job.complete(Optional.empty());
        captures.clear();
    }

    private void failed(String what, Throwable e) {
        if (failures.firstTime(e)) {
            OPhoneClient.LOGGER.error("oPhone: {} failed; repeats of this failure are not logged", what, e);
        }
    }

    public void close() {
        stopStream();
        failAll();
        for (CaptureJob job : outstanding) job.complete(Optional.empty());
        outstanding.clear();
        for (LiveFeed f : live.values()) f.free();
        live.clear();
        for (VideoStream s : draining) s.freeAll();
        draining.clear();
        for (GpuBuffer b : abandoned) b.close();
        abandoned.clear();
    }

    public record StreamSpec(Feed feed, int width, int height, int fps) {}

    public static final class StreamStats {
        public long issued, delivered, skippedBusy, droppedLate, droppedStopped, failures, abandoned;
        public int maxInFlight;
        public long renderThreadNanos;
        public long latencyNanos;
    }

    private static final class VideoStream {
        final StreamSpec spec;
        Consumer<ByteBuffer> frames;
        @Nullable GpuTexture texture;
        @Nullable GpuTextureView view;
        final GpuBuffer[] buffers = new GpuBuffer[STREAM_MAX_IN_FLIGHT];
        final boolean[] busy = new boolean[STREAM_MAX_IN_FLIGHT];
        final long[] issuedNs = new long[STREAM_MAX_IN_FLIGHT];
        int inFlight;
        int abandons;
        private long nextDueNs;
        private boolean paced;

        VideoStream(StreamSpec spec, Consumer<ByteBuffer> frames) {
            this.spec = spec;
            this.frames = frames;
        }

        boolean due(long now) {
            long interval = 1_000_000_000L / spec.fps();
            if (paced && now < nextDueNs) return false;
            nextDueNs = !paced || now - nextDueNs > interval ? now + interval : nextDueNs + interval;
            paced = true;
            return true;
        }

        int freeSlot() {
            for (int i = 0; i < busy.length; i++) {
                if (!busy[i]) return i;
            }
            return -1;
        }

        void freeIfIdle() {
            for (int i = 0; i < buffers.length; i++) {
                if (!busy[i] && buffers[i] != null) {
                    buffers[i].close();
                    buffers[i] = null;
                }
            }
            if (inFlight == 0) freeTexture();
        }

        void freeAll() {
            for (int i = 0; i < buffers.length; i++) {
                if (buffers[i] != null) buffers[i].close();
                buffers[i] = null;
                busy[i] = false;
            }
            inFlight = 0;
            freeTexture();
        }

        private void freeTexture() {
            if (view != null) view.close();
            if (texture != null) texture.close();
            view = null;
            texture = null;
        }
    }

    private static final class LiveFeed {
        @Nullable GpuTexture texture;
        @Nullable GpuTextureView view;
        boolean requested;
        boolean hasImage;
        long lastDrawnMs = Long.MIN_VALUE / 2;
        long askedMs = Long.MIN_VALUE / 2;

        void free() {
            if (view != null) view.close();
            if (texture != null) texture.close();
            view = null;
            texture = null;
            hasImage = false;
        }
    }

    private static final class CaptureJob {
        final Consumer<Optional<byte[]>> result;
        final long requestedMs;
        private final AtomicBoolean done = new AtomicBoolean();

        CaptureJob(Consumer<Optional<byte[]>> result, long requestedMs) {
            this.result = result;
            this.requestedMs = requestedMs;
        }

        boolean isDone() {
            return done.get();
        }

        void complete(Optional<byte[]> png) {
            if (!done.compareAndSet(false, true)) return;
            Minecraft.getInstance().schedule(() -> {
                try {
                    result.accept(png);
                } catch (RuntimeException e) {
                    OPhoneClient.LOGGER.error("oPhone: photo result handler failed", e);
                }
            });
        }
    }
}
