package com.elongatedorange.ophone.core.games.slice;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.elongatedorange.ophone.core.games.slice.SliceGame.Event;
import com.elongatedorange.ophone.core.games.slice.SliceGame.Kind;
import com.elongatedorange.ophone.core.games.slice.SliceGame.Thing;
import com.elongatedorange.ophone.protocol.Game;
import com.elongatedorange.ophone.protocol.Limits;
import com.elongatedorange.ophone.protocol.ScoreRules;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import org.junit.jupiter.api.Test;

class SliceGameTest {
    private static final float EPS = 1e-3f;

    private static SliceGame empty() {
        return new SliceGame(1L, false);
    }

    private static void stroke(SliceGame g, float ax, float ay, float bx, float by) {
        g.pointer(ax, ay, false);
        g.pointer(ax, ay, true);
        g.pointer(bx, by, true);
    }

    private static void release(SliceGame g) {
        g.pointer(0, 0, false);
    }

    private static List<Event.Type> types(List<Event> events) {
        return events.stream().map(Event::type).toList();
    }

    private static boolean touchesTnt(SliceGame g, float ax, float ay, float bx, float by) {
        for (Thing t : g.things()) {
            if (t.kind() == Kind.TNT && SliceGame.crosses(ax, ay, bx, by, t.x(), t.y(), SliceGame.TNT_RADIUS)) return true;
        }
        return false;
    }

    private static void keepUp(SliceGame g) {
        for (Thing t : List.copyOf(g.things())) {
            if (t.kind() == Kind.TNT || t.y() > SliceGame.H) continue;
            float x = t.x(), y = t.y();
            if (!touchesTnt(g, x - 20, y, x + 20, y)) {
                stroke(g, x - 20, y, x + 20, y);
            } else if (!touchesTnt(g, x, y - 20, x, y + 20)) {
                stroke(g, x, Math.max(0, y - 20), x, Math.min(SliceGame.H, y + 20));
            }
            release(g);
        }
    }

    @Test
    void startsWithThreeHeartsAndNothing() {
        SliceGame g = new SliceGame(7L);
        assertEquals(3, SliceGame.HEARTS);
        assertEquals(3, g.hearts());
        assertEquals(0, g.score());
        assertEquals(0, g.wave());
        assertFalse(g.over());
        assertTrue(g.things().isEmpty());
    }

    @Test
    void aFastHeldStrokeAcrossADropSlicesItForOnePoint() {
        SliceGame g = empty();
        g.toss(Kind.BONE, 180, 400, 0, 0);
        stroke(g, 100, 400, 260, 400);
        assertEquals(1, g.score());
        assertTrue(g.things().isEmpty());
        assertTrue(g.slicing());
        List<Event> events = g.takeEvents();
        assertEquals(List.of(Event.Type.SLICED), types(events));
        assertEquals(Kind.BONE, events.get(0).kind());
        assertEquals(180, events.get(0).x(), EPS);
        assertEquals(400, events.get(0).y(), EPS);
        assertTrue(events.get(0).dx() > 0.99f, "the cut runs the way the blade went");
        assertTrue(g.takeEvents().isEmpty(), "taken once");
    }

    @Test
    void movingThePointerWithoutHoldingSlicesNothing() {
        SliceGame g = empty();
        g.toss(Kind.STRING, 180, 400, 0, 0);
        g.pointer(100, 400, false);
        g.pointer(260, 400, false);
        g.pointer(100, 400, false);
        assertEquals(0, g.score());
        assertEquals(1, g.things().size());
        assertFalse(g.slicing());
    }

    @Test
    void thePressItselfDrawsNoBladeFromWhereThePointerWas() {
        SliceGame g = empty();
        g.toss(Kind.STRING, 180, 400, 0, 0);
        g.pointer(0, 400, false);
        g.pointer(360, 400, true);
        assertEquals(0, g.score());
        assertFalse(g.slicing());
        g.pointer(0, 400, true);
        assertEquals(1, g.score());
    }

