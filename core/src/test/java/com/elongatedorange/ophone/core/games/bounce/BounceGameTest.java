package com.elongatedorange.ophone.core.games.bounce;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.elongatedorange.ophone.core.games.bounce.BounceGame.Block;
import com.elongatedorange.ophone.core.games.bounce.BounceGame.Kind;
import com.elongatedorange.ophone.protocol.Game;
import com.elongatedorange.ophone.protocol.Limits;
import com.elongatedorange.ophone.protocol.ScoreRules;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

class BounceGameTest {
    private static final double EPS = 1e-9;

    private static BounceGame on(Block... blocks) {
        List<Block> all = new ArrayList<>();
        all.add(Block.fixed(Kind.SLIME, 4, 0));
        all.addAll(List.of(blocks));
        return new BounceGame(all);
    }

    private static double apexUntilNextBounce(BounceGame g) {
        int bounces = g.bounces();
        double apex = g.y();
        for (int i = 0; i < 500 && g.bounces() == bounces && !g.over(); i++) {
            g.tick();
            apex = Math.max(apex, g.y());
        }
        assertEquals(bounces + 1, g.bounces(), "no bounce came");
        return apex;
    }

    private static List<Block> course(long seed, double upTo) {
        BounceGame.Generator gen = new BounceGame.Generator(seed);
        List<Block> blocks = new ArrayList<>();
        while (gen.top() <= upTo) blocks.addAll(gen.next());
        blocks.removeIf(b -> b.top() > upTo);
        return blocks;
    }

    @Test
    void startsStandingOnTheGroundInTheMiddle() {
        BounceGame g = new BounceGame(1);
        assertEquals(BounceGame.WIDTH / 2, g.x(), EPS);
        assertEquals(0, g.y(), EPS);
        assertEquals(0, g.score());
        assertEquals(0, g.ticks());
        assertFalse(g.over());
        assertEquals(-BounceGame.START_ABOVE_BOTTOM, g.cameraBottom(), EPS);
        Block ground = g.blocks().get(0);
        assertEquals(0, ground.top(), EPS);
        assertEquals(BounceGame.WIDTH / 2, ground.halfWidth(), EPS, "the ground spans the screen: nobody falls at the start");
    }

    @Test
    void theFigureBouncesByItself() {
        BounceGame g = on();
        double apex = apexUntilNextBounce(g);
        assertEquals(BounceGame.apex(BounceGame.SLIME_SPEED), apex, EPS);
        assertEquals(0, g.y(), EPS, "back on the block it left");
        assertEquals(Kind.SLIME, g.lastBounce().kind());
        assertEquals(apex, apexUntilNextBounce(g), EPS, "and every bounce is the same height");
    }

    @Test
    void honeyBouncesHalfAsHighAndTheLaunchPadThreeTimes() {
        double slime = BounceGame.apex(BounceGame.SLIME_SPEED);
        assertEquals(0.5, BounceGame.apex(BounceGame.HONEY_SPEED) / slime, 0.06);
        assertEquals(3.0, BounceGame.apex(BounceGame.LAUNCH_SPEED) / slime, 0.15);

        BounceGame honey = on(Block.fixed(Kind.HONEY, 4, 2));
        apexUntilNextBounce(honey);
        assertEquals(Kind.HONEY, honey.lastBounce().kind());
        assertEquals(2 + BounceGame.apex(BounceGame.HONEY_SPEED), apexUntilNextBounce(honey), EPS);

        BounceGame pad = on(Block.fixed(Kind.LAUNCH, 4, 2));
        apexUntilNextBounce(pad);
        assertEquals(Kind.LAUNCH, pad.lastBounce().kind());
        while (pad.vy() > 0) pad.tick();
        assertEquals(2 + BounceGame.apex(BounceGame.LAUNCH_SPEED), pad.height(), EPS);
    }

    @Test
    void blocksAreOnlySolidFromAbove() {
        BounceGame g = on(Block.fixed(Kind.SLIME, 4, 2));
        while (g.y() < 2) g.tick();
        assertEquals(0, g.bounces(), "rising through a block does nothing");
        apexUntilNextBounce(g);
        assertEquals(2, g.y(), EPS);
    }

