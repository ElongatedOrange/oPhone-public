package com.elongatedorange.ophone.core.games.crossing;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.elongatedorange.ophone.core.games.SoloGame;
import com.elongatedorange.ophone.core.games.crossing.CrossingGame.Dir;
import com.elongatedorange.ophone.core.games.crossing.CrossingGame.End;
import com.elongatedorange.ophone.core.games.crossing.CrossingGame.Generator;
import com.elongatedorange.ophone.core.games.crossing.CrossingGame.Kind;
import com.elongatedorange.ophone.core.games.crossing.CrossingGame.Row;
import com.elongatedorange.ophone.protocol.Game;
import com.elongatedorange.ophone.protocol.ScoreRules;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import org.junit.jupiter.api.Test;

class CrossingGameTest {
    private static final double EPS = 1e-9;
    private static final int ALL = (1 << CrossingGame.COLUMNS) - 1;
    private static final double[] NO_RAFTS = {};

    private static CrossingGame course(Row... rows) {
        return new CrossingGame(i -> i < rows.length ? rows[i] : Row.meadow());
    }

    private static CrossingGame meadow() {
        return course();
    }

    private static void hop(CrossingGame g, Dir dir) {
        g.hop(dir);
        for (int i = 0; i < CrossingGame.HOP_TICKS && !g.over(); i++) g.tick();
    }

    private static void ticks(CrossingGame g, int n) {
        for (int i = 0; i < n && !g.over(); i++) g.tick();
    }

    private static Row river(double velocity, double left, double length) {
        return Row.rafts(velocity, new double[] {left}, new double[] {length});
    }

    private static List<Row> rows(long seed, int count) {
        Generator gen = new Generator(seed);
        List<Row> out = new ArrayList<>();
        for (int i = 0; i < count; i++) out.add(gen.next());
        return out;
    }

    @Test
    void startsInTheMiddleOfRowZeroWithNothingScored() {
        CrossingGame g = new CrossingGame(1);
        assertTrue(g instanceof SoloGame);
        assertEquals(0, g.hen().row());
        assertEquals(CrossingGame.START_COLUMN, g.hen().column());
        assertEquals(CrossingGame.START_COLUMN + 0.5, g.hen().x());
        assertEquals(0, g.score());
        assertFalse(g.over());
        assertEquals(End.NONE, g.end());
        assertEquals(Dir.FORWARD, g.facing());
    }

    @Test
    void aHopIsMadeOnTheNextTickNotBefore() {
        CrossingGame g = meadow();
        g.hop(Dir.FORWARD);
        assertEquals(0, g.hen().row(), "nothing happens between ticks");
        assertEquals(0, g.score());
        g.tick();
        assertEquals(1, g.hen().row());
        assertEquals(1, g.score());
    }

    @Test
    void hopsInAllFourDirections() {
        CrossingGame g = meadow();
        hop(g, Dir.FORWARD);
        hop(g, Dir.FORWARD);
        hop(g, Dir.LEFT);
        assertEquals(3, g.hen().column());
        assertEquals(Dir.LEFT, g.facing());
        hop(g, Dir.RIGHT);
        hop(g, Dir.RIGHT);
        assertEquals(5, g.hen().column());
        hop(g, Dir.BACK);
        assertEquals(1, g.hen().row());
        assertEquals(2, g.score(), "going back takes nothing off the score");
        assertEquals(Dir.BACK, g.facing());
    }

    @Test
    void oneAskIsOneHop() {
        CrossingGame g = meadow();
        g.hop(Dir.FORWARD);
        ticks(g, 40);
        assertEquals(1, g.hen().row(), "a hop is not repeated");
    }

    @Test
    void theHenIsFreeAgainFourTicksAfterAHop() {
        CrossingGame g = meadow();
        for (int tick = 1; tick <= 40; tick++) {
            g.hop(Dir.FORWARD);
            g.tick();
            assertEquals((tick + 3) / 4, g.hen().row(), "tick " + tick);
        }
    }