    @Test
    void aStrokeMustBeFasterThanTwelveUnitsATick() {
        assertEquals(12f, SliceGame.BLADE_SPEED);
        SliceGame slow = empty();
        slow.toss(Kind.FEATHER, 180, 400, 0, 0);
        slow.pointer(96, 400, true);
        for (float x = 108; x <= 264; x += 12) slow.pointer(x, 400, true);
        assertEquals(0, slow.score(), "twelve a tick is not faster than twelve");
        assertFalse(slow.slicing());

        SliceGame fast = empty();
        fast.toss(Kind.FEATHER, 180, 400, 0, 0);
        fast.pointer(96, 400, true);
        for (float x = 109; x <= 265; x += 13) fast.pointer(x, 400, true);
        assertEquals(1, fast.score());
    }

    @Test
    void aFastStrokeCannotTunnelThroughADrop() {
        SliceGame g = empty();
        g.toss(Kind.SLIME_BALL, 180, 400, 0, 0);
        stroke(g, 0, 400, 360, 400);
        assertEquals(1, g.score());
    }

    @Test
    void theBladeCutsWhatItsSegmentTouchesAndNothingElse() {
        float r = SliceGame.DROP_RADIUS;
        assertTrue(SliceGame.crosses(0, 400 - r + 0.5f, 360, 400 - r + 0.5f, 180, 400, r));
        assertFalse(SliceGame.crosses(0, 400 - r - 0.5f, 360, 400 - r - 0.5f, 180, 400, r));
        assertFalse(SliceGame.crosses(0, 400, 180 - r - 1, 400, 180, 400, r));
        assertFalse(SliceGame.crosses(180 + r + 1, 400, 360, 400, 180, 400, r));
        assertTrue(SliceGame.crosses(0, 400, 180 - r + 1, 400, 180, 400, r));
        assertTrue(SliceGame.crosses(100, 300, 260, 500, 180, 400, r));
        assertFalse(SliceGame.crosses(100, 300, 260, 500, 260, 300, r));

        SliceGame g = empty();
        g.toss(Kind.BONE, 180, 400, 0, 0);
        stroke(g, 0, 400 - r - 1, 360, 400 - r - 1);
        assertEquals(0, g.score());
        assertTrue(g.slicing(), "a blade all the same");
    }

    private static SliceGame row(int drops) {
        SliceGame g = empty();
        for (int i = 0; i < drops; i++) g.toss(Kind.values()[i % 6], 60 + 60 * i, 400, 0, 0);
        return g;
    }

    @Test
    void threeOrMoreDropsInOneStrokeAddTheCountAgainWhenTheStrokeEnds() {
        SliceGame three = row(3);
        stroke(three, 10, 400, 350, 400);
        assertEquals(3, three.score());
        assertEquals(3, three.strokeCount());
        three.takeEvents();
        release(three);
        assertEquals(6, three.score());
        assertEquals(0, three.strokeCount());
        List<Event> events = three.takeEvents();
        assertEquals(List.of(Event.Type.COMBO), types(events));
        assertEquals(3, events.get(0).count());
        assertEquals(1, three.combos());

        SliceGame two = row(2);
        stroke(two, 10, 400, 350, 400);
        release(two);
        assertEquals(2, two.score());
        assertEquals(0, two.combos());

        SliceGame five = row(5);
        stroke(five, 10, 400, 350, 400);
        release(five);
        assertEquals(10, five.score());
    }

    @Test
    void aComboCanBeGatheredOverSeveralFastSegments() {
        SliceGame g = row(3);
        g.pointer(10, 400, true);
        g.pointer(100, 400, true);
        g.pointer(150, 400, true);
        g.pointer(220, 400, true);
        assertEquals(3, g.score());
        release(g);
        assertEquals(6, g.score());
    }

