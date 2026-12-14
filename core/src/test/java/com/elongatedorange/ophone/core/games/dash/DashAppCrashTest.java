package com.elongatedorange.ophone.core.games.dash;

import static com.elongatedorange.ophone.core.games.dash.DashDirector.END_TICKS;
import static com.elongatedorange.ophone.core.games.dash.DashSight.FRAMES;
import static com.elongatedorange.ophone.core.games.dash.DashSight.cut;
import static com.elongatedorange.ophone.core.games.dash.DashSight.lastFrame;
import static com.elongatedorange.ophone.core.games.dash.DashSight.loadout;
import static com.elongatedorange.ophone.core.games.dash.DashSight.obstacle;
import static com.elongatedorange.ophone.core.games.dash.DashSight.play;
import static com.elongatedorange.ophone.core.games.dash.DashSight.press;
import static com.elongatedorange.ophone.core.games.dash.DashSight.scene;
import static com.elongatedorange.ophone.core.games.dash.DashSight.throughTheEnding;
import static com.elongatedorange.ophone.core.games.dash.DashSight.toLane;
import static com.elongatedorange.ophone.core.games.dash.DashSight.withTexture;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.elongatedorange.ophone.core.games.GameShell;
import com.elongatedorange.ophone.core.games.GameShell.State;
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

class DashAppCrashTest {
    @TempDir Path dir;
    private int opened;

    private record Way(Kind kind, GameInput how, float lead) {
        boolean slide() { return how == GameInput.SNEAK; }

        boolean jump() { return how == GameInput.JUMP; }

        @Override
        public String toString() { return kind + (how == null ? " running" : slide() ? " sliding" : " jumping"); }
    }

    private static final List<Way> WAYS = List.of(
            new Way(Kind.MINECART, null, 0f), new Way(Kind.LOW_BEAM, null, 0f), new Way(Kind.TRAIN, null, 0f),
            new Way(Kind.MINECART, GameInput.SNEAK, 3f), new Way(Kind.TRAIN, GameInput.SNEAK, 3f),
            new Way(Kind.LOW_BEAM, GameInput.JUMP, 3f), new Way(Kind.TRAIN, GameInput.JUMP, 2.5f),
            new Way(Kind.MINECART, GameInput.JUMP, 2f));

    private DashApp running(Obstacle o, float start, int totems) {
        DashApp app = new DashApp(() -> new DashGame(List.of(o), start, loadout(0, totems)));
        app.onOpen(new FakePhoneContext(dir.resolve("run" + opened++)));
        assertTrue(app.onTap(GameShell.START_X, GameShell.START_Y));
        return app;
    }

    private DashApp crashed(Way way, int lane, float z, float start, int totems) {
        DashApp app = running(obstacle(way.kind(), lane, z, false), start, totems);
        toLane(app, lane);
        boolean done = way.how() == null;
        for (int i = 0; i < 400 && !app.current().over() && !app.current().offering(); i++) {
            DashGame g = app.current();
            if (!done && !app.director().holdsWorld()) {
                for (Obstacle o : g.visible()) {
                    float front = o.z() - switch (o.kind()) {
                        case MINECART -> DashGame.MINECART_HALF_LENGTH;
                        case LOW_BEAM -> DashCamera.BEAM_HALF_Z;
                        default -> 0f;
                    };
                    if (o.lane() == g.lane() && front > 0f && front < g.speed() * way.lead()) {
                        press(app, way.how());
                        done = true;
                        break;
                    }
                }
            }
            play(app);
        }
        String what = way + " in lane " + lane + " at " + z + " from " + start;
        assertTrue(app.current().over() || app.current().offering(), what + ": crashed");
        if (way.slide()) assertTrue(app.current().sliding(), what + ": crashed sliding");
        if (way.jump()) assertTrue(app.current().y() > 0.3f, what + ": crashed in the air, at " + app.current().y());
        return app;
    }

