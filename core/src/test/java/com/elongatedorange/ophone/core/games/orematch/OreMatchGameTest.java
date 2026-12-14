package com.elongatedorange.ophone.core.games.orematch;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.elongatedorange.ophone.core.games.SoloGame;
import com.elongatedorange.ophone.core.games.orematch.OreMatchGame.Step;
import com.elongatedorange.ophone.protocol.Game;
import com.elongatedorange.ophone.protocol.ScoreRules;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import org.junit.jupiter.api.Test;

class OreMatchGameTest {
    static final int C = OreMatchGame.COLUMNS, R = OreMatchGame.ROWS;

    static Ore[][] pattern() {
        Ore[][] g = new Ore[C][R];
        for (int c = 0; c < C; c++) {
            for (int r = 0; r < R; r++) {
                g[c][r] = Ore.values()[(c + 2 * r) % 6];
            }
        }
        return g;
    }

    static Ore[][] copy(OreMatchGame game) {
        Ore[][] g = new Ore[C][R];
        for (int c = 0; c < C; c++) {
            for (int r = 0; r < R; r++) {
                g[c][r] = game.at(c, r);
            }
        }
        return g;
    }

    static boolean hasMatch(OreMatchGame game) {
        for (int c = 0; c < C; c++) {
            for (int r = 0; r < R; r++) {
                Ore o = game.at(c, r);
                if (c + 2 < C && game.at(c + 1, r) == o && game.at(c + 2, r) == o) return true;
                if (r + 2 < R && game.at(c, r + 1) == o && game.at(c, r + 2) == o) return true;
            }
        }
        return false;
    }

    @Test
    void initialBoardHasNoMatches() {
        for (long seed = 0; seed < 50; seed++) {
            assertFalse(hasMatch(new OreMatchGame(seed)), "seed " + seed);
        }
    }

    @Test
    void initialBoardHasALegalMove() {
        for (long seed = 0; seed < 50; seed++) {
            assertTrue(new OreMatchGame(seed).hasLegalMove(), "seed " + seed);
        }
    }

    @Test
    void startsWithThirtyMovesAndNoScore() {
        OreMatchGame g = new OreMatchGame(1);
        assertEquals(30, g.movesLeft());
        assertEquals(0, g.score());
        assertFalse(g.over());
        assertTrue(g.lastSteps().isEmpty());
    }

    @Test
    void sameSeedSameBoard() {
        OreMatchGame a = new OreMatchGame(7), b = new OreMatchGame(7);
        for (int c = 0; c < C; c++) {
            for (int r = 0; r < R; r++) {
                assertEquals(a.at(c, r), b.at(c, r));
            }
        }
    }

    @Test
    void illegalSwapChangesNothingAndCostsNoMove() {
        OreMatchGame g = new OreMatchGame(pattern(), 1, 30, List.of());
        Ore[][] before = copy(g);
        assertFalse(g.swap(0, 0, 1, 0));
        assertEquals(30, g.movesLeft());
        assertEquals(0, g.score());
        for (int c = 0; c < C; c++) {
            for (int r = 0; r < R; r++) {
                assertEquals(before[c][r], g.at(c, r));
            }
        }
    }

    @Test
    void nonAdjacentSwapRejected() {
        Ore[][] grid = pattern();
        grid[0][0] = Ore.COAL;
        OreMatchGame g = new OreMatchGame(grid, 1, 30, List.of());
        assertFalse(g.swap(0, 0, 2, 0));
        assertFalse(g.swap(0, 0, 1, 1));
        assertFalse(g.swap(0, 0, 0, 0));
        assertFalse(g.swap(-1, 0, 0, 0));
        assertFalse(g.swap(C - 1, R - 1, C, R - 1));
        assertEquals(30, g.movesLeft());
        assertEquals(Ore.COAL, g.at(0, 0));
    }

