package com.elongatedorange.ophone.core.games.dash;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.elongatedorange.ophone.core.games.dash.DashGame.Event;
import com.elongatedorange.ophone.core.games.dash.DashGame.GameEvent;
import com.elongatedorange.ophone.core.games.dash.DashGame.Kind;
import com.elongatedorange.ophone.core.games.dash.DashGame.Obstacle;
import com.elongatedorange.ophone.core.games.SoloGame;
import com.elongatedorange.ophone.protocol.Game;
import com.elongatedorange.ophone.protocol.Limits;
import com.elongatedorange.ophone.protocol.ScoreRules;
import java.util.ArrayList;
import java.util.List;
import java.util.TreeSet;
import org.junit.jupiter.api.Test;

class DashGameTest {
    private static final float EPS = 1e-4f;

    private static DashGame course(float startDistance, Obstacle... obstacles) {
        return new DashGame(List.of(obstacles), startDistance);
    }

    private static DashGame course(DashLoadout loadout, float startDistance, Obstacle... obstacles) {
        return new DashGame(List.of(obstacles), startDistance, loadout);
    }

    private static float tickUntilTaken(DashGame g, PowerUp p) {
        float before = g.distance();
        for (int i = 0; i < 10_000 && g.powerTicks(p) == 0 && !g.over(); i++) {
            before = g.distance();
            g.tick();
        }
        assertTrue(g.powerTicks(p) > 0, p + " taken");
        return before;
    }

    private static void tickUntilPast(DashGame g, float relativeZ) {
        float target = g.distance() + relativeZ;
        for (int i = 0; i < 10_000 && g.distance() <= target && !g.over(); i++) g.tick();
    }

    private static List<Event> events(DashGame g) {
        return g.drainEvents().stream().map(GameEvent::event).toList();
    }

    @Test
    void startsInTheMiddleLaneOnTheGround() {
        DashGame g = new DashGame(1);
        assertEquals(1, g.lane());
        assertTrue(g.grounded());
        assertFalse(g.airborne());
        assertFalse(g.sliding());
        assertFalse(g.over());
        assertEquals(0f, g.y());
        assertEquals(0f, g.surface());
        assertEquals(0f, g.distance());
        assertEquals(0, g.score());
        assertTrue(g.drainEvents().isEmpty());
    }

    @Test
    void laneChangesClampAtEdges() {
        DashGame g = course(0);
        g.left();
        assertEquals(0, g.lane());
        g.left();
        assertEquals(0, g.lane());
        g.right();
        g.right();
        assertEquals(2, g.lane());
        g.right();
        assertEquals(2, g.lane());
    }

    @Test
    void theFactoriesFillInTheExtents() {
        Obstacle cart = Obstacle.of(Kind.MINECART, 2, 7f);
        assertEquals(new Obstacle(Kind.MINECART, 2, 7f, 0f, 0f, false, 0f, null), cart);
        Obstacle ramped = Obstacle.train(0, 5f, 3, true, false);
        assertEquals(3 * DashGame.CAR_LENGTH + DashGame.RAMP_LENGTH, ramped.length(), EPS);
        assertTrue(ramped.ramp());
        assertEquals(0f, ramped.roll());
        Obstacle rolling = Obstacle.train(1, 5f, 2, false, true);
        assertEquals(2 * DashGame.CAR_LENGTH, rolling.length(), EPS);
        assertEquals(DashGame.ROLL, rolling.roll());
        assertThrows(IllegalArgumentException.class, () -> Obstacle.train(1, 5f, 2, true, true), "rolling trains have no ramp");
        assertThrows(IllegalArgumentException.class, () -> Obstacle.of(Kind.TRAIN, 1, 5f));
        assertEquals(DashGame.ROOF_Y, Obstacle.diamond(1, 5f, DashGame.ROOF_Y).y());
        assertEquals(PowerUp.ALLAY, Obstacle.powerUp(1, 5f, PowerUp.ALLAY).power());
    }

    @Test
    void aJumpPeaksAtJumpPeakAndLandsAfterJumpTicks() {
        DashGame g = course(0);
        g.jump();
        assertEquals(List.of(Event.JUMP), events(g));
        for (int i = 0; i < DashGame.JUMP_TICKS / 2; i++) g.tick();
        assertEquals(DashGame.JUMP_PEAK, g.y(), EPS);
        assertFalse(g.grounded());
        for (int i = 0; i < DashGame.JUMP_TICKS / 2 - 1; i++) g.tick();
        assertFalse(g.grounded(), "still in the air the tick before landing");
        assertTrue(g.y() > 0f);
        g.tick();
        assertTrue(g.grounded(), "back down on tick " + DashGame.JUMP_TICKS);
        assertEquals(0f, g.y());
        assertEquals(List.of(Event.LAND), events(g));
        assertEquals(1.1f, DashGame.JUMP_PEAK);
        assertEquals(12, DashGame.JUMP_TICKS);
    }

    @Test
    void theDrawnHeightLeadsToTheNextTick() {
        DashGame g = course(0);
        g.jump();
        for (int i = 0; i < 3; i++) g.tick();
        float now = g.y(), half = g.heightAhead(0.5f), next = g.heightAhead(1f);
        assertEquals(now, g.heightAhead(0f), EPS);
        g.tick();
        assertEquals(g.y(), next, EPS);
        assertTrue(half > now && half < next, now + " " + half + " " + next);
    }

    @Test
    void jumpAndSlideLastTheirTicks() {
        DashGame g = course(0);
        g.jump();
        for (int i = 0; i < DashGame.JUMP_TICKS - 1; i++) g.tick();
        assertTrue(g.airborne());
        g.tick();
        assertFalse(g.airborne());
        g.slide();
        for (int i = 0; i < DashGame.SLIDE_TICKS - 1; i++) g.tick();
        assertTrue(g.sliding());
        g.tick();
        assertFalse(g.sliding());
        assertEquals(10, DashGame.SLIDE_TICKS);
    }

    @Test
    void jumpDuringSlideReplacesTheSlideAndTheReverse() {
        DashGame g = course(0);
        g.slide();
        g.tick();
        g.jump();
        assertTrue(g.airborne());
        assertFalse(g.sliding());
        g.tick();
        g.slide();
        assertTrue(g.sliding());
        assertFalse(g.airborne());
        assertEquals(0f, g.y(), "a slide drops the runner straight to the ground");
        assertEquals(List.of(Event.SLIDE, Event.JUMP, Event.SLIDE), events(g));
    }

    @Test
    void jumpWhileAirborneAndSlideWhileSlidingDoNotRestart() {
        DashGame g = course(0);
        g.jump();
        for (int i = 0; i < 6; i++) g.tick();
        g.jump();
        for (int i = 0; i < 6; i++) g.tick();
        assertFalse(g.airborne(), "no double jump: the first jump ended on time");
        g.slide();
        for (int i = 0; i < 5; i++) g.tick();
        g.slide();
        for (int i = 0; i < 5; i++) g.tick();
        assertFalse(g.sliding());
    }

    @Test
    void minecartInSameLaneEndsRun() {
        DashGame g = course(0, Obstacle.of(Kind.MINECART, 1, 5f));
        tickUntilPast(g, 5f);
        assertTrue(g.over());
        assertTrue(g.distance() < 5f - DashGame.MINECART_HALF_LENGTH + DashGame.START_SPEED,
                "the crash is at the minecart's front: " + g.distance());
        assertEquals(List.of(Event.CRASH), events(g));
        float at = g.distance();
        g.tick();
        assertEquals(at, g.distance(), "a finished run does not advance");
    }

    @Test
    void minecartInOtherLaneDoesNot() {
        DashGame g = course(0, Obstacle.of(Kind.MINECART, 0, 5f), Obstacle.of(Kind.MINECART, 2, 5f));
        tickUntilPast(g, 6f);
        assertFalse(g.over());
    }

    @Test
    void jumpClearsGapButNotMinecart() {
        DashGame gap = course(0, Obstacle.of(Kind.GAP, 1, 3f));
        gap.jump();
        assertTrue(gap.airborne());
        tickUntilPast(gap, 4f);
        assertFalse(gap.over());

        DashGame noJump = course(0, Obstacle.of(Kind.GAP, 1, 3f));
        tickUntilPast(noJump, 4f);
        assertTrue(noJump.over(), "a gap is hit unless airborne");
    }

    @Test
    void aJumpDoesNotClearAMinecart() {
        float front = 5.5f * DashGame.START_SPEED;
        DashGame g = course(0, Obstacle.of(Kind.MINECART, 1, front + DashGame.MINECART_HALF_LENGTH));
        g.jump();
        for (int i = 0; i < 5; i++) g.tick();
        assertFalse(g.over());
        g.tick();
        assertTrue(g.over(), "a minecart is " + DashGame.WALL_TOP + " tall; a jump peaks at " + DashGame.JUMP_PEAK);
        assertTrue(DashGame.JUMP_PEAK < DashGame.WALL_TOP);
    }

    @Test
    void slideClearsLowBeam() {
        DashGame slid = course(0, Obstacle.of(Kind.LOW_BEAM, 1, 3f));
        slid.slide();
        assertTrue(slid.sliding());
        tickUntilPast(slid, 4f);
        assertFalse(slid.over());

        DashGame jumped = course(0, Obstacle.of(Kind.LOW_BEAM, 1, 3f));
        jumped.jump();
        tickUntilPast(jumped, 4f);
        assertTrue(jumped.over(), "a low beam is hit unless sliding");
    }

    @Test
    void sweptCollisionCannotTunnelAtTheSpeedCap() {
        for (int i = 1; i <= 9; i++) {
            float front = i * 0.1f - 0.05f;
            DashGame g = course(6000f, Obstacle.of(Kind.MINECART, 1, front + DashGame.MINECART_HALF_LENGTH));
            assertEquals(0.9f, g.speed(), EPS);
            g.tick();
            assertTrue(g.over(), "minecart front at " + front + " skipped");

            DashGame train = course(6000f, Obstacle.train(1, front, 2, false, false));
            train.tick();
            assertTrue(train.over(), "train front at " + front + " skipped");

            DashGame rolling = course(6000f, Obstacle.train(1, front, 2, false, true));
            rolling.tick();
            assertTrue(rolling.over(), "rolling train meeting at " + front + " skipped");
        }
        DashGame far = course(6000f, Obstacle.of(Kind.LOW_BEAM, 1, 50.05f));
        tickUntilPast(far, 52f);
        assertTrue(far.over());
    }

    @Test
    void aTrainFrontWithoutARampCrashes() {
        DashGame g = course(0, Obstacle.train(1, 3f, 2, false, false));
        tickUntilPast(g, 4f);
        assertTrue(g.over());
        assertTrue(g.distance() < 3f + DashGame.START_SPEED, "at the front: " + g.distance());
        assertEquals(List.of(Event.CRASH), events(g));

        DashGame jumped = course(0, Obstacle.train(1, 2f, 2, false, false));
        jumped.jump();
        tickUntilPast(jumped, 4f);
        assertTrue(jumped.over(), "a jump does not reach the roof");
    }

    @Test
    void aRampCarriesTheRunnerOntoTheRoof() {
        DashGame g = course(0, Obstacle.train(1, 2f, 2, true, false));
        tickUntilPast(g, 4f);
        assertTrue(g.grounded());
        float onRamp = DashGame.ROOF_Y * (g.distance() - 2f) / DashGame.RAMP_LENGTH;
        assertEquals(onRamp, g.y(), EPS, "half way up the ramp");
        assertEquals(onRamp, g.surface(), EPS);
        tickUntilPast(g, 8f - g.distance());
        assertFalse(g.over());
        assertTrue(g.grounded());
        assertEquals(DashGame.ROOF_Y, g.y(), EPS);
        assertEquals(DashGame.ROOF_Y, g.surface(), EPS);
        assertTrue(events(g).isEmpty(), "no crash, no landing: it ran up");
    }

    @Test
    void theRunnerFallsAtTheEndOfTheTrain() {
        DashGame g = course(0, Obstacle.train(1, 2f, 1, true, false));
        tickUntilPast(g, 10f);
        assertFalse(g.over());
        assertFalse(g.grounded(), "off the end, in the air");
        assertEquals(0f, g.surface());
        int ticks = 1;
        while (!g.grounded() && ticks <= 10) {
            g.tick();
            ticks++;
        }
        assertTrue(g.grounded(), "down within 10 ticks of passing the end");
        assertEquals(0f, g.y());
        assertEquals(List.of(Event.LAND), events(g));
    }

    @Test
    void steppingOffARoofSidewaysFalls() {
        DashGame g = course(0, Obstacle.train(1, 2f, 3, true, false));
        tickUntilPast(g, 8f);
        assertEquals(DashGame.ROOF_Y, g.y(), EPS);
        g.left();
        assertEquals(0, g.lane());
        assertFalse(g.grounded(), "nothing under it: falling");
        assertEquals(0f, g.surface());
        for (int i = 0; i < 10 && !g.grounded(); i++) g.tick();
        assertTrue(g.grounded());
        assertEquals(0f, g.y());
        assertFalse(g.over());
    }

