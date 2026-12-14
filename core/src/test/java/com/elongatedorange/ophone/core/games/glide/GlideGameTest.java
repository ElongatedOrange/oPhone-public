package com.elongatedorange.ophone.core.games.glide;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.elongatedorange.ophone.core.games.SoloGame;
import com.elongatedorange.ophone.core.games.glide.GlideGame.End;
import com.elongatedorange.ophone.core.games.glide.GlideGame.Spire;
import com.elongatedorange.ophone.protocol.Game;
import com.elongatedorange.ophone.protocol.Limits;
import com.elongatedorange.ophone.protocol.ScoreRules;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

class GlideGameTest {
    private static final float EPS = 1e-3f;
    private static final float CLEAR = GlideGame.SPIRE_W / 2 + GlideGame.HIT_HALF_W;
    private static final float REACH = GlideGame.STAR_HALF + GlideGame.HIT_HALF_W;

    private static GlideGame course(Spire... spires) {
        return new GlideGame(List.of(spires));
    }

    private static Spire openPair(int index, float x) {
        return new Spire(index, x, GlideGame.FIELD_H / 2, 2 * GlideGame.FIELD_H, false, 0f);
    }

    private static Spire pair(float x, float centre, float gap) {
        return new Spire(0, x, centre, gap, false, 0f);
    }

    private static void hover(GlideGame g, float line) {
        if (g.y() + g.vy() >= line) g.kick();
        g.tick();
    }

    private static List<Spire> spires(long seed, int count) {
        GlideGame.Generator gen = new GlideGame.Generator(seed);
        List<Spire> out = new ArrayList<>();
        for (int i = 0; i < count; i++) out.add(gen.next());
        return out;
    }

    @Test
    void startsMidSkyOnALaunchKickWithNothingScored() {
        GlideGame g = new GlideGame(1);
        assertTrue(g instanceof SoloGame);
        assertEquals(GlideGame.START_Y, g.y());
        assertEquals(-GlideGame.KICK, g.vy(), "the run opens with a rocket already fired");
        assertEquals(0f, g.distance());
        assertEquals(GlideGame.START_SPEED, g.speed());
        assertEquals(0, g.score());
        assertFalse(g.over());
        assertEquals(End.NONE, g.end());
    }

    @Test
    void sinksFasterEveryTickUpToTheTerminalSpeed() {
        GlideGame g = course();
        float y = g.y(), vy = g.vy();
        boolean reachedTerminal = false;
        while (!g.over()) {
            g.tick();
            assertEquals(y + vy, g.y(), EPS, "moves by the speed it had");
            float expected = Math.min(GlideGame.TERMINAL, vy + GlideGame.GRAVITY);
            assertEquals(expected, g.vy(), EPS);
            reachedTerminal |= g.vy() == GlideGame.TERMINAL;
            y = g.y();
            vy = g.vy();
        }
        assertTrue(reachedTerminal, "a fall from mid sky reaches the terminal speed");
        assertEquals(End.FLOOR, g.end());
    }

    @Test
    void aKickSetsTheUpwardSpeedWhateverItWas() {
        GlideGame g = course();
        for (int i = 0; i < 15; i++) g.tick();
        assertTrue(g.vy() > 0, "falling");
        g.kick();
        assertEquals(-GlideGame.KICK, g.vy());
        g.kick();
        assertEquals(-GlideGame.KICK, g.vy(), "kicks do not add up");
        float y = g.y();
        g.tick();
        assertEquals(y - GlideGame.KICK, g.y(), EPS);
        assertEquals(2, g.kicks());
    }

    @Test
    void theWorldScrollsAtTheSpeedEveryTick() {
        GlideGame g = course();
        for (int i = 1; i <= 20; i++) {
            g.tick();
            assertEquals(i * GlideGame.START_SPEED, g.distance(), EPS);
        }
    }

    @Test
    void theFloorEndsTheRun() {
        GlideGame g = course();
        int ticks = 0;
        while (!g.over() && ticks < 200) {
            g.tick();
            ticks++;
        }
        assertTrue(g.over());
        assertEquals(End.FLOOR, g.end());
        assertTrue(g.y() + GlideGame.HIT_HALF_H >= GlideGame.FIELD_H);
        assertTrue(ticks >= 30, "an untouched glider flies for a second and a half: " + ticks);
    }

    @Test
    void theCeilingEndsTheRun() {
        GlideGame g = course();
        for (int i = 0; i < 200 && !g.over(); i++) {
            g.kick();
            g.tick();
        }
        assertTrue(g.over());
        assertEquals(End.CEILING, g.end());
        assertTrue(g.y() - GlideGame.HIT_HALF_H <= 0);
    }