    private static OreMatchGame lineBoard() {
        Ore[][] g = pattern();
        g[0][0] = Ore.IRON;
        g[1][0] = Ore.IRON;
        g[2][0] = Ore.DIAMOND;
        g[2][1] = Ore.IRON;
        g[0][1] = Ore.GOLD;
        return new OreMatchGame(g, 1, 30, List.of(Ore.GOLD, Ore.COAL, Ore.REDSTONE));
    }

    @Test
    void legalSwapClearsLineAndScores30() {
        OreMatchGame g = lineBoard();
        assertTrue(g.swap(2, 0, 2, 1));
        assertEquals(30, g.score());
        assertEquals(29, g.movesLeft());
        assertFalse(hasMatch(g));
        assertEquals(Ore.GOLD, g.at(0, 0));
        assertEquals(Ore.COAL, g.at(1, 0));
        assertEquals(Ore.REDSTONE, g.at(2, 0));
        List<OreMatchGame.Step> steps = g.lastSteps();
        assertTrue(steps.get(0) instanceof OreMatchGame.Step.Clear);
        OreMatchGame.Step.Clear clear = (OreMatchGame.Step.Clear) steps.get(0);
        assertEquals(3, clear.cells().size());
        assertEquals(1, clear.chain());
        assertEquals(30, clear.points());
        assertTrue(steps.get(1) instanceof OreMatchGame.Step.Fall);
    }

    @Test
    void cascadeUsesChainMultiplier() {
        Ore[][] g = pattern();
        g[0][2] = Ore.DIAMOND;
        g[1][2] = Ore.DIAMOND;
        g[2][2] = Ore.COPPER;
        g[2][3] = Ore.DIAMOND;
        List<Ore> refills = List.of(Ore.COAL, Ore.COAL, Ore.COAL, Ore.GOLD, Ore.COAL, Ore.DIAMOND);
        OreMatchGame game = new OreMatchGame(g, 1, 30, refills);
        assertTrue(game.swap(2, 2, 2, 3));
        assertEquals(90, game.score());
        List<Integer> points = new ArrayList<>();
        List<Integer> chains = new ArrayList<>();
        for (OreMatchGame.Step s : game.lastSteps()) {
            if (s instanceof OreMatchGame.Step.Clear c) {
                points.add(c.points());
                chains.add(c.chain());
            }
        }
        assertEquals(List.of(30, 60), points);
        assertEquals(List.of(1, 2), chains);
        assertFalse(hasMatch(game));
    }

    private static OreMatchGame play(int[][] cells, Ore[] ores, int[] swap) {
        Ore[][] g = pattern();
        for (int i = 0; i < cells.length; i++) g[cells[i][0]][cells[i][1]] = ores[i];
        OreMatchGame game = new OreMatchGame(g, 1, 30, List.of());
        assertTrue(game.swap(swap[0], swap[1], swap[2], swap[3]));
        return game;
    }

    private static OreMatchGame.Step.Clear firstClear(OreMatchGame game) {
        return (OreMatchGame.Step.Clear) game.lastSteps().get(0);
    }

    @Test
    void lShapeClearsFiveCellsCountingTheCornerOnce() {
        Ore d = Ore.DIAMOND;
        OreMatchGame game = play(new int[][] {{0, 3}, {0, 4}, {1, 5}, {2, 5}, {0, 5}, {0, 6}},
                new Ore[] {d, d, d, d, Ore.COAL, d}, new int[] {0, 5, 0, 6});
        assertEquals(5, firstClear(game).cells().size());
        assertEquals(50, firstClear(game).points());
        assertEquals(1, firstClear(game).chain());
    }

    @Test
    void tShapeClearsFiveCellsCountingTheCrossingOnce() {
        Ore g = Ore.GOLD;
        OreMatchGame game = play(new int[][] {{1, 5}, {3, 5}, {2, 6}, {2, 7}, {2, 4}, {2, 5}},
                new Ore[] {g, g, g, g, g, Ore.COAL}, new int[] {2, 4, 2, 5});
        assertEquals(5, firstClear(game).cells().size());
        assertEquals(50, firstClear(game).points());
    }

