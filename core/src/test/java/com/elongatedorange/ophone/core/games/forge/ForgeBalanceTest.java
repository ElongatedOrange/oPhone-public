package com.elongatedorange.ophone.core.games.forge;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.elongatedorange.ophone.core.games.forge.ForgeGame.Phase;
import com.elongatedorange.ophone.protocol.Game;
import com.elongatedorange.ophone.protocol.ScoreRules;
import java.util.Arrays;
import java.util.Random;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

class ForgeBalanceTest {
    private static final int GAMES = 500;
    private static final int E = ForgeGame.EMPTY, COBBLE = ForgeGame.COBBLE;

    private record Run(int score, int placements, int ticks, int top, boolean cleared, int heldTicks) {}

    private static Run[] strong, random;

    @BeforeAll
    static void play() {
        strong = new Run[GAMES];
        random = new Run[GAMES];
        for (int i = 0; i < GAMES; i++) {
            strong[i] = play(i + 1, true);
            random[i] = play(i + 1, false);
        }
    }

    private static double worth(int[] b) {
        double v = 0;
        int empty = 0;
        for (int c = 0; c < ForgeGame.CELLS; c++) {
            int ore = b[c];
            if (ore == E) {
                empty++;
            } else if (ore == COBBLE) {
                v -= 6;
            } else {
                v += ore * ore * 0.6;
                for (int n : ForgeGame.neighbours(c)) {
                    int other = b[n];
                    if (other == ore) v += 3.0;
                    else if (other == ore + 1) v += 1.2;
                    else if (other == E) v += 0.3;
                    else if (other != COBBLE && Math.abs(other - ore) > 2) v -= 0.4;
                }
            }
        }
        v += empty * 9;
        if (empty < 6) v -= (6 - empty) * (6 - empty) * 4;
        return v;
    }

    private static int choose(ForgeGame g) {
        int[] b = g.cells();
        int best = -1;
        double bestValue = Double.NEGATIVE_INFINITY;
        for (int c = 0; c < ForgeGame.CELLS; c++) {
            if (b[c] != E) continue;
            int[] one = b.clone();
            int first = ForgeGame.settle(one, c, g.next());
            double then = -1e9;
            for (int d = 0; d < ForgeGame.CELLS; d++) {
                if (one[d] != E) continue;
                int[] two = one.clone();
                int second = ForgeGame.settle(two, d, g.afterNext());
                then = Math.max(then, worth(two) + Math.log1p(second));
            }
            double value = then + Math.log1p(first);
            if (value > bestValue) {
                bestValue = value;
                best = c;
            }
        }
        return best;
    }

    private static Run play(long seed, boolean strong) {
        ForgeGame g = new ForgeGame(seed);
        Random taps = new Random(seed * 7 + 1);
        int top = 0, held = 0;
        boolean cleared = false;
        int fuses = 0;
        while (!g.over()) {
            if (g.idle()) {
                int cell;
                if (strong) {
                    cell = choose(g);
                } else {
                    do cell = taps.nextInt(ForgeGame.CELLS); while (g.at(cell) != E);
                }
                assertTrue(g.place(cell));
            }
            g.tick();
            if (g.fuses() != fuses) {
                fuses = g.fuses();
                cleared |= g.lastFuse().tier() == ForgeGame.NETHERITE;
            }
            top = Math.max(top, g.highest());
            int seconds = (g.ticks() + 19) / 20;
            assertTrue(g.score() == 0 || ScoreRules.plausible(Game.FORGE, g.score(), seconds),
                    "seed " + seed + ": " + g.score() + " after " + seconds + " s");
            if (g.ticks() > 180 && g.score() < g.points() && g.phase() != Phase.END) held++;
            assertTrue(g.ticks() < 2_000_000, "seed " + seed + " never ends");
        }
        assertEquals(g.points(), g.score(), "seed " + seed + ": a finished game scores all it earned");
        assertTrue(g.score() == 0 || ScoreRules.plausible(Game.FORGE, g.score(), (g.ticks() + 19) / 20));
        return new Run(g.score(), g.placements(), g.ticks(), top, cleared, held);
    }