    @Test
    void steppingOntoANeighbouringRoofStaysUp() {
        DashGame g = course(0, Obstacle.train(1, 2f, 3, true, false), Obstacle.train(0, 5f, 3, false, false));
        tickUntilPast(g, 8f);
        g.left();
        assertEquals(0, g.lane());
        assertTrue(g.grounded());
        assertEquals(DashGame.ROOF_Y, g.y(), EPS);
        for (int i = 0; i < 5; i++) g.tick();
        assertTrue(g.grounded());
        assertEquals(DashGame.ROOF_Y, g.y(), EPS);
        assertFalse(g.over());
        assertTrue(events(g).isEmpty());
    }

    @Test
    void steppingOntoARampMidwayStandsOnIt() {
        DashGame g = course(0, Obstacle.train(0, 2f, 1, true, false));
        tickUntilPast(g, 4f);
        g.left();
        assertEquals(0, g.lane());
        assertTrue(g.grounded());
        assertEquals(DashGame.ROOF_Y * (g.distance() - 2f) / DashGame.RAMP_LENGTH, g.y(), EPS);
        tickUntilPast(g, 7f - g.distance());
        assertFalse(g.over());
        assertEquals(DashGame.ROOF_Y, g.y(), EPS, "up the rest of the ramp onto the roof");
    }

    @Test
    void steppingIntoATrainsSideStumblesAndKeepsTheLane() {
        DashGame g = course(0, Obstacle.train(0, 2f, 2, false, false));
        tickUntilPast(g, 4f);
        g.left();
        assertEquals(1, g.lane());
        assertEquals(List.of(Event.STUMBLE), events(g));
        tickUntilPast(g, 12f - g.distance());
        assertFalse(g.over());
        g.left();
        assertEquals(0, g.lane(), "past the train the lane is free");
    }

    @Test
    void aJumpDoesNotReachATrainsRoofFromTheSide() {
        DashGame g = course(0, Obstacle.train(0, 2f, 2, false, false));
        tickUntilPast(g, 4f);
        g.jump();
        g.tick();
        g.drainEvents();
        g.left();
        assertEquals(1, g.lane());
        assertEquals(List.of(Event.STUMBLE), events(g));
    }

    @Test
    void steppingIntoAMinecartsSideStumbles() {
        DashGame g = course(0, Obstacle.of(Kind.MINECART, 2, 3f));
        tickUntilPast(g, 2.5f);
        g.right();
        assertEquals(1, g.lane());
        assertEquals(List.of(Event.STUMBLE), events(g));
        tickUntilPast(g, 3.75f - g.distance());
        g.right();
        assertEquals(2, g.lane(), "behind the minecart the lane is free");
        assertFalse(g.over());
    }

    @Test
    void steppingIntoARollingTrainsSideStumbles() {
        DashGame g = course(0, Obstacle.train(0, 20f, 2, false, true));
        tickUntilPast(g, 22f);
        g.left();
        assertEquals(1, g.lane());
        assertEquals(List.of(Event.STUMBLE), events(g));
        tickUntilPast(g, 26.5f - g.distance());
        g.left();
        assertEquals(0, g.lane(), "the rolling train has already gone by");
        assertFalse(g.over());
    }

    @Test
    void aRollingTrainMeetsTheRunnerAtItsMeetingPoint() {
        float meet = 7.1f;
        DashGame g = course(0, Obstacle.train(1, meet, 1, false, true));
        assertEquals(meet + DashGame.ROLL * meet, g.visible().get(0).z(), EPS, "seen where it is now, not where it meets");
        while (!g.over()) {
            float before = g.distance();
            g.tick();
            assertEquals(before < meet && g.distance() >= meet, g.over(), "tick from " + before + " to " + g.distance());
        }
    }

    @Test
    void aRoofDiamondIsTakenOnlyOnTheRoof() {
        DashGame roof = course(0, Obstacle.train(1, 2f, 2, true, false), Obstacle.diamond(1, 10f, DashGame.ROOF_Y));
        tickUntilPast(roof, 11f);
        assertFalse(roof.over());
        assertEquals((int) Math.floor(roof.distance()) + DashGame.DIAMOND_POINTS, roof.score());
        assertEquals(List.of(Event.DIAMOND), events(roof));

        DashGame ground = course(0, Obstacle.diamond(1, 10f, DashGame.ROOF_Y));
        tickUntilPast(ground, 11f);
        assertEquals((int) Math.floor(ground.distance()), ground.score(), "out of reach from the ground");
        assertEquals(1, ground.visible().size());
    }

    @Test
    void theArrivingTrainsRampCountsAsTheRoofFromItsTopOn() {
        Obstacle t = Obstacle.train(1, 10f, 2, true, false);
        List<Obstacle> c = List.of(t);
        assertEquals(DashGame.ROOF_Y / 2, DashGame.support(c, 1, 12, t), EPS, "half way up");
        assertEquals(DashGame.ROOF_Y, DashGame.support(c, 1, 14, t), EPS, "at the car front");
        assertEquals(DashGame.ROOF_Y, DashGame.support(c, 1, Math.nextUp(14.0), t), 0.0);
        assertEquals(DashGame.ROOF_Y, DashGame.support(c, 1, 14.5, t), 0.0, "clamped at the top");
        assertEquals(DashGame.ROOF_Y, DashGame.support(c, 1, 15, null), 0.0, "the roof, for anyone not arriving");
        assertEquals(0.0, DashGame.support(c, 0, 15, null), 0.0, "other lanes");
    }

    @Test
    void aRampCarriesTheRunnerOntoTheRoofAtAnySpeedAndFront() {
        for (float start : new float[] {0f, 1000f, 2500f, 4000f, 5500f, 9000f}) {
            for (int i = 0; i < 400; i++) {
                float front = 1f + i * 0.00731f;
                DashGame g = course(start, Obstacle.train(1, front, 1, true, false));
                tickUntilPast(g, front + DashGame.RAMP_LENGTH + 1f);
                assertFalse(g.over(), "speed " + g.speed() + ", ramp at " + front);
                assertEquals(DashGame.ROOF_Y, g.y(), EPS);
            }
        }
    }

    @Test
    void aJumpCanLandPartwayUpARamp() {
        DashGame g = course(0, Obstacle.train(1, 3f, 1, true, false));
        g.jump();
        events(g);
        while (g.airborne() && !g.over()) g.tick();
        assertFalse(g.over());
        assertTrue(g.distance() > 3f && g.distance() < 7f, "on the ramp: " + g.distance());
        assertTrue(g.y() > 0f);
        assertEquals(DashGame.ROOF_Y * (g.distance() - 3f) / DashGame.RAMP_LENGTH, g.y(), EPS);
        assertEquals(g.surface(), g.y(), EPS);
        assertEquals(List.of(Event.LAND), events(g));
        tickUntilPast(g, 8f - g.distance());
        assertFalse(g.over());
        assertEquals(DashGame.ROOF_Y, g.y(), EPS, "on up the ramp to the roof");
    }

    @Test
    void aRampJumpPeaksJumpPeakAboveTheRampAtAnySpeed() {
        for (float start : new float[] {0f, 6000f}) {
            DashGame g = course(start, Obstacle.train(1, 2f, 4, true, false));
            tickUntilPast(g, 2.2f);
            assertTrue(g.grounded());
            assertTrue(g.surface() > 0f && g.surface() < DashGame.ROOF_Y, "on the ramp: " + g.surface());
            g.jump();
            float peak = 0f;
            int ticks = 0;
            while (g.airborne() && !g.over()) {
                float ahead = g.heightAhead(1f);
                g.tick();
                ticks++;
                assertEquals(g.y(), ahead, EPS, "the drawn height leads into the next tick");
                peak = Math.max(peak, g.y() - g.surface());
            }
            assertFalse(g.over());
            assertEquals(DashGame.JUMP_PEAK, peak, 1e-3f, "above the ramp or roof under it, at speed " + g.speed());
            assertEquals(DashGame.JUMP_TICKS, ticks, "at speed " + g.speed());
            assertEquals(DashGame.ROOF_Y, g.y(), EPS, "down on the roof");
        }
    }

    @Test
    void aRampJumpNeverGoesAboveRoofPlusJumpPeak() {
        for (float start : new float[] {0f, 2500f, 6000f}) {
            for (int at = 0; at < 20; at++) {
                DashGame g = course(start, Obstacle.train(1, 2f, 1, true, false));
                tickUntilPast(g, 2f + at * 0.15f);
                assertTrue(g.surface() > 0f && g.surface() < DashGame.ROOF_Y);
                g.jump();
                for (int i = 0; i < 40 && !g.over(); i++) {
                    for (float t = 0f; t <= 1f; t += 0.25f) {
                        assertTrue(g.heightAhead(t) <= DashGame.ROOF_Y + DashGame.JUMP_PEAK + EPS, "drawn " + g.heightAhead(t));
                    }
                    g.tick();
                    assertTrue(g.y() <= DashGame.ROOF_Y + DashGame.JUMP_PEAK + EPS, "speed " + g.speed() + ": " + g.y());
                    assertTrue(g.y() >= g.surface());
                }
                assertFalse(g.over());
                assertTrue(g.grounded(), "down again, off the end of the train if the arc outlasts it");
            }
        }
    }

    @Test
    void aSlideInTheAirAboveARoofDropsToTheRoof() {
        DashGame g = course(0, Obstacle.train(1, 2f, 3, true, false));
        tickUntilPast(g, 8f);
        g.jump();
        for (int i = 0; i < 4; i++) g.tick();
        assertTrue(g.y() > DashGame.ROOF_Y + 0.5f);
        events(g);
        g.slide();
        assertTrue(g.sliding());
        assertTrue(g.grounded());
        assertEquals(DashGame.ROOF_Y, g.y(), EPS, "down onto the roof, not the ground");
        assertEquals(List.of(Event.SLIDE), events(g));
        g.tick();
        assertEquals(DashGame.ROOF_Y, g.y(), EPS);
        assertFalse(g.over());
    }

    @Test
    void aPowerUpInReachIsTakenAndOneOutOfReachIsLeft() {
        DashGame taken = course(0, Obstacle.powerUp(1, 3f, PowerUp.FORTUNE));
        tickUntilPast(taken, 3.5f);
        assertFalse(taken.over());
        assertTrue(taken.visible().isEmpty(), "taken and removed");
        assertEquals((int) Math.floor(taken.distance()), taken.score(), "a power-up is not a diamond");
        assertEquals(List.of(new GameEvent(Event.POWER_START, PowerUp.FORTUNE)), taken.drainEvents());

        DashGame left = course(0, Obstacle.train(1, 2f, 2, true, false), Obstacle.powerUp(1, 10f, PowerUp.ELYTRA));
        tickUntilPast(left, 11f);
        assertFalse(left.over());
        assertEquals(DashGame.ROOF_Y, left.y(), EPS);
        assertTrue(left.visible().stream().anyMatch(o -> o.kind() == Kind.POWER_UP), "left where it was");
    }

    @Test
    void diamondAddsTenAndIsRemoved() {
        DashGame g = course(0, Obstacle.diamond(1, 3f, 0f), Obstacle.diamond(0, 3f, 0f));
        g.jump();
        tickUntilPast(g, 3.5f);
        assertFalse(g.over());
        assertEquals((int) Math.floor(g.distance()) + 10, g.score());
        assertEquals(1, g.visible().size(), "the collected diamond is gone, the other-lane one stays");
        assertEquals(0, g.visible().get(0).lane());
    }

    @Test
    void visibleIsRelativeToThePlayerAndFarthestFirst() {
        DashGame g = course(0, Obstacle.of(Kind.MINECART, 0, 10f), Obstacle.diamond(2, 30f, 0f));
        g.tick();
        List<Obstacle> v = g.visible();
        assertEquals(2, v.size());
        assertEquals(Kind.DIAMOND, v.get(0).kind());
        assertEquals(30f - DashGame.START_SPEED, v.get(0).z(), EPS);
        assertEquals(10f - DashGame.START_SPEED, v.get(1).z(), EPS);
    }

    @Test
    void aLongTrainStaysVisibleWhileItsCarsAreBeside() {
        DashGame g = course(0, Obstacle.train(0, 2f, 4, false, false));
        tickUntilPast(g, 15f);
        List<Obstacle> v = g.visible();
        assertEquals(1, v.size());
        assertTrue(v.get(0).z() < -DashGame.BEHIND_DISTANCE, "its front is far behind: " + v.get(0).z());
    }

    @Test
    void speedRisesAndCaps() {
        float start = DashGame.START_SPEED, step = DashGame.SPEED_STEP, every = DashGame.SPEED_STEP_DISTANCE;
        DashGame g = course(0);
        assertEquals(start, g.speed(), EPS);
        g.tick();
        assertEquals(start, g.distance(), EPS);
        tickUntilPast(g, every - g.distance());
        assertEquals(start + step, g.speed(), EPS);
        assertEquals(start + step * 20, course(20 * every).speed(), EPS);
        int steps = Math.round((DashGame.MAX_SPEED - start) / step);
        assertEquals(DashGame.MAX_SPEED - step, course((steps - 1) * every).speed(), EPS);
        assertEquals(DashGame.MAX_SPEED, course(steps * every).speed(), EPS);
        assertEquals(DashGame.MAX_SPEED, course(90_000f).speed(), EPS);
        DashGame capped = course(90_000f);
        capped.tick();
        assertEquals(90_000.9f, capped.distance(), 0.01f);
    }

