package com.elongatedorange.ophone.core.games.dash;

import static com.elongatedorange.ophone.core.games.dash.DashDirector.INTRO_BOLT;
import static com.elongatedorange.ophone.core.games.dash.DashDirector.INTRO_CHASER_FROM;
import static com.elongatedorange.ophone.core.games.dash.DashDirector.INTRO_CHASER_TO;
import static com.elongatedorange.ophone.core.games.dash.DashDirector.INTRO_LOOK_FROM;
import static com.elongatedorange.ophone.core.games.dash.DashDirector.INTRO_LOOK_TO;
import static com.elongatedorange.ophone.core.games.dash.DashDirector.INTRO_MINE;
import static com.elongatedorange.ophone.core.games.dash.DashDirector.INTRO_TICKS;
import static com.elongatedorange.ophone.core.games.dash.DashDirector.END_TICKS;
import static com.elongatedorange.ophone.core.games.dash.DashDirector.MOUNT_SHOT;
import static com.elongatedorange.ophone.core.games.dash.DashDirector.REVIVE_SHOT;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.elongatedorange.ophone.core.games.dash.DashCast.Frame;
import com.elongatedorange.ophone.core.games.dash.DashCast.Intro;
import com.elongatedorange.ophone.core.games.dash.DashDirector.Framing;
import com.elongatedorange.ophone.core.ui.FigurePose;
import com.elongatedorange.ophone.core.ui.scene.PlayerModel.Limbs;
import java.util.BitSet;
import org.junit.jupiter.api.Test;

class DashCastTest {
    private static final int FRAMES = 3;

    private static Intro at(float clock) {
        int tick = (int) Math.floor(clock);
        return DashCast.intro(tick, clock - tick);
    }

    private static float facing(Intro i) {
        return i.runnerYaw() + i.runner().headYaw();
    }

    @Test
    void introEndsOnTheRunsFirstPose() {
        Limbs first = DashApp.limbs(new DashGame(java.util.List.of(), 0f), FigurePose.RUN_A, 0f);
        for (Intro end : new Intro[] {DashCast.intro(INTRO_TICKS, 0f), DashCast.intro(INTRO_TICKS - 1, 0.9999f)}) {
            assertLimbs(first, end.runner(), 1e-3f);
            assertEquals(0f, end.runnerYaw(), 1e-3f, "facing the run's way");
            assertEquals(DashScene.laneX(1), end.runnerX(), 1e-3f, "in the middle lane");
            assertEquals(1f, end.runnerLane(), 1e-3f);
            assertEquals(-DashGame.CHASE_CLOSE, end.chaserZ(), 1e-3f, "the chaser close behind");
            assertEquals(0f, end.chaserSwing(), 1e-3f, "and standing");
            assertEquals(0f, end.pickaxe(), 0f, "the pickaxe is put away");
        }
    }

    private static void assertLimbs(Limbs expected, Limbs actual, float within) {
        float[] e = {expected.head(), expected.rightArm(), expected.leftArm(), expected.rightLeg(), expected.leftLeg(),
                expected.bodyPitch(), expected.legSpread(), expected.headYaw()};
        float[] a = {actual.head(), actual.rightArm(), actual.leftArm(), actual.rightLeg(), actual.leftLeg(),
                actual.bodyPitch(), actual.legSpread(), actual.headYaw()};
        for (int i = 0; i < e.length; i++) assertEquals(e[i], a[i], within, "limb " + i + ": " + actual + " vs " + expected);
    }

    @Test
    void theOreCracksButNeverBreaks() {
        BitSet seen = new BitSet();
        int last = 0;
        for (int tick = 0; tick <= INTRO_TICKS; tick++) {
            for (int f = 0; f < FRAMES; f++) {
                Intro i = DashCast.intro(tick, f / (float) FRAMES);
                int crack = i.crack();
                assertTrue(crack >= 0 && crack <= DashCast.LAST_CRACK, "a destroy stage at " + tick + ": " + crack);
                assertTrue(crack >= last, "it only cracks further: " + crack + " after " + last);
                last = crack;
                if (tick + f / (float) FRAMES <= INTRO_MINE) seen.set(crack);
            }
        }
        assertEquals(10, DashCast.LAST_CRACK + 1, "vanilla's ten destroy stages");
        assertEquals(DashCast.LAST_CRACK + 1, seen.cardinality(), "every stage shows while the runner mines: " + seen);
        assertEquals(DashCast.LAST_CRACK, last, "it ends at the last stage, and is never broken");
    }