    @Test
    void liftingOrSlowingEndsTheStroke() {
        SliceGame lifted = row(3);
        stroke(lifted, 10, 400, 150, 400);
        assertEquals(2, lifted.score());
        release(lifted);
        stroke(lifted, 150, 400, 350, 400);
        release(lifted);
        assertEquals(3, lifted.score(), "two and then one: no combo");

        SliceGame slowed = row(3);
        stroke(slowed, 10, 400, 150, 400);
        slowed.pointer(155, 400, true);
        assertFalse(slowed.slicing());
        slowed.pointer(350, 400, true);
        release(slowed);
        assertEquals(3, slowed.score());
    }

    @Test
    void aStrokeIsBankedAfterItsLongestRunOfSegments() {
        int n = SliceGame.STROKE_SEGMENTS;
        SliceGame late = empty();
        late.toss(Kind.BONE, 20, 100, 0, 0);
        late.toss(Kind.BONE, 20, 160, 0, 0);
        late.toss(Kind.BONE, 300, 700, 0, 0);
        late.pointer(20, 20, true);
        late.pointer(20, 200, true);
        for (int i = 2; i <= n; i++) late.pointer(i % 2 == 0 ? 120 : 20, 200, true);
        assertEquals(0, late.strokeCount(), "banked at " + n + " segments");
        late.pointer(300, 760, true);
        release(late);
        assertEquals(3, late.score());

        SliceGame within = empty();
        within.toss(Kind.BONE, 20, 100, 0, 0);
        within.toss(Kind.BONE, 20, 160, 0, 0);
        within.toss(Kind.BONE, 70, 200, 0, 0);
        within.pointer(20, 20, true);
        within.pointer(20, 200, true);
        for (int i = 2; i <= n; i++) within.pointer(i % 2 == 0 ? 120 : 20, 200, true);
        assertEquals(6, within.score());
        assertEquals(1, within.combos());
    }

    @Test
    void thingsFlyOnBallisticArcs() {
        SliceGame g = empty();
        Thing t = g.toss(Kind.ENDER_PEARL, 100, 500, 2, -10);
        g.tick();
        assertEquals(102, t.x(), EPS);
        assertEquals(500 - 10 + SliceGame.GRAVITY, t.y(), EPS);
        assertEquals(100, t.prevX(), EPS);
        assertEquals(500, t.prevY(), EPS);
        g.tick();
        assertEquals(104, t.x(), EPS);
        assertEquals(500 - 20 + 3 * SliceGame.GRAVITY, t.y(), EPS);
        assertEquals(2, t.age());
    }

    @Test
    void anUnslicedDropLeavingTheScreenCostsAHeart() {
        SliceGame g = empty();
        g.toss(Kind.GUNPOWDER, 180, SliceGame.H - 40, 0, 4);
        int ticks = 0;
        while (!g.things().isEmpty()) {
            assertEquals(3, g.hearts());
            g.tick();
            ticks++;
        }
        assertTrue(ticks > 5, "it is gone only once all of it is below the screen");
        assertEquals(2, g.hearts());
        assertEquals(0, g.score());
        List<Event> events = g.takeEvents();
        assertEquals(List.of(Event.Type.MISSED), types(events));
        assertEquals(180, events.get(0).x(), EPS);
    }

    @Test
    void aDropStillRisingFromUnderTheScreenIsNotMissed() {
        SliceGame g = empty();
        g.toss(Kind.GUNPOWDER, 180, SliceGame.SPAWN_Y, 0, -30);
        g.tick();
        assertEquals(1, g.things().size());
        assertEquals(3, g.hearts());
    }

    @Test
    void tntThatFallsAwayCostsNothing() {
        SliceGame g = empty();
        g.toss(Kind.TNT, 180, SliceGame.H - 10, 0, 6);
        for (int i = 0; i < 40; i++) g.tick();
        assertTrue(g.things().isEmpty());
        assertEquals(3, g.hearts());
        assertTrue(g.takeEvents().isEmpty());
    }

