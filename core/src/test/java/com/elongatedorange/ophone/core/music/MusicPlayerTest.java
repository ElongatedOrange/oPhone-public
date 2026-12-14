package com.elongatedorange.ophone.core.music;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.elongatedorange.ophone.core.call.Calls;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class MusicPlayerTest {
    FakeMusicOutput out;
    Calls.Phase phase;
    MusicPlayer player;

    @BeforeEach
    void setUp() {
        out = new FakeMusicOutput("a", "b", "c", "d");
        phase = Calls.Phase.IDLE;
        player = new MusicPlayer(out, () -> phase, 42L);
    }

    private void ticks(int n) {
        for (int i = 0; i < n; i++) player.tick();
    }

    private void endTrack() {
        out.active = false;
        ticks(MusicPlayer.END_TICKS);
    }

    private String current() {
        return player.current().map(Track::id).orElse(null);
    }

    @Test
    void startsIdleAndListsTheOutputsTracks() {
        assertEquals(out.tracks, player.tracks());
        assertEquals(Optional.empty(), player.current());
        assertFalse(player.playing());
        assertFalse(player.heldForCall());
        assertFalse(player.shuffle());
        assertFalse(player.repeat());
        ticks(50);
        assertEquals(List.of(), out.log, "an idle player never touches the output");
    }

    @Test
    void playStartsTheTrack() {
        player.play("b");
        assertEquals(List.of("start b"), out.log);
        assertTrue(player.playing());
        assertEquals("b", current());
        ticks(100);
        assertEquals(List.of("start b"), out.log, "nothing more while it sounds");
    }

    @Test
    void playOfAnUnknownTrackDoesNothing() {
        player.play("zzz");
        assertEquals(List.of(), out.log);
        assertFalse(player.playing());
        player.play("a");
        player.play("zzz");
        assertEquals("a", current());
        assertEquals(List.of("start a"), out.log);
    }

    @Test
    void fiveSilentTicksInARowEndTheTrackAndTheNextStarts() {
        player.play("a");
        out.active = false;
        ticks(4);
        assertEquals("a", current());
        assertEquals(List.of("start a"), out.log);
        player.tick();
        assertEquals("b", current());
        assertEquals(List.of("start a", "start b"), out.log);
        assertTrue(player.playing());
    }

    @Test
    void silentTicksMustBeInARow() {
        player.play("a");
        for (int i = 0; i < 10; i++) {
            out.active = false;
            ticks(4);
            out.active = true;
            player.tick();
        }
        assertEquals(List.of("start a"), out.log);
    }

    @Test
    void afterTheLastTrackItStopsWithoutRepeat() {
        player.play("d");
        endTrack();
        assertFalse(player.playing());
        assertEquals(List.of("d"), out.started());
        ticks(50);
        assertEquals(List.of("d"), out.started());
    }

    @Test
    void afterTheLastTrackItGoesBackToTheFirstWithRepeat() {
        player.setRepeat(true);
        assertTrue(player.repeat());
        player.play("c");
        endTrack();
        endTrack();
        endTrack();
        assertEquals(List.of("c", "d", "a", "b"), out.started());
        assertTrue(player.playing());
    }

    @Test
    void shuffleFollowsTheSeedAndNeverRepeatsATrackAtOnce() {
        player.setShuffle(true);
        player.setRepeat(true);
        assertTrue(player.shuffle());
        player.play("a");
        for (int i = 0; i < 200; i++) endTrack();
        List<String> order = out.started();
        assertEquals(201, order.size());
        for (int i = 1; i < order.size(); i++) {
            assertNotEquals(order.get(i - 1), order.get(i), "immediate repeat at " + i);
        }
        assertEquals(4, new HashSet<>(order.subList(0, 4)).size(), "a round plays every track once");
        assertNotEquals(List.of("a", "b", "c", "d", "a", "b", "c", "d"), order.subList(0, 8));

        FakeMusicOutput out2 = new FakeMusicOutput("a", "b", "c", "d");
        MusicPlayer second = new MusicPlayer(out2, () -> Calls.Phase.IDLE, 42L);
        second.setShuffle(true);
        second.setRepeat(true);
        second.play("a");
        for (int i = 0; i < 200; i++) {
            out2.active = false;
            for (int t = 0; t < MusicPlayer.END_TICKS; t++) second.tick();
        }
        assertEquals(order, out2.started());

        FakeMusicOutput out3 = new FakeMusicOutput("a", "b", "c", "d");
        MusicPlayer third = new MusicPlayer(out3, () -> Calls.Phase.IDLE, 7L);
        third.setShuffle(true);
        third.setRepeat(true);
        third.play("a");
        for (int i = 0; i < 200; i++) {
            out3.active = false;
            for (int t = 0; t < MusicPlayer.END_TICKS; t++) third.tick();
        }
        assertNotEquals(order, out3.started());
    }

    @Test
    void shuffleWithoutRepeatStopsAfterEveryTrackHasPlayed() {
        player.setShuffle(true);
        player.play("c");
        for (int i = 0; i < 10; i++) endTrack();
        List<String> order = out.started();
        assertEquals(4, order.size());
        assertEquals(4, new HashSet<>(order).size());
        assertFalse(player.playing());
    }

    @Test
    void aSingleTrackRepeats() {
        out.tracks = List.of(new Track("a", "A"));
        player.setRepeat(true);
        player.setShuffle(true);
        player.play("a");
        endTrack();
        endTrack();
        assertEquals(List.of("a", "a", "a"), out.started());
    }

    @Test
    void aCallStopsTheSoundAndHoldsTheTrack() {
        player.play("b");
        for (Calls.Phase busy : new Calls.Phase[] {Calls.Phase.OUTGOING, Calls.Phase.INCOMING,
                Calls.Phase.CONNECTING, Calls.Phase.ACTIVE}) {
            phase = busy;
            player.tick();
            assertTrue(player.heldForCall(), busy.toString());
            assertFalse(out.active, busy.toString());
        }
        assertEquals(List.of("start b", "stop"), out.log);
        ticks(100);
        assertEquals(List.of("start b", "stop"), out.log);
        assertTrue(player.playing());
        assertEquals("b", current());

        phase = Calls.Phase.ENDED;
        player.tick();
        assertFalse(player.heldForCall());
        assertEquals(List.of("start b", "stop", "start b"), out.log, "from its beginning");
        phase = Calls.Phase.IDLE;
        ticks(20);
        assertEquals(List.of("start b", "stop", "start b"), out.log);
    }

    @Test
    void notPlayingIsNotHeldByACall() {
        phase = Calls.Phase.ACTIVE;
        ticks(10);
        assertFalse(player.heldForCall());
        assertEquals(List.of(), out.log);
        phase = Calls.Phase.IDLE;
        ticks(10);
        assertEquals(List.of(), out.log);
    }

    @Test
    void playDuringACallChangesTheHeldTrackWithoutSound() {
        player.play("a");
        phase = Calls.Phase.ACTIVE;
        player.tick();
        player.play("c");
        assertEquals(List.of("a"), out.started());
        assertTrue(player.heldForCall());
        assertTrue(player.playing());
        assertEquals("c", current());
        player.next();
        assertEquals("d", current());
        player.previous();
        assertEquals("c", current());
        assertEquals(List.of("a"), out.started());
        assertFalse(out.active);
        phase = Calls.Phase.IDLE;
        player.tick();
        assertEquals(List.of("a", "c"), out.started());
    }

    @Test
    void playWhenACallHasJustBegunMakesNoSound() {
        player.play("a");
        phase = Calls.Phase.INCOMING;
        player.play("b");
        assertEquals(List.of("a"), out.started());
        assertFalse(out.active);
        assertTrue(player.heldForCall());
    }

    @Test
    void stoppingDuringACallReleasesTheHold() {
        player.play("a");
        phase = Calls.Phase.ACTIVE;
        player.tick();
        player.toggle();
        assertFalse(player.playing());
        assertFalse(player.heldForCall());
        phase = Calls.Phase.IDLE;
        ticks(10);
        assertEquals(List.of("a"), out.started());
    }

    @Test
    void soundsResetRestartsTheCurrentTrackRatherThanSkippingIt() {
        player.play("b");
        out.active = false;
        player.soundsReset();
        assertEquals(List.of("start b", "start b"), out.log);
        ticks(20);
        assertEquals("b", current());
        assertEquals(List.of("b", "b"), out.started());
    }

    @Test
    void soundsResetAfterSilentTicksStillRestarts() {
        player.play("b");
        out.active = false;
        ticks(4);
        player.soundsReset();
        out.active = false;
        ticks(4);
        assertEquals(List.of("b", "b"), out.started());
        assertEquals("b", current());
    }

    @Test
    void soundsResetWhenNotPlayingOrHeldDoesNothing() {
        player.soundsReset();
        assertEquals(List.of(), out.log);
        player.play("a");
        phase = Calls.Phase.ACTIVE;
        player.tick();
        player.soundsReset();
        assertEquals(List.of("start a", "stop"), out.log);
    }

    @Test
    void soundsResetThatCannotRestartStopsOnTheSameTrack() {
        player.play("b");
        out.failing.add("b");
        out.active = false;
        player.soundsReset();
        assertFalse(player.playing());
        assertEquals("b", current());
        assertEquals(List.of("b", "b"), out.started());
    }

    @Test
    void aTrackThatCannotStartIsSkippedOnce() {
        out.failing.add("b");
        player.play("b");
        assertEquals(List.of("b", "c"), out.started());
        assertEquals("c", current());
        assertTrue(player.playing());
    }

    @Test
    void twoFailuresInARowStopNeverALoop() {
        out.failing.addAll(List.of("a", "b", "c", "d"));
        player.setRepeat(true);
        player.play("b");
        assertEquals(List.of("b", "c"), out.started());
        assertFalse(player.playing());
        ticks(100);
        assertEquals(List.of("b", "c"), out.started());
        assertFalse(out.active);
    }

    @Test
    void aFailureAtTheEndOfATrackSkipsOnceToo() {
        out.failing.addAll(List.of("b", "c"));
        player.play("a");
        endTrack();
        assertEquals(List.of("a", "b", "c"), out.started());
        assertFalse(player.playing());
        ticks(50);
        assertEquals(3, out.started().size());
    }

    @Test
    void toggleStopsAndStartsFromTheBeginning() {
        player.toggle();
        assertEquals(List.of("start a"), out.log);
        assertTrue(player.playing());
        player.toggle();
        assertFalse(player.playing());
        assertEquals("a", current());
        assertEquals(List.of("start a", "stop"), out.log);
        ticks(20);
        assertEquals(List.of("start a", "stop"), out.log, "stopped is not ended");
        player.toggle();
        assertEquals(List.of("start a", "stop", "start a"), out.log);
    }

    @Test
    void toggleWithNoTracksDoesNothing() {
        out.tracks = List.of();
        player.toggle();
        player.next();
        player.previous();
        assertFalse(player.playing());
        assertEquals(List.of(), out.log);
        assertEquals(Optional.empty(), player.current());
    }

    @Test
    void nextAndPreviousWrapAndKeepPlaying() {
        player.play("c");
        player.next();
        player.next();
        assertEquals("a", current());
        player.previous();
        player.previous();
        assertEquals("c", current());
        assertEquals(List.of("c", "d", "a", "d", "c"), out.started());
        assertTrue(player.playing());
    }

    @Test
    void nextAndPreviousWhileStoppedOnlyChoose() {
        player.next();
        assertEquals("a", current());
        player.next();
        assertEquals("b", current());
        player.previous();
        player.previous();
        assertEquals("d", current());
        assertFalse(player.playing());
        assertEquals(List.of(), out.log);
        player.toggle();
        assertEquals(List.of("start d"), out.log);
    }

    @Test
    void previousUnderShuffleGoesBackThroughWhatPlayed() {
        player.setShuffle(true);
        player.play("a");
        player.next();
        player.next();
        List<String> played = new ArrayList<>(out.started());
        player.previous();
        assertEquals(played.get(1), current());
        player.previous();
        assertEquals("a", current());
    }

    @Test
    void aTrackThatLeftTheListIsSkipped() {
        player.play("b");
        out.tracks = List.of(new Track("a", "A"), new Track("c", "C"));
        out.failing.add("b");
        endTrack();
        assertTrue(player.playing());
        assertTrue(List.of("a", "c").contains(current()));
    }

    @Test
    void aCallPhaseSupplierThatFailsCountsAsNoCall() {
        MusicPlayer p = new MusicPlayer(out, () -> { throw new IllegalStateException("x"); }, 1L);
        p.play("a");
        p.tick();
        assertFalse(p.heldForCall());
        assertEquals(List.of("start a"), out.log);
        MusicPlayer q = new MusicPlayer(out, () -> null, 1L);
        q.tick();
        assertFalse(q.heldForCall());
    }

    @Test
    void stopKeepsTheChosenTrack() {
        player.play("c");
        player.stop();
        assertFalse(player.playing());
        assertEquals("c", current());
        assertEquals(List.of("start c", "stop"), out.log);
        ticks(20);
        assertEquals(List.of("start c", "stop"), out.log);
        player.stop();
        assertEquals(List.of("start c", "stop"), out.log);
    }

    @Test
    void leavingTheWorldWhileHeldStopsOnTheChosenTrackAndTheCallEndingStartsNothing() {
        player.play("b");
        phase = Calls.Phase.ACTIVE;
        player.tick();
        assertTrue(player.heldForCall());
        out.failing.addAll(List.of("a", "b", "c", "d"));
        player.stop();
        assertFalse(player.playing());
        assertFalse(player.heldForCall());
        assertEquals("b", current());
        phase = Calls.Phase.ENDED;
        ticks(5);
        phase = Calls.Phase.IDLE;
        ticks(20);
        assertEquals("b", current(), "not skipped");
        assertEquals(List.of("b"), out.started());
    }

    @Test
    void aPausedGameDoesNotEndTheTrack() {
        player.play("a");
        out.active = true;
        ticks(20_000);
        assertEquals("a", current());
        assertEquals(List.of("a"), out.started());
        out.active = false;
        ticks(MusicPlayer.END_TICKS);
        assertEquals(List.of("a", "b"), out.started());
    }

    @Test
    void audibleIsTheOutputs() {
        assertTrue(player.audible());
        out.audible = false;
        assertFalse(player.audible());
    }
}