    @Test
    void fourLongLineClearsFourCells() {
        Ore g = Ore.GOLD;
        OreMatchGame game = play(new int[][] {{0, 7}, {3, 7}, {2, 6}, {2, 7}},
                new Ore[] {g, g, g, Ore.COPPER}, new int[] {2, 6, 2, 7});
        assertEquals(4, firstClear(game).cells().size());
        assertEquals(40, firstClear(game).points());
    }

    @Test
    void fiveLongLineClearsFiveCells() {
        Ore c = Ore.COAL;
        OreMatchGame game = play(new int[][] {{0, 7}, {1, 7}, {3, 7}, {2, 6}, {2, 7}},
                new Ore[] {c, c, c, c, Ore.IRON}, new int[] {2, 6, 2, 7});
        assertEquals(5, firstClear(game).cells().size());
        assertEquals(50, firstClear(game).points());
    }

    @Test
    void twoSimultaneousLinesClearInOneStep() {
        OreMatchGame game = play(new int[][] {{3, 0}, {4, 0}, {3, 1}, {3, 2}, {4, 1}, {4, 2}},
                new Ore[] {Ore.COAL, Ore.IRON, Ore.IRON, Ore.IRON, Ore.COAL, Ore.COAL}, new int[] {3, 0, 4, 0});
        assertEquals(6, firstClear(game).cells().size());
        assertEquals(60, firstClear(game).points());
        assertEquals(1, firstClear(game).chain());
    }

    @Test
    void verticalClearDropsTheColumnByThreeWithExactPostState() {
        Ore gold = Ore.GOLD;
        Ore[][] before = pattern();
        before[4][5] = gold;
        before[4][6] = gold;
        before[3][7] = gold;
        OreMatchGame game = new OreMatchGame(before, 1, 30, List.of(Ore.COAL, Ore.COPPER, Ore.GOLD));
        assertTrue(game.swap(3, 7, 4, 7));
        OreMatchGame.Step.Clear clear = firstClear(game);
        assertEquals(3, clear.cells().size());
        assertEquals(30, game.score());
        for (int r = 0; r < 5; r++) {
            assertEquals(before[4][r], game.at(4, r + 3), "row " + (r + 3));
        }
        assertEquals(Ore.COAL, game.at(4, 0));
        assertEquals(Ore.COPPER, game.at(4, 1));
        assertEquals(Ore.GOLD, game.at(4, 2));
        assertEquals(Ore.COAL, game.at(3, 7));
        assertEquals(before[3][6], game.at(3, 6));
        OreMatchGame.Step.Fall fall = (OreMatchGame.Step.Fall) game.lastSteps().get(1);
        assertEquals(8, fall.drops().size());
        assertTrue(fall.drops().contains(new OreMatchGame.Drop(4, 4, 7, before[4][4])));
        assertTrue(fall.drops().contains(new OreMatchGame.Drop(4, 0, 3, before[4][0])));
        assertTrue(fall.drops().contains(new OreMatchGame.Drop(4, -3, 0, Ore.COAL)));
        assertTrue(fall.drops().contains(new OreMatchGame.Drop(4, -1, 2, Ore.GOLD)));
    }

    @Test
    void gameOverAtZeroMoves() {
        OreMatchGame g = new OreMatchGame(lineBoardGrid(), 1, 1, List.of(Ore.GOLD, Ore.COAL, Ore.REDSTONE));
        assertFalse(g.over());
        assertTrue(g.swap(2, 0, 2, 1));
        assertEquals(0, g.movesLeft());
        assertTrue(g.over());
        int score = g.score();
        assertFalse(g.swap(0, 0, 1, 0));
        assertEquals(score, g.score());
    }

    private static Ore[][] lineBoardGrid() {
        Ore[][] g = pattern();
        g[0][0] = Ore.IRON;
        g[1][0] = Ore.IRON;
        g[2][0] = Ore.DIAMOND;
        g[2][1] = Ore.IRON;
        g[0][1] = Ore.GOLD;
        return g;
    }

