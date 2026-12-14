package com.elongatedorange.ophone.media;

import dev.onvoid.webrtc.PeerConnectionFactory;
import dev.onvoid.webrtc.media.video.CustomVideoSource;
import dev.onvoid.webrtc.media.video.NativeI420Buffer;
import dev.onvoid.webrtc.media.video.VideoFrame;
import dev.onvoid.webrtc.media.video.VideoTrack;
import com.elongatedorange.ophone.core.call.VideoPreset;
import java.nio.ByteBuffer;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicLong;

final class VideoPump {
    private static final System.Logger LOG = RtcMediaEngine.LOG;

    private final RtcMediaEngine engine;
    private volatile VideoPreset preset;
    private volatile boolean open;
    private final AtomicBoolean busy = new AtomicBoolean();
    private final AtomicLong sent = new AtomicLong();
    private boolean paced;
    private long nextDueNs;

    private CustomVideoSource source;
    private VideoTrack track;

    VideoPump(RtcMediaEngine engine) {
        this.engine = engine;
    }

    void preset(VideoPreset presetOrNull) {
        preset = presetOrNull;
    }

    VideoPreset preset() {
        return preset;
    }

    long sent() {
        return sent.get();
    }

    void push(ByteBuffer rgba, int width, int height) {
        VideoPreset p = preset;
        if (p == null || !open || rgba == null || width <= 0 || height <= 0
                || (long) width * height * 4 > rgba.remaining()) {
            return;
        }
        if (!busy.compareAndSet(false, true)) {
            return;
        }
        boolean posted = false;
        try {
            long now = System.nanoTime();
            if (!due(now, p.fps)) {
                return;
            }
            NativeI420Buffer i420 = FrameConverter.toI420(rgba, width, height, p.width, p.height);
            VideoFrame frame = new VideoFrame(i420, now);
            posted = engine.post(() -> toSource(frame));
            if (!posted) {
                frame.release();
            }
        } catch (Exception e) {
            LOG.log(System.Logger.Level.DEBUG, "camera frame dropped", e);
        } finally {
            if (!posted) {
                busy.set(false);
            }
        }
    }

    private boolean due(long now, int fps) {
        long interval = 1_000_000_000L / fps;
        if (paced && now < nextDueNs - interval / 5) {
            return false;
        }
        nextDueNs = !paced || now - nextDueNs > interval ? now + interval : nextDueNs + interval;
        paced = true;
        return true;
    }

    private void toSource(VideoFrame frame) {
        try {
            if (open && preset != null && source != null) {
                source.pushFrame(frame);
                sent.incrementAndGet();
            }
        } finally {
            frame.release();
            busy.set(false);
        }
    }

    VideoTrack track(PeerConnectionFactory factory) {
        if (track == null) {
            source = new CustomVideoSource();
            track = factory.createVideoTrack("ophone-camera", source);
        }
        return track;
    }

    void linksChanged(boolean anyLiveVideoLink) {
        open = anyLiveVideoLink && track != null;
    }

    void release() {
        open = false;
        if (track != null) {
            VideoTrack t = track;
            quietly(t::dispose);
        }
        if (source != null) {
            CustomVideoSource s = source;
            quietly(s::dispose);
        }
        track = null;
        source = null;
    }

    private static void quietly(Runnable r) {
        try {
            r.run();
        } catch (Throwable t) {
            LOG.log(System.Logger.Level.DEBUG, "video release step failed", t);
        }
    }
}
