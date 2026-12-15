package com.elongatedorange.ophone.core.phone;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.ByteBuffer;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

class VoiceMixerTest {
    record Added(long at, int count) {}

    static final class Sink implements FrameSink {
        long position;
        final List<Added> added = new ArrayList<>();

        @Override public void frame(ByteBuffer rgba) {}

        @Override public int soundRate() { return 24000; }

        @Override public long soundPosition() { return position; }

        @Override public void addSound(long atSample, short[] mono, int count) {
            added.add(new Added(atSample, count));
        }
    }

    final Sink sink = new Sink();
    final VoiceMixer mixer = new VoiceMixer(sink);

    @Test void theMixerRunsAtTheRecordingsRate() {
        assertEquals(24000, mixer.rate());
    }

    @Test void theFirstChunkEndsAtTheRecordingsPosition() {
        sink.position = 4800;
        mixer.accept(new short[480], 480);
        assertEquals(List.of(new Added(4320, 480)), sink.added);
    }

    @Test void chunksFollowEachOtherWhileTheClocksAgree() {
        sink.position = 4800;
        mixer.accept(new short[480], 480);
        sink.position = 5290;
        mixer.accept(new short[480], 480);
        assertEquals(4800, sink.added.get(1).at());
    }

    @Test void voiceIsDroppedRatherThanPiledUpWhileTheRecordingStalls() {
        sink.position = 4800;
        mixer.accept(new short[480], 480);
        for (int i = 0; i < 50; i++) mixer.accept(new short[480], 480);
        long written = sink.added.stream().mapToLong(Added::count).sum();
        assertTrue(written <= 480 + VoiceMixer.RESYNC_SAMPLES + 480, "wrote " + written);
        for (int i = 1; i < sink.added.size(); i++) {
            assertEquals(sink.added.get(i - 1).at() + 480, sink.added.get(i).at(), "chunk " + i + " overlaps");
        }
    }

    @Test void voiceCarriesOnInStepOnceTheRecordingMovesAgain() {
        sink.position = 4800;
        mixer.accept(new short[480], 480);
        for (int i = 0; i < 50; i++) mixer.accept(new short[480], 480);
        sink.position = 4800 + 24000;
        mixer.accept(new short[480], 480);
        assertEquals(4800 + 24000 - 480, sink.added.get(sink.added.size() - 1).at());
    }

    @Test void driftInsideTheToleranceIsLeftAlone() {
        sink.position = 4800;
        mixer.accept(new short[480], 480);
        sink.position = 5280 + VoiceMixer.RESYNC_SAMPLES;
        mixer.accept(new short[480], 480);
        assertEquals(4800, sink.added.get(1).at());
    }
}
