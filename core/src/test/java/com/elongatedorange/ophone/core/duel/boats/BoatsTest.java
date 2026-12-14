package com.elongatedorange.ophone.core.duel.boats;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.elongatedorange.ophone.core.duel.DuelRules.Result;
import com.elongatedorange.ophone.core.duel.boats.Fleet.Boat;
import com.elongatedorange.ophone.protocol.DuelOp;
import com.elongatedorange.ophone.protocol.Limits;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Random;
import org.junit.jupiter.api.Test;

class BoatsTest {
    static final String SALT_A = "0123456789abcdef0123456789abcdef", SALT_B = "ffeeddccbbaa99887766554433221100";
    static final Fleet FLEET_A = FleetTest.fleet(FleetTest.TEXT);
    static final Fleet FLEET_B = FleetTest.fleet("40v50v60v70v07h");
    static final String SECRET_A = Boats.secret(SALT_A, FLEET_A), SECRET_B = Boats.secret(SALT_B, FLEET_B);

    final Boats rules = new Boats();

    static String at(int col, int row) {
        return "" + col + row;
    }

    static String at(int square) {
        return at(square % 8, square / 8);
    }

    static List<Integer> hull(Fleet f) {
        List<Integer> out = new ArrayList<>();
        for (Boat b : f.boats()) for (int s : b.squares()) out.add(s);
        return out;
    }

    static List<Integer> water() {
        List<Integer> out = new ArrayList<>();
        for (int row : new int[] {1, 3, 5}) for (int col = 0; col < 4; col++) out.add(row * 8 + col);
        out.add(58);
        out.add(59);
        return out;
    }

    BoatsState start() {
        return rules.start(Boats.commit(SECRET_A), Boats.commit(SECRET_B));
    }

    BoatsState fire(BoatsState s, int side, int square) {
        String data = rules.compose(s, side, side == 0 ? SECRET_A : SECRET_B, at(square));
        return rules.apply(s, side, DuelOp.MOVE, data).orElseThrow(() -> new AssertionError("refused: " + data));
    }

    BoatsState move(BoatsState s, int side, String data) {
        return rules.apply(s, side, DuelOp.MOVE, data).orElseThrow(() -> new AssertionError("refused: " + data));
    }

    boolean refused(BoatsState s, int side, String data) {
        return rules.apply(s, side, DuelOp.MOVE, data).isEmpty();
    }

    boolean accused(BoatsState s, int side, String data) {
        Optional<BoatsState> after = rules.apply(s, side, DuelOp.MOVE, data);
        return after.isPresent() && after.get().cheat() == side && rules.result(after.get()) == Result.VOID
                && rules.turn(after.get()) == -1 && after.get().fleets().equals(s.fleets());
    }

    boolean fine(BoatsState s, int side, String data) {
        Optional<BoatsState> after = rules.apply(s, side, DuelOp.MOVE, data);
        return after.isPresent() && after.get().cheat() < 0;
    }

    BoatsState playedOut(int winner) {
        List<Integer> target = hull(winner == 0 ? FLEET_B : FLEET_A);
        List<Integer> water = water();
        BoatsState s = start();
        int hits = 0, misses = 0;
        while (hits < target.size()) {
            int side = rules.turn(s);
            s = fire(s, side, side == winner ? target.get(hits++) : water.get(misses++));
        }
        return s;
    }

    BoatsState show(BoatsState s, int side, String secret) {
        return rules.apply(s, side, DuelOp.REVEAL, secret).orElseThrow();
    }

    @Test void theCommitmentIsTheSha256OfSaltColonFleet() {
        assertEquals(SALT_A + ":00h02h04h60v06h", SECRET_A);
        assertEquals(Boats.SECRET, SECRET_A.length());
        assertEquals(128, Boats.SALT_HEX * 4, "bits of salt");
        assertEquals("2:ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad", Boats.commit("abc"));
        assertEquals(Boats.COMMIT, Boats.commit(SECRET_A).length());
        assertNotEquals(Boats.commit(SECRET_A), Boats.commit(Boats.secret(SALT_B, FLEET_A)), "the salt matters");
        assertNotEquals(Boats.commit(SECRET_A), Boats.commit(Boats.secret(SALT_A, FLEET_B)), "the fleet matters");
        assertEquals(Optional.of(FLEET_A), Boats.fleetOf(SECRET_A));
        assertEquals("", Boats.commit(null));
    }