    @Test
    void nothingHappensOnceTheRunIsOver() {
        GlideGame g = course();
        while (!g.over()) g.tick();
        float y = g.y(), vy = g.vy(), d = g.distance();
        g.kick();
        g.tick();
        assertEquals(y, g.y());
        assertEquals(vy, g.vy());
        assertEquals(d, g.distance());
        assertEquals(0, g.kicks());
    }

    @Test
    void flyingThroughTheGapScoresOneWhenTheGliderIsClear() {
        GlideGame g = course(pair(200, 330, 190));
        int before = -1;
        while (g.score() == 0) {
            assertFalse(g.over());
            before = g.score();
            hover(g, 350);
            if (g.score() == 0) assertTrue(g.distance() - 200 <= CLEAR, "not counted late");
        }
        assertEquals(0, before);
        assertEquals(1, g.score());
        assertEquals(1, g.passed());
        assertTrue(g.distance() - 200 > CLEAR, "counted only once the whole box is past");
        assertTrue(g.distance() - 200 <= CLEAR + g.speed(), "and on that very tick");
        for (int i = 0; i < 10; i++) hover(g, 350);
        assertEquals(1, g.score(), "a pair is counted once");
    }

    @Test
    void theUpperSpireEndsTheRun() {
        GlideGame g = course(pair(200, 500, 130));
        while (!g.over() && g.distance() < 400) hover(g, 320);
        assertTrue(g.over());
        assertEquals(End.SPIRE, g.end());
        assertEquals(0, g.score());
        assertTrue(Math.abs(g.distance() - 200) < CLEAR, "hit at the spire, not before it");
    }

    @Test
    void theLowerSpireEndsTheRun() {
        GlideGame g = course(pair(200, 150, 130));
        while (!g.over() && g.distance() < 400) hover(g, 400);
        assertTrue(g.over());
        assertEquals(End.SPIRE, g.end());
        assertEquals(0, g.score());
    }

    @Test
    void theHitBoxIsTheGlidersBoxAndNothingMore() {
        GlideGame probe = course();
        float lowest = 0;
        while (probe.distance() < 400) {
            hover(probe, 330);
            if (Math.abs(probe.distance() - 200) < CLEAR) lowest = Math.max(lowest, probe.y());
        }
        float boxBottom = lowest + GlideGame.HIT_HALF_H;
        GlideGame grazing = course(pair(200, boxBottom - 1 - 95, 190));
        while (!grazing.over() && grazing.distance() < 400) hover(grazing, 330);
        assertEquals(End.SPIRE, grazing.end());
        GlideGame clear = course(pair(200, boxBottom + 1 - 95, 190));
        while (!clear.over() && clear.distance() < 400) hover(clear, 330);
        assertFalse(clear.over());
        assertEquals(1, clear.score());
    }

    @Test
    void aStarIsThreePointsOnceAndThePairStillCounts() {
        GlideGame probe = course();
        while (probe.distance() < 200) hover(probe, 350);
        GlideGame g = course(new Spire(0, 200, 330, 190, true, probe.y()));
        int sawStarGone = -1;
        while (g.passed() == 0) {
            assertFalse(g.over());
            hover(g, 350);
            if (g.stars() == 1 && sawStarGone < 0) {
                sawStarGone = g.score();
                assertTrue(Math.abs(g.distance() - 200) < REACH, "taken only on touching it");
                assertTrue(g.visible().stream().noneMatch(Spire::star), "a taken star is gone");
            }
        }
        assertEquals(GlideGame.STAR_POINTS, sawStarGone);
        assertEquals(1, g.stars());
        assertEquals(GlideGame.STAR_POINTS + 1, g.score());
    }

    @Test
    void aMissedStarScoresNothing() {
        GlideGame g = course(new Spire(0, 200, 330, 190, true, 260));
        while (g.passed() == 0) {
            assertFalse(g.over());
            hover(g, 395);
        }
        assertEquals(0, g.stars());
        assertEquals(1, g.score());
    }

    @Test
    void theScrollSpeedsUpTwoPercentEveryTenSpiresToTheCap() {
        Spire[] many = new Spire[400];
        for (int i = 0; i < many.length; i++) many[i] = openPair(i, GlideGame.FIRST_SPIRE + i * GlideGame.SPACING);
        GlideGame g = course(many);
        float expected = GlideGame.START_SPEED;
        int counted = 0;
        boolean capped = false;
        while (g.passed() < many.length) {
            hover(g, 350);
            assertFalse(g.over());
            while (counted < g.passed()) {
                counted++;
                if (counted % GlideGame.SPIRES_PER_STEP == 0) {
                    expected = Math.min(GlideGame.MAX_SPEED, expected * GlideGame.SPEED_FACTOR);
                }
            }
            assertEquals(expected, g.speed(), EPS, "after " + counted + " spires");
            assertTrue(g.speed() <= GlideGame.MAX_SPEED);
            capped |= g.speed() == GlideGame.MAX_SPEED;
        }
        assertEquals(1.02f, GlideGame.SPEED_FACTOR);
        assertEquals(10, GlideGame.SPIRES_PER_STEP);
        assertTrue(capped, "the cap is reached");
        assertEquals(many.length, g.score());
    }