    @Test
    void noLegalMoveTriggersReshuffle() {
        Ore[][] g = pattern();
        g[0][0] = Ore.DIAMOND;
        g[1][0] = Ore.DIAMOND;
        g[2][0] = Ore.REDSTONE;
        g[2][1] = Ore.DIAMOND;
        List<Ore> refills = List.of(Ore.COAL, Ore.IRON, Ore.COPPER);
        OreMatchGame game = new OreMatchGame(g, 5, 30, refills);
        assertTrue(game.swap(2, 0, 2, 1));
        assertTrue(game.lastSteps().get(game.lastSteps().size() - 1) instanceof OreMatchGame.Step.Reshuffle);
        assertFalse(hasMatch(game));
        assertTrue(game.hasLegalMove());
        assertEquals(30, game.score());
    }

    @Test
    void deadPatternReallyIsDeadAndFallbackIsPlayable() {
        assertFalse(new OreMatchGame(pattern(), 1, 30, List.of()).hasLegalMove());
        OreMatchGame fallback = new OreMatchGame(OreMatchGame.fallbackBoard(), 1, 30, List.of());
        assertFalse(hasMatch(fallback));
        assertTrue(fallback.hasLegalMove());
    }

    @Test
    void reshuffleAlwaysEndsPlayable() {
        OreMatchGame game = new OreMatchGame(pattern(), 3, 30, List.of());
        for (int i = 0; i < 200; i++) {
            game.reshuffle();
            assertFalse(hasMatch(game));
            assertTrue(game.hasLegalMove());
        }
    }

    @Test
    void reshuffleFallsBackWhenRandomBoardsNeverPlayable() {
        OreMatchGame game = new OreMatchGame(pattern(), 3, 30, List.of());
        game.reshuffle(0);
        assertFalse(hasMatch(game));
        assertTrue(game.hasLegalMove());
        Ore[][] fb = OreMatchGame.fallbackBoard();
        for (int c = 0; c < C; c++) {
            for (int r = 0; r < R; r++) {
                assertEquals(fb[c][r], game.at(c, r));
            }
        }
    }

    @Test
    void randomPlayNeverBreaksInvariants() {
        int legal = 0, cascades = 0;
        for (long seed = 1; seed <= 5; seed++) {
            OreMatchGame game = new OreMatchGame(copy(new OreMatchGame(seed)), seed, 10_000, List.of());
            Random rnd = new Random(seed * 31);
            int lastScore = 0;
            for (int i = 0; i < 400; i++) {
                int[] s = i % 2 == 0 ? randomSwap(rnd) : randomLegalSwap(game, rnd);
                int moves = game.movesLeft();
                boolean ok = game.swap(s[0], s[1], s[2], s[3]);
                assertEquals(ok ? moves - 1 : moves, game.movesLeft());
                if (ok) {
                    legal++;
                    for (OreMatchGame.Step st : game.lastSteps()) {
                        if (st instanceof OreMatchGame.Step.Clear c && c.chain() >= 2) cascades++;
                    }
                }
                assertFalse(hasMatch(game), "seed " + seed + " swap " + i);
                assertTrue(game.score() >= lastScore);
                lastScore = game.score();
                assertFalse(game.over());
                assertTrue(game.hasLegalMove());
            }
        }
        assertTrue(legal > 500, "legal swaps: " + legal);
        assertTrue(cascades > 0, "cascades: " + cascades);
    }

    private static int[] randomSwap(Random rnd) {
        int c = rnd.nextInt(C + 2) - 1, r = rnd.nextInt(R + 2) - 1;
        int[] d = switch (rnd.nextInt(5)) {
            case 0 -> new int[] {1, 0};
            case 1 -> new int[] {0, 1};
            case 2 -> new int[] {-1, 0};
            case 3 -> new int[] {0, -1};
            default -> new int[] {rnd.nextInt(3), rnd.nextInt(3)};
        };
        return new int[] {c, r, c + d[0], r + d[1]};
    }