    @Test
    void theRunnerMinesThenLooksBackThenBolts() {
        float lowest = 0f, highest = -10f;
        for (float clock = 0f; clock <= INTRO_TICKS; clock += 1f / FRAMES) {
            Intro i = at(clock);
            if (clock < INTRO_BOLT) {
                assertEquals(1f, i.pickaxe(), 0f, "the pickaxe in hand at " + clock);
                assertEquals(DashScene.laneX(0), i.runnerX(), 1e-6f, "in lane 0 at " + clock);
            }
            if (clock <= INTRO_MINE) {
                assertEquals(Math.PI / 2, i.runnerYaw(), 1e-6f, "facing the ore's wall at " + clock);
                assertEquals(0f, i.runner().headYaw(), 1e-6f);
                lowest = Math.min(lowest, i.runner().rightArm());
                highest = Math.max(highest, i.runner().rightArm());
            }
            if (clock >= INTRO_LOOK_TO && clock <= INTRO_BOLT) {
                assertTrue(facing(i) > Math.toRadians(170), "looking back down the tunnel at " + clock + ": " + facing(i));
            }
            if (clock <= INTRO_LOOK_FROM) assertEquals(Math.PI / 2, facing(i), 1e-6f, "not yet looking at " + clock);
        }
        assertTrue(highest - lowest > 1.2f, "the pick swings: " + lowest + " to " + highest);
        float x = DashScene.laneX(0);
        for (float clock = INTRO_BOLT; clock <= INTRO_TICKS; clock += 1f / FRAMES) {
            float next = at(clock).runnerX();
            assertTrue(next <= x + 1e-6f, "towards lane 1 at " + clock);
            x = next;
        }
    }

    @Test
    void theChaserWalksInFromDeepInTheTunnel() {
        float far = at(0f).chaserZ();
        assertTrue(far <= -DashGame.CHASE_CLOSE - 18f, "deep in the tunnel behind: " + far);
        assertTrue(DashCast.CHASER_WALK_FROM <= 3, "coming on within the intro's first ticks");
        for (float clock = 0f; clock <= DashCast.CHASER_WALK_FROM; clock += 1f / FRAMES) {
            assertEquals(far, at(clock).chaserZ(), 1e-6f, "waiting at " + clock);
            assertEquals(0f, at(clock).chaserSwing(), 1e-6f, "standing at " + clock);
        }
        float z = far;
        boolean strode = false;
        for (float clock = DashCast.CHASER_WALK_FROM; clock <= INTRO_TICKS; clock += 1f / FRAMES) {
            Intro i = at(clock);
            assertTrue(i.chaserZ() >= z - 1e-6f, "only coming on at " + clock);
            z = i.chaserZ();
            strode |= Math.abs(i.chaserSwing()) > 0.3f;
            if (clock >= INTRO_CHASER_TO) {
                assertEquals(-DashGame.CHASE_CLOSE, i.chaserZ(), 1e-5f, "arrived at " + clock);
                assertEquals(0f, i.chaserSwing(), 1e-5f, "and stands at " + clock);
            }
        }
        assertTrue(strode, "it strides as it comes");
    }

    @Test
    void theCastMovesSmoothly() {
        Intro last = null;
        for (int tick = 0; tick < INTRO_TICKS; tick++) {
            for (int f = 0; f < FRAMES; f++) {
                Intro i = DashCast.intro(tick, f / (float) FRAMES);
                if (last != null) {
                    String at = tick + "+" + f;
                    assertTrue(Math.abs(i.runnerX() - last.runnerX()) < 0.2f, "the runner's step at " + at);
                    assertTrue(Math.abs(i.chaserZ() - last.chaserZ()) <= DashGame.MAX_SPEED_AFTER_NETHER * 1.2f / FRAMES,
                            "the chaser's step at " + at + ": " + (i.chaserZ() - last.chaserZ()));
                    assertTrue(Math.abs(i.runnerYaw() - last.runnerYaw()) < 0.45f, "the runner's turn at " + at);
                    assertTrue(Math.abs(i.runner().headYaw() - last.runner().headYaw()) < 0.45f, "the head's at " + at);
                    assertTrue(Math.abs(i.runner().rightLeg() - last.runner().rightLeg()) < 0.6f, "the stride at " + at);
                }
                last = i;
            }
        }
    }