    @Test
    void scoreIsFlooredDistance() {
        DashGame g = course(0);
        for (int i = 0; i < 10; i++) g.tick();
        float distance = 10 * DashGame.START_SPEED;
        assertTrue(distance != Math.floor(distance), "a part unit to floor: " + distance);
        assertEquals((int) Math.floor(distance), g.score());
    }

    @Test
    void pausedGameDoesNotAdvance() {
        DashGame g = course(0, Obstacle.of(Kind.MINECART, 1, 1f));
        g.pause();
        assertTrue(g.paused());
        for (int i = 0; i < 100; i++) g.tick();
        assertEquals(0f, g.distance());
        assertFalse(g.over());
        g.left();
        g.jump();
        assertEquals(1, g.lane(), "input is ignored while paused");
        assertFalse(g.airborne());
        assertTrue(g.drainEvents().isEmpty());
        g.resume();
        assertFalse(g.paused());
        g.tick();
        assertEquals(DashGame.START_SPEED, g.distance(), EPS);
    }

    @Test
    void inputIsIgnoredOnceOver() {
        DashGame g = course(0, Obstacle.of(Kind.MINECART, 1, 0.2f + DashGame.MINECART_HALF_LENGTH));
        g.tick();
        assertTrue(g.over());
        g.drainEvents();
        g.left();
        g.jump();
        g.slide();
        assertEquals(1, g.lane());
        assertFalse(g.airborne());
        assertFalse(g.sliding());
        assertTrue(g.drainEvents().isEmpty());
    }

    @Test
    void theRulesAreASoloGame() {
        SoloGame g = new DashGame(1);
        g.tick();
        assertFalse(g.over());
        assertEquals(0, g.score());
    }

    @Test
    void theFastestScoringTheRulesAllowIsWithinTheScoreRules() {
        assertTrue(DashGame.MAX_SPEED_AFTER_NETHER >= DashGame.MAX_SPEED, "the higher cap is the bound");
        float unitsASecond = DashGame.MAX_SPEED_AFTER_NETHER * 20;
        float linePerLane = DashGenerator.LINE_DIAMONDS / DashGame.MIN_ROW_GAP;
        assertTrue((DashGenerator.LINE_DIAMONDS - 1) * DashGenerator.DIAMOND_SPACING < DashGame.MIN_ROW_GAP,
                "a diamond line ends before the next row");
        for (int cars = 1; cars <= 4; cars++) {
            float roof = cars * DashGame.CAR_LENGTH / DashGenerator.DIAMOND_SPACING;
            float pitch = DashGame.RAMP_LENGTH + cars * DashGame.CAR_LENGTH + DashGame.MIN_ROW_GAP;
            assertTrue(roof / pitch < linePerLane, cars + " cars: a roof line is sparser than a diamond line");
        }
        float ground = DashGame.LANES * linePerLane;
        float trail = 1 / DashGame.TRAIL_SPACING;
        DashPowers fortune = new DashPowers(DashLoadout.FULL);
        fortune.start(PowerUp.FORTUNE, 0, false);
        float diamondsAUnit = (ground + trail) * fortune.diamondWorth();
        float perSecond = unitsASecond * (1 + DashGame.DIAMOND_POINTS * diamondsAUnit);
        assertEquals(4540f / 7, perSecond, 0.01f, "points a second at the cap, everything running");
        int figure = (int) Math.ceil(perSecond / 10) * 10;
        assertEquals(650, figure);

        assertTrue(ScoreRules.plausible(Game.DASH, figure, 1));
        assertFalse(ScoreRules.plausible(Game.DASH, figure + 1, 1));
        assertEquals(1_000_000, ScoreRules.maxScore(Game.DASH), "the highest score stays");
        assertTrue(figure * 600 <= ScoreRules.maxScore(Game.DASH), "ten minutes at the bound is under the highest score");
        for (int seconds : new int[] {1, 2, 3, 10, 60, 600, 1600, 3600, Limits.SCORE_SECONDS_MAX}) {
            int most = (int) Math.min(ScoreRules.maxScore(Game.DASH), (long) Math.floor(perSecond * seconds));
            assertTrue(ScoreRules.plausible(Game.DASH, most, seconds), most + " in " + seconds + " s");
        }
    }

    @Test
    void aGreedyFullLoadoutRunStaysInsideTheScoreRules() {
        for (long seed = 1; seed <= 20; seed++) {
            DashGame g = new DashGame(seed, DashLoadout.FULL);
            int ticks = 0;
            for (; ticks < 12_000 && !g.over(); ticks++) {
                DashSteer.steer(g);
                g.tick();
            }
            int seconds = (ticks + 19) / 20;
            assertTrue(ScoreRules.plausible(Game.DASH, g.score(), seconds),
                    "seed " + seed + ": " + g.score() + " in " + seconds + " s");
        }
    }

    @Test
    void aDiamondRowPaysForOneDiamondHoweverTheRunnerMoves() {
        DashGame g = course(0, Obstacle.diamond(0, 2f, 0f), Obstacle.diamond(1, 2f, 0f), Obstacle.diamond(2, 2f, 0f));
        for (int i = 0; i < 10; i++) {
            g.left();
            g.right();
            g.right();
            g.left();
            g.tick();
        }
        assertEquals((int) Math.floor(10 * DashGame.START_SPEED) + DashGame.DIAMOND_POINTS, g.score());
    }

    @Test
    void theShortestScoringRunIsLongEnoughForTheScoreRules() {
        DashGame g = new DashGame(1);
        int ticks = 0;
        while (g.score() == 0) {
            g.tick();
            ticks++;
        }
        assertEquals(3, ticks);
        assertTrue(ScoreRules.plausible(Game.DASH, g.score(), (ticks + 19) / 20));
    }

    private static final int CHASER_OUT_TICKS = DashGame.START_CHASE_TICKS
            + (int) Math.ceil((DashGame.CHASE_FAR - DashGame.CHASE_CLOSE) / DashGame.FALL_BACK_RATE);
    private static final float FIRST_CART = (float) Math.ceil(CHASER_OUT_TICKS * DashGame.MAX_SPEED_AFTER_NETHER) + 1f;
    private static final float SECOND_CART =
            FIRST_CART + (float) Math.ceil((DashGame.STUMBLE_WINDOW + 2) * DashGame.MAX_SPEED_AFTER_NETHER) + 1f;

    private static DashGame twoMinecartsOnTheRight() {
        return course(0, Obstacle.of(Kind.MINECART, 2, FIRST_CART), Obstacle.of(Kind.MINECART, 2, SECOND_CART));
    }

    @Test
    void theChaserStartsCloseThenFallsBack() {
        DashGame g = course(0);
        assertEquals(DashGame.CHASE_CLOSE, g.chaserGap(), EPS);
        assertEquals(DashGame.CHASE_CLOSE, g.prevChaserGap(), EPS);
        assertFalse(g.chaserClose());
        for (int i = 0; i < DashGame.START_CHASE_TICKS; i++) g.tick();
        assertEquals(DashGame.CHASE_CLOSE, g.chaserGap(), EPS, "close for the whole start time");
        g.tick();
        assertEquals(DashGame.CHASE_CLOSE + 0.25f, g.chaserGap(), EPS);
        assertEquals(DashGame.CHASE_CLOSE, g.prevChaserGap(), EPS);
        g.tick();
        assertEquals(DashGame.CHASE_CLOSE + 0.5f, g.chaserGap(), EPS);
        assertEquals(DashGame.CHASE_CLOSE + 0.25f, g.prevChaserGap(), EPS);
        for (int i = 0; i < 100; i++) g.tick();
        assertEquals(DashGame.CHASE_FAR, g.chaserGap(), EPS, "out of shot, and no farther");
        assertEquals(DashGame.CHASE_FAR, g.prevChaserGap(), EPS);
    }

    @Test
    void theChaserHoldsStillWhilePausedAndOver() {
        DashGame g = course(0, Obstacle.of(Kind.MINECART, 1, 20f));
        for (int i = 0; i < DashGame.START_CHASE_TICKS + 4; i++) g.tick();
        float gap = g.chaserGap();
        g.pause();
        g.tick();
        assertEquals(gap, g.chaserGap(), 0f);
        g.resume();
        while (!g.over()) g.tick();
        float atEnd = g.chaserGap();
        g.tick();
        assertEquals(atEnd, g.chaserGap(), 0f);
        assertEquals(atEnd, g.prevChaserGap(), 0f);
    }

    @Test
    void aStumbleBringsTheChaserClose() {
        DashGame g = twoMinecartsOnTheRight();
        tickUntilPast(g, FIRST_CART - 0.5f);
        assertEquals(DashGame.CHASE_FAR, g.chaserGap(), EPS);
        assertFalse(g.chaserClose());
        g.right();
        assertEquals(List.of(Event.STUMBLE), events(g));
        assertTrue(g.chaserClose());
        assertEquals(DashGame.CHASE_FAR, g.chaserGap(), EPS, "the gap moves with the ticks");
        g.tick();
        assertEquals(DashGame.CHASE_FAR - 0.6f, g.chaserGap(), EPS);
        assertEquals(DashGame.CHASE_FAR, g.prevChaserGap(), EPS);
        for (int i = 0; i < 20; i++) g.tick();
        assertEquals(DashGame.CHASE_CLOSE, g.chaserGap(), EPS);
        assertFalse(g.over());
        assertEquals(DashGame.End.NONE, g.end());
    }

    @Test
    void aSecondStumbleWithinTheWindowIsCaught() {
        DashGame g = twoMinecartsOnTheRight();
        tickUntilPast(g, FIRST_CART - 0.5f);
        g.right();
        g.tick();
        g.drainEvents();
        g.right();
        assertTrue(g.over());
        assertEquals(DashGame.End.CAUGHT, g.end());
        assertEquals(List.of(Event.CAUGHT), events(g), "caught instead of stumbling");
        assertEquals(1, g.lane());
    }

    @Test
    void aSecondStumbleAfterTheWindowIsNot() {
        DashGame g = twoMinecartsOnTheRight();
        tickUntilPast(g, FIRST_CART - 0.5f);
        g.right();
        for (int i = 0; i < DashGame.STUMBLE_WINDOW; i++) g.tick();
        assertTrue(g.chaserClose(), "open through the next STUMBLE_WINDOW ticks");
        g.tick();
        assertFalse(g.chaserClose());
        g.tick();
        assertTrue(g.chaserGap() > DashGame.CHASE_CLOSE, "falling back");
        g.drainEvents();
        tickUntilPast(g, SECOND_CART - 0.5f - g.distance());
        g.right();
        assertEquals(List.of(Event.STUMBLE), events(g));
        assertFalse(g.over());
        assertEquals(DashGame.End.NONE, g.end());
        assertTrue(g.chaserClose(), "a new window");
    }

    @Test
    void aCrashEndsTheRunAsACrash() {
        DashGame g = course(0, Obstacle.of(Kind.MINECART, 1, 10f));
        assertEquals(DashGame.End.NONE, g.end());
        while (!g.over()) g.tick();
        assertEquals(DashGame.End.CRASH, g.end());
        assertEquals(List.of(Event.CRASH), events(g));
    }

    @Test
    void aLaneChangeDuringARampJumpLeadsIntoTheNextTickAndLandsClean() {
        for (float start : new float[] {0f, 6000f}) {
            DashGame g = course(start, Obstacle.train(1, 2f, 2, true, false));
            tickUntilPast(g, 3f);
            assertTrue(g.surface() > 0f && g.surface() < DashGame.ROOF_Y, "on the ramp");
            g.jump();
            for (int i = 0; i < 3; i++) g.tick();
            events(g);
            float before = g.y();
            g.left();
            assertEquals(0, g.lane());
            assertEquals(before, g.y(), EPS, "the lane change itself does not move the runner up or down");
            assertEquals(g.y(), g.heightAhead(0f), EPS);
            while (g.airborne() && !g.over()) {
                for (float t = 0f; t <= 1f; t += 0.25f) {
                    assertTrue(g.heightAhead(t) <= DashGame.ROOF_Y + DashGame.JUMP_PEAK + EPS, "drawn " + g.heightAhead(t));
                }
                float ahead = g.heightAhead(1f);
                g.tick();
                assertEquals(g.y(), ahead, EPS, "speed " + g.speed() + ": the drawn height leads into the next tick");
                assertTrue(g.y() <= DashGame.ROOF_Y + DashGame.JUMP_PEAK + EPS);
            }
            assertFalse(g.over());
            assertTrue(g.grounded());
            assertEquals(0f, g.y());
            assertEquals(List.of(Event.LAND), events(g));
        }
    }

    @Test
    void aLaneChangeDuringARampJumpOntoAStandingTrainLandsOnItsRoof() {
        for (float start : new float[] {0f, 6000f}) {
            DashGame g = course(start, Obstacle.train(1, 2f, 2, true, false), Obstacle.train(0, 2f, 4, false, false));
            tickUntilPast(g, 3f);
            g.jump();
            while (g.y() < DashGame.ROOF_Y + 0.1f && g.airborne()) g.tick();
            assertTrue(g.airborne(), "above the roofs before coming down");
            events(g);
            g.left();
            assertEquals(0, g.lane());
            while (g.airborne() && !g.over()) {
                float ahead = g.heightAhead(1f);
                g.tick();
                assertEquals(g.y(), ahead, EPS, "speed " + g.speed());
                assertTrue(g.y() <= DashGame.ROOF_Y + DashGame.JUMP_PEAK + EPS);
            }
            assertFalse(g.over());
            assertEquals(DashGame.ROOF_Y, g.y(), EPS, "down on the standing train's roof");
            assertEquals(DashGame.ROOF_Y, g.surface(), EPS);
            assertEquals(List.of(Event.LAND), events(g));
        }
    }