    @Test
    void slicingTntCostsAHeartClearsTheScreenAndLosesTheStroke() {
        SliceGame g = empty();
        g.toss(Kind.BONE, 40, 400, 0, 0);
        g.toss(Kind.BONE, 90, 400, 0, 0);
        g.toss(Kind.BONE, 140, 400, 0, 0);
        g.toss(Kind.TNT, 250, 400, 0, 0);
        g.toss(Kind.FEATHER, 180, 100, 0, 0);
        stroke(g, 10, 400, 170, 400);
        assertEquals(3, g.strokeCount());
        g.takeEvents();
        g.pointer(350, 400, true);
        assertEquals(2, g.hearts());
        assertTrue(g.things().isEmpty(), "the feather is gone too, and costs nothing");
        assertEquals(0, g.strokeCount());
        release(g);
        assertEquals(3, g.score(), "no combo bonus for a stroke that ends in TNT");
        assertEquals(List.of(Event.Type.BLAST), types(g.takeEvents()));
        for (int i = 0; i < 100; i++) g.tick();
        assertEquals(2, g.hearts());
    }

    @Test
    void tntIsSmallerToHitThanADropAndGoesFirst() {
        assertTrue(SliceGame.TNT_RADIUS < SliceGame.DROP_RADIUS);
        SliceGame g = empty();
        g.toss(Kind.BONE, 100, 400, 0, 0);
        g.toss(Kind.TNT, 200, 400, 0, 0);
        stroke(g, 10, 400, 350, 400);
        assertEquals(0, g.score());
        assertEquals(2, g.hearts());

        SliceGame near = empty();
        near.toss(Kind.TNT, 200, 400, 0, 0);
        float y = 400 - SliceGame.TNT_RADIUS - 1;
        stroke(near, 10, y, 350, y);
        assertEquals(3, near.hearts());
    }

    @Test
    void endsAtZeroHeartsAndThenNothingChanges() {
        SliceGame g = empty();
        for (int i = 0; i < 3; i++) g.toss(Kind.STRING, 60 + 100 * i, SliceGame.H + SliceGame.DROP_RADIUS - 1 - i, 0, 1);
        g.tick();
        assertEquals(2, g.hearts());
        assertFalse(g.over());
        g.tick();
        g.tick();
        assertEquals(0, g.hearts());
        assertTrue(g.over());
        g.toss(Kind.BONE, 180, 400, 0, 0);
        stroke(g, 100, 400, 260, 400);
        assertEquals(0, g.score());
        assertEquals(0, g.hearts());
    }

    @Test
    void theLastTntEndsTheRunAndAStrokeOpenAtTheEndOfARunIsBanked() {
        SliceGame g = empty();
        g.toss(Kind.STRING, 60, SliceGame.H + SliceGame.DROP_RADIUS - 1, 0, 1);
        g.toss(Kind.STRING, 160, SliceGame.H + SliceGame.DROP_RADIUS - 1, 0, 1);
        g.tick();
        assertEquals(1, g.hearts());
        g.toss(Kind.TNT, 200, 400, 0, 0);
        stroke(g, 100, 400, 260, 400);
        assertTrue(g.over());
        assertEquals(0, g.score());

        SliceGame banked = row(3);
        banked.toss(Kind.STRING, 60, SliceGame.H + SliceGame.DROP_RADIUS - 1, 0, 1);
        banked.toss(Kind.STRING, 160, SliceGame.H + SliceGame.DROP_RADIUS - 1, 0, 1);
        banked.toss(Kind.STRING, 260, SliceGame.H + SliceGame.DROP_RADIUS - 1, 0, 1);
        stroke(banked, 10, 400, 350, 400);
        assertEquals(3, banked.score());
        banked.tick();
        assertTrue(banked.over());
        assertEquals(6, banked.score());
    }