    @Test void aSecretIsExactlyThirtyTwoLowerHexAColonAndAFleet() {
        for (String bad : new String[] {"", ":", SALT_A, SALT_A + ":", SALT_A + ":00h02h04h60v", SALT_A.toUpperCase()
                + ":00h02h04h60v06h", SALT_A.substring(1) + ":00h02h04h60v06h", "g" + SALT_A.substring(1)
                + ":00h02h04h60v06h", SALT_A + ";00h02h04h60v06h", SALT_A + ":00h02h04h60v06h ", SECRET_A + SECRET_A}) {
            assertTrue(Boats.fleetOf(bad).isEmpty(), bad);
        }
        assertTrue(Boats.fleetOf(null).isEmpty());
    }

    @Test void onlyACommitmentMayComeWithAnInvitationOrAnAcceptance() {
        assertTrue(rules.setupOk(Boats.commit(SECRET_A)));
        for (String bad : new String[] {"", "abc", SECRET_A, Boats.commit(SECRET_A).toUpperCase(),
                Boats.commit(SECRET_A) + "0", Boats.commit(SECRET_A).substring(1), "z".repeat(64), Boats.commit(SECRET_A).substring(2),
                "1:" + Boats.commit(SECRET_A).substring(2), "2:" + "z".repeat(64)}) {
            assertFalse(rules.setupOk(bad), bad);
        }
        assertNull(rules.start(Boats.commit(SECRET_A), "nope"));
        assertNull(rules.start("", Boats.commit(SECRET_B)));
        assertNull(rules.start(Boats.commit(SECRET_A), Boats.commit(SECRET_A)), "a copied commitment");
        BoatsState s = start();
        assertEquals(0, rules.turn(s));
        assertEquals(Result.ONGOING, rules.result(s));
        assertEquals(List.of(Optional.empty(), Optional.empty()), s.fleets());
    }

    @Test void theFirstMoveAnswersNothingAndEveryLaterOneAnswersTheShotBeforeIt() {
        BoatsState s = start();
        assertEquals("-40", rules.compose(s, 0, SECRET_A, "40"));
        s = move(s, 0, "-40");
        assertEquals(1, rules.turn(s));
        assertTrue(s.pending(0));
        assertEquals('?', s.mark(0, 4));
        assertEquals("h77", rules.compose(s, 1, SECRET_B, "77"));
        s = move(s, 1, "h77");
        assertEquals('h', s.mark(0, 4));
        assertEquals("m41", rules.compose(s, 0, SECRET_A, "41"));
        s = move(s, 0, "m41");
        assertEquals('m', s.mark(1, 63));
        assertEquals(' ', s.mark(1, 0));
        assertEquals(List.of(4, 12), s.shotsBy(0));
        assertEquals("h", s.answersTo(0));
    }

    @Test void aBoatsLastSquareIsAnsweredWithSunkAndItsLength() {
        BoatsState s = start();
        s = fire(s, 0, 7);
        s = fire(s, 1, 6);
        s = fire(s, 0, 15);
        assertEquals("h", s.answersTo(1));
        assertEquals("s261", rules.compose(s, 1, SECRET_B, "61"));
        s = fire(s, 1, 14);
        assertEquals("h2", s.answersTo(0));
        assertEquals("s233", rules.compose(s, 0, SECRET_A, "33"));
        s = fire(s, 0, 27);
        assertEquals("h2", s.answersTo(1));
        assertEquals(List.of(2), s.sunkLengths(0));
        assertEquals(1, s.sunkCount(1));
        assertEquals(List.of(new Boat(7, 0, false, 2)), s.sunkBy(0));
        assertEquals(List.of(new Boat(6, 0, false, 2)), s.sunkBy(1));
        assertEquals(Result.ONGOING, rules.result(s));
    }