    @Test
    void everyCrashShowsTheRunnerAndNothingInIt() {
        List<String> report = new ArrayList<>(), inside = new ArrayList<>();
        int endings = 0;
        for (Way way : WAYS) {
            for (int lane = 0; lane < DashGame.LANES; lane++) {
                for (float z : new float[] {6f, 45f}) {
                    for (float start : new float[] {0f, 5000f}) {
                        for (int totems = 0; totems <= 1; totems++) {
                            String what = way + " in lane " + lane + " at " + z + " from " + start + (totems > 0 ? ", offered" : "");
                            report.add(lastFrame(crashed(way, lane, z, start, totems), what));
                            endings++;
                        }
                        throughTheEnding(crashed(way, lane, z, start, 1), way + " lane " + lane + " at " + z + " from " + start, inside);
                    }
                }
            }
        }
        List<String> failed = report.stream().filter(s -> s.startsWith("FAIL")).toList();
        assertTrue(failed.isEmpty(), String.join("\n", failed));
        assertTrue(inside.isEmpty(), "drawn inside the runner:\n" + String.join("\n", inside.subList(0, Math.min(20, inside.size()))));
        assertTrue(endings >= 150, "endings " + endings);
    }

    @Test
    void theCardShowsTheHoldsLastFrame() {
        for (Way way : WAYS) {
            for (int lane = 0; lane < DashGame.LANES; lane++) {
                for (int totems = 0; totems <= 1; totems++) {
                    String what = way + " in lane " + lane + (totems > 0 ? ", offered" : "");
                    DashApp app = crashed(way, lane, 6f, 0f, totems);
                    Camera last = null;
                    float lastZ = Float.NaN, lastY = Float.NaN;
                    for (int tick = 0; app.director().holdsWorld(); tick++) {
                        for (int f = 0; f < FRAMES; f++) {
                            Camera c = scene(app, f / (float) FRAMES).camera();
                            if (last != null) assertNull(cut(last, c), what + ", the hold at " + tick + "+" + f);
                            last = c;
                            lastZ = app.lastShown().runnerZ();
                            lastY = app.lastShown().y();
                        }
                        app.tick();
                        assertTrue(tick <= END_TICKS, what + ": the hold ends");
                    }
                    assertTrue(totems > 0 ? app.current().offering() : app.state() == State.OVER, what + ": the card is up");
                    Camera card = scene(app, 0f).camera();
                    assertEquals(lastZ, app.lastShown().runnerZ(), 0.02f, what + ": the runner where the hold left it");
                    assertEquals(lastY, app.lastShown().y(), 0.02f, what + ": at the hold's height");
                    assertTrue(card.eye().minus(last.eye()).length() < 0.02f, what + ": the eye where the hold left it: "
                            + last.eye() + " then " + card.eye());
                }
            }
        }
    }

    @Test
    void aRunnerCrashedInTheAirComesDownIntoTheRevive() {
        for (Way way : WAYS) {
            if (!way.jump()) continue;
            for (int lane = 0; lane < DashGame.LANES; lane++) {
                String what = way + " in lane " + lane;
                DashApp app = crashed(way, lane, 6f, 0f, 1);
                for (int i = 0; i < END_TICKS; i++) play(app);
                float before = DashModels.bounds(withTexture(scene(app, 0f), "skin"))[1];
                assertTrue(before > 0.3f, what + ": up in the air under the offer, at " + before);
                press(app, GameInput.FORWARD);
                assertEquals(Shot.REVIVE, app.director().shot(), what);
                float lastFeet = before;
                for (int tick = 0; tick < 20; tick++) {
                    for (int f = 0; f < FRAMES; f++) {
                        float feet = DashModels.bounds(withTexture(scene(app, f / (float) FRAMES), "skin"))[1];
                        assertTrue(Math.abs(feet - lastFeet) <= 0.35f, what + ", tick " + tick + "+" + f + ": the runner drops from "
                                + lastFeet + " to " + feet);
                        lastFeet = feet;
                    }
                    app.tick();
                }
                assertTrue(lastFeet < 0.2f, what + ": down on the ground: " + lastFeet);
            }
        }
    }
}