    @Test
    void elytraFliesOverEverythingAndLandsInASafeLane() {
        DashGame probe = course(0, Obstacle.powerUp(1, 3f, PowerUp.ELYTRA));
        tickUntilTaken(probe, PowerUp.ELYTRA);
        while (probe.flight() > 0f) probe.tick();
        float land = probe.distance();
        assertEquals(1, probe.lane(), "nothing in the way: down in its own lane");

        List<Obstacle> c = new ArrayList<>(List.of(Obstacle.powerUp(1, 3f, PowerUp.ELYTRA),
                Obstacle.of(Kind.MINECART, 1, 8f), Obstacle.of(Kind.LOW_BEAM, 1, 14f), Obstacle.of(Kind.GAP, 1, 18f),
                Obstacle.of(Kind.MINECART, 0, 22f), Obstacle.train(1, 24f, 3, false, false),
                Obstacle.train(2, 40f, 2, false, true), Obstacle.of(Kind.MINECART, 1, 50f),
                Obstacle.of(Kind.MINECART, 0, land), Obstacle.of(Kind.MINECART, 1, land),
                Obstacle.of(Kind.MINECART, 2, land + 10f)));
        DashGame g = new DashGame(c, 0f, DashLoadout.STARTER);
        tickUntilTaken(g, PowerUp.ELYTRA);
        assertEquals(List.of(new GameEvent(Event.POWER_START, PowerUp.ELYTRA)), g.drainEvents());
        assertEquals(DashLoadout.STARTER.duration(PowerUp.ELYTRA), g.powerTicks(PowerUp.ELYTRA));
        float highest = 0f, lastFlight = 0f;
        boolean rose = true, cruised = false;
        List<Event> seen = new ArrayList<>();
        while (g.flight() > 0f && !g.over()) {
            if (Math.abs(g.distance() - 22f) < 0.2f) {
                g.left();
                assertEquals(0, g.lane());
                g.right();
                assertEquals(1, g.lane());
            }
            float y = g.y();
            g.jump();
            g.slide();
            assertEquals(y, g.y(), "no jumping or sliding in flight");
            assertFalse(g.sliding());
            float ahead = g.heightAhead(1f);
            g.tick();
            if (g.flight() > 0f) assertEquals(g.y(), ahead, EPS, "the drawn height leads into the next tick");
            highest = Math.max(highest, g.y());
            float f = g.flight();
            if (rose && f < lastFlight) rose = false;
            if (f == 1f) cruised = true;
            assertTrue(rose || f <= lastFlight, "rising, then flying, then gliding down: " + lastFlight + " then " + f);
            lastFlight = f;
            g.drainEvents().forEach(e -> seen.add(e.event()));
        }
        assertFalse(g.over(), "immune in flight: " + seen);
        assertTrue(cruised);
        assertEquals(DashGame.FLIGHT_Y, highest, EPS);
        assertFalse(seen.contains(Event.STUMBLE) || seen.contains(Event.CRASH) || seen.contains(Event.JUMP), seen.toString());
        assertTrue(seen.containsAll(List.of(Event.LAND, Event.POWER_END)), seen.toString());
        assertEquals(land, g.distance(), EPS, "the flight lasts its duration whatever is below");
        assertEquals(2, g.lane(), "the nearest lane with no minecart or train at the landing point");
        assertTrue(g.grounded());
        assertEquals(0f, g.y());
        assertEquals(0, g.powerTicks(PowerUp.ELYTRA));
        assertEquals(DashGame.LANDING_GRACE, g.protectedTicks());
        assertTrue(g.isProtected());

        for (int i = 0; i < DashGame.LANDING_GRACE; i++) g.tick();
        assertTrue(g.distance() > land + 10f, "past the lane 2 minecart");
        assertFalse(g.over(), "the landing grace passes through it");
        assertEquals(0, g.protectedTicks());
        assertFalse(g.isProtected());
        assertFalse(events(g).contains(Event.CRASH));
    }

    @Test
    void elytraLaysASkyTrailInItsLane() {
        DashGame g = course(0, Obstacle.powerUp(1, 3f, PowerUp.ELYTRA));
        tickUntilTaken(g, PowerUp.ELYTRA);
        float takeoff = g.distance();
        TreeSet<Float> trail = new TreeSet<>();
        float glideStart = Float.NaN;
        while (g.flight() > 0f) {
            for (Obstacle o : g.visible()) {
                assertEquals(Kind.DIAMOND, o.kind());
                assertEquals(DashGame.FLIGHT_Y, o.y(), "at flight height");
                assertEquals(1, o.lane(), "in the takeoff lane");
                trail.add(Math.round((g.distance() + o.z()) * 1000f) / 1000f);
            }
            if (g.flight() == 1f) glideStart = g.distance();
            g.tick();
        }
        assertFalse(trail.isEmpty());
        assertEquals(takeoff + 10f, trail.first(), 1e-3f, "from 10 units ahead");
        float prev = Float.NaN;
        for (float z : trail) {
            if (!Float.isNaN(prev)) assertEquals(DashGame.TRAIL_SPACING, z - prev, 1e-3f);
            prev = z;
        }
        assertTrue(trail.last() <= glideStart + 1e-3f && trail.last() > glideStart - DashGame.TRAIL_SPACING,
                "to where the glide starts, " + glideStart + ": " + trail.last());
        assertEquals(trail.size(), g.diamonds(), "all taken in flight");
        assertTrue(g.visible().isEmpty());
    }

    @Test
    void leapingLandsOnARoofFromTheGround() {
        float jumpAt = 12f - 6 * DashGame.START_SPEED;
        DashGame plain = course(0, Obstacle.train(1, 12f, 2, false, false));
        tickUntilPast(plain, jumpAt);
        plain.jump();
        tickUntilPast(plain, 4f);
        assertTrue(plain.over());

        DashGame g = course(0, Obstacle.powerUp(1, 2f, PowerUp.LEAPING), Obstacle.train(1, 12f, 2, false, false));
        tickUntilTaken(g, PowerUp.LEAPING);
        tickUntilPast(g, jumpAt - g.distance());
        g.jump();
        float peak = 0f;
        while (g.airborne() && !g.over()) {
            g.tick();
            peak = Math.max(peak, g.y());
        }
        assertFalse(g.over());
        assertEquals(DashGame.LEAP_PEAK, peak, 0.01f, "a leap peaks at LEAP_PEAK");
        assertTrue(g.grounded());
        assertEquals(DashGame.ROOF_Y, g.y(), EPS, "on the roof");
        assertEquals(DashGame.ROOF_Y, g.surface(), EPS);
    }

    @Test
    void leapingClearsAMinecart() {
        DashGame plain = course(0, Obstacle.of(Kind.MINECART, 1, 12f));
        tickUntilPast(plain, 9.25f);
        plain.jump();
        tickUntilPast(plain, 4f);
        assertTrue(plain.over());

        DashGame g = course(0, Obstacle.powerUp(1, 2f, PowerUp.LEAPING), Obstacle.of(Kind.MINECART, 1, 12f));
        tickUntilTaken(g, PowerUp.LEAPING);
        tickUntilPast(g, 9.25f - g.distance());
        g.jump();
        while (g.airborne() && !g.over()) g.tick();
        assertFalse(g.over());
        assertTrue(g.distance() > 12.75f, "down past the minecart");
        assertEquals(0f, g.y());
    }

    @Test
    void allayTakesDiamondsInEveryLane() {
        Obstacle[] diamonds = {Obstacle.diamond(0, 6f, 0f), Obstacle.diamond(1, 6f, 0f), Obstacle.diamond(2, 7f, 0f),
                Obstacle.diamond(0, 9f, DashGame.ROOF_Y), Obstacle.diamond(1, 9.5f, DashGame.ROOF_Y),
                Obstacle.diamond(2, 10f, DashGame.FLIGHT_Y), Obstacle.diamond(1, 11f, DashGame.FLIGHT_Y)};
        DashGame without = course(0, diamonds);
        tickUntilPast(without, 12f);
        assertEquals(1, without.diamonds(), "on its own the runner takes only its lane's ground diamond");

        List<Obstacle> c = new ArrayList<>(List.of(diamonds));
        c.add(Obstacle.powerUp(1, 2f, PowerUp.ALLAY));
        DashGame g = new DashGame(c, 0f, DashLoadout.STARTER);
        tickUntilTaken(g, PowerUp.ALLAY);
        g.drainEvents();
        tickUntilPast(g, 12f - g.distance());
        assertFalse(g.over());
        assertEquals(5, g.diamonds(), "every lane, any height, but not the sky trail's height");
        assertEquals(List.of(Event.DIAMOND, Event.DIAMOND, Event.DIAMOND, Event.DIAMOND, Event.DIAMOND), events(g));
        assertEquals((int) Math.floor(g.distance()) + 5 * DashGame.DIAMOND_POINTS, g.score());
        assertEquals(2, g.visible().stream().filter(o -> o.y() == DashGame.FLIGHT_Y).count());
    }

    @Test
    void fortuneCountsDiamondsTwice() {
        DashGame g = course(0, Obstacle.powerUp(1, 2f, PowerUp.FORTUNE),
                Obstacle.diamond(1, 5f, 0f), Obstacle.diamond(1, 7f, 0f), Obstacle.diamond(1, 9f, 0f));
        tickUntilTaken(g, PowerUp.FORTUNE);
        assertEquals(List.of(new GameEvent(Event.POWER_START, PowerUp.FORTUNE)), g.drainEvents());
        tickUntilPast(g, 10f - g.distance());
        assertEquals(6, g.diamonds());
        assertEquals((int) Math.floor(g.distance()) + 6 * DashGame.DIAMOND_POINTS, g.score());
        assertEquals(List.of(Event.DIAMOND, Event.DIAMOND, Event.DIAMOND), events(g), "an event a diamond taken");
    }

    @Test
    void takingTheSameKindRestartsIt() {
        int duration = DashLoadout.STARTER.duration(PowerUp.LEAPING);
        DashGame g = course(0, Obstacle.powerUp(1, 2f, PowerUp.LEAPING), Obstacle.powerUp(1, 20f, PowerUp.LEAPING));
        assertEquals(0, g.powerTicks(PowerUp.LEAPING));
        tickUntilTaken(g, PowerUp.LEAPING);
        assertEquals(duration, g.powerTicks(PowerUp.LEAPING));
        g.tick();
        assertEquals(duration - 1, g.powerTicks(PowerUp.LEAPING), "counts down a tick at a time");
        while (g.powerTicks(PowerUp.LEAPING) < duration) g.tick();
        assertTrue(g.distance() > 20f && g.distance() < 21f, "restarted by the second: " + g.distance());
        List<GameEvent> started = g.drainEvents();
        assertEquals(List.of(new GameEvent(Event.POWER_START, PowerUp.LEAPING), new GameEvent(Event.POWER_START, PowerUp.LEAPING)),
                started);
        for (int i = 0; i < duration - 1; i++) g.tick();
        assertEquals(1, g.powerTicks(PowerUp.LEAPING));
        assertTrue(g.drainEvents().isEmpty(), "no end yet");
        g.tick();
        assertEquals(0, g.powerTicks(PowerUp.LEAPING));
        assertEquals(List.of(new GameEvent(Event.POWER_END, PowerUp.LEAPING)), g.drainEvents());
        for (int i = 0; i < 20; i++) g.tick();
        assertTrue(g.drainEvents().isEmpty(), "it ends once");
    }

    @Test
    void differentKindsRunTogether() {
        DashGame g = course(DashLoadout.STARTER, 0, Obstacle.powerUp(1, 2f, PowerUp.LEAPING),
                Obstacle.powerUp(1, 4f, PowerUp.ALLAY), Obstacle.powerUp(1, 6f, PowerUp.FORTUNE),
                Obstacle.diamond(0, 12f, 0f), Obstacle.diamond(2, 14f, 0f));
        tickUntilTaken(g, PowerUp.FORTUNE);
        assertTrue(g.powerTicks(PowerUp.LEAPING) > 0 && g.powerTicks(PowerUp.ALLAY) > 0, "all three at once");
        assertTrue(g.powerTicks(PowerUp.LEAPING) < g.powerTicks(PowerUp.ALLAY));
        assertTrue(g.powerTicks(PowerUp.ALLAY) < g.powerTicks(PowerUp.FORTUNE));
        tickUntilPast(g, 15f - g.distance());
        assertEquals(4, g.diamonds(), "the allay takes both side diamonds and fortune doubles them");
        g.jump();
        float peak = 0f;
        while (g.airborne()) {
            g.tick();
            peak = Math.max(peak, g.y());
        }
        assertEquals(DashGame.LEAP_PEAK, peak, 0.01f);
        List<PowerUp> ended = new ArrayList<>();
        for (int i = 0; i < 300; i++) {
            g.tick();
            for (GameEvent e : g.drainEvents()) {
                if (e.event() == Event.POWER_END) {
                    ended.add(e.power());
                    assertEquals(0, g.powerTicks(e.power()));
                }
            }
            if (ended.size() == 1) assertTrue(g.powerTicks(PowerUp.ALLAY) > 0 && g.powerTicks(PowerUp.FORTUNE) > 0);
        }
        assertEquals(List.of(PowerUp.LEAPING, PowerUp.ALLAY, PowerUp.FORTUNE), ended, "each runs out on its own");
    }

