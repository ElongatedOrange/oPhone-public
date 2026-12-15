package com.elongatedorange.ophone.core.phone;

import com.elongatedorange.ophone.core.data.Clip;
import com.elongatedorange.ophone.core.data.ClipFile;
import com.elongatedorange.ophone.core.data.ClipIndex;
import com.elongatedorange.ophone.core.data.FileStoreIO;
import java.awt.image.BufferedImage;
import java.awt.image.DataBufferInt;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.file.Path;
import java.util.Iterator;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.TimeUnit;
import java.util.function.LongSupplier;
import javax.imageio.IIOImage;
import javax.imageio.ImageIO;
import javax.imageio.ImageWriteParam;
import javax.imageio.ImageWriter;
import javax.imageio.stream.ImageOutputStream;
import javax.imageio.stream.MemoryCacheImageOutputStream;

public final class ClipRecorder implements FrameSink {
    public static final int WIDTH = 360, HEIGHT = 640, FPS = 20;
    public static final long MAX_MILLIS = 60_000;
    public static final long STALLED_NANOS = 4_000_000_000L;
    static final long MAX_GAP_NANOS = 200_000_000L;
    public static final float QUALITY = 0.82f;
    private static final int QUEUE = 4;
    private static final byte[] END = new byte[0];

    private final ClipIndex clips;
    private final String id;
    private final boolean selfie;
    private final long takenAtMillis;
    private final LongSupplier nanos;
    private final Path file, poster;
    private final ClipFile.Writer writer;
    private final ArrayBlockingQueue<byte[]> pending = new ArrayBlockingQueue<>(QUEUE + 1);
    private final ArrayBlockingQueue<byte[]> spare = new ArrayBlockingQueue<>(QUEUE + 1);
    private final Thread worker;
    private final long startedNanos;
    private volatile long lastFrameNanos;
    private volatile long recordedNanos;
    private volatile boolean sawFrame;
    private volatile boolean failed;
    private volatile boolean ending;
    private boolean posterWritten;
    private static final int SOUND_SAMPLES = (int) (MAX_MILLIS / 1000 + 1) * ClipFile.SOUND_RATE;
    private final Object soundLock = new Object();
    private int[] sound;
    private int soundEnd;

    private ClipRecorder(ClipIndex clips, boolean selfie, long takenAtMillis, LongSupplier nanos) throws IOException {
        this.clips = clips;
        this.selfie = selfie;
        this.takenAtMillis = takenAtMillis;
        this.nanos = nanos;
        this.id = clips.newId();
        this.file = clips.fileFor(id);
        this.poster = clips.posterFor(id);
        this.writer = new ClipFile.Writer(file, WIDTH, HEIGHT);
        this.startedNanos = nanos.getAsLong();
        this.lastFrameNanos = startedNanos;
        this.worker = new Thread(this::encode, "oPhone clip recorder");
        worker.setDaemon(true);
        worker.setPriority(Thread.NORM_PRIORITY - 1);
        worker.start();
    }

    public static ClipRecorder start(ClipIndex clips, boolean selfie, long takenAtMillis, LongSupplier nanos)
            throws IOException {
        return new ClipRecorder(clips, selfie, takenAtMillis, nanos);
    }

    @Override
    public int soundRate() {
        return ClipFile.SOUND_RATE;
    }

    @Override
    public long soundPosition() {
        return recordedNanos * ClipFile.SOUND_RATE / 1_000_000_000L;
    }

    @Override
    public void mixSound(long atSample, short[] mono, float gain, float pitch) {
        if (ending || mono == null || mono.length == 0 || atSample < 0 || atSample >= SOUND_SAMPLES
                || !(gain > 0f) || !Float.isFinite(gain) || !(pitch > 0f) || !Float.isFinite(pitch)) {
            return;
        }
        float step = Math.max(0.25f, Math.min(4f, pitch));
        float volume = Math.min(2f, gain);
        synchronized (soundLock) {
            if (sound == null) sound = new int[SOUND_SAMPLES];
            int out = (int) atSample;
            for (float in = 0; in < mono.length - 1 && out < SOUND_SAMPLES; in += step, out++) {
                int i = (int) in;
                float part = in - i;
                sound[out] += Math.round((mono[i] * (1f - part) + mono[i + 1] * part) * volume);
            }
            soundEnd = Math.max(soundEnd, out);
        }
    }

