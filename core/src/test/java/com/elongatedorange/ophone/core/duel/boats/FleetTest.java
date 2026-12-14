package com.elongatedorange.ophone.core.duel.boats;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.elongatedorange.ophone.core.duel.boats.Fleet.Boat;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Random;
import java.util.Set;
import org.junit.jupiter.api.Test;

class FleetTest {
    static final String TEXT = "00h02h04h60v06h";

    static Fleet fleet(String text) {
        return Fleet.parse(text).orElseThrow();
    }

    @Test void theTextFormIsFiveTriplesOfColumnRowAndDirectionAndReadsBack() {
        Fleet f = fleet(TEXT);
        assertEquals(List.of(new Boat(0, 0, true, 4), new Boat(0, 2, true, 3), new Boat(0, 4, true, 3),
                new Boat(6, 0, false, 2), new Boat(0, 6, true, 2)), f.boats());
        assertEquals(TEXT, f.format());
        assertTrue(f.legal());
        assertArrayEquals(new int[] {0, 1, 2, 3}, f.boats().get(0).squares());
        assertArrayEquals(new int[] {6, 14}, f.boats().get(3).squares());
        assertEquals(Fleet.HULL, f.boats().stream().mapToInt(Boat::length).sum());
    }

    @Test void whatIsNotExactlyAFleetsTextIsNotRead() {
        for (String bad : new String[] {"", "00h", "00h02h04h60v", "00h02h04h60v06h00h", "00h02h04h60v06x",
                "80h02h04h06h60v", "08h02h04h06h60v", "00H02h04h06h60v", "-0h02h04h06h60v", "00h 2h04h06h60v",
                "٠٠h02h04h06h60v", "00h02h04h06h60\n"}) {
            assertTrue(Fleet.parse(bad).isEmpty(), bad);
        }
        assertTrue(Fleet.parse(null).isEmpty());
    }

    @Test void boatsMayTouchButNotOverlapNorLeaveThePond() {
        assertTrue(fleet("00h01h02h03h23h").legal(), "packed side by side");
        assertFalse(fleet("00h00h04h60v06h").legal(), "two on one square");
        assertFalse(fleet("00h30v04h60v06h").legal(), "crossing at one square");
        assertFalse(fleet("50h02h04h60v06h").legal(), "the long boat runs off the right edge");
        assertFalse(fleet("00h02h04h06h67v").legal(), "the last boat runs off the bottom");
        assertTrue(fleet("40h02h04h06h66v").legal(), "right up to both edges");
    }

    @Test void theBoatsAreFiveOfTheLengthsFourThreeThreeTwoTwoInThatOrder() {
        Fleet f = fleet(TEXT);
        List<Boat> four = new ArrayList<>(f.boats().subList(0, 4));
        assertFalse(new Fleet(four).legal(), "a boat missing");
        List<Boat> six = new ArrayList<>(f.boats());
        six.add(new Boat(6, 7, true, 2));
        assertFalse(new Fleet(six).legal(), "a boat too many");
        assertFalse(f.with(4, new Boat(0, 6, true, 3)).legal(), "a boat too long");
        assertFalse(f.with(0, new Boat(0, 0, true, 3)).with(1, new Boat(0, 2, true, 4)).legal(), "out of order");
        assertFalse(f.with(0, new Boat(-1, 0, true, 4)).legal());
        assertFalse(new Fleet(List.of()).legal());
    }

    @Test void aShotIsAMissAHitOrSinksItsBoat() {
        Fleet f = fleet(TEXT);
        List<Integer> shots = List.of(63, 6, 0, 1, 14, 2, 3);
        assertEquals(Fleet.MISS, f.outcome(shots, 0));
        assertEquals(Fleet.HIT, f.outcome(shots, 1));
        assertEquals(Fleet.HIT, f.outcome(shots, 2));
        assertEquals(Fleet.HIT, f.outcome(shots, 3));
        assertEquals('2', f.outcome(shots, 4), "the second square of the boat in column 6");
        assertEquals(Fleet.HIT, f.outcome(shots, 5));
        assertEquals('4', f.outcome(shots, 6));
        assertFalse(f.allSunk(shots));
        List<Integer> all = new ArrayList<>();
        for (Boat b : f.boats()) for (int s : b.squares()) all.add(s);
        assertFalse(f.allSunk(all.subList(0, all.size() - 1)));
        assertTrue(f.allSunk(all));
        assertEquals('2', f.outcome(all, all.size() - 1));
    }

