package com.elongatedorange.ophone.core.games.dash;

import static com.elongatedorange.ophone.core.games.dash.DashDirector.END_TICKS;
import static com.elongatedorange.ophone.core.games.dash.DashSight.FRAMES;
import static com.elongatedorange.ophone.core.games.dash.DashSight.cut;
import static com.elongatedorange.ophone.core.games.dash.DashSight.loadout;
import static com.elongatedorange.ophone.core.games.dash.DashSight.play;
import static com.elongatedorange.ophone.core.games.dash.DashSight.playUntilTheEnd;
import static com.elongatedorange.ophone.core.games.dash.DashSight.press;
import static com.elongatedorange.ophone.core.games.dash.DashSight.scene;
import static com.elongatedorange.ophone.core.games.dash.DashSight.unseen;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.elongatedorange.ophone.core.games.GameShell;
import com.elongatedorange.ophone.core.games.dash.DashDirector.Shot;
import com.elongatedorange.ophone.core.games.dash.DashGame.Kind;
import com.elongatedorange.ophone.core.games.dash.DashGame.Obstacle;
import com.elongatedorange.ophone.core.input.GameInput;
import com.elongatedorange.ophone.core.testing.FakePhoneContext;
import com.elongatedorange.ophone.core.ui.scene.Camera;
import com.elongatedorange.ophone.core.ui.scene.Scene3D;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class DashAppReviveTest {
    @TempDir Path dir;
    private int opened;

    private static final int REACTION_TICKS = 20;
    private static final float[] SPEEDS = {DashGame.START_SPEED, 0.6f, 0.9f, DashGame.MAX_SPEED_AFTER_NETHER};
    private static final float CRASH_TICKS = 70f;

    private record Start(DashWorld world, float distance) {}

    private static Start start(float speed) {
        if (speed > DashGame.MAX_SPEED) {
            DashWorld world = new DashWorld(1L);
            float start = Math.max(world.firstExitPortalEnd() + 100f, 6000f);
            while (!world.setPieces(start - 80f, start + 300f).isEmpty()) start += 50f;
            return new Start(world, start);
        }
        return new Start(DashWorld.flat(), (speed - DashGame.START_SPEED) / DashGame.SPEED_STEP * DashGame.SPEED_STEP_DISTANCE + 1f);
    }

    private DashApp running(Start start, List<Obstacle> course) {
        DashApp app = new DashApp(() -> new DashGame(course, start.distance(), loadout(0, 1), start.world()));
        app.onOpen(new FakePhoneContext(dir.resolve("run" + opened++)));
        assertTrue(app.onTap(GameShell.START_X, GameShell.START_Y));
        return app;
    }

    private static void revive(DashApp app) {
        playUntilTheEnd(app, 400);
        for (int i = 0; i < END_TICKS; i++) play(app);
        press(app, GameInput.FORWARD);
        assertEquals(Shot.REVIVE, app.director().shot());
    }

    @Test
    void theFirstUnprotectedObstacleAfterAReviveShowsASecondAhead() {
        List<String> failed = new ArrayList<>();
        StringBuilder table = new StringBuilder();
        for (float speed : SPEEDS) {
            Start start = start(speed);
            Obstacle crash = Obstacle.of(Kind.MINECART, 1, CRASH_TICKS * speed + DashGame.MINECART_HALF_LENGTH);
            DashApp dry = running(start, List.of(crash));
            revive(dry);
            float revivedAt = dry.current().distance() - start.distance();
            float protectedFor = dry.current().protectedTicks() * dry.current().speed();
            float past = Math.max(DashGame.REVIVE_CLEAR, protectedFor) + 1f;
            Obstacle next = Obstacle.of(Kind.MINECART, 1, revivedAt + past + DashGame.MINECART_HALF_LENGTH);
            DashApp app = running(start, List.of(crash, next));
            revive(app);
            String what = "speed " + speed;
            assertEquals(speed, app.current().speed(), 0.02f, what);
            float inViewFrom = Float.NaN, aheadThen = Float.NaN;
            Camera last = null;
            for (int tick = 0; tick < 200 && !app.current().over() && !app.current().offering(); tick++) {
                for (int f = 0; f < FRAMES; f++) {
                    Scene3D s = scene(app, f / (float) FRAMES);
                    if (last != null && cut(last, s.camera()) != null) {
                        failed.add(what + ", " + app.director().shot() + " " + tick + "+" + f + ": " + cut(last, s.camera()));
                    }
                    last = s.camera();
                    boolean seen = unseen(s, app.lastShown()) == null;
                    if (!seen) {
                        inViewFrom = Float.NaN;
                    } else if (Float.isNaN(inViewFrom)) {
                        inViewFrom = tick + f / (float) FRAMES;
                        aheadThen = front(app.current()) - app.current().speed() * f / FRAMES;
                    }
                }
                app.tick();
            }
            assertTrue(app.current().over() && app.current().end() == DashGame.End.CRASH, what + ": the cart was not covered");
            float reaction = aheadThen / speed;
            table.append(what).append(": back in view ").append(inViewFrom).append(" ticks after the totem, the cart ")
                    .append(aheadThen).append(" ahead, ").append(reaction).append(" ticks\n");
            if (!(reaction >= REACTION_TICKS)) failed.add(what + ": only " + reaction + " ticks to react");
        }
        assertTrue(failed.isEmpty(), String.join("\n", failed) + "\n" + table);
    }

    private static float front(DashGame g) {
        float best = Float.POSITIVE_INFINITY;
        for (Obstacle o : g.visible()) {
            if (o.kind() == Kind.MINECART && o.lane() == g.lane() && o.z() > 0f) {
                best = Math.min(best, o.z() - DashGame.MINECART_HALF_LENGTH);
            }
        }
        return best;
    }
}