    @Test
    void packedIceBreaksAfterOneBounce() {
        BounceGame g = on(Block.fixed(Kind.ICE, 4, 2));
        apexUntilNextBounce(g);
        assertEquals(Kind.ICE, g.lastBounce().kind());
        assertEquals(2, g.y(), EPS);
        assertTrue(g.blocks().stream().noneMatch(b -> b.kind() == Kind.ICE), "the ice is gone");
        double apex = apexUntilNextBounce(g);
        assertEquals(2 + BounceGame.apex(BounceGame.SLIME_SPEED), apex, EPS, "it bounced as high as slime, once");
        assertEquals(0, g.y(), EPS, "and the second time there was nothing there");
    }

    @Test
    void aMovingBlockGoesToAndFroAndCarriesItsLandingPlace() {
        Block mover = Block.moving(2, 2, 1, 3, 0.1);
        BounceGame g = on(mover);
        double least = 9, most = -9;
        for (int i = 0; i < 200; i++) {
            g.tick();
            least = Math.min(least, mover.x());
            most = Math.max(most, mover.x());
        }
        assertEquals(1, least, 0.1001);
        assertEquals(3, most, 0.1001);
        assertTrue(g.blocks().stream().allMatch(b -> b == mover || b.vx() == 0), "nothing else moves");

        BounceGame follow = on(Block.moving(4, 2, 3, 5, 0.1));
        for (int i = 0; i < 500 && (follow.lastBounce() == null || follow.lastBounce().kind() != Kind.MOVING); i++) {
            follow.steerTo(follow.blocks().get(1).x());
            follow.tick();
        }
        assertEquals(Kind.MOVING, follow.lastBounce().kind());
    }

    @Test
    void aBlockIsMissedBesideItsEdge() {
        double edge = 0.8 + BounceGame.FOOT;
        BounceGame on = on(Block.fixed(Kind.HONEY, 4 + edge - 0.01, 2));
        apexUntilNextBounce(on);
        assertEquals(Kind.HONEY, on.lastBounce().kind());
        BounceGame off = on(Block.fixed(Kind.HONEY, 4 + edge + 0.01, 2));
        apexUntilNextBounce(off);
        assertEquals(Kind.SLIME, off.lastBounce().kind());
    }

    @Test
    void steeringMovesWhileHeldAndStopsWhenLetGo() {
        BounceGame g = on();
        g.steer(1);
        g.tick();
        g.tick();
        assertEquals(4 + 2 * BounceGame.STEER_SPEED, g.x(), EPS);
        g.steer(0);
        g.tick();
        assertEquals(4 + 2 * BounceGame.STEER_SPEED, g.x(), EPS);
        g.steer(-1);
        g.tick();
        assertEquals(4 + BounceGame.STEER_SPEED, g.x(), EPS);
    }

    @Test
    void steeringTowardAPlaceStopsThere() {
        BounceGame g = on();
        g.steerTo(4.7);
        g.tick();
        assertEquals(4.3, g.x(), EPS);
        g.tick();
        g.tick();
        g.tick();
        assertEquals(4.7, g.x(), EPS, "no overshoot, no jitter");
        g.steerTo(1);
        g.tick();
        assertEquals(4.4, g.x(), EPS);
        g.steer(0);
        g.tick();
        assertEquals(4.4, g.x(), EPS, "a key state replaces the place");
    }

    @Test
    void theScreenWrapsLeftToRight() {
        BounceGame g = on(Block.fixed(Kind.HONEY, 7.9, 2));
        g.steer(-1);
        for (int i = 0; i < 14; i++) g.tick();
        assertEquals(BounceGame.WIDTH - 0.2, g.x(), 1e-6);
        g.steer(0);
        apexUntilNextBounce(g);
        BounceGame h = on(Block.fixed(Kind.HONEY, 7.9, 2));
        h.steerTo(0.1);
        for (int i = 0; i < 400 && h.bounces() == 0; i++) h.tick();
        assertEquals(Kind.HONEY, h.lastBounce().kind(), "a block at the edge is landed on from the other side");
    }