    @Test
    void theDirectorFramesTheCast() {
        for (float clock = 0f; clock <= INTRO_TICKS; clock += 0.5f) {
            Intro i = at(clock);
            Framing f = i.framing(DashGame.START_SPEED);
            assertEquals(i.runnerX(), f.runner().x(), 0f);
            assertEquals(0f, f.runner().y(), 0f);
            assertEquals(0f, f.runner().z(), 0f, "the runner stays at its place on the track");
            assertEquals(DashScene.laneX(1), f.chaser().x(), 0f, "the chaser comes up the middle lane");
            assertEquals(i.chaserZ(), f.chaser().z(), 0f);
            assertEquals(DashGame.START_SPEED, f.speed(), 0f);
            assertEquals(0f, f.flight(), 0f);
        }
    }

    @Test
    void theBeatsAreTheDirectorsOwn() {
        assertTrue(INTRO_CHASER_FROM < INTRO_MINE && INTRO_LOOK_FROM < INTRO_CHASER_TO && INTRO_LOOK_TO <= INTRO_BOLT);
        assertTrue(DashCast.CHASER_WALK_FROM < INTRO_CHASER_FROM, "coming on when the camera turns to it and it growls");
    }

    private static float[] angles(Limbs l) {
        return new float[] {l.head(), l.rightArm(), l.leftArm(), l.rightLeg(), l.leftLeg(), l.bodyPitch(), l.legSpread(),
                l.headYaw()};
    }

    private static float most(Limbs a, Limbs b) {
        float[] x = angles(a), y = angles(b);
        float m = 0f;
        for (int i = 0; i < x.length; i++) m = Math.max(m, Math.abs(x[i] - y[i]));
        return m;
    }

    @Test
    void theFlinchRaisesTheArmsAndDucksTheHead() {
        Limbs c = Limbs.caught();
        assertTrue(c.rightArm() < -2f && c.leftArm() < -2f, "the arms up round the head: " + c);
        assertTrue(c.head() > 0.2f, "the head ducked: " + c);
        assertTrue(c.bodyPitch() > 0f && c.bodyPitch() < 0.3f, "tipped a little forward, away from the grab: " + c);
        assertTrue(c.rightLeg() * c.leftLeg() < 0f, "the legs braced front and back: " + c);
    }

    @Test
    void theCatchLungesTheChaserAndTheRunnerFlinches() {
        float swing = 0.3f;
        Limbs live = Limbs.run(0.5f), walk = Limbs.zombie(swing);
        float fromX = 0.75f, fromZ = -4f, runnerX = 1.5f;
        Frame first = DashCast.caught(0f, live, swing, runnerX, fromX, fromZ);
        assertEquals(0f, first.chaser().grab(), 0f, "no grab yet");
        assertEquals(swing, first.chaser().swing(), 0f, "the chaser's stride as it was");
        assertEquals(0f, most(live, first.runner().limbs()), 1e-5f, "the runner starts as it was");
        assertEquals(fromZ, first.chaser().z(), 1e-5f, "the chaser starts where it was");
        assertEquals(fromX, first.chaser().x(), 1e-5f);
        assertEquals(0f, most(walk, zombie(first.chaser())), 1e-5f, "walking as it was");
        Frame last = null;
        float z = fromZ;
        for (float clock = 0f; clock <= END_TICKS + 5; clock += 1f / FRAMES) {
            Frame f = DashCast.caught(clock, live, swing, runnerX, fromX, fromZ);
            assertTrue(f.chaser().z() >= z - 1e-6f, "the chaser only closes, at " + clock);
            if (last != null) {
                assertTrue(most(last.runner().limbs(), f.runner().limbs()) < 0.45f, "the flinch is smooth at " + clock);
                assertTrue(most(zombie(last.chaser()), zombie(f.chaser())) < 0.45f, "the lunge is smooth at " + clock);
                assertTrue(f.chaser().z() - last.chaser().z() < 0.6f, "the chaser's step at " + clock);
                assertTrue(f.chaser().grab() >= last.chaser().grab() && f.chaser().grab() - last.chaser().grab() < 0.2f,
                        "the catch move eases in at " + clock);
            }
            assertNull(f.steed());
            assertTrue(Float.isNaN(f.swirl()));
            z = f.chaser().z();
            last = f;
        }
        Frame end = DashCast.caught(END_TICKS, live, swing, runnerX, fromX, fromZ);
        assertEquals(0f, most(Limbs.caught(), end.runner().limbs()), 1e-5f, "the runner flinches");
        assertEquals(runnerX, end.chaser().x(), 1e-5f, "the chaser closes to the runner, in its lane");
        assertEquals(-DashCast.LUNGE_TO, end.chaser().z(), 1e-5f, "right at its back");
        assertTrue(DashCast.LUNGE_TO < DashGame.CHASE_CLOSE, "closer than the chase's closest");
        assertTrue(zombie(end.chaser()).rightArm() < -Math.PI / 2 - 0.3f, "the arms up and forward: " + zombie(end.chaser()));
        assertEquals(1f, end.chaser().grab(), 0f, "every chaser's catch move made");
        assertEquals(DashChasers.zombie(swing, 1f), zombie(end.chaser()), "the zombie's is its arms forward");
        assertEquals(end, DashCast.caught(END_TICKS + 40, live, swing, runnerX, fromX, fromZ));
    }