    @Test
    void spiresComeAtEvenSpacingFromTheFirst() {
        List<Spire> s = spires(3, 50);
        for (int i = 0; i < s.size(); i++) {
            assertEquals(i, s.get(i).index());
            assertEquals(GlideGame.FIRST_SPIRE + i * GlideGame.SPACING, s.get(i).x(), EPS);
        }
    }

    @Test
    void theGapShrinksFrom190To130AndStaysThere() {
        for (long seed = 1; seed <= 20; seed++) {
            List<Spire> s = spires(seed, 300);
            assertEquals(190f, s.get(0).gapHeight());
            for (int i = 1; i < s.size(); i++) {
                assertTrue(s.get(i).gapHeight() <= s.get(i - 1).gapHeight());
                assertTrue(s.get(i).gapHeight() >= 130f);
            }
            assertEquals(130f, s.get(60).gapHeight());
            assertEquals(130f, s.get(299).gapHeight());
        }
    }

    @Test
    void aGapIsNeverMoreThan160FromTheLastAndBothSpiresAreAlwaysThere() {
        for (long seed = 1; seed <= 50; seed++) {
            float last = GlideGame.START_Y;
            float lowest = Float.MAX_VALUE, highest = 0, widestShift = 0;
            for (Spire s : spires(seed, 400)) {
                float shift = Math.abs(s.gapCentre() - last);
                assertTrue(shift <= 160f + EPS, "seed " + seed + " spire " + s.index() + " moved " + shift);
                assertTrue(s.gapTop() >= GlideGame.SPIRE_MIN - EPS, "the upper spire is there");
                assertTrue(s.gapBottom() <= GlideGame.FIELD_H - GlideGame.SPIRE_MIN + EPS, "the lower spire is there");
                assertEquals(s.gapCentre() - s.gapHeight() / 2, s.gapTop(), EPS);
                assertEquals(s.gapCentre() + s.gapHeight() / 2, s.gapBottom(), EPS);
                widestShift = Math.max(widestShift, shift);
                lowest = Math.min(lowest, s.gapCentre());
                highest = Math.max(highest, s.gapCentre());
                last = s.gapCentre();
            }
            assertTrue(widestShift > 120, "seed " + seed + ": the course really moves about");
            assertTrue(highest - lowest > 300, "seed " + seed + ": and uses the sky");
        }
    }

    @Test
    void oneGapInEveryFourHoldsAStarWellInsideIt() {
        for (long seed = 1; seed <= 50; seed++) {
            List<Spire> s = spires(seed, 400);
            boolean[] slotUsed = new boolean[GlideGame.STAR_EVERY];
            for (int block = 0; block < s.size() / GlideGame.STAR_EVERY; block++) {
                int stars = 0;
                for (int k = 0; k < GlideGame.STAR_EVERY; k++) {
                    Spire sp = s.get(block * GlideGame.STAR_EVERY + k);
                    if (!sp.star()) continue;
                    stars++;
                    slotUsed[k] = true;
                    assertTrue(sp.starY() - GlideGame.STAR_HALF >= sp.gapTop() + 20, "clear of the upper spire");
                    assertTrue(sp.starY() + GlideGame.STAR_HALF <= sp.gapBottom() - 20, "clear of the lower spire");
                }
                assertEquals(1, stars, "seed " + seed + " block " + block);
            }
            for (boolean used : slotUsed) assertTrue(used, "seed " + seed + ": the star's place in a block is seeded");
        }
        assertEquals(4, GlideGame.STAR_EVERY);
        assertEquals(3, GlideGame.STAR_POINTS);
    }

    @Test
    void theGameFliesTheGeneratorsCourse() {
        GlideGame g = new GlideGame(7);
        List<Spire> expected = spires(7, 1);
        for (int i = 0; i < 20; i++) g.tick();
        assertEquals(expected.get(0), g.visible().get(0));
    }

