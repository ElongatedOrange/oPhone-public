package com.elongatedorange.ophone.core.games.forge;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.elongatedorange.ophone.core.games.forge.ForgeGame.Fuse;
import com.elongatedorange.ophone.core.games.forge.ForgeGame.Phase;
import com.elongatedorange.ophone.protocol.Game;
import com.elongatedorange.ophone.protocol.ScoreRules;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Random;
import org.junit.jupiter.api.Test;

class ForgeGameTest {
    private static final int E = ForgeGame.EMPTY, COAL = ForgeGame.COAL, COPPER = ForgeGame.COPPER,
            IRON = ForgeGame.IRON, GOLD = ForgeGame.GOLD, REDSTONE = ForgeGame.REDSTONE,
            EMERALD = ForgeGame.EMERALD, DIAMOND = ForgeGame.DIAMOND, NETHERITE = ForgeGame.NETHERITE,
            COBBLE = ForgeGame.COBBLE;

    private static int[] empty() {
        return new int[ForgeGame.CELLS];
    }

    private static int[] chequer() {
        int[] b = new int[ForgeGame.CELLS];
        for (int i = 0; i < b.length; i++) b[i] = i % 2 == 0 ? GOLD : REDSTONE;
        return b;
    }

    private static int cell(int col, int row) {
        return row * ForgeGame.SIZE + col;
    }

    private static int settle(ForgeGame g) {
        int n = 0;
        while (!g.idle() && !g.over() && n < 100_000) {
            g.tick();
            n++;
        }
        return n;
    }

    private static void placeAndSettle(ForgeGame g, int cell) {
        assertTrue(g.place(cell), "cell " + cell);
        settle(g);
    }

    @Test
    void startsEmptyWithTwoOresWaiting() {
        ForgeGame g = new ForgeGame(1);
        for (int i = 0; i < ForgeGame.CELLS; i++) assertEquals(E, g.at(i));
        assertTrue(g.next() >= COAL && g.next() <= IRON);
        assertTrue(g.afterNext() >= COAL && g.afterNext() <= IRON);
        assertEquals(0, g.score());
        assertEquals(0, g.points());
        assertFalse(g.over());
        assertTrue(g.idle());
        assertEquals(Phase.IDLE, g.phase());
        assertNull(g.lastFuse());
    }

    @Test
    void sameSeedAndSameTapsGiveTheSameGame() {
        for (long seed = 1; seed <= 10; seed++) {
            ForgeGame a = new ForgeGame(seed), b = new ForgeGame(seed);
            Random taps = new Random(seed * 31);
            for (int t = 0; t < 4000 && !a.over(); t++) {
                if (taps.nextInt(3) == 0) {
                    int cell = taps.nextInt(ForgeGame.CELLS);
                    assertEquals(a.place(cell), b.place(cell));
                }
                a.tick();
                b.tick();
                assertEquals(a.points(), b.points());
                assertEquals(a.next(), b.next());
                for (int i = 0; i < ForgeGame.CELLS; i++) assertEquals(a.at(i), b.at(i));
            }
            assertEquals(a.over(), b.over());
            assertEquals(a.score(), b.score());
        }
    }

    @Test
    void differentSeedsDealDifferentOres() {
        List<Integer> a = dealt(new ForgeGame(1), 30), b = dealt(new ForgeGame(2), 30);
        assertNotEquals(a, b);
    }

    private static List<Integer> dealt(ForgeGame g, int n) {
        List<Integer> out = new ArrayList<>();
        for (int i = 0; i < n; i++) out.add(g.deal());
        return out;
    }

    @Test
    void aTapPutsTheNextOreDownAndMovesTheQueueUp() {
        ForgeGame g = new ForgeGame(1, empty(), COPPER, IRON, COAL);
        assertEquals(COPPER, g.next());
        assertEquals(IRON, g.afterNext());
        assertTrue(g.place(cell(2, 2)));
        assertEquals(COPPER, g.at(cell(2, 2)));
        assertEquals(IRON, g.next());
        assertEquals(COAL, g.afterNext());
        assertEquals(1, g.placements());
        assertEquals(Phase.DROP, g.phase());
        assertEquals(cell(2, 2), g.activeCell());
    }