    @Test
    void theCameraOnlyMovesUp() {
        BounceGame g = on(Block.fixed(Kind.LAUNCH, 4, 2));
        double last = g.cameraBottom();
        boolean moved = false;
        for (int i = 0; i < 300 && !g.over(); i++) {
            g.tick();
            assertTrue(g.cameraBottom() >= last, "tick " + i);
            assertTrue(g.y() - g.cameraBottom() <= BounceGame.CAMERA_LEAD + EPS, "the figure never leaves the top");
            moved |= g.cameraBottom() > last;
            last = g.cameraBottom();
        }
        assertTrue(moved);
    }

    @Test
    void fallingBelowTheCameraEndsTheRun() {
        BounceGame g = on(Block.fixed(Kind.LAUNCH, 4, 2));
        while (g.lastBounce() == null) g.tick();
        g.steer(1);
        for (int i = 0; i < 10; i++) g.tick();
        g.steer(0);
        int i = 0;
        for (; i < 500 && !g.over(); i++) g.tick();
        assertTrue(g.over());
        assertTrue(g.y() + BounceGame.FIGURE_H < g.cameraBottom(), "it ends when the figure is wholly out of sight");
        int score = g.score();
        assertEquals((int) Math.floor(2 + BounceGame.apex(BounceGame.LAUNCH_SPEED)), score);
        int ticks = g.ticks();
        g.tick();
        assertEquals(ticks, g.ticks(), "a finished run does not go on");
        g.steer(1);
        assertEquals(score, g.score());
    }

    @Test
    void theScoreIsTheGreatestHeightReachedInBlocks() {
        BounceGame g = on();
        int most = 0;
        for (int i = 0; i < 60; i++) {
            g.tick();
            assertTrue(g.score() >= most, "never goes down on the way down");
            most = g.score();
            assertEquals((int) Math.floor(g.height() + 1e-9), g.score());
        }
        assertEquals((int) Math.floor(BounceGame.apex(BounceGame.SLIME_SPEED)), most);
    }

    @Test
    void sameSeedAndInputsGiveTheSameGame() {
        BounceGame a = new BounceGame(77), b = new BounceGame(77), c = new BounceGame(78);
        boolean differs = false;
        for (int i = 0; i < 3000; i++) {
            for (BounceGame g : List.of(a, b, c)) {
                if (!g.over()) {
                    g.steer(BounceGame.pilot(g));
                    g.tick();
                }
            }
            assertEquals(a.x(), b.x());
            assertEquals(a.y(), b.y());
            assertEquals(a.score(), b.score());
            differs |= a.x() != c.x();
        }
        assertTrue(a.score() > 100, "the pilot climbed: " + a.score());
        assertTrue(differs, "another seed is another course");
        assertNotEquals(course(77, 200).toString(), course(78, 200).toString());
        assertEquals(course(77, 200).toString(), course(77, 200).toString());
    }

    @Test
    void theFirstBlocksAreAllPlainSlime() {
        for (long seed = 1; seed <= 50; seed++) {
            for (Block b : course(seed, BounceGame.EASY_START)) {
                assertEquals(Kind.SLIME, b.kind(), "seed " + seed + " at " + b.top());
            }
        }
    }