    @Test void aMoveThatIsNotAnAnswerAndAShotIsRefused() {
        BoatsState s = start();
        for (String bad : new String[] {"", "-", "00", "m00", "h00", "s200", "-0", "-000", "-80", "-08", "-a0",
                "- 0", "--0", "-٠٠", "x".repeat(Limits.DUEL_DATA_MAX)}) {
            assertTrue(refused(s, 0, bad), "first move " + bad);
        }
        assertTrue(refused(s, 1, "-00"), "not side 1's turn");
        s = move(s, 0, "-00");
        for (String bad : new String[] {"", "-00", "00", "m", "m0", "m000", "x00", "M00", "s00", "s100", "s500",
                "s2", "s20", "s2000", "sx00", "m80", "m08", "m-1", "h0a", "ms00"}) {
            assertTrue(refused(s, 1, bad), "answering move " + bad);
        }
        assertTrue(refused(s, 0, "m11"), "not side 0's turn");
        assertTrue(refused(s, 2, "m11"));
        assertTrue(refused(s, -1, "m11"));
        assertTrue(rules.apply(null, 0, DuelOp.MOVE, "-00").isEmpty());
        assertTrue(rules.apply(s, 1, DuelOp.MOVE, null).isEmpty());
        assertTrue(rules.apply(s, 1, DuelOp.INVITE, "m00").isEmpty());
        assertTrue(rules.apply(s, 1, DuelOp.RESIGN, "").isEmpty());
    }

    @Test void aSquareIsShotOnlyOnce() {
        BoatsState s = start();
        s = move(s, 0, "-33");
        s = move(s, 1, "m33");
        assertTrue(refused(s, 0, "m33"));
        s = move(s, 0, "m34");
        assertTrue(refused(s, 1, "m33"));
        assertTrue(refused(s, 0, "m35"), "and never two shots running");
    }

    @Test void aBoatReportedSunkWhereNoneCanLieEndsTheGameAsACheat() {
        BoatsState s = start();
        s = move(s, 0, "-00");
        assertTrue(accused(s, 1, "s277"), "sunk by the very first shot: no boat is one square long");
        s = move(s, 1, "h77");
        s = move(s, 0, "m10");
        assertTrue(accused(s, 1, "s376"), "three long, with two squares hit");
        assertTrue(accused(s, 1, "s476"));
        s = move(s, 1, "s276");
        assertEquals(-1, s.cheat());
        assertEquals(List.of(new Boat(0, 0, true, 2)), s.sunkBy(0));
        s = move(s, 0, "m20");
        assertTrue(accused(s, 1, "s275"), "next to the sunk boat only: a square of a sunk boat is not used twice");
        assertTrue(accused(s, 1, "s375"), "nor is there a boat of three made of the sunk two and this square");
        s = move(s, 1, "h75");
        s = move(s, 0, "m30");
        assertTrue(accused(s, 1, "s374"));
        s = move(s, 1, "s274");
        assertEquals(List.of(new Boat(0, 0, true, 2), new Boat(2, 0, true, 2)), s.sunkBy(0));
        s = move(s, 0, "m50");
        s = move(s, 1, "h73");
        s = move(s, 0, "m40");
        assertTrue(accused(s, 1, "s272"), "a third boat of two, though the squares would fit");
        assertTrue(fine(s, 1, "h72"));
        BoatsState over = rules.apply(s, 1, DuelOp.MOVE, "s272").orElseThrow();
        assertTrue(refused(over, 0, "m60"));
        assertTrue(rules.apply(over, 1, DuelOp.REVEAL, SECRET_B).isEmpty());
        assertEquals(Optional.empty(), rules.reveal(over, 0, SECRET_A));
    }