    @Test void aLayoutHasOneLegalListingBoatsOfOneLengthByTheirFirstSquares() {
        Fleet f = fleet(TEXT);
        Fleet threesSwapped = fleet("00h04h02h60v06h"), twosSwapped = fleet("00h02h04h06h60v");
        assertFalse(threesSwapped.legal(), "the boats of three out of order");
        assertFalse(twosSwapped.legal(), "the boats of two out of order");
        assertTrue(threesSwapped.playable() && twosSwapped.playable());
        assertEquals(f, threesSwapped.canonical());
        assertEquals(f, twosSwapped.canonical());
        assertEquals(f, fleet("00h04h02h06h60v").canonical());
        assertEquals(f, f.canonical());
        assertEquals(TEXT, twosSwapped.canonical().format());
        assertFalse(fleet("00h00h04h60v06h").playable(), "sorting does not mend an overlap");
        for (int seed = 0; seed < 200; seed++) {
            Fleet made = Fleet.random(new Random(seed));
            assertEquals(made, made.canonical());
            List<Boat> b = made.boats();
            assertFalse(new Fleet(List.of(b.get(0), b.get(2), b.get(1), b.get(3), b.get(4))).legal());
            assertFalse(new Fleet(List.of(b.get(0), b.get(1), b.get(2), b.get(4), b.get(3))).legal());
        }
    }

    @Test void layingOutByChanceEndsWhateverTheChanceIs() {
        Random stuck = new Random() {
            @Override public int nextInt(int bound) { return 0; }

            @Override public boolean nextBoolean() { return true; }
        };
        Fleet f = Fleet.random(stuck);
        assertTrue(f.legal());
        assertEquals(fleet(TEXT), f);
        Random[] odd = {new Random() {
            @Override public int nextInt(int bound) { return bound - 1; }

            @Override public boolean nextBoolean() { return false; }
        }};
        assertTrue(Fleet.random(odd[0]).legal());
    }

    @Test void aBoatIsMovedAndTurnedOnlyAsFarAsThePondAllows() {
        Boat b = new Boat(0, 0, true, 4);
        assertEquals(new Boat(4, 7, true, 4), b.movedTo(7, 7));
        assertEquals(new Boat(2, 3, true, 4), b.movedTo(2, 3));
        assertEquals(new Boat(0, 0, true, 4), b.movedTo(-3, -1));
        assertEquals(new Boat(4, 4, false, 4), new Boat(4, 7, true, 4).turned());
        assertEquals(new Boat(4, 7, true, 4), new Boat(7, 7, false, 1 + 3).movedTo(7, 7).turned().movedTo(4, 7));
        assertTrue(new Boat(4, 4, false, 4).turned().inPond());
        assertTrue(b.covers(3) && !b.covers(4) && !b.covers(8) && !b.covers(-1));
    }

    @Test void overlapsNamesTheBoatsThatShareASquare() {
        Fleet f = fleet("00h30v04h60v06h");
        assertTrue(f.overlaps(0));
        assertTrue(f.overlaps(1));
        assertFalse(f.overlaps(2));
        assertEquals(0, f.boatAt(3), "the first of the two");
        assertEquals(-1, f.boatAt(63));
    }

    @Test void aFleetLaidOutByChanceIsLegalAndFollowsItsSeed() {
        Set<String> seen = new HashSet<>();
        for (int seed = 0; seed < 300; seed++) {
            Fleet f = Fleet.random(new Random(seed));
            assertTrue(f.legal(), f.format());
            assertEquals(f, fleet(f.format()));
            seen.add(f.format());
        }
        assertTrue(seen.size() > 290, "layouts differ: " + seen.size());
        assertEquals(Fleet.random(new Random(7)), Fleet.random(new Random(7)));
        assertNotEquals(Fleet.random(new Random(7)), Fleet.random(new Random(8)));
    }
}