    @Test
    void theSameSeedGivesTheSameCourseWhateverPowerUpsAreTaken() {
        for (long seed = 0; seed < 5; seed++) {
            DashGame flown = new DashGame(seed, DashLoadout.FULL), walked = new DashGame(seed);
            flown.startPower(PowerUp.ELYTRA);
            assertTrue(flown.powerTicks(PowerUp.ELYTRA) > 0);
            DashSteer.steer(flown);
            DashSteer.steer(walked);
            flown.tick();
            walked.tick();
            assertTrue(flown.flight() > 0f, "taking off");
            List<Obstacle> rows = new ArrayList<>();
            DashGenerator gen = new DashGenerator(seed);
            boolean sawTrail = false;
            for (int tick = 0; tick < 3_000; tick++) {
                DashSteer.steer(flown);
                DashSteer.steer(walked);
                flown.tick();
                walked.tick();
                assertFalse(flown.over() || walked.over(), "seed " + seed + ", tick " + tick);
                assertEquals(walked.distance(), flown.distance());
                while (gen.peekZ() <= flown.distance() + DashGame.VIEW_DISTANCE) rows.addAll(gen.next().obstacles());
                assertEquals(solids(walked), solids(flown), "seed " + seed + ", tick " + tick + ": the same solids");
                for (DashGame g : List.of(flown, walked)) {
                    for (Obstacle o : g.visible()) {
                        if (o.kind() != Kind.DIAMOND && o.kind() != Kind.POWER_UP) continue;
                        if (o.y() == DashGame.FLIGHT_Y) {
                            sawTrail |= g == flown;
                            continue;
                        }
                        float z = g.distance() + o.z();
                        assertTrue(rows.stream().anyMatch(r -> r.kind() == o.kind() && r.lane() == o.lane()
                                && r.y() == o.y() && r.power() == o.power() && Math.abs(r.z() - z) < 1e-3f),
                                "seed " + seed + ": a pickup from the generator's rows: " + o);
                    }
                }
            }
            assertTrue(sawTrail);
        }
    }

    private static List<Obstacle> solids(DashGame g) {
        return g.visible().stream().filter(o -> o.kind() != Kind.DIAMOND && o.kind() != Kind.POWER_UP).toList();
    }

    @Test
    void protectedPassesThroughAMinecartAndABeam() {
        DashGame g = course(0, Obstacle.of(Kind.MINECART, 1, 5f), Obstacle.of(Kind.LOW_BEAM, 1, 10f),
                Obstacle.of(Kind.MINECART, 1, 40f));
        g.protect(60);
        assertTrue(g.isProtected());
        assertEquals(60, g.protectedTicks());
        tickUntilPast(g, 12f);
        assertFalse(g.over());
        assertTrue(g.grounded());
        assertEquals(0f, g.y());
        assertTrue(events(g).isEmpty(), "no crash and no event");
        assertTrue(g.protectedTicks() < 60, "it counts down");
        tickUntilPast(g, 41f - g.distance());
        assertFalse(g.isProtected());
        assertTrue(g.over(), "unprotected again, a minecart crashes");
    }

    @Test
    void protectedCrossesAGap() {
        DashGame g = course(0, Obstacle.of(Kind.GAP, 1, 5f));
        g.protect(60);
        tickUntilPast(g, 8f);
        assertFalse(g.over());
        assertTrue(g.grounded(), "as if bridged");
        assertEquals(0f, g.y());
        assertTrue(events(g).isEmpty());
    }

    @Test
    void protectedRisesOntoATrainWithoutSnapping() {
        float leap = (float) Math.sqrt(2 * DashGame.GRAVITY * DashGame.LEAP_PEAK);
        float step = DashGame.ROOF_Y - DashGame.STEP_UP;
        for (float start : new float[] {0f, 6000f}) {
            for (int cars : new int[] {1, 2, 4}) {
                String at = "speed " + (start == 0f ? DashGame.START_SPEED : DashGame.MAX_SPEED) + ", " + cars + " cars";
                float front = start + 5f, back = front + cars * DashGame.CAR_LENGTH;
                DashGame g = course(start, Obstacle.train(1, 5f, cars, false, false));
                g.protect(200);
                float before = g.y();
                boolean leaping = false;
                List<Event> seen = new ArrayList<>();
                float end = cars == 4 ? back - 2f : back + 15f;
                while (g.distance() < end && !g.over()) {
                    for (float t = 0f; t <= 1f; t += 0.25f) {
                        float d = g.distance() + g.speed() * t;
                        if (d > front && d <= back) {
                            assertTrue(g.heightAhead(t) >= step - EPS, at + ": inside the car's span at " + d
                                    + ", drawn at " + g.heightAhead(t));
                        }
                    }
                    float ahead = g.heightAhead(1f);
                    g.tick();
                    assertTrue(Math.abs(g.y() - before) <= leap + EPS, at + ": " + before + " to " + g.y());
                    if (leaping) assertEquals(g.y(), ahead, EPS, at + ": the drawn height leads into the next tick");
                    before = g.y();
                    g.drainEvents().forEach(e -> seen.add(e.event()));
                    leaping = seen.contains(Event.JUMP);
                    if (g.distance() > front && g.distance() <= back) {
                        assertTrue(g.y() >= step - EPS, at + ": inside the car's span at " + g.distance() + ", y " + g.y());
                    }
                }
                assertFalse(g.over(), at);
                List<Event> landings = cars == 2 && start == 0f ? List.of(Event.JUMP, Event.LAND, Event.LAND)
                        : List.of(Event.JUMP, Event.LAND);
                assertEquals(landings, seen, at);
                assertTrue(g.grounded(), at);
                assertEquals(cars == 4 ? DashGame.ROOF_Y : 0f, g.y(), EPS, at + ": on the roof, or past a short train");
            }
        }
    }

    @Test
    void aProtectedJumpTooLowForATrainLeapsAgainBeforeIt() {
        float step = DashGame.ROOF_Y - DashGame.STEP_UP;
        for (float[] at : new float[][] {{0f, 3.2f}, {6000f, 4.6f}}) {
            float start = at[0], front = start + at[1], back = front + 4 * DashGame.CAR_LENGTH;
            DashGame g = course(start, Obstacle.train(1, at[1], 4, false, false));
            g.protect(200);
            g.jump();
            List<Event> seen = new ArrayList<>();
            while (g.distance() < back - 2f && !g.over()) {
                for (float t = 0f; t <= 1f; t += 0.25f) {
                    float d = g.distance() + g.speed() * t;
                    if (d > front && d <= back) {
                        assertTrue(g.heightAhead(t) >= step - EPS, "speed " + g.speed() + ": inside the car's span at "
                                + d + ", drawn at " + g.heightAhead(t));
                    }
                }
                g.tick();
                g.drainEvents().forEach(e -> seen.add(e.event()));
            }
            assertFalse(g.over());
            assertEquals(List.of(Event.JUMP, Event.JUMP, Event.LAND), seen, "speed " + g.speed());
            assertEquals(DashGame.ROOF_Y, g.y(), EPS);
        }
    }

    private static float landingOf(float start) {
        DashGame probe = course(start, Obstacle.powerUp(1, 3f, PowerUp.ELYTRA));
        tickUntilTaken(probe, PowerUp.ELYTRA);
        while (probe.powerTicks(PowerUp.ELYTRA) > 0) probe.tick();
        assertEquals(1, probe.lane());
        return probe.distance() - start;
    }

    private static void glideDown(DashGame g, List<Obstacle> carts, float start) {
        tickUntilTaken(g, PowerUp.ELYTRA);
        float last = Float.MAX_VALUE;
        while (g.powerTicks(PowerUp.ELYTRA) > 0 && !g.over()) {
            for (float t = 0f; t <= 1f; t += 0.25f) {
                float d = g.distance() + g.speed() * t;
                for (Obstacle o : carts) {
                    float z = start + o.z();
                    if (o.lane() == g.lane() && Math.abs(d - z) <= DashGame.MINECART_HALF_LENGTH) {
                        assertTrue(g.heightAhead(t) >= DashGame.WALL_TOP, "through a minecart at " + d + ", height "
                                + g.heightAhead(t));
                    }
                }
            }
            boolean gliding = g.powerTicks(PowerUp.ELYTRA) <= DashGame.GLIDE_TICKS;
            g.tick();
            if (gliding) {
                assertTrue(g.y() <= last + EPS, "the glide only comes down: " + last + " then " + g.y());
                last = g.y();
            }
        }
        assertFalse(g.over());
    }

    @Test
    void theLandingWindowCoversTheWholeLowGlide() {
        for (float start : new float[] {3000f, 6000f}) {
            float land = landingOf(start);
            Obstacle cart = Obstacle.of(Kind.MINECART, 1, land - 4f);
            DashGame g = course(start, Obstacle.powerUp(1, 3f, PowerUp.ELYTRA), cart);
            glideDown(g, List.of(cart), start);
            assertEquals(0, g.lane(), "speed " + g.speed() + ": the next lane, clear of the low glide");

            DashGame t = course(start, Obstacle.powerUp(1, 3f, PowerUp.ELYTRA),
                    Obstacle.train(1, land - 3f - 2 * DashGame.CAR_LENGTH, 2, false, false));
            glideDown(t, List.of(), start);
            assertEquals(0, t.lane(), "speed " + t.speed());
            assertEquals(0f, t.y());
        }
    }

    private static boolean glidesBelowBeamTop(float start, float z) {
        DashGame probe = course(start, Obstacle.powerUp(1, 3f, PowerUp.ELYTRA));
        tickUntilTaken(probe, PowerUp.ELYTRA);
        while (probe.powerTicks(PowerUp.ELYTRA) > 0) {
            for (float t = 0f; t <= 1f; t += 0.125f) {
                float d = probe.distance() + probe.speed() * t;
                if (Math.abs(d - z) <= 0.15f && probe.heightAhead(t) < DashGame.BEAM_TOP) return true;
            }
            probe.tick();
        }
        return false;
    }

    @Test
    void theGlideNeverComesDownThroughALowBeam() {
        for (float start : new float[] {0f, 3000f, 6000f}) {
            float land = landingOf(start);
            for (float before : new float[] {-6f, -3f, -1f, 0f, 2f, 6f}) {
                Obstacle beam = Obstacle.of(Kind.LOW_BEAM, 1, land + before);
                DashGame g = course(start, Obstacle.powerUp(1, 3f, PowerUp.ELYTRA), beam);
                String at = "speed " + course(start).speed() + ", beam " + before + " from the landing";
                tickUntilTaken(g, PowerUp.ELYTRA);
                while (g.powerTicks(PowerUp.ELYTRA) > 0 && !g.over()) {
                    for (float t = 0f; t <= 1f; t += 0.125f) {
                        float d = g.distance() + g.speed() * t;
                        if (g.lane() == 1 && Math.abs(d - (start + beam.z())) <= 0.15f) {
                            assertTrue(g.heightAhead(t) >= DashGame.BEAM_TOP, at + ": through the beam at height "
                                    + g.heightAhead(t));
                        }
                    }
                    g.tick();
                }
                assertFalse(g.over(), at);
                boolean inTheWay = glidesBelowBeamTop(start, start + beam.z())
                        || before > 0f && before <= DashGame.LANDING_AHEAD;
                assertEquals(inTheWay ? 0 : 1, g.lane(), at + (inTheWay ? ": the next lane, clear of the beam"
                        : ": over the beam, in its own lane"));
            }
        }
        float at = 100f, high = at - 9f, low = at - 5f;
        Obstacle beam0 = Obstacle.of(Kind.LOW_BEAM, 0, at - 7f), cart1 = Obstacle.of(Kind.MINECART, 1, at);
        Obstacle roof = Obstacle.train(2, at - 10f, 5, false, false);
        assertFalse(DashPowers.landingClear(List.of(beam0), 0, high, low, at, false), "a beam in the high glide");
        assertFalse(DashPowers.landingClear(List.of(beam0), 0, high, low, at, true));
        assertTrue(DashPowers.landingClear(List.of(Obstacle.of(Kind.LOW_BEAM, 0, high - 0.5f)), 0, high, low, at, false),
                "a beam before the glide comes below its top is flown over");
        assertTrue(DashPowers.landingClear(List.of(Obstacle.of(Kind.LOW_BEAM, 0, at + DashGame.LANDING_AHEAD + 0.5f)),
                0, high, low, at, false), "and one after the window is passed protected");
        assertEquals(2, DashPowers.landingLane(List.of(beam0, cart1, roof), 1, high, low, at), "onto the roof");
    }

