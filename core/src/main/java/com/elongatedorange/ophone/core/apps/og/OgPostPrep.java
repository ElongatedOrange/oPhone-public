package com.elongatedorange.ophone.core.apps.og;

import com.elongatedorange.ophone.core.data.ClipFile;
import com.elongatedorange.ophone.core.online.PhotoPrep;
import com.elongatedorange.ophone.core.phone.ClipRecorder;
import com.elongatedorange.ophone.protocol.Limits;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import javax.imageio.ImageIO;

public final class OgPostPrep {
    public sealed interface Result permits Ready, Failed {}

    public record Ready(byte[] media, byte[] thumb, int durationMillis) implements Result {}

    public record Failed(Problem problem) implements Result {}

    public enum Problem { TOO_LONG, UNREADABLE }

    public static final int LONG_SIDE = 1280, THUMB_W = 180, THUMB_H = 320;

    private static final Result UNREADABLE = new Failed(Problem.UNREADABLE);
    private static final Result TOO_LONG = new Failed(Problem.TOO_LONG);
    private static final double SHRINK = 0.8;
    private static final int SMALLEST_SIDE = 32;
    private static final int CLIP_HEADER_BYTES = 324, INDEX_HEADER_BYTES = 8, CHUNK_BYTES = 8, INDEX_ENTRY_BYTES = 16;
    private static final int SOUND_CHUNK_SAMPLES = ClipFile.SOUND_RATE / 2;

    private record Span(int first, int last, int microsPerFrame) {
        static Span of(ClipFile.Reader reader, int startMillis, int endMillis) {
            int micros = reader.microsPerFrame();
            long from = Math.max(0, startMillis) * 1000L, to = endMillis * 1000L;
            int first = (int) Math.min(Integer.MAX_VALUE, (from + micros - 1) / micros);
            if (to <= from || first >= reader.frames()) {
                return null;
            }
            int last = (int) Math.min(reader.frames(), to / micros);
            return new Span(first, Math.max(last, first + 1), micros);
        }

        int frames() {
            return last - first;
        }

        int millis() {
            return (int) ((long) frames() * microsPerFrame / 1000);
        }

        int samples(int available) {
            return sampleAt(last, available) - sampleAt(first, available);
        }

        short[] sound(short[] whole) {
            return Arrays.copyOfRange(whole, sampleAt(first, whole.length), sampleAt(last, whole.length));
        }

        private int sampleAt(int frame, int available) {
            return (int) Math.min(available, (long) frame * microsPerFrame * ClipFile.SOUND_RATE / 1_000_000L);
        }
    }

    private OgPostPrep() {
    }

    public static Result photo(Path png, OgFilter filter) {
        if (png == null) {
            return UNREADABLE;
        }
        try {
            BufferedImage source = ImageIO.read(png.toFile());
            if (source == null) {
                return UNREADABLE;
            }
            BufferedImage image = fitted(source, LONG_SIDE);
            tint(image, look(filter));
            return new Ready(photoBytes(image), thumb(image), 0);
        } catch (IOException | RuntimeException e) {
            return UNREADABLE;
        }
    }

    public static Result reel(Path avi, OgFilter filter, int startMillis, int endMillis) {
        if (avi == null) {
            return UNREADABLE;
        }
        OgFilter look = look(filter);
        try (ClipFile.Reader reader = ClipFile.Reader.open(avi)) {
            Span span = Span.of(reader, startMillis, endMillis);
            if (span == null) {
                return UNREADABLE;
            }
            if (span.millis() > Limits.OG_REEL_MAX_MILLIS) {
                return TOO_LONG;
            }
            short[] sound = span.sound(reader.sound());
            if (look == OgFilter.NONE && copiedBytes(reader, span, sound.length) > Limits.OG_REEL_MAX_BYTES) {
                return TOO_LONG;
            }
            BufferedImage opening = picture(reader.frame(span.first()));
            tint(opening, look);
            byte[] media = clip(reader, span, look, opening, sound);
            return media == null ? TOO_LONG : new Ready(media, thumb(opening), span.millis());
        } catch (IOException | RuntimeException e) {
            return UNREADABLE;
        }
    }

    public static int longestPostableMillis(Path avi, int startMillis) {
        if (avi == null) {
            return 0;
        }
        try (ClipFile.Reader reader = ClipFile.Reader.open(avi)) {
            Span whole = Span.of(reader, startMillis, Integer.MAX_VALUE);
            if (whole == null) {
                return 0;
            }
            int sound = reader.sound().length;
            long frameBytes = 0;
            int longest = 0;
            for (int last = whole.first() + 1; last <= reader.frames(); last++) {
                Span span = new Span(whole.first(), last, whole.microsPerFrame());
                frameBytes += stored(reader.frameBytes(last - 1));
                if (span.millis() > Limits.OG_REEL_MAX_MILLIS
                        || fileBytes(frameBytes, span.frames(), span.samples(sound)) > Limits.OG_REEL_MAX_BYTES) {
                    break;
                }
                longest = span.millis();
            }
            return longest;
        } catch (IOException | RuntimeException e) {
            return 0;
        }
    }

    private static OgFilter look(OgFilter filter) {
        return filter == null ? OgFilter.NONE : filter;
    }