    @Test void aHitBoatThatIsLeftNoRoomEndsTheGameAsACheat() {
        BoatsState s = start();
        List<Integer> target = hull(FLEET_B), water = water();
        for (int i = 0; i < 13; i++) {
            s = fire(s, 0, target.get(i));
            s = fire(s, 1, water.get(i));
        }
        assertEquals("hhh4hh3hh3h2h", s.answersTo(0));
        s = fire(s, 0, 57);
        assertTrue(fine(s, 1, "m" + at(60)), "(0,7) may still be half of a boat going up to (0,6)");
        s = move(s, 1, "m" + at(60));
        s = fire(s, 0, 48);
        assertNull(rules.compose(s, 1, SECRET_B, at(59)), "an honest phone has no move here: its fleet is all sunk");
        assertTrue(accused(s, 1, "m37"), "now the hit at (0,7) has no boat it could belong to");
        assertTrue(accused(s, 1, "h37") && accused(s, 1, "s237"), "and nothing else can be said of open water");
    }

    @Test void plainHitsAreNeverMoreThanBoatsStillAfloatCanTake() {
        int[] hits = {0, 1, 2, 16, 17, 32, 33, 48, 6};
        BoatsState s = start();
        for (int i = 0; i < hits.length; i++) {
            s = move(s, 0, (i == 0 ? "-" : "m") + at(hits[i]));
            s = move(s, 1, "h" + at(40 + i));
            assertEquals(-1, s.cheat(), "hit " + i);
        }
        BoatsState tenth = move(s, 0, "m" + at(63));
        assertTrue(accused(tenth, 1, "h77"), "a tenth would leave some boat all hit and never reported sunk");
        assertTrue(fine(tenth, 1, "m77"));
        assertTrue(accused(move(s, 0, "m" + at(3)), 1, "m77"));
    }

    @Test void whereTouchingBoatsLeaveTwoWaysTheSunkBoatIsNotPlacedUntilItIsCertain() {
        BoatsState s = start();
        s = move(s, 0, "-10");
        s = move(s, 1, "h77");
        s = move(s, 0, "m01");
        s = move(s, 1, "h76");
        s = move(s, 0, "m00");
        s = move(s, 1, "s275");
        assertEquals(2, BoatsState.ways(s.shotsBy(0), s.answersTo(0)).size());
        assertEquals(List.of(), s.sunkBy(0));
        assertEquals(List.of(2), s.sunkLengths(0));
        s = move(s, 0, "m11");
        s = move(s, 1, "s274");
        assertEquals(2, BoatsState.ways(s.shotsBy(0), s.answersTo(0)).size());
        assertEquals(List.of(), s.sunkBy(0));
        assertEquals(2, s.sunkCount(0));
    }

    @Test void thereAreNeverMoreHitsOrMissesThanAFleetAllows() {
        BoatsState s = playedOut(0);
        assertEquals(13, s.answersTo(0).length());
        assertTrue(accused(s, 1, "h00") && accused(s, 1, "s200"));
        assertTrue(fine(s, 1, "m00"), "a lie, but one that only the fleet can give away");
        s = start();
        for (int i = 0; i < 50; i++) {
            s = move(s, 0, (i == 0 ? "-" : "m") + at(i));
            s = move(s, 1, "m" + at(i));
            assertEquals(-1, s.cheat());
        }
        s = move(s, 0, "m" + at(50));
        assertTrue(accused(s, 1, "m" + at(50)), "a fifty-first miss");
        assertTrue(fine(s, 1, "h" + at(50)));
    }

    @Test void honestAnswersAreNeverTakenForACheat() {
        Random random = new Random(2024);
        for (int game = 0; game < 300; game++) {
            Fleet fleet = Fleet.random(random);
            List<Integer> order = new ArrayList<>();
            for (int i = 0; i < 64; i++) order.add(i);
            java.util.Collections.shuffle(order, random);
            StringBuilder answers = new StringBuilder();
            for (int k = 0; k < 64 && !fleet.allSunk(order.subList(0, k + 1)); k++) {
                answers.append(fleet.outcome(order, k));
                BoatsState.Fit fit = BoatsState.fits(order.subList(0, k + 1), answers.toString());
                assertTrue(fit.possible(), fleet.format() + " after " + answers);
                assertFalse(fit.exhausted(), fleet.format() + " after " + answers + ": " + fit.steps() + " steps");
            }
        }
    }

