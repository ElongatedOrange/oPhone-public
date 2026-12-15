package com.elongatedorange.ophone.core.apps.og;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.elongatedorange.ophone.core.apps.og.OgPostPrep.Failed;
import com.elongatedorange.ophone.core.apps.og.OgPostPrep.Problem;
import com.elongatedorange.ophone.core.apps.og.OgPostPrep.Ready;
import com.elongatedorange.ophone.core.apps.og.OgPostPrep.Result;
import com.elongatedorange.ophone.core.data.ClipFile;
import com.elongatedorange.ophone.core.online.ClipShrink;
import com.elongatedorange.ophone.core.ui.ImageSize;
import com.elongatedorange.ophone.protocol.Limits;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.Random;
import javax.imageio.ImageIO;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class OgPostPrepTest {
    static final int FRAME_W = 72, FRAME_H = 128;

    @TempDir Path dir;

    private static BufferedImage solid(int w, int h, int rgb) {
        BufferedImage img = new BufferedImage(w, h, BufferedImage.TYPE_INT_RGB);
        int[] row = new int[w * h];
        Arrays.fill(row, rgb);
        img.setRGB(0, 0, w, h, row, 0, w);
        return img;
    }

    private static BufferedImage noise(int w, int h) {
        BufferedImage img = new BufferedImage(w, h, BufferedImage.TYPE_INT_RGB);
        Random r = new Random(7);
        for (int y = 0; y < h; y++) {
            for (int x = 0; x < w; x++) {
                img.setRGB(x, y, r.nextInt(0x1000000));
            }
        }
        return img;
    }

    private static BufferedImage scenery(int w, int h) {
        BufferedImage img = new BufferedImage(w, h, BufferedImage.TYPE_INT_RGB);
        Random r = new Random(3);
        for (int y = 0; y < h; y++) {
            for (int x = 0; x < w; x++) {
                int grain = r.nextInt(24);
                int red = x * 200 / w + grain, green = y * 200 / h + grain, blue = (x + y) / 16 % 200 + grain;
                img.setRGB(x, y, red << 16 | green << 8 | blue);
            }
        }
        return img;
    }

    private Path png(String name, BufferedImage img) throws IOException {
        Path file = dir.resolve(name);
        assertTrue(ImageIO.write(img, "png", file.toFile()));
        return file;
    }

    private static byte[] jpeg(BufferedImage img) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        assertTrue(ImageIO.write(img, "jpg", out));
        return out.toByteArray();
    }

    private static BufferedImage decode(byte[] bytes) throws IOException {
        BufferedImage img = ImageIO.read(new ByteArrayInputStream(bytes));
        assertTrue(img != null, "decodes");
        return img;
    }

    private static short[] ramp(int samples) {
        short[] sound = new short[samples];
        for (int i = 0; i < samples; i++) {
            sound[i] = (short) (i * 7 + 1);
        }
        return sound;
    }

    private static byte[] frameJpeg(int i) throws IOException {
        return jpeg(solid(FRAME_W, FRAME_H, 0xC86432 + i * 0x000300));
    }

    private Path clip(String name, int frames, long millis, short[] sound) throws IOException {
        Path file = dir.resolve(name);
        try (ClipFile.Writer w = new ClipFile.Writer(file, FRAME_W, FRAME_H)) {
            for (int i = 0; i < frames; i++) {
                w.add(frameJpeg(i));
            }
            w.finish(millis, sound);
        }
        return file;
    }

    private Path fatClip(String name, int frames, int frameBytes, long millis) throws IOException {
        Path file = dir.resolve(name);
        byte[] fat = Arrays.copyOf(frameJpeg(0), frameBytes);
        try (ClipFile.Writer w = new ClipFile.Writer(file, FRAME_W, FRAME_H)) {
            for (int i = 0; i < frames; i++) {
                w.add(fat);
            }
            w.finish(millis);
        }
        return file;
    }

    private ClipFile.Reader read(byte[] media) throws IOException {
        Path file = Files.createTempFile(dir, "made", ClipFile.EXTENSION);
        Files.write(file, media);
        return ClipFile.Reader.open(file);
    }

    private static Ready ready(Result result) {
        return assertInstanceOf(Ready.class, result);
    }

    private static void failed(Problem problem, Result result) {
        assertEquals(new Failed(problem), result);
    }

    private static void thumbIsValid(byte[] thumb) throws IOException {
        BufferedImage img = decode(thumb);
        assertEquals(OgPostPrep.THUMB_W, img.getWidth());
        assertEquals(OgPostPrep.THUMB_H, img.getHeight());
        assertEquals(180, OgPostPrep.THUMB_W);
        assertEquals(320, OgPostPrep.THUMB_H);
        assertTrue(thumb.length <= Limits.OG_THUMB_MAX_BYTES, "thumb bytes " + thumb.length);
        assertTrue(ImageSize.acceptableReceivedPhoto(thumb));
    }

    private static int spread(int rgb) {
        int r = rgb >> 16 & 0xFF, g = rgb >> 8 & 0xFF, b = rgb & 0xFF;
        return Math.max(r, Math.max(g, b)) - Math.min(r, Math.min(g, b));
    }

    @Test
    void aPreparedPhotoDecodesFitsTheCapAndIsAtMost1280OnTheLongSide() throws IOException {
        Ready made = ready(OgPostPrep.photo(png("scenery.png", scenery(2000, 3000)), OgFilter.NONE));
        BufferedImage img = decode(made.media());
        assertEquals(1280, img.getHeight());
        assertEquals(853, img.getWidth());
        assertTrue(made.media().length <= Limits.OG_PHOTO_MAX_BYTES, "bytes " + made.media().length);
        assertTrue(ImageSize.acceptableReceivedPhoto(made.media()));
        assertEquals(0, made.durationMillis());
        thumbIsValid(made.thumb());
    }

    @Test
    void aSmallPhotoIsNotEnlarged() throws IOException {
        Ready made = ready(OgPostPrep.photo(png("small.png", solid(320, 200, 0x336699)), OgFilter.NONE));
        BufferedImage img = decode(made.media());
        assertEquals(320, img.getWidth());
        assertEquals(200, img.getHeight());
        thumbIsValid(made.thumb());
    }

    @Test
    void aPhotoThatWillNotCompressEnoughIsMadeSmallerUntilItFits() throws IOException {
        Ready made = ready(OgPostPrep.photo(png("harsh.png", noise(1280, 1280)), OgFilter.NONE));
        BufferedImage img = decode(made.media());
        assertTrue(made.media().length <= Limits.OG_PHOTO_MAX_BYTES, "bytes " + made.media().length);
        assertTrue(img.getWidth() <= 1280 && img.getHeight() <= 1280);
        assertEquals(img.getWidth(), img.getHeight());
        thumbIsValid(made.thumb());
    }

    @Test
    void theFilterIsAppliedToThePhotoAndItsThumbnail() throws IOException {
        Path source = png("orange.png", solid(400, 300, 0xC86432));
        Ready plain = ready(OgPostPrep.photo(source, OgFilter.NONE));
        Ready mono = ready(OgPostPrep.photo(source, OgFilter.MONO));
        assertTrue(spread(decode(plain.media()).getRGB(200, 150)) > 100);
        assertTrue(spread(decode(mono.media()).getRGB(200, 150)) <= 6);
        assertTrue(spread(decode(plain.thumb()).getRGB(90, 160)) > 100);
        assertTrue(spread(decode(mono.thumb()).getRGB(90, 160)) <= 6);
    }

    @Test
    void aPhotoThatCannotBeReadIsUnreadable() throws IOException {
        Path junk = dir.resolve("junk.png");
        Files.write(junk, new byte[] {1, 2, 3, 4});
        failed(Problem.UNREADABLE, OgPostPrep.photo(junk, OgFilter.NONE));
        failed(Problem.UNREADABLE, OgPostPrep.photo(dir.resolve("missing.png"), OgFilter.NONE));
        failed(Problem.UNREADABLE, OgPostPrep.photo(null, OgFilter.NONE));
    }

    @Test
    void anUnfilteredReelCopiesTheTrimmedFramesByteForByteWithTheMatchingSound() throws IOException {
        short[] sound = ramp(2 * ClipFile.SOUND_RATE);
        Path source = clip("two.avi", 40, 2000, sound);
        Ready made = ready(OgPostPrep.reel(source, OgFilter.NONE, 500, 1500));
        assertEquals(1000, made.durationMillis());
        assertTrue(made.media().length <= Limits.OG_REEL_MAX_BYTES);
        assertTrue(ClipShrink.poster(made.media()).isPresent(), "a viewer accepts it");
        try (ClipFile.Reader r = read(made.media())) {
            assertEquals(20, r.frames());
            assertEquals(50_000, r.microsPerFrame());
            for (int i = 0; i < 20; i++) {
                assertArrayEquals(frameJpeg(10 + i), r.frame(i), "frame " + i);
            }
            assertArrayEquals(Arrays.copyOfRange(sound, ClipFile.SOUND_RATE / 2, ClipFile.SOUND_RATE * 3 / 2),
                    r.sound());
        }
        thumbIsValid(made.thumb());
    }

    @Test
    void theWholeClipIsKeptWhenTheTrimCoversIt() throws IOException {
        short[] sound = ramp(2 * ClipFile.SOUND_RATE);
        Path source = clip("whole.avi", 40, 2000, sound);
        Ready made = ready(OgPostPrep.reel(source, OgFilter.NONE, -50, 99_000));
        assertEquals(2000, made.durationMillis());
        try (ClipFile.Reader r = read(made.media())) {
            assertEquals(40, r.frames());
            assertArrayEquals(frameJpeg(0), r.frame(0));
            assertArrayEquals(frameJpeg(39), r.frame(39));
            assertArrayEquals(sound, r.sound());
        }
    }

    @Test
    void aClipWithNoSoundMakesAReelWithNoSound() throws IOException {
        Path source = clip("silent.avi", 40, 2000, new short[0]);
        Ready made = ready(OgPostPrep.reel(source, OgFilter.NONE, 0, 1000));
        try (ClipFile.Reader r = read(made.media())) {
            assertEquals(20, r.frames());
            assertEquals(0, r.sound().length);
        }
    }

    @Test
    void soundShorterThanThePictureIsCopiedAsFarAsItGoes() throws IOException {
        short[] sound = ramp(ClipFile.SOUND_RATE);
        Path source = clip("short-sound.avi", 40, 2000, sound);
        Ready made = ready(OgPostPrep.reel(source, OgFilter.NONE, 500, 2000));
        try (ClipFile.Reader r = read(made.media())) {
            assertEquals(30, r.frames());
            assertArrayEquals(Arrays.copyOfRange(sound, ClipFile.SOUND_RATE / 2, ClipFile.SOUND_RATE), r.sound());
        }
    }

    @Test
    void aFilteredReelChangesThePixelsAndKeepsTheShape() throws IOException {
        short[] sound = ramp(2 * ClipFile.SOUND_RATE);
        Path source = clip("tint.avi", 40, 2000, sound);
        Ready made = ready(OgPostPrep.reel(source, OgFilter.MONO, 500, 1500));
        assertEquals(1000, made.durationMillis());
        assertTrue(ClipShrink.poster(made.media()).isPresent(), "a viewer accepts it");
        try (ClipFile.Reader r = read(made.media())) {
            assertEquals(20, r.frames());
            for (int i = 0; i < 20; i++) {
                assertFalse(Arrays.equals(frameJpeg(10 + i), r.frame(i)), "frame " + i);
                BufferedImage img = decode(r.frame(i));
                assertEquals(FRAME_W, img.getWidth());
                assertEquals(FRAME_H, img.getHeight());
                assertTrue(spread(img.getRGB(FRAME_W / 2, FRAME_H / 2)) <= 6, "frame " + i);
            }
            assertTrue(spread(decode(frameJpeg(10)).getRGB(FRAME_W / 2, FRAME_H / 2)) > 100);
            assertArrayEquals(Arrays.copyOfRange(sound, ClipFile.SOUND_RATE / 2, ClipFile.SOUND_RATE * 3 / 2),
                    r.sound());
        }
        assertTrue(spread(decode(made.thumb()).getRGB(90, 160)) <= 6);
        thumbIsValid(made.thumb());
    }

    @Test
    void aTrimLongerThanAReelMayBeIsTooLong() throws IOException {
        Path source = clip("long.avi", 500, 25_000, ramp(25 * ClipFile.SOUND_RATE));
        failed(Problem.TOO_LONG, OgPostPrep.reel(source, OgFilter.NONE, 0, 25_000));
        failed(Problem.TOO_LONG, OgPostPrep.reel(source, OgFilter.NONE, 0, Limits.OG_REEL_MAX_MILLIS + 50));
        failed(Problem.TOO_LONG, OgPostPrep.reel(source, OgFilter.MONO, 0, 25_000));
        Ready made = ready(OgPostPrep.reel(source, OgFilter.NONE, 2_000, 2_000 + Limits.OG_REEL_MAX_MILLIS));
        assertEquals(Limits.OG_REEL_MAX_MILLIS, made.durationMillis());
        try (ClipFile.Reader r = read(made.media())) {
            assertEquals(400, r.frames());
            assertEquals(20 * ClipFile.SOUND_RATE, r.sound().length);
        }
    }

    @Test
    void aReelOverTheByteCapIsTooLongAndQualityIsNotLowered() throws IOException {
        int each = 2 << 20;
        Path source = fatClip("fat.avi", 10, each, 1000);
        failed(Problem.TOO_LONG, OgPostPrep.reel(source, OgFilter.NONE, 0, 1000));
        failed(Problem.TOO_LONG, OgPostPrep.reel(source, OgFilter.NONE, 0, 900));
        Ready made = ready(OgPostPrep.reel(source, OgFilter.NONE, 0, 800));
        assertTrue(made.media().length <= Limits.OG_REEL_MAX_BYTES);
        try (ClipFile.Reader r = read(made.media())) {
            assertEquals(8, r.frames());
            assertEquals(each, r.frame(7).length);
        }
    }

    @Test
    void theLongestPostableTrimStaysWithinTheTimeLimit() throws IOException {
        Path source = clip("long.avi", 500, 25_000, ramp(25 * ClipFile.SOUND_RATE));
        assertEquals(Limits.OG_REEL_MAX_MILLIS, OgPostPrep.longestPostableMillis(source, 0));
        assertEquals(Limits.OG_REEL_MAX_MILLIS, OgPostPrep.longestPostableMillis(source, 5_000));
        assertEquals(15_000, OgPostPrep.longestPostableMillis(source, 10_000));
        assertEquals(15_000, OgPostPrep.longestPostableMillis(source, 9_990));
        assertEquals(0, OgPostPrep.longestPostableMillis(source, 25_000));
        assertEquals(Limits.OG_REEL_MAX_MILLIS,
                OgPostPrep.longestPostableMillis(source, -10));
    }

    @Test
    void theLongestPostableTrimStaysWithinTheByteLimit() throws IOException {
        Path source = fatClip("fat.avi", 10, 2 << 20, 1000);
        int longest = OgPostPrep.longestPostableMillis(source, 0);
        assertEquals(800, longest);
        ready(OgPostPrep.reel(source, OgFilter.NONE, 0, longest));
        failed(Problem.TOO_LONG, OgPostPrep.reel(source, OgFilter.NONE, 0, longest + 100));
        assertEquals(500, OgPostPrep.longestPostableMillis(source, 500));
    }

    @Test
    void aClipThatCannotBeReadIsUnreadable() throws IOException {
        Path junk = dir.resolve("junk.avi");
        Files.write(junk, new byte[400]);
        failed(Problem.UNREADABLE, OgPostPrep.reel(junk, OgFilter.NONE, 0, 1000));
        failed(Problem.UNREADABLE, OgPostPrep.reel(dir.resolve("missing.avi"), OgFilter.NONE, 0, 1000));
        failed(Problem.UNREADABLE, OgPostPrep.reel(null, OgFilter.NONE, 0, 1000));
        assertEquals(0, OgPostPrep.longestPostableMillis(junk, 0));
        assertEquals(0, OgPostPrep.longestPostableMillis(null, 0));
    }

    @Test
    void aTrimThatSelectsNothingIsUnreadable() throws IOException {
        Path source = clip("two.avi", 40, 2000, new short[0]);
        failed(Problem.UNREADABLE, OgPostPrep.reel(source, OgFilter.NONE, 1500, 1500));
        failed(Problem.UNREADABLE, OgPostPrep.reel(source, OgFilter.NONE, 1500, 500));
        failed(Problem.UNREADABLE, OgPostPrep.reel(source, OgFilter.NONE, 2000, 3000));
    }

    @Test
    void aClipWhoseFirstFrameIsNotAPictureIsUnreadable() throws IOException {
        Path file = dir.resolve("bad-frame.avi");
        try (ClipFile.Writer w = new ClipFile.Writer(file, FRAME_W, FRAME_H)) {
            w.add(new byte[] {9, 9, 9, 9});
            w.finish(50);
        }
        failed(Problem.UNREADABLE, OgPostPrep.reel(file, OgFilter.NONE, 0, 50));
    }
}
