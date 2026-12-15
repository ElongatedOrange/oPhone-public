package com.elongatedorange.ophone.core.phone;

import java.util.Locale;
import java.util.Optional;
import javax.sound.sampled.AudioFormat;
import javax.sound.sampled.AudioSystem;
import javax.sound.sampled.DataLine;
import javax.sound.sampled.LineUnavailableException;
import javax.sound.sampled.Mixer;
import javax.sound.sampled.TargetDataLine;

public final class MicCapture implements VoiceSource {
    public interface Lines {
        Optional<Line> open(String preferredDevice, int rate);
    }

    public interface Line extends AutoCloseable {
        int rate();

        int read(byte[] into, int offset, int length);

        @Override
        void close();
    }

    static final int CHUNKS_PER_SECOND = 50;
    static final long STOP_WAIT_MILLIS = 500;

    private final Lines lines;
    private Line line;
    private Thread thread;
    private volatile boolean running;

    public MicCapture() {
        this(MicCapture::openSystemLine);
    }

    public MicCapture(Lines lines) {
        this.lines = lines;
    }

    @Override
    public synchronized boolean start(String preferredDevice, VoiceMixer to) {
        if (thread != null) return false;
        int rate = to.rate();
        if (rate <= 0) return false;
        Line opened;
        try {
            opened = lines.open(preferredDevice, rate).orElse(null);
        } catch (RuntimeException | LinkageError e) {
            return false;
        }
        if (opened == null) return false;
        if (opened.rate() != rate && opened.rate() != rate * 2) {
            opened.close();
            return false;
        }
        line = opened;
        running = true;
        thread = new Thread(() -> pump(opened, rate, to), "oPhone voice");
        thread.setDaemon(true);
        thread.start();
        return true;
    }

    @Override
    public synchronized void stop() {
        running = false;
        Line closing = line;
        Thread ending = thread;
        line = null;
        thread = null;
        if (closing != null) closing.close();
        if (ending == null) return;
        try {
            ending.join(STOP_WAIT_MILLIS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    private void pump(Line from, int rate, VoiceMixer to) {
        int samples = from.rate() / CHUNKS_PER_SECOND;
        byte[] raw = new byte[samples * 2];
        short[] mono = new short[samples];
        try {
            while (running) {
                int read = from.read(raw, 0, raw.length);
                if (read <= 0) return;
                int count = toMono(raw, read, from.rate(), rate, mono);
                if (count > 0 && running) to.accept(mono, count);
            }
        } catch (RuntimeException e) {
            running = false;
        } finally {
            from.close();
        }
    }

    static int toMono(byte[] littleEndian16, int bytes, int lineRate, int wantedRate, short[] out) {
        int samples = bytes / 2;
        if (lineRate == wantedRate) {
            int count = Math.min(samples, out.length);
            for (int i = 0; i < count; i++) out[i] = sample(littleEndian16, i);
            return count;
        }
        if (lineRate == wantedRate * 2) {
            int count = Math.min(samples / 2, out.length);
            for (int i = 0; i < count; i++) {
                out[i] = (short) ((sample(littleEndian16, i * 2) + sample(littleEndian16, i * 2 + 1)) / 2);
            }
            return count;
        }
        return 0;
    }

    private static short sample(byte[] littleEndian16, int index) {
        return (short) ((littleEndian16[index * 2] & 0xFF) | (littleEndian16[index * 2 + 1] << 8));
    }

    static boolean matches(String preferredDevice, String mixerName) {
        if (preferredDevice == null || preferredDevice.isBlank() || mixerName == null || mixerName.isBlank()) {
            return false;
        }
        String wanted = preferredDevice.trim().toLowerCase(Locale.ROOT);
        String found = mixerName.trim().toLowerCase(Locale.ROOT);
        return wanted.contains(found) || found.contains(wanted);
    }

    private static Optional<Line> openSystemLine(String preferredDevice, int rate) {
        int[] rates = {rate, rate * 2};
        try {
            for (Mixer.Info info : AudioSystem.getMixerInfo()) {
                if (!matches(preferredDevice, info.getName())) continue;
                for (int each : rates) {
                    Optional<Line> opened = open(AudioSystem.getMixer(info), each);
                    if (opened.isPresent()) return opened;
                }
            }
        } catch (RuntimeException e) {
            return openDefault(rates);
        }
        return openDefault(rates);
    }

    private static Optional<Line> openDefault(int[] rates) {
        for (int each : rates) {
            Optional<Line> opened = open(null, each);
            if (opened.isPresent()) return opened;
        }
        return Optional.empty();
    }

    private static Optional<Line> open(Mixer mixer, int rate) {
        AudioFormat format = new AudioFormat(rate, 16, 1, true, false);
        TargetDataLine target = null;
        try {
            target = mixer == null
                    ? AudioSystem.getTargetDataLine(format)
                    : (TargetDataLine) mixer.getLine(new DataLine.Info(TargetDataLine.class, format));
            target.open(format);
            target.start();
            return Optional.of(new SystemLine(target, rate));
        } catch (LineUnavailableException | RuntimeException e) {
            if (target != null) target.close();
            return Optional.empty();
        }
    }

    private record SystemLine(TargetDataLine target, int rate) implements Line {
        @Override
        public int read(byte[] into, int offset, int length) {
            return target.read(into, offset, length);
        }

        @Override
        public void close() {
            target.stop();
            target.close();
        }
    }
}