    @Test
    void aHopAskedForDuringAHopWaitsForItAndTheLatestAskWins() {
        CrossingGame g = meadow();
        g.hop(Dir.FORWARD);
        g.tick();
        g.hop(Dir.FORWARD);
        g.hop(Dir.LEFT);
        ticks(g, 3);
        assertEquals(1, g.hen().row());
        assertEquals(4, g.hen().column(), "still in the first hop");
        g.tick();
        assertEquals(3, g.hen().column(), "the last hop asked for is made on landing");
        ticks(g, 8);
        assertEquals(1, g.hen().row(), "and the one it replaced is forgotten");
    }

    @Test
    void theSidesOfTheFieldAndRocksStopAHop() {
        CrossingGame g = course(Row.meadow(), Row.grass(ALL & ~(1 << 4)));
        hop(g, Dir.FORWARD);
        assertEquals(0, g.hen().row(), "a rock is in the way");
        assertEquals(CrossingGame.HOP_TICKS, g.hopAge(), "no hop was made");
        for (int i = 0; i < 6; i++) hop(g, Dir.LEFT);
        assertEquals(0, g.hen().column());
        for (int i = 0; i < 10; i++) hop(g, Dir.RIGHT);
        assertEquals(8, g.hen().column());
        hop(g, Dir.FORWARD);
        assertEquals(1, g.hen().row(), "round the rock");
        hop(g, Dir.LEFT);
        hop(g, Dir.LEFT);
        hop(g, Dir.LEFT);
        assertEquals(5, g.hen().column(), "a rock stops a sideways hop too");
    }

    @Test
    void aRefusedHopCostsNoTime() {
        CrossingGame g = meadow();
        g.hop(Dir.BACK);
        g.tick();
        g.hop(Dir.FORWARD);
        g.tick();
        assertEquals(1, g.hen().row());
    }

    @Test
    void theHenCannotGoFarBackFromItsFurthestRow() {
        CrossingGame g = meadow();
        for (int i = 0; i < 10; i++) hop(g, Dir.FORWARD);
        for (int i = 0; i < 10; i++) hop(g, Dir.BACK);
        assertEquals(10 - CrossingGame.BACK_ROWS, g.hen().row());
        assertEquals(10 - CrossingGame.BACK_ROWS, g.lowestRow());
        assertEquals(10, g.score());
    }

    @Test
    void aRowsMoversGoRoundALoopWhollyOffTheFieldWhenTheyWrap() {
        Row right = Row.track(0.1, 2.0), left = Row.track(-0.1, 2.0);
        assertEquals(Kind.TRACK, right.kind());
        assertEquals(1, right.movers());
        assertEquals(CrossingGame.CART_LENGTH, right.length(0));
        assertEquals(2.0, right.left(0, 0), EPS);
        assertEquals(3.0, right.left(0, 10), EPS);
        assertEquals(1.0, left.left(0, 10), EPS);
        for (long tick = 0; tick < 2000; tick++) {
            for (Row row : List.of(right, left)) {
                double x = row.left(0, tick);
                assertTrue(x >= -CrossingGame.MARGIN - EPS && x < CrossingGame.LOOP - CrossingGame.MARGIN + EPS);
                double step = Math.abs(row.left(0, tick + 1) - x);
                if (step > 1) {
                    boolean offLeft = Math.min(x, row.left(0, tick + 1)) + row.length(0) <= 0.2;
                    boolean offRight = Math.max(x, row.left(0, tick + 1)) >= CrossingGame.COLUMNS + 0.8;
                    assertTrue(offLeft && offRight, "a wrap is never seen: " + x + " to " + row.left(0, tick + 1));
                }
            }
        }
    }

    @Test
    void aCartEndsTheRunWhenItReachesTheHen() {
        double left = 4.5 - CrossingGame.HEN_HALF - 1.0 - CrossingGame.CART_LENGTH;
        CrossingGame g = course(Row.meadow(), Row.track(0.1, left));
        g.hop(Dir.FORWARD);
        g.tick();
        assertEquals(1, g.hen().row());
        int survived = 1;
        while (!g.over()) {
            g.tick();
            survived++;
        }
        assertEquals(End.CART, g.end());
        assertEquals(11, survived, "touched once the gap of one cell has closed");
        assertEquals(1, g.score(), "the row counts though it was the end");
    }