    private static byte[] clip(ClipFile.Reader reader, Span span, OgFilter look, BufferedImage opening, short[] sound)
            throws IOException {
        Path temp = Files.createTempFile("ophone-reel", ClipFile.EXTENSION);
        try {
            try (ClipFile.Writer writer = new ClipFile.Writer(temp, opening.getWidth(), opening.getHeight())) {
                long frameBytes = 0;
                for (int i = span.first(); i < span.last(); i++) {
                    byte[] frame = reader.frame(i);
                    if (look != OgFilter.NONE) {
                        BufferedImage image = i == span.first() ? opening : picture(frame);
                        if (i != span.first()) {
                            tint(image, look);
                        }
                        frame = PhotoPrep.encode(image, ClipRecorder.QUALITY);
                    }
                    frameBytes += stored(frame.length);
                    if (fileBytes(frameBytes, i + 1 - span.first(), sound.length) > Limits.OG_REEL_MAX_BYTES) {
                        return null;
                    }
                    writer.add(frame);
                }
                writer.finish(Math.max(1, span.millis()), sound);
            }
            return Files.size(temp) > Limits.OG_REEL_MAX_BYTES ? null : Files.readAllBytes(temp);
        } finally {
            try {
                Files.deleteIfExists(temp);
            } catch (IOException | RuntimeException e) {
                temp.toFile().deleteOnExit();
            }
        }
    }

    private static long copiedBytes(ClipFile.Reader reader, Span span, int samples) throws IOException {
        long frameBytes = 0;
        for (int i = span.first(); i < span.last(); i++) {
            frameBytes += stored(reader.frameBytes(i));
        }
        return fileBytes(frameBytes, span.frames(), samples);
    }

    private static long stored(int frameBytes) {
        return CHUNK_BYTES + frameBytes + (frameBytes & 1) + INDEX_ENTRY_BYTES;
    }

    private static long fileBytes(long storedFrameBytes, int frames, int samples) {
        long chunks = (samples + SOUND_CHUNK_SAMPLES - 1) / SOUND_CHUNK_SAMPLES;
        return CLIP_HEADER_BYTES + storedFrameBytes + samples * 2L + chunks * (CHUNK_BYTES + INDEX_ENTRY_BYTES)
                + INDEX_HEADER_BYTES;
    }

    private static byte[] photoBytes(BufferedImage image) throws IOException {
        float[] qualities = PhotoPrep.qualities();
        for (float quality : qualities) {
            byte[] jpeg = PhotoPrep.encode(image, quality);
            if (jpeg.length <= Limits.OG_PHOTO_MAX_BYTES) {
                return jpeg;
            }
        }
        float lowest = qualities[qualities.length - 1];
        BufferedImage smaller = image;
        while (Math.max(smaller.getWidth(), smaller.getHeight()) > SMALLEST_SIDE) {
            smaller = fitted(smaller, (int) (Math.max(smaller.getWidth(), smaller.getHeight()) * SHRINK));
            byte[] jpeg = PhotoPrep.encode(smaller, lowest);
            if (jpeg.length <= Limits.OG_PHOTO_MAX_BYTES) {
                return jpeg;
            }
        }
        throw new IOException("photo will not fit");
    }

    private static byte[] thumb(BufferedImage image) throws IOException {
        double scale = Math.max((double) THUMB_W / image.getWidth(), (double) THUMB_H / image.getHeight());
        int w = Math.max(THUMB_W, (int) Math.round(image.getWidth() * scale));
        int h = Math.max(THUMB_H, (int) Math.round(image.getHeight() * scale));
        BufferedImage small = drawn(image, THUMB_W, THUMB_H, (THUMB_W - w) / 2, (THUMB_H - h) / 2, w, h);
        for (float quality : PhotoPrep.qualities()) {
            byte[] jpeg = PhotoPrep.encode(small, quality);
            if (jpeg.length <= Limits.OG_THUMB_MAX_BYTES) {
                return jpeg;
            }
        }
        throw new IOException("thumbnail will not fit");
    }

    private static BufferedImage picture(byte[] jpeg) throws IOException {
        BufferedImage source = ImageIO.read(new ByteArrayInputStream(jpeg));
        if (source == null) {
            throw new IOException("frame unreadable");
        }
        return drawn(source, source.getWidth(), source.getHeight(), 0, 0, source.getWidth(), source.getHeight());
    }

    private static BufferedImage fitted(BufferedImage source, int longSide) {
        int w = source.getWidth(), h = source.getHeight();
        double scale = Math.min(1.0, (double) longSide / Math.max(w, h));
        int nw = Math.max(1, (int) Math.round(w * scale));
        int nh = Math.max(1, (int) Math.round(h * scale));
        return drawn(source, nw, nh, 0, 0, nw, nh);
    }

    private static BufferedImage drawn(BufferedImage source, int width, int height, int x, int y, int w, int h) {
        BufferedImage out = new BufferedImage(width, height, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = out.createGraphics();
        try {
            g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
            g.setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY);
            g.drawImage(source, x, y, w, h, null);
        } finally {
            g.dispose();
        }
        return out;
    }

    private static void tint(BufferedImage image, OgFilter look) {
        if (look == OgFilter.NONE) {
            return;
        }
        int w = image.getWidth(), h = image.getHeight();
        int[] row = new int[w];
        for (int y = 0; y < h; y++) {
            image.getRGB(0, y, w, 1, row, 0, w);
            for (int x = 0; x < w; x++) {
                row[x] = look.apply(row[x]);
            }
            image.setRGB(0, y, w, 1, row, 0, w);
        }
    }
}