    @Test
    void aFilledCellOrOneOffTheBoardTakesNothing() {
        ForgeGame g = new ForgeGame(1, empty(), COAL, COAL, COAL);
        placeAndSettle(g, 3);
        assertFalse(g.place(3));
        assertFalse(g.place(-1));
        assertFalse(g.place(ForgeGame.CELLS));
        assertEquals(1, g.placements());
    }

    @Test
    void theDropTakesItsTicksAndATapMeanwhileWaitsItsTurn() {
        ForgeGame g = new ForgeGame(1, empty(), COAL, COPPER, IRON);
        g.place(0);
        assertFalse(g.idle());
        assertTrue(g.place(7), "kept for when the forge is free");
        assertEquals(E, g.at(7));
        g.place(12);
        for (int i = 0; i < ForgeGame.DROP_TICKS - 1; i++) {
            g.tick();
            assertEquals(E, g.at(12));
        }
        g.tick();
        assertEquals(COPPER, g.at(12), "placed on the tick the drop ended");
        assertEquals(E, g.at(7));
        assertEquals(2, g.placements());
        assertEquals(ForgeGame.DROP_TICKS, settle(g));
        assertTrue(g.idle());
    }

    @Test
    void aTapOnTheOreThatIsLandingIsNotKept() {
        ForgeGame g = new ForgeGame(1, empty(), COAL, IRON, IRON);
        g.place(2);
        assertFalse(g.place(2));
        settle(g);
        assertTrue(g.idle());
        assertEquals(1, g.placements());
    }

    @Test
    void threeTouchingOfATierFuseOnThePlacedCell() {
        int[] b = empty();
        b[cell(0, 0)] = COAL;
        b[cell(1, 0)] = COAL;
        ForgeGame g = new ForgeGame(1, b, COAL, IRON, IRON);
        g.place(cell(1, 1));
        for (int i = 0; i < ForgeGame.DROP_TICKS; i++) {
            assertEquals(0, g.points(), "nothing fuses before the ore has landed");
            g.tick();
        }
        assertEquals(Phase.FUSE, g.phase());
        assertEquals(COPPER, g.at(cell(1, 1)));
        assertEquals(E, g.at(cell(0, 0)));
        assertEquals(E, g.at(cell(1, 0)));
        assertEquals(10, g.points());
        Fuse f = g.lastFuse();
        assertEquals(cell(1, 1), f.cell());
        assertEquals(COAL, f.tier());
        assertEquals(List.of(cell(0, 0), cell(1, 0)), f.from());
        assertEquals(1, f.step());
        assertEquals(10, f.points());
        assertEquals(1, g.fuses());
        assertEquals(ForgeGame.FUSE_TICKS, settle(g));
        assertTrue(g.idle());
    }

    @Test
    void twoOfATierDoNotFuseAndDiagonalsDoNotTouch() {
        int[] b = empty();
        b[cell(0, 0)] = COAL;
        b[cell(2, 2)] = COAL;
        b[cell(3, 3)] = COAL;
        ForgeGame g = new ForgeGame(1, b, COAL, COAL, IRON, IRON);
        placeAndSettle(g, cell(1, 0));
        placeAndSettle(g, cell(4, 4));
        assertEquals(0, g.points());
        assertEquals(COAL, g.at(cell(1, 0)));
        assertEquals(COAL, g.at(cell(4, 4)));
    }

    @Test
    void aBiggerGroupFusesWholeIntoOne() {
        int[] b = empty();
        b[cell(0, 0)] = IRON;
        b[cell(1, 0)] = IRON;
        b[cell(3, 0)] = IRON;
        b[cell(2, 1)] = IRON;
        ForgeGame g = new ForgeGame(1, b, IRON, COAL, COAL);
        placeAndSettle(g, cell(2, 0));
        assertEquals(GOLD, g.at(cell(2, 0)));
        int ores = 0;
        for (int i = 0; i < ForgeGame.CELLS; i++) if (g.at(i) != E) ores++;
        assertEquals(1, ores);
        assertEquals(90, g.points(), "a fuse scores by the tier it makes, not by its size");
    }

    @Test
    void eachTierScoresThreeTimesTheLast() {
        int[] want = {0, 10, 30, 90, 270, 810, 2430, 7290};
        for (int tier = COAL; tier <= DIAMOND; tier++) {
            int[] b = empty();
            b[0] = tier;
            b[1] = tier;
            ForgeGame g = new ForgeGame(1, b, tier, COAL, COAL);
            placeAndSettle(g, 2);
            assertEquals(tier + 1, g.at(2));
            assertEquals(want[tier], g.points(), "tier " + tier);
            assertEquals(tier + 1, g.highest());
        }
    }

