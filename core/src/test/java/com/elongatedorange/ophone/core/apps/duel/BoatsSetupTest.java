package com.elongatedorange.ophone.core.apps.duel;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.elongatedorange.ophone.core.duel.DuelPair;
import com.elongatedorange.ophone.core.duel.DuelView;
import com.elongatedorange.ophone.core.duel.DuelView.Status;
import com.elongatedorange.ophone.core.duel.Duels;
import com.elongatedorange.ophone.core.duel.boats.Boats;
import com.elongatedorange.ophone.core.duel.boats.BoatsState;
import com.elongatedorange.ophone.core.duel.boats.Fleet;
import com.elongatedorange.ophone.core.testing.RecordingCanvas;
import com.elongatedorange.ophone.core.ui.Theme;
import com.elongatedorange.ophone.protocol.Card;
import com.elongatedorange.ophone.protocol.DuelKind;
import com.elongatedorange.ophone.protocol.DuelOp;
import java.nio.file.Path;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Random;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class BoatsSetupTest {
    static final byte[] SALT = {0, 1, 2, 3, 4, 5, 6, 7, 8, 9, 10, 11, 12, 13, 14, (byte) 0xff};

    private static BoatsSetup setup(long seed) {
        return new BoatsSetup(new Random(seed), SALT::clone);
    }

    private static boolean tap(BoatsSetup s, float[] at) {
        return s.onTap(at[0], at[1]);
    }

    private static List<String> drawn(BoatsSetup s) {
        RecordingCanvas c = new RecordingCanvas();
        s.draw(c);
        return c.calls();
    }

    private static boolean says(List<String> calls, String text, int colour) {
        return calls.stream().anyMatch(c -> c.startsWith("text(" + text + ", ") && c.contains(", " + colour + ", "));
    }

    private static int freeSpot(Fleet f, int boat) {
        for (int square = 0; square < 64; square++) {
            Fleet moved = f.with(boat, f.boats().get(boat).movedTo(square % 8, square / 8));
            if (f.boatAt(square) < 0 && moved.playable() && moved.boats().get(boat).col() == square % 8
                    && moved.boats().get(boat).row() == square / 8) {
                return square;
            }
        }
        throw new AssertionError("no room");
    }

    @Test void itStartsWithALegalFleetLaidOutByChanceAndIsNotReadyByItself() {
        BoatsSetup s = setup(1);
        assertTrue(s.fleet().legal());
        assertEquals(Fleet.random(new Random(1)), s.fleet());
        assertNotEquals(s.fleet(), setup(2).fleet());
        assertEquals(Optional.empty(), s.data());
        assertEquals(Optional.empty(), s.secret());
        assertEquals(-1, s.chosen());
        assertNotEquals(new BoatsSetup().fleet(), new BoatsSetup().fleet(), "a fresh seed each time");
    }

    @Test void itDrawsThePondTheFiveBoatsAndThreeButtonsInsideTheBox() {
        List<String> calls = drawn(setup(1));
        assertEquals(64, calls.stream().filter(c -> c.endsWith(", " + BoatsBoard.WATER + ")")
                || c.endsWith(", " + BoatsBoard.WATER_DEEP + ")")).count());
        assertEquals(5, calls.stream().filter(c -> c.endsWith(", " + BoatsBoard.HULL + ")")).count());
        assertTrue(says(calls, BoatsSetup.HINT, Theme.TEXT_DIM));
        assertTrue(says(calls, BoatsSetup.SIZES, Theme.TEXT_DIM));
        assertTrue(says(calls, BoatsSetup.ROTATE, 0xFF48484A), "nothing is chosen");
        assertTrue(says(calls, BoatsSetup.SHUFFLE, Theme.ACCENT));
        assertTrue(says(calls, BoatsSetup.READY, Theme.TEXT));
        assertFalse(calls.stream().anyMatch(c -> c.startsWith("image(")));
        for (String call : calls) {
            if (!call.startsWith("fill")) continue;
            String[] a = call.substring(call.indexOf('(') + 1, call.length() - 1).split(", ");
            float x = Float.parseFloat(a[0]), y = Float.parseFloat(a[1]), w = Float.parseFloat(a[2]),
                    h = Float.parseFloat(a[3]);
            assertTrue(x >= DuelScreen.BOARD_X - 0.01f && x + w <= DuelScreen.BOARD_X + DuelScreen.BOARD_W + 0.01f
                    && y >= DuelScreen.BOARD_Y - 0.01f && y + h <= DuelScreen.BOARD_Y + DuelScreen.BOARD_H + 0.01f, call);
        }
    }

    @Test void aTapOnABoatChoosesItAndATapOnWaterMovesItThere() {
        BoatsSetup s = setup(1);
        Fleet before = s.fleet();
        Fleet.Boat boat = before.boats().get(2);
        assertTrue(tap(s, BoatsSetup.squareCentre(boat.squares()[1])));
        assertEquals(2, s.chosen());
        assertEquals(before, s.fleet(), "choosing moves nothing");
        assertTrue(says(drawn(s), BoatsSetup.CHOSEN, Theme.TEXT_DIM));
        assertTrue(says(drawn(s), BoatsSetup.ROTATE, Theme.ACCENT));
        assertEquals(1, drawn(s).stream().filter(c -> c.startsWith("fillRoundRect(")
                && c.endsWith(", " + Theme.ACCENT + ")")).count() - 1, "the chosen boat's outline, and Ready");

        int to = freeSpot(before, 2);
        assertTrue(tap(s, BoatsSetup.squareCentre(to)));
        assertEquals(new Fleet.Boat(to % 8, to / 8, boat.across(), 3), s.fleet().boats().get(2));
        assertEquals(2, s.chosen(), "it stays chosen, to be moved again or turned");
        assertTrue(s.fleet().playable());
        assertTrue(tap(s, BoatsSetup.squareCentre(s.fleet().boats().get(0).squares()[0])));
        assertEquals(0, s.chosen());
        Fleet now = s.fleet();
        if (now.boatAt(63) < 0) {
            tap(s, BoatsSetup.squareCentre(63));
            assertTrue(s.fleet().boats().get(0).inPond());
            assertTrue(s.fleet().boats().get(0).covers(63));
        }
    }

    @Test void aTapOnWaterWithNothingChosenChangesNothingAndTapsElsewhereAreNotTheSetUps() {
        BoatsSetup s = setup(1);
        Fleet before = s.fleet();
        int water = 0;
        while (before.boatAt(water) >= 0) water++;
        assertTrue(tap(s, BoatsSetup.squareCentre(water)));
        assertEquals(before, s.fleet());
        assertEquals(-1, s.chosen());
        assertFalse(s.onTap(180, 100), "the header");
        assertFalse(s.onTap(180, 700), "below the box");
        assertFalse(s.onTap(180, BoatsSetup.POND_Y + BoatsSetup.POND + 20), "between the pond and the buttons");
        assertFalse(s.onTap(Float.NaN, Float.NaN));
        assertTrue(tap(s, BoatsSetup.buttonCentre(0)), "Rotate with nothing chosen is taken and does nothing");
        assertEquals(before, s.fleet());
    }

    @Test void rotateTurnsTheChosenBoatAndKeepsItOnThePond() {
        BoatsSetup s = setup(1);
        for (int boat = 0; boat < 5; boat++) {
            Fleet.Boat b = s.fleet().boats().get(boat);
            tap(s, BoatsSetup.squareCentre(b.squares()[0]));
            if (s.chosen() != boat) continue;
            tap(s, BoatsSetup.buttonCentre(0));
            Fleet.Boat turned = s.fleet().boats().get(boat);
            assertEquals(!b.across(), turned.across());
            assertEquals(b.length(), turned.length());
            assertTrue(turned.inPond());
            assertEquals(b.turned(), turned);
        }
    }

    @Test void readyIsOnlyForAFleetWithNoTwoBoatsOnOneSquare() {
        BoatsSetup s = setup(1);
        Fleet f = s.fleet();
        boolean overlapped = false;
        for (int boat = 0; boat < 5 && !overlapped; boat++) {
            for (int square = 0; square < 64 && !overlapped; square++) {
                if (f.boatAt(square) >= 0) continue;
                Fleet moved = f.with(boat, f.boats().get(boat).movedTo(square % 8, square / 8));
                if (moved.playable()) continue;
                tap(s, BoatsSetup.squareCentre(f.boats().get(boat).squares()[0]));
                tap(s, BoatsSetup.squareCentre(square));
                assertEquals(moved, s.fleet());
                overlapped = true;
            }
        }
        assertTrue(overlapped);
        assertFalse(s.fleet().playable());
        List<String> calls = drawn(s);
        assertTrue(says(calls, BoatsSetup.OVERLAP, Theme.DANGER));
        assertTrue(says(calls, BoatsSetup.READY, 0xFF48484A));
        assertTrue(calls.stream().anyMatch(c -> c.startsWith("fillRoundRect(") && c.endsWith(", " + Theme.DANGER + ")")),
                "the boat in the way is outlined");
        assertTrue(tap(s, BoatsSetup.buttonCentre(2)));
        assertEquals(Optional.empty(), s.data());
        assertEquals(Optional.empty(), s.secret());
        assertTrue(tap(s, BoatsSetup.buttonCentre(1)));
        assertTrue(s.fleet().legal());
        assertEquals(-1, s.chosen());
        assertNotEquals(f, s.fleet());
        tap(s, BoatsSetup.buttonCentre(2));
        assertTrue(s.data().isPresent());
    }

    @Test void readyCommitsToTheFleetUnderAFreshSaltAndKeepsTheSecretHere() {
        BoatsSetup s = setup(3);
        assertTrue(tap(s, BoatsSetup.buttonCentre(2)));
        String secret = s.secret().orElseThrow();
        assertEquals("000102030405060708090a0b0c0d0eff:" + s.fleet().format(), secret);
        assertEquals(Optional.of(s.fleet()), Boats.fleetOf(secret));
        assertTrue(Boats.fleetOf(secret).orElseThrow().legal());
        assertEquals(Optional.of(Boats.commit(secret)), s.data());
        assertTrue(new Boats().setupOk(s.data().get()));
        assertFalse(s.data().get().contains(s.fleet().format()));
        tap(s, BoatsSetup.buttonCentre(1));
        assertEquals(Optional.empty(), s.data());
        assertEquals(Optional.empty(), s.secret());
    }

    @Test void boatsMovedOutOfOrderAreCommittedInTheFleetsOneLegalOrder() {
        int reordered = 0;
        for (int seed = 0; seed < 40; seed++) {
            BoatsSetup s = setup(seed);
            for (int boat : new int[] {2, 4}) {
                int earlier = -1;
                for (int square = 0; square < s.fleet().boats().get(boat - 1).first() && earlier < 0; square++) {
                    Fleet moved = s.fleet().with(boat, s.fleet().boats().get(boat).movedTo(square % 8, square / 8));
                    if (s.fleet().boatAt(square) < 0 && moved.playable() && moved.boats().get(boat).first() == square) {
                        earlier = square;
                    }
                }
                if (earlier < 0) continue;
                tap(s, BoatsSetup.squareCentre(s.fleet().boats().get(boat).squares()[0]));
                assertEquals(boat, s.chosen());
                tap(s, BoatsSetup.squareCentre(earlier));
                assertEquals(boat, s.chosen(), "the boat keeps its place in the set-up: it stays the chosen one");
                assertFalse(s.fleet().legal(), "as listed here it is out of order");
                reordered++;
            }
            assertTrue(s.fleet().playable());
            tap(s, BoatsSetup.buttonCentre(2));
            String secret = s.secret().orElseThrow();
            Fleet committed = Boats.fleetOf(secret).orElseThrow();
            assertTrue(committed.legal(), secret);
            assertEquals(s.fleet().canonical(), committed);
            assertEquals(Optional.of(Boats.commit(secret)), s.data());
        }
        assertTrue(reordered > 20, "reordered " + reordered);
    }

    @Test void aSeedForChecksFixesWhereTheBoatsStartAndNothingElse() {
        try {
            BoatsSetup.layoutSeed(42L);
            BoatsSetup a = new BoatsSetup(), b = new BoatsSetup();
            assertEquals(Fleet.random(new Random(42)), a.fleet());
            assertEquals(a.fleet(), b.fleet());
            tap(a, BoatsSetup.buttonCentre(2));
            tap(b, BoatsSetup.buttonCentre(2));
            assertNotEquals(a.secret(), b.secret(), "the salt is fresh all the same");
        } finally {
            BoatsSetup.layoutSeed(null);
        }
        assertNotEquals(new BoatsSetup().fleet(), new BoatsSetup().fleet());
    }

    @Test void theRealSaltIsSixteenBytesThatDifferEveryTime() {
        Set<String> salts = new HashSet<>(), commits = new HashSet<>();
        for (int i = 0; i < 50; i++) {
            BoatsSetup s = new BoatsSetup(new Random(5), new BoatsSetup().saltSource());
            tap(s, BoatsSetup.buttonCentre(2));
            String secret = s.secret().orElseThrow();
            assertTrue(secret.matches("[0-9a-f]{32}:" + s.fleet().format()), secret);
            salts.add(secret.substring(0, 32));
            commits.add(s.data().orElseThrow());
        }
        assertEquals(50, salts.size(), "the same fleet never commits the same way twice");
        assertEquals(50, commits.size());
    }

    @Test void aSaltThatCannotBeHadLeavesTheSetUpUnready() {
        BoatsSetup none = new BoatsSetup(new Random(1), () -> null);
        tap(none, BoatsSetup.buttonCentre(2));
        assertEquals(Optional.empty(), none.data());
        BoatsSetup shortSalt = new BoatsSetup(new Random(1), () -> new byte[4]);
        tap(shortSalt, BoatsSetup.buttonCentre(2));
        assertEquals(Optional.empty(), shortSalt.data());
        BoatsSetup failing = new BoatsSetup(new Random(1), () -> {
            throw new IllegalStateException("no randomness");
        });
        assertTrue(tap(failing, BoatsSetup.buttonCentre(2)));
        assertEquals(Optional.empty(), failing.data());
    }

    @Test void theGameScreenInvitesAndAcceptsThroughTheSetUpAndTheFleetNeverLeavesThePhone(@TempDir Path dir) {
        DuelPair p = new DuelPair(dir);
        DuelScreen.Host alice = host(p.a), bob = host(p.b);
        DuelScreen a = DuelScreen.invite(alice, DuelPair.BOB, DuelKind.BOATS);
        assertNotNull(a);
        assertTrue(a.settingUp());
        a.draw(new RecordingCanvas());
        assertTrue(p.a.duels().all().isEmpty(), "nothing is sent before Ready");
        float[] ready = BoatsSetup.buttonCentre(2);
        assertTrue(a.onTap(ready[0], ready[1]));
        assertFalse(a.settingUp());
        p.pump();
        Card.Duel invite = p.a.taken.getFirst();
        assertEquals(DuelOp.INVITE, invite.op());
        assertTrue(invite.data().matches("2:[0-9a-f]{64}"), invite.data());

        String id = a.duelId();
        DuelScreen b = DuelScreen.accept(bob, id);
        assertTrue(b.settingUp());
        b.draw(new RecordingCanvas());
        assertTrue(b.onTap(ready[0], ready[1]));
        p.pump();
        assertEquals(Status.ACTIVE, p.a.game(id).status());
        assertTrue(p.b.taken.getFirst().data().matches("2:[0-9a-f]{64}"));
        assertNotEquals(invite.data(), p.b.taken.getFirst().data());

        RecordingCanvas c = new RecordingCanvas();
        a.draw(c);
        assertEquals(15, c.calls().stream().filter(s -> s.endsWith(", " + BoatsBoard.HULL + ")")).count());
        float[] at = ((BoatsBoard) a.board()).squareCentre(0);
        assertTrue(a.onTap(at[0], at[1]));
        p.pump();
        assertEquals("-00", p.a.taken.getLast().data());
        assertEquals(List.of(0), ((BoatsState) p.b.game(id).state()).shotsBy(0));
        b.draw(new RecordingCanvas());
        at = ((BoatsBoard) b.board()).squareCentre(9);
        assertTrue(b.onTap(at[0], at[1]));
        p.pump();
        assertTrue(p.b.taken.getLast().data().matches("[mh]11"), p.b.taken.getLast().data());
        DuelView v = p.a.game(id);
        assertTrue(v.myTurn());
    }

    private static DuelScreen.Host host(DuelPair.Side side) {
        return new DuelScreen.Host() {
            @Override public Duels duels() { return side.duels(); }

            @Override public String name(UUID peer) { return side.name.equals("Alice") ? "Bob" : "Alice"; }
        };
    }
}