    @Test
    void spacingGrowsAndIceAndMovingBlocksBecomeCommonerWithHeight() {
        double lowGap = 0, highGap = 0;
        int lowTricky = 0, highTricky = 0, lowBlocks = 0, highBlocks = 0, pads = 0, honey = 0, all = 0;
        for (long seed = 1; seed <= 30; seed++) {
            List<Block> blocks = course(seed, 900);
            double lastLow = 0, lastHigh = 700;
            for (Block b : blocks) {
                all++;
                if (b.kind() == Kind.LAUNCH) pads++;
                if (b.kind() == Kind.HONEY) honey++;
                boolean tricky = b.kind() == Kind.ICE || b.kind() == Kind.MOVING;
                if (b.top() < 100) {
                    lowBlocks++;
                    if (tricky) lowTricky++;
                    lastLow = b.top();
                } else if (b.top() >= 700) {
                    highBlocks++;
                    if (tricky) highTricky++;
                    lastHigh = b.top();
                }
            }
            lowGap += lastLow;
            highGap += lastHigh - 700;
        }
        lowGap /= lowBlocks;
        highGap /= highBlocks;
        assertTrue(highGap > 1.5 * lowGap, "blocks are " + lowGap + " apart low down, " + highGap + " high up");
        double low = lowTricky / (double) lowBlocks, high = highTricky / (double) highBlocks;
        assertTrue(low > 0.02 && high > 2.5 * low && high < 0.7, low + " tricky low down, " + high + " high up");
        assertTrue(pads > 0 && pads < all * 0.05, "launch pads are rare: " + pads + " of " + all);
        assertTrue(honey > all * 0.04, "there is honey: " + honey + " of " + all);
    }

    @Test
    void everyBlockIsBuiltLikeItsKind() {
        for (long seed = 1; seed <= 30; seed++) {
            double last = 0;
            for (Block b : course(seed, 900)) {
                assertTrue(b.top() >= last, "blocks come in order of height");
                last = b.top();
                assertTrue(b.x() >= 0 && b.x() < BounceGame.WIDTH);
                assertTrue(b.halfWidth() >= 0.6 && b.halfWidth() <= 0.9);
                if (b.kind() == Kind.MOVING) {
                    assertTrue(b.vx() != 0 && Math.abs(b.vx()) < BounceGame.STEER_SPEED / 3, "slow enough to catch");
                    assertTrue(b.lo() >= b.halfWidth() - EPS && b.hi() <= BounceGame.WIDTH - b.halfWidth() + EPS);
                    assertTrue(b.hi() - b.lo() >= 1.5);
                } else {
                    assertEquals(0, b.vx());
                }
            }
        }
    }

    @Test
    void aBlockWithinOneBounceIsAlwaysAbove() {
        double slimeAir = BounceGame.airTicks(BounceGame.SLIME_SPEED, BounceGame.SLIME_REACH);
        double honeyAir = BounceGame.airTicks(BounceGame.HONEY_SPEED, BounceGame.HONEY_REACH);
        assertTrue(slimeAir * BounceGame.STEER_SPEED >= BounceGame.WIDTH / 2 + 1, "slime: " + slimeAir + " ticks");
        assertTrue(honeyAir * BounceGame.STEER_SPEED >= BounceGame.HONEY_SPAN + 1, "honey: " + honeyAir + " ticks");
        assertTrue(BounceGame.SLIME_REACH <= BounceGame.apex(BounceGame.SLIME_SPEED) - 0.4);
        assertTrue(BounceGame.HONEY_REACH <= BounceGame.apex(BounceGame.HONEY_SPEED) - 0.4);

        for (long seed = 1; seed <= 200; seed++) {
            List<Block> blocks = course(seed, 1200);
            for (int i = 0; i < blocks.size(); i++) {
                Block from = blocks.get(i);
                if (from.top() > 1190) break;
                boolean honey = from.kind() == Kind.HONEY;
                double reach = honey ? BounceGame.HONEY_REACH : BounceGame.SLIME_REACH;
                boolean found = false;
                for (int j = i + 1; j < blocks.size() && blocks.get(j).top() <= from.top() + reach + EPS; j++) {
                    Block to = blocks.get(j);
                    if (to.top() - from.top() < 0.3) continue;
                    if (!honey) {
                        found = true;
                    } else if (to.vx() == 0
                            && Math.abs(BounceGame.wrappedDelta(to.x(), from.x())) <= BounceGame.HONEY_SPAN + EPS) {
                        found = true;
                    }
                }
                assertTrue(found, "seed " + seed + ": nothing in reach above the " + from.kind() + " at " + from.top());
            }
        }
    }