    @Test
    void theLandingFallsBackToARideableLaneThenToItsOwn() {
        float at = 100f, low = at - 5f;
        Obstacle cart0 = Obstacle.of(Kind.MINECART, 0, at), cart1 = Obstacle.of(Kind.MINECART, 1, at);
        Obstacle roof = Obstacle.train(2, at - 10f, 5, false, false);
        assertEquals(2, DashPowers.landingLane(List.of(cart0, cart1, roof), 1, low, low, at));
        Obstacle ramp = Obstacle.train(2, at + 3f, 2, true, false);
        assertEquals(2, DashPowers.landingLane(List.of(cart0, cart1, ramp), 1, low, low, at));
        Obstacle headOn = Obstacle.train(2, at + 3f, 2, false, false);
        assertEquals(1, DashPowers.landingLane(List.of(cart0, cart1, headOn), 1, low, low, at));
        Obstacle behind = Obstacle.train(2, at - 3f - 2 * DashGame.CAR_LENGTH, 2, false, false);
        assertEquals(1, DashPowers.landingLane(List.of(cart0, cart1, behind), 1, low, low, at));
        assertEquals(0, DashPowers.landingLane(List.of(cart1, roof), 1, low, low, at));
    }

    @Test
    void withNowhereToLandTheGlideComesDownInItsOwnLaneProtected() {
        float land = landingOf(0f);
        DashGame g = course(0, Obstacle.powerUp(1, 3f, PowerUp.ELYTRA), Obstacle.of(Kind.MINECART, 0, land + 1f),
                Obstacle.of(Kind.MINECART, 1, land + 1f), Obstacle.of(Kind.MINECART, 2, land + 1f));
        tickUntilTaken(g, PowerUp.ELYTRA);
        while (g.powerTicks(PowerUp.ELYTRA) > 0) g.tick();
        assertEquals(1, g.lane());
        assertEquals(DashGame.LANDING_GRACE, g.protectedTicks());
        g.drainEvents();
        tickUntilPast(g, 3f);
        assertFalse(g.over(), "the landing grace passes through");
        assertFalse(events(g).contains(Event.CRASH));
    }

    @Test
    void inTheGlideALaneChangeGoesOnlyWhereTheLandingIsClear() {
        float land = landingOf(0f);
        DashGame g = course(0, Obstacle.powerUp(1, 3f, PowerUp.ELYTRA), Obstacle.of(Kind.MINECART, 0, land + 2f));
        tickUntilTaken(g, PowerUp.ELYTRA);
        while (g.powerTicks(PowerUp.ELYTRA) > DashGame.GLIDE_TICKS) {
            g.left();
            g.right();
            g.tick();
        }
        assertEquals(1, g.lane());
        g.left();
        assertEquals(1, g.lane(), "refused: a minecart where lane 0 lands");
        g.right();
        assertEquals(2, g.lane(), "lane 2 lands clear");
        while (g.powerTicks(PowerUp.ELYTRA) > 0) g.tick();
        assertEquals(2, g.lane());
        assertTrue(g.drainEvents().stream().noneMatch(e -> e.event() == Event.STUMBLE));
    }

    @Test
    void risingBelowTheRoofASideStepIntoATrainOrAMinecartIsRefused() {
        DashGame g = course(0, Obstacle.train(0, -2f, 6, false, false), Obstacle.of(Kind.MINECART, 2, 1f));
        g.startPower(PowerUp.ELYTRA);
        g.tick();
        g.drainEvents();
        assertTrue(g.y() > 0f && g.y() < DashGame.WALL_TOP, "rising: " + g.y());
        float y = g.y();
        g.left();
        assertEquals(1, g.lane(), "refused: beside the train's cars");
        g.right();
        assertEquals(1, g.lane(), "refused: beside the minecart");
        assertEquals(y, g.y(), "not propped up");
        assertTrue(g.drainEvents().isEmpty(), "quietly");
        while (g.y() < DashGame.ROOF_Y) g.tick();
        y = g.y();
        g.left();
        assertEquals(0, g.lane(), "above the roof the lane is free");
        assertEquals(y, g.y(), EPS);
    }

    @Test
    void protectedSideStepIntoATrainIsRefusedWithoutAStumble() {
        DashGame g = course(0, Obstacle.train(0, 2f, 2, false, false), Obstacle.of(Kind.MINECART, 2, 6f));
        DashGame twin = course(0, Obstacle.train(0, 2f, 2, false, false), Obstacle.of(Kind.MINECART, 2, 6f));
        g.protect(200);
        tickUntilPast(g, 6f);
        tickUntilPast(twin, 6f);
        g.left();
        assertEquals(1, g.lane(), "refused: beside a train's cars");
        g.right();
        assertEquals(1, g.lane(), "refused: beside a minecart");
        assertTrue(g.drainEvents().isEmpty(), "no stumble");
        assertFalse(g.chaserClose(), "no stumble window");
        for (int i = 0; i < 10; i++) {
            g.tick();
            twin.tick();
        }
        assertEquals(twin.chaserGap(), g.chaserGap(), "the chaser does not move in");
        tickUntilPast(g, 10.5f - g.distance());
        g.left();
        assertEquals(0, g.lane(), "past the train the lane is free");
        assertFalse(g.over());
    }

    private static DashLoadout with(int saddles, int totems, Mount mount) {
        return new DashLoadout(null, saddles, totems, mount, Chaser.ZOMBIE);
    }

    private static float jumpPeak(DashGame g) {
        g.jump();
        float peak = 0f;
        while (g.airborne() && !g.over()) {
            g.tick();
            peak = Math.max(peak, g.y());
        }
        return peak;
    }

    @Test
    void aSaddleStartsARideAndUsesOneSaddle() {
        DashGame g = course(with(2, 0, Mount.PIG), 0);
        assertEquals(2, g.saddlesLeft());
        assertFalse(g.riding());
        assertEquals(0, g.rideTicks());
        assertTrue(g.useSaddle());
        assertTrue(g.riding());
        assertEquals(DashGame.MOUNT_TICKS, g.rideTicks());
        assertEquals(1, g.saddlesLeft());
        assertEquals(List.of(Event.MOUNT), events(g));
        assertFalse(g.useSaddle(), "not while riding");
        assertEquals(1, g.saddlesLeft());
        g.tick();
        assertEquals(DashGame.MOUNT_TICKS - 1, g.rideTicks());
        for (int i = 1; i < DashGame.MOUNT_TICKS; i++) g.tick();
        assertFalse(g.riding(), "a ride lasts MOUNT_TICKS");
        assertEquals(0, g.rideTicks());
        assertTrue(events(g).isEmpty());
        assertTrue(g.useSaddle());
        assertEquals(0, g.saddlesLeft());
        assertEquals(600, DashGame.MOUNT_TICKS);

        DashGame flying = course(with(1, 0, Mount.PIG), 0);
        flying.startPower(PowerUp.ELYTRA);
        assertFalse(flying.useSaddle(), "not while flying");
        assertEquals(1, flying.saddlesLeft());
    }

    @Test
    void noSaddleNoRide() {
        DashGame g = course(0);
        assertEquals(0, g.saddlesLeft());
        assertFalse(g.useSaddle());
        assertFalse(g.riding());
        assertTrue(g.drainEvents().isEmpty());

        DashGame paused = course(with(1, 0, Mount.PIG), 0);
        paused.pause();
        assertFalse(paused.useSaddle(), "input is ignored while paused");
        assertEquals(1, paused.saddlesLeft());
    }

    @Test
    void aCrashWhileRidingThrowsTheRunnerOffAndTheRunGoesOn() {
        DashGame g = course(with(2, 0, Mount.PIG), 0, Obstacle.of(Kind.MINECART, 1, 5f), Obstacle.of(Kind.MINECART, 1, 30f));
        assertTrue(g.useSaddle());
        events(g);
        while (g.riding() && !g.over()) g.tick();
        assertFalse(g.over(), "thrown, not crashed");
        assertEquals(DashGame.End.NONE, g.end());
        assertTrue(g.distance() < 5f, "at the minecart: " + g.distance());
        assertEquals(List.of(Event.THROWN), events(g));
        assertEquals(DashGame.INVULN_TICKS, g.invulnTicks());
        assertTrue(g.isProtected());
        assertEquals(1, g.saddlesLeft());
        tickUntilPast(g, 8f - g.distance());
        assertFalse(g.over(), "through the minecart");
        assertTrue(events(g).isEmpty());
        tickUntilPast(g, 31f - g.distance());
        assertTrue(g.over(), "on foot and unprotected, the next one ends the run");
        assertEquals(40, DashGame.INVULN_TICKS);

        DashGame train = course(with(1, 0, Mount.PIG), 0, Obstacle.train(1, 5f, 4, false, false));
        train.useSaddle();
        events(train);
        tickUntilPast(train, 15f);
        assertFalse(train.over());
        assertEquals(List.of(Event.THROWN, Event.JUMP, Event.LAND), events(train));
        assertEquals(DashGame.ROOF_Y, train.y(), EPS, "on the roof");
    }

    @Test
    void aProtectedRiderIsNotThrownByAMinecart() {
        DashGame g = course(with(1, 0, Mount.PIG), 0, Obstacle.of(Kind.MINECART, 1, 5f));
        g.useSaddle();
        g.protect(60);
        events(g);
        tickUntilPast(g, 6f);
        assertFalse(g.over());
        assertTrue(g.riding(), "passed through on the mount");
        assertTrue(events(g).isEmpty(), "no throw");
    }

    @Test
    void theCamelsFreeStumbleComesBackWithANewRide() {
        DashGame g = course(with(2, 0, Mount.CAMEL), 0, Obstacle.of(Kind.MINECART, 2, 40f),
                Obstacle.of(Kind.MINECART, 1, 60f), Obstacle.of(Kind.MINECART, 2, 100f));
        g.useSaddle();
        tickUntilPast(g, 39.5f);
        g.right();
        assertFalse(g.chaserClose(), "the first ride's free stumble");
        while (g.riding()) g.tick();
        assertFalse(g.over());
        assertTrue(g.useSaddle(), "a new ride after the throw");
        events(g);
        tickUntilPast(g, 99.5f - g.distance());
        assertFalse(g.isProtected());
        g.right();
        assertEquals(1, g.lane());
        assertEquals(List.of(Event.STUMBLE), events(g));
        assertFalse(g.chaserClose(), "the new ride's free stumble");
        assertFalse(g.over());
    }

    @Test
    void theHorseJumpsHigher() {
        assertEquals(DashGame.JUMP_PEAK, jumpPeak(course(with(1, 0, Mount.PIG), 0)), 0.01f, "on foot");
        DashGame pig = course(with(1, 0, Mount.PIG), 0);
        pig.useSaddle();
        assertEquals(DashGame.JUMP_PEAK, jumpPeak(pig), 0.01f, "the pig has no perk");
        DashGame horse = course(with(1, 0, Mount.HORSE), 0);
        horse.useSaddle();
        assertEquals(DashGame.HORSE_PEAK, jumpPeak(horse), 0.01f);
        assertEquals(1.6f, DashGame.HORSE_PEAK);

        DashGame cart = course(with(1, 0, Mount.HORSE), 0, Obstacle.of(Kind.MINECART, 1, 6.5f));
        cart.useSaddle();
        tickUntilPast(cart, 3f);
        cart.jump();
        tickUntilPast(cart, 4f);
        assertFalse(cart.over());
        assertTrue(cart.riding(), "cleared it, not thrown");
    }

    @Test
    void theCamelForgivesOneStumbleARide() {
        Obstacle[] carts = {Obstacle.of(Kind.MINECART, 2, 40f), Obstacle.of(Kind.MINECART, 2, 60f)};
        DashGame g = course(with(1, 0, Mount.CAMEL), 0, carts);
        DashGame twin = course(with(1, 0, Mount.CAMEL), 0, carts);
        g.useSaddle();
        twin.useSaddle();
        events(g);
        tickUntilPast(g, 39.5f);
        tickUntilPast(twin, 39.5f);
        g.right();
        assertEquals(1, g.lane(), "the lane is kept");
        assertEquals(List.of(Event.STUMBLE), events(g));
        assertFalse(g.chaserClose(), "no stumble window");
        for (int i = 0; i < 10; i++) {
            g.tick();
            twin.tick();
        }
        assertEquals(twin.chaserGap(), g.chaserGap(), "the chaser does not move in");
        tickUntilPast(g, 59.5f - g.distance());
        g.right();
        assertEquals(List.of(Event.STUMBLE), events(g));
        assertTrue(g.chaserClose(), "the ride's second stumble opens the window");
        assertFalse(g.over());

        DashGame pig = course(with(1, 0, Mount.PIG), 0, carts);
        pig.useSaddle();
        tickUntilPast(pig, 39.5f);
        pig.right();
        assertTrue(pig.chaserClose(), "only the camel forgives");
    }

    @Test
    void elytraPausesTheRide() {
        DashGame g = course(with(1, 0, Mount.PIG), 0);
        g.useSaddle();
        for (int i = 0; i < 10; i++) g.tick();
        assertEquals(DashGame.MOUNT_TICKS - 10, g.rideTicks());
        g.startPower(PowerUp.ELYTRA);
        int flown = 0;
        while (g.powerTicks(PowerUp.ELYTRA) > 0) {
            g.tick();
            flown++;
            assertEquals(DashGame.MOUNT_TICKS - 10, g.rideTicks(), "paused in flight");
        }
        assertTrue(flown >= DashLoadout.STARTER.duration(PowerUp.ELYTRA));
        assertTrue(g.riding(), "riding again after landing");
        g.tick();
        assertEquals(DashGame.MOUNT_TICKS - 11, g.rideTicks(), "and the ride goes on");
    }

