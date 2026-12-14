package com.elongatedorange.ophone.core.games.sweep;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.elongatedorange.ophone.core.games.sweep.SweepGame.Status;
import com.elongatedorange.ophone.protocol.Game;
import com.elongatedorange.ophone.protocol.ScoreRules;
import org.junit.jupiter.api.Test;

class SweepGameTest {
    static boolean[][] field(String... rows) {
        assertEquals(SweepGame.ROWS, rows.length);
        boolean[][] f = new boolean[SweepGame.COLUMNS][SweepGame.ROWS];
        for (int r = 0; r < SweepGame.ROWS; r++) {
            assertEquals(SweepGame.COLUMNS, rows[r].length());
            for (int c = 0; c < SweepGame.COLUMNS; c++) f[c][r] = rows[r].charAt(c) == '*';
        }
        return f;
    }

    static boolean[][] corner() {
        return field("*........", ".........", ".........", ".........", ".........", ".........",
                ".........", ".........", ".........", ".........", ".........", ".........");
    }

    static boolean[][] puzzle() {
        return field(".........", ".*.*.....", ".........", "*********", ".........", ".........",
                ".........", ".........", ".........", ".........", ".........", ".........");
    }

    private static void ticks(SweepGame g, int n) {
        for (int i = 0; i < n; i++) g.tick();
    }

    private static int creepers(SweepGame g) {
        int n = 0;
        for (int c = 0; c < SweepGame.COLUMNS; c++) {
            for (int r = 0; r < SweepGame.ROWS; r++) if (g.creeper(c, r)) n++;
        }
        return n;
    }

    private static String layout(SweepGame g) {
        StringBuilder sb = new StringBuilder();
        for (int r = 0; r < SweepGame.ROWS; r++) {
            for (int c = 0; c < SweepGame.COLUMNS; c++) sb.append(g.creeper(c, r) ? '*' : '.');
        }
        return sb.toString();
    }

    @Test
    void aNewFieldIsNineByTwelveAllCoveredAndScoresNothing() {
        SweepGame g = new SweepGame(1L);
        assertEquals(9, SweepGame.COLUMNS);
        assertEquals(12, SweepGame.ROWS);
        assertEquals(20, SweepGame.CREEPERS);
        assertEquals(88, SweepGame.SAFE);
        assertEquals(Status.PLAYING, g.status());
        assertFalse(g.started());
        assertFalse(g.over());
        assertEquals(0, g.score());
        assertEquals(0, g.opened());
        assertEquals(20, g.creepersLeft());
        for (int c = 0; c < 9; c++) for (int r = 0; r < 12; r++) assertFalse(g.open(c, r));
    }

    @Test
    void theFirstTapIsAlwaysSafeAndOpensAnArea() {
        int[][] firsts = {{0, 0}, {8, 11}, {4, 6}, {0, 5}, {8, 0}, {3, 11}};
        for (long seed = 0; seed < 300; seed++) {
            for (int[] f : firsts) {
                SweepGame g = new SweepGame(seed);
                assertTrue(g.uncover(f[0], f[1]));
                assertTrue(g.started());
                assertEquals(Status.PLAYING, g.status(), "seed " + seed);
                assertEquals(20, creepers(g));
                int around = 0;
                for (int c = f[0] - 1; c <= f[0] + 1; c++) {
                    for (int r = f[1] - 1; r <= f[1] + 1; r++) {
                        if (c < 0 || r < 0 || c >= 9 || r >= 12) continue;
                        around++;
                        assertFalse(g.creeper(c, r), "no creeper on or next to the first cell");
                        assertTrue(g.open(c, r), "the first cell has no creeper neighbours, so they open");
                    }
                }
                assertEquals(0, g.number(f[0], f[1]));
                assertTrue(g.opened() >= around);
            }
        }
    }

    @Test
    void theSameSeedAndTapsGiveTheSameGame() {
        SweepGame a = new SweepGame(77L), b = new SweepGame(77L);
        a.uncover(4, 6);
        b.uncover(4, 6);
        assertEquals(layout(a), layout(b));
        assertEquals(a.opened(), b.opened());
        boolean differs = false;
        for (long seed = 78; seed < 90 && !differs; seed++) {
            SweepGame other = new SweepGame(seed);
            other.uncover(4, 6);
            differs = !layout(other).equals(layout(a));
        }
        assertTrue(differs, "the seed decides where the creepers are");
    }

    @Test
    void theFirstTapDecidesNothingButTheSafeCorner() {
        SweepGame a = new SweepGame(5L), b = new SweepGame(5L);
        a.toggleFlag(0, 0);
        a.toggleFlag(0, 0);
        a.uncover(4, 6);
        b.uncover(4, 6);
        assertEquals(layout(a), layout(b));
    }

    @Test
    void aNumberCountsTheCreepersAroundIt() {
        SweepGame g = new SweepGame(puzzle());
        assertTrue(g.started());
        assertTrue(g.uncover(2, 0));
        assertEquals(2, g.number(2, 0));
        assertEquals(1, g.opened(), "a numbered cell opens alone");
        assertTrue(g.uncover(0, 2));
        assertEquals(3, g.number(0, 2));
        assertEquals(-1, g.number(5, 5), "a covered cell tells nothing");
        assertFalse(g.uncover(2, 0), "open already, and no flags to work from");
    }