    @Test void theSearchForAFleetThatFitsIsBounded() {
        Random random = new Random(7);
        int most = 0, impossible = 0, exhausted = 0;
        long slowest = 0;
        for (int i = 0; i < 20_000; i++) {
            List<Integer> order = new ArrayList<>();
            for (int sq = 0; sq < 64; sq++) order.add(sq);
            java.util.Collections.shuffle(order, random);
            int n = 1 + random.nextInt(63), hitsIn = 2 + random.nextInt(9);
            StringBuilder answers = new StringBuilder();
            for (int k = 0; k < n; k++) {
                int r = random.nextInt(hitsIn * 4);
                answers.append(r < 4 ? 'h' : r == 4 ? (char) ('2' + random.nextInt(3)) : 'm');
            }
            long t = System.nanoTime();
            BoatsState.Fit fit = BoatsState.fits(order.subList(0, n), answers.toString());
            slowest = Math.max(slowest, System.nanoTime() - t);
            most = Math.max(most, fit.steps());
            if (!fit.possible()) impossible++;
            if (fit.exhausted()) exhausted++;
            assertTrue(fit.steps() <= BoatsState.FIT_STEPS + 1);
            assertTrue(!fit.exhausted() || fit.possible());
        }
        assertTrue(impossible > 1000, "the made-up answers do include impossible ones: " + impossible);
        assertTrue(most <= BoatsState.FIT_STEPS + 1, "most steps " + most);
        assertTrue(slowest < 250_000_000L, "slowest search " + slowest / 1_000_000 + " ms");
        System.out.println("fleet search: most steps " + most + " of " + BoatsState.FIT_STEPS + ", slowest "
                + slowest / 1000 + " us, impossible " + impossible + ", out of steps " + exhausted + " of 20000");
    }

    @Test void theHardestPositionsStayWithinTheLimitToo() {
        Random random = new Random(11);
        int most = 0;
        long slowest = 0;
        for (int i = 0; i < 4_000; i++) {
            int open = 14 + random.nextInt(10);
            List<Integer> order = new ArrayList<>();
            for (int sq = 0; sq < 64; sq++) order.add(sq);
            java.util.Collections.shuffle(order, random);
            List<Integer> shots = new ArrayList<>(order.subList(0, 64 - open));
            String answers = "m".repeat(Math.min(shots.size(), 50));
            shots = shots.subList(0, answers.length());
            long t = System.nanoTime();
            BoatsState.Fit fit = BoatsState.fits(shots, answers);
            slowest = Math.max(slowest, System.nanoTime() - t);
            most = Math.max(most, fit.steps());
            assertTrue(fit.steps() <= BoatsState.FIT_STEPS + 1);
        }
        assertTrue(slowest < 250_000_000L, "slowest search " + slowest / 1_000_000 + " ms");
        System.out.println("fleet search on scattered water: most steps " + most + ", slowest " + slowest / 1000 + " us");
    }

    @Test void composeNeedsAShotAndASecretItCanRead() {
        BoatsState s = move(start(), 0, "-40");
        assertNull(rules.compose(s, 1, SECRET_B, null));
        assertNull(rules.compose(s, 1, SECRET_B, "4"));
        assertNull(rules.compose(s, 1, SECRET_B, "400"));
        assertNull(rules.compose(s, 1, null, "40"));
        assertNull(rules.compose(s, 1, "nonsense", "40"));
        assertNull(rules.compose(s, 1, Boats.secret(SALT_B, FleetTest.fleet("00h00h04h60v06h")), "40"));
        assertNull(rules.compose(null, 1, SECRET_B, "40"));
        assertNull(rules.compose(s, 7, SECRET_B, "40"));
        assertEquals("-zz", rules.compose(start(), 0, null, "zz"), "what apply then refuses");
        assertTrue(refused(start(), 0, "-zz"));
    }