    private static DashGame crashAhead(DashLoadout loadout, Obstacle... more) {
        List<Obstacle> c = new ArrayList<>(List.of(Obstacle.of(Kind.MINECART, 1, 3f + DashGame.MINECART_HALF_LENGTH)));
        c.addAll(List.of(more));
        return new DashGame(c, 0f, loadout);
    }

    private static void tickUntilOffered(DashGame g) {
        for (int i = 0; i < 10_000 && !g.offering() && !g.over(); i++) g.tick();
        assertTrue(g.offering(), "offered");
    }

    @Test
    void aCrashWithATotemOffersARevive() {
        DashGame g = crashAhead(with(0, 1, Mount.PIG), Obstacle.of(Kind.MINECART, 1, 20f));
        assertEquals(1, g.totemsLeft());
        assertEquals(1, g.totemPrice());
        assertFalse(g.offering());
        tickUntilOffered(g);
        assertFalse(g.over(), "not over while offering");
        assertEquals(DashGame.End.NONE, g.end());
        assertEquals(DashGame.OFFER_TICKS, g.offerTicks());
        assertEquals(List.of(Event.CRASH, Event.OFFER), events(g), "the crash is heard at impact, with the offer");
        assertEquals(1, g.totemsLeft(), "nothing spent yet");
        assertTrue(g.useTotem());
        assertFalse(g.offering());
        assertEquals(0, g.offerTicks());
        assertEquals(0, g.totemsLeft());
        assertEquals(2, g.totemPrice());
        assertEquals(List.of(Event.TOTEM), events(g));
        assertEquals(DashGame.INVULN_TICKS, g.invulnTicks());
        assertTrue(g.grounded());
        assertEquals(0f, g.y());
        assertEquals(1, g.lane());
        assertEquals(DashGame.CHASE_FAR, g.chaserGap(), EPS);
        assertEquals(DashGame.CHASE_FAR, g.prevChaserGap(), EPS);
        assertFalse(g.chaserClose());
        assertFalse(g.useTotem(), "only during an offer");
        tickUntilPast(g, 25f - g.distance());
        assertFalse(g.over(), "the run goes on, past the next minecart too");
        assertEquals(60, DashGame.OFFER_TICKS);
    }

    @Test
    void aCatchWithATotemOffersARevive() {
        DashGame g = course(with(0, 1, Mount.PIG), 0, Obstacle.of(Kind.MINECART, 2, 40f));
        tickUntilPast(g, 39.5f);
        g.right();
        g.tick();
        g.drainEvents();
        g.right();
        assertTrue(g.offering());
        assertFalse(g.over());
        assertEquals(List.of(Event.CAUGHT, Event.OFFER), events(g), "the catch at once, with the offer");
        assertTrue(g.chaserClose());
        assertTrue(g.useTotem());
        assertFalse(g.chaserClose(), "the window is closed");
        assertEquals(DashGame.CHASE_FAR, g.chaserGap(), EPS);
        for (int i = 0; i < DashGame.START_CHASE_TICKS; i++) g.tick();
        assertEquals(DashGame.CHASE_FAR, g.chaserGap(), EPS, "and stays out of shot");
    }

    @Test
    void offerCauseNamesTheEndTheOfferWouldBring() {
        DashGame crash = crashAhead(with(0, 1, Mount.PIG));
        assertEquals(DashGame.End.NONE, crash.offerCause(), "no offer yet");
        tickUntilOffered(crash);
        assertEquals(DashGame.End.CRASH, crash.offerCause());
        for (int i = 1; i < DashGame.OFFER_TICKS; i++) crash.tick();
        assertEquals(DashGame.End.CRASH, crash.offerCause(), "to the offer's last tick");
        crash.tick();
        assertTrue(crash.over());
        assertEquals(DashGame.End.NONE, crash.offerCause(), "once the offer has run out");

        DashGame caught = course(with(0, 1, Mount.PIG), 0, Obstacle.of(Kind.MINECART, 2, 40f));
        tickUntilPast(caught, 39.5f);
        caught.right();
        caught.tick();
        assertEquals(DashGame.End.NONE, caught.offerCause(), "a stumble offers nothing");
        caught.right();
        assertTrue(caught.offering());
        assertEquals(DashGame.End.CAUGHT, caught.offerCause());
        assertTrue(caught.useTotem());
        assertEquals(DashGame.End.NONE, caught.offerCause(), "once the offer is taken");
    }

    @Test
    void theOfferRunsOutAndTheRunEnds() {
        DashGame g = crashAhead(with(0, 1, Mount.PIG));
        tickUntilOffered(g);
        events(g);
        for (int i = 1; i < DashGame.OFFER_TICKS; i++) {
            g.tick();
            assertEquals(DashGame.OFFER_TICKS - i, g.offerTicks());
        }
        assertTrue(g.offering());
        assertFalse(g.over());
        assertTrue(events(g).isEmpty());
        g.tick();
        assertTrue(g.over());
        assertFalse(g.offering());
        assertEquals(DashGame.End.CRASH, g.end(), "the run ends as the crash when the offer runs out");
        assertTrue(events(g).isEmpty(), "the crash was heard at impact: nothing new");
        assertEquals(1, g.totemsLeft());
        assertFalse(g.useTotem());

        DashGame caught = course(with(0, 1, Mount.PIG), 0, Obstacle.of(Kind.MINECART, 2, 40f));
        tickUntilPast(caught, 39.5f);
        caught.right();
        caught.tick();
        caught.right();
        assertTrue(caught.offering());
        caught.drainEvents();
        for (int i = 0; i < DashGame.OFFER_TICKS; i++) caught.tick();
        assertTrue(caught.over());
        assertEquals(DashGame.End.CAUGHT, caught.end());
        assertTrue(events(caught).isEmpty(), "the catch was heard when it happened");
    }

    @Test
    void aReviveClearsAheadAndDoublesThePrice() {
        DashGame g = crashAhead(with(0, 3, Mount.PIG),
                Obstacle.of(Kind.LOW_BEAM, 1, 10f), Obstacle.of(Kind.MINECART, 0, 8f), Obstacle.train(2, 1f, 3, false, false),
                Obstacle.of(Kind.GAP, 0, 20f), Obstacle.train(1, 30f, 2, true, false), Obstacle.diamond(1, 12f, 0f),
                Obstacle.powerUp(0, 14f, PowerUp.FORTUNE), Obstacle.of(Kind.MINECART, 1, 40f),
                Obstacle.of(Kind.MINECART, 1, 80f), Obstacle.of(Kind.MINECART, 1, 200f));
        tickUntilOffered(g);
        float at = g.distance();
        assertTrue(g.useTotem());
        List<Obstacle> left = g.visible();
        assertTrue(left.stream().allMatch(o -> o.kind() == Kind.DIAMOND || o.kind() == Kind.POWER_UP
                || at + o.z() > at + DashGame.REVIVE_CLEAR), "nothing solid within REVIVE_CLEAR: " + left);
        assertEquals(2, left.stream().filter(o -> o.kind() == Kind.DIAMOND || o.kind() == Kind.POWER_UP).count(),
                "pickups stay");
        assertTrue(left.stream().anyMatch(o -> o.kind() == Kind.MINECART && Math.abs(at + o.z() - 40f) < EPS));
        assertEquals(30f, DashGame.REVIVE_CLEAR);
        assertEquals(2, g.totemsLeft());
        assertEquals(2, g.totemPrice());

        tickUntilOffered(g);
        assertEquals(40f - DashGame.MINECART_HALF_LENGTH, g.distance(), DashGame.START_SPEED + EPS);
        assertTrue(g.useTotem());
        assertEquals(0, g.totemsLeft());
        assertEquals(4, g.totemPrice());
        events(g);
        tickUntilPast(g, 81f - g.distance());
        assertTrue(g.over(), "no totems left to cover the price");
        assertEquals(List.of(Event.CRASH), events(g));
    }

    @Test
    void aReviveKeepsWhatIsFurtherBehindThanReviveBehind() {
        DashGame g = crashAhead(with(0, 1, Mount.PIG), Obstacle.of(Kind.MINECART, 0, 0.2f),
                Obstacle.of(Kind.MINECART, 2, 0.75f));
        tickUntilOffered(g);
        float at = g.distance();
        assertTrue(at - DashGame.REVIVE_BEHIND > 0.95f && at - DashGame.REVIVE_BEHIND < 1.5f, "crash at " + at);
        assertTrue(g.useTotem());
        List<Obstacle> left = g.visible();
        assertEquals(1, left.size(), left.toString());
        assertEquals(0, left.get(0).lane(), "the one further behind is kept");
        assertEquals(2f, DashGame.REVIVE_BEHIND);
    }

    @Test
    void aReviveFromMidJumpEndsGrounded() {
        DashGame g = crashAhead(with(0, 1, Mount.PIG));
        tickUntilPast(g, 1.5f);
        g.jump();
        tickUntilOffered(g);
        assertTrue(g.airborne());
        assertTrue(g.y() > 0f);
        events(g);
        assertTrue(g.useTotem());
        assertTrue(g.grounded());
        assertFalse(g.airborne());
        assertEquals(0f, g.y());
        assertEquals(0f, g.heightAhead(1f), "and stays down");
        for (int i = 0; i < 20; i++) g.tick();
        assertEquals(List.of(Event.TOTEM), events(g), "no landing: it was put down");
        assertTrue(g.grounded());
        assertEquals(0f, g.y());
    }

    @Test
    void noOfferWhenTotemsDoNotCoverThePrice() {
        DashGame none = crashAhead(DashLoadout.STARTER);
        tickUntilPast(none, 4f);
        assertTrue(none.over());
        assertFalse(none.offering());
        assertEquals(List.of(Event.CRASH), events(none));

        DashGame one = crashAhead(with(0, 1, Mount.PIG), Obstacle.of(Kind.MINECART, 1, 50f));
        tickUntilOffered(one);
        one.useTotem();
        events(one);
        tickUntilPast(one, 51f - one.distance());
        assertTrue(one.over(), "1 totem left would not pay 2");
        assertFalse(one.offering());
        assertEquals(List.of(Event.CRASH), events(one));
        assertEquals(0, one.totemsLeft());
    }

    @Test
    void nothingMovesDuringTheOffer() {
        DashGame g = course(with(1, 1, Mount.PIG), 0, Obstacle.of(Kind.MINECART, 2, 40f));
        g.useSaddle();
        g.startPower(PowerUp.LEAPING);
        tickUntilPast(g, 39.5f);
        g.right();
        g.tick();
        g.slide();
        g.right();
        assertTrue(g.offering());
        g.drainEvents();
        float distance = g.distance(), gap = g.chaserGap(), y = g.y();
        int ride = g.rideTicks(), leaping = g.powerTicks(PowerUp.LEAPING);
        List<Obstacle> seen = g.visible();
        for (int i = 1; i < DashGame.OFFER_TICKS; i++) {
            g.left();
            g.right();
            g.jump();
            assertFalse(g.useSaddle());
            g.tick();
            assertEquals(distance, g.distance(), 0f);
            assertEquals(gap, g.chaserGap(), 0f);
            assertEquals(gap, g.prevChaserGap(), 0f, "drawn still");
            assertEquals(y, g.y(), 0f);
            assertEquals(1, g.lane());
            assertEquals(ride, g.rideTicks());
            assertEquals(leaping, g.powerTicks(PowerUp.LEAPING));
            assertTrue(g.sliding(), "the slide is held too");
            assertTrue(g.chaserClose());
            assertEquals(seen, g.visible());
            assertFalse(g.over());
        }
        assertTrue(g.drainEvents().isEmpty(), "input does nothing during the offer");
        assertEquals(1, g.offerTicks());
    }

    @Test
    void anOfferHoldsStillWhilePaused() {
        DashGame g = crashAhead(with(0, 1, Mount.PIG));
        tickUntilOffered(g);
        g.pause();
        for (int i = 0; i < 100; i++) g.tick();
        assertEquals(DashGame.OFFER_TICKS, g.offerTicks());
        assertFalse(g.useTotem(), "input is ignored while paused");
        g.resume();
        assertTrue(g.useTotem());
    }

    private static float stepped(float cap, double d) {
        return Math.min(cap, DashGame.START_SPEED + DashGame.SPEED_STEP * (float) Math.floor(d / DashGame.SPEED_STEP_DISTANCE));
    }

    private static float boosted(double d) {
        return Math.min(DashGame.MAX_SPEED_AFTER_NETHER, stepped(Float.MAX_VALUE, d) + DashGame.NETHER_BOOST);
    }

