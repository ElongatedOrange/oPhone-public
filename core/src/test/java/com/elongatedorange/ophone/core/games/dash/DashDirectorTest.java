package com.elongatedorange.ophone.core.games.dash;

import static com.elongatedorange.ophone.core.games.dash.DashDirector.BLEND;
import static com.elongatedorange.ophone.core.games.dash.DashDirector.END_TICKS;
import static com.elongatedorange.ophone.core.games.dash.DashDirector.INTRO_TICKS;
import static com.elongatedorange.ophone.core.games.dash.DashDirector.MAX_EYE_STEP;
import static com.elongatedorange.ophone.core.games.dash.DashDirector.MAX_FOV_STEP;
import static com.elongatedorange.ophone.core.games.dash.DashDirector.MAX_TURN;
import static com.elongatedorange.ophone.core.games.dash.DashDirector.MOUNT_SHOT;
import static com.elongatedorange.ophone.core.games.dash.DashDirector.REVIVE_SHOT;
import static com.elongatedorange.ophone.core.games.dash.DashDirector.SKIP_BLEND;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.elongatedorange.ophone.core.games.GameShell;
import com.elongatedorange.ophone.core.games.dash.DashDirector.Framing;
import com.elongatedorange.ophone.core.games.dash.DashDirector.Shot;
import com.elongatedorange.ophone.core.games.dash.DashGame.Event;
import com.elongatedorange.ophone.core.games.dash.DashGame.GameEvent;
import com.elongatedorange.ophone.core.games.dash.DashGame.Kind;
import com.elongatedorange.ophone.core.games.dash.DashGame.Obstacle;
import com.elongatedorange.ophone.core.testing.FakePhoneContext;
import com.elongatedorange.ophone.core.testing.RecordingCanvas;
import com.elongatedorange.ophone.core.ui.Theme;
import com.elongatedorange.ophone.core.ui.scene.Camera;
import com.elongatedorange.ophone.core.ui.scene.Vec3;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class DashDirectorTest {
    private static final float ASPECT = (float) Theme.SCREEN_W / Theme.SCREEN_H;
    private static final float START = DashGame.START_SPEED;
    static final float CHEST = 1.1f, HEAD = 1.9f;
    static final int FRAMES = 3;

    @TempDir Path dir;

    static GameEvent event(Event e) {
        return new GameEvent(e, null);
    }

    static float laneX(float lane) {
        return DashScene.laneX(lane);
    }

    static Camera chase(float lane, float speed, float flight) {
        float levelY = DashGame.FLIGHT_Y * flight;
        return DashCamera.chase(laneX(lane), 0f, levelY, 0f, flight, 0f, 0f, Float.POSITIVE_INFINITY,
                DashDirector.chaseFov(speed, flight));
    }

    static Framing framing(float lane, float speed, float flight) {
        float y = DashGame.FLIGHT_Y * flight;
        return new Framing(new Vec3(laneX(lane), y, 0f), new Vec3(laneX(lane), 0f, -DashGame.CHASE_FAR), speed, flight);
    }

    static Vec3 look(Camera c) {
        return c.target().minus(c.eye()).normalized();
    }

    static float turn(Camera a, Camera b) {
        float dot = Math.max(-1f, Math.min(1f, look(a).dot(look(b))));
        return (float) Math.toDegrees(Math.acos(dot));
    }

    static boolean seen(Camera c, Vec3 p) {
        Vec3 view = c.view().transformPoint(p);
        if (view.z() >= -c.near()) return false;
        Vec3 s = c.project(p, ASPECT);
        return s.x() >= 0f && s.x() <= 1f && s.y() >= 0f && s.y() <= 1f;
    }

    static String unseen(Camera c, Vec3 runner) {
        return unseen(c, runner, 0f);
    }

    private static String unseen(Camera c, Vec3 runner, float laneY) {
        List<String> missing = new ArrayList<>();
        for (float up : new float[] {0f, CHEST, HEAD}) {
            Vec3 p = runner.plus(new Vec3(0f, up, 0f));
            if (!seen(c, p)) missing.add("runner+" + up);
        }
        for (float z = 1f; z <= 20f; z += 1f) {
            Vec3 p = new Vec3(runner.x(), laneY, runner.z() + z);
            if (!seen(c, p)) missing.add("lane@" + z);
        }
        return missing.isEmpty() ? null : String.join(", ", missing) + " from " + c.eye() + " to " + c.target() + " fov "
                + c.fovYDegrees();
    }

    static String cut(Camera a, Camera b) {
        float step = b.eye().minus(a.eye()).length(), turn = turn(a, b), fov = Math.abs(b.fovYDegrees() - a.fovYDegrees());
        if (step <= MAX_EYE_STEP + 1e-4f && turn <= MAX_TURN + 1e-3f && fov <= MAX_FOV_STEP + 1e-4f) return null;
        return "eye step " + step + ", turn " + turn + ", fov step " + fov + ": " + a + " -> " + b;
    }

    static void assertSame(Camera expected, Camera actual, String what) {
        assertEquals(0f, actual.eye().minus(expected.eye()).length(), 1e-4f, what + ": eye " + actual.eye() + " vs " + expected.eye());
        assertEquals(0f, turn(expected, actual), 0.05f, what + ": look");
        assertEquals(expected.fovYDegrees(), actual.fovYDegrees(), 1e-4f, what + ": fov");
    }

    @Test
    void chaseFovWidensWithSpeed() {
        assertEquals(DashDirector.FOV_SLOW, DashDirector.chaseFov(START, 0f), 1e-4f);
        assertEquals(DashDirector.FOV_FAST, DashDirector.chaseFov(DashGame.MAX_SPEED_AFTER_NETHER, 0f), 1e-4f);
        assertEquals((DashDirector.FOV_SLOW + DashDirector.FOV_FAST) / 2f,
                DashDirector.chaseFov((START + DashGame.MAX_SPEED_AFTER_NETHER) / 2f, 0f), 1e-3f, "linear between");
        float last = 0f;
        for (float s = START; s <= DashGame.MAX_SPEED_AFTER_NETHER + 1e-4f; s += DashGame.SPEED_STEP) {
            float fov = DashDirector.chaseFov(s, 0f);
            assertTrue(fov >= last, "wider with speed at " + s);
            assertTrue(fov - last <= MAX_FOV_STEP || last == 0f, "a speed step never cuts the fov");
            last = fov;
        }
        assertEquals(DashDirector.FOV_SLOW, drawnFov(0f), 1e-4f, "the start's chase is unchanged");
        float fastAt = (DashGame.MAX_SPEED - START) / DashGame.SPEED_STEP * DashGame.SPEED_STEP_DISTANCE;
        assertEquals(DashDirector.chaseFov(DashGame.MAX_SPEED, 0f), drawnFov(fastAt), 1e-4f, "the fast chase is wider");
        assertTrue(drawnFov(fastAt) > DashDirector.FOV_SLOW + 5f);
    }

    private float drawnFov(float start) {
        DashApp app = new DashApp(() -> new DashGame(List.of(), start));
        app.onOpen(new FakePhoneContext(dir.resolve("fov" + start)));
        assertTrue(app.onTap(GameShell.START_X, GameShell.START_Y));
        for (int i = 0; i < 3; i++) app.tick();
        RecordingCanvas c = new RecordingCanvas();
        app.draw(c, 0.5f);
        return c.scenes().get(0).camera().fovYDegrees();
    }

    @Test
    void flightWidensTheFov() {
        for (float s : new float[] {START, 0.6f, DashGame.MAX_SPEED_AFTER_NETHER}) {
            assertEquals(DashDirector.chaseFov(s, 0f) + DashDirector.FOV_FLIGHT, DashDirector.chaseFov(s, 1f), 1e-4f);
            assertEquals(DashDirector.chaseFov(s, 0f) + DashDirector.FOV_FLIGHT / 2f, DashDirector.chaseFov(s, 0.5f), 1e-4f);
        }
        Camera ground = DashCamera.chase(0f, 0f, 0f, 0f, 0f, 0f, 0f, Float.POSITIVE_INFINITY, DashDirector.chaseFov(START, 0f));
        Camera flying = DashCamera.chase(0f, 0f, 0f, 0f, 1f, 0f, 0f, Float.POSITIVE_INFINITY, DashDirector.chaseFov(START, 1f));
        assertTrue(flying.eye().y() > ground.eye().y() + 3f, "higher: " + flying.eye() + " vs " + ground.eye());
        assertTrue(flying.eye().z() < ground.eye().z() - 1f, "further back: " + flying.eye() + " vs " + ground.eye());
        assertTrue(flying.fovYDegrees() > ground.fovYDegrees(), "wider");
        DashDirector d = new DashDirector();
        d.onEvent(new GameEvent(Event.POWER_START, PowerUp.ELYTRA));
        assertEquals(Shot.CHASE, d.shot());
        assertSame(flying, d.camera(0f, flying, framing(1, START, 1f)), "the flight's camera is the chase's");
    }

    private static Framing introFraming(float clock) {
        int tick = (int) Math.floor(clock);
        return DashCast.intro(tick, clock - tick).framing(START);
    }

    private static Camera startChase() {
        return DashCamera.chase(laneX(1), 0f, 0f, 0f, 0f, 1f, 0f, DashWorld.TUNNEL_COVER, DashDirector.chaseFov(START, 0f));
    }

    @Test
    void introFramesTheRunnerFromTheFrontThenSwingsBehind() {
        DashDirector d = new DashDirector();
        d.startIntro();
        Camera chase = startChase();
        Camera previous = null;
        for (int tick = 0; tick < INTRO_TICKS; tick++) {
            assertEquals(Shot.INTRO, d.shot(), "tick " + tick);
            assertTrue(d.holdsWorld(), "the intro holds the world at tick " + tick);
            for (int f = 0; f < FRAMES; f++) {
                float t = f / (float) FRAMES, clock = tick + t;
                Framing fr = introFraming(clock);
                Camera c = d.camera(t, chase, fr);
                Vec3 runner = fr.runner(), chest = runner.plus(new Vec3(0f, CHEST, 0f));
                if (previous != null) assertNull(cut(previous, c), "the intro at " + clock);
                previous = c;
                if (clock <= DashDirector.INTRO_MINE) {
                    assertTrue(c.eye().z() > runner.z() + 1.5f, "ahead of the runner at " + clock + ": " + c.eye());
                    assertTrue(look(c).z() < 0f, "looking back at " + clock);
                    assertTrue(seen(c, chest) && seen(c, runner.plus(new Vec3(0f, HEAD, 0f))), "the runner in view at " + clock);
                }
                if (clock >= DashDirector.INTRO_CHASER_TO && clock <= DashDirector.INTRO_LOOK_TO) {
                    assertTrue(seen(c, chest), "the runner in view at " + clock);
                    assertTrue(seen(c, fr.chaser().plus(new Vec3(0f, CHEST, 0f))), "the chaser in view at " + clock + ": " + c);
                    assertTrue(c.eye().z() > runner.z(), "still ahead at " + clock);
                }
                if (clock >= DashDirector.INTRO_BOLT) {
                    Vec3 off = c.eye().minus(chest);
                    assertTrue(new Vec3(off.x(), 0f, off.z()).length() > 1f, "clear of the runner at " + clock + ": " + c.eye());
                }
            }
            d.tick();
        }
        float mid = (DashDirector.INTRO_BOLT + INTRO_TICKS) / 2f;
        DashDirector again = new DashDirector();
        again.startIntro();
        for (int i = 0; i < (int) mid; i++) again.tick();
        Camera half = again.camera(mid - (int) mid, chase, introFraming(mid));
        assertTrue(half.eye().z() < introFraming(mid).runner().z() + 2.5f && half.eye().z() > chase.eye().z(),
                "half way round: " + half.eye());
        assertEquals(Shot.CHASE, d.shot());
        assertFalse(d.holdsWorld());
        Camera end = d.camera(0f, chase, introFraming(INTRO_TICKS));
        assertSame(chase, end, "the intro's end");
        assertNull(cut(previous, end), "into the chase");
    }

    @Test
    void skipBlendsToTheChaseInSkipBlend() {
        assertTrue(SKIP_BLEND >= 8 && SKIP_BLEND <= 12, "Ruling D: " + SKIP_BLEND);
        Camera chase = startChase();
        Framing running = framing(1, START, 0f);
        for (int at = 0; at < INTRO_TICKS; at += 3) {
            DashDirector d = new DashDirector();
            d.startIntro();
            Camera previous = null;
            for (int tick = 0; tick < at; tick++) {
                for (int f = 0; f < FRAMES; f++) previous = d.camera(f / (float) FRAMES, chase, introFraming(tick + f / (float) FRAMES));
                d.tick();
            }
            d.skip();
            assertFalse(d.holdsWorld(), "the world starts at once");
            assertEquals(Shot.CHASE, d.shot());
            for (int tick = 0; tick <= SKIP_BLEND; tick++) {
                for (int f = 0; f < FRAMES; f++) {
                    Camera c = d.camera(f / (float) FRAMES, chase, running);
                    if (previous != null) assertNull(cut(previous, c), "skipped at " + at + ", blend tick " + tick + "+" + f);
                    previous = c;
                    if (tick == SKIP_BLEND) {
                        assertSame(chase, c, "the chase after the skip blend");
                    } else if (at > 0 && tick < SKIP_BLEND - 1) {
                        assertTrue(c.eye().minus(chase.eye()).length() > 1e-3f, "still blending at " + tick);
                    }
                }
                d.tick();
            }
        }
        float reach = SKIP_BLEND * START + 20f;
        for (long seed = 1; seed <= 200; seed++) {
            DashGame game = new DashGame(seed);
            for (Obstacle o : game.visible()) {
                if (o.kind() == Kind.DIAMOND || o.kind() == Kind.POWER_UP) continue;
                assertTrue(o.z() > reach, "seed " + seed + ": " + o + " within the skip blend's reach " + reach);
            }
        }
    }

    static Camera runTo(DashDirector d, Camera chase, Framing f, int ticks) {
        Camera c = null;
        for (int i = 0; i < ticks; i++) {
            for (int k = 0; k < FRAMES; k++) c = d.camera(k / (float) FRAMES, chase, f);
            d.tick();
        }
        return c;
    }

    static Framing caughtFraming(float lane) {
        return new Framing(new Vec3(laneX(lane), 0f, 0f), new Vec3(laneX(lane), 0f, -0.6f), 0.5f, 0f);
    }

    @Test
    void caughtFacesTheRunnerFromAhead() {
        for (int lane = 0; lane < 3; lane++) {
            DashDirector d = new DashDirector();
            Camera chase = DashCamera.chase(laneX(lane), 0f, 0f, 0f, 0f, 1f, 0f, Float.POSITIVE_INFINITY,
                    DashDirector.chaseFov(0.5f, 0f));
            Framing f = caughtFraming(lane);
            Camera previous = runTo(d, chase, f, 5);
            d.onEvent(event(Event.CAUGHT));
            d.onEvent(event(Event.OFFER));
            assertEquals(Shot.CAUGHT, d.shot());
            Vec3 chest = f.runner().plus(new Vec3(0f, CHEST, 0f));
            Camera close = null;
            for (int tick = 0; tick < END_TICKS; tick++) {
                assertTrue(d.holdsWorld(), "held at " + tick);
                for (int k = 0; k < FRAMES; k++) {
                    Camera c = d.camera(k / (float) FRAMES, chase, f);
                    assertNull(cut(previous, c), "lane " + lane + ", tick " + tick);
                    previous = c;
                    if (tick == END_TICKS - 1 - DashDirector.OFFER_EASE && k == 0) close = c;
                    if (tick == BLEND / 2) {
                        Vec3 off = c.eye().minus(chest);
                        assertTrue(new Vec3(off.x(), 0f, off.z()).length() > 1f, "whipping round clear of the runner: " + c.eye());
                    }
                }
                d.tick();
            }
            assertFalse(d.holdsWorld(), "the hold ends after END_TICKS");
            assertEquals(f.runner().z() + DashDirector.CAUGHT_AHEAD, close.eye().z(), 0.05f, "3 ahead: " + close.eye());
            assertTrue(look(close).z() < -0.5f, "facing the runner: " + look(close));
            assertTrue(seen(close, chest) && seen(close, f.runner().plus(new Vec3(0f, HEAD, 0f))), "the runner in view");
            assertTrue(seen(close, f.chaser().plus(new Vec3(0f, CHEST, 0f))), "the chaser lunging in view");
            Camera end = d.camera(0f, chase, f);
            assertTrue(end.eye().z() >= close.eye().z() - 1e-3f, "no nearer: " + end.eye());
            assertTrue(look(end).z() < -0.5f, "facing the runner: " + look(end));
            float cardBottom = (DashHud.OFFER_CARD.y() + DashHud.OFFER_CARD.h()) / Theme.SCREEN_H;
            for (float up : new float[] {0f, CHEST, HEAD}) {
                Vec3 at = end.project(f.runner().plus(new Vec3(0f, up, 0f)), ASPECT);
                assertTrue(at.y() > cardBottom && at.y() < 1f && at.x() > 0f && at.x() < 1f, "below the card at " + up + ": " + at);
            }
            assertTrue(Math.abs(end.eye().x()) <= DashCamera.EYE_OUT_X + 1e-4f, "inside the track: " + end.eye());
            runTo(d, chase, f, 40);
            assertSame(end, d.camera(0.5f, chase, f), "still under the card");
        }
    }

    @Test
    void aCatchUnderCoverWithSomethingAheadKeepsItsEyeClear() {
        float cover = DashWorld.TUNNEL_COVER;
        float cardBottom = (DashHud.OFFER_CARD.y() + DashHud.OFFER_CARD.h()) / Theme.SCREEN_H;
        List<String> failed = new ArrayList<>();
        int framed = 0, held = 0;
        for (int lane = 0; lane < 3; lane++) {
            float x = laneX(lane);
            Vec3 r = new Vec3(x, 0f, 0f);
            for (String kind : new String[] {"beam", "train", "cart"}) {
                for (float z = 2.5f; z <= 8f; z += 0.5f) {
                    float[] b = switch (kind) {
                        case "beam" -> new float[] {x - DashCamera.BEAM_HALF_X, 0f, z - DashCamera.BEAM_HALF_Z,
                                x + DashCamera.BEAM_HALF_X, DashCamera.BEAM_HIGH, z + DashCamera.BEAM_HALF_Z};
                        case "train" -> new float[] {x - 0.6f, 0f, z, x + 0.6f, DashGame.ROOF_Y, z + 8f};
                        default -> new float[] {x - 0.6f, 0f, z - DashGame.MINECART_HALF_LENGTH, x + 0.6f,
                                DashGame.WALL_TOP, z + DashGame.MINECART_HALF_LENGTH};
                    };
                    String what = kind + " " + z + " ahead in lane " + lane;
                    DashDirector d = new DashDirector();
                    Camera chase = DashCamera.chase(x, 0f, 0f, 0f, 0f, 1f, 0f, cover, DashDirector.chaseFov(START, 0f));
                    Framing f = new Framing(r, new Vec3(x, 0f, -0.6f), START, 0f, List.of(b));
                    runTo(d, chase, f, 5);
                    d.onEvent(event(Event.CAUGHT));
                    Camera close = null, last = null;
                    for (int tick = 0; tick <= END_TICKS; tick++) {
                        for (int k = 0; k < FRAMES; k++) {
                            Camera c = d.camera(k / (float) FRAMES, chase, f);
                            Vec3 e = c.eye();
                            if (inBox(b, e)) failed.add(what + ": the eye in it at " + tick + "+" + k + ": " + e);
                            if (e.y() >= cover) failed.add(what + ": the eye in the roof at " + tick + "+" + k + ": " + e);
                            if (tick == END_TICKS - 2 - DashDirector.OFFER_EASE && k == 0) close = c;
                            if (tick == END_TICKS - 1 && k == FRAMES - 1) last = c;
                        }
                        if (tick < END_TICKS) d.tick();
                    }
                    Camera under = d.camera(0f, chase, f);
                    for (Camera c : new Camera[] {last, under}) {
                        if (!chestSeen(c, r, b)) failed.add(what + ": the chest hidden from " + c.eye());
                    }
                    if (under.eye().minus(close.eye()).length() < 1e-3f) {
                        held++;
                        continue;
                    }
                    framed++;
                    for (float up : new float[] {0f, CHEST, HEAD}) {
                        Vec3 at = under.project(r.plus(new Vec3(0f, up, 0f)), ASPECT);
                        if (!(at.y() > cardBottom && at.y() < 1f && at.x() > 0f && at.x() < 1f)) {
                            failed.add(what + ": framed, but the runner+" + up + " not below the card: " + at);
                        }
                    }
                }
            }
        }
        assertTrue(failed.isEmpty(), failed.size() + " failed:\n" + String.join("\n", failed.subList(0, Math.min(40, failed.size()))));
        System.out.println("under cover with something ahead: " + framed + " framed below the card, " + held + " held the close-up");
    }

    private static boolean inBox(float[] b, Vec3 p) {
        return p.x() > b[0] && p.x() < b[3] && p.y() > b[1] && p.y() < b[4] && p.z() > b[2] && p.z() < b[5];
    }

    private static boolean chestSeen(Camera c, Vec3 r, float[] b) {
        for (float dx = -0.25f; dx <= 0.26f; dx += 0.25f) {
            for (float dy = -0.25f; dy <= 0.26f; dy += 0.25f) {
                Vec3 p = r.plus(new Vec3(dx, CHEST + dy, 0f));
                if (!seen(c, p)) continue;
                boolean hidden = false;
                for (int k = 1; k < 200 && !hidden; k++) {
                    float t = k / 200f;
                    hidden = inBox(b, c.eye().plus(p.minus(c.eye()).times(t)));
                }
                if (!hidden) return true;
            }
        }
        return false;
    }

    @Test
    void aNewShotDuringABlendStartsFromTheBlendedCamera() {
        DashDirector d = new DashDirector();
        Camera chase = chase(1, 0.5f, 0f);
        Framing f = framing(1, 0.5f, 0f);
        runTo(d, chase, f, 2);
        d.onEvent(event(Event.TOTEM));
        runTo(d, chase, f, REVIVE_SHOT - BLEND / 2 - 1);
        Camera blended = d.camera(2f / 3f, chase, f);
        d.tick();
        assertEquals(Shot.REVIVE, d.shot());
        d.onEvent(event(Event.MOUNT));
        assertEquals(Shot.MOUNT, d.shot());
        Camera first = d.camera(0f, chase, f);
        assertSame(blended, first, "the mount starts from the blended camera");
        assertTrue(first.eye().minus(chase.eye()).length() > 0.1f, "which is not the chase");
        Camera previous = first;
        for (int tick = 0; tick < MOUNT_SHOT; tick++) {
            for (int k = tick == 0 ? 1 : 0; k < FRAMES; k++) {
                Camera c = d.camera(k / (float) FRAMES, chase, f);
                assertNull(cut(previous, c), "tick " + tick);
                previous = c;
            }
            d.tick();
        }
        d.onEvent(event(Event.MOUNT));
        runTo(d, chase, f, 2);
        Camera mounting = d.camera(1f / 3f, chase, f);
        d.onEvent(event(Event.TOTEM));
        assertSame(mounting, d.camera(0f, chase, f), "the revive starts from the mount's blended camera");
    }

    @Test
    void holdsWorldOnlyForIntroAndEnding() {
        DashDirector d = new DashDirector();
        Camera chase = chase(1, START, 0f);
        Framing f = framing(1, START, 0f);
        assertFalse(d.holdsWorld(), "a new director chases");
        d.startIntro();
        assertTrue(d.holdsWorld());
        runTo(d, chase, f, INTRO_TICKS - 1);
        assertTrue(d.holdsWorld());
        runTo(d, chase, f, 1);
        assertFalse(d.holdsWorld(), "the intro ends");
        d.onEvent(event(Event.MOUNT));
        assertFalse(d.holdsWorld(), "the mount is shot while the world runs");
        runTo(d, chase, f, 5);
        d.onEvent(event(Event.TOTEM));
        assertFalse(d.holdsWorld(), "so is the revive");
        for (Event other : Event.values()) {
            if (other == Event.CRASH || other == Event.CAUGHT || other == Event.OFFER) continue;
            d.onEvent(event(other));
            assertFalse(d.holdsWorld(), other + " holds nothing");
        }
        d.onEvent(event(Event.OFFER));
        assertTrue(d.holdsWorld());
        assertEquals(Shot.CRASH, d.shot());
        runTo(d, chase, f, END_TICKS - 1);
        assertTrue(d.holdsWorld());
        runTo(d, chase, f, 1);
        assertFalse(d.holdsWorld(), "the ending's hold is END_TICKS");
        d.onEvent(event(Event.CRASH));
        assertFalse(d.holdsWorld());
        d.startIntro();
        runTo(d, chase, f, 7);
        d.skip();
        assertFalse(d.holdsWorld());
        d.skip();
        assertFalse(d.holdsWorld());
        DashDirector first = new DashDirector();
        first.startIntro();
        first.skip();
        assertFalse(first.holdsWorld());
        assertSame(chase, first.camera(0f, chase, f), "straight on the chase");
        DashDirector paused = new DashDirector();
        paused.startIntro();
        runTo(paused, chase, f, 10);
        Camera before = paused.camera(0.5f, chase, introFraming(10.5f));
        assertSame(before, paused.camera(0.5f, chase, introFraming(10.5f)), "a frame is the same while paused");
        assertTrue(paused.holdsWorld());
    }

    @Test
    void theRunnerStaysInViewWhileTheWorldMoves() {
        int checked = 0;
        for (float lane = 0f; lane <= 2f; lane += 0.25f) {
            for (float flight : new float[] {0f, 0.5f, 1f}) {
                for (float jump : new float[] {0f, DashGame.JUMP_PEAK, DashGame.LEAP_PEAK}) {
                    for (float level : new float[] {0f, DashGame.ROOF_Y}) {
                        for (float speed : new float[] {START, DashGame.MAX_SPEED_AFTER_NETHER}) {
                            for (float near : new float[] {0f, 1f}) {
                                for (float cover : new float[] {Float.POSITIVE_INFINITY, DashWorld.TUNNEL_COVER}) {
                                    if (flight > 0f && (jump > 0f || level > 0f || cover < Float.POSITIVE_INFINITY)) continue;
                                    float y = flight > 0f ? DashGame.FLIGHT_Y * flight : level;
                                    for (float lift : new float[] {0f, 1f}) {
                                        Camera c = DashCamera.chase(laneX(lane), 0f, y, jump, flight, near, lift, cover,
                                                DashDirector.chaseFov(speed, flight));
                                        String miss = unseen(c, new Vec3(laneX(lane), y + jump, 0f), flight > 0f ? 0f : level);
                                        assertNull(miss, "the chase in lane " + lane + ", flight " + flight
                                                + ", jump " + jump + ", level " + level + ", cover " + cover + ": " + miss);
                                        checked++;
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
        for (int lane = 0; lane < 3; lane++) {
            for (float speed : new float[] {START, 0.6f, DashGame.MAX_SPEED_AFTER_NETHER}) {
                DashDirector d = new DashDirector();
                Camera chase = chase(lane, speed, 0f);
                Framing f = framing(lane, speed, 0f);
                runTo(d, chase, f, 2);
                d.onEvent(event(Event.MOUNT));
                for (int tick = 0; tick <= MOUNT_SHOT; tick++) {
                    for (int k = 0; k < FRAMES; k++) {
                        Camera c = d.camera(k / (float) FRAMES, chase, f);
                        String miss = unseen(c, f.runner());
                        assertNull(miss, "the mount in lane " + lane + " at " + speed + ", tick " + tick + "+" + k + ": " + miss);
                        checked++;
                    }
                    d.tick();
                }
            }
        }
        assertTrue(checked > 1_400, "frames checked: " + checked);
    }

    private static final class Run {
        float lane = 1f, prevLane = 1f, toLane = 1f, flight, prevFlight, speed = START;
        float near = 1f, prevNear = 1f;
        float lift, prevLift, toLift;
        int flying = -1;

        void tick() {
            prevLane = lane;
            lane += Math.max(-0.5f, Math.min(0.5f, toLane - lane));
            prevFlight = flight;
            if (flying >= 0) {
                flying++;
                int glideFrom = DashGame.RISE_TICKS + 40;
                if (flying <= DashGame.RISE_TICKS) flight = flying / (float) DashGame.RISE_TICKS;
                else if (flying <= glideFrom) flight = 1f;
                else flight = Math.max(0f, 1f - (flying - glideFrom) / (float) DashGame.GLIDE_TICKS);
                if (flight == 0f && flying > glideFrom) flying = -1;
            }
            speed = Math.min(DashGame.MAX_SPEED_AFTER_NETHER, speed + 0.002f);
            prevNear = near;
            near = Math.max(0f, near - 0.1f);
            prevLift = lift;
            lift += Math.max(-DashApp.BEAM_RATE, Math.min(DashApp.BEAM_RATE, toLift - lift));
        }

        float lane(float t) { return prevLane + (lane - prevLane) * t; }

        float flight(float t) { return prevFlight + (flight - prevFlight) * t; }

        Camera chase(float t) {
            float fl = flight(t);
            return DashCamera.chase(laneX(lane(t)), 0f, DashGame.FLIGHT_Y * fl, 0f, fl, prevNear + (near - prevNear) * t,
                    prevLift + (lift - prevLift) * t, Float.POSITIVE_INFINITY,
                    DashDirector.chaseFov(speed, fl));
        }

        Framing framing(float t) {
            float fl = flight(t);
            return new Framing(new Vec3(laneX(lane(t)), DashGame.FLIGHT_Y * fl, 0f),
                    new Vec3(laneX(lane(t)), 0f, -DashGame.CHASE_FAR), speed, fl);
        }
    }

    @Test
    void noHardCuts() {
        for (int skipAt : new int[] {-1, 0, 1, 12, 25, 33, 41, 49}) {
            DashDirector d = new DashDirector();
            Run run = new Run();
            Camera[] previous = {null};
            int[] frames = {0};
            Camera intro = startChase();
            d.startIntro();
            for (int tick = 0; tick < INTRO_TICKS && d.shot() == Shot.INTRO; tick++) {
                if (tick == skipAt) {
                    d.skip();
                    break;
                }
                for (int k = 0; k < FRAMES; k++) {
                    float t = k / (float) FRAMES;
                    Camera c = d.camera(t, intro, introFraming(tick + t));
                    if (previous[0] != null) assertNull(cut(previous[0], c), "skip " + skipAt + ": the intro at " + (tick + t));
                    previous[0] = c;
                }
                d.tick();
            }
            String[] script = new String[600];
            script[8] = "left";
            script[20] = "beam";
            script[30] = "mount";
            script[44] = "past";
            script[60] = "beam";
            script[72] = "past";
            script[36] = "right";
            script[40] = "right";
            script[90] = "caught";
            script[90 + END_TICKS + 15] = "totem";
            script[90 + END_TICKS + 15 + 10] = "mount";
            script[150] = "beam";
            script[166] = "past";
            script[200] = "fly";
            script[215] = "left";
            script[230] = "totem";
            script[330] = "crash";
            boolean held = false;
            int heldTicks = 0;
            for (int tick = 0; tick < 400; tick++) {
                String what = script[tick];
                if (what != null) {
                    switch (what) {
                        case "left" -> run.toLane = Math.max(0f, run.toLane - 1f);
                        case "right" -> run.toLane = Math.min(2f, run.toLane + 1f);
                        case "mount" -> d.onEvent(event(Event.MOUNT));
                        case "caught" -> {
                            d.onEvent(event(Event.CAUGHT));
                            d.onEvent(event(Event.OFFER));
                        }
                        case "totem" -> d.onEvent(event(Event.TOTEM));
                        case "fly" -> {
                            run.flying = 0;
                            d.onEvent(new GameEvent(Event.POWER_START, PowerUp.ELYTRA));
                        }
                        case "crash" -> d.onEvent(event(Event.CRASH));
                        case "beam" -> run.toLift = 1f;
                        case "past" -> run.toLift = 0f;
                        default -> throw new AssertionError(what);
                    }
                }
                for (int k = 0; k < FRAMES; k++) {
                    float t = held ? 1f : k / (float) FRAMES;
                    Camera c = d.camera(k / (float) FRAMES, run.chase(t), run.framing(t));
                    if (previous[0] != null) {
                        assertNull(cut(previous[0], c), "skip " + skipAt + ": tick " + tick + "+" + k + " (" + d.shot() + ")");
                    }
                    previous[0] = c;
                    frames[0]++;
                }
                held = d.holdsWorld() || (d.shot() == Shot.CAUGHT || d.shot() == Shot.CRASH);
                if (d.shot() == Shot.CAUGHT || d.shot() == Shot.CRASH) heldTicks++;
                d.tick();
                if (!held) run.tick();
            }
            assertTrue(heldTicks >= 2 * END_TICKS, "both endings played: " + heldTicks);
            assertNotNull(previous[0]);
            assertTrue(frames[0] >= 1200);
        }
    }
}
