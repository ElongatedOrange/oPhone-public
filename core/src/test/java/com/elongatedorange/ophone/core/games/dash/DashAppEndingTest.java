package com.elongatedorange.ophone.core.games.dash;

import static com.elongatedorange.ophone.core.games.dash.DashDirector.END_TICKS;
import static com.elongatedorange.ophone.core.games.dash.DashSight.*;
import static com.elongatedorange.ophone.core.games.dash.DashDirector.MOUNT_SHOT;
import static com.elongatedorange.ophone.core.games.dash.DashDirector.REVIVE_SHOT;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.elongatedorange.ophone.core.games.GameShell;
import com.elongatedorange.ophone.core.games.GameShell.State;
import com.elongatedorange.ophone.core.games.dash.DashDirector.Shot;
import com.elongatedorange.ophone.core.games.dash.DashGame.Kind;
import com.elongatedorange.ophone.core.games.dash.DashGame.Obstacle;
import com.elongatedorange.ophone.core.input.GameInput;
import com.elongatedorange.ophone.core.testing.FakePhoneContext;
import com.elongatedorange.ophone.core.ui.Theme;
import com.elongatedorange.ophone.core.ui.scene.Box;
import com.elongatedorange.ophone.core.ui.scene.Camera;
import com.elongatedorange.ophone.core.ui.scene.Scene3D;
import com.elongatedorange.ophone.core.ui.scene.Vec3;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Supplier;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class DashAppEndingTest {
    @TempDir Path dir;
    FakePhoneContext ctx;
    private int opened;

    @BeforeEach
    void setUp() {
        ctx = new FakePhoneContext(dir);
    }

    private static DashGame besideACart(int totems) {
        return new DashGame(List.of(Obstacle.of(Kind.MINECART, 0, CATCH_CART)), 0f, loadout(0, totems));
    }

    private static Supplier<DashGame> ahead(Obstacle obstacle, int totems) {
        return () -> new DashGame(List.of(obstacle), 0f, loadout(0, totems));
    }

    private DashApp running(Supplier<DashGame> games) {
        DashApp app = new DashApp(games);
        app.onOpen(new FakePhoneContext(dir.resolve("run" + opened++)));
        assertTrue(app.onTap(GameShell.START_X, GameShell.START_Y));
        assertEquals(State.PLAYING, app.state());
        return app;
    }

    private DashApp runningHere(Supplier<DashGame> games) {
        DashApp app = new DashApp(games);
        app.onOpen(ctx);
        assertTrue(app.onTap(GameShell.START_X, GameShell.START_Y));
        return app;
    }

    private static void catchIt(DashApp app) {
        for (int i = 0; i < CATCH_TICKS; i++) play(app);
        assertTrue(app.current().chaserGap() > DashGame.CHASE_CLOSE + 1f, "the chaser has fallen back");
        press(app, GameInput.LEFT);
        scene(app, 0.5f);
        press(app, GameInput.LEFT);
        assertTrue(app.current().over() || app.current().offering());
    }

    private static int records(FakePhoneContext c) {
        return c.scores().unsent("Player").size();
    }

    @Test
    void aCatchWithTotemsPlaysCaughtThenOffersThenRevives() {
        DashApp app = runningHere(() -> besideACart(1));
        catchIt(app);
        DashGame g = app.current();
        assertTrue(g.offering(), "the rules open the offer at the catch");
        assertEquals(DashGame.End.CAUGHT, g.offerCause());
        assertEquals(Shot.CAUGHT, app.director().shot(), "the caught shot");
        assertTrue(app.director().holdsWorld());
        float distance = g.distance();
        for (int i = 0; i < END_TICKS; i++) {
            assertFalse(offerShown(app), "no card during the hold, tick " + i);
            play(app);
            assertEquals(State.PLAYING, app.state());
            assertEquals(DashGame.OFFER_TICKS, g.offerTicks(), "the offer's countdown is held, tick " + i);
            assertEquals(distance, g.distance(), 0f);
        }
        assertFalse(app.director().holdsWorld(), "the hold is over after END_TICKS");
        assertTrue(offerShown(app), "then the offer");
        play(app);
        assertEquals(DashGame.OFFER_TICKS - 1, g.offerTicks(), "and its countdown runs");
        assertTrue(app.onTap(DashHud.TOTEM_BUTTON.x() + 5, DashHud.TOTEM_BUTTON.y() + 5));
        assertFalse(g.offering(), "the totem is taken");
        assertEquals(Shot.REVIVE, app.director().shot(), "the revive shot");
        for (int i = 0; i < REVIVE_SHOT; i++) {
            float before = g.distance();
            assertTrue(g.isProtected(), "protected through the revive, tick " + i);
            play(app);
            assertTrue(g.distance() > before, "the world runs under the revive, tick " + i);
        }
        assertEquals(Shot.CHASE, app.director().shot(), "then the chase");
        assertTrue(g.isProtected(), "inside the invulnerability");
        assertEquals(0, records(ctx), "the run goes on");
        FakePhoneContext other = new FakePhoneContext(dir.resolve("declined"));
        DashApp declined = new DashApp(() -> besideACart(1));
        declined.onOpen(other);
        assertTrue(declined.onTap(GameShell.START_X, GameShell.START_Y));
        catchIt(declined);
        for (int i = 0; i < END_TICKS + DashGame.OFFER_TICKS - 1; i++) {
            play(declined);
            assertEquals(State.PLAYING, declined.state(), "the hold, then the offer, tick " + i);
        }
        play(declined);
        assertEquals(State.OVER, declined.state(), "the offer ran out");
        assertEquals(Shot.CAUGHT, declined.director().shot(), "the caught shot's last frame under the card");
        assertEquals(1, records(other), "recorded once");
        for (int i = 0; i < 50; i++) play(declined);
        assertEquals(1, records(other));
    }

    @Test
    void theOfferCardWaitsForTheEndingHold() {
        DashApp app = running(ahead(Obstacle.of(Kind.MINECART, 1, 3f + DashGame.MINECART_HALF_LENGTH), 1));
        playUntilTheEnd(app, 30);
        DashGame g = app.current();
        assertTrue(g.offering());
        assertEquals(Shot.CRASH, app.director().shot());
        for (int i = 0; i < END_TICKS; i++) {
            assertFalse(offerShown(app), "the card is not drawn during the hold, tick " + i);
            assertTrue(app.onTap(DashHud.TOTEM_BUTTON.x() + 5, DashHud.TOTEM_BUTTON.y() + 5));
            press(app, GameInput.FORWARD);
            assertTrue(g.offering(), "neither a tap on its button nor forward takes it, tick " + i);
            assertEquals(1, g.totemsLeft());
            assertFalse(g.riding());
            assertEquals(DashGame.OFFER_TICKS, g.offerTicks(), "its countdown has not moved, tick " + i);
            play(app);
        }
        assertTrue(offerShown(app), "the card once the hold is over");
        press(app, GameInput.FORWARD);
        assertFalse(g.offering(), "and forward takes it");
        assertEquals(Shot.REVIVE, app.director().shot());
    }

    @Test
    void aCrashWithoutTotemsHoldsThenShowsTheOverCard() {
        DashApp app = runningHere(ahead(Obstacle.of(Kind.MINECART, 1, 3f + DashGame.MINECART_HALF_LENGTH), 0));
        playUntilTheEnd(app, 30);
        assertTrue(app.current().over());
        assertEquals(Shot.CRASH, app.director().shot());
        for (int i = 0; i < END_TICKS - 1; i++) {
            play(app);
            assertEquals(State.PLAYING, app.state(), "held on the crash, tick " + i);
            assertEquals(0, records(ctx), "not recorded yet");
        }
        play(app);
        assertEquals(State.OVER, app.state(), "then the over card");
        assertTrue(calls(app, 0f).stream().anyMatch(s -> s.startsWith("text(Run Over")));
        assertEquals(1, records(ctx));
        for (int i = 0; i < GameShell.OVER_GUARD_TICKS; i++) app.tick();
        assertTrue(app.onTap(GameShell.START_X, GameShell.START_Y));
        assertEquals(State.PLAYING, app.state());
        assertEquals(Shot.CHASE, app.director().shot(), "a new run, its own shots");
        play(app);
        assertTrue(app.current().distance() > 0f);
    }

    @Test
    void theRevivesSwirlEndsWithTheShot() {
        DashApp app = running(ahead(Obstacle.of(Kind.MINECART, 1, 3f + DashGame.MINECART_HALF_LENGTH), 1));
        playUntilTheEnd(app, 30);
        for (int i = 0; i < END_TICKS; i++) {
            assertEquals(0, swirl(scene(app, 0.5f)), "no swirl before the revive");
            play(app);
        }
        press(app, GameInput.FORWARD);
        assertEquals(Shot.REVIVE, app.director().shot());
        int most = 0, totems = 0;
        for (int tick = 0; tick < REVIVE_SHOT + 10; tick++) {
            for (int f = 0; f < FRAMES; f++) {
                Scene3D s = scene(app, f / (float) FRAMES);
                int n = swirl(s);
                if (app.director().shot() == Shot.REVIVE) {
                    most = Math.max(most, n);
                } else {
                    assertEquals(0, n, "the swirl ends with the shot, tick " + tick);
                    assertEquals(0, painted(s, DashModels.TOTEM.path()), "and the totem with it");
                }
                if (painted(s, DashModels.TOTEM.path()) > 0) totems++;
            }
            app.tick();
        }
        assertTrue(most > 10, "a swirl of particles: " + most);
        assertTrue(totems > REVIVE_SHOT, "the totem held up: " + totems + " frames");
    }

    @Test
    void nothingInAShotIsDrawnInsideTheRunner() {
        List<String> found = new ArrayList<>();
        int frames = 0;
        DashApp caught = running(() -> besideACart(1));
        catchIt(caught);
        frames += throughTheEnding(caught, "catch", found);
        for (Kind kind : new Kind[] {Kind.MINECART, Kind.LOW_BEAM, Kind.TRAIN}) {
            for (boolean rolling : new boolean[] {false, true}) {
                if (rolling && kind != Kind.TRAIN) continue;
                for (int lane = 0; lane < DashGame.LANES; lane++) {
                    for (float z : new float[] {6f, 45f}) {
                        DashApp app = running(ahead(obstacle(kind, lane, z, rolling), 1));
                        toLane(app, lane);
                        playUntilTheEnd(app, 200);
                        frames += throughTheEnding(app, kind + (rolling ? " rolling" : "") + " lane " + lane + " at " + z, found);
                    }
                }
            }
        }
        assertTrue(found.isEmpty(), "drawn inside the runner:\n" + String.join("\n", found.subList(0, Math.min(20, found.size()))));
        assertTrue(frames > 2000, "frames " + frames);
    }

    @Test
    void theLastFrameOfEveryEndingShowsTheRunner() {
        List<String> report = new ArrayList<>();
        int endings = 0;
        for (int totems = 0; totems <= 1; totems++) {
            for (int[] c : new int[][] {{1, 0}, {1, 2}, {0, 1}, {2, 1}}) {
                for (boolean train : new boolean[] {false, true}) {
                    for (boolean cartAhead : new boolean[] {false, true}) {
                        int lane = c[0], beside = c[1];
                        List<Obstacle> course = new ArrayList<>();
                        course.add(train ? Obstacle.train(beside, CATCH_TRAIN, 2, false, false) : Obstacle.of(Kind.MINECART, beside, CATCH_CART));
                        if (cartAhead) course.add(Obstacle.of(Kind.MINECART, lane, CATCH_AT + 2.5f + DashGame.MINECART_HALF_LENGTH));
                        int t = totems;
                        DashApp app = running(() -> new DashGame(course, 0f, loadout(0, t)));
                        toLane(app, lane);
                        for (int i = 0; i < CATCH_TICKS; i++) play(app);
                        int toward = beside < lane ? -1 : 1;
                        press(app, toward < 0 ? GameInput.LEFT : GameInput.RIGHT);
                        scene(app, 0.5f);
                        press(app, toward < 0 ? GameInput.LEFT : GameInput.RIGHT);
                        assertEquals(DashGame.End.CAUGHT, app.current().over() ? app.current().end() : app.current().offerCause(),
                                "caught from lane " + lane);
                        report.add(lastFrame(app, "catch from " + lane + " into " + (train ? "a train" : "a cart") + " in " + beside
                                + (cartAhead ? ", a cart ahead" : "") + (t > 0 ? ", offered" : "")));
                        endings++;
                    }
                }
            }
            for (Kind kind : new Kind[] {Kind.MINECART, Kind.LOW_BEAM, Kind.TRAIN}) {
                for (boolean rolling : new boolean[] {false, true}) {
                    if (rolling && kind != Kind.TRAIN) continue;
                    for (int lane = 0; lane < DashGame.LANES; lane++) {
                        for (float z : new float[] {6f, 45f}) {
                            for (float start : new float[] {0f, 5000f}) {
                                Obstacle o = obstacle(kind, lane, z, rolling);
                                int t = totems;
                                DashApp app = running(() -> new DashGame(List.of(o), start, loadout(0, t)));
                                toLane(app, lane);
                                playUntilTheEnd(app, 200);
                                report.add(lastFrame(app, kind + (rolling ? " rolling" : "") + " in lane " + lane + " at " + z
                                        + " from " + start + (t > 0 ? ", offered" : "")));
                                endings++;
                            }
                        }
                    }
                }
            }
        }
        List<String> failed = report.stream().filter(s -> s.startsWith("FAIL")).toList();
        assertTrue(failed.isEmpty(), String.join("\n", failed));
        assertTrue(endings >= 100, "endings " + endings);
    }

    @Test
    void aCrashedRunnerIsDrawnAtItsOwnHeight() {
        for (boolean rolling : new boolean[] {false, true}) {
            for (int totems = 0; totems <= 1; totems++) {
                Obstacle train = Obstacle.train(1, rolling ? 9f : 6f, 2, false, rolling);
                DashApp app = running(ahead(train, totems));
                playUntilTheEnd(app, 60);
                float own = app.current().y();
                assertTrue(own < DashGame.ROOF_Y - DashGame.STEP_UP, "it met the front too low");
                for (int tick = 0; tick <= END_TICKS + 2 && app.state() == State.PLAYING; tick++) {
                    for (int f = 0; f < FRAMES; f++) {
                        Scene3D s = scene(app, f / (float) FRAMES);
                        assertEquals(own, app.lastShown().y(), 1e-4f, "drawn at its own height, tick " + tick);
                        float[] r = DashModels.bounds(withTexture(s, "skin"));
                        assertTrue(r[1] < own + 0.3f, "its feet down at " + own + ", not on the roof: " + r[1]);
                        for (Box b : trainBoxes(s)) {
                            for (Box k : withTexture(s, "skin")) {
                                assertTrue(penetration(b, k) < 0.01f, "not inside the train, tick " + tick + "+" + f);
                            }
                        }
                    }
                    app.tick();
                }
                Scene3D under = scene(app, 0f);
                assertTrue(DashModels.bounds(withTexture(under, "skin"))[1] < own + 0.3f, "under the card too");
            }
        }
    }

    @Test
    void theCloseUpsKeepOutOfTheObstacles() {
        List<String> failed = new ArrayList<>();
        int shots = 0;
        for (int[] c : new int[][] {{1, 0}, {1, 2}, {0, 1}, {2, 1}}) {
            for (boolean train : new boolean[] {false, true}) {
                for (boolean cartAhead : new boolean[] {false, true}) {
                    int lane = c[0], beside = c[1];
                    List<Obstacle> course = new ArrayList<>();
                    course.add(train ? Obstacle.train(beside, CATCH_TRAIN, 2, false, false) : Obstacle.of(Kind.MINECART, beside, CATCH_CART));
                    if (cartAhead) course.add(Obstacle.of(Kind.MINECART, lane, CATCH_AT + 2.5f + DashGame.MINECART_HALF_LENGTH));
                    int other = 2 - beside == lane ? -1 : 2 - beside;
                    if (other >= 0 && other != lane) {
                        course.add(Obstacle.of(Kind.LOW_BEAM, other, CATCH_CART));
                        course.add(Obstacle.of(Kind.MINECART, other, CATCH_AT - 3f));
                    }
                    DashApp app = running(() -> new DashGame(course, 0f, loadout(0, 1)));
                    toLane(app, lane);
                    for (int i = 0; i < CATCH_TICKS; i++) play(app);
                    GameInput step = beside < lane ? GameInput.LEFT : GameInput.RIGHT;
                    press(app, step);
                    scene(app, 0.5f);
                    press(app, step);
                    String what = "catch from " + lane + " into " + beside + (train ? " (train)" : "") + (cartAhead ? ", cart ahead" : "");
                    closeUp(app, Shot.CAUGHT, END_TICKS, what, failed);
                    press(app, GameInput.FORWARD);
                    closeUp(app, Shot.REVIVE, REVIVE_SHOT, what + ", revived", failed);
                    shots += 2;
                }
            }
        }
        for (Kind kind : new Kind[] {Kind.MINECART, Kind.LOW_BEAM, Kind.TRAIN}) {
            for (int lane = 0; lane < DashGame.LANES; lane++) {
                DashApp app = running(ahead(obstacle(kind, lane, 6f, false), 1));
                toLane(app, lane);
                playUntilTheEnd(app, 60);
                for (int i = 0; i < END_TICKS; i++) play(app);
                press(app, GameInput.FORWARD);
                closeUp(app, Shot.REVIVE, REVIVE_SHOT, kind + " in " + lane + ", revived", failed);
                shots++;
            }
        }
        assertTrue(failed.isEmpty(), String.join("\n", failed));
        assertTrue(shots > 30);
    }

    @Test
    void aCatchUnderABeamStillSeesTheRunner() {
        DashApp dry = running(() -> besideACart(0));
        for (int i = 0; i < CATCH_TICKS; i++) play(dry);
        float at = dry.current().distance();
        List<String> failed = new ArrayList<>();
        for (float gap : new float[] {1f, 1.5f, 2f}) {
            for (int totems = 0; totems <= 1; totems++) {
                int t = totems;
                DashApp app = running(() -> new DashGame(List.of(Obstacle.of(Kind.MINECART, 0, CATCH_CART),
                        Obstacle.of(Kind.LOW_BEAM, 1, at + gap)), 0f, loadout(0, t)));
                catchIt(app);
                String what = "a catch, a beam " + gap + " ahead" + (t > 0 ? ", offered" : "");
                assertEquals(DashGame.End.CAUGHT, app.current().over() ? app.current().end() : app.current().offerCause(), what);
                closeUp(app, Shot.CAUGHT, END_TICKS - 1, what, failed);
                if (!app.director().caughtFallback()) failed.add(what + ": one of the catch's own eyes was clear");
                String last = lastFrame(app, what);
                if (last.startsWith("FAIL")) failed.add(last);
            }
        }
        assertTrue(failed.isEmpty(), String.join("\n", failed));
    }

    @Test
    void theCatchKeepsTheRunnerInShotAndClearOfTheCard() {
        List<String> failed = new ArrayList<>();
        int caught = 0;
        for (int lane = 0; lane < DashGame.LANES; lane++) {
            for (boolean train : new boolean[] {false, true}) {
                int beside = lane == 0 ? 1 : lane - 1;
                Obstacle o = train ? Obstacle.train(beside, CATCH_TRAIN, 2, false, false) : Obstacle.of(Kind.MINECART, beside, CATCH_CART);
                int l = lane;
                DashApp app = running(() -> new DashGame(List.of(o), 0f, loadout(0, 1)));
                toLane(app, l);
                for (int i = 0; i < 120 && !app.current().offering(); i++) {
                    if (i >= 70 && app.current().stumblesInto(beside)) press(app, beside < l ? GameInput.LEFT : GameInput.RIGHT);
                    play(app);
                }
                String what = "lane " + lane + (train ? " by a train" : " by a cart");
                if (!app.current().offering()) {
                    failed.add(what + ": not caught");
                    continue;
                }
                caught++;
                if (!throughTheCatch(app, what, true, failed)) failed.add(what + ": held the close-up under open sky");
            }
        }
        DashApp dry = running(() -> besideACart(0));
        for (int i = 0; i < CATCH_TICKS; i++) play(dry);
        float at = dry.current().distance();
        for (float gap : new float[] {1f, 1.5f, 2f}) {
            DashApp app = running(() -> new DashGame(List.of(Obstacle.of(Kind.MINECART, 0, CATCH_CART),
                    Obstacle.of(Kind.LOW_BEAM, 1, at + gap)), 0f, loadout(0, 1)));
            catchIt(app);
            assertTrue(app.current().offering());
            caught++;
            throughTheCatch(app, "a beam " + gap + " ahead", false, failed);
        }
        assertTrue(failed.isEmpty(), String.join("\n", failed));
        assertEquals(DashGame.LANES * 2 + 3, caught);
    }

    private static boolean throughTheCatch(DashApp app, String what, boolean whip, List<String> failed) {
        assertEquals(Shot.CAUGHT, app.director().shot(), what);
        Vec3 closeEye = null;
        List<Scene3D> last = new ArrayList<>();
        for (int tick = 0; tick < END_TICKS; tick++) {
            for (int f = 0; f < FRAMES; f++) {
                Scene3D s = scene(app, f / (float) FRAMES);
                float[] r = DashModels.bounds(withTexture(s, "skin"));
                float x = (r[0] + r[3]) / 2, z = (r[2] + r[5]) / 2;
                if (whip) {
                    for (float y : new float[] {r[1], r[1] + 1.1f, r[1] + 1.9f}) {
                        if (!seen(s.camera(), new Vec3(x, y, z))) failed.add(what + ": out of shot at " + tick + "+" + f);
                    }
                    float across = s.camera().project(new Vec3(x, r[1] + 1.1f, z), ASPECT).x();
                    if (across < WELL_IN || across > 1f - WELL_IN) {
                        failed.add(what + ": at the edge, " + across + ", at " + tick + "+" + f);
                    }
                }
                if (tick == END_TICKS - 2 - DashDirector.OFFER_EASE && f == FRAMES - 1) closeEye = s.camera().eye();
                if (tick == END_TICKS - 1) last.add(s);
            }
            app.tick();
        }
        assertTrue(offerShown(app), what + ": the card is up");
        assertNotNull(closeEye, what + ": the close-up");
        last.add(scene(app, 0f));
        boolean framed = last.get(last.size() - 1).camera().eye().minus(closeEye).length() > 1e-3f;
        for (int i = 0; i < last.size(); i++) {
            Scene3D s = last.get(i);
            String at = what + (i == last.size() - 1 ? " under the card" : " at the hold's last tick +" + i);
            if (framed) {
                belowTheCard(s, at, failed);
            } else {
                String blocker = hiddenBy(s, torsoBox(s));
                if (blocker != null) failed.add(at + ": held the close-up, the chest hidden by " + blocker);
            }
        }
        return framed;
    }

    private static void belowTheCard(Scene3D s, String what, List<String> failed) {
        float cardBottom = (DashHud.OFFER_CARD.y() + DashHud.OFFER_CARD.h()) / Theme.SCREEN_H;
        float[] r = DashModels.bounds(withTexture(s, "skin"));
        for (int k = 0; k < 8; k++) {
            Vec3 c = new Vec3(r[(k & 1) == 0 ? 0 : 3], r[(k & 2) == 0 ? 1 : 4], r[(k & 4) == 0 ? 2 : 5]);
            if (s.camera().view().transformPoint(c).z() >= -s.camera().near()) {
                failed.add(what + ": the runner behind the eye");
                return;
            }
            Vec3 p = s.camera().project(c, ASPECT);
            if (p.x() < 0f || p.x() > 1f || p.y() < cardBottom || p.y() > 1f) {
                failed.add(what + ": the runner's corner " + c + " at (" + p.x() + ", " + p.y() + "), the card's bottom at "
                        + cardBottom);
                return;
            }
        }
    }

    private static final float WELL_IN = 0.15f;

    private static void closeUp(DashApp app, Shot shot, int ticks, String what, List<String> failed) {
        assertEquals(shot, app.director().shot(), what);
        int frames = 0, hidden = 0;
        for (int tick = 0; tick < ticks; tick++) {
            for (int f = 0; f < FRAMES; f++) {
                Scene3D s = scene(app, f / (float) FRAMES);
                Vec3 eye = s.camera().eye();
                for (Box b : s.boxes()) {
                    if (inside(b, eye)) failed.add(what + ", " + shot + " " + tick + "+" + f + ": the eye in " + DashSetPiecesTest.texture(b));
                }
                Box torso = torsoBox(s);
                if (torso != null && hiddenBy(s, torso) != null) hidden++;
                frames++;
            }
            app.tick();
        }
        if (hidden * 5 > frames) failed.add(what + ", " + shot + ": the chest hidden on " + hidden + " of " + frames + " frames");
    }

    @Test
    void theShotsNeverCutThroughTheApp() {
        for (int lane = 0; lane < DashGame.LANES; lane++) {
            List<Obstacle> course = new ArrayList<>(List.of(Obstacle.of(Kind.MINECART, lane == 0 ? 1 : lane - 1, CATCH_CART)));
            for (float z = 120f; z < 400f; z += 40f) course.add(Obstacle.of(Kind.MINECART, lane, z + DashGame.MINECART_HALF_LENGTH));
            DashApp app = running(() -> new DashGame(course, 0f, loadout(1, 1)));
            toLane(app, lane);
            Camera[] previous = {null};
            int[] frames = {0};
            int revived = -1, protectedFor = 0;
            String script = "run";
            for (int tick = 0; tick < 700 && app.state() == State.PLAYING; tick++) {
                if (tick == 80) {
                    GameInput step = lane == 0 ? GameInput.RIGHT : GameInput.LEFT;
                    press(app, step);
                    press(app, step);
                    script = "caught";
                }
                if (tick == 80 + END_TICKS + 10) {
                    press(app, GameInput.FORWARD);
                    assertEquals(Shot.REVIVE, app.director().shot());
                    revived = 0;
                    protectedFor = app.current().protectedTicks();
                    script = "revive";
                }
                if (tick == 80 + END_TICKS + 10 + 6) {
                    press(app, GameInput.FORWARD);
                    assertEquals(Shot.MOUNT, app.director().shot(), "the saddle during the revive's ease in");
                    script = "mount";
                }
                for (int f = 0; f < FRAMES; f++) {
                    Scene3D s = scene(app, f / (float) FRAMES);
                    Camera c = s.camera();
                    if (previous[0] != null) {
                        String cut = cut(previous[0], c);
                        assertNull(cut, "lane " + lane + ", " + script + " at tick " + tick + "+" + f + ": " + cut);
                    }
                    previous[0] = c;
                    frames[0]++;
                    boolean moving = !app.director().holdsWorld() && !app.current().offering() && !app.current().over();
                    boolean protectedBack = revived >= 0 && revived >= protectedFor - 10;
                    boolean mounted = app.director().shot() == Shot.MOUNT && app.director().age() >= DashDirector.BLEND;
                    boolean mustSee = moving && (mounted || revived < 0 || protectedBack);
                    if (mustSee && app.director().shot() != Shot.REVIVE || protectedBack) {
                        String unseen = unseen(s, app.lastShown());
                        assertNull(unseen, "lane " + lane + ", " + script + " at tick " + tick + "+" + f + ": " + unseen);
                    }
                }
                app.tick();
                if (revived >= 0) revived++;
            }
            assertTrue(app.current().over(), "the run ended in the crash: " + app.state() + " at " + app.current().distance()
                    + ", riding " + app.current().riding() + ", offering " + app.current().offering());
            assertTrue(frames[0] > 600);
        }
    }

    @Test
    void closingMidEndingRecordsTheRunOnce() {
        for (int totems = 0; totems <= 1; totems++) {
            FakePhoneContext c = new FakePhoneContext(dir.resolve("close" + totems));
            DashApp app = new DashApp(ahead(Obstacle.of(Kind.MINECART, 1, 20f), totems));
            app.onOpen(c);
            assertTrue(app.onTap(GameShell.START_X, GameShell.START_Y));
            playUntilTheEnd(app, 100);
            for (int i = 0; i < END_TICKS / 2; i++) play(app);
            assertTrue(app.director().holdsWorld(), "mid-ending");
            app.onClose();
            assertEquals(1, records(c), "recorded at the close");
            app.onOpen(c);
            for (int i = 0; i < 100; i++) app.tick();
            app.onClose();
            assertEquals(1, records(c), "once");
        }
    }

    @Test
    void playAgainWorksAfterEveryEnding() {
        List<Supplier<DashGame>> endings = List.of(
                () -> besideACart(0), () -> besideACart(1),
                ahead(Obstacle.of(Kind.MINECART, 1, 6f), 0), ahead(Obstacle.of(Kind.MINECART, 1, 6f), 1),
                ahead(Obstacle.of(Kind.LOW_BEAM, 1, 6f), 0), ahead(Obstacle.train(1, 6f, 2, false, false), 1),
                ahead(Obstacle.train(1, 9f, 2, false, true), 0));
        int i = 0;
        for (Supplier<DashGame> games : endings) {
            DashApp app = running(games);
            if (i++ < 2) catchIt(app);
            else playUntilTheEnd(app, 60);
            for (int k = 0; k < END_TICKS + DashGame.OFFER_TICKS + 2 && app.state() == State.PLAYING; k++) play(app);
            assertEquals(State.OVER, app.state(), "ending " + i);
            for (int k = 0; k < GameShell.OVER_GUARD_TICKS; k++) app.tick();
            assertTrue(app.onTap(GameShell.START_X, GameShell.START_Y));
            assertEquals(State.PLAYING, app.state(), "play again after ending " + i);
            assertEquals(Shot.CHASE, app.director().shot());
            assertFalse(app.director().holdsWorld());
            for (int k = 0; k < 3; k++) play(app);
            assertTrue(app.current().distance() > 0f, "the new run runs, ending " + i);
        }
    }
}
