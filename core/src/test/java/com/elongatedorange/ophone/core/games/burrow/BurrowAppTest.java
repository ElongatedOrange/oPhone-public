package com.elongatedorange.ophone.core.games.burrow;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.elongatedorange.ophone.core.data.ScoreStore.Unsent;
import com.elongatedorange.ophone.core.games.GameShell;
import com.elongatedorange.ophone.core.games.GameShell.State;
import com.elongatedorange.ophone.core.games.SoloGames;
import com.elongatedorange.ophone.core.games.burrow.BurrowGame.Dir;
import com.elongatedorange.ophone.core.input.GameInput;
import com.elongatedorange.ophone.core.input.KeyCapture;
import com.elongatedorange.ophone.core.input.PhoneKey;
import com.elongatedorange.ophone.core.testing.FakePhoneContext;
import com.elongatedorange.ophone.core.testing.RecordingCanvas;
import com.elongatedorange.ophone.core.ui.ImageRef;
import com.elongatedorange.ophone.core.ui.Theme;
import com.elongatedorange.ophone.protocol.AppCategory;
import com.elongatedorange.ophone.protocol.Game;
import com.elongatedorange.ophone.protocol.ScoreRules;
import java.nio.file.Path;
import java.util.List;
import java.util.function.LongFunction;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class BurrowAppTest {
    private static final float HEAD_X = BurrowApp.centreX(7), HEAD_Y = BurrowApp.centreY(11);

    @TempDir Path dir;
    FakePhoneContext ctx;

    @BeforeEach
    void setUp() {
        ctx = new FakePhoneContext(dir);
    }

    private static BurrowGame quiet(long seed) {
        BurrowGame g = new BurrowGame(seed, false);
        g.putCrumb(0, 0);
        return g;
    }

    private BurrowApp running(LongFunction<BurrowGame> games) {
        BurrowApp app = new BurrowApp(games);
        app.onOpen(ctx);
        assertTrue(app.onTap(GameShell.START_X, GameShell.START_Y));
        assertEquals(State.PLAYING, app.state());
        return app;
    }

    private static void press(BurrowApp app, GameInput input) {
        app.onGameInput(input, true);
        app.onGameInput(input, false);
    }

    private static void click(BurrowApp app, float x, float y) {
        app.onPointer(x, y, false);
        app.onTap(x, y);
        app.onPointer(x, y, true);
        app.onPointer(x, y, false);
    }

    private static void ticks(BurrowApp app, int n) {
        for (int i = 0; i < n; i++) app.tick();
    }

    private static List<String> draw(BurrowApp app, float partialTick) {
        RecordingCanvas c = new RecordingCanvas();
        app.draw(c, partialTick);
        return c.calls();
    }

    private static boolean drew(List<String> calls, String textPrefix) {
        return calls.stream().anyMatch(s -> s.startsWith("text(" + textPrefix));
    }

    private static float headX(BurrowApp app, float partialTick) {
        String call = draw(app, partialTick).stream()
                .filter(s -> s.startsWith("fillRoundRect(") && s.contains(", 21.0, 21.0, ")).findFirst().orElseThrow();
        return Float.parseFloat(call.substring("fillRoundRect(".length(), call.indexOf(','))) + 10.5f;
    }

    @Test
    void identityAndRegistration() {
        BurrowApp app = new BurrowApp();
        assertEquals("burrow", app.id());
        assertEquals(BurrowApp.ID, Game.BURROW.id());
        assertEquals("Silverfish Burrow", app.title());
        assertEquals(new ImageRef.Builtin("app/burrow"), app.icon());
        assertEquals(SoloGames.FOLDER, app.folder());
        assertEquals(AppCategory.GAME, app.category());
        assertEquals(1, SoloGames.all().stream().filter(a -> a instanceof BurrowApp).count());
    }

    @Test
    void theMenuSaysHowToPlayInThreeLinesThatFit() {
        BurrowApp app = new BurrowApp(BurrowAppTest::quiet);
        app.onOpen(ctx);
        List<String> calls = draw(app, 0f);
        assertTrue(drew(calls, "Silverfish Burrow,"));
        assertTrue(drew(calls, "Eat ore crumbs to grow longer.,"));
        assertTrue(drew(calls, "Avoid walls, blocks and your tail.,"));
        assertTrue(drew(calls, "Steer: move keys, taps or swipes.,"));
        assertEquals(3, calls.stream().filter(s -> s.startsWith("text(") && s.contains(", 14.0, REGULAR, -1,")).count(),
                "three help lines, none shrunk");
        assertFalse(drew(calls, "Score,"), "no score is counted on the menu");
    }

    @Test
    void theFieldIsOnTheScreenUnderTheScoreAndAboveTheHomeBar() {
        assertTrue(BurrowApp.FIELD_X >= 5 && BurrowApp.FIELD_X + BurrowApp.FIELD_W <= Theme.SCREEN_W - 5);
        assertTrue(BurrowApp.FIELD_Y >= 72 + 34 + 10, "clear of the score");
        assertTrue(BurrowApp.FIELD_Y + BurrowApp.FIELD_H + 36 <= Theme.SCREEN_H - Theme.HOME_BAR_H);
    }

    @Test
    void theDirectionKeysAreTakenOnlyWhilePlaying() {
        BurrowApp app = new BurrowApp(BurrowAppTest::quiet);
        app.onOpen(ctx);
        assertEquals(KeyCapture.NONE, app.keyCapture());
        assertFalse(app.onGameInput(GameInput.FORWARD, true));
        app.onTap(GameShell.START_X, GameShell.START_Y);
        assertEquals(KeyCapture.GAME, app.keyCapture());
        app.onPause();
        assertEquals(KeyCapture.NONE, app.keyCapture());
        app.onTap(180, 400);
        assertEquals(KeyCapture.GAME, app.keyCapture());
        ticks(app, 100);
        assertEquals(State.OVER, app.state());
        assertEquals(KeyCapture.NONE, app.keyCapture());
    }

    @Test
    void forwardIsUpTheScreenAndBackIsDown() {
        BurrowApp app = running(BurrowAppTest::quiet);
        press(app, GameInput.FORWARD);
        assertEquals(Dir.UP, app.current().planned());
        ticks(app, 6);
        assertEquals(10, app.current().segmentY(0));
        press(app, GameInput.LEFT);
        ticks(app, 6);
        press(app, GameInput.BACK);
        ticks(app, 6);
        assertEquals(Dir.DOWN, app.current().heading());
        press(app, GameInput.RIGHT);
        ticks(app, 6);
        assertEquals(Dir.RIGHT, app.current().heading());
        press(app, GameInput.JUMP);
        press(app, GameInput.SNEAK);
        assertEquals(Dir.RIGHT, app.current().planned());
    }

    @Test
    void aQuickUpThenLeftIsTwoTurnsAndNeverAReversal() {
        BurrowApp app = running(BurrowAppTest::quiet);
        app.tick();
        press(app, GameInput.FORWARD);
        press(app, GameInput.LEFT);
        ticks(app, 5);
        assertEquals(10, app.current().segmentY(0));
        ticks(app, 6);
        assertEquals(State.PLAYING, app.state());
        assertEquals(6, app.current().segmentX(0));
        assertEquals(Dir.LEFT, app.current().heading());
        press(app, GameInput.RIGHT);
        ticks(app, 6);
        assertEquals(Dir.LEFT, app.current().heading());
        assertEquals(State.PLAYING, app.state());
    }

    @Test
    void namedKeysAreNotTheGames() {
        BurrowApp app = running(BurrowAppTest::quiet);
        Dir before = app.current().planned();
        assertFalse(app.onKey(PhoneKey.UP, true));
        assertFalse(app.onKey(PhoneKey.LEFT, true));
        assertFalse(app.onKey(PhoneKey.ENTER, true));
        assertEquals(before, app.current().planned());
    }

    @Test
    void aTapTurnsTowardsTheTappedSideOfTheHead() {
        BurrowApp app = running(BurrowAppTest::quiet);
        click(app, HEAD_X + 10, HEAD_Y - 120);
        assertEquals(Dir.UP, app.current().planned());

        app = running(BurrowAppTest::quiet);
        click(app, HEAD_X + 150, HEAD_Y + 40);
        assertEquals(Dir.DOWN, app.current().planned());

        app = running(BurrowAppTest::quiet);
        click(app, HEAD_X + 150, HEAD_Y + 2);
        click(app, HEAD_X - 100, HEAD_Y - 1);
        assertEquals(Dir.RIGHT, app.current().planned());
    }

    @Test
    void aPressIsDecidedWhenTheButtonComesUpHoweverLongItIsHeld() {
        BurrowApp app = running(BurrowAppTest::quiet);
        app.onPointer(100, 600, false);
        app.onTap(100, 600);
        for (int i = 0; i < 5; i++) {
            app.onPointer(100 + i, 600, true);
            app.tick();
        }
        assertEquals(Dir.RIGHT, app.current().planned(), "held still: nothing yet");
        app.onPointer(104, 601, false);
        assertEquals(Dir.DOWN, app.current().planned());
    }

    @Test
    void twoQuickTapsAreTwoTurns() {
        BurrowApp app = running(BurrowAppTest::quiet);
        click(app, HEAD_X, HEAD_Y - 100);
        click(app, HEAD_X - 100, HEAD_Y);
        ticks(app, 12);
        assertEquals(Dir.LEFT, app.current().heading());
        assertEquals(10, app.current().segmentY(0));
    }

    @Test
    void aSwipeTurnsTheWayOfTheDragAndItsPressIsNotATap() {
        BurrowApp app = running(BurrowAppTest::quiet);
        app.onPointer(180, 700, false);
        app.onTap(180, 700);
        app.onPointer(182, 690, true);
        assertEquals(Dir.RIGHT, app.current().planned(), "not far enough yet");
        app.onPointer(184, 700 - BurrowApp.SWIPE, true);
        assertEquals(Dir.UP, app.current().planned());
        app.onPointer(184 - 3 * BurrowApp.SWIPE, 678, true);
        assertEquals(Dir.UP, app.current().planned());
        app.onPointer(100, 678, false);
        assertEquals(Dir.UP, app.current().planned(), "and the release is not a tap either");
        ticks(app, 12);
        assertEquals(Dir.UP, app.current().heading());
        assertEquals(9, app.current().segmentY(0));
    }

    @Test
    void aSlowSwipeIsOneTurn() {
        BurrowApp app = running(BurrowAppTest::quiet);
        app.onPointer(180, 700, false);
        app.onTap(180, 700);
        for (int i = 1; i <= 6; i++) {
            app.onPointer(180, 700 - 4 * i, true);
            assertEquals(i < 5 ? Dir.RIGHT : Dir.UP, app.current().planned(), "after " + i + " ticks of dragging");
            app.tick();
        }
        app.onPointer(180, 676, false);
        ticks(app, 12);
        assertEquals(State.PLAYING, app.state());
        assertEquals(Dir.UP, app.current().heading());
        assertEquals(7, app.current().segmentX(0), "straight up from where it was");
        assertEquals(8, app.current().segmentY(0));
    }

    @Test
    void theScoreIsWhereEveryGameHasItAndTheHeadGlidesBetweenCells() {
        BurrowApp app = running(BurrowAppTest::quiet);
        List<String> calls = draw(app, 0f);
        assertTrue(calls.contains("text(Score, 20.0, 54.0, 14.0, REGULAR, " + Theme.TEXT_DIM + ", LEFT)"), calls.toString());
        assertTrue(calls.contains("text(0, 20.0, 72.0, 34.0, SEMIBOLD, " + Theme.TEXT + ", LEFT)"));
        assertTrue(drew(calls, "Length 3,"));
        assertEquals(HEAD_X, headX(app, 0f), 0.01f);
        ticks(app, 6);
        assertEquals(HEAD_X, headX(app, 0f), 0.01f, "just leaving the old cell");
        ticks(app, 3);
        assertEquals(HEAD_X + BurrowApp.CELL / 2, headX(app, 0f), 0.01f);
        assertEquals(HEAD_X + BurrowApp.CELL * 4 / 6, headX(app, 1f), 0.01f);
    }

    @Test
    void nothingMovesUnderThePauseCard() {
        BurrowApp app = running(BurrowAppTest::quiet);
        ticks(app, 9);
        app.onPause();
        assertEquals(State.PAUSED, app.state());
        assertEquals(draw(app, 0.1f), draw(app, 0.9f));
        assertTrue(drew(draw(app, 0f), "Paused,"));
    }

    @Test
    void anEatenCrumbShowsItsPointsAndTheNextBlockCounter() {
        BurrowApp app = running(seed -> {
            BurrowGame g = new BurrowGame(seed, false);
            g.putCrumb(8, 11);
            return g;
        });
        ticks(app, 6);
        List<String> calls = draw(app, 0f);
        assertTrue(drew(calls, "10,"));
        assertTrue(drew(calls, "+10,"));
        assertTrue(drew(calls, "Length 4,"));
        assertTrue(drew(calls, "Next block,"));
        ticks(app, 12);
        assertFalse(drew(draw(app, 0f), "+10,"), "the points fade away");
    }

    @Test
    void aRunIntoTheWallIsADeadEndAndIsRecordedWithItsPlayTime() {
        BurrowApp app = running(seed -> {
            BurrowGame g = new BurrowGame(seed, false);
            g.putCrumb(8, 11);
            return g;
        });
        BurrowGame first = app.current();
        ticks(app, 6);
        first.putCrumb(0, 0);
        ticks(app, 100);
        assertEquals(State.OVER, app.state());
        List<String> calls = draw(app, 0f);
        assertTrue(drew(calls, "Dead End,"));
        assertTrue(drew(calls, "New best,"));
        assertEquals(10, ctx.scores().best("burrow"));
        List<Unsent> runs = ctx.scores().unsent("Player");
        assertEquals(List.of(new Unsent(Game.BURROW, 10, 3, "Player")), runs, "eight steps of six ticks");
        assertTrue(ScoreRules.plausible(Game.BURROW, 10, 3));
        ticks(app, GameShell.OVER_GUARD_TICKS);
        assertTrue(app.onTap(GameShell.START_X, GameShell.START_Y));
        assertNotSame(first, app.current());
        assertEquals(State.PLAYING, app.state());
    }

    @Test
    void aFullFieldIsAWin() {
        BurrowApp app = running(seed -> new BurrowGame(seed, false));
        for (int i = 0; i < 2000 && app.state() == State.PLAYING; i++) {
            BurrowGameTest.feed(app.current());
            app.tick();
        }
        assertEquals(State.OVER, app.state());
        assertTrue(app.current().won());
        assertTrue(drew(draw(app, 0f), "Burrow Filled,"));
        Unsent run = ctx.scores().unsent("Player").get(0);
        assertEquals(3270, run.score());
        assertTrue(ScoreRules.plausible(run.game(), run.score(), run.seconds()), run.toString());
    }

    @Test
    void theDevScriptIsAliveForThePlayPictureAndThenLetsTheRunEnd() {
        for (long seed = 1; seed <= 60; seed++) {
            long s = seed;
            BurrowApp app = running(ignored -> new BurrowGame(s));
            int tick = 0;
            for (; tick < 6000 && app.state() == State.PLAYING; tick++) {
                app.devDrive(tick);
                app.tick();
            }
            assertTrue(tick > 100, "seed " + seed + ": the run ended after " + tick + " ticks, before the picture");
            assertEquals(State.OVER, app.state(), "seed " + seed + ": the run never ended");
        }
    }
}