    private static double reached(Run[] runs, int tier) {
        return Arrays.stream(runs).filter(r -> r.top() >= tier).count() * 100.0 / runs.length;
    }

    private static int median(Run[] runs, java.util.function.ToIntFunction<Run> of) {
        return Arrays.stream(runs).mapToInt(of).sorted().toArray()[runs.length / 2];
    }

    @Test
    void theMeasurements() {
        StringBuilder sb = new StringBuilder("Ore Forge, " + GAMES + " seeded games each\nstrong: reached");
        String[] names = {"", "coal", "copper", "iron", "gold", "redstone", "emerald", "diamond", "netherite"};
        for (int t = ForgeGame.GOLD; t <= ForgeGame.NETHERITE; t++) {
            sb.append(String.format(" %s %.1f%%", names[t], reached(strong, t)));
        }
        sb.append(String.format("; cleared netherite in %d; placements median %d (10th %d, 90th %d); score median %d, best %d%n",
                Arrays.stream(strong).filter(Run::cleared).count(), median(strong, Run::placements),
                Arrays.stream(strong).mapToInt(Run::placements).sorted().toArray()[GAMES / 10],
                Arrays.stream(strong).mapToInt(Run::placements).sorted().toArray()[GAMES * 9 / 10],
                median(strong, Run::score), Arrays.stream(strong).mapToInt(Run::score).max().orElse(0)));
        sb.append(String.format("random: placements median %d, longest %d; deepest tier %d; score median %d, best %d%n",
                median(random, Run::placements), Arrays.stream(random).mapToInt(Run::placements).max().orElse(0),
                Arrays.stream(random).mapToInt(Run::top).max().orElse(0), median(random, Run::score),
                Arrays.stream(random).mapToInt(Run::score).max().orElse(0)));
        sb.append(String.format("ticks with score held back by the per-second line (full speed): strong %d, random %d",
                Arrays.stream(strong).mapToLong(Run::heldTicks).sum(), Arrays.stream(random).mapToLong(Run::heldTicks).sum()));
        System.out.println(sb);
    }

    @Test
    void aStrongPlayerClimbsTheLadder() {
        assertTrue(reached(strong, ForgeGame.EMERALD) >= 40, "emerald in " + reached(strong, ForgeGame.EMERALD) + "%");
        assertTrue(reached(strong, ForgeGame.DIAMOND) >= 10, "diamond in " + reached(strong, ForgeGame.DIAMOND) + "%");
        assertTrue(reached(strong, ForgeGame.NETHERITE) >= 1, "netherite in " + reached(strong, ForgeGame.NETHERITE) + "%");
    }

    @Test
    void aStrongPlayersGameLastsTwoToEightMinutesAtAHumanPace() {
        int placements = median(strong, Run::placements);
        assertTrue(placements >= 120 && placements <= 480, "median " + placements + " placements");
    }

    @Test
    void tappingAnywhereLosesQuickly() {
        assertTrue(median(random, Run::placements) <= 90, "median " + median(random, Run::placements));
        assertTrue(median(random, Run::placements) * 2 < median(strong, Run::placements));
        assertTrue(Arrays.stream(random).mapToInt(Run::placements).max().orElse(0) < 200);
        assertTrue(reached(random, ForgeGame.EMERALD) < 2, "luck alone does not climb");
        assertTrue(median(random, Run::score) * 5 < median(strong, Run::score));
    }

    @Test
    void noGameComesNearTheMostTheLeaderboardsTake() {
        int best = Arrays.stream(strong).mapToInt(Run::score).max().orElse(0);
        assertTrue(best < ForgeGame.MAX_SCORE / 4, "best " + best);
    }
}