    private static int[] randomLegalSwap(OreMatchGame game, Random rnd) {
        List<int[]> legal = new ArrayList<>();
        for (int c = 0; c < C; c++) {
            for (int r = 0; r < R; r++) {
                for (int[] d : new int[][] {{1, 0}, {0, 1}}) {
                    if (c + d[0] >= C || r + d[1] >= R) continue;
                    OreMatchGame probe = new OreMatchGame(copy(game), 0, 1, List.of());
                    if (probe.swap(c, r, c + d[0], r + d[1])) legal.add(new int[] {c, r, c + d[0], r + d[1]});
                }
            }
        }
        return legal.get(rnd.nextInt(legal.size()));
    }

    @Test
    void differentSeedsGiveDifferentBoards() {
        boolean differs = false;
        OreMatchGame a = new OreMatchGame(1), b = new OreMatchGame(2);
        for (int c = 0; c < C; c++) {
            for (int r = 0; r < R; r++) {
                differs |= a.at(c, r) != b.at(c, r);
            }
        }
        assertTrue(differs);
    }

    private static OreMatchGame settlingGame(int moves) {
        return new OreMatchGame(lineBoardGrid(), 1, moves, List.of(Ore.GOLD, Ore.COAL, Ore.REDSTONE), true);
    }

    private static int settleTicks(OreMatchGame g) {
        int ticks = OreMatchGame.SWAP_TICKS;
        for (Step s : g.lastSteps()) ticks += OreMatchGame.ticks(s);
        return ticks;
    }

    @Test
    void theRulesAreASoloGame() {
        SoloGame g = new OreMatchGame(1);
        g.tick();
        assertFalse(g.over());
        assertEquals(0, g.score());
    }

    @Test
    void aSwapSettlesForTheSwapAndEachOfItsSteps() {
        OreMatchGame g = settlingGame(30);
        assertFalse(g.settling());
        assertTrue(g.swap(2, 0, 2, 1));
        assertEquals(30, g.score(), "the score is final at once");
        assertEquals(OreMatchGame.SWAP_TICKS + OreMatchGame.CLEAR_TICKS + OreMatchGame.FALL_TICKS, settleTicks(g));
        assertEquals(settleTicks(g), g.settleTicks());
        for (int i = settleTicks(g); i > 0; i--) {
            assertTrue(g.settling());
            g.tick();
        }
        assertFalse(g.settling());
        g.tick();
        assertEquals(0, g.settleTicks());
    }

    @Test
    void noSwapIsTakenWhileTheLastOneSettles() {
        OreMatchGame g = new OreMatchGame(5);
        int[] first = g.legalMove();
        assertTrue(g.swap(first[0], first[1], first[2], first[3]));
        Ore[][] board = copy(g);
        int score = g.score();
        int[] next = g.legalMove();
        assertFalse(g.swap(next[0], next[1], next[2], next[3]));
        assertEquals(29, g.movesLeft());
        assertEquals(score, g.score());
        for (int c = 0; c < C; c++) assertTrue(java.util.Arrays.equals(board[c], copy(g)[c]));
        while (g.settling()) g.tick();
        assertTrue(g.swap(next[0], next[1], next[2], next[3]));
        assertEquals(28, g.movesLeft());
    }

    @Test
    void theGameIsOverOnlyOnceTheLastMoveHasSettled() {
        OreMatchGame g = settlingGame(1);
        assertTrue(g.swap(2, 0, 2, 1));
        assertEquals(0, g.movesLeft());
        for (int i = 0; i < 21; i++) {
            assertFalse(g.over(), "tick " + i);
            g.tick();
        }
        assertTrue(g.over());
        assertFalse(g.swap(0, 0, 1, 0));
    }

    @Test
    void everySwapOfARealGameSettlesForItsStepsAReshuffleTheLongest() {
        assertEquals(OreMatchGame.RESHUFFLE_TICKS, OreMatchGame.ticks(new Step.Reshuffle()));
        assertTrue(OreMatchGame.RESHUFFLE_TICKS > OreMatchGame.CLEAR_TICKS + OreMatchGame.FALL_TICKS);
        for (long seed = 0; seed < 200; seed++) {
            OreMatchGame g = new OreMatchGame(seed);
            while (!g.over()) {
                int[] m = g.legalMove();
                assertTrue(g.swap(m[0], m[1], m[2], m[3]));
                assertEquals(settleTicks(g), g.settleTicks());
                while (g.settling()) g.tick();
            }
        }
    }

