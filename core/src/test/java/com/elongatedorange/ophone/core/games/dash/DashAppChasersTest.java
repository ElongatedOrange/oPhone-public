package com.elongatedorange.ophone.core.games.dash;

import static com.elongatedorange.ophone.core.games.dash.DashDirector.END_TICKS;
import static com.elongatedorange.ophone.core.games.dash.DashSight.CATCH_CART;
import static com.elongatedorange.ophone.core.games.dash.DashSight.CATCH_TICKS;
import static com.elongatedorange.ophone.core.games.dash.DashSight.CATCH_TRAIN;
import static com.elongatedorange.ophone.core.games.dash.DashSight.FRAMES;
import static com.elongatedorange.ophone.core.games.dash.DashSight.chaserBoxes;
import static com.elongatedorange.ophone.core.games.dash.DashSight.distance;
import static com.elongatedorange.ophone.core.games.dash.DashSight.hiddenBy;
import static com.elongatedorange.ophone.core.games.dash.DashSight.loadout;
import static com.elongatedorange.ophone.core.games.dash.DashSight.play;
import static com.elongatedorange.ophone.core.games.dash.DashSight.press;
import static com.elongatedorange.ophone.core.games.dash.DashSight.scene;
import static com.elongatedorange.ophone.core.games.dash.DashSight.toLane;
import static com.elongatedorange.ophone.core.games.dash.DashSight.torsoBox;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.elongatedorange.ophone.core.games.GameShell;
import com.elongatedorange.ophone.core.games.GameShell.State;
import com.elongatedorange.ophone.core.games.dash.DashDirector.Shot;
import com.elongatedorange.ophone.core.games.dash.DashGame.Kind;
import com.elongatedorange.ophone.core.games.dash.DashGame.Obstacle;
import com.elongatedorange.ophone.core.input.GameInput;
import com.elongatedorange.ophone.core.testing.FakePhoneContext;
import com.elongatedorange.ophone.core.ui.scene.Box;
import com.elongatedorange.ophone.core.ui.scene.Scene3D;
import com.elongatedorange.ophone.core.ui.scene.Vec3;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import java.util.function.Supplier;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class DashAppChasersTest {
    @TempDir Path dir;
    private int opened;

    private static final float NEAR_CLEAR = 0.1f;
    private static final float DROP_SLACK = 0.01f;

    private DashApp running(Supplier<DashGame> games) {
        DashApp app = new DashApp(games);
        app.onOpen(new FakePhoneContext(dir.resolve("run" + opened++)));
        assertTrue(app.onTap(GameShell.START_X, GameShell.START_Y));
        assertEquals(State.PLAYING, app.state());
        return app;
    }

    private static List<Box> chaser(Scene3D s, Chaser c) {
        List<Box> out = new ArrayList<>(chaserBoxes(s));
        if (c == Chaser.CREEPER) out.addAll(DashSight.withTexture(s, "white_concrete"));
        return out;
    }

    private static float atTheEye(Scene3D s, Chaser c, String where, List<String> failed) {
        Vec3 eye = s.camera().eye();
        float nearest = Float.MAX_VALUE;
        for (Box b : chaser(s, c)) {
            float d = distance(b, eye);
            nearest = Math.min(nearest, d);
            if (d <= NEAR_CLEAR) {
                failed.add(c + " at the eye (" + d + ") " + where + ", eye " + eye);
                break;
            }
        }
        return nearest;
    }

    @Test
    void tallChasersStayBehindTheNearPlane() {
        List<String> failed = new ArrayList<>();
        for (Chaser c : Chaser.values()) {
            float nearest = Float.MAX_VALUE;
            int frames = 0;
            for (long seed = 1; seed <= 2; seed++) {
                long s = seed;
                DashApp app = running(() -> new DashGame(s, loadout(0, 0, Mount.PIG, c)));
                for (int tick = 0; tick < 1500 && app.state() == State.PLAYING; tick++) {
                    DashGame g = app.current();
                    DashSteer.steer(g);
                    if (tick % 150 == 75 && !g.chaserClose()) {
                        if (g.lane() > 0 && g.stumblesInto(g.lane() - 1)) press(app, GameInput.LEFT);
                        else if (g.lane() < DashGame.LANES - 1 && g.stumblesInto(g.lane() + 1)) press(app, GameInput.RIGHT);
                    }
                    for (int f = 0; f < FRAMES; f++) {
                        nearest = Math.min(nearest, atTheEye(scene(app, f / (float) FRAMES), c,
                                "seed " + seed + " tick " + tick + "+" + f + " " + app.director().shot(), failed));
                        frames++;
                    }
                    app.tick();
                }
            }
            System.out.printf("%s through its runs: %d frames, nearest the eye %.3f%n", c, frames, nearest);
        }
        assertTrue(failed.isEmpty(), failed.size() + " failed, first: " + failed.stream().limit(10).toList());
    }

    @Test
    void aChaserLeftOnARoofKeepsClearOfTheRunner() {
        List<String> failed = new ArrayList<>();
        for (Chaser c : Chaser.values()) {
            DashApp app = running(() -> new DashGame(List.of(Obstacle.train(1, 10f, 2, true, false)), 0f,
                    loadout(0, 0, Mount.PIG, c)));
            float[] seen = watch(app, c, 200, a -> {}, c + " off a roof", failed);
            assertTrue(seen[1] > 0, c + " was up on the roof over the runner on some frame");
            assertTrue(seen[2] > 0.1f || DashCamera.chaserRise(c) > DashCamera.CHASER_RISE,
                    c + " was drawn back for its height: " + seen[2]);
            System.out.printf("%s left on a roof: nearest the eye %.3f, %d frames up over the runner, back %.2f at most%n",
                    c, seen[0], (int) seen[1], seen[2]);
        }
        assertTrue(failed.isEmpty(), failed.size() + " failed, first: " + failed.stream().limit(10).toList());
    }

    @Test
    void aChaserCloseOnARoofKeepsClearOfTheRunner() {
        List<String> failed = new ArrayList<>();
        for (Chaser c : Chaser.values()) {
            float nearest = Float.MAX_VALUE;
            for (int cars = 1; cars <= 2; cars++) {
                for (float z = 2f; z <= (cars == 1 ? 12f : 8f); z++) {
                    float at = z;
                    int n = cars;
                    DashApp app = running(() -> new DashGame(List.of(Obstacle.train(1, at, n, true, false)), 0f,
                            loadout(0, 0, Mount.PIG, c)));
                    nearest = Math.min(nearest, watch(app, c, 90, a -> {}, c + " behind " + n + " cars at " + z, failed)[0]);
                }
            }
            for (int step = 30; step <= 50; step += 5) {
                {
                    GameInput side = step % 10 == 0 ? GameInput.LEFT : GameInput.RIGHT;
                    int when = step;
                    DashApp app = running(() -> new DashGame(List.of(Obstacle.train(1, 10f, 4, true, false)), 0f,
                            loadout(0, 0, Mount.PIG, c)));
                    int[] tick = {0};
                    nearest = Math.min(nearest, watch(app, c, 90, a -> {
                        if (tick[0]++ == when) press(a, side);
                    }, c + " stepping " + side + " off a roof at tick " + when, failed)[0]);
                }
            }
            System.out.printf("%s close on a roof: nearest the eye %.3f%n", c, nearest);
        }
        assertTrue(failed.isEmpty(), failed.size() + " failed, first: " + failed.stream().limit(10).toList());
    }

    @Test
    void aChaserKeepsClearOfARiderAndAFlight() {
        List<String> failed = new ArrayList<>();
        for (Chaser c : Chaser.values()) {
            for (Mount m : Mount.values()) {
                DashApp app = running(() -> new DashGame(List.of(Obstacle.of(Kind.LOW_BEAM, 1, 30f)), 0f, loadout(1, 0, m, c)));
                if (app.director().shot() == Shot.INTRO) press(app, GameInput.FORWARD);
                play(app);
                press(app, GameInput.FORWARD);
                assertEquals(Shot.MOUNT, app.director().shot(), c + " on a " + m);
                boolean[] ducked = {false};
                watch(app, c, 140, a -> {
                    DashGame g = a.current();
                    boolean beam = g.visible().stream().anyMatch(o -> o.kind() == Kind.LOW_BEAM && o.z() > 0f && o.z() < 2.5f);
                    if (beam && !g.sliding()) press(a, GameInput.SNEAK);
                    ducked[0] |= a.lastShown() != null && a.lastShown().duck() >= 1f;
                }, c + " behind a " + m, failed);
                assertTrue(ducked[0], c + ": the " + m + " ducked");
                assertEquals(State.PLAYING, app.state(), c + " on a " + m + ": under the beam");
            }
            DashApp app = running(() -> new DashGame(List.of(Obstacle.powerUp(1, 6f, PowerUp.ELYTRA)), 0f, loadout(0, 0, Mount.PIG, c)));
            float[] flown = {0f};
            watch(app, c, 260, a -> flown[0] = Math.max(flown[0], a.current().flight()), c + " behind a flight", failed);
            assertTrue(flown[0] >= 1f, c + ": the runner flew, " + flown[0]);
        }
        assertTrue(failed.isEmpty(), failed.size() + " failed, first: " + failed.stream().limit(10).toList());
    }

    private static float[] watch(DashApp app, Chaser c, int ticks, Consumer<DashApp> each, String what, List<String> failed) {
        float nearest = Float.MAX_VALUE, most = 0f, lastBehind = Float.NaN, lastGap = Float.NaN;
        int up = 0;
        for (int tick = 0; tick < ticks && app.state() == State.PLAYING; tick++) {
            each.accept(app);
            for (int f = 0; f < FRAMES; f++) {
                Scene3D s = scene(app, f / (float) FRAMES);
                String where = what + ", tick " + tick + "+" + f + " " + app.director().shot();
                nearest = Math.min(nearest, atTheEye(s, c, where, failed));
                DashScene.Shown shown = app.lastShown();
                if (shown.chaserY() > shown.y() + 1f) up++;
                float behind = shown.runnerZ() + shown.chaserKnock() - DashScene.chaserZ(app.current(), shown);
                float gap = shown.chaserGap();
                most = Math.max(most, DashScene.chaserDrop(app.current(), shown));
                if (lastBehind - behind > Math.max(0f, lastGap - gap) + DashChaserClimb.DROP_RETURN / FRAMES + DROP_SLACK) {
                    failed.add(where + ": the chaser came in " + (lastBehind - behind) + " in a frame");
                }
                lastBehind = behind;
                lastGap = gap;
                Box torso = torsoBox(s);
                if (app.director().shot() != Shot.CHASE || torso == null) continue;
                String by = hiddenBy(s, torso, chaser(s, c));
                if (by != null) failed.add(where + ": the chest hidden by " + by + " from " + s.camera().eye());
            }
            app.tick();
        }
        return new float[] {nearest, up, most};
    }

    @Test
    void aCatchNeverHidesTheRunner() {
        List<String> failed = new ArrayList<>();
        for (Chaser c : Chaser.values()) {
            float nearest = Float.MAX_VALUE;
            int hidden = 0, frames = 0;
            for (int totems = 0; totems <= 1; totems++) {
                for (int[] lanes : new int[][] {{1, 0}, {1, 2}, {0, 1}, {2, 1}}) {
                    for (boolean train : new boolean[] {false, true}) {
                        int lane = lanes[0], beside = lanes[1], t = totems;
                        Obstacle o = train ? Obstacle.train(beside, CATCH_TRAIN, 2, false, false) : Obstacle.of(Kind.MINECART, beside, CATCH_CART);
                        DashApp app = running(() -> new DashGame(List.of(o), 0f, loadout(0, t, Mount.PIG, c)));
                        toLane(app, lane);
                        for (int i = 0; i < CATCH_TICKS; i++) play(app);
                        GameInput toward = beside < lane ? GameInput.LEFT : GameInput.RIGHT;
                        press(app, toward);
                        scene(app, 0.5f);
                        press(app, toward);
                        String what = c + " catching from " + lane + " into " + (train ? "a train" : "a cart") + " in " + beside
                                + (t > 0 ? ", offered" : "");
                        assertEquals(Shot.CAUGHT, app.director().shot(), what);
                        for (int tick = 0; tick < END_TICKS && app.state() == State.PLAYING && !DashSight.offerShown(app); tick++) {
                            for (int f = 0; f < FRAMES; f++) {
                                Scene3D s = scene(app, f / (float) FRAMES);
                                String where = what + ", tick " + tick + "+" + f;
                                nearest = Math.min(nearest, atTheEye(s, c, where, failed));
                                Box torso = torsoBox(s);
                                if (torso == null) {
                                    failed.add(where + ": the runner not drawn");
                                    continue;
                                }
                                frames++;
                                String by = hiddenBy(s, torso, chaser(s, c));
                                if (by != null) {
                                    hidden++;
                                    failed.add(where + ": the chest hidden by " + by + " from " + s.camera().eye());
                                }
                            }
                            app.tick();
                        }
                        assertTrue(t > 0 ? DashSight.offerShown(app) : app.state() == State.OVER, what + ": the card is up");
                        Scene3D under = scene(app, 0f);
                        String by = hiddenBy(under, torsoBox(under));
                        if (by != null) failed.add(what + ": under the card the chest hidden by " + by);
                        for (Box b : under.boxes()) {
                            if (DashSight.inside(b, under.camera().eye())) failed.add(what + ": under the card the eye in " + b);
                        }
                    }
                }
            }
            System.out.printf("%s's catches: %d frames, the chest hidden on %d, nearest the eye %.3f%n", c, frames, hidden, nearest);
        }
        assertTrue(failed.isEmpty(), failed.size() + " failed, first: " + failed.stream().limit(10).toList());
    }
}