    @Test
    void hoppingIntoACartEndsTheRunAndCrossingBehindItDoesNot() {
        CrossingGame hit = course(Row.meadow(), Row.track(0, 4.0));
        hop(hit, Dir.FORWARD);
        assertEquals(End.CART, hit.end());
        CrossingGame clear = course(Row.meadow(), Row.track(0, 4.5 + CrossingGame.HEN_HALF));
        hop(clear, Dir.FORWARD);
        hop(clear, Dir.FORWARD);
        assertEquals(End.NONE, clear.end(), "a cart just clear of the hen does not touch it");
        assertEquals(2, clear.score());
    }

    @Test
    void aRaftCarriesTheHenAndTheWaterEndsTheRun() {
        CrossingGame g = course(Row.meadow(), river(0.05, 3.0, 3.0));
        g.hop(Dir.FORWARD);
        g.tick();
        assertEquals(4.5, g.hen().x(), EPS);
        ticks(g, 10);
        assertEquals(5.0, g.hen().x(), EPS, "carried with the raft");
        assertEquals(0.05, g.drift(), EPS);
        assertEquals(End.NONE, g.end());

        CrossingGame wet = course(Row.meadow(), river(0.05, 6.0, 3.0));
        hop(wet, Dir.FORWARD);
        assertEquals(End.WATER, wet.end());
        assertEquals(1, wet.score());
    }

    @Test
    void theEndOfARaftHasALittleGrace() {
        double left = 4.5 + CrossingGame.RAFT_EDGE - 0.01;
        CrossingGame on = course(Row.meadow(), river(0, left, 2.0));
        hop(on, Dir.FORWARD);
        assertEquals(End.NONE, on.end());
        CrossingGame off = course(Row.meadow(), river(0, left + 0.02, 2.0));
        hop(off, Dir.FORWARD);
        assertEquals(End.WATER, off.end());
    }

    @Test
    void sidewaysOnARaftKeepsThePlaceOnItAndOffTheEndIsWater() {
        CrossingGame g = course(Row.meadow(), river(0, 3.2, 2.0));
        hop(g, Dir.FORWARD);
        hop(g, Dir.LEFT);
        assertEquals(3.5, g.hen().x(), EPS);
        assertEquals(End.NONE, g.end());
        hop(g, Dir.LEFT);
        assertEquals(End.WATER, g.end());
    }

    @Test
    void aRaftThatCarriesTheHenPastTheEdgeEndsTheRun() {
        CrossingGame g = course(Row.meadow(), river(0.125, 3.5, 3.0));
        g.hop(Dir.FORWARD);
        g.tick();
        int ticks = 1;
        while (!g.over()) {
            g.tick();
            ticks++;
        }
        assertEquals(End.SWEPT, g.end());
        assertTrue(g.hen().x() >= CrossingGame.COLUMNS);
        assertEquals(37, ticks, "the hop, then 4.5 cells at an eighth of a cell a tick");
    }

    @Test
    void fromARaftTheHenLandsInTheCellItIsOver() {
        CrossingGame g = course(Row.meadow(), river(0.1, 3.0, 3.0), Row.meadow());
        g.hop(Dir.FORWARD);
        ticks(g, 9);
        assertEquals(5.3, g.hen().x(), 1e-6);
        hop(g, Dir.FORWARD);
        assertEquals(2, g.hen().row());
        assertEquals(5.5, g.hen().x(), EPS, "5.3 carried on by a tenth, then the middle of that cell");
        assertEquals(0, g.drift(), EPS);
    }

    @Test
    void fromARaftARockAheadStopsTheHop() {
        CrossingGame g = course(Row.meadow(), river(0, 3.0, 3.0), Row.grass(ALL & ~(1 << 4)));
        hop(g, Dir.FORWARD);
        hop(g, Dir.FORWARD);
        assertEquals(1, g.hen().row());
        assertEquals(End.NONE, g.end());
    }