    @Test void theSideWhoseLastBoatWasSunkShowsItsFleetAndThenTheWinnerDoes() {
        BoatsState s = playedOut(0);
        assertEquals(14, s.shotsBy(0).size());
        assertEquals(13, s.shotsBy(1).size());
        assertEquals(1, rules.turn(s), "side 1 is to answer: with its fleet");
        assertEquals(Optional.empty(), rules.reveal(s, 0, SECRET_A));
        assertEquals(Optional.of(SECRET_B), rules.reveal(s, 1, SECRET_B));
        assertNull(rules.compose(s, 1, SECRET_B, "00"), "there is no move that says the last boat is sunk");
        assertTrue(accused(s, 1, "s200") && accused(s, 1, "h00"), "and one made up is a cheat on its face");
        assertTrue(rules.apply(s, 0, DuelOp.REVEAL, SECRET_A).isEmpty(), "the winner does not show first");

        s = show(s, 1, SECRET_B);
        assertEquals(1, s.loser());
        assertEquals(-1, s.cheat());
        assertEquals(Optional.of(FLEET_B), s.fleet(1));
        assertEquals(Result.ONGOING, rules.result(s), "not won before the winner's fleet is checked too");
        assertEquals(-1, rules.turn(s));
        assertEquals(Optional.empty(), rules.reveal(s, 1, SECRET_B), "nothing more is owed by the loser");
        assertEquals(Optional.of(SECRET_A), rules.reveal(s, 0, SECRET_A));
        assertTrue(rules.apply(s, 1, DuelOp.REVEAL, SECRET_B).isEmpty(), "not twice");
        assertTrue(refused(s, 0, "m77") && refused(s, 1, "m77"), "no more shots");

        s = show(s, 0, SECRET_A);
        assertEquals(Result.WON_0, rules.result(s));
        assertEquals(-1, rules.turn(s));
        assertEquals(Optional.of(FLEET_A), s.fleet(0));
        assertEquals(Optional.empty(), rules.reveal(s, 0, SECRET_A));
        assertEquals(Optional.empty(), rules.reveal(s, 1, SECRET_B));
        assertTrue(rules.apply(s, 0, DuelOp.REVEAL, SECRET_A).isEmpty());
        assertEquals(FLEET_B.boats(), s.sunkBy(0), "all five, read from the fleet shown");
        assertEquals(List.of(), s.sunkBy(1));
    }

    @Test void sideOneCanWinTooAndThenSideZeroShowsFirst() {
        BoatsState s = playedOut(1);
        assertEquals(14, s.shotsBy(0).size());
        assertEquals(14, s.shotsBy(1).size());
        assertEquals(Optional.of(SECRET_A), rules.reveal(s, 0, SECRET_A));
        assertEquals(Optional.empty(), rules.reveal(s, 1, SECRET_B));
        s = show(s, 0, SECRET_A);
        assertEquals(Result.ONGOING, rules.result(s));
        s = show(s, 1, SECRET_B);
        assertEquals(Result.WON_1, rules.result(s));
    }

    @Test void noFleetIsShownWhileBoatsAreAfloat() {
        BoatsState s = start();
        assertEquals(Optional.empty(), rules.reveal(s, 0, SECRET_A));
        assertTrue(rules.apply(s, 0, DuelOp.REVEAL, SECRET_A).isEmpty(), "before any shot nothing can be sunk");
        assertTrue(rules.apply(s, 1, DuelOp.REVEAL, SECRET_B).isEmpty());
        s = fire(s, 0, 4);
        assertEquals(Optional.empty(), rules.reveal(s, 1, SECRET_B));
        assertEquals(Optional.empty(), rules.reveal(s, 0, SECRET_A));
        assertTrue(rules.apply(s, 0, DuelOp.REVEAL, SECRET_A).isEmpty(), "side 0 has no shot to answer");
        assertEquals(Optional.empty(), rules.reveal(s, 1, null));
        assertEquals(Optional.empty(), rules.reveal(s, 1, "nonsense"));
        assertEquals(Optional.empty(), rules.reveal(null, 1, SECRET_B));
        BoatsState early = show(s, 1, SECRET_B);
        assertEquals(Result.VOID, rules.result(early));
        assertEquals(1, early.cheat());
    }

