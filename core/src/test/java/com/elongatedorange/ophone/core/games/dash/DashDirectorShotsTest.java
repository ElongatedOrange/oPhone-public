package com.elongatedorange.ophone.core.games.dash;

import static com.elongatedorange.ophone.core.games.dash.DashDirector.BLEND;
import static com.elongatedorange.ophone.core.games.dash.DashDirector.END_TICKS;
import static com.elongatedorange.ophone.core.games.dash.DashDirector.MOUNT_SHOT;
import static com.elongatedorange.ophone.core.games.dash.DashDirector.REVIVE_SHOT;
import static com.elongatedorange.ophone.core.games.dash.DashDirectorTest.CHEST;
import static com.elongatedorange.ophone.core.games.dash.DashDirectorTest.FRAMES;
import static com.elongatedorange.ophone.core.games.dash.DashDirectorTest.assertSame;
import static com.elongatedorange.ophone.core.games.dash.DashDirectorTest.caughtFraming;
import static com.elongatedorange.ophone.core.games.dash.DashDirectorTest.chase;
import static com.elongatedorange.ophone.core.games.dash.DashDirectorTest.cut;
import static com.elongatedorange.ophone.core.games.dash.DashDirectorTest.event;
import static com.elongatedorange.ophone.core.games.dash.DashDirectorTest.framing;
import static com.elongatedorange.ophone.core.games.dash.DashDirectorTest.runTo;
import static com.elongatedorange.ophone.core.games.dash.DashDirectorTest.seen;
import static com.elongatedorange.ophone.core.games.dash.DashDirectorTest.unseen;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.elongatedorange.ophone.core.games.dash.DashDirector.Framing;
import com.elongatedorange.ophone.core.games.dash.DashDirector.Shot;
import com.elongatedorange.ophone.core.games.dash.DashGame.Event;
import com.elongatedorange.ophone.core.ui.scene.Camera;
import com.elongatedorange.ophone.core.ui.scene.Vec3;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

class DashDirectorShotsTest {
    @Test
    void crashShakesThenSettles() {
        DashDirector d = new DashDirector();
        Camera chase = chase(1, 0.5f, 0f);
        Framing f = framing(1, 0.5f, 0f);
        Camera previous = runTo(d, chase, f, 3);
        d.onEvent(event(Event.CRASH));
        d.onEvent(event(Event.CAUGHT));
        assertEquals(Shot.CRASH, d.shot());
        float shook = 0f;
        List<Camera> frames = new ArrayList<>();
        for (int tick = 0; tick < END_TICKS; tick++) {
            assertTrue(d.holdsWorld());
            for (int k = 0; k < FRAMES; k++) {
                float clock = tick + k / (float) FRAMES;
                Camera c = d.camera(k / (float) FRAMES, chase, f);
                assertNull(cut(previous, c), "tick " + tick);
                previous = c;
                frames.add(c);
                Vec3 shake = DashDirector.shake(clock);
                assertTrue(shake.length() <= DashDirector.SHAKE + 1e-5f, "a small shake: " + shake);
                if (clock >= DashDirector.SHAKE_TICKS) assertEquals(0f, shake.length(), 0f, "then none at " + clock);
                shook = Math.max(shook, shake.length());
            }
            d.tick();
        }
        assertEquals(4, DashDirector.SHAKE_TICKS);
        assertTrue(shook > DashDirector.SHAKE / 2f, "it shakes: " + shook);
        for (int i = BLEND * FRAMES + 1; i < frames.size(); i++) assertSame(frames.get(i - 1), frames.get(i), "still at frame " + i);
        Camera end = frames.get(frames.size() - 1);
        Vec3 chest = f.runner().plus(new Vec3(0f, CHEST, 0f));
        assertTrue(end.eye().minus(chest).length() < chase.eye().minus(chest).length() - 0.3f, "pushed in: " + end.eye());
        assertTrue(seen(end, chest), "on the runner");
        assertFalse(d.holdsWorld());
    }