    @Test
    void theScoreStopsAtTheHighestTheLeaderboardsTake() {
        assertEquals(ScoreRules.maxScore(Game.SLICE), SliceGame.MAX_SCORE);
        SliceGame g = empty();
        g.award(SliceGame.MAX_SCORE - 1);
        assertEquals(SliceGame.MAX_SCORE - 1, g.score());
        g.toss(Kind.BONE, 180, 400, 0, 0);
        g.toss(Kind.BONE, 240, 400, 0, 0);
        stroke(g, 100, 400, 300, 400);
        assertEquals(SliceGame.MAX_SCORE, g.score());
        g.award(Integer.MAX_VALUE);
        assertEquals(SliceGame.MAX_SCORE, g.score());
    }

    private record Launch(int tick, int wave, Kind kind) {}

    private static List<Launch> launches(long seed, int ticks) {
        SliceGame g = new SliceGame(seed);
        List<Launch> out = new ArrayList<>();
        Set<Integer> seen = new HashSet<>();
        for (int i = 0; i < ticks && !g.over(); i++) {
            keepUp(g);
            g.tick();
            for (Thing t : g.things()) {
                if (seen.add(t.id())) out.add(new Launch(g.ticks(), g.wave(), t.kind()));
            }
        }
        assertEquals(out.size(), g.launched());
        return out;
    }

    @Test
    void theFirstDropComesSoonAndAlone() {
        for (long seed = 0; seed < 20; seed++) {
            List<Launch> all = launches(seed, 60);
            assertEquals(SliceGame.FIRST_LAUNCH, all.get(0).tick());
            assertEquals(1, all.get(0).wave());
            assertNotEquals(Kind.TNT, all.get(0).kind());
            assertEquals(1, all.stream().filter(l -> l.wave() == 1).count());
        }
    }

    @Test
    void wavesGrowFromOneToFiveObjectsAndComeFaster() {
        assertEquals(1, SliceGame.waveSize(1));
        assertEquals(5, SliceGame.waveSize(40));
        for (int w = 1; w < 60; w++) {
            assertTrue(SliceGame.waveSize(w + 1) >= SliceGame.waveSize(w));
            assertTrue(SliceGame.waveSize(w) <= SliceGame.WAVE_MAX);
            assertTrue(SliceGame.gapAfter(w + 1) <= SliceGame.gapAfter(w));
            assertTrue(SliceGame.gapAfter(w) >= SliceGame.GAP_MIN);
        }
        assertTrue(SliceGame.gapAfter(1) > SliceGame.gapAfter(40));
        assertEquals(5, SliceGame.WAVE_MAX);

        Set<Integer> sizes = new HashSet<>();
        int longest = 0;
        for (long seed = 0; seed < 12; seed++) {
            Map<Integer, Integer> perWave = new HashMap<>();
            List<Launch> all = launches(seed, 4000);
            for (Launch l : all) perWave.merge(l.wave(), 1, Integer::sum);
            longest = Math.max(longest, perWave.size());
            for (Map.Entry<Integer, Integer> e : perWave.entrySet()) {
                assertTrue(e.getValue() >= 1 && e.getValue() <= SliceGame.WAVE_MAX, "wave " + e.getKey() + ": " + e.getValue());
                assertTrue(e.getValue() <= SliceGame.waveSize(e.getKey()) + (e.getKey() >= SliceGame.TNT_FROM_WAVE ? 1 : 0));
                sizes.add(e.getValue());
            }
        }
        assertEquals(Set.of(1, 2, 3, 4, 5), sizes);
        assertTrue(longest > 40, "the careful player lasts: " + longest + " waves");
    }