    @Test
    void aFuseThatMakesAnotherGroupChainsAndEachStepCountsForMore() {
        int[] b = empty();
        b[cell(0, 0)] = COAL;
        b[cell(1, 0)] = COAL;
        b[cell(2, 1)] = COPPER;
        b[cell(2, 2)] = COPPER;
        b[cell(3, 0)] = IRON;
        b[cell(4, 0)] = IRON;
        ForgeGame g = new ForgeGame(1, b, COAL, COAL, COAL);
        g.place(cell(2, 0));
        List<Integer> steps = new ArrayList<>();
        int seen = 0, ticks = 0;
        while (!g.idle()) {
            g.tick();
            ticks++;
            if (g.fuses() != seen) {
                seen = g.fuses();
                steps.add(g.lastFuse().points());
                assertEquals(seen, g.lastFuse().step());
            }
        }
        assertEquals(List.of(10, 30 * 2, 90 * 3), steps);
        assertEquals(340, g.points());
        assertEquals(GOLD, g.at(cell(2, 0)));
        assertEquals(ForgeGame.DROP_TICKS + 3 * ForgeGame.FUSE_TICKS, ticks, "every step of a chain takes its time");
        assertEquals(GOLD, g.highest());
    }

    @Test
    void theNextPlacementStartsItsChainAtOneAgain() {
        int[] b = empty();
        b[0] = COAL;
        b[1] = COAL;
        b[3] = COPPER;
        b[4] = COPPER;
        b[20] = COAL;
        b[21] = COAL;
        ForgeGame g = new ForgeGame(1, b, COAL, COAL, COAL);
        placeAndSettle(g, 2);
        placeAndSettle(g, 22);
        assertEquals(70 + 10, g.points());
    }

    @Test
    void threeNetheriteClear() {
        int[] b = empty();
        b[5] = NETHERITE;
        b[6] = NETHERITE;
        ForgeGame g = new ForgeGame(1, b, NETHERITE, COAL, COAL);
        placeAndSettle(g, 7);
        for (int i = 0; i < ForgeGame.CELLS; i++) assertEquals(E, g.at(i));
        assertEquals(50_000, g.points());
        assertEquals(NETHERITE, g.lastFuse().tier());
        assertEquals(50_000, g.lastFuse().points());
    }

    @Test
    void theLongestChainIsFourStepsAndTheRichestEndsByClearingNetherite() {
        ForgeGame g = richest();
        g.place(12);
        settle(g);
        assertEquals(4, g.lastFuse().step());
        assertEquals(810 + 2 * 2430 + 3 * 7290 + 50_000, g.points());
        assertEquals(RICHEST, g.points());
        for (int i = 0; i < ForgeGame.CELLS; i++) assertEquals(E, g.at(i));
    }

    private static final int RICHEST = 77_540;

    private static ForgeGame richest() {
        return new ForgeGame(1, new int[] {
                E, E, REDSTONE, E, E,
                E, E, REDSTONE, E, E,
                EMERALD, EMERALD, E, DIAMOND, DIAMOND,
                E, E, NETHERITE, E, E,
                E, E, NETHERITE, E, E}, REDSTONE, COAL, COAL);
    }

    @Test
    void noPlacementCanScoreMoreThanTheRichestChain() {
        int best = 0;
        for (int ore = COAL; ore <= EMERALD; ore++) {
            int total = 0;
            for (int step = 1, tier = ore; step <= 4; step++, tier++) {
                if (tier == NETHERITE) {
                    total += ForgeGame.CLEAR_POINTS;
                    break;
                }
                total += ForgeGame.fusePoints(tier + 1) * step;
            }
            best = Math.max(best, total);
        }
        assertEquals(RICHEST, best);
    }

    private static double[] dealtOn(int[] board) {
        int[] count = new int[ForgeGame.COBBLE + 1];
        for (long seed = 1; seed <= 300; seed++) {
            ForgeGame g = new ForgeGame(seed, board);
            for (int n = 1; n < 39; n++) count[g.deal()]++;
        }
        double[] share = new double[count.length];
        for (int t = 0; t < count.length; t++) share[t] = count[t] / (300 * 38.0);
        return share;
    }

