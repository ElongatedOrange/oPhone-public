package com.elongatedorange.ophone.core.games.bounce;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.elongatedorange.ophone.core.data.ScoreStore.Unsent;
import com.elongatedorange.ophone.core.games.GameShell;
import com.elongatedorange.ophone.core.games.GameShell.State;
import com.elongatedorange.ophone.core.games.SoloGames;
import com.elongatedorange.ophone.core.games.bounce.BounceGame.Block;
import com.elongatedorange.ophone.core.games.bounce.BounceGame.Kind;
import com.elongatedorange.ophone.core.input.GameInput;
import com.elongatedorange.ophone.core.input.KeyCapture;
import com.elongatedorange.ophone.core.os.PhoneOS;
import com.elongatedorange.ophone.core.testing.FakePhoneContext;
import com.elongatedorange.ophone.core.testing.RecordingCanvas;
import com.elongatedorange.ophone.core.ui.FigurePose;
import com.elongatedorange.ophone.core.ui.ImageRef;
import com.elongatedorange.ophone.core.ui.Theme;
import com.elongatedorange.ophone.protocol.AppCategory;
import com.elongatedorange.ophone.protocol.Game;
import com.elongatedorange.ophone.protocol.ScoreRules;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Supplier;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class BounceAppTest {
    @TempDir Path dir;
    FakePhoneContext ctx;

    @BeforeEach
    void setUp() {
        ctx = new FakePhoneContext(dir);
    }

    private static BounceGame floor(Block... more) {
        List<Block> blocks = new ArrayList<>();
        for (double x = 0.5; x < BounceGame.WIDTH; x += 1) blocks.add(Block.fixed(Kind.SLIME, x, 0));
        blocks.addAll(List.of(more));
        return new BounceGame(blocks);
    }

    private static BounceGame tower() {
        return new BounceGame(List.of(Block.fixed(Kind.SLIME, 4, 0), Block.fixed(Kind.LAUNCH, 4, 2)));
    }

    private BounceApp open(Supplier<BounceGame> games) {
        BounceApp app = new BounceApp(games);
        app.onOpen(ctx);
        return app;
    }

    private static void tapButton(BounceApp app) {
        assertTrue(app.onTap(GameShell.START_X, GameShell.START_Y));
    }

    private BounceApp running(Supplier<BounceGame> games) {
        BounceApp app = open(games);
        tapButton(app);
        assertEquals(State.PLAYING, app.state());
        return app;
    }

    private static void fall(BounceApp app) {
        for (int i = 0; i < 400 && app.state() == State.PLAYING; i++) {
            if (app.current().height() > 6 && i % 50 == 49) app.onGameInput(GameInput.RIGHT, true);
            app.tick();
        }
        assertEquals(State.OVER, app.state());
    }

    private static List<String> draw(BounceApp app, float partialTick) {
        RecordingCanvas c = new RecordingCanvas();
        app.draw(c, partialTick);
        return c.calls();
    }

    private static List<String> draw(BounceApp app) {
        return draw(app, 0f);
    }

    private static boolean drew(List<String> calls, String textPrefix) {
        return calls.stream().anyMatch(s -> s.startsWith("text(" + textPrefix));
    }

    private static float[] figure(List<String> calls) {
        String call = calls.stream().filter(s -> s.startsWith("playerFigure(")).findFirst().orElseThrow();
        String[] parts = call.substring("playerFigure(".length(), call.length() - 1).split(", ");
        return new float[] {Float.parseFloat(parts[0]), Float.parseFloat(parts[1]), Float.parseFloat(parts[2])};
    }

    private static FigurePose pose(List<String> calls) {
        String call = calls.stream().filter(s -> s.startsWith("playerFigure(")).findFirst().orElseThrow();
        return FigurePose.valueOf(call.substring(call.lastIndexOf(", ") + 2, call.length() - 1));
    }

    private static long count(List<String> calls, int argb) {
        ImageRef tex = argb == BounceApp.SLIME ? BounceApp.SLIME_TEX
                : argb == BounceApp.HONEY ? BounceApp.HONEY_TEX
                : argb == BounceApp.ICE ? BounceApp.ICE_TEX
                : argb == BounceApp.MOVING ? BounceApp.MOVING_TEX : BounceApp.PAD_TEX;
        String clip = "pushClip(";
        long strips = 0;
        for (int i = 1; i < calls.size(); i++) {
            if (calls.get(i - 1).startsWith(clip) && calls.get(i).startsWith("image(" + tex + ", ")) strips++;
        }
        return strips;
    }

    @Test
    void identity() {
        BounceApp app = new BounceApp();
        assertEquals("bounce", app.id());
        assertEquals("Slime Bounce", app.title());
        assertEquals(new ImageRef.Builtin("app/bounce"), app.icon());
        assertEquals(SoloGames.FOLDER, app.folder());
        assertEquals(AppCategory.GAME, app.category());
        assertEquals(BounceApp.ID, Game.BOUNCE.id());
        assertTrue(SoloGames.all().stream().anyMatch(a -> a instanceof BounceApp));
    }

    @Test
    void menuShowsThreeLinesOfHelpAtFullSizeOverAStandingFigure() {
        ctx.scores().submit("bounce", 321);
        BounceApp app = open(() -> new BounceGame(3));
        List<String> calls = draw(app);
        assertTrue(drew(calls, "Slime Bounce,"));
        assertTrue(drew(calls, "Best 321,"));
        assertEquals(3, calls.stream().filter(s -> s.startsWith("text(") && s.contains(", 14.0, REGULAR, -1,")).count());
        assertFalse(drew(calls, "Height,"), "no height is counted on the menu");
        assertEquals(FigurePose.STAND, pose(calls));
        float[] f = figure(calls);
        assertEquals(f[2] / 2, 0.8f * BounceApp.UNIT, 0.01f, "the figure is the player's skin, 1.6 blocks tall");
        assertTrue(f[1] > 604 && f[1] + f[2] < Theme.SCREEN_H, "it stands under the card, in sight: " + f[1]);
        app.tick();
        assertEquals(0, app.current().ticks(), "nothing moves behind the menu");
    }

    @Test
    void keyCaptureIsGameOnlyWhilePlaying() {
        BounceApp app = open(BounceAppTest::tower);
        assertEquals(KeyCapture.NONE, app.keyCapture());
        tapButton(app);
        assertEquals(KeyCapture.GAME, app.keyCapture(), "left and right steer, so the keys are the game's");
        app.onPause();
        assertEquals(KeyCapture.NONE, app.keyCapture());
        app.onTap(180, 400);
        assertEquals(KeyCapture.GAME, app.keyCapture());
        fall(app);
        assertEquals(KeyCapture.NONE, app.keyCapture());
    }

    @Test
    void leftAndRightSteerWhileHeld() {
        BounceApp app = running(BounceAppTest::floor);
        double x = app.current().x();
        assertTrue(app.onGameInput(GameInput.RIGHT, true));
        app.tick();
        app.tick();
        assertEquals(x + 2 * BounceGame.STEER_SPEED, app.current().x(), 1e-9, "one press, moving every tick it is held");
        app.onGameInput(GameInput.RIGHT, false);
        app.tick();
        assertEquals(x + 2 * BounceGame.STEER_SPEED, app.current().x(), 1e-9);
        app.onGameInput(GameInput.LEFT, true);
        app.tick();
        assertEquals(x + BounceGame.STEER_SPEED, app.current().x(), 1e-9);
        app.onGameInput(GameInput.RIGHT, true);
        app.tick();
        assertEquals(x + BounceGame.STEER_SPEED, app.current().x(), 1e-9, "both held: straight");
        app.onGameInput(GameInput.LEFT, false);
        app.tick();
        assertEquals(x + 2 * BounceGame.STEER_SPEED, app.current().x(), 1e-9, "the one still held steers again");
        app.onGameInput(GameInput.RIGHT, false);
        for (GameInput other : List.of(GameInput.JUMP, GameInput.SNEAK, GameInput.FORWARD, GameInput.BACK)) {
            app.onGameInput(other, true);
        }
        app.tick();
        assertEquals(x + 2 * BounceGame.STEER_SPEED, app.current().x(), 1e-9, "the other keys do nothing");
    }

    @Test
    void theFigureSteersTowardAHeldPointer() {
        BounceApp app = running(BounceAppTest::floor);
        app.onPointer(300, 400, false);
        app.tick();
        assertEquals(4, app.current().x(), 1e-9, "a pointer that is not pressed steers nothing");
        app.onPointer(300, 400, true);
        for (int i = 0; i < 30; i++) {
            app.onPointer(300, 400, true);
            app.tick();
        }
        assertEquals(300 / BounceApp.UNIT, app.current().x(), 1e-6, "it goes to where the pointer is and stays");
        app.onPointer(40, 700, true);
        app.tick();
        assertEquals(300 / BounceApp.UNIT - BounceGame.STEER_SPEED, app.current().x(), 1e-6);
        app.onPointer(40, 700, false);
        double x = app.current().x();
        app.tick();
        assertEquals(x, app.current().x(), 1e-9, "letting go stops steering");
    }

    @Test
    void aHeldKeyWinsOverThePointerAndGivesWayAgain() {
        BounceApp app = running(BounceAppTest::floor);
        app.onPointer(300, 400, false);
        app.onPointer(300, 400, true);
        app.onGameInput(GameInput.LEFT, true);
        app.onPointer(300, 400, true);
        app.tick();
        assertEquals(4 - BounceGame.STEER_SPEED, app.current().x(), 1e-9);
        app.onGameInput(GameInput.LEFT, false);
        app.onPointer(300, 400, true);
        app.tick();
        assertEquals(4, app.current().x(), 1e-9, "back toward the pointer");
    }

    @Test
    void theTapThatStartsTheRunDoesNotSteer() {
        BounceApp app = open(BounceAppTest::floor);
        tapButton(app);
        app.onPointer(40, GameShell.START_Y, true);
        app.tick();
        assertEquals(4, app.current().x(), 1e-9);
    }

    @Test
    void pauseLetsGoOfKeysAndThePointer() {
        BounceApp app = running(BounceAppTest::floor);
        app.onGameInput(GameInput.LEFT, true);
        app.tick();
        app.onPause();
        assertEquals(State.PAUSED, app.state());
        int ticks = app.current().ticks();
        app.tick();
        assertEquals(ticks, app.current().ticks(), "a paused game stands still");
        assertTrue(drew(draw(app), "Paused,"));
        app.onTap(180, 400);
        double x = app.current().x();
        app.tick();
        assertEquals(x, app.current().x(), 1e-9, "the key held through the pause no longer steers");

        app.onPointer(300, 400, false);
        app.onPointer(300, 400, true);
        app.tick();
        app.onPause();
        app.onTap(180, 400);
        x = app.current().x();
        app.tick();
        assertEquals(x, app.current().x(), 1e-9, "nor does the pointer");
    }

    @Test
    void firstBackPausesSecondBackLeavesAndRecordsTheHeight() {
        BounceApp app = new BounceApp(BounceAppTest::floor);
        PhoneOS os = new PhoneOS(ctx, List.of(app));
        os.tap(180, 400);
        os.openApp("bounce");
        os.tap(GameShell.START_X, GameShell.START_Y);
        assertEquals(KeyCapture.GAME, os.keyCapture());
        for (int i = 0; i < 30; i++) os.tick(true);
        assertTrue(os.back());
        assertEquals(State.PAUSED, app.state());
        assertEquals(KeyCapture.NONE, os.keyCapture());
        assertTrue(os.back());
        assertEquals("", os.foregroundAppId());
        int height = (int) Math.floor(BounceGame.apex(BounceGame.SLIME_SPEED));
        assertEquals(List.of(new Unsent(Game.BOUNCE, height, 2, "Player")), ctx.scores().unsent("Player"));
        assertTrue(ScoreRules.plausible(Game.BOUNCE, height, 2));
    }

    @Test
    void fallingShowsTheCardAndPlayAgainStartsAfresh() {
        BounceApp app = running(BounceAppTest::tower);
        BounceGame first = app.current();
        fall(app);
        int score = first.score();
        assertEquals((int) Math.floor(2 + BounceGame.apex(BounceGame.LAUNCH_SPEED)), score);
        assertEquals(score, ctx.scores().best("bounce"));
        List<String> calls = draw(app);
        assertTrue(drew(calls, "You Fell,"));
        assertTrue(drew(calls, "New best,"));
        assertTrue(drew(calls, score + ","));
        assertTrue(drew(calls, "Play Again,"));
        for (int i = 0; i < GameShell.OVER_GUARD_TICKS; i++) app.tick();
        tapButton(app);
        assertNotSame(first, app.current());
        assertEquals(State.PLAYING, app.state());
        app.tick();
        assertEquals(4, app.current().x(), 1e-9, "the key held when the last run ended does not steer the next");
    }

    @Test
    void theHeightIsReadOutWhereDashShowsItsScore() {
        BounceApp app = running(BounceAppTest::floor);
        for (int i = 0; i < 14; i++) app.tick();
        List<String> calls = draw(app);
        assertTrue(calls.contains("text(Height, 20.0, 54.0, 14.0, REGULAR, " + Theme.TEXT_DIM + ", LEFT)"), calls.toString());
        assertTrue(calls.contains("text(3, 20.0, 72.0, 34.0, SEMIBOLD, " + Theme.TEXT + ", LEFT)"));
    }

    @Test
    void theFigureIsDrawnAfterTheBlocksAndMovesSmoothly() {
        BounceApp app = running(BounceAppTest::floor);
        app.onGameInput(GameInput.RIGHT, true);
        app.tick();
        float[] start = figure(draw(app, 0f)), half = figure(draw(app, 0.5f)), end = figure(draw(app, 1f));
        assertTrue(start[0] < half[0] && half[0] < end[0], "sideways between ticks");
        assertTrue(start[1] > half[1] && half[1] > end[1], "and upward");
        assertEquals((float) (app.current().x() * BounceApp.UNIT) - end[2] / 4, end[0], 0.01f);
        assertEquals(Theme.SCREEN_H - (float) ((app.current().y() - app.current().cameraBottom()) * BounceApp.UNIT),
                end[1] + end[2], 0.01f, "its feet are at its height above the bottom of the screen");
        List<String> calls = draw(app);
        int lastBlock = -1, fig = -1;
        for (int i = 0; i < calls.size(); i++) {
            if (calls.get(i).startsWith("image(" + BounceApp.SLIME_TEX + ", ")) lastBlock = i;
            if (calls.get(i).startsWith("playerFigure(")) fig = i;
        }
        assertTrue(lastBlock >= 0 && fig > lastBlock);
    }

    @Test
    void theFigureLeapsOnTheWayUpAndIsStillUnderThePauseCard() {
        BounceApp app = running(BounceAppTest::floor);
        app.tick();
        assertEquals(FigurePose.JUMP, pose(draw(app)));
        for (int i = 0; i < 16; i++) app.tick();
        assertTrue(app.current().vy() < 0);
        assertNotEquals(FigurePose.JUMP, pose(draw(app)), "a different pose on the way down");
        assertNotEquals(FigurePose.STAND, pose(draw(app)));
        app.onPause();
        assertEquals(draw(app, 0.1f), draw(app, 0.9f), "nothing moves between frames while paused");
        assertNotEquals(FigurePose.STAND, pose(draw(app)), "the pause card is over the game as it was");
    }

    @Test
    void theFigureCrossingTheEdgeIsDrawnOnBothSides() {
        BounceApp app = running(BounceAppTest::floor);
        app.onGameInput(GameInput.LEFT, true);
        for (int i = 0; i < 13; i++) app.tick();
        List<String> calls = draw(app, 1f);
        assertEquals(2, calls.stream().filter(s -> s.startsWith("playerFigure(")).count());
        app.tick();
        float[] mid = figure(draw(app, 0.5f));
        assertTrue(mid[0] < 20 || mid[0] > 320, "it does not sweep back across the screen between ticks: " + mid[0]);
    }

    @Test
    void everyKindOfBlockHasItsOwnLook() {
        BounceApp app = running(() -> floor(
                Block.fixed(Kind.HONEY, 1, 5), Block.fixed(Kind.ICE, 3, 6), Block.moving(5, 7, 4, 6, 0.05),
                Block.fixed(Kind.LAUNCH, 7, 8)));
        List<String> calls = draw(app);
        for (int colour : List.of(BounceApp.SLIME, BounceApp.HONEY, BounceApp.ICE, BounceApp.MOVING, BounceApp.PAD)) {
            assertTrue(count(calls, colour) >= 1, "nothing drawn in " + Integer.toHexString(colour));
        }
        assertEquals(1, count(calls, BounceApp.HONEY));
    }

    @Test
    void aBlockAtTheEdgeIsDrawnOnBothSides() {
        BounceApp app = running(() -> new BounceGame(List.of(
                Block.fixed(Kind.SLIME, 4, 0), Block.fixed(Kind.HONEY, 0.2, 5))));
        assertEquals(2, count(draw(app), BounceApp.HONEY));
    }

    @Test
    void theBackgroundChangesWithHeight() {
        BounceApp low = running(BounceAppTest::floor);
        BounceApp high = running(() -> {
            BounceGame g = floor(Block.fixed(Kind.SLIME, 4, 500));
            g.liftTo(501);
            return g;
        });
        high.tick();
        String a = draw(low).get(0), b = draw(high).get(0);
        assertTrue(a.startsWith("gradient(0.0, 0.0, 360.0, 780.0,"), a);
        assertTrue(b.startsWith("gradient(0.0, 0.0, 360.0, 780.0,"), b);
        assertNotEquals(a, b);
    }

    @Test
    void theBestHeightIsMarkedOnTheWayUp() {
        ctx.scores().submit("bounce", 5);
        BounceApp app = running(BounceAppTest::floor);
        assertTrue(drew(draw(app), "Best,"), "a line at the height to beat");
        BounceApp fresh = new BounceApp(BounceAppTest::floor);
        fresh.onOpen(new FakePhoneContext(dir.resolve("fresh")));
        tapButton(fresh);
        assertFalse(drew(draw(fresh), "Best,"), "no line before there is a best");
    }

    @Test
    void theDevScriptIsAliveForThePlayPictureAndThenLetsTheRunEnd() {
        for (long seed = 1; seed <= 40; seed++) {
            long s = seed;
            BounceApp app = running(() -> new BounceGame(s));
            int tick = 0;
            for (; tick < 6000 && app.state() == State.PLAYING; tick++) {
                app.devDrive(tick);
                app.onPointer(180, 400, false);
                app.tick();
                if (tick == 99) assertTrue(app.current().score() >= 5, "seed " + seed + ": climbing in the picture");
            }
            assertTrue(tick > 100, "seed " + seed + ": the run ended after " + tick + " ticks, before the picture");
            assertTrue(tick < 1000, "seed " + seed + ": the run took " + tick + " ticks to end");
            assertEquals(State.OVER, app.state(), "seed " + seed + ": the run never ended");
        }
    }

    @Test
    void aStrongScriptedRunStaysInsideTheScoreRules() {
        for (long seed = 1; seed <= 3; seed++) {
            long s = seed;
            FakePhoneContext own = new FakePhoneContext(dir.resolve("strong" + seed));
            BounceApp app = new BounceApp(() -> new BounceGame(s));
            app.onOpen(own);
            tapButton(app);
            for (int tick = 1; tick <= 24_000; tick++) {
                app.current().steer(BounceGame.pilot(app.current()));
                app.tick();
                assertEquals(State.PLAYING, app.state(), "seed " + seed + ": the bot fell at tick " + tick);
                if (tick % 20 == 0 && tick >= 40) {
                    assertTrue(ScoreRules.plausible(Game.BOUNCE, app.current().score(), tick / 20),
                            "seed " + seed + ": " + app.current().score() + " after " + tick / 20 + " s");
                }
            }
            app.onClose();
            List<Unsent> runs = own.scores().unsent("Player");
            assertEquals(1, runs.size());
            assertEquals(1200, runs.get(0).seconds());
            assertTrue(runs.get(0).score() > 1500, "a strong run: " + runs.get(0).score());
            assertTrue(ScoreRules.plausible(Game.BOUNCE, runs.get(0).score(), runs.get(0).seconds()));
        }
    }
}
