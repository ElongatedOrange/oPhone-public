package com.elongatedorange.ophone.core.games.dash;

import static com.elongatedorange.ophone.core.games.dash.DashSight.CATCH_CART;
import static com.elongatedorange.ophone.core.games.dash.DashSight.CATCH_TICKS;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.elongatedorange.ophone.core.data.DashStore;
import com.elongatedorange.ophone.core.data.ScoreStore;
import com.elongatedorange.ophone.core.data.ScoreStore.Unsent;
import com.elongatedorange.ophone.core.games.GameShell;
import com.elongatedorange.ophone.core.games.GameShell.State;
import com.elongatedorange.ophone.core.games.SoloGames;
import com.elongatedorange.ophone.core.games.dash.DashGame.Kind;
import com.elongatedorange.ophone.core.games.dash.DashGame.Obstacle;
import com.elongatedorange.ophone.core.input.GameInput;
import com.elongatedorange.ophone.core.input.KeyCapture;
import com.elongatedorange.ophone.core.os.PhoneOS;
import com.elongatedorange.ophone.core.testing.FakePhoneContext;
import com.elongatedorange.ophone.core.testing.RecordingCanvas;
import com.elongatedorange.ophone.core.ui.FigureLayout.Overlay;
import com.elongatedorange.ophone.core.ui.FigurePose;
import com.elongatedorange.ophone.core.ui.ImageRef;
import com.elongatedorange.ophone.core.ui.SkinInfo;
import com.elongatedorange.ophone.core.ui.Theme;
import com.elongatedorange.ophone.core.ui.scene.Box;
import com.elongatedorange.ophone.core.ui.scene.Face;
import com.elongatedorange.ophone.core.ui.scene.Scene3D;
import com.elongatedorange.ophone.core.ui.scene.TextureRef;
import com.elongatedorange.ophone.core.ui.scene.Vec3;
import com.elongatedorange.ophone.protocol.AppCategory;
import com.elongatedorange.ophone.protocol.Game;
import com.elongatedorange.ophone.protocol.ScoreRules;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import com.elongatedorange.ophone.core.os.App;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.EnumMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Supplier;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class DashAppTest {
    @TempDir Path dir;
    FakePhoneContext ctx;

    @BeforeEach
    void setUp() {
        ctx = new FakePhoneContext(dir);
    }

    private static DashGame empty() {
        return new DashGame(List.of(), 0f);
    }

    private static DashGame crash() {
        return new DashGame(List.of(Obstacle.of(Kind.MINECART, 1, 3f + DashGame.MINECART_HALF_LENGTH)), 0f);
    }

    private DashApp open(Supplier<DashGame> games) {
        DashApp app = new DashApp(games);
        app.onOpen(ctx);
        return app;
    }

    private static void tapButton(DashApp app) {
        assertTrue(app.onTap(GameShell.START_X, GameShell.START_Y));
    }

    private DashApp running(Supplier<DashGame> games) {
        DashApp app = open(games);
        tapButton(app);
        assertEquals(State.PLAYING, app.state());
        return app;
    }

    private static void press(DashApp app, GameInput input) {
        app.onGameInput(input, true);
        app.onGameInput(input, false);
    }

    private static void tickUntilOver(DashApp app) {
        for (int i = 0; i < 100 && app.state() == State.PLAYING; i++) app.tick();
        assertEquals(State.OVER, app.state());
    }

    private static void waitOutTheGuard(DashApp app) {
        for (int i = 0; i < GameShell.OVER_GUARD_TICKS; i++) app.tick();
    }

    private static List<String> draw(DashApp app) {
        RecordingCanvas c = new RecordingCanvas();
        app.draw(c, 0f);
        return c.calls();
    }

    private static boolean drew(List<String> calls, String textPrefix) {
        return calls.stream().anyMatch(s -> s.startsWith("text(" + textPrefix));
    }

    private static FigurePose pose(DashApp app) {
        assertTrue(draw(app).stream().anyMatch(s -> s.startsWith("scene(")), "the 3D scene is drawn");
        return app.shownPose();
    }

    private static int index(List<String> calls, String prefix) {
        for (int i = 0; i < calls.size(); i++) if (calls.get(i).startsWith(prefix)) return i;
        return -1;
    }

    private static float runnerX(DashApp app, float partialTick) {
        RecordingCanvas c = new RecordingCanvas();
        app.draw(c, partialTick);
        return c.scenes().get(0).camera().eye().x() / 0.6f;
    }

    @Test
    void identity() {
        DashApp app = new DashApp();
        assertEquals("dash", app.id());
        assertEquals("Minecart Dash", app.title());
        assertEquals(new ImageRef.Builtin("app/dash"), app.icon());
        assertEquals(SoloGames.FOLDER, app.folder());
        assertEquals(AppCategory.GAME, app.category());
        assertEquals(DashApp.ID, Game.DASH.id(), "bests are kept under the id the game always had");
    }

    @Test
    void isOneOfTheSoloGamesAndRunsInTheShell() {
        assertTrue(SoloGames.all().stream().anyMatch(a -> a instanceof DashApp && a instanceof GameShell<?>));
    }

    @Test
    void aBestFromTheOldGameIsNotTheBest() throws IOException {
        Path old = Files.createDirectory(dir.resolve("old"));
        Files.writeString(old.resolve("scores.json"), "{\"dash\":412,\"orematch\":90}");
        FakePhoneContext oldPhone = new FakePhoneContext(old);
        DashApp app = new DashApp(DashAppTest::empty);
        app.onOpen(oldPhone);
        assertTrue(drew(draw(app), "Best 0,"));
        assertEquals(90, oldPhone.scores().best("orematch"), "other games keep theirs");
    }

    @Test
    void menuShowsBestScoreAndBothControlSchemes() {
        ctx.scores().submit("dash", 321);
        DashApp app = open(DashAppTest::empty);
        assertEquals(State.MENU, app.state());
        List<String> calls = draw(app);
        assertTrue(drew(calls, "Minecart Dash,"));
        assertTrue(drew(calls, "Best 321,"));
        assertTrue(drew(calls, "Keys: left and right change lane,"));
        assertTrue(drew(calls, "jump jumps, sneak slides,,"));
        assertTrue(drew(calls, "forward uses a saddle or a totem,"));
        assertTrue(drew(calls, "Tap: either side to change lane,"));
        assertTrue(drew(calls, "top middle to jump, bottom to slide,,"));
        assertTrue(drew(calls, "the saddle button to ride,"));
        assertTrue(drew(calls, "Start,"));
        assertTrue(drew(calls, "Leaderboard,"));
        assertFalse(drew(calls, "Score,"), "no score is counted on the menu");
        assertTrue(calls.stream().anyMatch(s -> s.startsWith("scene(")));
        assertEquals(FigurePose.STAND, app.shownPose());
    }

    @Test
    void everyHelpLineFitsTheMenuCard() {
        DashApp app = open(DashAppTest::empty);
        long helpLines = draw(app).stream().filter(s -> s.startsWith("text(") && s.contains(", 14.0, REGULAR")).count();
        assertEquals(8, helpLines, "all eight lines of help are on the card, none shrunk");
    }

    @Test
    void theLeaderboardOpensFromTheMenu() {
        DashApp app = open(DashAppTest::empty);
        assertTrue(app.onTap(GameShell.BOARD_X, GameShell.BOARD_Y));
        assertEquals(State.BOARD, app.state());
        assertTrue(app.onBack());
        assertEquals(State.MENU, app.state());
    }

    @Test
    void keyCaptureIsGameOnlyWhileRunning() {
        DashApp app = open(DashAppTest::crash);
        assertEquals(KeyCapture.NONE, app.keyCapture());
        tapButton(app);
        assertEquals(KeyCapture.GAME, app.keyCapture());
        app.onPause();
        assertEquals(KeyCapture.NONE, app.keyCapture());
        app.onTap(180, 400);
        assertEquals(KeyCapture.GAME, app.keyCapture());
        tickUntilOver(app);
        assertTrue(app.current().over());
        assertEquals(KeyCapture.NONE, app.keyCapture());
    }

    @Test
    void movementInputsSteerTheRunnerOnPress() {
        DashApp app = running(DashAppTest::empty);
        assertTrue(app.onGameInput(GameInput.LEFT, true));
        assertEquals(0, app.current().lane());
        assertTrue(app.onGameInput(GameInput.LEFT, false));
        assertEquals(0, app.current().lane(), "release does nothing");
        press(app, GameInput.RIGHT);
        press(app, GameInput.RIGHT);
        assertEquals(2, app.current().lane());
        press(app, GameInput.JUMP);
        assertTrue(app.current().airborne());
        press(app, GameInput.SNEAK);
        assertTrue(app.current().sliding());
        press(app, GameInput.FORWARD);
        press(app, GameInput.BACK);
        assertEquals(2, app.current().lane());
    }

    @Test
    void aHeldKeyDoesNotRepeatLaneChanges() {
        DashApp app = running(DashAppTest::empty);
        app.onGameInput(GameInput.RIGHT, true);
        app.onGameInput(GameInput.RIGHT, true);
        app.onGameInput(GameInput.RIGHT, true);
        assertEquals(2, app.current().lane());
        app.onGameInput(GameInput.LEFT, true);
        app.onGameInput(GameInput.LEFT, true);
        assertEquals(1, app.current().lane(), "a second down without an up is ignored");
        app.onGameInput(GameInput.LEFT, false);
        app.onGameInput(GameInput.LEFT, true);
        assertEquals(0, app.current().lane());
    }

    @Test
    void pauseForgetsHeldKeys() {
        DashApp app = running(DashAppTest::empty);
        app.onGameInput(GameInput.LEFT, true);
        app.onPause();
        app.onTap(180, 400);
        app.onGameInput(GameInput.RIGHT, true);
        app.onGameInput(GameInput.LEFT, true);
        assertEquals(0, app.current().lane());
    }

    @Test
    void movementInputsAreNotTakenOnTheMenu() {
        DashApp app = open(DashAppTest::empty);
        assertFalse(app.onGameInput(GameInput.LEFT, true));
        assertEquals(1, app.current().lane());
    }

    @Test
    void pointerPlayUsesScreenThirds() {
        DashApp app = running(DashAppTest::empty);
        assertTrue(app.onTap(60, 400));
        assertEquals(0, app.current().lane());
        app.onTap(300, 700);
        app.onTap(300, 100);
        assertEquals(2, app.current().lane());
        app.onTap(180, 300);
        assertTrue(app.current().airborne());
        app.onTap(180, 600);
        assertTrue(app.current().sliding());
        assertEquals(2, app.current().lane());
    }

    @Test
    void firstBackPausesSecondBackLeaves() {
        DashApp app = new DashApp(DashAppTest::empty);
        PhoneOS os = new PhoneOS(ctx, List.of(app));
        os.tap(180, 400);
        os.openApp("dash");
        os.tap(GameShell.START_X, GameShell.START_Y);
        assertEquals(KeyCapture.GAME, os.keyCapture());
        assertTrue(os.back());
        assertEquals("dash", os.foregroundAppId());
        assertEquals(State.PAUSED, app.state());
        assertEquals(KeyCapture.NONE, os.keyCapture());
        float at = app.current().distance();
        os.tick(true);
        assertEquals(at, app.current().distance());
        assertTrue(drew(draw(app), "Paused,"));
        assertTrue(os.back());
        assertEquals("", os.foregroundAppId());
    }

    @Test
    void backOnTheMenuAndTheGameOverCardLeaves() {
        DashApp app = open(DashAppTest::crash);
        assertFalse(app.onBack());
        tapButton(app);
        tickUntilOver(app);
        assertTrue(app.current().over());
        assertFalse(app.onBack());
    }

    @Test
    void pauseForegroundPausesRun() {
        DashApp app = new DashApp(DashAppTest::empty);
        PhoneOS os = new PhoneOS(ctx, List.of(app));
        os.tap(180, 400);
        os.openApp("dash");
        os.tap(GameShell.START_X, GameShell.START_Y);
        os.tick(true);
        os.pauseForeground();
        assertEquals(State.PAUSED, app.state());
        assertEquals(KeyCapture.NONE, os.keyCapture());
        os.resumeForeground();
        assertEquals(State.PAUSED, app.state(), "returning to the phone does not resume the run by itself");
        assertEquals(KeyCapture.NONE, os.keyCapture());
        float at = app.current().distance();
        os.tick(true);
        assertEquals(at, app.current().distance());
        List<String> calls = draw(app);
        assertTrue(drew(calls, "Paused,"));
        assertTrue(drew(calls, "Tap to continue,"));
        os.tap(60, 400);
        assertEquals(State.PLAYING, app.state());
        assertEquals(1, app.current().lane());
        assertEquals(KeyCapture.GAME, os.keyCapture());
        os.tick(true);
        assertTrue(app.current().distance() > at);
    }

    @Test
    void pauseOnTheMenuDoesNothing() {
        DashApp app = open(DashAppTest::empty);
        app.onPause();
        app.onResume();
        assertEquals(State.MENU, app.state());
        assertTrue(drew(draw(app), "Start,"));
    }

    @Test
    void aPausedRunnerHoldsItsPoseAndItsPlace() {
        DashApp app = running(DashAppTest::empty);
        for (int i = 0; i < 5; i++) app.tick();
        press(app, GameInput.LEFT);
        press(app, GameInput.JUMP);
        app.tick();
        app.onPause();
        assertEquals(FigurePose.JUMP, pose(app), "the pause card is over the run as it was, not over a standing figure");
        assertEquals(draw(app), draw(app));
        RecordingCanvas early = new RecordingCanvas(), late = new RecordingCanvas();
        app.draw(early, 0.1f);
        app.draw(late, 0.9f);
        assertEquals(early.calls(), late.calls(), "nothing moves between frames while paused");
        assertEquals(early.scenes(), late.scenes(), "the scene itself is the same");
    }

    @Test
    void underACardTheSceneIsNotBuiltAgain() {
        DashApp menu = open(DashAppTest::empty);
        assertTrue(scene(menu, 0.2f) == scene(menu, 0.7f), "the menu card's scene is reused");
        DashApp app = running(DashAppTest::empty);
        for (int i = 0; i < 5; i++) app.tick();
        assertTrue(scene(app, 0.2f) != scene(app, 0.2f), "while playing every frame is built");
        app.onPause();
        Scene3D paused = scene(app, 0.3f);
        assertTrue(paused == scene(app, 0.9f), "the pause card's scene is reused");
        RecordingCanvas slim = new RecordingCanvas();
        slim.skin = new SkinInfo(true, EnumSet.noneOf(Overlay.class));
        app.draw(slim, 0.9f);
        assertTrue(paused != slim.scenes().get(0), "a skin that changes under the card is drawn");
        app.onTap(180, 400);
        assertTrue(scene(app, 0.5f) != scene(app, 0.5f), "playing again");
    }

    @Test
    void gameOverShowsCardSavesBestAndPlayAgainRestarts() {
        AtomicInteger made = new AtomicInteger();
        DashApp app = open(() -> made.getAndIncrement() < 2 ? crash() : empty());
        ctx.scores().submit("dash", 1);
        tapButton(app);
        DashGame first = app.current();
        tickUntilOver(app);
        assertTrue(first.over());
        assertEquals(3, first.score());
        assertEquals(3, ctx.scores().best("dash"));
        List<String> calls = draw(app);
        assertTrue(drew(calls, "Run Over,"));
        assertTrue(drew(calls, "New best,"));
        assertTrue(drew(calls, "3,"));
        assertTrue(drew(calls, "Best 3,"));
        assertTrue(drew(calls, "Play Again,"));
        assertTrue(drew(calls, "Leaderboard,"));
        assertTrue(calls.stream().anyMatch(s -> s.startsWith("scene(")));
        assertEquals(FigurePose.STAND, app.shownPose());
        assertFalse(app.onTap(GameShell.START_X, GameShell.START_Y), "a tap meant for the run does not start the next");
        waitOutTheGuard(app);
        assertFalse(app.onTap(180, 100), "taps outside the buttons do nothing");
        tapButton(app);
        assertNotSame(first, app.current());
        assertEquals(KeyCapture.GAME, app.keyCapture());
        assertFalse(drew(draw(app), "Run Over,"));
        assertEquals(3, new ScoreStore(dir).best("dash"));
    }

    @Test
    void bestKeepsAHigherEarlierScore() {
        ctx.scores().submit("dash", 900);
        DashApp app = running(DashAppTest::crash);
        tickUntilOver(app);
        List<String> calls = draw(app);
        assertTrue(drew(calls, "Score,"));
        assertTrue(drew(calls, "3,"));
        assertTrue(drew(calls, "Best 900,"));
        assertFalse(drew(calls, "New best,"));
    }

    @Test
    void failedSaveDoesNotThrowOrBlockPlay() {
        FakePhoneContext failing = new FakePhoneContext(dir) {
            @Override public ScoreStore scores() { throw new IllegalStateException("disk gone"); }
        };
        DashApp app = new DashApp(DashAppTest::crash);
        app.onOpen(failing);
        assertTrue(drew(draw(app), "Best 0,"));
        tapButton(app);
        tickUntilOver(app);
        List<String> calls = draw(app);
        assertTrue(drew(calls, "Run Over,"));
        assertTrue(drew(calls, "Best 3,"));
        waitOutTheGuard(app);
        tapButton(app);
        assertEquals(KeyCapture.GAME, app.keyCapture());
    }

    @Test
    void aFinishedRunWaitsForTheLeaderboardWithItsPlayTime() {
        DashApp app = running(DashAppTest::empty);
        for (int i = 0; i < 30; i++) app.tick();
        int score = (int) Math.floor(DashSight.distanceAfter(30));
        app.onClose();
        assertEquals(score, ctx.scores().best("dash"));
        assertEquals(List.of(new Unsent(Game.DASH, score, 2, "Player")), ctx.scores().unsent("Player"));
    }

    @Test
    void secondBackFromPauseRecordsTheAbandonedRunOnce() {
        DashApp app = new DashApp(DashAppTest::empty);
        PhoneOS os = new PhoneOS(ctx, List.of(app));
        os.tap(180, 400);
        os.openApp("dash");
        os.tap(GameShell.START_X, GameShell.START_Y);
        for (int i = 0; i < 30; i++) os.tick(true);
        assertTrue(os.back());
        assertEquals(0, ctx.scores().best("dash"), "pausing does not record");
        assertTrue(os.back());
        assertEquals("", os.foregroundAppId());
        assertEquals((int) Math.floor(DashSight.distanceAfter(30)), ctx.scores().best("dash"));
        assertEquals(1, ctx.scores().unsent("Player").size());
    }

    private static DashGame crashWithATotem() {
        return new DashGame(List.of(Obstacle.of(Kind.MINECART, 1, 3f + DashGame.MINECART_HALF_LENGTH),
                Obstacle.of(Kind.MINECART, 0, 20f)), 0f, new DashLoadout(null, 0, 1, Mount.PIG, Chaser.ZOMBIE));
    }

    private static void tickUntilOffered(DashApp app) {
        for (int i = 0; i < 100 + DashDirector.END_TICKS && !(app.current().offering() && !app.director().holdsWorld()); i++) {
            app.tick();
        }
        assertTrue(app.current().offering());
        assertFalse(app.director().holdsWorld());
    }

    @Test
    void theOfferDoesNotRunDownWhilePaused() {
        DashApp app = running(DashAppTest::crashWithATotem);
        tickUntilOffered(app);
        assertEquals(State.PLAYING, app.state(), "the offer is part of the run");
        for (int i = 0; i < 3; i++) app.tick();
        int left = app.current().offerTicks();
        assertEquals(DashGame.OFFER_TICKS - 3, left);
        assertEquals(zNear(scene(app, 0f), "tnt_side", 1.5f, 20f), zNear(scene(app, 0.5f), "tnt_side", 1.5f, 20f), 0f,
                "the world does not scroll between ticks during the offer");
        app.onPause();
        assertEquals(State.PAUSED, app.state());
        for (int i = 0; i < 200; i++) app.tick();
        assertEquals(left, app.current().offerTicks(), "paused, the offer waits");
        assertTrue(app.current().offering());
        assertTrue(app.onTap(180, 400));
        assertEquals(State.PLAYING, app.state());
        for (int i = 1; i < left; i++) app.tick();
        assertEquals(State.PLAYING, app.state());
        app.tick();
        assertEquals(State.OVER, app.state(), "the offer ran out");
        assertEquals(DashGame.End.CRASH, app.current().end());
        assertEquals(1, ctx.scores().unsent("Player").size());
    }

    @Test
    void closingTheAppDuringTheOfferRecordsTheRunOnce() {
        DashApp app = running(DashAppTest::crashWithATotem);
        tickUntilOffered(app);
        int score = app.current().score();
        assertTrue(score > 0);
        app.onClose();
        assertEquals(score, ctx.scores().best("dash"));
        List<Unsent> runs = ctx.scores().unsent("Player");
        assertEquals(1, runs.size());
        assertEquals(score, runs.get(0).score());
        app.onOpen(ctx);
        for (int i = 0; i < 100; i++) app.tick();
        app.onClose();
        assertEquals(1, ctx.scores().unsent("Player").size(), "recorded once");
    }

    @Test
    void closingOnTheMenuRecordsNothing() {
        DashApp app = open(DashAppTest::empty);
        app.onClose();
        assertEquals(0, ctx.scores().best("dash"));
        assertTrue(ctx.scores().unsent("Player").isEmpty());
    }

    @Test
    void reopeningShowsTheMenu() {
        DashApp app = running(DashAppTest::empty);
        app.onClose();
        app.onOpen(ctx);
        assertEquals(KeyCapture.NONE, app.keyCapture());
        assertTrue(drew(draw(app), "Start,"));
    }

    @Test
    void runnerPosesAlternateEveryFourTicksAndShowJumpAndSlide() {
        DashApp app = running(DashAppTest::empty);
        for (int t = 0; t < 12; t++) {
            assertEquals((t / 4) % 2 == 0 ? FigurePose.RUN_A : FigurePose.RUN_B, pose(app), "tick " + t);
            app.tick();
        }
        press(app, GameInput.JUMP);
        assertEquals(FigurePose.JUMP, pose(app));
        press(app, GameInput.SNEAK);
        assertEquals(FigurePose.SLIDE, pose(app));
    }

    @Test
    void drawsTheScoreOverOneSceneWithTheObstaclesInIt() {
        List<Obstacle> course = List.of(
                Obstacle.of(Kind.MINECART, 0, 40f), Obstacle.diamond(1, 20f, 0f),
                Obstacle.of(Kind.LOW_BEAM, 2, 10f), Obstacle.of(Kind.GAP, 2, 30f));
        DashApp app = running(() -> new DashGame(course, 0f));
        for (int i = 0; i < 21; i++) app.tick();
        int score = (int) Math.floor(DashSight.distanceAfter(21));
        assertTrue(score > 0 && app.current().distance() < 10f, "scoring, the beam at 10 still ahead");
        RecordingCanvas c = new RecordingCanvas();
        app.draw(c, 0f);
        assertTrue(drew(c.calls(), "Score,"));
        assertTrue(drew(c.calls(), score + ","));
        assertEquals(1, c.scenes().size());
        TextureRef tnt = new TextureRef.Block("minecraft:block/tnt_side");
        assertTrue(c.scenes().get(0).boxes().stream().anyMatch(b -> b.faces().values().stream().anyMatch(f -> f.texture().equals(tnt))),
                "the minecart is in the scene");
        assertTrue(index(c.calls(), "scene(") < index(c.calls(), "text(Score,"), "the HUD is over the scene");
    }

    @Test
    void drawnRunnerReachesTheNewLaneWithinTwoTicks() {
        DashApp app = running(DashAppTest::empty);
        float middle = runnerX(app, 0f);
        press(app, GameInput.LEFT);
        app.tick();
        float halfway = runnerX(app, 0.5f);
        assertTrue(halfway > middle && halfway < middle + 1.5f, "interpolated within the tick: " + halfway);
        app.tick();
        assertEquals(middle + 1.5f, runnerX(app, 1f), 0.001f, "in the new lane by the end of the second tick");
    }

    private static Scene3D scene(DashApp app, float partialTick) {
        RecordingCanvas c = new RecordingCanvas();
        app.draw(c, partialTick);
        return c.scenes().get(0);
    }

    private static boolean textured(Box b, String block) {
        return b.faces().values().stream().anyMatch(f -> f.texture().equals(new TextureRef.Block("minecraft:block/" + block)));
    }

    private static float zNear(Scene3D scene, String block, float x, float z) {
        float best = Float.NaN;
        for (Box b : scene.boxes()) {
            Vec3 o = b.transform().transformPoint(new Vec3(0, 0, 0));
            if (!textured(b, block) || Math.abs(o.x() - x) > 0.01f) continue;
            if (Float.isNaN(best) || Math.abs(o.z() - z) < Math.abs(best - z)) best = o.z();
        }
        assertFalse(Float.isNaN(best), "no " + block + " at x " + x);
        return best;
    }

    private static float furnaceZ(Scene3D scene) {
        float best = Float.NaN;
        for (Box b : scene.boxes()) {
            var north = b.faces().get(Face.NORTH);
            if (north == null || !north.texture().equals(new TextureRef.Block("minecraft:block/furnace_front_on"))) continue;
            float z = b.transform().transformPoint(b.from()).z();
            if (Float.isNaN(best) || z < best) best = z;
        }
        assertFalse(Float.isNaN(best), "a rolling train is drawn");
        return best;
    }

    @Test
    void theWorldScrollsBetweenTicks() {
        DashApp app = running(() -> new DashGame(List.of(Obstacle.of(Kind.MINECART, 0, 20f),
                Obstacle.train(2, 30f, 1, false, true)), 0f));
        for (int i = 0; i < 3; i++) app.tick();
        float speed = app.current().speed();
        Scene3D now = scene(app, 0f), half = scene(app, 0.5f);
        app.tick();
        Scene3D next = scene(app, 0f);
        float cartNow = zNear(now, "tnt_side", 1.5f, 20f), cartNext = zNear(next, "tnt_side", 1.5f, 20f);
        float cartHalf = zNear(half, "tnt_side", 1.5f, 20f);
        assertEquals(cartNow - speed, cartNext, 1e-3f, "a tick moves the minecart by the speed");
        assertTrue(cartHalf < cartNow - 1e-3f && cartHalf > cartNext + 1e-3f,
                "half way through the tick the minecart is between: " + cartNow + " " + cartHalf + " " + cartNext);
        assertEquals((cartNow + cartNext) / 2, cartHalf, 1e-3f);
        float tileNow = zNear(now, "gravel", 0f, 5f);
        float tileNext = zNear(next, "gravel", 0f, tileNow - speed);
        float tileHalf = zNear(half, "gravel", 0f, tileNow - speed / 2);
        assertEquals(tileNow - speed, tileNext, 1e-3f, "a tick scrolls the track by the speed");
        assertTrue(tileHalf < tileNow - 1e-3f && tileHalf > tileNext + 1e-3f,
                "half way through the tick the track is between: " + tileNow + " " + tileHalf + " " + tileNext);
        float trainNow = furnaceZ(now), trainHalf = furnaceZ(half), trainNext = furnaceZ(next);
        assertEquals(trainNow - speed * (1 + DashGame.ROLL), trainNext, 1e-3f, "a tick moves the rolling train on by both speeds");
        assertEquals((trainNow + trainNext) / 2, trainHalf, 1e-3f, "half way through the tick it is half way");
    }

    private static final TextureRef ZOMBIE = new TextureRef.Entity("minecraft:textures/entity/zombie/zombie.png", 64, 64);

    private static Box chaserHead(Scene3D scene) {
        List<Box> zombie = scene.boxes().stream()
                .filter(b -> b.faces().values().stream().anyMatch(f -> f.texture().equals(ZOMBIE))).toList();
        assertFalse(zombie.isEmpty(), "the chaser is drawn");
        return zombie.get(0);
    }

    private static Vec3 chaserAt(Scene3D scene) {
        return chaserHead(scene).transform().transformPoint(new Vec3(0, 0, 0));
    }

    @Test
    void nothingMovesUnderACard() {
        List<Obstacle> course = List.of(Obstacle.train(0, 50f, 2, false, true), Obstacle.train(2, 40f, 2, true, false));
        DashApp app = running(() -> new DashGame(course, 0f));
        for (int i = 0; i < DashGame.START_CHASE_TICKS + 5; i++) app.tick();
        DashGame g = app.current();
        assertTrue(g.chaserGap() > g.prevChaserGap(), "the chaser is falling back");
        assertTrue(chaserAt(scene(app, 0.1f)).z() > chaserAt(scene(app, 0.9f)).z(), "playing, the chaser moves between ticks");
        assertTrue(furnaceZ(scene(app, 0.1f)) > furnaceZ(scene(app, 0.9f)), "and so does the rolling train");
        app.onPause();
        Scene3D early = scene(app, 0.1f), late = scene(app, 0.9f);
        assertEquals(early, late, "nothing moves under the pause card");
        assertEquals(chaserAt(early), chaserAt(late));
        assertEquals(furnaceZ(early), furnaceZ(late));
        assertTrue(textured(early.boxes(), "oak_planks"), "the trains are under the card");
    }

    private static boolean textured(List<Box> boxes, String block) {
        return boxes.stream().anyMatch(b -> textured(b, block));
    }

    private static DashGame crashLeftWithATotem() {
        float front = 10.5f * DashGame.START_SPEED;
        return new DashGame(List.of(Obstacle.of(Kind.MINECART, 0, front + DashGame.MINECART_HALF_LENGTH)), 0f,
                new DashLoadout(null, 0, 1, Mount.PIG, Chaser.ZOMBIE));
    }

    @Test
    void theOfferFreezesEverythingDrawn() {
        DashApp app = running(DashAppTest::crashLeftWithATotem);
        for (int i = 0; i < 10; i++) app.tick();
        press(app, GameInput.LEFT);
        app.tick();
        assertTrue(app.current().offering(), "the crash opens the offer");
        while (app.director().holdsWorld()) app.tick();
        Scene3D at = scene(app, 0f);
        assertEquals(at, scene(app, 0.7f), "nothing moves between ticks");
        for (int i = 0; i < 5; i++) {
            app.tick();
            assertEquals(at, scene(app, 0.3f), "nor from tick to tick: no lane slide, stride, spin or flap, tick " + i);
        }
    }

    @Test
    void theChaserFollowsTheRunnersLaneFourTicksLate() {
        DashApp app = running(DashAppTest::empty);
        app.tick();
        press(app, GameInput.LEFT);
        for (int i = 1; i <= 4; i++) {
            app.tick();
            assertEquals(0f, chaserAt(scene(app, 1f)).x(), 1e-4f, "still in the middle lane, tick " + i);
        }
        app.tick();
        assertEquals(0.75f, chaserAt(scene(app, 1f)).x(), 1e-4f, "where the runner was drawn 4 ticks ago");
        assertEquals(0.75f / 2, chaserAt(scene(app, 0.5f)).x(), 1e-4f, "sliding there between ticks");
        app.tick();
        assertEquals(1.5f, chaserAt(scene(app, 1f)).x(), 1e-4f, "in the runner's lane");
    }

    @Test
    void aCaughtRunnerHasTheChaserRightBehind() {
        DashApp app = running(() -> new DashGame(List.of(Obstacle.of(Kind.MINECART, 0, CATCH_CART)), 0f));
        for (int i = 0; i < CATCH_TICKS; i++) app.tick();
        assertTrue(app.current().chaserGap() > DashGame.CHASE_CLOSE + 1f, "the chaser has fallen back");
        press(app, GameInput.LEFT);
        press(app, GameInput.LEFT);
        assertEquals(DashGame.End.CAUGHT, app.current().end());
        tickUntilOver(app);
        Scene3D under = scene(app, 0f);
        float head = chaserAt(under).z();
        assertTrue(head > -DashGame.CHASE_CLOSE && head < -0.3f, "the chaser has the runner: its head at " + head);
        List<float[]> legs = new ArrayList<>();
        for (Box b : under.boxes()) if (DashSetPiecesTest.texture(b).contains("zombie")) legs.add(DashSetPiecesTest.bounds(b));
        legs.sort(java.util.Comparator.comparingDouble(r -> r[1]));
        assertTrue(legs.size() >= 6, "the chaser drawn");
        float feet = (legs.get(0)[2] + legs.get(0)[5] + legs.get(1)[2] + legs.get(1)[5]) / 4;
        assertEquals(app.lastShown().runnerZ() - DashCast.LUNGE_TO, feet, 0.1f, "its feet at the lunge's end");
    }

    private DashApp onATrain(float distance, float ahead, int cars) {
        return running(() -> {
            DashGame g = new DashGame(List.of(Obstacle.train(1, ahead, cars, false, false)), distance);
            g.protect(DashGame.INVULN_TICKS);
            return g;
        });
    }

    private static float[] carSpan(Scene3D scene, float x) {
        TextureRef cart = new TextureRef.Entity("minecraft:textures/entity/minecart.png", 64, 32);
        float lo = Float.MAX_VALUE, hi = -Float.MAX_VALUE;
        for (Box b : scene.boxes()) {
            if (b.faces().values().stream().noneMatch(f -> f.texture().equals(cart))) continue;
            Vec3 from = b.transform().transformPoint(b.from()), to = b.transform().transformPoint(b.to());
            if (Math.abs((from.x() + to.x()) / 2 - x) > 0.01f) continue;
            lo = Math.min(lo, Math.min(from.z(), to.z()));
            hi = Math.max(hi, Math.max(from.z(), to.z()));
        }
        return lo <= hi ? new float[] {lo, hi} : null;
    }

    @Test
    void theChaserClimbsOntoATrainSmoothly() {
        DashApp app = onATrain(0f, 8f, 2);
        float base = chaserAt(scene(app, 0f)).y(), last = base, top = base, climb = 0.3f;
        float tickStart = last;
        for (int tick = 0; tick < 75; tick++) {
            for (float t = 0.25f; t <= 1f; t += 0.25f) {
                float y = chaserAt(scene(app, t)).y();
                assertTrue(y - last <= climb / 4 + 1e-4f, "the chaser jumps up from " + last + " to " + y
                        + " at tick " + tick + " + " + t);
                last = y;
                top = Math.max(top, y);
            }
            assertTrue(last - tickStart <= climb + 1e-4f, "it climbs at most 0.3 a tick, tick " + tick);
            tickStart = last;
            app.tick();
            assertEquals(State.PLAYING, app.state());
        }
        assertEquals(base + DashGame.ROOF_Y, top, 1e-4f, "it climbed onto the roof");
        assertEquals(base, last, 1e-4f, "and came down past the train's back");
    }

    @Test
    void theChaserNeverClipsIntoACar() {
        for (float distance : new float[] {0f, 6000f}) {
            for (int cars : new int[] {1, 4}) {
                DashApp app = onATrain(distance, 12f, cars);
                assertEquals(distance == 0f ? DashGame.START_SPEED : DashGame.MAX_SPEED, app.current().speed(), 1e-6f);
                float base = chaserAt(scene(app, 0f)).y();
                boolean met = false;
                for (int tick = 0; tick < 90; tick++) {
                    for (float t = 0f; t < 1f; t += 0.25f) {
                        Scene3D scene = scene(app, t);
                        Vec3 at = chaserAt(scene);
                        float[] span = carSpan(scene, at.x());
                        if (span == null || at.z() <= span[0] || at.z() >= span[1]) continue;
                        met = true;
                        assertTrue(at.y() - base >= DashGame.ROOF_Y - DashGame.STEP_UP - 1e-4f, "distance " + distance + ", "
                                + cars + " cars: the chaser is inside a car at height " + (at.y() - base) + ", tick " + tick + " + " + t);
                    }
                    app.tick();
                    assertEquals(State.PLAYING, app.state());
                }
                assertTrue(met, "the train passed the chaser, distance " + distance + ", " + cars + " cars");
            }
        }
    }

    private static Vec3 runnerRoot(Scene3D scene) {
        for (Box b : scene.boxes()) {
            if (b.faces().values().stream().anyMatch(f -> f.texture() instanceof TextureRef.Skin)) {
                return b.transform().transformPoint(new Vec3(0, 0, 0)).minus(new Vec3(0, 24f / 16 * 0.9375f, 0));
            }
        }
        return null;
    }

    @Test
    void aThrownRiderIsNeverDrawnInsideATrain() {
        float step = DashGame.ROOF_Y - DashGame.STEP_UP, ease = 0.8f;
        for (float distance : new float[] {0f, 6000f}) {
            for (int cars : new int[] {1, 4}) {
                String at = "distance " + distance + ", " + cars + " cars";
                DashApp app = running(() -> {
                    DashGame g = new DashGame(List.of(Obstacle.train(1, 8f, cars, false, false)), distance,
                            new DashLoadout(null, 1, 0, Mount.PIG, Chaser.ZOMBIE));
                    assertTrue(g.useSaddle());
                    return g;
                });
                float speed = app.current().speed();
                boolean thrown = false, held = false, wasHeld = false;
                Float lastZ = null, lastY = null, lastEye = null;
                int lastSample = -2, sample = 0;
                for (int tick = 0; tick < 80; tick++) {
                    for (float t = 0f; t < 1f; t += 0.25f, sample++) {
                        Scene3D scene = scene(app, t);
                        String when = at + ", tick " + tick + " + " + t;
                        float eye = scene.camera().eye().z();
                        Vec3 root = runnerRoot(scene);
                        float[] span = carSpan(scene, 0f);
                        held = span != null && Math.abs(eye + 4.5f - span[0]) < 1e-4f
                                && app.current().heightAhead(t) < step;
                        if (root != null) {
                            assertEquals(-4.5f + root.z(), eye, 1e-4f, when + ": the camera follows the drawn runner");
                            if (span != null && root.z() > span[0] && root.z() < span[1]) {
                                assertTrue(root.y() >= step - 1e-4f, when + ": inside a car at height " + root.y()
                                        + ", z " + root.z() + " in " + span[0] + ".." + span[1]);
                            }
                            if (lastY != null && lastSample == sample - 1) {
                                assertTrue(Math.abs(root.y() - lastY) <= 0.35f, when + ": the runner jumps from height "
                                        + lastY + " to " + root.y());
                            }
                            lastY = root.y();
                            lastSample = sample;
                        }
                        if (lastEye != null) {
                            float most = 0.25f * (held || wasHeld ? Math.max(ease, speed) : ease) + 1e-4f;
                            assertTrue(Math.abs(eye - lastEye) <= most, when + ": the drawn runner steps from z "
                                    + (lastEye + 4.5f) + " to " + (eye + 4.5f) + (held || wasHeld ? ", held" : ""));
                        }
                        lastEye = eye;
                        wasHeld = held;
                        thrown |= held;
                        Vec3 chaser = chaserAt(scene);
                        float[] chaserSpan = carSpan(scene, chaser.x());
                        if (chaserSpan != null && chaser.z() > chaserSpan[0] && chaser.z() < chaserSpan[1]) {
                            assertTrue(chaser.y() >= step - 1e-4f, when + ": the chaser is inside a car at height " + chaser.y());
                        }
                        assertTrue(chaser.z() < eye + 4.5f, when + ": the chaser stays behind the drawn runner");
                    }
                    app.tick();
                    assertEquals(State.PLAYING, app.state(), at);
                }
                assertTrue(thrown, at + ": the runner was held at the car front");
                assertFalse(app.current().riding(), at + ": thrown");
                assertEquals(-4.5f, scene(app, 0f).camera().eye().z(), 1e-4f, at + ": back in its place by the end");
            }
        }
    }

    @Test
    void theChaserFallsOffTheBackOfATrain() {
        int fastest = (int) Math.floor(Math.sqrt(2 * DashGame.ROOF_Y / DashGame.GRAVITY));
        int bound = (int) Math.ceil(Math.sqrt(2 * DashGame.ROOF_Y / DashGame.GRAVITY)) + 1;
        for (float distance : new float[] {0f, 6000f}) {
            DashApp app = onATrain(distance, 12f, 1);
            float base = chaserAt(scene(app, 0f)).y();
            Obstacle train = app.current().visible().get(0);
            double worldBack = app.current().distance() + train.z() + train.length();
            float[] height = new float[90];
            int pastBack = -1;
            for (int tick = 0; tick < height.length; tick++) {
                Scene3D scene = scene(app, 0f);
                Vec3 at = chaserAt(scene);
                height[tick] = at.y() - base;
                float[] span = carSpan(scene, at.x());
                float back = span != null ? span[1] : (float) (worldBack - app.current().distance());
                if (pastBack < 0 && at.z() > back && height[tick] > 1f) pastBack = tick;
                app.tick();
            }
            int peak = 0;
            for (int tick = 1; tick < height.length; tick++) if (height[tick] >= height[peak] - 1e-6f) peak = tick;
            for (int tick = 1; tick < height.length - 1; tick++) {
                if (height[tick] > height[peak] - 1e-4f && height[tick + 1] < height[tick] - 1e-6f) {
                    peak = tick;
                    break;
                }
            }
            assertEquals(DashGame.ROOF_Y, height[peak], 1e-4f, "distance " + distance + ": it was up on the roof");
            assertTrue(pastBack >= 0, "it was on the roof as the back passed, distance " + distance);
            int down = -1;
            for (int k = 1; peak + k < height.length; k++) {
                float drop = height[peak + k - 1] - height[peak + k];
                assertTrue(drop <= k * DashGame.GRAVITY + 1e-4f, "distance " + distance + ": fall tick " + k
                        + " drops " + drop + ", more than gravity's " + k * DashGame.GRAVITY);
                if (height[peak + k] < 1e-4f) {
                    down = k;
                    break;
                }
            }
            assertTrue(down >= fastest, "distance " + distance + ": down in " + down + " ticks, faster than gravity");
            assertTrue(peak + down - pastBack <= bound, "distance " + distance + ": down " + (peak + down - pastBack)
                    + " ticks after the back: the chaser hovers past it");
        }
    }

    @Test
    void aRevivedRunnersChaserIsOutOfShotAtOnce() {
        DashApp app = running(DashAppTest::crashWithATotem);
        tickUntilOffered(app);
        assertFalse(scene(app, 0f).boxes().stream().noneMatch(b -> b.faces().values().stream().anyMatch(f -> f.texture().equals(ZOMBIE))),
                "the chaser is close at the crash");
        assertTrue(app.current().useTotem());
        for (float t : new float[] {0f, 0.5f, 1f}) {
            assertTrue(scene(app, t).boxes().stream().noneMatch(b -> b.faces().values().stream().anyMatch(f -> f.texture().equals(ZOMBIE))),
                    "sent out of shot by the revive, not sliding there, at " + t);
        }
        app.tick();
        assertTrue(scene(app, 0.5f).boxes().stream().noneMatch(b -> b.faces().values().stream().anyMatch(f -> f.texture().equals(ZOMBIE))));
    }

    @Test
    void theCameraClimbsOntoARoofSmoothly() {
        DashApp app = running(() -> new DashGame(List.of(Obstacle.train(1, 3f, 3, true, false)), 0f));
        float last = scene(app, 0f).camera().eye().y();
        assertEquals(2.8f + DashCamera.CHASER_RISE, last, 1e-4f, "risen over the chaser, right behind at the start");
        for (int tick = 0; tick < 40; tick++) {
            for (float t = 0.25f; t <= 1f; t += 0.25f) {
                float eye = scene(app, t).camera().eye().y();
                assertTrue(Math.abs(eye - last) < 0.2f, "the eye jumps from " + last + " to " + eye + " at tick " + tick + " + " + t);
                last = eye;
            }
            app.tick();
        }
        assertEquals(DashGame.ROOF_Y, app.current().surface(), "on the roof");
        assertEquals(2.8f + DashGame.ROOF_Y + DashCamera.CHASER_RISE, scene(app, 0f).camera().eye().y(), 1e-4f,
                "the eye is up with it (and still over the chaser, close for the run's first ticks)");
    }

    @Test
    void theCameraNeverJumpsAcrossACatchOfferAndARevive() {
        DashApp app = running(() -> new DashGame(List.of(Obstacle.of(Kind.MINECART, 2, 40f), Obstacle.of(Kind.MINECART, 2, 58f)),
                0f, new DashLoadout(null, 0, 1, Mount.PIG, Chaser.ZOMBIE)));
        float[] last = {scene(app, 0f).camera().eye().y()};
        java.util.function.IntConsumer play = ticks -> {
            for (int tick = 0; tick < ticks; tick++) {
                float now = scene(app, 0f).camera().eye().y();
                assertTrue(Math.abs(now - last[0]) <= 0.15f, "the eye jumps from " + last[0] + " to " + now);
                last[0] = now;
                for (float t = 0.25f; t <= 1f; t += 0.25f) {
                    float eye = scene(app, t).camera().eye().y();
                    assertTrue(Math.abs(eye - last[0]) <= 0.15f, "the eye jumps from " + last[0] + " to " + eye + " at " + t);
                    last[0] = eye;
                }
                app.tick();
            }
        };
        while (app.current().distance() < 39.5f) play.accept(1);
        press(app, GameInput.RIGHT);
        assertTrue(app.current().chaserClose());
        while (app.current().distance() < 57.5f) play.accept(1);
        assertTrue(app.current().chaserGap() < DashScene.CHASER_SHOWN, "the chaser is in shot, the camera on its way up");
        press(app, GameInput.RIGHT);
        assertTrue(app.current().offering());
        assertEquals(DashGame.End.CAUGHT, app.current().offerCause());
        play.accept(DashDirector.END_TICKS + 20);
        press(app, GameInput.FORWARD);
        assertFalse(app.current().offering());
        play.accept(40);
        assertEquals(2.8f, scene(app, 0f).camera().eye().y(), 1e-4f, "down again once the chaser has gone");
    }

    private static float[] limbAngles(Scene3D scene) {
        List<Box> skin = scene.boxes().stream()
                .filter(b -> b.faces().values().stream().anyMatch(f -> f.texture() instanceof TextureRef.Skin)).toList();
        float[] out = new float[4];
        for (int i = 0; i < 4; i++) {
            Vec3 up = skin.get(2 + i).transform().transformDirection(new Vec3(0, 1, 0));
            out[i] = (float) Math.atan2(up.z(), up.y());
        }
        return out;
    }

    @Test
    void theRunningLimbsSwingSmoothlyAcrossTheStrideChange() {
        DashApp app = running(DashAppTest::empty);
        float[] last = null;
        boolean flipped = false;
        FigurePose first = app.shownPose();
        for (int tick = 0; tick < 10; tick++) {
            for (float t = 0f; t < 1f; t += 0.25f) {
                float[] now = limbAngles(scene(app, t));
                if (last != null) {
                    for (int i = 0; i < 4; i++) {
                        assertTrue(Math.abs(now[i] - last[i]) < 0.3f, "limb " + i + " jumps from " + last[i] + " to "
                                + now[i] + " at tick " + tick + " + " + t + " (" + app.shownPose() + ")");
                    }
                }
                last = now;
            }
            app.tick();
            flipped |= app.shownPose() != first;
        }
        assertTrue(flipped, "the frames cross a stride change");
    }

    @Test
    void aNewRunStartsWithTheRunnerDrawnInTheMiddle() {
        AtomicInteger made = new AtomicInteger();
        DashApp app = open(() -> made.getAndIncrement() < 2 ? crash() : empty());
        float middle = runnerX(app, 1f);
        tapButton(app);
        press(app, GameInput.LEFT);
        for (int i = 0; i < 4; i++) app.tick();
        assertEquals(middle + 1.5f, runnerX(app, 1f), 0.001f);
        app.onClose();
        app.onOpen(ctx);
        assertEquals(middle, runnerX(app, 1f), 0.001f, "the last run's lane is not carried into the next game");
    }

    @Test
    void theDevScriptIsAliveForThePlayPictureAndThenLetsTheRunEnd() {
        for (long seed = 1; seed <= 40; seed++) {
            long s = seed;
            DashApp app = running(() -> new DashGame(s));
            int tick = 0;
            for (; tick < 6000 && app.state() == State.PLAYING; tick++) {
                app.devDrive(tick);
                app.tick();
            }
            assertTrue(tick > 100, "seed " + seed + ": the run ended after " + tick + " ticks, before the picture");
            assertEquals(State.OVER, app.state(), "seed " + seed + ": the run never ended");
        }
    }

    @Test
    void aStrongScriptedRunStaysInsideTheScoreRules() {
        for (long seed = 1; seed <= 5; seed++) {
            long s = seed;
            FakePhoneContext own = new FakePhoneContext(dir.resolve("strong" + seed));
            DashApp app = new DashApp(() -> new DashGame(s, DashLoadout.FULL));
            app.onOpen(own);
            tapButton(app);
            for (int tick = 1; tick <= 12_000; tick++) {
                DashSteer.steer(app.current());
                app.tick();
                assertEquals(State.PLAYING, app.state(), "seed " + seed + ": the autopilot crashed at tick " + tick);
                if (tick % 20 == 0) {
                    assertTrue(ScoreRules.plausible(Game.DASH, app.current().score(), tick / 20),
                            "seed " + seed + ": " + app.current().score() + " after " + tick / 20 + " s");
                }
            }
            app.onClose();
            List<Unsent> runs = own.scores().unsent("Player");
            assertEquals(1, runs.size());
            Unsent run = runs.get(0);
            assertEquals(600, run.seconds());
            assertTrue(run.score() > 6_000, "a strong run, not a stroll: " + run.score());
            assertTrue(ScoreRules.plausible(run.game(), run.score(), run.seconds()), run.toString());
        }
    }

    private static DashGame withSaddles(int saddles) {
        return new DashGame(List.of(), 0f, new DashLoadout(null, saddles, 0, Mount.PIG, Chaser.ZOMBIE));
    }

    private static boolean tapIn(DashApp app, DashHud.Area a) {
        return app.onTap(a.x() + a.w() / 2, a.y() + a.h() / 2);
    }

    @Test
    void aTapOnTheSaddleButtonRidesAndDoesNotChangeLane() {
        DashApp app = running(() -> withSaddles(2));
        app.tick();
        assertTrue(tapIn(app, DashHud.SADDLE));
        assertTrue(app.current().riding());
        assertEquals(1, app.current().saddlesLeft());
        assertEquals(1, app.current().lane(), "the tap never reaches the right-hand lane zone");
        assertTrue(tapIn(app, DashHud.SADDLE));
        assertEquals(2, app.current().lane(), "riding, the button is hidden and the zone is the lane change again");
        assertEquals(1, app.current().saddlesLeft());
    }

    @Test
    void theSaddleButtonIsHiddenWithNoSaddles() {
        DashApp app = running(DashAppTest::empty);
        assertTrue(tapIn(app, DashHud.SADDLE));
        assertFalse(app.current().riding());
        assertEquals(2, app.current().lane(), "a tap there is today's right-hand zone");
    }

    @Test
    void forwardUsesASaddle() {
        DashApp app = running(() -> withSaddles(2));
        assertTrue(app.onGameInput(GameInput.FORWARD, true));
        assertTrue(app.current().riding());
        assertEquals(1, app.current().saddlesLeft());
        assertEquals(1, app.current().lane());
    }

    private static DashGame crashWithASaddleAndATotem() {
        return new DashGame(List.of(Obstacle.of(Kind.MINECART, 1, 3f + DashGame.MINECART_HALF_LENGTH)), 0f,
                new DashLoadout(null, 1, 1, Mount.PIG, Chaser.ZOMBIE));
    }

    @Test
    void aTapOnThePromptUsesATotem() {
        DashApp app = running(DashAppTest::crashWithASaddleAndATotem);
        tickUntilOffered(app);
        for (float[] at : new float[][] {{60, 400}, {300, 100}, {180, 200}, {180, 650}, {322, 716}}) {
            app.onTap(at[0], at[1]);
            assertTrue(app.current().offering(), "a tap off the prompt's button does nothing: " + at[0] + ", " + at[1]);
            assertEquals(1, app.current().lane());
            assertFalse(app.current().riding());
            assertEquals(1, app.current().totemsLeft());
        }
        assertTrue(tapIn(app, DashHud.TOTEM_BUTTON));
        assertFalse(app.current().offering());
        assertEquals(0, app.current().totemsLeft());
        assertEquals(1, app.current().saddlesLeft(), "the saddle is kept");
        for (int i = 0; i < 20; i++) app.tick();
        assertEquals(State.PLAYING, app.state(), "revived");
    }

    @Test
    void forwardAcceptsTheOffer() {
        DashApp app = running(DashAppTest::crashWithASaddleAndATotem);
        tickUntilOffered(app);
        assertTrue(app.onGameInput(GameInput.FORWARD, true));
        assertFalse(app.current().offering());
        assertEquals(0, app.current().totemsLeft());
        assertFalse(app.current().riding(), "during the offer forward is the totem, not the saddle");
        assertEquals(1, app.current().saddlesLeft());
        for (int i = 0; i < 20; i++) app.tick();
        assertEquals(State.PLAYING, app.state());
    }

    @Test
    void soundIdsNameEverySoundOnce() {
        List<String> ids = DashApp.soundIds();
        for (DashGame.Event e : DashGame.Event.values()) assertTrue(ids.contains(DashApp.sound(e)), e.name());
        for (Chaser c : Chaser.values()) {
            assertTrue(ids.contains("dash.chaser." + c.name().toLowerCase(java.util.Locale.ROOT)), c.name());
        }
        assertEquals(DashGame.Event.values().length + Chaser.values().length, ids.size());
        assertEquals(ids.size(), new HashSet<>(ids).size());
    }

    private DashApp nearTheFirstBoundary(float before) {
        DashWorld world = new DashWorld(3L);
        float start = world.regionAt(0f).to() - before;
        return running(() -> new DashGame(List.of(), start, DashLoadout.STARTER, world));
    }

    private static String shownName(List<String> calls) {
        for (String n : new String[] {"Plains", "Village", "Desert", "Snowy Taiga", "Jungle", "Badlands", "The Nether"}) {
            if (drew(calls, n + ",")) return n;
        }
        return null;
    }

    @Test
    void crossingARegionSoundsTheBiomeAndPortalsSoundOnce() {
        DashApp app = nearTheFirstBoundary(4f);
        for (int i = 0; i < 20; i++) app.tick();
        assertEquals(1, ctx.played.stream().filter("dash.biome"::equals).count());
        assertEquals(0, ctx.played.stream().filter("dash.portal"::equals).count());
    }

    @Test
    void theBiomeNameShowsThenFades() {
        DashApp app = nearTheFirstBoundary(3f);
        assertNull(shownName(draw(app)), "no name at the start of a run");
        int t = 0;
        while (!ctx.played.contains("dash.biome")) {
            app.tick();
            assertTrue(++t < 20);
        }
        Biome now = app.current().biome();
        String name = shownName(draw(app));
        assertEquals(DashHud.biomeName(now), name);
        for (int i = 0; i < 38; i++) app.tick();
        List<String> full = draw(app);
        assertEquals(name, shownName(full));
        assertEquals(0xFF, nameAlpha(full, name));
        for (int i = 0; i < 12; i++) app.tick();
        int mid = nameAlpha(draw(app), name);
        assertTrue(mid > 0 && mid < 0xFF, "fading: " + mid);
        RecordingCanvas between = new RecordingCanvas();
        app.draw(between, 0.5f);
        int later = nameAlpha(between.calls(), name);
        assertTrue(later < mid, "interpolated between ticks");
        for (int i = 0; i < 12; i++) app.tick();
        assertNull(shownName(draw(app)), "gone after 60 ticks");
    }

    @Test
    void theOverCardShowsNoBiomeName() {
        DashWorld world = new DashWorld(3L);
        float start = world.regionAt(0f).to() - 3f;
        DashApp app = running(() -> new DashGame(List.of(Obstacle.of(Kind.MINECART, 1, 12f)), start, DashLoadout.STARTER,
                world));
        boolean named = false;
        while (app.state() == State.PLAYING) {
            app.tick();
            if (app.state() == State.PLAYING && shownName(draw(app)) != null) named = true;
        }
        assertTrue(named, "the name was up before the crash");
        assertEquals(State.OVER, app.state());
        assertNull(shownName(draw(app)), "no name on the over card");
    }

    @Test
    void theBiomeNameHoldsStillDuringTheOffer() {
        DashWorld world = new DashWorld(3L);
        float boundary = world.regionAt(0f).to();
        DashApp app = running(() -> new DashGame(List.of(Obstacle.of(Kind.MINECART, 1, 9f)), boundary - 3f,
                new DashLoadout(null, 0, 1, Mount.PIG, Chaser.ZOMBIE), world));
        for (int i = 0; i < 30 && !app.current().offering(); i++) app.tick();
        assertTrue(app.current().offering());
        String name = shownName(draw(app));
        assertNotNull(name);
        int alpha = nameAlpha(draw(app), name);
        for (int i = 0; i < 30; i++) app.tick();
        assertEquals(alpha, nameAlpha(draw(app), name), "frozen with everything else");
    }

    private static int nameAlpha(List<String> calls, String name) {
        for (String s : calls) {
            if (!s.startsWith("text(" + name + ",")) continue;
            String[] parts = s.substring(0, s.length() - 1).split(", ");
            return Integer.parseInt(parts[parts.length - 2]) >>> 24 & 0xFF;
        }
        throw new AssertionError(name + " not drawn");
    }

    @Test
    void eachEventPlaysItsSoundOnce() {
        Map<DashGame.Event, String> named = new EnumMap<>(DashGame.Event.class);
        named.put(DashGame.Event.DIAMOND, "dash.diamond");
        named.put(DashGame.Event.JUMP, "dash.jump");
        named.put(DashGame.Event.SLIDE, "dash.slide");
        named.put(DashGame.Event.LAND, "dash.land");
        named.put(DashGame.Event.STUMBLE, "dash.stumble");
        named.put(DashGame.Event.CRASH, "dash.crash");
        named.put(DashGame.Event.CAUGHT, "dash.caught");
        named.put(DashGame.Event.POWER_START, "dash.power.start");
        named.put(DashGame.Event.POWER_END, "dash.power.end");
        named.put(DashGame.Event.MOUNT, "dash.mount");
        named.put(DashGame.Event.THROWN, "dash.thrown");
        named.put(DashGame.Event.TOTEM, "dash.totem");
        named.put(DashGame.Event.OFFER, "dash.offer");
        named.put(DashGame.Event.BIOME, "dash.biome");
        named.put(DashGame.Event.PORTAL, "dash.portal");
        for (DashGame.Event e : DashGame.Event.values()) assertEquals(named.get(e), DashApp.sound(e), e.name());
        assertEquals(DashGame.Event.values().length, new HashSet<>(named.values()).size());

        DashApp app = running(() -> new DashGame(List.of(Obstacle.diamond(1, 2f, 0f)), 0f,
                new DashLoadout(null, 1, 0, Mount.PIG, Chaser.ZOMBIE)));
        assertTrue(ctx.played.isEmpty(), "nothing plays before the run moves");
        for (int i = 0; i < 10; i++) app.tick();
        assertEquals(List.of("dash.chaser.zombie", "dash.diamond"), ctx.played);
        press(app, GameInput.JUMP);
        for (int i = 0; i < 20; i++) app.tick();
        press(app, GameInput.SNEAK);
        app.tick();
        press(app, GameInput.FORWARD);
        for (int i = 0; i < 5; i++) app.tick();
        draw(app);
        assertEquals(List.of("dash.chaser.zombie", "dash.diamond", "dash.jump", "dash.land", "dash.slide", "dash.mount"),
                ctx.played);

        ctx.played.clear();
        DashApp caught = running(() -> new DashGame(List.of(Obstacle.of(Kind.MINECART, 0, CATCH_CART)), 0f));
        for (int i = 0; i < CATCH_TICKS; i++) caught.tick();
        ctx.played.clear();
        press(caught, GameInput.LEFT);
        assertEquals(List.of("dash.stumble", "dash.chaser.zombie"), ctx.played, "a stumble plays at once");
        press(caught, GameInput.LEFT);
        tickUntilOver(caught);
        caught.tick();
        assertEquals(List.of("dash.stumble", "dash.chaser.zombie", "dash.caught"), ctx.played);

        DashApp offered = running(DashAppTest::crashWithATotem);
        tickUntilOffered(offered);
        assertEquals(List.of("dash.crash", "dash.offer"), ctx.played.subList(ctx.played.size() - 2, ctx.played.size()),
                "the crash plays at impact, with the offer");
        ctx.played.clear();
        for (int i = 0; i < DashGame.OFFER_TICKS + 5; i++) offered.tick();
        assertEquals(State.OVER, offered.state());
        assertEquals(DashGame.End.CRASH, offered.current().end());
        assertTrue(ctx.played.isEmpty(), "nothing more when the offer runs out: " + ctx.played);
    }

    @Test
    void eachChaserPlaysItsOwnSound() {
        for (Chaser c : Chaser.values()) {
            String growl = "dash.chaser." + c.name().toLowerCase(java.util.Locale.ROOT);
            assertTrue(DashApp.soundIds().contains(growl), c + "'s growl is one the phone has");
            ctx.played.clear();
            DashApp app = running(() -> new DashGame(List.of(Obstacle.of(Kind.MINECART, 0, CATCH_CART)), 0f,
                    new DashLoadout(null, 0, 0, Mount.PIG, c)));
            for (int i = 0; i < CATCH_TICKS; i++) app.tick();
            assertEquals(List.of(growl), ctx.played.stream().filter(p -> p.startsWith("dash.chaser.")).toList(),
                    c + " growls once at the run's start");
            ctx.played.clear();
            press(app, GameInput.LEFT);
            assertEquals(List.of("dash.stumble", growl), ctx.played, c + " growls at a stumble");
        }
    }

    @Test
    void caughtRunsSayCaught() {
        DashApp app = running(() -> new DashGame(List.of(Obstacle.of(Kind.MINECART, 0, CATCH_CART)), 0f));
        for (int i = 0; i < CATCH_TICKS; i++) app.tick();
        press(app, GameInput.LEFT);
        press(app, GameInput.LEFT);
        tickUntilOver(app);
        List<String> calls = draw(app);
        assertTrue(drew(calls, "Caught!,"));
        assertFalse(drew(calls, "Run Over,"));
        DashApp crashed = running(DashAppTest::crash);
        tickUntilOver(crashed);
        assertTrue(drew(draw(crashed), "Run Over,"));
        assertFalse(drew(draw(crashed), "Caught!,"));
    }

    @Test
    void eachRunReadsTheLoadout() {
        AtomicReference<DashLoadout> loadout = new AtomicReference<>(DashLoadout.STARTER);
        AtomicInteger reads = new AtomicInteger();
        DashApp app = DashApp.withLoadout(() -> {
            reads.incrementAndGet();
            return loadout.get();
        });
        app.onOpen(ctx);
        tapButton(app);
        assertEquals(DashLoadout.STARTER, app.current().loadout());
        loadout.set(DashLoadout.FULL);
        app.onClose();
        app.onOpen(ctx);
        tapButton(app);
        assertEquals(DashLoadout.FULL, app.current().loadout(), "the next run has the new loadout");
        assertEquals(4, reads.get(), "read once for each game: two menus and two runs");
        assertEquals(DashLoadout.STARTER, startedWith(new DashApp()), "a plain DashApp runs with the starter loadout");
    }

    private DashLoadout startedWith(DashApp app) {
        app.onOpen(ctx);
        tapButton(app);
        return app.current().loadout();
    }

    @Test
    void SoloGamesKeepsOneDash() {
        List<App> plain = SoloGames.all(), full = SoloGames.all(() -> DashLoadout.FULL);
        assertEquals(plain.size(), full.size());
        for (int i = 0; i < plain.size(); i++) assertEquals(plain.get(i).id(), full.get(i).id(), "the same games in order");
        List<App> dashes = full.stream().filter(a -> a instanceof DashApp).toList();
        assertEquals(1, dashes.size());
        assertEquals(DashLoadout.FULL, startedWith((DashApp) dashes.get(0)));
        DashApp starter = (DashApp) plain.stream().filter(a -> a instanceof DashApp).findFirst().orElseThrow();
        assertEquals(DashLoadout.STARTER, startedWith(starter));
    }

    private FakePhoneContext withStore(DashStore store) {
        return new FakePhoneContext(dir) {
            @Override public DashStore dashStore() { return store; }
        };
    }

    private static DashGame diamondsAndThreeCrashes(DashLoadout loadout) {
        return new DashGame(List.of(Obstacle.diamond(1, 2f, 0f), Obstacle.diamond(1, 4f, 0f),
                Obstacle.of(Kind.MINECART, 1, 10f + DashGame.MINECART_HALF_LENGTH),
                Obstacle.of(Kind.MINECART, 1, 40f + DashGame.MINECART_HALF_LENGTH),
                Obstacle.of(Kind.MINECART, 1, 80f + DashGame.MINECART_HALF_LENGTH)), 0f, loadout);
    }

    private static void tickUntilOffered(DashApp app, int ticks) {
        for (int i = 0; i < ticks && !(app.current().offering() && !app.director().holdsWorld()); i++) app.tick();
        assertTrue(app.current().offering());
        assertFalse(app.director().holdsWorld());
    }

    private static void takeTheTotem(DashApp app) {
        tickUntilOffered(app, 1_000);
        press(app, GameInput.FORWARD);
        assertFalse(app.current().offering());
    }

    private static DashStore stocked(DashStore store) {
        assertTrue(store.credit(7));
        assertTrue(store.addSaddles(2));
        assertTrue(store.addTotems(1));
        return store;
    }

    @Test
    void aFinishedRunIsSettledOnce() {
        DashStore store = stocked(DashStore.inMemory());
        DashApp app = DashApp.settling(DashAppTest::diamondsAndThreeCrashes);
        app.onOpen(withStore(store));
        tapButton(app);
        DashGame run = app.current();
        assertEquals(2, run.saddlesLeft(), "the run starts with the store's loadout");
        press(app, GameInput.FORWARD);
        takeTheTotem(app);
        for (int i = 0; i < 2_000 && app.state() == State.PLAYING; i++) app.tick();
        assertEquals(State.OVER, app.state());
        assertEquals(1, run.saddlesUsed());
        assertEquals(1, run.totemsUsed());
        assertEquals(2, run.diamonds());
        assertEquals(9, store.diamonds(), "the run's diamonds are in the wallet");
        assertEquals(1, store.saddles());
        assertEquals(0, store.totems());

        for (int i = 0; i < 30; i++) app.tick();
        app.onClose();
        assertEquals(9, store.diamonds(), "settled once, not again on closing");
        assertEquals(1, store.saddles());

        app.onOpen(withStore(store));
        tapButton(app);
        assertEquals(1, app.current().saddlesLeft(), "the next run starts with what is left");
        assertEquals(0, app.current().totemsLeft());
    }

    @Test
    void closingMidRunSettlesOnce() {
        DashStore store = stocked(new DashStore(dir));
        DashApp app = DashApp.settling(DashAppTest::diamondsAndThreeCrashes);
        app.onOpen(withStore(store));
        tapButton(app);
        DashGame run = app.current();
        press(app, GameInput.FORWARD);
        takeTheTotem(app);
        app.onClose();
        app.onClose();
        assertEquals(1, run.totemsUsed());
        assertEquals(7 + run.diamonds(), store.diamonds());
        assertTrue(run.diamonds() > 0);
        assertEquals(1, store.saddles());
        assertEquals(0, store.totems());

        DashStore reopened = new DashStore(dir);
        assertEquals(store.diamonds(), reopened.diamonds(), "a reopened app shows the new wallet");
        assertEquals(1, reopened.saddles());
        assertEquals(0, reopened.totems());
        DashApp again = DashApp.settling(DashAppTest::diamondsAndThreeCrashes);
        again.onOpen(withStore(reopened));
        tapButton(again);
        assertEquals(1, again.current().saddlesLeft());

        DashStore offered = stocked(DashStore.inMemory());
        DashApp left = DashApp.settling(DashAppTest::diamondsAndThreeCrashes);
        left.onOpen(withStore(offered));
        tapButton(left);
        press(left, GameInput.FORWARD);
        tickUntilOffered(left, 1_000);
        left.onClose();
        assertEquals(1, offered.totems(), "a totem offered and not taken is kept");
        assertEquals(1, offered.saddles());
    }

    @Test
    void closingDuringTheEndingsHoldSettlesOnce() {
        DashStore store = DashStore.inMemory();
        assertTrue(store.credit(7));
        assertTrue(store.addSaddles(1));
        DashApp app = DashApp.settling(DashAppTest::diamondsAndThreeCrashes);
        app.onOpen(withStore(store));
        tapButton(app);
        DashGame run = app.current();
        press(app, GameInput.FORWARD);
        for (int i = 0; i < 1_000 && !(run.over() && app.director().holdsWorld()); i++) app.tick();
        assertTrue(run.over(), "no totem: the run is over");
        assertTrue(app.director().holdsWorld(), "the ending's hold");
        assertEquals(State.PLAYING, app.state(), "the shell has not moved to the over card");
        assertEquals(7, store.diamonds(), "not settled before it is recorded");
        app.onClose();
        app.onClose();
        assertEquals(2, run.diamonds());
        assertEquals(9, store.diamonds(), "settled once on closing");
        assertEquals(0, store.saddles());
        app.onOpen(withStore(store));
        assertEquals(9, store.diamonds(), "reopening settles nothing");
    }

    @Test
    void aSpoiltRunIsNotSettled() {
        DashStore store = stocked(DashStore.inMemory());
        DashApp app = DashApp.settling(DashAppTest::diamondsAndThreeCrashes);
        PhoneOS os = new PhoneOS(withStore(store), List.of(app));
        os.setFailureReporter((what, e) -> { });
        os.tap(180, 400);
        os.openApp(DashApp.ID);
        os.tap(GameShell.START_X, GameShell.START_Y);
        assertEquals(State.PLAYING, app.state());
        os.gameInput(GameInput.FORWARD, true);
        for (int i = 0; i < 20; i++) os.tick(true);
        assertEquals(2, app.current().diamonds());
        assertEquals(1, app.current().saddlesUsed());
        os.draw(new RecordingCanvas() {
            @Override public SkinInfo playerSkin() { throw new IllegalStateException("boom"); }
        }, 0f);
        assertEquals("", os.foregroundAppId(), "the OS closed it");
        assertEquals(7, store.diamonds(), "a run spoilt by the game's own code is not settled");
        assertEquals(2, store.saddles());
        assertEquals(1, store.totems());
    }

    @Test
    void aRunStartsWithTheStoresLoadoutAtThatMoment() {
        DashStore store = DashStore.inMemory();
        FakePhoneContext stored = withStore(store);
        DashApp app = new DashApp();
        app.onOpen(stored);
        assertEquals(DashLoadout.STARTER, app.current().loadout(), "the menu's game");
        store.credit(10_000);
        DashShop shop = new DashShop(store);
        assertEquals(DashShop.Result.BOUGHT, shop.buy(Mount.HORSE));
        assertTrue(store.select(Mount.HORSE));
        assertEquals(DashShop.Result.BOUGHT, shop.upgrade(PowerUp.ALLAY));
        assertEquals(DashShop.Result.BOUGHT, shop.buySaddle());
        tapButton(app);
        assertEquals(shop.loadout(), app.current().loadout(), "read as the run starts");
        assertEquals(Mount.HORSE, app.current().loadout().mount());
        assertEquals(2, app.current().loadout().level(PowerUp.ALLAY));
        assertEquals(1, app.current().saddlesLeft());

        assertEquals(DashShop.Result.BOUGHT, shop.buyTotem());
        app.onClose();
        app.onOpen(stored);
        tapButton(app);
        assertEquals(1, app.current().totemsLeft(), "the next run has what was bought since");
    }

    @Test
    void theDevLoadoutNeverWritesTheStore() throws IOException {
        DashStore store = new DashStore(dir);
        FakePhoneContext stored = withStore(store);
        for (DashApp app : List.of(DashApp.withLoadout(() -> DashLoadout.FULL),
                (DashApp) SoloGames.all(() -> DashLoadout.FULL).stream()
                        .filter(a -> a instanceof DashApp).findFirst().orElseThrow())) {
            app.onOpen(stored);
            tapButton(app);
            assertEquals(DashLoadout.FULL, app.current().loadout());
            press(app, GameInput.FORWARD);
            press(app, GameInput.FORWARD);
            assertTrue(app.current().riding(), "a dev saddle is used");
            for (int i = 0; i < 2_000 && app.state() == State.PLAYING; i++) {
                if (app.current().offering() && !app.director().holdsWorld()) press(app, GameInput.FORWARD);
                app.tick();
            }
            app.onClose();
            assertEquals(State.MENU, app.state());
            tapButton(app);
            for (int i = 0; i < 40; i++) app.tick();
            app.onClose();
        }
        assertEquals(0, store.diamonds());
        assertEquals(0, store.saddles());
        assertEquals(0, store.totems());
        assertFalse(Files.exists(dir.resolve("dash.json")), "dash.json is never written");
    }

    @Test
    void theSkyIsTheRunnersBiomes() {
        DashWorld world = new DashWorld(3L);
        DashWorld.Region r = world.regionAt(0f);
        while (r.biome() != Biome.NETHER) r = world.regionAt(r.to());
        float inNether = (r.from() + r.to()) / 2;
        DashApp app = running(() -> new DashGame(List.of(), inNether, DashLoadout.STARTER, world));
        DashTheme nether = DashTheme.of(Biome.NETHER);
        List<String> calls = draw(app);
        int sky = index(calls, "gradient(");
        assertTrue(sky >= 0, "the sky is drawn");
        assertTrue(calls.get(sky).endsWith(", " + nether.skyTop() + ", " + nether.horizon() + ")"),
                "the Nether's sky, top to horizon: " + calls.get(sky));
        assertTrue(calls.get(sky + 1).startsWith("fillRect(") && calls.get(sky + 1).endsWith(", " + nether.horizon() + ")"),
                "and its horizon below: " + calls.get(sky + 1));
        List<String> plain = draw(running(DashAppTest::empty));
        assertTrue(plain.get(index(plain, "gradient(")).endsWith(", " + 0xFF1B2440 + ", " + 0xFFE39A62 + ")"));
    }

    @Test
    void theCameraEasesUnderACover() {
        DashWorld world = null;
        DashWorld.SetPiece shaft = null;
        for (long seed = 1; seed <= 40 && shaft == null; seed++) {
            DashWorld w = new DashWorld(seed);
            for (DashWorld.SetPiece p : w.setPieces(Math.max(w.firstExitPortalEnd(), 6_700f), 20_000f)) {
                if (p.kind() == DashWorld.SetPiece.Kind.MINESHAFT && p.from() > 6_700f) {
                    world = w;
                    shaft = p;
                    break;
                }
            }
        }
        assertTrue(shaft != null, "a mineshaft at full speed");
        DashWorld fw = world;
        float mouth = shaft.from(), start = mouth - 40f;
        DashApp app = running(() -> {
            DashGame g = new DashGame(List.of(Obstacle.train(1, 20f, 4, true, false), Obstacle.train(1, 40f, 4, false, false)),
                    start, DashLoadout.FULL, fw);
            g.startPower(PowerUp.LEAPING);
            return g;
        });
        assertEquals(DashGame.MAX_SPEED_AFTER_NETHER, app.current().speed(), 1e-4f, "at full speed");
        float cover = shaft.cover(), highest = 0f, lastCap = app.coverCap();
        boolean jumped = false;
        int under = 0;
        while (app.current().distance() < mouth + 20f) {
            DashGame g = app.current();
            if (!jumped && g.grounded() && g.surface() == DashGame.ROOF_Y && g.distance() >= mouth - 9.5f) {
                press(app, GameInput.JUMP);
                jumped = true;
            }
            app.tick();
            assertEquals(State.PLAYING, app.state(), "still running at " + app.current().distance());
            assertTrue(Math.abs(app.coverCap() - lastCap) <= DashCamera.COVER_RATE + 1e-4f,
                    "the cap steps from " + lastCap + " to " + app.coverCap());
            lastCap = app.coverCap();
            for (float t = 0f; t < 1f; t += 0.25f) {
                Scene3D scene = scene(app, t);
                DashScene.Shown shown = app.lastShown();
                float runner = app.current().distance() + app.current().speed() * t;
                float natural = DashCamera.eyeHeight(shown.levelY(), Math.max(0f, shown.y() - shown.levelY()), shown.flight(),
                        shown.chaserLift(), shown.beamLift());
                if (runner > mouth - 12f && runner < mouth) highest = Math.max(highest, natural);
                if (runner + shown.runnerZ() >= mouth) {
                    under++;
                    assertTrue(scene.camera().eye().y() <= cover - DashCamera.COVER_CLEARANCE + 1e-4f,
                            "the eye at " + scene.camera().eye().y() + " with the runner under the cover at " + runner);
                }
            }
        }
        assertTrue(jumped, "the runner leapt from the roof");
        assertTrue(highest > cover - DashCamera.COVER_CLEARANCE + 1f, "the eye would be well over the cover: " + highest);
        assertTrue(under > 40, "frames under the cover: " + under);
    }

    @Test
    void theCameraEasesOverABeam() {
        DashWorld fast = null;
        for (long seed = 1; seed <= 40 && fast == null; seed++) {
            DashWorld w = new DashWorld(seed);
            if (w.firstExitPortalEnd() < 15_000f) fast = w;
        }
        assertNotNull(fast);
        DashWorld fw = fast;
        float fastAt = 15_000f;
        for (float start : new float[] {0f, fastAt}) {
            for (int lane = 0; lane < 3; lane++) {
                int l = lane;
                DashApp app = running(() -> new DashGame(List.of(Obstacle.of(Kind.LOW_BEAM, l, 30f)), start,
                        DashLoadout.STARTER, start == 0f ? new DashWorld(1) : fw));
                for (int i = 0; i < 2 && app.current().lane() != l; i++) {
                    press(app, app.current().lane() < l ? GameInput.RIGHT : GameInput.LEFT);
                }
                assertEquals(l, app.current().lane());
                float speed = app.current().speed();
                assertEquals(start == 0f ? DashGame.START_SPEED : DashGame.MAX_SPEED_AFTER_NETHER, speed, 1e-4f);
                for (int i = 0; i < 20; i++) app.tick();
                float beamX = (1 - l) * 1.5f, highest = 0f, lastEye = Float.NaN;
                boolean slid = false, passed = false;
                for (int tick = 0; tick < 200; tick++) {
                    DashGame g = app.current();
                    Obstacle beam = g.visible().stream().filter(o -> o.kind() == Kind.LOW_BEAM).findFirst().orElse(null);
                    if (!slid && beam != null && beam.z() < 1.2f) {
                        press(app, GameInput.SNEAK);
                        slid = true;
                    }
                    app.tick();
                    String at = "speed " + speed + ", lane " + l + ", tick " + tick;
                    assertEquals(State.PLAYING, app.state(), at);
                    assertTrue(Math.abs(app.beamLift() - app.prevBeamLift()) <= DashApp.BEAM_RATE + 1e-5f,
                            at + ": the beam lift steps " + app.prevBeamLift() + " to " + app.beamLift());
                    for (float t = 0f; t < 1f; t += 0.25f) {
                        Scene3D scene = scene(app, t);
                        Vec3 eye = scene.camera().eye();
                        highest = Math.max(highest, eye.y());
                        for (Box b : scene.boxes()) {
                            float[] r = DashModels.bounds(List.of(b));
                            boolean in = r[0] < eye.x() && eye.x() < r[3] && r[1] < eye.y() && eye.y() < r[4]
                                    && r[2] < eye.z() && eye.z() < r[5];
                            assertFalse(in, at + " + " + t + ": the eye " + eye + " is inside a box at " + r[0] + ", " + r[1]
                                    + ", " + r[2] + " .. " + r[3] + ", " + r[4] + ", " + r[5]);
                        }
                        lastEye = eye.y();
                    }
                    beam = app.current().visible().stream().filter(o -> o.kind() == Kind.LOW_BEAM).findFirst().orElse(null);
                    passed |= beam == null || beam.z() < -20f;
                    if (passed && tick > 100) break;
                }
                assertTrue(slid, "the runner slid under the beam");
                if (Math.abs(beamX * 0.6f) < 0.75f + 0.25f) {
                    assertTrue(highest >= DashGame.BEAM_TOP + 0.25f - 1e-4f, "the eye rose over the beam: " + highest);
                }
                assertEquals(2.8f, lastEye, 1e-4f, "and came back down");
            }
        }
    }

    @Test
    void theSkyHoldsTheHorizonsColourInTheHaze() {
        DashApp app = running(() -> new DashGame(List.of(), 100f, DashLoadout.STARTER, new DashWorld(3)));
        app.tick();
        RecordingCanvas c = new RecordingCanvas();
        app.draw(c, 0.5f);
        Scene3D scene = c.scenes().get(0);
        float aspect = (float) Theme.SCREEN_W / Theme.SCREEN_H;
        float haze = Theme.SCREEN_H * DashCamera.hazeY(scene.camera(), aspect);
        assertTrue(haze < Theme.SCREEN_H * DashCamera.horizonY(scene.camera(), aspect) - 1f, "the haze rises over the horizon");
        List<String> calls = c.calls();
        int sky = index(calls, "gradient(");
        assertTrue(calls.get(sky).startsWith("gradient(0.0, 0.0, " + (float) Theme.SCREEN_W + ", " + haze + ", "),
                "the gradient ends at the haze: " + calls.get(sky) + ", haze " + haze);
        assertTrue(calls.get(sky + 1).startsWith("fillRect(0.0, " + haze + ", "), "the haze is the horizon's: " + calls.get(sky + 1));
    }
}
