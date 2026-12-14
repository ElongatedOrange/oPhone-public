package com.elongatedorange.ophone.core.games.dash;

import static com.elongatedorange.ophone.core.games.dash.DashDirector.END_TICKS;
import static com.elongatedorange.ophone.core.games.dash.DashDirector.MOUNT_SHOT;
import static com.elongatedorange.ophone.core.games.dash.DashDirector.OFFER_EASE;
import static com.elongatedorange.ophone.core.games.dash.DashDirector.REVIVE_SHOT;
import static com.elongatedorange.ophone.core.games.dash.DashSight.CATCH_CART;
import static com.elongatedorange.ophone.core.games.dash.DashSight.CATCH_TICKS;
import static com.elongatedorange.ophone.core.games.dash.DashSight.FRAMES;
import static com.elongatedorange.ophone.core.games.dash.DashSight.cut;
import static com.elongatedorange.ophone.core.games.dash.DashSight.loadout;
import static com.elongatedorange.ophone.core.games.dash.DashSight.play;
import static com.elongatedorange.ophone.core.games.dash.DashSight.playUntilTheEnd;
import static com.elongatedorange.ophone.core.games.dash.DashSight.press;
import static com.elongatedorange.ophone.core.games.dash.DashSight.scene;
import static com.elongatedorange.ophone.core.games.dash.DashSight.withTexture;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.elongatedorange.ophone.core.games.GameShell;
import com.elongatedorange.ophone.core.games.GameShell.State;
import com.elongatedorange.ophone.core.games.dash.DashDirector.Shot;
import com.elongatedorange.ophone.core.games.dash.DashGame.Kind;
import com.elongatedorange.ophone.core.games.dash.DashGame.Obstacle;
import com.elongatedorange.ophone.core.input.GameInput;
import com.elongatedorange.ophone.core.testing.FakePhoneContext;
import com.elongatedorange.ophone.core.ui.scene.Box;
import com.elongatedorange.ophone.core.ui.scene.Camera;
import com.elongatedorange.ophone.core.ui.scene.Mat4;
import com.elongatedorange.ophone.core.ui.scene.Scene3D;
import com.elongatedorange.ophone.core.ui.scene.Vec3;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class DashAppHoldTest {
    @TempDir Path dir;
    private int opened;

    private DashApp running(List<Obstacle> course, int saddles, int totems) {
        DashApp app = new DashApp(() -> new DashGame(course, 0f, loadout(saddles, totems)));
        app.onOpen(new FakePhoneContext(dir.resolve("run" + opened++)));
        assertTrue(app.onTap(GameShell.START_X, GameShell.START_Y));
        return app;
    }

    private DashApp caught(int totems) {
        DashApp app = running(List.of(Obstacle.of(Kind.MINECART, 0, CATCH_CART)), 0, totems);
        for (int i = 0; i < CATCH_TICKS; i++) play(app);
        press(app, GameInput.LEFT);
        scene(app, 0.5f);
        press(app, GameInput.LEFT);
        assertEquals(Shot.CAUGHT, app.director().shot());
        return app;
    }

    private DashApp crashed() {
        DashApp app = running(List.of(Obstacle.of(Kind.MINECART, 1, 20f)), 0, 1);
        playUntilTheEnd(app, 100);
        assertEquals(Shot.CRASH, app.director().shot());
        return app;
    }

    private static void pausedMidShot(DashApp app, Shot shot, int into, int length, String what) {
        for (int i = 0; i < into; i++) play(app);
        assertEquals(shot, app.director().shot(), what);
        Scene3D atTheTick = scene(app, 0f);
        scene(app, 2f / 3);
        int age = app.director().age();
        float distance = app.current().distance();
        app.onPause();
        assertEquals(State.PAUSED, app.state(), what);
        Scene3D still = scene(app, 1f);
        assertSame(still, scene(app, 1f), what + ": the still is built once");
        assertTrue(still.camera().eye().minus(atTheTick.camera().eye()).length() < 1e-4f
                && still.camera().target().minus(atTheTick.camera().target()).length() < 1e-4f,
                what + ": the still is the shot's frame at the tick, " + atTheTick.camera().eye() + " not " + still.camera().eye());
        float[] runner = DashModels.bounds(withTexture(atTheTick, "skin")), stillRunner = DashModels.bounds(withTexture(still, "skin"));
        for (int k = 0; k < 6; k++) assertEquals(runner[k], stillRunner[k], 1e-4f, what + ": the runner as at the tick");
        for (int i = 0; i < 50; i++) app.tick();
        assertEquals(age, app.director().age(), what + ": the shot waits");
        assertEquals(distance, app.current().distance(), 0f, what + ": and the run");
        assertTrue(app.onTap(180f, 400f));
        assertEquals(State.PLAYING, app.state(), what);
        assertEquals(shot, app.director().shot(), what + ": the same shot goes on");
        assertEquals(age, app.director().age(), what + ": from where it was");
        Camera last = still.camera();
        int ticks = into;
        while (ticks < length) {
            for (int f = 0; f < FRAMES; f++) {
                Camera c = scene(app, f / (float) FRAMES).camera();
                assertNull(cut(last, c), what + ": after the pause, at " + app.director().age() + "+" + f);
                last = c;
            }
            app.tick();
            ticks++;
        }
        if (shot == Shot.REVIVE || shot == Shot.MOUNT) {
            assertEquals(Shot.CHASE, app.director().shot(), what + ": the shot ended when it would have");
        } else {
            assertTrue(app.current().offering() || app.current().over(), what + ": the hold ended when it would have");
        }
    }

    @Test
    void aPauseMidReviveMidMountOrMidEndingPicksTheShotUpWhereItWas() {
        DashApp revive = crashed();
        for (int i = 0; i < END_TICKS; i++) play(revive);
        press(revive, GameInput.FORWARD);
        assertEquals(Shot.REVIVE, revive.director().shot());
        pausedMidShot(revive, Shot.REVIVE, 7, REVIVE_SHOT, "the revive");

        DashApp mount = running(new ArrayList<>(), 1, 0);
        for (int i = 0; i < 90; i++) play(mount);
        press(mount, GameInput.FORWARD);
        pausedMidShot(mount, Shot.MOUNT, 5, MOUNT_SHOT, "the mount");

        pausedMidShot(crashed(), Shot.CRASH, 9, END_TICKS, "the crash's hold");
        pausedMidShot(caught(1), Shot.CAUGHT, 12, END_TICKS, "the catch's hold");
    }

    @Test
    void theChaserFallsSmoothlyThroughTheCrashsHold() {
        for (int jumpAt : new int[] {5, 6, 11}) {
            String what = "jumping at tick " + jumpAt;
            DashApp app = running(List.of(Obstacle.train(1, 6f, 2, false, false)), 0, 1);
            for (int i = 0; i < jumpAt; i++) play(app);
            press(app, GameInput.JUMP);
            playUntilTheEnd(app, 60);
            assertEquals(Shot.CRASH, app.director().shot(), what);
            List<Float> feet = new ArrayList<>();
            for (int tick = 0; tick < END_TICKS + 5; tick++) {
                for (int f = 0; f < FRAMES; f++) {
                    List<Box> zombie = withTexture(scene(app, f / (float) FRAMES), "zombie");
                    feet.add(DashModels.bounds(zombie)[1]);
                }
                app.tick();
            }
            float fell = Collections.max(feet) - feet.get(feet.size() - 1), mostTick = 0f, mostFrame = 0f;
            for (int i = 1; i < feet.size(); i++) mostFrame = Math.max(mostFrame, Math.abs(feet.get(i) - feet.get(i - 1)));
            for (int i = FRAMES; i < feet.size(); i += FRAMES) {
                mostTick = Math.max(mostTick, Math.abs(feet.get(i) - feet.get(i - FRAMES)));
            }
            assertTrue(app.current().offering(), what + ": on into the offer");
            assertTrue(fell > (jumpAt == 11 ? 0.5f : 0.25f), what + ": the chaser fell " + fell);
            int top = feet.indexOf(Collections.max(feet));
            for (int i = top + 1; i < feet.size(); i++) {
                assertTrue(feet.get(i) <= feet.get(i - 1) + 1e-5f, what + ": once falling, never back up: at frame " + i
                        + ", " + feet);
            }
            assertTrue(mostFrame <= mostTick / 2f, what + ": a frame's fall " + mostFrame + " against a tick's " + mostTick);
        }
    }

    @Test
    void theCatchShowsTheChaserGrabbingTheRunner() {
        List<String> failed = new ArrayList<>();
        for (int totems = 0; totems <= 1; totems++) {
            DashApp app = caught(totems);
            int frames = 0, hidden = 0;
            for (int tick = 0; tick < END_TICKS; tick++) {
                for (int f = 0; f < FRAMES; f++) {
                    Scene3D s = scene(app, f / (float) FRAMES);
                    if (tick < DashCast.LUNGE_TICKS) continue;
                    frames++;
                    if (headHidden(s)) hidden++;
                }
                app.tick();
            }
            if (hidden * 5 > frames) failed.add((totems > 0 ? "offered" : "over") + ": the chaser's head hidden on " + hidden + " of " + frames);
        }
        assertTrue(failed.isEmpty(), String.join("\n", failed));
    }

    private static boolean headHidden(Scene3D s) {
        List<Box> zombie = withTexture(s, "zombie"), runner = withTexture(s, "skin");
        Box head = null;
        for (Box b : zombie) if (head == null || DashSetPiecesTest.bounds(b)[4] > DashSetPiecesTest.bounds(head)[4]) head = b;
        assertNotNull(head, "the chaser is drawn");
        float[] r = DashSetPiecesTest.bounds(head);
        Vec3 eye = s.camera().eye();
        Map<Mat4, float[]> inverses = new IdentityHashMap<>();
        for (float u : new float[] {0.5f, 0.2f, 0.8f}) {
            for (float v : new float[] {0.5f, 0.2f, 0.8f}) {
                Vec3 p = new Vec3(r[0] + u * (r[3] - r[0]), r[1] + v * (r[4] - r[1]), (r[2] + r[5]) / 2);
                boolean blocked = false;
                for (Box b : runner) {
                    if (DashSetPiecesTest.crosses(b, eye, p, inverses)) {
                        blocked = true;
                        break;
                    }
                }
                if (!blocked) return false;
            }
        }
        return true;
    }

    @Test
    void aCatchWithNoTotemHoldsItsCloseUp() {
        DashApp app = caught(0);
        Vec3 close = null;
        for (int tick = 0; tick < END_TICKS; tick++) {
            for (int f = 0; f < FRAMES; f++) {
                Scene3D s = scene(app, f / (float) FRAMES);
                if (tick + f / (float) FRAMES <= END_TICKS - 1 - OFFER_EASE) close = s.camera().eye();
                else assertNotNull(close, "the close-up before the offer's ease");
                if (close != null && tick + f / (float) FRAMES > END_TICKS - 1 - OFFER_EASE) {
                    assertTrue(s.camera().eye().minus(close).length() < 1e-3f, "held at " + tick + "+" + f + ": " + s.camera().eye());
                }
            }
            app.tick();
        }
        assertEquals(State.OVER, app.state());
        assertTrue(scene(app, 0f).camera().eye().minus(close).length() < 1e-3f, "and under the over card");
        DashApp offered = caught(1);
        for (int i = 0; i < END_TICKS - 1 - OFFER_EASE; i++) play(offered);
        Vec3 before = scene(offered, 0f).camera().eye();
        for (int i = 0; i < END_TICKS; i++) play(offered);
        assertTrue(scene(offered, 0f).camera().eye().minus(before).length() > 0.5f, "offered, it draws back");
    }
}