    @Test
    void reviveEndsInsideTheInvulnerability() {
        assertTrue(REVIVE_SHOT <= DashGame.INVULN_TICKS - 10, "Ruling B: back 10 ticks before the protection ends");
        for (Event ending : new Event[] {Event.CAUGHT, Event.CRASH}) {
            for (int lane = 0; lane < 3; lane++) {
                DashDirector d = new DashDirector();
                Camera chase = chase(lane, 0.5f, 0f);
                Framing f = framing(lane, 0.5f, 0f);
                Camera previous = runTo(d, chase, f, 3);
                d.onEvent(event(ending));
                previous = runTo(d, chase, caughtFraming(lane), END_TICKS + 10);
                d.onEvent(event(Event.TOTEM));
                assertEquals(Shot.REVIVE, d.shot());
                assertFalse(d.holdsWorld(), "the world runs under the revive");
                int lastUnseen = -1;
                Vec3 chest = f.runner().plus(new Vec3(0f, CHEST, 0f));
                for (int tick = 0; tick < DashGame.INVULN_TICKS; tick++) {
                    for (int k = 0; k < FRAMES; k++) {
                        Camera c = d.camera(k / (float) FRAMES, chase, f);
                        assertNull(cut(previous, c), ending + ", lane " + lane + ", tick " + tick);
                        previous = c;
                        if (unseen(c, f.runner()) != null) lastUnseen = tick;
                        if (tick == REVIVE_SHOT / 2) {
                            assertTrue(c.eye().z() > f.runner().z() + 1f, "in front: " + c.eye());
                            assertTrue(c.eye().x() > f.runner().x() + 0.5f || c.eye().x() >= DashCamera.EYE_OUT_X - 0.5f,
                                    "on its left: " + c.eye());
                            assertTrue(c.eye().minus(chest).length() < 3.5f, "close: " + c.eye());
                            assertTrue(seen(c, chest.plus(new Vec3(0f, 0.8f, 0f))), "the totem held up in view");
                        }
                    }
                    d.tick();
                    if (tick + 1 == REVIVE_SHOT) {
                        assertEquals(Shot.CHASE, d.shot(), "the revive ends after REVIVE_SHOT");
                        assertSame(chase, d.camera(0f, chase, f), "back on the chase");
                    }
                }
                assertTrue(lastUnseen < DashGame.INVULN_TICKS - 10,
                        ending + ", lane " + lane + ": the runner and its lane are back in view by tick " + (lastUnseen + 1));
            }
        }
    }

    @Test
    void mountIsASideShot() {
        for (int lane = 0; lane < 3; lane++) {
            DashDirector d = new DashDirector();
            Camera chase = chase(lane, 0.6f, 0f);
            Framing f = framing(lane, 0.6f, 0f);
            Camera previous = runTo(d, chase, f, 3);
            d.onEvent(event(Event.MOUNT));
            assertEquals(Shot.MOUNT, d.shot());
            assertFalse(d.holdsWorld());
            float widest = 0f;
            for (int tick = 0; tick < MOUNT_SHOT; tick++) {
                for (int k = 0; k < FRAMES; k++) {
                    Camera c = d.camera(k / (float) FRAMES, chase, f);
                    assertNull(cut(previous, c), "lane " + lane + ", tick " + tick);
                    previous = c;
                    widest = Math.max(widest, Math.abs(c.eye().x() - f.runner().x()));
                    if (tick == MOUNT_SHOT / 2) {
                        assertTrue(Math.abs(c.eye().x() - f.runner().x()) >= 2f, "beside the runner: " + c.eye());
                        assertTrue(Math.abs(c.eye().x()) <= DashCamera.EYE_OUT_X + 1e-4f, "inside the track: " + c.eye());
                    }
                }
                d.tick();
            }
            assertTrue(widest >= 2f, "a side shot: " + widest);
            assertEquals(Shot.CHASE, d.shot(), "it ends after MOUNT_SHOT");
            assertSame(chase, d.camera(0f, chase, f), "back on the chase");
        }
    }

    @Test
    void theReviveIsBackSoonerAtHighSpeed() {
        for (float speed = DashGame.START_SPEED; speed <= DashGame.MAX_SPEED_AFTER_NETHER + 1e-4f; speed += 0.05f) {
            float back = DashDirector.reviveBack(speed);
            float covered = Math.max(DashGame.REVIVE_CLEAR / speed, DashGame.INVULN_TICKS);
            assertTrue(back <= REVIVE_SHOT, "at " + speed);
            assertTrue(covered - back >= DashDirector.REACTION_TICKS, "at " + speed + ": back by " + back);
            assertTrue(back >= BLEND, "a blend's worth of close-up at " + speed + ": " + back);
        }
        assertEquals(REVIVE_SHOT, DashDirector.reviveBack(DashGame.START_SPEED), 0f, "the full shot at the start");
    }
}