    @Test
    void raftToRaftKeepsThePlaceAcross() {
        CrossingGame g = course(Row.meadow(), river(0.1, 3.0, 3.0), river(-0.1, 3.0, 4.0));
        g.hop(Dir.FORWARD);
        ticks(g, 4);
        double before = g.hen().x();
        g.hop(Dir.FORWARD);
        g.tick();
        assertEquals(2, g.hen().row());
        assertEquals(before + 0.1, g.hen().x(), EPS, "not moved to the middle of a cell");
        g.tick();
        assertEquals(before, g.hen().x(), EPS, "and now carried the other way");
        assertEquals(End.NONE, g.end());
    }

    @Test
    void aPondIsCrossedOnItsPads() {
        CrossingGame dry = course(Row.meadow(), Row.pads(1 << 4 | 1 << 5));
        hop(dry, Dir.FORWARD);
        assertEquals(End.NONE, dry.end());
        hop(dry, Dir.RIGHT);
        assertEquals(End.NONE, dry.end());
        hop(dry, Dir.RIGHT);
        assertEquals(End.WATER, dry.end(), "no pad there");
        CrossingGame wet = course(Row.meadow(), Row.pads(1 << 3));
        hop(wet, Dir.FORWARD);
        assertEquals(End.WATER, wet.end());
    }

    @Test
    void theFoxCatchesAHenThatStopsGoingForward() {
        CrossingGame g = meadow();
        hop(g, Dir.FORWARD);
        int after = CrossingGame.HOP_TICKS - 1;
        for (; after < CrossingGame.FOX_TICKS - 1; after++) {
            g.hop(after % 8 < 4 ? Dir.LEFT : Dir.RIGHT);
            g.tick();
            assertFalse(g.over(), "tick " + after);
        }
        assertEquals(CrossingGame.FOX_TICKS - 1, g.idleTicks());
        g.tick();
        assertEquals(End.FOX, g.end());
        assertEquals(1, g.score());
    }

    @Test
    void aNewFurthestRowSendsTheFoxBack() {
        CrossingGame g = meadow();
        for (int row = 1; row <= 5; row++) {
            ticks(g, CrossingGame.FOX_TICKS - 5);
            assertFalse(g.over());
            hop(g, Dir.FORWARD);
            assertEquals(CrossingGame.HOP_TICKS - 1, g.idleTicks());
        }
        hop(g, Dir.BACK);
        hop(g, Dir.FORWARD);
        assertTrue(g.idleTicks() > 2 * CrossingGame.HOP_TICKS, "an old row again is not a new one");
    }

    @Test
    void anIdleRunAlwaysEndsWithNothingScored() {
        for (long seed = 0; seed < 50; seed++) {
            CrossingGame g = new CrossingGame(seed);
            int ticks = 0;
            while (!g.over()) {
                g.tick();
                ticks++;
            }
            assertEquals(CrossingGame.FOX_TICKS, ticks);
            assertEquals(End.FOX, g.end());
            assertEquals(0, g.score());
        }
    }

    @Test
    void nothingMovesOnceTheRunIsOver() {
        CrossingGame g = course(Row.meadow(), Row.pads(0));
        hop(g, Dir.FORWARD);
        assertTrue(g.over());
        long ticks = g.ticks();
        g.hop(Dir.BACK);
        g.tick();
        assertEquals(ticks, g.ticks());
        assertEquals(1, g.hen().row());
        assertEquals(End.WATER, g.end());
    }

    @Test
    void sameSeedAndSameInputsAreTheSameGame() {
        for (long seed = 1; seed <= 20; seed++) {
            CrossingGame a = new CrossingGame(seed), b = new CrossingGame(seed);
            Random inputs = new Random(seed * 31);
            for (int tick = 0; tick < 600; tick++) {
                int pick = inputs.nextInt(8);
                if (pick < 5) {
                    Dir dir = pick < 3 ? Dir.FORWARD : pick == 3 ? Dir.LEFT : Dir.RIGHT;
                    a.hop(dir);
                    b.hop(dir);
                }
                a.tick();
                b.tick();
                assertEquals(a.hen(), b.hen());
                assertEquals(a.end(), b.end());
                assertEquals(a.score(), b.score());
            }
        }
        List<Row> one = rows(7, 300), other = rows(7, 300), different = rows(8, 300);
        int same = 0;
        for (int i = 0; i < 300; i++) {
            assertEquals(one.get(i).kind(), other.get(i).kind());
            assertEquals(one.get(i).openMask(), other.get(i).openMask());
            assertEquals(one.get(i).velocity(), other.get(i).velocity());
            if (one.get(i).kind() == different.get(i).kind()) same++;
        }
        assertNotEquals(300, same, "another seed is another course");
    }

