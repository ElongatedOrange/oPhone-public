package com.elongatedorange.ophone.core.data;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class ClipFileTest {
    @TempDir Path dir;

    private static byte[] bytes(int length, int seed) {
        byte[] b = new byte[length];
        for (int i = 0; i < length; i++) b[i] = (byte) (seed + i);
        return b;
    }

    @Test
    void framesComeBackAsTheyWentIn() throws IOException {
        Path file = dir.resolve("a.avi");
        byte[] odd = bytes(101, 3), even = bytes(64, 9), last = bytes(7, 1);
        try (ClipFile.Writer w = new ClipFile.Writer(file, 360, 640)) {
            w.add(odd);
            w.add(even);
            w.add(last);
            short[] sound = new short[ClipFile.SOUND_RATE + 7];
            for (int i = 0; i < sound.length; i++) sound[i] = (short) (i * 3);
            w.finish(150, sound);
        }
        try (ClipFile.Reader r = ClipFile.Reader.open(file)) {
            assertEquals(3, r.frames());
            assertArrayEquals(odd, r.frame(0));
            assertArrayEquals(even, r.frame(1));
            assertArrayEquals(last, r.frame(2));
            assertThrows(IOException.class, () -> r.frame(3));
            short[] sound = r.sound();
            assertEquals(ClipFile.SOUND_RATE + 7, sound.length);
            assertEquals((short) ((ClipFile.SOUND_RATE + 6) * 3), sound[sound.length - 1]);
            assertEquals(50_000, r.microsPerFrame());
        }
    }

    @Test
    void theFileIsAnAviOtherPlayersCanRead() throws IOException {
        Path file = dir.resolve("b.avi");
        try (ClipFile.Writer w = new ClipFile.Writer(file, 360, 640)) {
            for (int i = 0; i < 4; i++) w.add(bytes(50, i));
            w.finish(200);
        }
        ByteBuffer b = ByteBuffer.wrap(Files.readAllBytes(file)).order(ByteOrder.LITTLE_ENDIAN);
        assertEquals(b.capacity() - 8, b.getInt(4), "the RIFF size covers the whole file");
        assertEquals(50_000, b.getInt(32), "microseconds a frame");
        assertEquals(4, b.getInt(48), "frames");
        assertEquals(360, b.getInt(64));
        assertEquals(640, b.getInt(68));
        assertEquals('M' | 'J' << 8 | 'P' << 16 | 'G' << 24, b.getInt(112), "motion JPEG");
        assertEquals(2, b.getInt(56), "a picture stream and a sound stream");
        assertEquals('a' | 'u' << 8 | 'd' << 16 | 's' << 24, b.getInt(232));
        assertEquals(ClipFile.SOUND_RATE, b.getInt(300), "samples a second");
        assertEquals(20.0, b.getInt(132) / (double) b.getInt(128), 0.001, "rate over scale is frames a second");
        int moviSize = b.getInt(ClipFile.MOVI_AT - 4);
        assertEquals('i' | 'd' << 8 | 'x' << 16 | '1' << 24, b.getInt(ClipFile.MOVI_AT + moviSize));
    }

    @Test
    void anUnfinishedOrDamagedFileIsRefused() throws IOException {
        Path unfinished = dir.resolve("c.avi");
        try (ClipFile.Writer w = new ClipFile.Writer(unfinished, 360, 640)) {
            w.add(bytes(40, 1));
        }
        assertThrows(IOException.class, () -> ClipFile.Reader.open(unfinished));

        Path junk = dir.resolve("d.avi");
        Files.write(junk, bytes(600, 5));
        assertThrows(IOException.class, () -> ClipFile.Reader.open(junk));

        Path empty = dir.resolve("e.avi");
        try (ClipFile.Writer w = new ClipFile.Writer(empty, 360, 640)) {
            assertThrows(IOException.class, () -> w.finish(10));
        }
    }

    @Test
    void theIndexKeepsClipsNewestFirstAndDeletesTheirFiles() throws IOException {
        ClipIndex index = new ClipIndex(dir.resolve("videos"));
        assertTrue(index.list().isEmpty());
        String a = index.newId(), b = index.newId();
        for (String id : List.of(a, b)) {
            Files.write(index.fileFor(id), bytes(10, 1));
            Files.write(index.posterFor(id), bytes(10, 2));
        }
        index.add(new Clip(a, a + ".avi", 1000, false, 2000, 40, 360, 640));
        index.add(new Clip(b, b + ".avi", 5000, true, 61_000, 900, 360, 640));

        ClipIndex reloaded = new ClipIndex(dir.resolve("videos"));
        List<Clip> clips = reloaded.list();
        assertEquals(List.of(b, a), clips.stream().map(Clip::id).toList());
        assertTrue(clips.get(0).selfie());
        assertEquals("1:01", clips.get(0).length());
        assertEquals("0:02", clips.get(1).length());
        assertEquals(0, clips.get(1).frameAt(0));
        assertEquals(20, clips.get(1).frameAt(1000));
        assertEquals(39, clips.get(1).frameAt(1999));
        assertEquals(0, clips.get(1).frameAt(2000), "it loops");

        reloaded.delete(b);
        assertEquals(List.of(a), reloaded.list().stream().map(Clip::id).toList());
        assertTrue(Files.notExists(dir.resolve("videos").resolve(b + ".avi")));
        assertTrue(Files.notExists(dir.resolve("videos").resolve(b + ".png")));
        assertTrue(ClipIndex.none().list().isEmpty());
        assertThrows(IOException.class, () -> ClipIndex.none().fileFor(a));
    }
}