    @Test
    void tntComesFromWaveFiveAndAllSixDropsAreThrown() {
        assertEquals(5, SliceGame.TNT_FROM_WAVE);
        Set<Kind> kinds = EnumSet.noneOf(Kind.class);
        int tnt = 0, objects = 0;
        for (long seed = 0; seed < 12; seed++) {
            Map<Integer, Integer> tntPerWave = new HashMap<>();
            for (Launch l : launches(seed, 3000)) {
                kinds.add(l.kind());
                objects++;
                if (l.kind() != Kind.TNT) continue;
                tnt++;
                assertTrue(l.wave() >= SliceGame.TNT_FROM_WAVE, "TNT in wave " + l.wave());
                assertEquals(1, tntPerWave.merge(l.wave(), 1, Integer::sum), "one TNT a wave at most");
            }
        }
        assertEquals(EnumSet.allOf(Kind.class), kinds);
        assertEquals(7, Kind.values().length);
        assertTrue(tnt > 20 && tnt * 4 < objects, tnt + " TNT of " + objects);
    }

    @Test
    void neverMoreThanFourObjectsASecond() {
        assertTrue(SliceGame.STAGGER * 4 >= 20, "launches are at least a quarter of a second apart");
        assertTrue(SliceGame.GAP_MIN >= SliceGame.STAGGER);
        for (long seed = 0; seed < 12; seed++) {
            List<Launch> all = launches(seed, 4000);
            for (int i = 1; i < all.size(); i++) {
                assertTrue(all.get(i).tick() - all.get(i - 1).tick() >= SliceGame.STAGGER, "seed " + seed + " launch " + i);
            }
            for (int i = 4; i < all.size(); i++) {
                assertTrue(all.get(i).tick() - all.get(i - 4).tick() >= 20, "five launches within a second");
            }
        }
    }

    @Test
    void everyThrowRisesIntoTheScreenAndStaysBetweenItsSides() {
        int flights = 0;
        for (long seed = 0; seed < 150; seed++) {
            SliceGame g = new SliceGame(seed);
            Map<Integer, Float> top = new HashMap<>();
            for (int i = 0; i < 2000 && !g.over(); i++) {
                g.tick();
                for (Thing t : g.things()) {
                    top.merge(t.id(), t.y(), Math::min);
                    assertTrue(t.x() >= SliceGame.DROP_RADIUS && t.x() <= SliceGame.W - SliceGame.DROP_RADIUS,
                            "seed " + seed + ": x " + t.x());
                }
            }
            assertTrue(g.over(), "nobody is slicing");
            for (Thing t : g.things()) top.remove(t.id());
            for (float y : top.values()) {
                assertTrue(y >= 150 && y <= 430, "seed " + seed + ": a throw topped out at " + y);
                flights++;
            }
        }
        assertTrue(flights >= 450);
    }

    private static String played(long seed, long hand, int ticks) {
        SliceGame g = new SliceGame(seed);
        Random r = new Random(hand);
        float x = 180, y = 400;
        for (int i = 0; i < ticks && !g.over(); i++) {
            x = Math.clamp(x + r.nextInt(121) - 60, 0, SliceGame.W);
            y = Math.clamp(y + r.nextInt(121) - 60, 0, SliceGame.H);
            g.pointer(x, y, r.nextInt(8) != 0);
            g.tick();
        }
        StringBuilder sb = new StringBuilder();
        sb.append(g.score()).append(' ').append(g.hearts()).append(' ').append(g.ticks()).append(' ').append(g.wave());
        for (Thing t : g.things()) sb.append(' ').append(t.kind()).append(t.x()).append(',').append(t.y());
        return sb.toString();
    }

    @Test
    void theSameSeedAndInputsGiveTheSameGame() {
        Set<String> outcomes = new HashSet<>();
        for (long seed = 1; seed <= 8; seed++) {
            String a = played(seed, 99, 600);
            assertEquals(a, played(seed, 99, 600));
            outcomes.add(a);
        }
        assertTrue(outcomes.size() >= 7, "other seeds, other games");
        assertNotEquals(played(3, 99, 600), played(3, 100, 600));
    }

    private static long mostLaunched(int t) {
        return t < SliceGame.FIRST_LAUNCH ? 0 : (t - SliceGame.FIRST_LAUNCH) / SliceGame.STAGGER + 1;
    }

