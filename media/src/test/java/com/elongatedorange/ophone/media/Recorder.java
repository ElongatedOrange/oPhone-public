package com.elongatedorange.ophone.media;

import com.elongatedorange.ophone.core.call.PeerLink;
import com.elongatedorange.ophone.protocol.SignalKind;
import java.nio.ByteBuffer;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.BooleanSupplier;

final class Recorder implements PeerLink.Listener {
    final List<String> threads = new CopyOnWriteArrayList<>();
    final List<String> candidates = new CopyOnWriteArrayList<>();
    final List<String> descriptions = new CopyOnWriteArrayList<>();
    final List<PeerLink.State> states = new CopyOnWriteArrayList<>();
    final AtomicReference<PeerLink> forwardTo = new AtomicReference<>();
    final List<String> frameSizes = new CopyOnWriteArrayList<>();
    final List<String> frameThreads = new CopyOnWriteArrayList<>();
    volatile int[] lastSamples;
    volatile int framesAfterEnd;

    @Override
    public void localDescription(SignalKind kind, String sdp) {
        threads.add(Thread.currentThread().getName());
        descriptions.add(kind + "\n" + sdp);
        PeerLink other = forwardTo.get();
        if (other != null) {
            other.remoteDescription(kind, sdp);
        }
    }

    @Override
    public void localCandidate(String candidate) {
        threads.add(Thread.currentThread().getName());
        candidates.add(candidate);
        PeerLink other = forwardTo.get();
        if (other != null) {
            other.remoteCandidate(candidate);
        }
    }

    @Override
    public void state(PeerLink.State s) {
        threads.add(Thread.currentThread().getName());
        states.add(s);
    }

    @Override
    public void videoFrame(ByteBuffer rgba, int width, int height) {
        frameThreads.add(Thread.currentThread().getName());
        if (states.contains(PeerLink.State.FAILED) || states.contains(PeerLink.State.CLOSED)) {
            framesAfterEnd++;
        }
        lastSamples = new int[] {
                pixel(rgba, width, width / 2, height / 8),
                pixel(rgba, width, width / 2, height / 2),
                pixel(rgba, width, width / 2, height * 7 / 8)};
        frameSizes.add(width + "x" + height);
    }

    static int pixel(ByteBuffer rgba, int width, int x, int y) {
        return rgba.getInt(rgba.position() + (y * width + x) * 4);
    }

    long framesOf(int width, int height) {
        String size = width + "x" + height;
        return frameSizes.stream().filter(size::equals).count();
    }

    PeerLink.State last() {
        return states.isEmpty() ? null : states.getLast();
    }

    static boolean await(BooleanSupplier condition, long millis) throws InterruptedException {
        long end = System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(millis);
        while (System.nanoTime() < end) {
            if (condition.getAsBoolean()) {
                return true;
            }
            Thread.sleep(25);
        }
        return condition.getAsBoolean();
    }
}