    @Test
    void anEmptyCellOpensItsNeighboursAndSoOn() {
        SweepGame g = new SweepGame(puzzle());
        assertTrue(g.uncover(8, 0));
        for (int c = 4; c <= 8; c++) for (int r = 0; r <= 2; r++) assertTrue(g.open(c, r), c + "," + r);
        assertFalse(g.open(3, 0));
        assertFalse(g.open(8, 3));
        assertEquals(15, g.opened());
        assertEquals(1, g.number(4, 0));
        assertEquals(2, g.number(8, 2));
        assertEquals(0, g.number(8, 0));
    }

    @Test
    void uncoveringACreeperLosesAndShowsWhichOne() {
        SweepGame g = new SweepGame(puzzle());
        g.uncover(8, 0);
        ticks(g, 400);
        assertTrue(g.uncover(1, 1));
        assertEquals(Status.LOST, g.status());
        assertEquals(1, g.struckColumn());
        assertEquals(1, g.struckRow());
        assertEquals(400, g.endedTick());
        assertFalse(g.over(), "the creepers are shown first");
        assertFalse(g.uncover(0, 0), "nothing more can be uncovered");
        assertFalse(g.toggleFlag(0, 0));
        ticks(g, SweepGame.REVEAL_TICKS - 1);
        assertFalse(g.over());
        g.tick();
        assertTrue(g.over());
        assertEquals(150, g.score(), "the cells uncovered before it still count");
    }

    @Test
    void aFlagProtectsItsCellAndComesOffAgain() {
        SweepGame g = new SweepGame(puzzle());
        assertTrue(g.toggleFlag(1, 1));
        assertTrue(g.flagged(1, 1));
        assertEquals(1, g.flags());
        assertFalse(g.uncover(1, 1), "a flagged cell is not uncovered");
        assertEquals(Status.PLAYING, g.status());
        assertTrue(g.toggleFlag(1, 1));
        assertFalse(g.flagged(1, 1));
        g.uncover(2, 0);
        assertFalse(g.toggleFlag(2, 0), "an uncovered cell takes no flag");
        assertEquals(0, g.flags());
    }

    @Test
    void creepersLeftCountsDownWithFlagsAndNeverBelowZero() {
        SweepGame g = new SweepGame(corner());
        assertEquals(1, g.creepersLeft());
        g.toggleFlag(5, 5);
        g.toggleFlag(6, 5);
        assertEquals(0, g.creepersLeft());
    }

    @Test
    void openingAnAreaLeavesFlaggedCellsCovered() {
        SweepGame g = new SweepGame(puzzle());
        g.toggleFlag(7, 1);
        g.uncover(8, 0);
        assertFalse(g.open(7, 1));
        assertTrue(g.flagged(7, 1));
        assertEquals(14, g.opened());
    }

    @Test
    void tappingANumberWhoseFlagsMatchOpensItsOtherNeighbours() {
        SweepGame g = new SweepGame(puzzle());
        g.uncover(2, 0);
        assertFalse(g.uncover(2, 0), "two creepers around it and no flags yet");
        g.toggleFlag(1, 1);
        assertFalse(g.uncover(2, 0), "one flag is not two");
        g.toggleFlag(3, 1);
        assertTrue(g.uncover(2, 0));
        assertEquals(Status.PLAYING, g.status());
        assertTrue(g.open(1, 0));
        assertTrue(g.open(3, 0));
        assertTrue(g.open(2, 1));
        assertFalse(g.open(1, 1));
        assertEquals(4, g.opened());
        assertFalse(g.uncover(2, 0), "nothing left around it to open");
    }

    @Test
    void aNumberOpenedOnWrongFlagsUncoversTheCreeper() {
        SweepGame g = new SweepGame(puzzle());
        g.uncover(2, 0);
        g.toggleFlag(1, 0);
        g.toggleFlag(3, 0);
        assertTrue(g.uncover(2, 0));
        assertEquals(Status.LOST, g.status());
        assertTrue(g.creeper(g.struckColumn(), g.struckRow()));
        assertEquals(1, g.opened(), "nothing is won from a wrong guess");
    }

    @Test
    void clearingTheFieldWinsWithTenACellAndABonusForTheTimeLeft() {
        SweepGame g = new SweepGame(corner());
        ticks(g, 20 * 100 - 5);
        assertTrue(g.uncover(8, 11));
        assertEquals(Status.WON, g.status());
        assertEquals(107, g.opened());
        assertEquals(100, g.endedSeconds());
        assertEquals(107 * 10 + 5 * (600 - 100), g.score());
        assertFalse(g.over());
        ticks(g, SweepGame.CHEER_TICKS);
        assertTrue(g.over());
        assertEquals(107 * 10 + 2500, g.score(), "the wait for the card costs nothing");
    }