    @Test
    void theCrashKnocksTheRunnerBackWhereItIs() {
        Limbs live = Limbs.run(-0.3f);
        assertEquals(0f, most(live, DashCast.crash(0f, live).runner().limbs()), 1e-5f, "as it was at the impact");
        Frame last = null;
        for (float clock = 0f; clock <= END_TICKS; clock += 1f / FRAMES) {
            Frame f = DashCast.crash(clock, live);
            assertTrue(Float.isNaN(f.runner().x()), "at its own place");
            assertTrue(Float.isNaN(f.runner().lift()), "at its own height");
            assertNull(f.chaser());
            assertNull(f.steed());
            if (last != null) assertTrue(most(last.runner().limbs(), f.runner().limbs()) < 0.45f, "smooth at " + clock);
            last = f;
        }
        Limbs knocked = DashCast.crash(END_TICKS, live).runner().limbs();
        assertTrue(knocked.bodyPitch() < -0.1f, "tipped back: " + knocked);
        assertTrue(knocked.head() < 0f, "its head thrown back: " + knocked);
        assertEquals(DashCast.crash(END_TICKS, live), DashCast.crash(END_TICKS + 30, live), "then still");
    }

    @Test
    void theReviveHoldsTheTotemUpInASwirlThatEndsWithTheShot() {
        Limbs live = Limbs.run(0.2f);
        float highest = 0f;
        Frame last = null;
        for (float clock = 0f; clock < REVIVE_SHOT; clock += 1f / FRAMES) {
            Frame f = DashCast.revive(clock, live);
            assertNotNull(f, "the revive's cast at " + clock);
            assertTrue(!Float.isNaN(f.swirl()), "the swirl at " + clock);
            highest = Math.max(highest, f.runner().totem());
            if (last != null) {
                assertTrue(Math.abs(f.runner().totem() - last.runner().totem()) < 0.25f, "the totem grows and shrinks at " + clock);
                assertTrue(most(last.runner().limbs(), f.runner().limbs()) < 0.45f, "the arm moves smoothly at " + clock);
            }
            last = f;
        }
        assertEquals(1f, highest, 1e-5f, "the totem held up");
        Frame mid = DashCast.revive(REVIVE_SHOT / 2f, live);
        assertTrue(mid.runner().limbs().rightArm() < -2.2f, "the right arm up: " + mid.runner().limbs());
        assertEquals(live.leftLeg(), mid.runner().limbs().leftLeg(), 1e-6f, "running on");
        assertTrue(mid.runner().steady(), "the close-up does not blink");
        assertEquals(0f, DashCast.revive(0f, live).runner().totem(), 1e-6f, "nothing in hand at the start");
        assertTrue(DashCast.revive(REVIVE_SHOT - 1e-3f, live).runner().totem() < 0.01f, "and none at the end");
        assertNull(DashCast.revive(REVIVE_SHOT, live), "nothing of the revive once its shot is over");
        assertTrue(DashModels.swirl(0f, 0f, 0f, REVIVE_SHOT / 2f).size() > 10, "a swirl of particles");
        assertTrue(DashModels.swirl(0f, 0f, 0f, REVIVE_SHOT).isEmpty(), "none at the shot's end");
        assertTrue(DashModels.swirl(0f, 0f, 0f, REVIVE_SHOT + 3f).isEmpty(), "nor after");
    }