    @Test
    void theCapRisesAfterTheFirstNetherExit() {
        assertEquals(1.0f, DashGame.MAX_SPEED_AFTER_NETHER);
        assertEquals(0.1f, DashGame.NETHER_BOOST);
        for (long seed = 0; seed < 20; seed++) {
            DashGame g = new DashGame(seed);
            float exit = g.world().firstExitPortalEnd();
            assertEquals(new DashWorld(seed).firstExitPortalEnd(), exit, "the game's world is the seed's");
            for (float d = 0f; d < exit; d += 7.3f) {
                assertEquals(stepped(DashGame.MAX_SPEED, d), g.speedAt(d), 0f, "seed " + seed + ": unchanged at " + d);
            }
            float before = Math.nextDown(exit);
            assertEquals(stepped(DashGame.MAX_SPEED, before), g.speedAt(before), 0f, "seed " + seed + ": just before");
            assertEquals(boosted(exit), g.speedAt(exit), 0f, "seed " + seed + ": at the exit");
            for (float d = exit; d < 20_000f; d += 7.3f) {
                assertEquals(boosted(d), g.speedAt(d), 0f, "seed " + seed + ": at " + d);
            }
            float oldCapAt = Math.round((DashGame.MAX_SPEED - DashGame.START_SPEED) / DashGame.SPEED_STEP)
                    * DashGame.SPEED_STEP_DISTANCE;
            assertEquals(DashGame.MAX_SPEED_AFTER_NETHER, g.speedAt(Math.max(exit, oldCapAt)), EPS,
                    "the new cap, from the exit or where the old was reached, whichever is later");
            assertEquals(DashGame.MAX_SPEED_AFTER_NETHER, g.speedAt(90_000f), 0f);
            assertEquals(g.speedAt(0), g.speed());
        }
        assertEquals(DashGame.MAX_SPEED, course(90_000f).speed(), 0f, "a fixed course's flat world keeps the old cap");
    }

    @Test
    void theSpeedStepsByTheBoostAtTheExitPortalAndOneStepElsewhere() {
        assertTrue(DashGame.MAX_SPEED + DashGame.NETHER_BOOST <= DashGame.MAX_SPEED_AFTER_NETHER + EPS,
                "room for the whole boost above the old cap");
        for (long seed = 0; seed < 200; seed++) {
            DashGame g = new DashGame(seed);
            float exit = g.world().firstExitPortalEnd();
            assertEquals(DashGame.NETHER_BOOST, g.speedAt(exit) - g.speedAt(Math.nextDown(exit)), EPS,
                    "seed " + seed + ": the boost at the exit");
            assertTrue(g.speedAt(exit) > g.speedAt(Math.nextDown(exit)), "seed " + seed + ": faster out of the portal");
            float last = g.speedAt(0);
            for (float d = 1f; d < 12_000f; d += 1f) {
                float now = g.speedAt(d);
                if (Math.nextDown(exit) < d && d - 1f < exit) {
                    assertTrue(now - last <= DashGame.NETHER_BOOST + DashGame.SPEED_STEP + EPS,
                            "seed " + seed + ": across the exit at " + d);
                } else {
                    assertTrue(now - last >= -EPS && now - last <= DashGame.SPEED_STEP + EPS,
                            "seed " + seed + ": at " + d + " the speed steps from " + last + " to " + now);
                }
                last = now;
            }
        }
    }

    @Test
    void aFixedCourseIsInAFlatWorld() {
        DashGame g = course(0f);
        DashWorld world = g.world();
        assertTrue(world != null);
        assertEquals(Float.POSITIVE_INFINITY, world.firstExitPortalEnd());
        assertTrue(world.setPieces(0f, 1_000_000f).isEmpty(), "no set pieces, not even the start tunnel");
        for (float d = 0f; d < 1_000_000f; d += 997f) {
            assertEquals(Biome.PLAINS, world.biomeAt(d), "at " + d);
            assertEquals(Float.POSITIVE_INFINITY, world.coverAt(d), "at " + d);
            assertEquals(stepped(DashGame.MAX_SPEED, d), g.speedAt(d), 0f, "at " + d);
        }
        assertEquals(Biome.PLAINS, g.biome());
        assertEquals(Biome.PLAINS, course(90_000f).biome());
        assertEquals(DashGame.MAX_SPEED, course(1_000_000f).speed(), 0f);
    }

    private static float netherOf(DashWorld world) {
        float d = 0f;
        while (world.biomeAt(d) != Biome.NETHER) d = world.regionAt(d).to();
        return d;
    }

    private static List<Event> worldEvents(DashGame g) {
        return events(g).stream().filter(e -> e == Event.BIOME || e == Event.PORTAL).toList();
    }

    @Test
    void enteringARegionEmitsBiomeOnce() {
        DashWorld world = new DashWorld(3);
        float gateway = world.regionAt(0f).to();
        DashGame g = new DashGame(List.of(), gateway - 8f, DashLoadout.STARTER, world);
        assertTrue(events(g).isEmpty(), "no event at the start of a run");
        Biome before = g.biome();
        int biomes = 0;
        for (int i = 0; i < 30; i++) {
            g.tick();
            for (Event e : events(g)) if (e == Event.BIOME) biomes++;
        }
        assertEquals(1, biomes);
        assertTrue(g.biome() != before);
        assertEquals(world.biomeAt(g.distance()), g.biome(), "the new biome is read from the game");
        DashGame inside = new DashGame(List.of(), gateway + 100f, DashLoadout.STARTER, world);
        for (int i = 0; i < 30; i++) inside.tick();
        assertTrue(worldEvents(inside).isEmpty());
        DashGame flat = new DashGame(List.of(), 0f);
        for (int i = 0; i < 100; i++) flat.tick();
        assertTrue(events(flat).stream().noneMatch(e -> e == Event.BIOME || e == Event.PORTAL));
    }

    @Test
    void theNetherAndTheRegionAfterItCountAndEachPortalSoundsOnce() {
        DashWorld world = new DashWorld(3);
        float nether = netherOf(world), end = world.regionAt(nether).to();
        DashGame g = new DashGame(List.of(), nether - 20f, DashLoadout.STARTER, world);
        List<Event> seen = new ArrayList<>();
        List<Float> at = new ArrayList<>();
        while (g.distance() < end + 20f) {
            g.tick();
            for (Event e : worldEvents(g)) {
                seen.add(e);
                at.add(g.distance());
            }
        }
        assertEquals(List.of(Event.PORTAL, Event.BIOME, Event.BIOME, Event.PORTAL), seen);
        assertTrue(at.get(0) >= nether - 3f && at.get(0) < nether - 3f + 1f, "the entry portal's middle");
        assertTrue(at.get(1) >= nether && at.get(1) < nether + 1f, "the Nether");
        assertTrue(at.get(2) >= end && at.get(2) < end + 1f, "the region after it");
        assertTrue(at.get(3) >= end + 3f && at.get(3) < end + 4f, "the exit portal's middle");
    }

    @Test
    void passingAPortalEmitsPortal() {
        DashWorld world = new DashWorld(3);
        float nether = netherOf(world), end = world.regionAt(nether).to();
        List<DashWorld.SetPiece> portals = world.setPieces(nether - 10f, end + 10f).stream()
                .filter(p -> p.kind() == DashWorld.SetPiece.Kind.PORTAL_IN || p.kind() == DashWorld.SetPiece.Kind.PORTAL_OUT)
                .toList();
        assertEquals(2, portals.size(), "the way in and the way out");
        for (DashWorld.SetPiece p : portals) {
            float middle = (p.from() + p.to()) / 2f;
            DashGame g = new DashGame(List.of(), middle - 3f, DashLoadout.STARTER, world);
            List<Float> fired = new ArrayList<>();
            while (g.distance() < middle + 3f) {
                float from = g.distance();
                g.tick();
                for (Event e : worldEvents(g)) {
                    if (e != Event.PORTAL) continue;
                    fired.add(g.distance());
                    assertTrue(from < middle && middle <= g.distance(), p.kind() + ": in the tick from " + from + " to "
                            + g.distance() + ", which passes the middle at " + middle);
                }
            }
            assertEquals(1, fired.size(), p.kind() + ": once: " + fired);
            assertTrue(fired.get(0) - middle < g.speed(), p.kind() + ": within a tick of the middle: " + fired.get(0));
        }
    }

    private static DashGame crashOnTheFirstTick(DashWorld world, float at, int totems) {
        return new DashGame(List.of(Obstacle.of(Kind.MINECART, 1, 0.05f + DashGame.MINECART_HALF_LENGTH)), at - 0.1f,
                with(0, totems, Mount.PIG), world);
    }

    @Test
    void aCrashOnABoundaryTickEmitsNoBiomeOrPortal() {
        DashWorld world = new DashWorld(3);
        float gateway = world.regionAt(0f).to();
        DashWorld.SetPiece in = world.setPieces(netherOf(world) - 1f, netherOf(world)).get(0);
        float middle = (in.from() + in.to()) / 2f;
        for (float at : new float[] {gateway, middle}) {
            Event passed = at == gateway ? Event.BIOME : Event.PORTAL;
            DashGame clear = new DashGame(List.of(), at - 0.1f, DashLoadout.STARTER, world);
            clear.tick();
            assertEquals(List.of(passed), events(clear), "the control: the first tick passes it");

            DashGame crash = crashOnTheFirstTick(world, at, 0);
            crash.tick();
            assertTrue(crash.over());
            assertEquals(List.of(Event.CRASH), events(crash), "only the crash at " + passed);

            DashGame offer = crashOnTheFirstTick(world, at, 1);
            offer.tick();
            assertTrue(offer.offering());
            assertEquals(List.of(Event.CRASH, Event.OFFER), events(offer), "only the crash and the offer at " + passed);
            assertTrue(offer.useTotem());
            for (int i = 0; i < 20; i++) offer.tick();
            assertFalse(worldEvents(offer).contains(passed), "no late " + passed + " after the revive");
        }
    }

    @Test
    void aTickThatCrossesSeveralEmitsEachInOrder() {
        DashWorld world = new DashWorld(3);
        float nether = netherOf(world), end = world.regionAt(nether).to();
        DashWorldEvents tracker = new DashWorldEvents(world, nether - 10f);
        List<Event> out = new ArrayList<>();
        tracker.advance(nether - 10f, end + 10f, out::add);
        assertEquals(List.of(Event.PORTAL, Event.BIOME, Event.BIOME, Event.PORTAL), out);
        out.clear();
        tracker.advance(end + 10f, end + 20f, out::add);
        assertTrue(out.isEmpty(), "nothing twice");
    }

    private static DashGame riderAtAGap(Mount mount, DashWorld world, float at) {
        DashGame g = new DashGame(List.of(Obstacle.of(Kind.GAP, 1, 5f), Obstacle.of(Kind.GAP, 1, 25f)), at,
                with(1, 0, mount), world);
        assertTrue(g.useSaddle());
        events(g);
        return g;
    }

    @Test
    void aStriderRiderWalksAcrossLavaGaps() {
        DashWorld world = new DashWorld(3);
        float nether = netherOf(world);
        DashGame g = riderAtAGap(Mount.STRIDER, world, nether + 100f);
        assertEquals(Biome.NETHER, g.biome());
        tickUntilPast(g, 30f);
        assertFalse(g.over());
        assertTrue(g.riding(), "still riding");
        assertTrue(g.grounded(), "walking the lava");
        assertEquals(0f, g.y());
        assertFalse(g.isProtected());
        assertTrue(events(g).isEmpty(), "no crash, no throw, no jump");

        DashGame overworld = riderAtAGap(Mount.STRIDER, world, nether - 200f);
        assertTrue(overworld.biome() != Biome.NETHER);
        tickUntilPast(overworld, 6f);
        assertFalse(overworld.over());
        assertFalse(overworld.riding());
        assertEquals(List.of(Event.THROWN), events(overworld));
    }

    @Test
    void aGapAtTheNethersEndIsLavaOnlyBeforeTheExit() {
        DashWorld world = new DashWorld(3);
        float nether = netherOf(world), end = world.regionAt(nether).to();
        DashWorld.SetPiece exit = world.setPieces(end, end + 1f).get(0);
        assertEquals(DashWorld.SetPiece.Kind.PORTAL_OUT, exit.kind());
        float start = end - 10f;
        DashGame g = new DashGame(List.of(Obstacle.of(Kind.GAP, 1, 9.5f), Obstacle.of(Kind.GAP, 1, 12f)), start,
                with(1, 0, Mount.STRIDER), world);
        assertTrue(g.useSaddle());
        events(g);
        assertEquals(Biome.NETHER, world.biomeAt(start + 9.5f), "the first gap's front is in the Nether");
        assertTrue(start + 12f >= exit.from() && start + 12f < exit.to(), "the second gap's front is in the portal");
        assertTrue(world.biomeAt(start + 12f) != Biome.NETHER);
        tickUntilPast(g, 10f);
        assertTrue(g.riding(), "walked the lava just before the end");
        assertTrue(events(g).stream().allMatch(e -> e == Event.BIOME || e == Event.PORTAL), "only the world's own events");
        tickUntilPast(g, 12.5f - 10f);
        assertFalse(g.over());
        assertFalse(g.riding(), "thrown at the gap in the portal");
        assertEquals(List.of(Event.THROWN), events(g).stream().filter(e -> e != Event.PORTAL).toList());
    }

    @Test
    void aPigRiderInTheNetherIsThrownOffAtALavaGap() {
        DashWorld world = new DashWorld(3);
        DashGame g = riderAtAGap(Mount.PIG, world, netherOf(world) + 100f);
        assertEquals(Biome.NETHER, g.biome());
        tickUntilPast(g, 6f);
        assertFalse(g.over(), "thrown, not crashed");
        assertFalse(g.riding());
        assertEquals(List.of(Event.THROWN), events(g));
        assertTrue(g.isProtected(), "and crosses the gap it was thrown at as if bridged");
    }
}