    @Test void aMissSaidOnAHitComesOutWhenTheFleetIsShown() {
        BoatsState s = start();
        s = fire(s, 0, 4);
        s = move(s, 1, "m00");
        List<Integer> target = hull(FLEET_A), water = water();
        for (int i = 1; i < target.size(); i++) {
            s = fire(s, 0, water.get(i - 1));
            s = fire(s, 1, target.get(i));
        }
        assertEquals(Optional.of(SECRET_A), rules.reveal(s, 0, SECRET_A));
        s = show(s, 0, SECRET_A);
        assertEquals(Result.ONGOING, rules.result(s), "the liar has not won");
        s = show(s, 1, SECRET_B);
        assertEquals(Result.VOID, rules.result(s));
        assertEquals(1, s.cheat());
        assertEquals(Optional.of(FLEET_B), s.fleet(1), "the fleet that gives the lie is kept to be shown");
        assertEquals(-1, rules.turn(s));
        assertEquals(Optional.empty(), rules.reveal(s, 0, SECRET_A));
        assertTrue(rules.apply(s, 1, DuelOp.REVEAL, SECRET_B).isEmpty());
    }

    @Test void aHitSaidOnAMissOrAWrongLengthComesOutToo() {
        for (String lie : new String[] {"a hit on a miss", "a hit on a sinking", "a sinking on a hit"}) {
            BoatsState s = start();
            if (lie.equals("a hit on a miss")) {
                s = fire(s, 0, 0);
                s = move(s, 1, "h77");
            } else if (lie.equals("a hit on a sinking")) {
                s = fire(s, 0, 7);
                s = fire(s, 1, 63);
                s = fire(s, 0, 15);
                s = move(s, 1, "h75");
            } else {
                s = fire(s, 0, 4);
                s = fire(s, 1, 63);
                s = fire(s, 0, 12);
                s = move(s, 1, "s275");
            }
            assertEquals(-1, s.cheat(), lie + ": not impossible on its face");
            List<Integer> water = water();
            int w = 0;
            for (int square : hull(FLEET_B)) {
                if (s.cheat() >= 0 || s.shotsBy(0).contains(square)) continue;
                s = fire(s, 0, square);
                if (FLEET_B.allSunk(s.shotsBy(0))) break;
                s = fire(s, 1, water.get(w++));
            }
            if (s.cheat() < 0) s = show(s, 1, SECRET_B);
            assertEquals(Result.VOID, rules.result(s), lie);
            assertEquals(1, s.cheat(), lie);
        }
    }

    @Test void aFleetThatIsNotTheOneCommittedToIsVoid() {
        BoatsState s = playedOut(0);
        Fleet movedFleet = FLEET_B.with(4, new Boat(1, 7, true, 2));
        for (String other : new String[] {Boats.secret(SALT_B, movedFleet), Boats.secret(SALT_A, FLEET_B)}) {
            BoatsState end = show(s, 1, other);
            assertEquals(Result.VOID, rules.result(end));
            assertEquals(1, end.cheat());
            assertEquals(Optional.empty(), end.fleet(1), "a fleet nobody committed to is not shown as theirs");
        }
        BoatsState t = show(s, 1, SECRET_B);
        BoatsState end = show(t, 0, Boats.secret(SALT_A, FLEET_A.with(3, new Boat(4, 6, true, 2))));
        assertEquals(Result.VOID, rules.result(end));
        assertEquals(0, end.cheat());
        assertEquals(1, end.loser());
    }