    @Test
    void lookingAheadDoesNotChangeTheCourse() {
        CrossingGame looked = new CrossingGame(5), plain = new CrossingGame(5);
        looked.row(400);
        for (int i = 0; i < 200; i++) {
            assertEquals(plain.row(i).kind(), looked.row(i).kind());
            assertEquals(plain.row(i).openMask(), looked.row(i).openMask());
            assertEquals(plain.row(i).velocity(), looked.row(i).velocity());
        }
    }

    @Test
    void theCourseStartsOnOpenGrassAndNeverHasMoreThanFourHazardRowsTogether() {
        boolean[] seen = new boolean[Kind.values().length];
        int longest = 0;
        for (long seed = 0; seed < 300; seed++) {
            List<Row> rows = rows(seed, 800);
            for (int i = 0; i < CrossingGame.START_ROWS; i++) {
                assertEquals(Kind.GRASS, rows.get(i).kind());
                assertEquals(ALL, rows.get(i).openMask());
            }
            int run = 0;
            for (Row row : rows) {
                seen[row.kind().ordinal()] = true;
                run = row.kind() == Kind.GRASS ? 0 : run + 1;
                longest = Math.max(longest, run);
                assertTrue(run <= CrossingGame.MAX_HAZARDS, "seed " + seed);
            }
        }
        assertEquals(CrossingGame.MAX_HAZARDS, longest, "and four together do come up");
        for (Kind kind : Kind.values()) assertTrue(seen[kind.ordinal()], kind + " rows are dealt");
    }

    @Test
    void noStillRowIsAWallOrADeadEnd() {
        int rocky = 0;
        for (long seed = 0; seed < 300; seed++) {
            List<Row> rows = rows(seed, 800);
            for (int i = 0; i < rows.size(); i++) {
                Row row = rows.get(i);
                if (row.kind() == Kind.GRASS) {
                    assertTrue(Integer.bitCount(row.openMask()) >= CrossingGame.MIN_OPEN, "seed " + seed + " row " + i);
                    if (row.openMask() != ALL) rocky++;
                }
                if (row.kind() == Kind.PADS) {
                    assertTrue(Integer.bitCount(row.openMask()) >= CrossingGame.MIN_PADS, "seed " + seed + " row " + i);
                    assertNotEquals(Kind.PADS, rows.get(i - 1).kind(), "ponds do not come in pairs");
                }
                if (row.kind() != Kind.GRASS && row.kind() != Kind.PADS) continue;
                int next = i + 1;
                while (next < rows.size() && rows.get(next).kind() != Kind.GRASS && rows.get(next).kind() != Kind.PADS) next++;
                if (next == rows.size()) continue;
                Row ahead = rows.get(next);
                for (int from = 0; from < CrossingGame.COLUMNS; from++) {
                    if (!row.open(from)) continue;
                    int to = from;
                    while (row.open(to + 1)) to++;
                    boolean way = false;
                    for (int c = from; c <= to; c++) way |= ahead.open(c);
                    assertTrue(way, "seed " + seed + ": row " + i + " columns " + from + "-" + to + " lead nowhere");
                    from = to;
                }
            }
        }
        assertTrue(rocky > 1000, "rocks are common: " + rocky);
    }

    private static double[] gaps(Row row) {
        int n = row.movers();
        Integer[] order = new Integer[n];
        for (int i = 0; i < n; i++) order[i] = i;
        java.util.Arrays.sort(order, (a, b) -> Double.compare(row.left(a, 0), row.left(b, 0)));
        double[] gaps = new double[n];
        for (int k = 0; k < n; k++) {
            int a = order[k], b = order[(k + 1) % n];
            double next = row.left(b, 0) + (k + 1 == n ? CrossingGame.LOOP : 0);
            gaps[k] = next - (row.left(a, 0) + row.length(a));
        }
        return gaps;
    }