    @Test
    void aSimpleBotClimbsManySeeds() {
        for (long seed = 1; seed <= 150; seed++) {
            BounceGame g = new BounceGame(seed);
            int tick = 0;
            for (; tick < 40_000 && g.score() < 1500; tick++) {
                g.steer(BounceGame.pilot(g));
                g.tick();
                assertFalse(g.over(), "seed " + seed + ": the bot fell at height " + g.score() + ", tick " + tick);
            }
            assertTrue(g.score() >= 1500, "seed " + seed + ": only " + g.score() + " after " + tick + " ticks");
        }
    }

    @Test
    void noTickClimbsMoreThanOneBlock() {
        double fastest = Math.max(BounceGame.LAUNCH_SPEED, Math.max(BounceGame.SLIME_SPEED, BounceGame.HONEY_SPEED));
        assertEquals(BounceGame.LAUNCH_SPEED, fastest);
        assertTrue(BounceGame.LAUNCH_SPEED - BounceGame.GRAVITY < 1.0, "the first tick off a launch pad is the fastest");
        assertEquals(BounceGame.MAX_SCORE, ScoreRules.maxScore(Game.BOUNCE));
        assertTrue(Limits.SCORE_SECONDS_MAX * 20L <= BounceGame.MAX_SCORE,
                "the longest run the server takes is too short to reach the highest score even at a block a tick");
    }

    @Test
    void aChainOfLaunchPadsStaysInsideTheScoreRules() {
        double step = Math.floor(BounceGame.apex(BounceGame.LAUNCH_SPEED) * 100) / 100 - 0.01;
        List<Block> blocks = new ArrayList<>();
        for (int i = 0; i < 2000; i++) blocks.add(Block.fixed(Kind.LAUNCH, 4, i * step));
        BounceGame g = new BounceGame(blocks);
        g.launchNow();
        double last = 0;
        for (int tick = 1; tick <= 40_000; tick++) {
            g.tick();
            assertFalse(g.over());
            assertTrue(g.y() - last < 1.0, "tick " + tick + " climbed " + (g.y() - last));
            last = g.y();
            assertTrue(g.score() <= tick, g.score() + " after " + tick + " ticks");
            int seconds = (tick + 19) / 20;
            assertTrue(g.score() <= 20 * seconds);
            if (seconds >= 2) assertTrue(ScoreRules.plausible(Game.BOUNCE, g.score(), seconds), "tick " + tick);
        }
        assertTrue(g.bounces() > 1500, "the chain held: " + g.bounces() + " launches");
        assertTrue(g.score() > 15_000, "about nine blocks a second: " + g.score());
    }

    @Test
    void theShortestRunTheServerTakesIsTwentyOneTicks() {
        BounceGame g = new BounceGame(5);
        int firstPoint = 0;
        for (int tick = 1; tick <= 21; tick++) {
            g.tick();
            if (firstPoint == 0 && g.score() >= 1) firstPoint = tick;
            boolean accepted = ScoreRules.plausible(Game.BOUNCE, Math.max(1, g.score()), (tick + 19) / 20);
            assertEquals(tick >= 21, accepted, "tick " + tick);
        }
        assertTrue(firstPoint <= 3, "the first block of height comes at tick " + firstPoint);
        assertTrue(g.score() >= 1 && g.score() <= 3, "the first bounce alone scores " + g.score());
    }

    @Test
    void theScoreStopsAtTheMostTheServerTakes() {
        BounceGame g = on(Block.fixed(Kind.SLIME, 4, BounceGame.MAX_SCORE + 50));
        g.liftTo(BounceGame.MAX_SCORE + 51);
        g.tick();
        assertEquals(BounceGame.MAX_SCORE, g.score());
    }

    @Test
    void theDodgerFallsSoonAfterItStartsDodging() {
        for (long seed = 1; seed <= 60; seed++) {
            BounceGame g = new BounceGame(seed);
            while (g.height() < 15) {
                g.steer(BounceGame.pilot(g));
                g.tick();
            }
            int tick = 0;
            for (; tick < 2000 && !g.over(); tick++) {
                g.steer(BounceGame.dodge(g));
                g.tick();
            }
            assertTrue(g.over(), "seed " + seed + " never fell");
        }
        assertNull(new BounceGame(1).lastBounce());
    }
}