    @Test
    void theBriefsMixIsDealtUntilTheBoardHoldsRedstone() {
        for (int top : new int[] {E, COAL, IRON, GOLD}) {
            int[] b = empty();
            b[7] = top;
            b[21] = COBBLE;
            double[] share = dealtOn(b);
            assertEquals(0.6, share[COAL], 0.02, "top " + top);
            assertEquals(0.3, share[COPPER], 0.02);
            assertEquals(0.1, share[IRON], 0.02);
        }
    }

    @Test
    void theOresDealtFollowTheDeepestOreOnTheBoardThreeTiersUnderIt() {
        int[][] want = {{REDSTONE, COPPER}, {EMERALD, IRON}, {DIAMOND, GOLD}, {NETHERITE, GOLD}};
        for (int[] w : want) {
            int[] b = empty();
            b[7] = w[0];
            b[21] = COBBLE;
            double[] share = dealtOn(b);
            assertEquals(0.4, share[w[1]], 0.02, "top " + w[0]);
            assertEquals(0.3, share[w[1] + 1], 0.02);
            assertEquals(0.3, share[w[1] + 2], 0.02);
            assertEquals(1.0, share[w[1]] + share[w[1] + 1] + share[w[1] + 2], 1e-9, "nothing else is dealt");
        }
    }

    @Test
    void aTierLeftBehindOnTheBoardKeepsAShareOfTheDealUntilItHasGone() {
        int[] b = empty();
        b[7] = EMERALD;
        b[20] = COAL;
        double[] share = dealtOn(b);
        assertEquals(2 / 12.0, share[COAL], 0.02, "two against the ten of the three");
        assertEquals(0.0, share[COPPER], "no copper on the board, none dealt");
        assertEquals(4 / 12.0, share[IRON], 0.02);
        b[22] = COPPER;
        share = dealtOn(b);
        assertEquals(2 / 14.0, share[COAL], 0.02);
        assertEquals(2 / 14.0, share[COPPER], 0.02);
        assertEquals(3 / 14.0, share[REDSTONE], 0.02);
    }

    @Test
    void emeraldIsTheDeepestOreEverDealt() {
        int[] b = empty();
        for (int i = 0; i < 8; i++) b[i] = NETHERITE - i % 2;
        double[] share = dealtOn(b);
        assertEquals(0.0, share[DIAMOND] + share[NETHERITE]);
        assertTrue(share[EMERALD] > 0.25);
    }

    @Test
    void aDealtEmeraldCanClearNetherite() {
        int[] b = {
                E, E, EMERALD, E, E,
                E, E, EMERALD, E, E,
                DIAMOND, DIAMOND, E, NETHERITE, NETHERITE,
                E, E, E, E, E,
                E, E, E, E, E};
        long seed = 1;
        while (new ForgeGame(seed, b).next() != EMERALD) seed++;
        assertTrue(seed < 20, "three deals in ten are emerald here");
        ForgeGame g = new ForgeGame(seed, b);
        placeAndSettle(g, 12);
        assertEquals(2430 + 2 * 7290 + 50_000, g.points());
        assertEquals(3, g.lastFuse().step());
        assertEquals(NETHERITE, g.lastFuse().tier());
        for (int i = 0; i < ForgeGame.CELLS; i++) assertEquals(E, g.at(i));
    }

    @Test
    void lookingAheadGivesWhatPlayingGives() {
        for (long seed = 1; seed <= 60; seed++) {
            ForgeGame g = new ForgeGame(seed);
            Random taps = new Random(seed);
            while (!g.over() && g.phase() != Phase.END) {
                int cell = taps.nextInt(ForgeGame.CELLS);
                if (g.at(cell) != E) continue;
                int[] ahead = g.cells();
                int before = g.points();
                int worth = ForgeGame.settle(ahead, cell, g.next());
                g.place(cell);
                while (g.phase() == Phase.DROP || g.phase() == Phase.FUSE) g.tick();
                assertEquals(worth, g.points() - before);
                assertArrayEquals(ahead, g.cells());
            }
        }
    }

    @Test
    void theOresDealtComeBackUpWhenTheDeepOreHasGone() {
        int[] b = empty();
        b[0] = NETHERITE;
        b[1] = NETHERITE;
        int[] deal = new int[] {NETHERITE, COAL, COAL};
        ForgeGame g = new ForgeGame(1, b, deal);
        placeAndSettle(g, 2);
        for (int n = 0; n < 30; n++) {
            int ore = g.deal();
            if (n >= 2) assertTrue(ore <= IRON, "dealt " + ore + " on an empty board");
        }
    }

