package com.elongatedorange.ophone.core.games.dash;

import static com.elongatedorange.ophone.core.games.dash.DashSight.FRAMES;
import static com.elongatedorange.ophone.core.games.dash.DashSight.loadout;
import static com.elongatedorange.ophone.core.games.dash.DashSight.press;
import static com.elongatedorange.ophone.core.games.dash.DashSight.scene;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.elongatedorange.ophone.core.games.GameShell;
import com.elongatedorange.ophone.core.games.GameShell.State;
import com.elongatedorange.ophone.core.games.dash.DashDirector.Shot;
import com.elongatedorange.ophone.core.games.dash.DashGame.Obstacle;
import com.elongatedorange.ophone.core.games.dash.DashScene.Shown;
import com.elongatedorange.ophone.core.games.dash.DashWorld.SetPiece;
import com.elongatedorange.ophone.core.input.GameInput;
import com.elongatedorange.ophone.core.testing.FakePhoneContext;
import com.elongatedorange.ophone.core.ui.scene.Box;
import com.elongatedorange.ophone.core.ui.scene.Camera;
import com.elongatedorange.ophone.core.ui.scene.Scene3D;
import com.elongatedorange.ophone.core.ui.scene.Vec3;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import java.util.function.Supplier;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

class DashAppTallCoverTest {
    @TempDir Path dir;
    private int opened;

    private static final float PULLED = 0.5f;

    private DashApp running(Supplier<DashGame> games) {
        DashApp app = new DashApp(games);
        app.onOpen(new FakePhoneContext(dir.resolve("run" + opened++)));
        assertTrue(app.onTap(GameShell.START_X, GameShell.START_Y));
        assertEquals(State.PLAYING, app.state());
        return app;
    }

    @ParameterizedTest
    @EnumSource(value = Chaser.class, names = {"ENDERMAN", "WITHER", "WARDEN"})
    void aTallChaserAtTheStartPullsTheEyeBackUnderTheTunnel(Chaser c) {
        DashWorld world = new DashWorld(1L);
        DashApp app = running(() -> new DashGame(List.of(Obstacle.train(1, 6f, 8, true, false)), 0f,
                loadout(0, 0, Mount.PIG, c), world));
        List<String> failed = new ArrayList<>();
        int[] seen = watch(app, c, 120, a -> {}, c + " at the start", failed);
        report(c + " at the start", seen, failed);
    }

    @ParameterizedTest
    @EnumSource(value = Chaser.class, names = {"ENDERMAN", "WITHER", "WARDEN"})
    void aTallChaserAfterAStumblePullsTheEyeBackInAMineshaft(Chaser c) {
        DashWorld world = null;
        SetPiece shaft = null;
        for (long seed = 1; seed <= 40 && shaft == null; seed++) {
            DashWorld w = new DashWorld(seed);
            for (SetPiece p : w.setPieces(w.firstExitPortalEnd(), 20_000f)) {
                if (p.kind() == SetPiece.Kind.MINESHAFT && p.from() > w.firstExitPortalEnd() + 100f && p.to() - p.from() > 40f) {
                    world = w;
                    shaft = p;
                    break;
                }
            }
        }
        assertNotNull(shaft, "a long mineshaft at full speed");
        DashWorld w = world;
        float start = shaft.from() - 34f;
        DashApp app = running(() -> new DashGame(List.of(Obstacle.train(2, 4f, 4, false, false),
                Obstacle.train(1, 24f, 10, true, false)), start, loadout(0, 0, Mount.PIG, c), w));
        List<String> failed = new ArrayList<>();
        boolean[] stumbled = {false};
        int[] tick = {0};
        int[] seen = watch(app, c, 90, a -> {
            if (tick[0]++ == 6) press(a, GameInput.RIGHT);
            stumbled[0] |= a.current().chaserClose();
        }, c + " after a stumble", failed);
        assertTrue(stumbled[0], c + ": the runner stumbled");
        report(c + " after a stumble", seen, failed);
    }

    private static void report(String what, int[] seen, List<String> failed) {
        System.out.printf("%s: %d frames, %d up on a roof under a cover with the chaser close, %d of them pulled back%n",
                what, seen[0], seen[1], seen[2]);
        assertTrue(failed.isEmpty(), what + ": " + failed.size() + " failed, first: " + failed.stream().limit(10).toList());
        assertTrue(seen[1] > 20, what + ": frames up on a roof under a cover with the chaser close: " + seen[1]);
        assertTrue(seen[2] > 20, what + ": frames whose eye the cover pull takes back: " + seen[2]);
    }

    private static int[] watch(DashApp app, Chaser c, int ticks, Consumer<DashApp> each, String what, List<String> failed) {
        int frames = 0, roofed = 0, pulled = 0;
        Camera last = null;
        for (int tick = 0; tick < ticks; tick++) {
            assertEquals(State.PLAYING, app.state(), what + ": the run goes on at " + tick);
            each.accept(app);
            for (int f = 0; f < FRAMES; f++) {
                float t = f / (float) FRAMES;
                Scene3D s = scene(app, t);
                DashGame game = app.current();
                Shown shown = app.lastShown();
                Camera camera = s.camera();
                Vec3 eye = camera.eye();
                String where = what + ", tick " + tick + "+" + f + " " + app.director().shot();
                frames++;
                List<Box> boxes = new ArrayList<>(s.boxes());
                float runnerD = game.distance() + (game.offering() ? 0f : game.speed() * t);
                DashScene.setPieceBoxes(game.world(), runnerD, eye.z(), boxes);
                for (Box b : boxes) {
                    if (DashSight.inside(b, eye)) {
                        failed.add(where + ": the eye " + eye + " is inside " + DashSetPiecesTest.texture(b));
                        break;
                    }
                }
                float eyeD = runnerD + eye.z(), runD = runnerD + shown.runnerZ();
                float cover = Float.POSITIVE_INFINITY;
                for (SetPiece p : game.world().setPieces(Math.min(eyeD, runD), Math.max(eyeD, runD) + 1e-3f)) {
                    cover = Math.min(cover, p.cover());
                }
                if (eye.y() > cover - DashCamera.COVER_CLEARANCE + 1e-4f) {
                    failed.add(where + ": the eye at " + eye.y() + " under a cover at " + cover);
                }
                if (last != null) {
                    String cut = DashSight.cut(last, camera);
                    if (cut != null) failed.add(where + ": " + cut);
                }
                last = camera;
                if (cover < Float.POSITIVE_INFINITY && shown.levelY() >= DashGame.ROOF_Y - 1e-3f && shown.chaserLift() > 0.5f) {
                    roofed++;
                    float back = shown.runnerZ() - eye.z();
                    float alone = -DashCamera.eyeZ(0f, shown.flight()) + DashCamera.chaserPull(c) * shown.chaserLift();
                    if (app.director().shot() == Shot.CHASE && back > alone + PULLED) pulled++;
                }
            }
            app.tick();
        }
        return new int[] {frames, roofed, pulled};
    }
}
