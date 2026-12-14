package com.elongatedorange.ophone.media;

import dev.onvoid.webrtc.media.video.VideoFrame;
import dev.onvoid.webrtc.media.video.VideoFrameAccess;
import dev.onvoid.webrtc.media.video.VideoTrack;
import dev.onvoid.webrtc.media.video.VideoTrackSink;
import com.elongatedorange.ophone.core.call.PeerLink;
import java.nio.ByteBuffer;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;

final class VideoReceiver implements VideoTrackSink {
    private static final System.Logger LOG = RtcMediaEngine.LOG;
    static final int MAX_DIMENSION = 1280;

    private static final class Slot {
        ByteBuffer rgba;
        int width;
        int height;
        volatile boolean fresh;
    }

    private final RtcMediaEngine engine;
    private final PeerLink.Listener listener;
    private final VideoTrack track;
    private volatile boolean stopped;
    private final AtomicReference<Slot> waiting = new AtomicReference<>(new Slot());
    private final AtomicBoolean scheduled = new AtomicBoolean();
    private final Object sinkLock = new Object();
    private Slot writing = new Slot();
    private Slot reading = new Slot();

    VideoReceiver(RtcMediaEngine engine, PeerLink.Listener listener, VideoTrack track) {
        this.engine = engine;
        this.listener = listener;
        this.track = track;
    }

    static VideoReceiver attach(RtcMediaEngine engine, PeerLink.Listener listener, VideoTrack track) {
        VideoReceiver r = new VideoReceiver(engine, listener, track);
        track.addSink(r, VideoFrameAccess.SHARED);
        return r;
    }

    void stop() {
        if (stopped) {
            return;
        }
        stopped = true;
        try {
            track.removeSink(this);
        } catch (Throwable t) {
            LOG.log(System.Logger.Level.DEBUG, "video sink removal failed", t);
        }
    }

    @Override
    public void onVideoFrame(VideoFrame frame) {
        try {
            if (stopped) {
                return;
            }
            int w = frame.buffer.getWidth();
            int h = frame.buffer.getHeight();
            if (!acceptable(w, h)) {
                return;
            }
            int bytes = (int) ((long) w * h * 4);
            synchronized (sinkLock) {
                Slot s = writing;
                if (s.rgba == null || s.rgba.capacity() < bytes) {
                    s.rgba = ByteBuffer.allocateDirect(bytes);
                }
                s.rgba.clear();
                FrameConverter.toRgba(frame.buffer, s.rgba);
                s.width = w;
                s.height = h;
                s.fresh = true;
                writing = waiting.getAndSet(s);
            }
        } catch (Exception e) {
            LOG.log(System.Logger.Level.DEBUG, "received video frame dropped", e);
            return;
        } finally {
            frame.release();
        }
        schedule();
    }

    static boolean acceptable(int width, int height) {
        return width > 0 && height > 0 && width <= MAX_DIMENSION && height <= MAX_DIMENSION;
    }

    private void schedule() {
        if (scheduled.compareAndSet(false, true) && !engine.deliver(this::deliverWaiting)) {
            scheduled.set(false);
        }
    }

    private void deliverWaiting() {
        try {
            if (stopped) {
                return;
            }
            reading.fresh = false;
            Slot s = waiting.getAndSet(reading);
            reading = s;
            if (!s.fresh) {
                return;
            }
            s.fresh = false;
            ByteBuffer view = s.rgba.clear().limit(s.width * s.height * 4);
            listener.videoFrame(view, s.width, s.height);
        } finally {
            scheduled.set(false);
            if (!stopped && waiting.get().fresh) {
                schedule();
            }
        }
    }
}
