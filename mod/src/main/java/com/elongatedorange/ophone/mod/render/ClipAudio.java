package com.elongatedorange.ophone.mod.render;

import com.elongatedorange.ophone.core.data.ClipFile;
import com.elongatedorange.ophone.mod.OPhoneClient;
import javax.sound.sampled.AudioFormat;
import javax.sound.sampled.AudioSystem;
import javax.sound.sampled.SourceDataLine;

public final class ClipAudio {
    private static final long QUIET_AFTER_NANOS = 220_000_000L;
    private static final int CHUNK = ClipFile.SOUND_RATE / 50;
    private static final int DRIFT = ClipFile.SOUND_RATE / 4;
    private static boolean failureLogged;

    private final short[] pcm;
    private final Thread feeder;
    private volatile boolean closed;
    private volatile long movedNanos;
    private volatile int wanted = -1;
    private volatile float volume = 1f;
    private volatile float gain = 1f;
    private int lastFrame = -1;

    public ClipAudio(short[] pcm) {
        this(pcm, 1f);
    }

    public ClipAudio(short[] pcm, float gain) {
        this.pcm = pcm;
        gain(gain);
        this.feeder = new Thread(this::feed, "oPhone video sound");
        feeder.setDaemon(true);
        feeder.start();
    }

    public void gain(float level) {
        gain = Math.max(0f, Math.min(1f, level));
    }

    public void hush() {
        wanted = -1;
        lastFrame = -1;
    }

    public void sync(int frame, long positionMillis, float masterVolume) {
        volume = Math.max(0f, Math.min(1f, masterVolume));
        if (frame == lastFrame) return;
        lastFrame = frame;
        wanted = (int) Math.min(Integer.MAX_VALUE, positionMillis * ClipFile.SOUND_RATE / 1000);
        movedNanos = System.nanoTime();
    }

    public void close() {
        closed = true;
        feeder.interrupt();
    }

    private void feed() {
        AudioFormat format = new AudioFormat(ClipFile.SOUND_RATE, 16, 1, true, false);
        try (SourceDataLine line = AudioSystem.getSourceDataLine(format)) {
            line.open(format, CHUNK * 2 * 6);
            byte[] bytes = new byte[CHUNK * 2];
            int cursor = 0;
            boolean running = false;
            while (!closed) {
                boolean live = System.nanoTime() - movedNanos < QUIET_AFTER_NANOS && wanted >= 0;
                if (!live) {
                    if (running) {
                        line.stop();
                        line.flush();
                        running = false;
                    }
                    Thread.sleep(15);
                    continue;
                }
                int target = wanted;
                if (!running || Math.abs(target - cursor) > DRIFT) {
                    line.flush();
                    cursor = target;
                }
                if (!running) {
                    line.start();
                    running = true;
                }
                float level = volume * gain;
                for (int i = 0; i < CHUNK; i++) {
                    int at = cursor + i;
                    int sample = at >= 0 && at < pcm.length ? Math.round(pcm[at] * level) : 0;
                    bytes[2 * i] = (byte) sample;
                    bytes[2 * i + 1] = (byte) (sample >> 8);
                }
                cursor += CHUNK;
                line.write(bytes, 0, bytes.length);
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        } catch (Exception | LinkageError e) {
            if (!failureLogged) {
                failureLogged = true;
                OPhoneClient.LOGGER.warn("oPhone: video sound could not be played; later failures are not logged", e);
            }
        }
    }
}