    @Test
    void everyTrackHasRoomBetweenItsCartsAndEveryRiverARaftNeverFarOff() {
        for (long seed = 0; seed < 300; seed++) {
            List<Row> rows = rows(seed, 800);
            for (int i = 0; i < rows.size(); i++) {
                Row row = rows.get(i);
                String where = "seed " + seed + " row " + i;
                double speed = Math.abs(row.velocity());
                if (row.kind() == Kind.TRACK) {
                    assertTrue(row.movers() >= 2 && row.movers() <= 3, where);
                    assertTrue(speed > 0.05 && speed <= CrossingGame.MAX_CART_SPEED + EPS, where + ": " + speed);
                    for (double gap : gaps(row)) assertTrue(gap >= CrossingGame.MIN_CART_GAP - EPS, where + ": " + gap);
                    double clearTicks = (CrossingGame.MIN_CART_GAP - 2 * CrossingGame.HEN_HALF) / speed;
                    assertTrue(clearTicks >= 3 * CrossingGame.HOP_TICKS, where + ": clear for " + clearTicks);
                    if (rows.get(i - 1).kind() == Kind.TRACK) {
                        assertTrue(row.velocity() * rows.get(i - 1).velocity() < 0, where + ": tracks side by side run apart");
                    }
                } else if (row.kind() == Kind.RAFTS) {
                    assertEquals(3, row.movers(), where);
                    assertTrue(speed >= CrossingGame.MIN_RAFT_SPEED && speed <= CrossingGame.MAX_RAFT_SPEED + EPS, where);
                    for (int m = 0; m < row.movers(); m++) {
                        assertTrue(row.length(m) >= CrossingGame.MIN_RAFT_LENGTH && row.length(m) <= CrossingGame.MARGIN, where);
                    }
                    for (double gap : gaps(row)) {
                        assertTrue(gap >= 0.8 - EPS && gap <= CrossingGame.MAX_RAFT_GAP, where + ": " + gap);
                        assertTrue(gap / speed < CrossingGame.FOX_TICKS * 0.6, where + ": the wait for a raft");
                    }
                    if (rows.get(i - 1).kind() == Kind.RAFTS) {
                        assertTrue(row.velocity() * rows.get(i - 1).velocity() < 0, where + ": rivers side by side flow apart");
                    }
                } else {
                    assertEquals(0, row.movers());
                    assertEquals(0.0, row.velocity());
                }
            }
        }
    }

    @Test
    void theCourseGetsHarderWithDistanceUpToACap() {
        double earlySpeed = 0, lateSpeed = 0, laterSpeed = 0, earlyRaft = 0, lateRaft = 0;
        int earlyRocks = 0, lateRocks = 0, earlyHazards = 0, lateHazards = 0, laterHazards = 0;
        int earlyN = 0, lateN = 0, laterN = 0, earlyRafts = 0, lateRafts = 0, earlyGrass = 0, lateGrass = 0;
        for (long seed = 0; seed < 300; seed++) {
            List<Row> rows = rows(seed, 1200);
            for (int i = 0; i < rows.size(); i++) {
                Row row = rows.get(i);
                boolean early = i < 60, late = i >= 300 && i < 700, later = i >= 700;
                if (row.kind() != Kind.GRASS) {
                    if (early) earlyHazards++;
                    if (late) lateHazards++;
                    if (later) laterHazards++;
                } else {
                    int rocks = CrossingGame.COLUMNS - Integer.bitCount(row.openMask());
                    if (early) { earlyRocks += rocks; earlyGrass++; }
                    if (late) { lateRocks += rocks; lateGrass++; }
                }
                if (row.kind() == Kind.TRACK) {
                    if (early) { earlySpeed += Math.abs(row.velocity()); earlyN++; }
                    if (late) { lateSpeed += Math.abs(row.velocity()); lateN++; }
                    if (later) { laterSpeed += Math.abs(row.velocity()); laterN++; }
                }
                if (row.kind() == Kind.RAFTS) {
                    if (early) { earlyRaft += row.length(0); earlyRafts++; }
                    if (late) { lateRaft += row.length(0); lateRafts++; }
                }
            }
        }
        assertTrue(lateSpeed / lateN > 1.5 * earlySpeed / earlyN, "carts get faster");
        assertEquals(lateSpeed / lateN, laterSpeed / laterN, 0.004, "and then no faster");
        assertTrue(lateRaft / lateRafts < earlyRaft / earlyRafts - 0.8, "rafts get shorter");
        assertTrue((double) lateRocks / lateGrass > 2.0 * earlyRocks / earlyGrass, "rocks get commoner");
        assertTrue(lateHazards / 400.0 > 1.15 * earlyHazards / 60.0, "and grass rarer");
        assertEquals(lateHazards / 400.0, laterHazards / 500.0, 3.0, "up to a cap");
    }

