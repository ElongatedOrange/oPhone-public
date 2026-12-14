package com.elongatedorange.ophone.media;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.onvoid.webrtc.media.video.I420Buffer;
import dev.onvoid.webrtc.media.video.VideoFrame;
import dev.onvoid.webrtc.media.video.VideoFrameBuffer;
import org.junit.jupiter.api.Test;

class VideoReceiverTest {
    private static final class FakeBuffer implements VideoFrameBuffer {
        final int width;
        final int height;
        int released;

        FakeBuffer(int width, int height) {
            this.width = width;
            this.height = height;
        }

        @Override
        public int getWidth() {
            return width;
        }

        @Override
        public int getHeight() {
            return height;
        }

        @Override
        public I420Buffer toI420() {
            throw new AssertionError("pixels read from a frame that should be dropped");
        }

        @Override
        public VideoFrameBuffer cropAndScale(int x, int y, int w, int h, int sw, int sh) {
            throw new AssertionError("scaled a frame that should be dropped");
        }

        @Override
        public void retain() {}

        @Override
        public void release() {
            released++;
        }
    }

    @Test
    void sizeLimits() {
        assertTrue(VideoReceiver.acceptable(360, 640));
        assertTrue(VideoReceiver.acceptable(1280, 1280));
        assertFalse(VideoReceiver.acceptable(1281, 640));
        assertFalse(VideoReceiver.acceptable(360, 1281));
        assertFalse(VideoReceiver.acceptable(16383, 16383));
        assertFalse(VideoReceiver.acceptable(0, 640));
        assertFalse(VideoReceiver.acceptable(-1, 640));
    }

    @Test
    void oversizedFramesAreReleasedAndNeverReachTheListener() {
        Recorder listener = new Recorder();
        VideoReceiver receiver = new VideoReceiver(null, listener, null);
        for (int[] size : new int[][] {{16383, 16383}, {1281, 2}, {2, 1281}, {0, 0}}) {
            FakeBuffer b = new FakeBuffer(size[0], size[1]);
            receiver.onVideoFrame(new VideoFrame(b, 0));
            assertEquals(1, b.released, size[0] + "x" + size[1] + " released once");
        }
        assertTrue(listener.frameSizes.isEmpty());
    }
}