    @Test
    void legalMoveIsALegalSwapOrNull() {
        assertEquals(null, new OreMatchGame(pattern(), 1, 30, List.of()).legalMove());
        OreMatchGame g = new OreMatchGame(OreMatchGame.fallbackBoard(), 1, 30, List.of());
        int[] m = g.legalMove();
        assertTrue(g.swap(m[0], m[1], m[2], m[3]));
    }

    private static int[] play(long seed, java.util.function.Function<OreMatchGame, int[]> chooser) {
        OreMatchGame g = new OreMatchGame(seed);
        int ticks = 0;
        while (!g.over()) {
            if (!g.settling()) {
                int[] m = chooser.apply(g);
                assertTrue(g.swap(m[0], m[1], m[2], m[3]));
            }
            g.tick();
            ticks++;
        }
        return new int[] {g.score(), ticks};
    }

    private static int[] greediest(OreMatchGame g) {
        int[] best = null;
        int bestScore = -1;
        for (int c = 0; c < C; c++) {
            for (int r = 0; r < R; r++) {
                for (int[] d : new int[][] {{1, 0}, {0, 1}}) {
                    if (c + d[0] >= C || r + d[1] >= R) continue;
                    OreMatchGame probe = new OreMatchGame(copy(g), 0, 1, List.of());
                    if (probe.swap(c, r, c + d[0], r + d[1]) && probe.score() > bestScore) {
                        bestScore = probe.score();
                        best = new int[] {c, r, c + d[0], r + d[1]};
                    }
                }
            }
        }
        return best;
    }

    @Test
    void theShortestWholeGameIsLongEnoughForTheScoreRules() {
        int ticks = OreMatchGame.START_MOVES
                * (OreMatchGame.SWAP_TICKS + OreMatchGame.CLEAR_TICKS + OreMatchGame.FALL_TICKS);
        assertEquals(630, ticks);
        int seconds = (ticks + 19) / 20;
        assertEquals(32, seconds);
        assertTrue(ScoreRules.plausible(Game.OREMATCH, 1, seconds));
        assertFalse(ScoreRules.plausible(Game.OREMATCH, 1, 14), "the bound this is measured against");
        for (long seed = 0; seed < 50; seed++) {
            int[] run = play(seed, OreMatchGame::legalMove);
            assertTrue(run[1] >= ticks, "seed " + seed + ": a whole game in " + run[1] + " ticks");
        }
    }

    @Test
    void aStrongScriptedGameStaysInsideTheScoreRules() {
        int highest = 0;
        for (long seed = 0; seed < 300; seed++) {
            int[] run = play(seed, OreMatchGameTest::greediest);
            int seconds = (run[1] + 19) / 20;
            assertTrue(ScoreRules.plausible(Game.OREMATCH, run[0], seconds),
                    "seed " + seed + ": " + run[0] + " in " + seconds + " s");
            highest = Math.max(highest, run[0]);
        }
        assertTrue(highest > 2_000, "strong games, not idle ones: " + highest);
        assertTrue(highest < ScoreRules.maxScore(Game.OREMATCH) / 2, "the bound has room: " + highest);
    }

    @Test
    void aMoveNeedsFourWholeBoardClearingsToOutrunTheScoreRules() {
        int stepTicks = OreMatchGame.CLEAR_TICKS + OreMatchGame.FALL_TICKS;
        for (int steps = 1; steps <= 3; steps++) {
            int most = 0;
            for (int chain = 1; chain <= steps; chain++) most += 10 * chain * C * R;
            int allowed = 1500 * (OreMatchGame.SWAP_TICKS + steps * stepTicks) / 20;
            assertTrue(most <= allowed, steps + " steps: " + most + " > " + allowed);
        }
    }
}
