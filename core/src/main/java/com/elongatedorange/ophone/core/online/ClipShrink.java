package com.elongatedorange.ophone.core.online;

import com.elongatedorange.ophone.core.data.ClipFile;
import com.elongatedorange.ophone.core.ui.ImageSize;
import com.elongatedorange.ophone.protocol.Limits;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Iterator;
import java.util.Optional;
import javax.imageio.IIOImage;
import javax.imageio.ImageIO;
import javax.imageio.ImageWriteParam;
import javax.imageio.ImageWriter;
import javax.imageio.stream.ImageOutputStream;
import javax.imageio.stream.MemoryCacheImageOutputStream;

public final class ClipShrink {
    public record Sendable(byte[] video, byte[] poster) {}

    public record Shape(int frames, long millis) {}

    private record Level(int longSide, int keepEvery, float quality) {}

    private static final Level[] LEVELS = {
            new Level(480, 2, 0.6f), new Level(320, 2, 0.5f), new Level(320, 2, 0.32f), new Level(320, 3, 0.25f),
            new Level(256, 4, 0.2f)};
    private static final int SAMPLES = 10;
    private static final int OVERHEAD = 4096;
    private static final float POSTER_QUALITY = 0.8f;

    private ClipShrink() {
    }

    public static Optional<Sendable> toSendable(Path clip) {
        try (ClipFile.Reader reader = ClipFile.Reader.open(clip)) {
            if (reader.frames() == 0) {
                return Optional.empty();
            }
            short[] sound = audible(reader.sound());
            for (Level level : LEVELS) {
                if (estimate(reader, level, sound) > Limits.VIDEO_MAX_BYTES) {
                    continue;
                }
                Sendable made = encode(reader, level, sound);
                if (made != null && made.video().length <= Limits.VIDEO_MAX_BYTES) {
                    return Optional.of(made);
                }
            }
            return Optional.empty();
        } catch (IOException | RuntimeException e) {
            return Optional.empty();
        }
    }

    public static Optional<byte[]> poster(byte[] video) {
        return poster(video, ClipFile.MAX_FRAMES, Long.MAX_VALUE);
    }

    public static Optional<byte[]> poster(byte[] video, int maxFrames, long maxMillis) {
        Path temp = null;
        try {
            temp = Files.createTempFile("ophone-video", ClipFile.EXTENSION);
            Files.write(temp, video);
            try (ClipFile.Reader reader = ClipFile.Reader.open(temp)) {
                if (reader.frames() == 0 || reader.frames() > maxFrames
                        || (long) reader.frames() * reader.microsPerFrame() / 1000 > maxMillis) {
                    return Optional.empty();
                }
                for (int i = 1; i < reader.frames(); i++) {
                    if (!ImageSize.acceptableReceivedPhoto(reader.frame(i))) {
                        return Optional.empty();
                    }
                }
                byte[] first = reader.frame(0);
                return ImageSize.acceptableReceivedPhoto(first) ? Optional.of(first) : Optional.empty();
            }
        } catch (IOException | RuntimeException e) {
            return Optional.empty();
        } finally {
            if (temp != null) {
                try {
                    Files.deleteIfExists(temp);
                } catch (IOException | RuntimeException e) {
                    temp.toFile().deleteOnExit();
                }
            }
        }
    }

    public static Optional<Shape> shape(Path clip) {
        try (ClipFile.Reader reader = ClipFile.Reader.open(clip)) {
            int frames = reader.frames();
            return frames == 0 ? Optional.empty()
                    : Optional.of(new Shape(frames, Math.max(1, (long) frames * reader.microsPerFrame() / 1000)));
        } catch (IOException | RuntimeException e) {
            return Optional.empty();
        }
    }

    private static short[] audible(short[] sound) {
        for (short s : sound) {
            if (s != 0) {
                return sound;
            }
        }
        return new short[0];
    }

    private static long estimate(ClipFile.Reader reader, Level level, short[] sound) throws IOException {
        int kept = (reader.frames() + level.keepEvery() - 1) / level.keepEvery();
        int samples = Math.min(SAMPLES, kept);
        long bytes = 0;
        for (int i = 0; i < samples; i++) {
            int frame = (int) ((long) i * kept / samples) * level.keepEvery();
            bytes += jpeg(scaled(reader.frame(frame), level.longSide()), level.quality()).length + 8;
        }
        return OVERHEAD + sound.length * 2L + bytes * kept / samples + 16L * kept;
    }

    private static Sendable encode(ClipFile.Reader reader, Level level, short[] sound) throws IOException {
        Path temp = Files.createTempFile("ophone-video", ClipFile.EXTENSION);
        try {
            byte[] poster = null;
            ClipFile.Writer writer = null;
            try {
                for (int i = 0; i < reader.frames(); i += level.keepEvery()) {
                    BufferedImage image = scaled(reader.frame(i), level.longSide());
                    if (writer == null) {
                        writer = new ClipFile.Writer(temp, image.getWidth(), image.getHeight());
                        poster = jpeg(image, POSTER_QUALITY);
                    }
                    writer.add(jpeg(image, level.quality()));
                }
                if (writer == null) {
                    return null;
                }
                writer.finish(Math.max(1, (long) reader.frames() * reader.microsPerFrame() / 1000), sound);
            } finally {
                if (writer != null) {
                    writer.close();
                }
            }
            if (Files.size(temp) > Limits.VIDEO_MAX_BYTES) {
                return null;
            }
            return new Sendable(Files.readAllBytes(temp), poster);
        } finally {
            try {
                Files.deleteIfExists(temp);
            } catch (IOException | RuntimeException e) {
                temp.toFile().deleteOnExit();
            }
        }
    }

    private static BufferedImage scaled(byte[] jpeg, int longSide) throws IOException {
        BufferedImage src = ImageIO.read(new ByteArrayInputStream(jpeg));
        if (src == null) {
            throw new IOException("frame unreadable");
        }
        int w = src.getWidth(), h = src.getHeight();
        double scale = Math.min(1.0, (double) longSide / Math.max(w, h));
        int nw = Math.max(2, (int) Math.round(w * scale) & ~1);
        int nh = Math.max(2, (int) Math.round(h * scale) & ~1);
        BufferedImage out = new BufferedImage(nw, nh, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = out.createGraphics();
        try {
            g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
            g.drawImage(src, 0, 0, nw, nh, null);
        } finally {
            g.dispose();
        }
        return out;
    }

    private static byte[] jpeg(BufferedImage image, float quality) throws IOException {
        Iterator<ImageWriter> writers = ImageIO.getImageWritersByFormatName("jpeg");
        if (!writers.hasNext()) {
            throw new IOException("no JPEG writer");
        }
        ImageWriter writer = writers.next();
        try {
            ImageWriteParam param = writer.getDefaultWriteParam();
            param.setCompressionMode(ImageWriteParam.MODE_EXPLICIT);
            param.setCompressionQuality(quality);
            ByteArrayOutputStream bytes = new ByteArrayOutputStream();
            try (ImageOutputStream out = new MemoryCacheImageOutputStream(bytes)) {
                writer.setOutput(out);
                writer.write(null, new IIOImage(image, null, null), param);
            }
            return bytes.toByteArray();
        } finally {
            writer.dispose();
        }
    }
}
