package com.elongatedorange.ophone.media;

import static com.elongatedorange.ophone.media.RtcMediaEngineVideoTest.BOTTOM;
import static com.elongatedorange.ophone.media.RtcMediaEngineVideoTest.CENTRE;
import static com.elongatedorange.ophone.media.RtcMediaEngineVideoTest.TOP;
import static com.elongatedorange.ophone.media.RtcMediaEngineVideoTest.assertNear;
import static com.elongatedorange.ophone.media.RtcMediaEngineVideoTest.pattern;
import static org.junit.jupiter.api.Assertions.assertEquals;

import dev.onvoid.webrtc.media.video.NativeI420Buffer;
import java.nio.ByteBuffer;
import java.util.Locale;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class FrameConverterTest {
    @BeforeEach
    void nativeThere() {
        Natives.require("dev.onvoid.webrtc.media.video.VideoBufferConverter");
    }

    private static void assertCard(ByteBuffer rgba, int w, int h) {
        assertNear(TOP, Recorder.pixel(rgba, w, w / 2, h / 8), 6, "top");
        assertNear(CENTRE, Recorder.pixel(rgba, w, w / 2, h / 2), 6, "centre");
        assertNear(BOTTOM, Recorder.pixel(rgba, w, w / 2, h * 7 / 8), 6, "bottom");
    }

    @Test
    void roundTripKeepsColoursAndRowOrder() throws Exception {
        ByteBuffer in = pattern(360, 640);
        NativeI420Buffer i420 = FrameConverter.toI420(in, 360, 640, 360, 640);
        try {
            assertEquals(360, i420.getWidth());
            assertEquals(640, i420.getHeight());
            ByteBuffer out = ByteBuffer.allocateDirect(360 * 640 * 4);
            FrameConverter.toRgba(i420, out);
            assertCard(out, 360, 640);
        } finally {
            i420.release();
        }
        assertEquals(0, in.position(), "the caller's buffer is left as it was");
    }

    @Test
    void otherSizesAreScaledToThePreset() throws Exception {
        NativeI420Buffer big = FrameConverter.toI420(pattern(720, 1280), 720, 1280, 180, 320);
        NativeI420Buffer wide = FrameConverter.toI420(pattern(640, 640), 640, 640, 180, 320);
        ByteBuffer direct = pattern(180, 320);
        ByteBuffer heap = ByteBuffer.allocate(direct.remaining()).put(direct).flip();
        NativeI420Buffer fromHeap = FrameConverter.toI420(heap, 180, 320, 180, 320);
        try {
            for (NativeI420Buffer b : new NativeI420Buffer[] {big, wide, fromHeap}) {
                assertEquals(180, b.getWidth());
                assertEquals(320, b.getHeight());
                ByteBuffer out = ByteBuffer.allocateDirect(180 * 320 * 4);
                FrameConverter.toRgba(b, out);
                assertCard(out, 180, 320);
            }
        } finally {
            big.release();
            wide.release();
            fromHeap.release();
        }
    }

    @Test
    void conversionCostOfOneHighFrame() throws Exception {
        ByteBuffer in = pattern(360, 640);
        ByteBuffer out = ByteBuffer.allocateDirect(360 * 640 * 4);
        for (int i = 0; i < 50; i++) {
            NativeI420Buffer b = FrameConverter.toI420(in, 360, 640, 360, 640);
            FrameConverter.toRgba(b, out);
            b.release();
        }
        int n = 500;
        long toI420 = 0;
        long toRgba = 0;
        for (int i = 0; i < n; i++) {
            long t0 = System.nanoTime();
            NativeI420Buffer b = FrameConverter.toI420(in, 360, 640, 360, 640);
            long t1 = System.nanoTime();
            FrameConverter.toRgba(b, out);
            long t2 = System.nanoTime();
            b.release();
            toI420 += t1 - t0;
            toRgba += t2 - t1;
        }
        System.out.printf(Locale.ROOT, "CONVERSION 360x640: RGBA->I420 (allocate+convert) %.3f ms, I420->RGBA %.3f ms "
                + "(mean of %d)%n", toI420 / 1e6 / n, toRgba / 1e6 / n, n);
    }
}