    @Test
    void cobblestoneNeverFusesAndGoesWhenAFuseHappensBesideIt() {
        int[] b = empty();
        b[cell(0, 0)] = COBBLE;
        b[cell(1, 0)] = COBBLE;
        b[cell(1, 1)] = COAL;
        b[cell(1, 2)] = COAL;
        b[cell(4, 4)] = COBBLE;
        ForgeGame g = new ForgeGame(1, b, COBBLE, COAL, IRON, IRON);
        placeAndSettle(g, cell(2, 0));
        assertEquals(COBBLE, g.at(cell(2, 0)));
        assertEquals(0, g.points());
        placeAndSettle(g, cell(2, 1));
        assertEquals(COPPER, g.at(cell(2, 1)));
        assertEquals(COBBLE, g.at(cell(0, 0)), "not beside the fuse");
        assertEquals(E, g.at(cell(1, 0)));
        assertEquals(E, g.at(cell(2, 0)));
        assertEquals(COBBLE, g.at(cell(4, 4)));
        assertEquals(List.of(cell(1, 0), cell(2, 0)), g.lastFuse().cobble());
        assertEquals(10, g.points(), "cobblestone scores nothing");
    }

    @Test
    void oresAreDealtSixThreeOneAndCobblestoneOnlyFromTheFortiethPlacement() {
        int[] count = new int[ForgeGame.COBBLE + 1];
        int late = 0, lateCobble = 0;
        for (long seed = 1; seed <= 400; seed++) {
            ForgeGame g = new ForgeGame(seed);
            for (int n = 1; n <= 140; n++) {
                int ore = g.deal();
                if (n < 40) {
                    assertTrue(ore >= COAL && ore <= IRON, "placement " + n + " dealt " + ore);
                    count[ore]++;
                } else {
                    late++;
                    if (ore == COBBLE) lateCobble++;
                    else assertTrue(ore >= COAL && ore <= IRON);
                }
            }
        }
        double early = 400 * 39;
        assertEquals(0.6, count[COAL] / early, 0.02);
        assertEquals(0.3, count[COPPER] / early, 0.02);
        assertEquals(0.1, count[IRON] / early, 0.02);
        assertEquals(0.1, lateCobble / (double) late, 0.01);
    }

    @Test
    void theGameEndsWhenTheLastCellIsFilledAndNothingFuses() {
        int[] b = chequer();
        b[12] = E;
        ForgeGame g = new ForgeGame(1, b, COAL, COAL, COAL);
        g.place(12);
        for (int i = 0; i < ForgeGame.DROP_TICKS; i++) g.tick();
        assertEquals(Phase.END, g.phase());
        assertFalse(g.over(), "the full board is shown before the card");
        assertFalse(g.place(12));
        assertFalse(g.idle());
    }

    @Test
    void aFuseOnTheLastCellKeepsTheGameGoing() {
        int[] b = chequer();
        b[12] = E;
        ForgeGame g = new ForgeGame(1, b, REDSTONE, COAL, COAL);
        placeAndSettle(g, 12);
        assertEquals(Phase.IDLE, g.phase());
        assertEquals(EMERALD, g.at(12));
        assertEquals(E, g.at(7));
        assertFalse(g.over());
    }

    private static boolean acceptable(ForgeGame g) {
        return g.score() == 0 || ScoreRules.plausible(Game.FORGE, g.score(), (g.ticks() + 19) / 20);
    }

    @Test
    void theConstantsAreTheServersRow() {
        assertTrue(ScoreRules.plausible(Game.FORGE, ForgeGame.MAX_SCORE, 6000));
        assertFalse(ScoreRules.plausible(Game.FORGE, ForgeGame.MAX_SCORE + 1, 6000));
        assertTrue(ScoreRules.plausible(Game.FORGE, ForgeGame.PER_SECOND * ForgeGame.MIN_SECONDS, ForgeGame.MIN_SECONDS));
        assertFalse(ScoreRules.plausible(Game.FORGE, ForgeGame.PER_SECOND * ForgeGame.MIN_SECONDS + 1, ForgeGame.MIN_SECONDS));
        assertFalse(ScoreRules.plausible(Game.FORGE, 1, ForgeGame.MIN_SECONDS - 1));
    }

