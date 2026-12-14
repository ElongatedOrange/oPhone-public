package com.elongatedorange.ophone.core.call;

import static org.junit.jupiter.api.Assertions.assertEquals;

import com.elongatedorange.ophone.core.call.Calls.Phase;
import com.elongatedorange.ophone.core.call.RingCadence.Cue;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

class RingCadenceTest {
    final List<String> out = new ArrayList<>();
    final RingCadence cadence = new RingCadence(new RingCadence.Player() {
        @Override public void play(Cue cue) { out.add(cue.name()); }
        @Override public void stop() { out.add("stop"); }
    });

    private void ticks(int n, Phase phase, boolean quiet) {
        for (int i = 0; i < n; i++) cadence.tick(phase, quiet);
    }

    private void ticks(int n, Phase phase) {
        ticks(n, phase, false);
    }

    @Test void idleIsSilent() {
        ticks(200, Phase.IDLE);
        assertEquals(List.of(), out);
    }

    @Test void incomingRingsAtOnceThenEveryTwoSeconds() {
        ticks(1, Phase.INCOMING);
        assertEquals(List.of("stop", "RING"), out);
        out.clear();
        ticks(39, Phase.INCOMING);
        assertEquals(List.of(), out);
        ticks(1, Phase.INCOMING);
        assertEquals(List.of("RING"), out);
        out.clear();
        ticks(80, Phase.INCOMING);
        assertEquals(List.of("RING", "RING"), out);
        assertEquals(40, RingCadence.RING_TICKS);
    }

    @Test void outgoingRingsBackAtOnceThenEveryThreeSeconds() {
        ticks(1, Phase.OUTGOING);
        assertEquals(List.of("stop", "RINGBACK"), out);
        out.clear();
        ticks(59, Phase.OUTGOING);
        assertEquals(List.of(), out);
        ticks(1, Phase.OUTGOING);
        assertEquals(List.of("RINGBACK"), out);
        assertEquals(60, RingCadence.RINGBACK_TICKS);
    }

    @Test void phaseChangeStopsAtOnceAndConnectPlaysOnce() {
        ticks(10, Phase.OUTGOING);
        out.clear();
        ticks(1, Phase.CONNECTING);
        assertEquals(List.of("stop"), out);
        out.clear();
        ticks(100, Phase.CONNECTING);
        assertEquals(List.of(), out);
        ticks(100, Phase.ACTIVE);
        assertEquals(List.of("stop", "CONNECT"), out);
    }

    @Test void endPlaysOnceOnEnded() {
        ticks(5, Phase.ACTIVE);
        out.clear();
        ticks(40, Phase.ENDED);
        assertEquals(List.of("stop", "END"), out);
        out.clear();
        ticks(5, Phase.IDLE);
        assertEquals(List.of("stop"), out);
    }

    @Test void declinedRingJustStops() {
        ticks(5, Phase.INCOMING);
        out.clear();
        ticks(5, Phase.IDLE);
        assertEquals(List.of("stop"), out);
    }

    @Test void quietRingIsSilentButOtherCuesPlay() {
        ticks(100, Phase.INCOMING, true);
        assertEquals(List.of("stop"), out);
        out.clear();
        ticks(1, Phase.ACTIVE, true);
        assertEquals(List.of("stop", "CONNECT"), out);
    }

    @Test void turningDoNotDisturbOnWhileRingingStopsTheRing() {
        ticks(5, Phase.INCOMING);
        out.clear();
        ticks(100, Phase.INCOMING, true);
        assertEquals(List.of("stop"), out);
        out.clear();
        ticks(1, Phase.INCOMING, false);
        assertEquals(List.of("stop", "RING"), out);
    }

    @Test void aThrowingPlayerDoesNotEscape() {
        RingCadence c = new RingCadence(new RingCadence.Player() {
            @Override public void play(Cue cue) { throw new IllegalStateException("boom"); }
            @Override public void stop() { throw new IllegalStateException("boom"); }
        });
        for (int i = 0; i < 100; i++) c.tick(Phase.INCOMING, false);
    }
}