    @Test
    void visibleSpiresAreTheOnesAroundTheGliderNearestFirst() {
        GlideGame g = new GlideGame(11);
        for (int i = 0; i < 4000 && !g.over(); i++) {
            Spire next = g.visible().stream()
                    .filter(s -> s.x() + CLEAR >= g.distance()).findFirst().orElse(null);
            hover(g, next == null ? 350 : next.gapCentre() + 28);
            float lastX = -Float.MAX_VALUE;
            for (Spire s : g.visible()) {
                assertTrue(s.x() > lastX);
                lastX = s.x();
                assertTrue(s.x() - g.distance() >= -GlideGame.VIEW_BEHIND - EPS);
                assertTrue(s.x() - g.distance() <= GlideGame.VIEW_AHEAD + EPS);
            }
            if (g.distance() > GlideGame.FIRST_SPIRE) assertFalse(g.visible().isEmpty());
        }
    }

    @Test
    void sameSeedAndInputsGiveTheSameGame() {
        for (long seed = 1; seed <= 10; seed++) {
            GlideGame a = new GlideGame(seed), b = new GlideGame(seed);
            for (int t = 0; t < 3000; t++) {
                if (t % 13 == 0 || t % 17 == 3) {
                    a.kick();
                    b.kick();
                }
                a.tick();
                b.tick();
                assertEquals(a.y(), b.y());
                assertEquals(a.distance(), b.distance());
                assertEquals(a.score(), b.score());
                assertEquals(a.over(), b.over());
                assertEquals(a.visible(), b.visible());
            }
        }
        assertNotEquals(spires(1, 20), spires(2, 20));
    }

    @Test
    void noRunCanOutscoreTheLeaderboardRate() {
        assertEquals(50_000, ScoreRules.maxScore(Game.GLIDE));
        int perPair = 1 + GlideGame.STAR_POINTS;
        for (int tick = 1; tick <= Limits.SCORE_SECONDS_MAX * 20; tick++) {
            double furthest = (double) GlideGame.MAX_SPEED * tick;
            double firstReach = GlideGame.FIRST_SPIRE - REACH;
            if (furthest <= firstReach) continue;
            long pairsReached = (long) Math.floor((furthest - firstReach) / GlideGame.SPACING) + 1;
            long most = perPair * pairsReached;
            int seconds = (tick + 19) / 20;
            assertTrue(most <= 8L * seconds, most + " points after " + tick + " ticks");
            if (most <= ScoreRules.maxScore(Game.GLIDE)) {
                assertTrue(ScoreRules.plausible(Game.GLIDE, (int) most, seconds), most + " in " + seconds + " s");
            }
        }
        double perSecond = perPair * 20.0 * GlideGame.MAX_SPEED / GlideGame.SPACING;
        assertTrue(perSecond < 4, "about " + perSecond + " a second at the very most, against 8 allowed");
    }

    @Test
    void theLongestRunStaysUnderTheHighestScore() {
        double furthest = (double) GlideGame.MAX_SPEED * Limits.SCORE_SECONDS_MAX * 20;
        long pairs = (long) Math.floor((furthest - (GlideGame.FIRST_SPIRE - REACH)) / GlideGame.SPACING) + 1;
        long blocks = (pairs + GlideGame.STAR_EVERY - 1) / GlideGame.STAR_EVERY;
        long most = pairs + GlideGame.STAR_POINTS * blocks;
        assertTrue(most < ScoreRules.maxScore(Game.GLIDE), "at most " + most);
    }

    @Test
    void theShortestScoringRunIsLongEnoughForTheLeaderboards() {
        float firstReach = GlideGame.FIRST_SPIRE - REACH;
        int earliest = (int) Math.floor(firstReach / GlideGame.START_SPEED) + 1;
        assertEquals(51, earliest);
        GlideGame probe = course();
        for (int i = 0; i < earliest; i++) hover(probe, 350);
        GlideGame g = course(new Spire(0, GlideGame.FIRST_SPIRE, 330, 190, true, probe.y()));
        int ticks = 0;
        while (g.score() == 0) {
            hover(g, 350);
            ticks++;
            assertFalse(g.over());
        }
        assertEquals(earliest, ticks);
        assertEquals(GlideGame.STAR_POINTS, g.score());
        int seconds = (ticks + 19) / 20;
        assertEquals(3, seconds);
        assertTrue(ScoreRules.plausible(Game.GLIDE, g.score(), seconds));
        GlideGame plain = course(pair(GlideGame.FIRST_SPIRE, 330, 190));
        int plainTicks = 0;
        while (plain.score() == 0) {
            hover(plain, 350);
            plainTicks++;
        }
        assertEquals(60, plainTicks);
        assertTrue(ScoreRules.plausible(Game.GLIDE, 1, (plainTicks + 19) / 20));
    }
}