    @Test
    void noScoreCountsBeforeTheTenthSecond() {
        int[] b = empty();
        b[0] = COAL;
        b[1] = COAL;
        ForgeGame g = new ForgeGame(1, b, COAL, COAL, COAL);
        placeAndSettle(g, 2);
        assertEquals(10, g.points());
        while (g.ticks() < 180) {
            assertEquals(0, g.score(), "a run given up now would be refused as too short, so it has no score yet");
            g.tick();
        }
        g.tick();
        assertEquals(10, g.score());
        assertTrue(acceptable(g));
    }

    @Test
    void theFastestPossibleGameStillLastsTenSeconds() {
        int[] b = chequer();
        b[12] = E;
        b[0] = COAL;
        b[1] = COAL;
        b[2] = E;
        ForgeGame g = new ForgeGame(1, b, COAL, COAL, COPPER, COAL, COAL, COAL);
        placeAndSettle(g, 2);
        g.place(0);
        settle(g);
        g.place(1);
        settle(g);
        g.place(12);
        while (g.phase() != Phase.END) g.tick();
        assertTrue(g.ticks() < 60);
        while (!g.over()) {
            assertTrue(acceptable(g));
            g.tick();
        }
        assertEquals(181, g.ticks(), "held on the full board until the run is ten seconds long");
        assertEquals(10, g.score());
        assertTrue(ScoreRules.plausible(Game.FORGE, g.score(), (g.ticks() + 19) / 20));
    }

    @Test
    void anUnhurriedGameEndsAfterTheFullBoardHasBeenShown() {
        int[] b = chequer();
        b[12] = E;
        ForgeGame g = new ForgeGame(1, b, COAL, COAL, COAL);
        for (int i = 0; i < 400; i++) g.tick();
        g.place(12);
        while (g.phase() != Phase.END) g.tick();
        int shown = 0;
        while (!g.over()) {
            g.tick();
            shown++;
        }
        assertEquals(ForgeGame.END_TICKS, shown);
        assertEquals(shown, g.endTicks());
    }

    @Test
    void aScoreNoRunCouldHaveEarnedYetIsHeldBackUntilItCould() {
        ForgeGame g = richest();
        g.place(12);
        settle(g);
        assertEquals(RICHEST, g.points());
        for (int i = 0; i < 2000; i++) {
            assertTrue(acceptable(g), g.score() + " at tick " + g.ticks());
            assertTrue(g.score() <= g.points());
            g.tick();
        }
        assertEquals(RICHEST, g.score(), "all of it once a run of that length could have made it");
    }

    @Test
    void theGameDoesNotEndWhileItsScoreIsAheadOfItsTime() {
        int[] b = chequer();
        b[0] = NETHERITE;
        b[1] = NETHERITE;
        b[2] = E;
        ForgeGame g = new ForgeGame(1, b, NETHERITE, COAL, COPPER, COAL, COAL, COAL);
        placeAndSettle(g, 2);
        placeAndSettle(g, 0);
        placeAndSettle(g, 1);
        g.place(2);
        while (!g.over()) {
            assertTrue(acceptable(g));
            g.tick();
        }
        assertEquals(481, g.ticks(), "25 seconds at 2000 a second");
        assertEquals(50_000, g.score());
        assertEquals(g.points(), g.score(), "the card shows everything that was earned");
    }

    @Test
    void theScoreStopsAtTheMost() {
        int[] b = empty();
        b[0] = NETHERITE;
        b[1] = NETHERITE;
        int[] deal = new int[200];
        Arrays.fill(deal, NETHERITE);
        ForgeGame g = new ForgeGame(1, b, deal);
        for (int i = 0; i < 45; i++) {
            placeAndSettle(g, 2);
            placeAndSettle(g, 0);
            placeAndSettle(g, 1);
        }
        assertEquals(ForgeGame.MAX_SCORE, g.points());
        for (int i = 0; i < 30_000; i++) g.tick();
        assertEquals(ForgeGame.MAX_SCORE, g.score());
        assertTrue(acceptable(g));
    }

    @Test
    void aFinishedGameStandsStill() {
        int[] b = chequer();
        b[12] = E;
        ForgeGame g = new ForgeGame(1, b, COAL, COAL, COAL);
        g.place(12);
        while (!g.over()) g.tick();
        int at = g.ticks();
        assertFalse(g.place(3));
        assertFalse(g.idle());
        assertEquals(at, g.ticks());
    }
}