    @Test
    void aPlayerWhoLooksAheadCrossesEveryCourse() {
        int least = Integer.MAX_VALUE;
        for (long seed = 1; seed <= 60; seed++) {
            CrossingGame g = new CrossingGame(seed);
            CrossingPilot pilot = new CrossingPilot();
            int worstIdle = 0;
            for (int tick = 1; tick <= 4800; tick++) {
                pilot.drive(g);
                assertFalse(pilot.stuck(), "seed " + seed + ": no way on at tick " + tick + ", row " + g.hen().row());
                g.tick();
                assertEquals(End.NONE, g.end(), "seed " + seed + ": tick " + tick + ", row " + g.hen().row());
                worstIdle = Math.max(worstIdle, g.idleTicks());
            }
            assertTrue(worstIdle <= CrossingGame.FOX_TICKS - 30, "seed " + seed + ": the fox came within " + worstIdle);
            assertTrue(ScoreRules.plausible(Game.CROSSING, g.score(), 240), "seed " + seed + ": " + g.score());
            least = Math.min(least, g.score());
        }
        assertTrue(least > 2 * CrossingGame.RAMP_ROWS, "every run got well into the hardest rows: " + least);
    }

    @Test
    void noRunCanOutscoreTheLeaderboardRate() {
        CrossingGame g = meadow();
        for (int tick = 1; tick <= 20 * 60 * 30; tick++) {
            g.hop(Dir.FORWARD);
            g.tick();
            assertEquals(Math.min(CrossingGame.MAX_SCORE, (tick + 3) / 4), g.score(), "tick " + tick);
            int seconds = (tick + 19) / 20;
            assertTrue(g.score() <= 5 * seconds, g.score() + " rows after " + tick + " ticks");
            assertTrue(ScoreRules.plausible(Game.CROSSING, g.score(), seconds), g.score() + " in " + seconds + " s");
        }
    }

    @Test
    void reachingTheHighestScoreTheLeaderboardsTakeWinsTheRun() {
        assertEquals(ScoreRules.maxScore(Game.CROSSING), CrossingGame.MAX_SCORE);
        CrossingGame g = meadow();
        int ticks = 0;
        while (!g.over()) {
            assertTrue(g.score() < CrossingGame.MAX_SCORE);
            g.hop(Dir.FORWARD);
            g.tick();
            ticks++;
        }
        assertEquals(End.WON, g.end());
        assertEquals(4 * CrossingGame.MAX_SCORE - 3, ticks);
        assertEquals(CrossingGame.MAX_SCORE, g.score());
        assertTrue(ScoreRules.plausible(Game.CROSSING, g.score(), (ticks + 19) / 20));
        g.hop(Dir.FORWARD);
        g.tick();
        assertEquals(CrossingGame.MAX_SCORE, g.hen().row(), "and nothing moves after it");
    }

    @Test
    void theShortestScoringRun() {
        CrossingGame g = meadow();
        g.hop(Dir.FORWARD);
        g.tick();
        assertEquals(1, g.score());
        assertEquals(1, ((int) g.ticks() + 19) / 20);
        assertTrue(ScoreRules.plausible(Game.CROSSING, 1, 1));
    }
}