    @Test
    void noRunCanOutscoreTheLeaderboardRateAtAnyMomentItCouldEnd() {
        for (int t = 1; t <= Limits.SCORE_SECONDS_MAX * 20; t++) {
            long most = Math.min(SliceGame.MAX_SCORE, 2 * mostLaunched(t));
            int seconds = (t + 19) / 20;
            assertTrue(most <= 15L * seconds, most + " points after " + t + " ticks");
            if (most >= 1 && seconds >= 3) {
                assertTrue(ScoreRules.plausible(Game.SLICE, (int) most, seconds), most + " in " + seconds + " s");
            }
        }
        assertTrue(2 * (20 / SliceGame.STAGGER) <= 15);
    }

    private static void greedy(SliceGame g, float[] at) {
        for (Thing t : List.copyOf(g.things())) {
            if (t.kind() == Kind.TNT || t.y() > SliceGame.H - 10) continue;
            float dx = t.x() - at[0], dy = t.y() - at[1];
            float d = (float) Math.hypot(dx, dy);
            if (d < 1) {
                dx = 1;
                dy = 0;
                d = 1;
            }
            float bx = Math.clamp(t.x() + dx / d * 40, 0, SliceGame.W), by = Math.clamp(t.y() + dy / d * 40, 0, SliceGame.H);
            if (touchesTnt(g, at[0], at[1], bx, by)) continue;
            g.pointer(bx, by, true);
            at[0] = bx;
            at[1] = by;
        }
    }

    @Test
    void theGreediestPlayStaysWithinTheBoundsOnEveryTick() {
        int combos = 0, best = 0;
        for (long seed = 0; seed < 40; seed++) {
            SliceGame g = new SliceGame(seed);
            float[] at = {180, 400};
            g.pointer(at[0], at[1], true);
            for (int t = 1; t <= 6000 && !g.over(); t++) {
                greedy(g, at);
                g.tick();
                greedy(g, at);
                int seconds = (t + 19) / 20;
                long drops = g.things().stream().filter(x -> x.kind() != Kind.TNT).count();
                assertTrue(g.launched() <= mostLaunched(t), "seed " + seed + " tick " + t);
                assertTrue(g.score() <= 2L * (g.launched() - drops), "seed " + seed + " tick " + t);
                assertTrue(g.score() <= 15L * seconds, g.score() + " after " + t + " ticks, seed " + seed);
                if (g.score() >= 1 && seconds >= 3) {
                    assertTrue(ScoreRules.plausible(Game.SLICE, g.score(), seconds), g.score() + " in " + seconds + " s");
                }
            }
            combos += g.combos();
            best = Math.max(best, g.score());
        }
        assertTrue(combos > 200, "the greedy hand does make combos: " + combos);
        assertTrue(best > 400, "and scores: " + best);
    }

    @Test
    void theShortestScoringRun() {
        int earliest = Integer.MAX_VALUE;
        for (long seed = 0; seed < 200; seed++) {
            SliceGame g = new SliceGame(seed);
            int t = 0;
            while (g.score() == 0) {
                stroke(g, 0, SliceGame.H, SliceGame.W, SliceGame.H);
                release(g);
                if (g.score() > 0) break;
                g.tick();
                t++;
            }
            assertTrue(t >= SliceGame.FIRST_LAUNCH + 1, "seed " + seed + ": " + t);
            earliest = Math.min(earliest, t);
        }
        assertEquals(SliceGame.FIRST_LAUNCH + 1, earliest);
        assertEquals(16, earliest);
        assertFalse(ScoreRules.plausible(Game.SLICE, 1, (earliest + 19) / 20), "too short to be sent, and harmless");
        assertTrue(ScoreRules.plausible(Game.SLICE, 1, (41 + 19) / 20));
        assertTrue(ScoreRules.plausible(Game.SLICE, (int) (2 * mostLaunched(41)), 3));
    }
}
