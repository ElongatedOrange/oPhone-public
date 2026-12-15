package com.elongatedorange.ophone.core.phone;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;

import com.elongatedorange.ophone.core.data.Clip;
import com.elongatedorange.ophone.core.data.ClipFile;
import com.elongatedorange.ophone.core.data.ClipIndex;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.file.Path;
import java.util.Arrays;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class ClipRecorderSoundTest {
    @TempDir Path dir;
    ClipIndex clips;
    ClipRecorder recorder;
    long nanos;

    @BeforeEach
    void setUp() throws IOException {
        clips = new ClipIndex(dir.resolve("clips"));
        recorder = ClipRecorder.start(clips, false, 0L, () -> nanos);
        byte[] rgba = new byte[ClipRecorder.WIDTH * ClipRecorder.HEIGHT * 4];
        for (int i = 0; i <= 20; i++) {
            recorder.frame(ByteBuffer.wrap(rgba));
            nanos += 50_000_000L;
        }
    }

    private short[] finishAndReadSound() throws IOException {
        Clip clip = recorder.finish();
        assertNotNull(clip);
        try (ClipFile.Reader reader = ClipFile.Reader.open(clips.path(clip.id()).orElseThrow())) {
            return reader.sound();
        }
    }

    private static short[] filled(int length, int value) {
        short[] chunk = new short[length];
        Arrays.fill(chunk, (short) value);
        return chunk;
    }

    @Test void adjacentChunksJoinWithoutAGap() throws IOException {
        short[] chunk = filled(480, 1000);
        recorder.addSound(0, chunk, 480);
        recorder.addSound(480, chunk, 480);
        short[] sound = finishAndReadSound();
        for (int i = 0; i < 960; i++) assertEquals(1000, sound[i], "sample " + i);
        assertEquals(0, sound[960]);
    }

    @Test void soundAddsToWhatIsAlreadyThereAndClips() throws IOException {
        short[] loud = filled(10, 30000);
        recorder.addSound(100, loud, 10);
        recorder.addSound(100, loud, 10);
        assertEquals(Short.MAX_VALUE, finishAndReadSound()[100]);
    }

    @Test void onlyCountSamplesAreUsed() throws IOException {
        recorder.addSound(0, filled(480, 500), 100);
        short[] sound = finishAndReadSound();
        assertEquals(500, sound[99]);
        assertEquals(0, sound[100]);
    }

    @Test void aChunkStartingBeforeZeroKeepsItsTail() throws IOException {
        recorder.addSound(-400, filled(480, 700), 480);
        short[] sound = finishAndReadSound();
        assertEquals(700, sound[0]);
        assertEquals(700, sound[79]);
        assertEquals(0, sound[80]);
    }

    @Test void badCallsAreIgnored() throws IOException {
        recorder.addSound(0, null, 10);
        recorder.addSound(0, new short[] {9, 9, 9, 9}, 5);
        recorder.addSound(0, new short[] {9, 9, 9, 9}, 0);
        recorder.addSound(Long.MAX_VALUE, new short[] {9, 9, 9, 9}, 4);
        recorder.addSound(Long.MIN_VALUE, new short[] {9, 9, 9, 9}, 4);
        assertEquals(0, finishAndReadSound()[0]);
    }
}
