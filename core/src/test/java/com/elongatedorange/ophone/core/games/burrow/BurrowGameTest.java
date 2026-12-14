package com.elongatedorange.ophone.core.games.burrow;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTimeoutPreemptively;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.elongatedorange.ophone.core.games.burrow.BurrowGame.Dir;
import com.elongatedorange.ophone.protocol.Game;
import com.elongatedorange.ophone.protocol.ScoreRules;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

class BurrowGameTest {
    private static BurrowGame quiet() {
        BurrowGame g = new BurrowGame(1, false);
        g.putCrumb(0, 0);
        return g;
    }

    private static void step(BurrowGame g) {
        int before = g.steps();
        for (int i = 0; i < 10 && g.steps() == before && !g.over(); i++) g.tick();
    }

    private static void eat(BurrowGame g) {
        Dir d = g.next();
        g.putCrumb(g.segmentX(0) + d.dx, g.segmentY(0) + d.dy);
        step(g);
    }

    private static String cells(BurrowGame g) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < g.length(); i++) sb.append(g.segmentX(i)).append(',').append(g.segmentY(i)).append(' ');
        return sb.toString().strip();
    }

    private static String snapshot(BurrowGame g) {
        StringBuilder sb = new StringBuilder(cells(g));
        sb.append('|').append(g.hasCrumb() ? g.crumbX() + "," + g.crumbY() : "-").append('|');
        for (int y = 0; y < BurrowGame.ROWS; y++) {
            for (int x = 0; x < BurrowGame.COLS; x++) if (g.blockAt(x, y)) sb.append(x).append(',').append(y).append(' ');
        }
        return sb.append('|').append(g.score()).append(g.over()).toString();
    }

    @Test
    void startsThreeLongInTheMiddleHeadingRightWithACrumbOnAFreeCell() {
        for (long seed = 0; seed < 200; seed++) {
            BurrowGame g = new BurrowGame(seed);
            assertEquals("7,11 6,11 5,11", cells(g));
            assertEquals(Dir.RIGHT, g.heading());
            assertEquals(0, g.score());
            assertFalse(g.over());
            assertTrue(g.hasCrumb());
            assertFalse(g.blocked(g.crumbX(), g.crumbY()), "seed " + seed);
            assertEquals(0, g.blocks());
        }
        assertEquals(15, BurrowGame.COLS);
        assertEquals(22, BurrowGame.ROWS);
    }

    @Test
    void oneStepEverySixTicksAtFirst() {
        BurrowGame g = quiet();
        for (int i = 0; i < 5; i++) g.tick();
        assertEquals("7,11 6,11 5,11", cells(g));
        g.tick();
        assertEquals("8,11 7,11 6,11", cells(g));
        for (int i = 0; i < 6; i++) g.tick();
        assertEquals("9,11 8,11 7,11", cells(g));
    }

    @Test
    void quickensByATickForEveryEightCrumbsDownToThree() {
        BurrowGame g = new BurrowGame(1, false);
        g.turn(Dir.UP);
        List<Integer> seen = new ArrayList<>();
        for (int crumb = 0; crumb < 33; crumb++) {
            if (crumb % 8 == 0) seen.add(g.interval());
            if (g.segmentY(0) == 0 && g.heading() == Dir.UP) g.turn(Dir.LEFT);
            if (g.segmentX(0) == 0 && g.heading() == Dir.LEFT) g.turn(Dir.DOWN);
            int from = g.sinceStep();
            int ticks = 0;
            int steps = g.steps();
            Dir d = g.next();
            g.putCrumb(g.segmentX(0) + d.dx, g.segmentY(0) + d.dy);
            int interval = g.interval();
            while (g.steps() == steps) {
                g.tick();
                ticks++;
            }
            assertEquals(interval - from, ticks);
        }
        assertEquals(List.of(6, 5, 4, 3, 3), seen);
        assertEquals(3, g.interval());
        assertEquals(330, g.score());
    }

    @Test
    void aTurnTakesEffectAtTheNextStep() {
        BurrowGame g = quiet();
        g.turn(Dir.UP);
        assertEquals(Dir.RIGHT, g.heading());
        assertEquals(Dir.UP, g.planned());
        step(g);
        assertEquals(Dir.UP, g.heading());
        assertEquals("7,10 7,11 6,11", cells(g));
    }

    @Test
    void twoTurnsInsideOneStepAreBothMadeAStepApart() {
        BurrowGame g = quiet();
        g.tick();
        g.turn(Dir.UP);
        g.turn(Dir.LEFT);
        assertEquals(Dir.LEFT, g.planned());
        step(g);
        assertEquals("7,10 7,11 6,11", cells(g));
        step(g);
        assertEquals("6,10 7,10 7,11", cells(g));
        assertFalse(g.over());
        step(g);
        assertEquals("5,10 6,10 7,10", cells(g));
    }

    @Test
    void aReversalIsIgnoredAndSoIsTheHeadingItAlreadyHas() {
        BurrowGame g = quiet();
        g.turn(Dir.LEFT);
        g.turn(Dir.RIGHT);
        assertEquals(Dir.RIGHT, g.planned());
        step(g);
        assertEquals("8,11 7,11 6,11", cells(g));
        g.turn(Dir.UP);
        g.turn(Dir.DOWN);
        g.turn(Dir.UP);
        step(g);
        step(g);
        assertEquals("8,9 8,10 8,11", cells(g), "one turn up and nothing else was waiting");
    }

    @Test
    void noMoreThanTwoTurnsWait() {
        BurrowGame g = quiet();
        g.turn(Dir.UP);
        g.turn(Dir.LEFT);
        g.turn(Dir.DOWN);
        assertEquals(Dir.LEFT, g.planned());
        step(g);
        step(g);
        step(g);
        assertEquals("5,10 6,10 7,10", cells(g));
        assertEquals(2, BurrowGame.MAX_QUEUED);
    }

    @Test
    void aCrumbIsTenPointsAndOneMoreSegment() {
        BurrowGame g = new BurrowGame(3, false);
        g.putCrumb(8, 11);
        step(g);
        assertEquals(10, g.score());
        assertEquals(1, g.crumbs());
        assertEquals("8,11 7,11 6,11 5,11", cells(g));
        assertTrue(g.hasCrumb());
        assertFalse(g.blocked(g.crumbX(), g.crumbY()), "the next crumb is on a free cell");
        g.putCrumb(0, 0);
        step(g);
        assertEquals("9,11 8,11 7,11 6,11", cells(g), "it grows once, not for ever");
    }

    @Test
    void theSegmentsRememberWhereTheyCameFrom() {
        BurrowGame g = quiet();
        assertEquals(7, g.previousX(0), "nothing has moved before the first step");
        assertEquals(5, g.previousX(2));
        step(g);
        assertEquals(7, g.previousX(0));
        assertEquals(6, g.previousX(1));
        assertEquals(5, g.previousX(2));
        assertEquals(11, g.previousY(2));
        eat(g);
        assertEquals(4, g.length());
        assertEquals(g.segmentX(3), g.previousX(3), "the tail stayed while it grew");
    }

    @Test
    void theWallEndsTheRun() {
        BurrowGame g = quiet();
        for (int i = 0; i < 7; i++) step(g);
        assertEquals("14,11 13,11 12,11", cells(g));
        assertFalse(g.over());
        step(g);
        assertTrue(g.over());
        assertFalse(g.won());
        assertEquals("14,11 13,11 12,11", cells(g), "it stays where it was");
        g.tick();
        g.turn(Dir.UP);
        assertEquals(Dir.RIGHT, g.planned(), "nothing is taken once the run is over");
    }

    @Test
    void itsOwnBodyEndsTheRun() {
        BurrowGame g = quiet();
        eat(g);
        eat(g);
        g.putCrumb(0, 0);
        assertEquals("9,11 8,11 7,11 6,11 5,11", cells(g));
        g.turn(Dir.DOWN);
        g.turn(Dir.LEFT);
        step(g);
        step(g);
        g.turn(Dir.UP);
        step(g);
        assertTrue(g.over());
        assertEquals(20, g.score());
    }

    @Test
    void theCellTheTailIsLeavingIsFree() {
        BurrowGame g = quiet();
        eat(g);
        g.putCrumb(0, 0);
        g.turn(Dir.DOWN);
        g.turn(Dir.LEFT);
        step(g);
        step(g);
        assertEquals("7,12 8,12 8,11 7,11", cells(g));
        g.turn(Dir.UP);
        step(g);
        assertFalse(g.over());
        assertEquals("7,11 7,12 8,12 8,11", cells(g));
    }

    @Test
    void anInfestedBlockEndsTheRun() {
        BurrowGame g = quiet();
        g.putBlock(9, 11);
        step(g);
        assertFalse(g.over());
        step(g);
        assertTrue(g.over());
        assertEquals("8,11 7,11 6,11", cells(g));
    }

    @Test
    void everyFifthCrumbLeavesABlockWellAwayFromTheHeadAndFromOtherBlocks() {
        int blocks = 0;
        for (long seed = 1; seed <= 60; seed++) {
            BurrowGame g = new BurrowGame(seed);
            int had = 0;
            for (int tick = 0; tick < 20_000 && !g.over(); tick++) {
                BurrowApp.steer(g);
                g.tick();
                if (g.blocks() == had) continue;
                had = g.blocks();
                blocks++;
                assertEquals(0, g.crumbs() % 5, "seed " + seed);
                assertEquals(g.crumbs() / 5, had, "seed " + seed + ": one for every fifth crumb");
                int bx = g.lastBlock() % BurrowGame.COLS, by = g.lastBlock() / BurrowGame.COLS;
                assertTrue(g.blockAt(bx, by));
                assertTrue(Math.max(Math.abs(bx - g.segmentX(0)), Math.abs(by - g.segmentY(0))) >= 4,
                        "seed " + seed + ": a block " + bx + "," + by + " beside the head");
                assertTrue(bx >= 1 && bx <= BurrowGame.COLS - 2 && by >= 1 && by <= BurrowGame.ROWS - 2);
                assertFalse(g.hasCrumb() && g.crumbX() == bx && g.crumbY() == by);
                int ox = bx - g.segmentX(0), oy = by - g.segmentY(0);
                for (Dir way : List.of(g.heading(), g.next())) {
                    int along = ox * way.dx + oy * way.dy, aside = ox * way.dy - oy * way.dx;
                    assertFalse(aside == 0 && along >= 1 && along <= 6,
                            "seed " + seed + ": a block " + along + " cells straight ahead of the head");
                }
                for (int dy = -1; dy <= 1; dy++) {
                    for (int dx = -1; dx <= 1; dx++) {
                        if (dx != 0 || dy != 0) assertFalse(g.blockAt(bx + dx, by + dy), "seed " + seed + ": blocks touch");
                    }
                }
            }
        }
        assertTrue(blocks > 300, "the scripted runs met " + blocks + " blocks");
    }

    @Test
    void noBlockBeforeTheFifthCrumb() {
        BurrowGame g = new BurrowGame(9);
        for (int i = 0; i < 4; i++) eat(g);
        assertEquals(0, g.blocks());
        assertEquals(1, g.crumbsToBlock());
        eat(g);
        assertEquals(1, g.blocks());
        assertEquals(5, g.crumbsToBlock());
    }

    @Test
    void aBlockNeverAppearsWithinSixCellsStraightAhead() {
        assertEquals(6, BurrowGame.BLOCK_AHEAD_CLEARANCE);
        int placed = 0;
        for (long seed = 0; seed < 3000; seed++) {
            BurrowGame g = new BurrowGame(seed);
            boolean up = seed % 2 == 1;
            for (int i = 0; i < 5; i++) {
                if (up && i == 4) g.turn(Dir.UP);
                eat(g);
            }
            if (g.blocks() == 0) continue;
            placed++;
            int ox = g.lastBlock() % BurrowGame.COLS - g.segmentX(0), oy = g.lastBlock() / BurrowGame.COLS - g.segmentY(0);
            Dir way = g.heading();
            assertEquals(up ? Dir.UP : Dir.RIGHT, way);
            int along = ox * way.dx + oy * way.dy, aside = ox * way.dy - oy * way.dx;
            assertFalse(aside == 0 && along >= 1 && along <= 6, "seed " + seed + ": " + along + " cells ahead");
        }
        assertEquals(3000, placed);
    }

    @Test
    void norAlongTheTurnThatIsWaiting() {
        for (long seed = 0; seed < 3000; seed++) {
            BurrowGame g = new BurrowGame(seed);
            for (int i = 0; i < 4; i++) eat(g);
            g.turn(Dir.DOWN);
            g.turn(Dir.LEFT);
            eat(g);
            assertEquals(Dir.DOWN, g.heading());
            assertEquals(Dir.LEFT, g.next());
            assertEquals(1, g.blocks(), "seed " + seed);
            int ox = g.lastBlock() % BurrowGame.COLS - g.segmentX(0), oy = g.lastBlock() / BurrowGame.COLS - g.segmentY(0);
            assertFalse(ox == 0 && oy >= 1 && oy <= 6, "seed " + seed + ": ahead, going down");
            assertFalse(oy == 0 && ox <= -1 && ox >= -6, "seed " + seed + ": along the turn left that waits");
        }
    }

    @Test
    void theSameSeedAndTheSameTurnsGiveTheSameGame() {
        for (long seed = 1; seed <= 5; seed++) {
            BurrowGame a = new BurrowGame(seed), b = new BurrowGame(seed);
            for (int tick = 0; tick < 3000 && !a.over(); tick++) {
                BurrowApp.steer(a);
                BurrowApp.steer(b);
                a.tick();
                b.tick();
                assertEquals(snapshot(a), snapshot(b), "seed " + seed + " tick " + tick);
            }
            assertTrue(a.score() > 100, "seed " + seed + ": the run got somewhere: " + a.score());
        }
        assertNotEquals(snapshot(new BurrowGame(1)), snapshot(new BurrowGame(2)));
    }

    static Dir round(int x, int y) {
        if (x == BurrowGame.COLS - 1) return y > 0 ? Dir.UP : Dir.LEFT;
        if (y == 0) return x > 0 ? Dir.LEFT : Dir.DOWN;
        if (y % 2 == 1) return x < BurrowGame.COLS - 2 || y == BurrowGame.ROWS - 1 ? Dir.RIGHT : Dir.DOWN;
        return x > 0 ? Dir.LEFT : Dir.DOWN;
    }

    private static int fewestTicks(int crumbs) {
        int ticks = 0;
        for (int eaten = 0; eaten < crumbs; eaten++) {
            ticks += Math.max(BurrowGame.MIN_INTERVAL, BurrowGame.START_INTERVAL - eaten / BurrowGame.CRUMBS_PER_QUICKEN);
        }
        return ticks;
    }

    private static int seconds(int ticks) {
        return (ticks + 19) / 20;
    }

    @Test
    void theBestPossibleRunFillsTheFieldAndStaysInsideTheScoreRules() {
        BurrowGame g = new BurrowGame(4, false);
        int perSecond = 70, ticks = 0;
        assertTimeoutPreemptively(Duration.ofSeconds(20), () -> {
            BurrowGame probe = new BurrowGame(4, false);
            for (int t = 0; t < 5000 && !probe.over(); t++) {
                feed(probe);
                probe.tick();
            }
            assertTrue(probe.won(), "filling the field ends the run; placing the next crumb never hangs");
        });
        while (!g.over()) {
            feed(g);
            g.tick();
            ticks++;
            assertTrue(fewestTicks(g.crumbs()) <= ticks);
            assertTrue(g.score() <= perSecond * seconds(ticks), g.score() + " after " + ticks + " ticks");
            if (seconds(ticks) >= 2) {
                assertTrue(ScoreRules.plausible(Game.BURROW, g.score(), seconds(ticks)),
                        g.score() + " after " + ticks + " ticks");
            }
        }
        assertTrue(g.won());
        assertFalse(g.hasCrumb());
        assertEquals(BurrowGame.CELLS, g.length());
        int most = (BurrowGame.CELLS - BurrowGame.START_LENGTH) * BurrowGame.CRUMB_POINTS;
        assertEquals(3270, most);
        assertEquals(most, g.score());
        assertEquals(fewestTicks(327), ticks, "it ate at every step");
        assertEquals(1029, ticks);
        assertTrue(most <= ScoreRules.maxScore(Game.BURROW));
        assertTrue(ScoreRules.plausible(Game.BURROW, most, seconds(ticks)));
    }

    static void feed(BurrowGame g) {
        int x = g.segmentX(0), y = g.segmentY(0);
        Dir d = round(x, y);
        g.turn(d);
        if (g.next() == d && !g.blocked(x + d.dx, y + d.dy)) g.putCrumb(x + d.dx, y + d.dy);
    }

    @Test
    void noNumberOfCrumbsCanBeEatenFasterThanTheServerAllows() {
        for (int crumbs = 1; crumbs <= BurrowGame.CELLS - BurrowGame.START_LENGTH; crumbs++) {
            int score = crumbs * BurrowGame.CRUMB_POINTS, ticks = fewestTicks(crumbs);
            assertTrue(score <= 70 * seconds(ticks), crumbs + " crumbs in " + ticks + " ticks");
            if (seconds(ticks) >= 2) assertTrue(ScoreRules.plausible(Game.BURROW, score, seconds(ticks)));
        }
        assertTrue(BurrowGame.CRUMB_POINTS * 20 <= 70 * BurrowGame.MIN_INTERVAL);
    }

    @Test
    void theShortestScoringRun() {
        BurrowGame g = new BurrowGame(1, false);
        g.putCrumb(8, 11);
        for (int i = 0; i < 6; i++) g.tick();
        assertEquals(10, g.score());
        assertFalse(ScoreRules.plausible(Game.BURROW, 10, seconds(6)), "one second is under the minimum");
        assertTrue(ScoreRules.plausible(Game.BURROW, 10, seconds(21)));
        assertEquals(2, seconds(21));
    }

    @Test
    void strongScriptedRunsWithBlocksStayInsideTheScoreRules() {
        int total = 0;
        for (long seed = 1; seed <= 30; seed++) {
            BurrowGame g = new BurrowGame(seed);
            int ticks = 0;
            while (!g.over() && ticks < 40_000) {
                BurrowApp.steer(g);
                g.tick();
                ticks++;
                if (g.score() > 0 && seconds(ticks) >= 2) {
                    assertTrue(ScoreRules.plausible(Game.BURROW, g.score(), seconds(ticks)),
                            "seed " + seed + ": " + g.score() + " after " + ticks + " ticks");
                }
            }
            assertTrue(g.over(), "seed " + seed + " never ended");
            total += g.score();
        }
        assertTrue(total / 30 > 400, "the scripted player is a fair one: " + total / 30 + " a run");
    }
}