    @Test
    void afterTenMinutesThereIsNoBonusButNeverAPenalty() {
        SweepGame g = new SweepGame(corner());
        ticks(g, 20 * 700);
        g.uncover(8, 11);
        assertEquals(1070, g.score());
    }

    @Test
    void theRealFieldIsWonByUncoveringAllEightyEightSafeCells() {
        SweepGame g = new SweepGame(9L);
        g.uncover(4, 6);
        ticks(g, 20 * 60);
        for (int c = 0; c < 9; c++) {
            for (int r = 0; r < 12; r++) {
                if (!g.creeper(c, r)) g.uncover(c, r);
            }
        }
        assertEquals(Status.WON, g.status());
        assertEquals(88, g.opened());
        assertEquals(880 + 5 * (600 - 60), g.score());
    }

    @Test
    void noGameEndsBeforeTheShortestRunALeaderboardTakes() {
        int minSeconds = (SweepGame.MIN_RUN_TICKS + 19) / 20;
        assertTrue(ScoreRules.plausible(Game.SWEEP, 10, minSeconds));
        assertFalse(ScoreRules.plausible(Game.SWEEP, 10, (SweepGame.MIN_RUN_TICKS - 1 + 19) / 20),
                "one tick less would be a run the server refuses");

        SweepGame lost = new SweepGame(puzzle());
        lost.uncover(8, 0);
        lost.tick();
        lost.uncover(1, 1);
        assertEquals(150, lost.score());
        for (int t = 1; t < SweepGame.MIN_RUN_TICKS; t++) {
            assertFalse(lost.over(), "tick " + t);
            lost.tick();
        }
        assertTrue(lost.over());
        assertEquals(SweepGame.MIN_RUN_TICKS, lost.ticks());
        assertEquals(150, lost.score());
        assertTrue(ScoreRules.plausible(Game.SWEEP, lost.score(), (lost.ticks() + 19) / 20));
    }

    @Test
    void theFastestPossibleWinIsTheHighestScoreAndTheServerTakesIt() {
        assertEquals(ScoreRules.maxScore(Game.SWEEP),
                SweepGame.SAFE * SweepGame.CELL_POINTS + SweepGame.BONUS_PER_SECOND * SweepGame.PAR_SECONDS);
        SweepGame g = new SweepGame(3L);
        g.uncover(4, 6);
        for (int c = 0; c < 9; c++) for (int r = 0; r < 12; r++) if (!g.creeper(c, r)) g.uncover(c, r);
        assertEquals(Status.WON, g.status());
        assertEquals(3880, g.score());
        while (!g.over()) g.tick();
        assertEquals(3880, g.score(), "the wait for the eighth second costs nothing");
        assertEquals(SweepGame.MIN_RUN_TICKS, g.ticks());
        assertTrue(ScoreRules.plausible(Game.SWEEP, g.score(), (g.ticks() + 19) / 20));
    }

    @Test
    void everyScoreAtEveryRunLengthIsPlausible() {
        int max = ScoreRules.maxScore(Game.SWEEP);
        for (int seconds = (SweepGame.MIN_RUN_TICKS + 19) / 20; seconds <= 21_600; seconds++) {
            assertTrue(ScoreRules.plausible(Game.SWEEP, max, seconds), "the top score after " + seconds + " s");
            assertTrue(ScoreRules.plausible(Game.SWEEP, 10, seconds));
        }
    }

    @Test
    void perfectPlayAtAnyPaceStaysInsideTheScoreRules() {
        for (long seed = 0; seed < 200; seed++) {
            int pace = (int) (seed % 5);
            SweepGame g = new SweepGame(seed);
            g.uncover(4, 6);
            for (int c = 0; c < 9 && g.status() == Status.PLAYING; c++) {
                for (int r = 0; r < 12 && g.status() == Status.PLAYING; r++) {
                    boolean slip = seed % 5 == 4 && c >= 5;
                    if (g.creeper(c, r) != slip) continue;
                    ticks(g, pace);
                    g.uncover(c, r);
                }
            }
            assertNotEquals(Status.PLAYING, g.status());
            while (!g.over()) g.tick();
            assertTrue(g.score() > 0);
            assertTrue(ScoreRules.plausible(Game.SWEEP, g.score(), (g.ticks() + 19) / 20),
                    "seed " + seed + ": " + g.score() + " in " + g.ticks() + " ticks");
        }
    }

    @Test
    void anEndedGameStaysEnded() {
        SweepGame g = new SweepGame(corner());
        g.uncover(8, 11);
        while (!g.over()) g.tick();
        int score = g.score();
        g.tick();
        assertFalse(g.uncover(0, 0));
        assertTrue(g.over());
        assertEquals(score, g.score());
        assertEquals(Status.WON, g.status());
    }

    @Test
    void cellsOffTheFieldAreIgnored() {
        SweepGame g = new SweepGame(1L);
        assertFalse(g.uncover(-1, 0));
        assertFalse(g.uncover(9, 0));
        assertFalse(g.uncover(0, 12));
        assertFalse(g.toggleFlag(0, -1));
        assertFalse(g.started());
    }
}
