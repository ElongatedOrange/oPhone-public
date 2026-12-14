package com.elongatedorange.ophone.core.games.slice;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.elongatedorange.ophone.core.data.ScoreStore.Unsent;
import com.elongatedorange.ophone.core.games.GameShell;
import com.elongatedorange.ophone.core.games.GameShell.State;
import com.elongatedorange.ophone.core.games.SoloGames;
import com.elongatedorange.ophone.core.games.slice.SliceGame.Kind;
import com.elongatedorange.ophone.core.input.GameInput;
import com.elongatedorange.ophone.core.input.KeyCapture;
import com.elongatedorange.ophone.core.testing.FakePhoneContext;
import com.elongatedorange.ophone.core.testing.RecordingCanvas;
import com.elongatedorange.ophone.core.ui.ImageRef;
import com.elongatedorange.ophone.core.ui.Theme;
import com.elongatedorange.ophone.protocol.AppCategory;
import com.elongatedorange.ophone.protocol.Game;
import com.elongatedorange.ophone.protocol.ScoreRules;
import java.nio.file.Path;
import java.util.List;
import java.util.function.Supplier;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class SliceAppTest {
    @TempDir Path dir;
    FakePhoneContext ctx;

    @BeforeEach
    void setUp() {
        ctx = new FakePhoneContext(dir);
    }

    private static SliceGame quiet() {
        return new SliceGame(1L, false);
    }

    private static SliceGame row() {
        SliceGame g = quiet();
        for (int i = 0; i < 3; i++) g.toss(Kind.values()[i], 100 + 60 * i, 400, 0, 0);
        return g;
    }

    private SliceApp open(Supplier<SliceGame> games) {
        SliceApp app = new SliceApp(games);
        app.onOpen(ctx);
        assertEquals(State.MENU, app.state());
        return app;
    }

    private SliceApp playing(Supplier<SliceGame> games) {
        SliceApp app = open(games);
        assertTrue(app.onTap(GameShell.START_X, GameShell.START_Y));
        assertEquals(State.PLAYING, app.state());
        app.onPointer(GameShell.START_X, GameShell.START_Y, false);
        return app;
    }

    private static void swipe(SliceApp app, float ax, float ay, float bx, float by) {
        app.onPointer(ax, ay, true);
        app.onPointer(bx, by, true);
    }

    private static List<String> draw(SliceApp app) {
        RecordingCanvas c = new RecordingCanvas();
        app.draw(c, 0.5f);
        return c.calls();
    }

    private static boolean drew(List<String> calls, String textPrefix) {
        return calls.stream().anyMatch(s -> s.startsWith("text(" + textPrefix));
    }

    private static long colour(List<String> calls, String call, int argb) {
        return calls.stream().filter(s -> s.startsWith(call + "(") && s.endsWith(", " + argb + ")")).count();
    }

    @Test
    void identity() {
        SliceApp app = new SliceApp();
        assertEquals("slice", app.id());
        assertEquals("Drop Slicer", app.title());
        assertEquals(new ImageRef.Builtin("app/slice"), app.icon());
        assertEquals(SoloGames.FOLDER, app.folder());
        assertEquals(AppCategory.GAME, app.category());
        assertEquals(SliceApp.ID, Game.SLICE.id());
    }

    @Test
    void isOneOfTheSoloGamesAndRunsInTheShell() {
        assertTrue(SoloGames.all().stream().anyMatch(a -> a instanceof SliceApp && a instanceof GameShell<?>));
    }

    @Test
    void theRulesAndTheScreenAgreeOnTheScreen() {
        assertEquals(Theme.SCREEN_W, SliceGame.W);
        assertEquals(Theme.SCREEN_H, SliceGame.H);
    }

    @Test
    void menuShowsBestAndHowToPlayInThreeLinesNoneShrunk() {
        ctx.scores().submit("slice", 77);
        SliceApp app = open(SliceAppTest::row);
        RecordingCanvas c = new RecordingCanvas();
        c.textWidth = (s, size, weight) -> s.length() * size * 0.5f;
        app.draw(c, 0f);
        List<String> calls = c.calls();
        assertTrue(drew(calls, "Drop Slicer,"));
        assertTrue(drew(calls, "Best 77,"));
        assertTrue(drew(calls, "Start,"));
        assertTrue(drew(calls, "Leaderboard,"));
        List<String> help = calls.stream()
                .filter(s -> s.startsWith("text(") && s.contains(", 14.0, REGULAR, " + Theme.TEXT + ",")).toList();
        assertEquals(3, help.size(), help.toString());
        assertTrue(help.get(0).startsWith("text(Hold the button and swipe"), "it says a stroke needs the button held");
        assertFalse(drew(calls, "Score,"), "no score on the menu");
    }

    @Test
    void nothingMovesOrSlicesUnderTheMenu() {
        SliceApp app = open(SliceAppTest::row);
        swipe(app, 20, 400, 340, 400);
        for (int i = 0; i < 20; i++) app.tick();
        assertEquals(3, app.current().things().size());
        assertEquals(0, app.current().ticks());
    }

    @Test
    void itIsPointerOnlySoThePlayerKeepsTheKeys() {
        SliceApp app = playing(SliceAppTest::row);
        assertEquals(KeyCapture.NONE, app.keyCapture());
        app.onGameInput(GameInput.JUMP, true);
        assertEquals(0, app.current().score());
    }

    @Test
    void aHeldSwipeSlicesAndTheScoreShowsAtOnce() {
        SliceApp app = playing(SliceAppTest::row);
        swipe(app, 60, 400, 130, 400);
        assertEquals(1, app.current().score());
        List<String> calls = draw(app);
        assertTrue(drew(calls, "Score, 20.0, 54.0, 14.0, REGULAR"));
        assertTrue(drew(calls, "1, 20.0, 72.0, 34.0, SEMIBOLD"));
        assertEquals(2, app.halves(), "the drop is in two");
        assertEquals(1, app.trail(), "and the blade shows");
        assertTrue(colour(calls, "fillRect", SliceApp.BLADE) > 0);
    }

    @Test
    void movingWithoutTheButtonSlicesNothingAndDrawsNoBlade() {
        SliceApp app = playing(SliceAppTest::row);
        app.onPointer(20, 400, false);
        app.onPointer(340, 400, false);
        assertEquals(0, app.current().score());
        assertEquals(0, app.trail());
        assertEquals(0, colour(draw(app), "fillRect", SliceApp.BLADE));
    }

    @Test
    void thePressThatTappedStartIsNotABlade() {
        SliceApp app = open(SliceAppTest::row);
        app.onTap(GameShell.START_X, GameShell.START_Y);
        swipe(app, 20, 400, 340, 400);
        assertEquals(0, app.current().score());
        app.onPointer(340, 400, false);
        swipe(app, 340, 400, 20, 400);
        assertEquals(3, app.current().score());
    }

    @Test
    void aComboIsBankedWhenTheButtonComesUpAndIsAnnounced() {
        SliceApp app = playing(SliceAppTest::row);
        swipe(app, 20, 400, 340, 400);
        assertEquals(3, app.current().score());
        app.onPointer(340, 400, false);
        assertEquals(6, app.current().score());
        assertTrue(drew(draw(app), "Combo +3,"));
        assertEquals(6, app.halves());
    }

    @Test
    void aPauseLetsGoOfTheBlade() {
        SliceApp app = playing(SliceAppTest::row);
        swipe(app, 20, 400, 340, 400);
        app.onPause();
        assertEquals(State.PAUSED, app.state());
        assertEquals(6, app.current().score(), "the stroke ended, so its combo is banked");
        app.current().toss(Kind.BONE, 180, 300, 0, 0);
        assertTrue(app.onTap(180, 400));
        swipe(app, 20, 300, 340, 300);
        assertEquals(6, app.current().score());
        assertTrue(drew(draw(app), "6, 20.0, 72.0,"));
    }

    @Test
    void theTrailFadesAndTheHalvesFallAway() {
        SliceApp app = playing(SliceAppTest::row);
        swipe(app, 20, 400, 340, 400);
        app.onPointer(340, 400, false);
        for (int i = 0; i < SliceApp.TRAIL_TICKS; i++) app.tick();
        assertEquals(0, app.trail());
        assertEquals(6, app.halves());
        for (int i = 0; i < SliceApp.HALF_TICKS; i++) app.tick();
        assertEquals(0, app.halves());
        assertFalse(drew(draw(app), "Combo"));
    }

    @Test
    void heartsAreDrawnAndGoOutOneByOne() {
        SliceApp app = playing(SliceAppTest::quiet);
        long full = colour(draw(app), "fillRoundRect", SliceApp.HEART);
        assertTrue(full > 0 && full % 3 == 0);
        app.current().toss(Kind.STRING, 180, SliceGame.H + SliceGame.DROP_RADIUS - 1, 0, 1);
        app.tick();
        assertEquals(2, app.current().hearts());
        assertEquals(full / 3 * 2, colour(draw(app), "fillRoundRect", SliceApp.HEART));
    }

    @Test
    void slicingTntClearsTheScreenAndTakesAHeart() {
        SliceApp app = playing(SliceAppTest::row);
        app.current().toss(Kind.TNT, 300, 400, 0, 0);
        swipe(app, 340, 400, 250, 400);
        assertEquals(2, app.current().hearts());
        assertTrue(app.current().things().isEmpty());
        assertEquals(0, app.halves(), "nothing was sliced");
        draw(app);
    }

    @Test
    void theRunEndsAtNoHeartsAndIsRecordedOnce() {
        SliceApp app = playing(SliceAppTest::row);
        swipe(app, 20, 400, 340, 400);
        app.onPointer(340, 400, false);
        for (int i = 0; i < 70; i++) app.tick();
        for (int i = 0; i < 3; i++) app.current().toss(Kind.STRING, 60 + 100 * i, SliceGame.H + SliceGame.DROP_RADIUS - 1, 0, 1);
        app.tick();
        assertEquals(State.OVER, app.state());
        assertEquals(List.of(new Unsent(Game.SLICE, 6, 4, "Player")), ctx.scores().unsent("Player"));
        assertTrue(ScoreRules.plausible(Game.SLICE, 6, 4));
        List<String> calls = draw(app);
        assertTrue(drew(calls, "Out of Hearts,"));
        assertTrue(drew(calls, "New best,"));
        assertTrue(drew(calls, "Best 6,"));
        swipe(app, 20, 400, 340, 400);
        for (int i = 0; i < GameShell.OVER_GUARD_TICKS; i++) app.tick();
        assertTrue(app.onTap(GameShell.START_X, GameShell.START_Y));
        assertEquals(State.PLAYING, app.state());
        assertEquals(0, app.halves());
        assertEquals(0, app.trail());
        assertEquals(1, ctx.scores().unsent("Player").size());
    }

    @Test
    void theDevScriptPlaysBelievablyThenLetsTheGameEnd() {
        for (long seed = 1; seed <= 6; seed++) {
            long s = seed;
            SliceApp app = open(() -> new SliceGame(s));
            app.onTap(GameShell.START_X, GameShell.START_Y);
            int tick = 0;
            for (; tick < 100; tick++) {
                app.devDrive(tick);
                app.tick();
                for (String call : draw(app)) assertFalse(call.contains("NaN") || call.contains("Infinity"), call);
            }
            assertEquals(State.PLAYING, app.state(), "seed " + seed + ": alive for the picture");
            assertTrue(app.current().score() >= 1, "seed " + seed + ": it has sliced something by then");
            assertEquals(3, app.current().hearts(), "seed " + seed);
            for (; tick < 1500 && app.state() == State.PLAYING; tick++) {
                app.devDrive(tick);
                app.tick();
                draw(app);
            }
            assertEquals(State.OVER, app.state(), "seed " + seed + ": the script lets go and the run ends");
        }
    }
}