    @Override
    public void addSound(long atSample, short[] mono, int count) {
        if (ending || mono == null || count <= 0 || count > mono.length || atSample >= SOUND_SAMPLES
                || atSample <= -(long) count) {
            return;
        }
        int from = atSample < 0 ? (int) -atSample : 0;
        int out = (int) Math.max(0, atSample);
        synchronized (soundLock) {
            if (sound == null) sound = new int[SOUND_SAMPLES];
            for (int in = from; in < count && out < SOUND_SAMPLES; in++, out++) {
                sound[out] += mono[in];
            }
            soundEnd = Math.max(soundEnd, out);
        }
    }

    private short[] soundTrack(long durationMillis) {
        int samples = (int) Math.min(SOUND_SAMPLES, durationMillis * ClipFile.SOUND_RATE / 1000);
        short[] pcm = new short[samples];
        synchronized (soundLock) {
            if (sound == null) return pcm;
            for (int i = 0; i < samples; i++) {
                pcm[i] = (short) Math.max(Short.MIN_VALUE, Math.min(Short.MAX_VALUE, sound[i]));
            }
        }
        return pcm;
    }

    @Override
    public void frame(ByteBuffer rgba) {
        if (ending || failed || rgba == null || rgba.remaining() < WIDTH * HEIGHT * 4) return;
        long now = nanos.getAsLong();
        if (sawFrame) recordedNanos += Math.min(MAX_GAP_NANOS, Math.max(0, now - lastFrameNanos));
        sawFrame = true;
        lastFrameNanos = now;
        if (pending.size() >= QUEUE) return;
        byte[] copy = spare.poll();
        if (copy == null) copy = new byte[WIDTH * HEIGHT * 4];
        rgba.duplicate().get(copy);
        pending.offer(copy);
    }

    public long millis() {
        return recordedNanos / 1_000_000;
    }

    public boolean stalled() {
        return failed || nanos.getAsLong() - lastFrameNanos > STALLED_NANOS;
    }

    public boolean full() {
        return millis() >= MAX_MILLIS;
    }

    public Clip finish() {
        ending = true;
        try {
            pending.offer(END, 2, TimeUnit.SECONDS);
            worker.join(10_000);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
        if (worker.isAlive()) {
            worker.interrupt();
            failed = true;
        }
        try {
            if (failed || writer.frames() == 0 || !posterWritten) throw new IOException("nothing was recorded");
            int frames = writer.frames();
            long duration = Math.max(millis(), frames * 1000L / FPS / 4);
            writer.finish(duration, soundTrack(duration));
            Clip clip = new Clip(id, id + ClipFile.EXTENSION, takenAtMillis, selfie, duration, frames, WIDTH, HEIGHT);
            clips.add(clip);
            return clip;
        } catch (IOException | RuntimeException e) {
            try {
                writer.close();
            } catch (IOException ignored) {
                failed = true;
            }
            FileStoreIO.deleteQuietly(file);
            FileStoreIO.deleteQuietly(poster);
            return null;
        }
    }

    private void encode() {
        BufferedImage image = new BufferedImage(WIDTH, HEIGHT, BufferedImage.TYPE_INT_RGB);
        int[] rgb = ((DataBufferInt) image.getRaster().getDataBuffer()).getData();
        Iterator<ImageWriter> writers = ImageIO.getImageWritersByFormatName("jpeg");
        if (!writers.hasNext()) {
            failed = true;
            return;
        }
        ImageWriter jpeg = writers.next();
        ImageWriteParam param = jpeg.getDefaultWriteParam();
        param.setCompressionMode(ImageWriteParam.MODE_EXPLICIT);
        param.setCompressionQuality(QUALITY);
        ByteArrayOutputStream bytes = new ByteArrayOutputStream(96 << 10);
        try {
            while (true) {
                byte[] frame = pending.take();
                if (frame == END) return;
                for (int i = 0, p = 0; i < rgb.length; i++, p += 4) {
                    rgb[i] = (frame[p] & 0xFF) << 16 | (frame[p + 1] & 0xFF) << 8 | (frame[p + 2] & 0xFF);
                }
                spare.offer(frame);
                bytes.reset();
                try (ImageOutputStream out = new MemoryCacheImageOutputStream(bytes)) {
                    jpeg.setOutput(out);
                    jpeg.write(null, new IIOImage(image, null, null), param);
                }
                if (writer.frames() < ClipFile.MAX_FRAMES) writer.add(bytes.toByteArray());
                if (!posterWritten) {
                    if (!ImageIO.write(image, "png", poster.toFile())) throw new IOException("no PNG writer");
                    posterWritten = true;
                }
            }
        } catch (InterruptedException e) {
            failed = true;
        } catch (IOException | RuntimeException e) {
            failed = true;
        } finally {
            jpeg.dispose();
        }
    }
}
