package com.elongatedorange.ophone.core.phone;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.ByteBuffer;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

@Timeout(5)
class MicCaptureTest {
    static final class Sink implements FrameSink {
        final List<short[]> added = new CopyOnWriteArrayList<>();

        @Override public void frame(ByteBuffer rgba) {}

        @Override public int soundRate() { return rate; }

        @Override public long soundPosition() { return 48000; }

        @Override public void addSound(long atSample, short[] mono, int count) {
            added.add(java.util.Arrays.copyOf(mono, count));
        }

        int rate = 24000;

        void awaitAdded(int howMany) throws InterruptedException {
            long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(3);
            while (added.size() < howMany && System.nanoTime() < deadline) Thread.sleep(5);
            assertTrue(added.size() >= howMany, "only " + added.size() + " chunks arrived");
        }
    }

    static final class FakeLine implements MicCapture.Line {
        final LinkedBlockingQueue<byte[]> queued = new LinkedBlockingQueue<>();
        volatile boolean closed;
        int rate = 24000;

        void queue(byte[] audio) { queued.add(audio); }

        @Override public int rate() { return rate; }

        @Override public int read(byte[] into, int offset, int length) {
            try {
                while (!closed) {
                    byte[] next = queued.poll(5, TimeUnit.MILLISECONDS);
                    if (next == null) continue;
                    if (closed) return -1;
                    int n = Math.min(length, next.length);
                    System.arraycopy(next, 0, into, offset, n);
                    return n;
                }
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
            return -1;
        }

        @Override public void close() { closed = true; }
    }

    final class FakeLines implements MicCapture.Lines {
        boolean available = true;
        RuntimeException throwOnOpen;
        int opened;
        String asked;

        @Override public Optional<MicCapture.Line> open(String preferredDevice, int rate) {
            asked = preferredDevice;
            if (throwOnOpen != null) throw throwOnOpen;
            if (!available) return Optional.empty();
            opened++;
            return Optional.of(line);
        }
    }

    final FakeLine line = new FakeLine();
    final FakeLines lines = new FakeLines();
    final Sink sink = new Sink();
    final VoiceMixer mixer = new VoiceMixer(sink);
    final MicCapture capture = new MicCapture(lines);

    @AfterEach
    void tearDown() {
        capture.stop();
    }

    private static byte[] bytes(int... samples) {
        byte[] out = new byte[samples.length * 2];
        for (int i = 0; i < samples.length; i++) {
            out[i * 2] = (byte) samples[i];
            out[i * 2 + 1] = (byte) (samples[i] >> 8);
        }
        return out;
    }

    private static byte[] pcm(int count, int value) {
        int[] samples = new int[count];
        java.util.Arrays.fill(samples, value);
        return bytes(samples);
    }

    @Test void capturedAudioReachesTheMixer() throws Exception {
        line.queue(pcm(480, 1234));
        assertTrue(capture.start("USB Audio", mixer));
        sink.awaitAdded(1);
        capture.stop();
        assertEquals("USB Audio", lines.asked);
        assertEquals(480, sink.added.get(0).length);
        assertEquals(1234, sink.added.get(0)[0]);
        assertEquals(1234, sink.added.get(0)[479]);
        assertTrue(line.closed);
    }

    @Test void aDoubleRateDeviceArrivesAtTheRecordingsRate() throws Exception {
        line.rate = 48000;
        line.queue(pcm(960, 800));
        assertTrue(capture.start(null, mixer));
        sink.awaitAdded(1);
        assertEquals(480, sink.added.get(0).length);
        assertEquals(800, sink.added.get(0)[479]);
    }

    @Test void noDeviceMeansNoCaptureAndNoError() {
        lines.available = false;
        assertFalse(capture.start(null, mixer));
        capture.stop();
    }

    @Test void aDeviceThatThrowsOnOpenMeansNoCapture() {
        lines.throwOnOpen = new IllegalStateException("busy");
        assertFalse(capture.start(null, mixer));
    }

    @Test void aRecordingWithoutSoundOpensNothing() {
        sink.rate = 0;
        assertFalse(capture.start(null, mixer));
        assertEquals(0, lines.opened);
    }

    @Test void startingTwiceOpensOneLine() {
        assertTrue(capture.start(null, mixer));
        assertFalse(capture.start(null, mixer));
        assertEquals(1, lines.opened);
    }

    @Test void nothingArrivesAfterStop() throws Exception {
        assertTrue(capture.start(null, mixer));
        capture.stop();
        int seen = sink.added.size();
        line.queue(pcm(480, 1));
        Thread.sleep(50);
        assertEquals(seen, sink.added.size());
    }

    @Test void itCanBeStartedAgainAfterStopping() throws Exception {
        assertTrue(capture.start(null, mixer));
        capture.stop();
        line.closed = false;
        line.queue(pcm(480, 77));
        assertTrue(capture.start(null, mixer));
        sink.awaitAdded(1);
        assertEquals(2, lines.opened);
    }

    @Test void stopBeforeStartIsHarmless() {
        capture.stop();
    }

    @Test void aDoubleRateLineIsHalved() {
        short[] out = new short[2];
        assertEquals(2, MicCapture.toMono(bytes(100, 300, -200, -400), 8, 48000, 24000, out));
        assertArrayEquals(new short[] {200, -300}, out);
    }

    @Test void aSameRateLineIsCopied() {
        short[] out = new short[2];
        assertEquals(2, MicCapture.toMono(bytes(-1, 32767), 4, 24000, 24000, out));
        assertArrayEquals(new short[] {-1, 32767}, out);
    }

    @Test void deviceNamesMatchLoosely() {
        assertTrue(MicCapture.matches("Microphone (USB Audio)", "microphone (usb audio)"));
        assertTrue(MicCapture.matches("USB Audio", "Microphone (USB Audio)"));
        assertFalse(MicCapture.matches(null, "Microphone"));
        assertFalse(MicCapture.matches(" ", "Microphone"));
        assertFalse(MicCapture.matches("Webcam", "Microphone"));
    }
}