    @Test
    void thePigTrotsInAndTheRunnerHopsOn() {
        Limbs run = Limbs.run(0.4f);
        for (Mount m : Mount.values()) for (int side = -1; side <= 1; side++) {
            float seatY = DashMounts.seatY(m);
            Frame start = DashCast.mount(0f, side, run, m);
            assertEquals(0f, most(run, start.runner().limbs()), 1e-5f, "running at the start");
            assertEquals(0f, start.runner().lift(), 1e-6f, "on its feet");
            float away = (float) Math.hypot(start.steed().x(), start.steed().z());
            assertTrue(away > 1f, "the pig comes from away: " + start.steed());
            if (side != 0) assertEquals(side, Math.signum(start.steed().x()), 0f, "from beside the track on side " + side);
            else assertTrue(start.steed().z() < -1f, "from behind");
            Frame last = null;
            for (float clock = 0f; clock <= MOUNT_SHOT; clock += 1f / FRAMES) {
                Frame f = DashCast.mount(clock, side, run, m);
                if (last != null) {
                    assertTrue(Math.hypot(f.steed().x() - last.steed().x(), f.steed().z() - last.steed().z()) < 0.3f, "trotting at " + clock);
                    assertTrue(Math.abs(f.runner().lift() - last.runner().lift()) < 0.2f, "hopping at " + clock);
                    assertTrue(most(last.runner().limbs(), f.runner().limbs()) < 0.45f, "smooth at " + clock);
                }
                last = f;
            }
            Frame seated = DashCast.mount(DashCast.TROT_TICKS, side, run, m);
            assertEquals(0f, seated.steed().x(), 1e-6f, "the pig under the runner from " + DashCast.TROT_TICKS);
            assertEquals(0f, seated.steed().z(), 1e-6f);
            assertEquals(0f, seated.steed().yaw(), 1e-6f, "facing the run's way");
            assertEquals(seatY, seated.runner().lift(), 1e-6f, "and the runner on the " + m + "'s seat");
            assertEquals(0f, most(Limbs.ride(), seated.runner().limbs()), 1e-5f, "seated");
            float peak = 0f;
            for (float clock = 0f; clock <= DashCast.TROT_TICKS; clock += 0.25f) {
                peak = Math.max(peak, DashCast.mount(clock, side, run, m).runner().lift());
            }
            assertTrue(peak > seatY + 0.2f, "a hop, up over the " + m + "'s seat: " + peak);
        }
    }

    @Test
    void thePickaxeIsPutAwayNotDropped() {
        float last = 1f;
        boolean between = false;
        for (float clock = INTRO_BOLT - 1f; clock <= INTRO_TICKS; clock += 1f / FRAMES) {
            float size = at(clock).pickaxe();
            assertTrue(size <= last + 1e-6f, "only going at " + clock);
            assertTrue(last - size < 0.4f, "a little a frame at " + clock + ": " + last + " to " + size);
            between |= size > 0.1f && size < 0.9f;
            last = size;
        }
        assertTrue(between, "it shrinks away over frames");
        assertEquals(0f, last, 0f, "gone by the run's start");
    }

    @Test
    void aSkippedIntroEasesIntoTheRun() {
        for (int tick = 0; tick < INTRO_TICKS; tick += 3) {
            Intro skipped = DashCast.intro(tick, 0.5f);
            Frame last = null;
            for (float since = 0f; since <= DashCast.SKIP_EASE + 1f; since += 1f / FRAMES) {
                Limbs live = Limbs.run(DashScene.stride(since * DashScene.DIAMOND_SPIN));
                Frame f = DashCast.skipped(skipped, live, since);
                if (since >= DashCast.SKIP_EASE) {
                    assertNull(f, "the run's own pose from " + DashCast.SKIP_EASE);
                    continue;
                }
                assertNotNull(f);
                if (since == 0f) {
                    assertEquals(0f, most(skipped.runner(), f.runner().limbs()), 1e-5f, "as the skip left it");
                    assertEquals(skipped.runnerYaw(), f.runner().yaw(), 1e-6f);
                    assertEquals(skipped.pickaxe(), f.runner().pickaxe(), 1e-6f);
                }
                if (last != null) {
                    assertTrue(Math.abs(f.runner().yaw() - last.runner().yaw()) < 0.45f, "turning smoothly at " + since);
                    assertTrue(Math.abs(f.runner().pickaxe() - last.runner().pickaxe()) < 0.4f, "the pick put away at " + since);
                }
                last = f;
            }
        }
    }

    private static Limbs zombie(DashCast.Chaser chaser) {
        return DashChasers.zombie(chaser.swing(), chaser.grab());
    }
}