    @Test void aCommittedFleetThatIsNotLegalIsVoidWhenShown() {
        for (String text : new String[] {"00h00h04h60v06h", "50h02h04h60v06h", "00h30v04h60v06h",
                "00h04h02h60v06h", "00h02h04h06h60v"}) {
            String secret = SALT_A + ":" + text;
            BoatsState s = rules.start(Boats.commit(secret), Boats.commit(SECRET_B));
            List<Integer> target = hull(FLEET_B), water = water();
            s = move(s, 0, "-" + at(target.get(0)));
            for (int i = 1; i < target.size(); i++) {
                s = fire(s, 1, water.get(i - 1));
                s = move(s, 0, "m" + at(target.get(i)));
            }
            s = show(s, 1, SECRET_B);
            assertEquals(Optional.of(secret), rules.reveal(s, 0, secret), "an unmodified phone shows what it has");
            BoatsState end = show(s, 0, secret);
            assertEquals(Result.VOID, rules.result(end), text);
            assertEquals(0, end.cheat());
            assertEquals(Optional.empty(), end.fleet(0));
        }
    }

    @Test void aFleetWithBoatsMissingOrOfOtherSizesCannotEvenBeWritten() {
        BoatsState s = playedOut(0);
        for (String text : new String[] {"00h02h04h06h", "00h02h04h60v06h70v", "00h402h304h306h260v2"}) {
            String secret = SALT_B + ":" + text;
            BoatsState end = show(s, 1, secret);
            assertEquals(Result.VOID, rules.result(end), text);
        }
    }

    @Test void anythingElseSentAsAFleetIsVoidAndNothingThrows() {
        BoatsState owed = playedOut(0);
        Random random = new Random(24);
        List<String> garbage = new ArrayList<>(List.of("", " ", "void", ":", "null", SECRET_B + " ", SECRET_B.toUpperCase(),
                SECRET_B.substring(1), "\u0000", "💣".repeat(100), "x".repeat(Limits.DUEL_DATA_MAX),
                "{\"fleet\":[]}"));
        for (int i = 0; i < 300; i++) {
            StringBuilder sb = new StringBuilder();
            int n = random.nextInt(60);
            for (int j = 0; j < n; j++) sb.append((char) (random.nextBoolean() ? random.nextInt(128) : random.nextInt()));
            garbage.add(sb.toString());
        }
        BoatsState mid = fire(start(), 0, 4);
        BoatsState shown = show(owed, 1, SECRET_B);
        for (String g : garbage) {
            BoatsState end = show(owed, 1, g);
            assertEquals(Result.VOID, rules.result(end));
            assertEquals(1, end.cheat());
            assertEquals(Result.VOID, rules.result(show(shown, 0, g)), "the winner's");
            assertTrue(refused(mid, 1, g));
            assertTrue(refused(start(), 0, g));
            assertFalse(rules.setupOk(g));
            assertNull(rules.start(g, g));
            rules.compose(mid, 1, g, g);
            rules.reveal(owed, 1, g);
            rules.reveal(mid, 1, g);
            assertTrue(rules.apply(end, 0, DuelOp.REVEAL, g).isEmpty(), "nothing follows a void game");
            assertTrue(rules.apply(end, 0, DuelOp.MOVE, g).isEmpty());
        }
    }

    @Test void everyMoveOfAWholeGameIsShortAndHoldsNothingOfTheSecret() {
        BoatsState s = start();
        List<Integer> target = hull(FLEET_B);
        List<Integer> water = water();
        for (int i = 0; i < target.size(); i++) {
            String a = rules.compose(s, 0, SECRET_A, at(target.get(i)));
            assertTrue(a.matches("(-|m|h|s[234])[0-7][0-7]"), a);
            s = move(s, 0, a);
            if (i == target.size() - 1) break;
            String b = rules.compose(s, 1, SECRET_B, at(water.get(i)));
            assertTrue(b.matches("(m|h|s[234])[0-7][0-7]"), b);
            s = move(s, 1, b);
        }
        assertEquals("hhh4hh3hh3h2h", s.answersTo(0));
        assertEquals("mmmmmmmmmmmm", s.answersTo(1).substring(0, 12));
        assertTrue(SECRET_B.length() <= Limits.DUEL_DATA_MAX);
    }
}
