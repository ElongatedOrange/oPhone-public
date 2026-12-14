package com.elongatedorange.ophone.core.games.dash;

import static com.elongatedorange.ophone.core.games.dash.DashDirector.END_TICKS;
import static com.elongatedorange.ophone.core.games.dash.DashDirector.MAX_EYE_STEP;
import static com.elongatedorange.ophone.core.games.dash.DashSight.FRAMES;
import static com.elongatedorange.ophone.core.games.dash.DashSight.loadout;
import static com.elongatedorange.ophone.core.games.dash.DashSight.offerShown;
import static com.elongatedorange.ophone.core.games.dash.DashSight.press;
import static com.elongatedorange.ophone.core.games.dash.DashSight.scene;
import static com.elongatedorange.ophone.core.games.dash.DashSight.withTexture;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.elongatedorange.ophone.core.games.GameShell;
import com.elongatedorange.ophone.core.games.dash.DashDirector.Shot;
import com.elongatedorange.ophone.core.games.dash.DashGame.Kind;
import com.elongatedorange.ophone.core.games.dash.DashGame.Obstacle;
import com.elongatedorange.ophone.core.input.GameInput;
import com.elongatedorange.ophone.core.testing.FakePhoneContext;
import com.elongatedorange.ophone.core.ui.scene.Box;
import com.elongatedorange.ophone.core.ui.scene.Scene3D;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class DashAppScrollTest {
    @TempDir Path dir;
    private int opened;

    private static final float[] SPEEDS = {DashGame.START_SPEED, DashGame.MAX_SPEED_AFTER_NETHER};
    private static final float SPACING = 10f;

    private static DashWorld world(float speed) {
        return speed > DashGame.MAX_SPEED ? new DashWorld(1L) : DashWorld.flat();
    }

    private static float start(float speed, DashWorld world) {
        if (speed <= DashGame.MAX_SPEED) return 0f;
        float start = Math.max(world.firstExitPortalEnd() + 100f, 6000f);
        while (!world.setPieces(start - 80f, start + 400f).isEmpty()) start += 50f;
        return start;
    }

    private static List<Obstacle> course(float speed) {
        List<Obstacle> course = new ArrayList<>();
        course.add(Obstacle.of(Kind.MINECART, 0, 20f * speed));
        for (float z = 30f; z < 600f; z += SPACING) course.add(Obstacle.diamond(2, z, 0f));
        return course;
    }

    private DashApp running(float speed, boolean intro) {
        DashWorld world = world(speed);
        float start = start(speed, world);
        DashApp app = new DashApp(() -> new DashGame(course(speed), start, loadout(0, 1), world), intro);
        app.onOpen(new FakePhoneContext(dir.resolve("run" + opened++)));
        assertTrue(app.onTap(GameShell.START_X, GameShell.START_Y));
        assertEquals(speed, app.current().speed(), 1e-4f);
        return app;
    }

    private static float offset(Scene3D s) {
        List<Box> gems = withTexture(s, "diamond");
        float sum = 0f;
        int n = 0;
        float first = Float.NaN;
        for (Box b : gems) {
            float[] r = DashModels.bounds(List.of(b));
            if ((r[0] + r[3]) / 2 > -1f) continue;
            float z = (r[2] + r[5]) / 2;
            if (z < 5f || z > 50f) continue;
            float phase = ((z % SPACING) + SPACING) % SPACING;
            if (Float.isNaN(first)) first = phase;
            if (phase - first > SPACING / 2) phase -= SPACING;
            if (first - phase > SPACING / 2) phase += SPACING;
            sum += phase;
            n++;
        }
        return n == 0 ? Float.NaN : sum / n;
    }

    private static float step(float from, float to) {
        float d = Math.abs(to - from) % SPACING;
        return Math.min(d, SPACING - d);
    }

    private static void frames(DashApp app, float[] last, int at, Runnable input, String what, List<String> failed) {
        for (int f = 0; f < FRAMES; f++) {
            float o = offset(scene(app, f / (float) FRAMES));
            if (Float.isNaN(o)) {
                failed.add(what + ": no diamond drawn");
            } else {
                if (!Float.isNaN(last[0]) && step(last[0], o) > MAX_EYE_STEP) {
                    failed.add(what + ", " + app.director().shot() + "@" + app.director().age() + "+" + f + ": the world steps "
                            + step(last[0], o));
                }
                last[0] = o;
            }
            if (f == at && input != null) input.run();
        }
        app.tick();
    }

    @Test
    void aCatchAndATotemBetweenTicksKeepTheWorldWhereItWasDrawn() {
        List<String> failed = new ArrayList<>();
        for (float speed : SPEEDS) {
            for (int caughtAt = 0; caughtAt < FRAMES; caughtAt++) {
                for (int tookAt = 0; tookAt < FRAMES; tookAt++) {
                    DashApp app = running(speed, false);
                    String what = "speed " + speed + ", caught after frame " + caughtAt + ", the totem after " + tookAt;
                    float[] last = {Float.NaN};
                    boolean caught = false;
                    for (int tick = 0; tick < 200 && !caught; tick++) {
                        boolean beside = app.current().stumblesInto(0);
                        frames(app, last, caughtAt, beside ? () -> {
                            press(app, GameInput.LEFT);
                            press(app, GameInput.LEFT);
                        } : null, what, failed);
                        caught = beside;
                    }
                    assertTrue(app.current().offering(), what + ": caught");
                    assertEquals(Shot.CAUGHT, app.director().shot(), what);
                    for (int tick = 1; tick < END_TICKS + 2; tick++) frames(app, last, -1, null, what, failed);
                    assertTrue(offerShown(app), what + ": the offer");
                    frames(app, last, tookAt, () -> assertTrue(app.onTap(DashHud.TOTEM_BUTTON.x() + 5,
                            DashHud.TOTEM_BUTTON.y() + 5)), what, failed);
                    assertEquals(Shot.REVIVE, app.director().shot(), what + ": revived");
                    for (int tick = 0; tick < 6; tick++) frames(app, last, -1, null, what, failed);
                }
            }
        }
        assertTrue(failed.isEmpty(), String.join("\n", failed.subList(0, Math.min(30, failed.size()))));
    }

    @Test
    void aSkipBetweenTicksSetsTheWorldGoingFromWhereItWas() {
        List<String> failed = new ArrayList<>();
        for (float speed : SPEEDS) {
            for (int at = 0; at < FRAMES; at++) {
                DashApp app = running(speed, true);
                assertEquals(Shot.INTRO, app.director().shot());
                String what = "speed " + speed + ", skipped after frame " + at;
                float[] last = {Float.NaN};
                for (int tick = 0; tick < 10; tick++) frames(app, last, -1, null, what, failed);
                frames(app, last, at, () -> press(app, GameInput.RIGHT), what, failed);
                assertEquals(Shot.CHASE, app.director().shot(), what + ": skipped");
                for (int tick = 0; tick < 6; tick++) frames(app, last, -1, null, what, failed);
                assertTrue(app.current().distance() > 0f, what);
            }
        }
        assertTrue(failed.isEmpty(), String.join("\n", failed.subList(0, Math.min(30, failed.size()))));
    }
}
