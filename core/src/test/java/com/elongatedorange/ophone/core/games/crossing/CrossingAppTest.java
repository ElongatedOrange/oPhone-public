package com.elongatedorange.ophone.core.games.crossing;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.elongatedorange.ophone.core.data.ScoreStore.Unsent;
import com.elongatedorange.ophone.core.games.GameShell;
import com.elongatedorange.ophone.core.games.GameShell.State;
import com.elongatedorange.ophone.core.games.SoloGames;
import com.elongatedorange.ophone.core.games.crossing.CrossingGame.Dir;
import com.elongatedorange.ophone.core.games.crossing.CrossingGame.End;
import com.elongatedorange.ophone.core.games.crossing.CrossingGame.Row;
import com.elongatedorange.ophone.core.input.GameInput;
import com.elongatedorange.ophone.core.input.KeyCapture;
import com.elongatedorange.ophone.core.os.PhoneOS;
import com.elongatedorange.ophone.core.testing.FakePhoneContext;
import com.elongatedorange.ophone.core.testing.RecordingCanvas;
import com.elongatedorange.ophone.core.ui.ImageRef;
import com.elongatedorange.ophone.protocol.AppCategory;
import com.elongatedorange.ophone.protocol.Game;
import com.elongatedorange.ophone.protocol.ScoreRules;
import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Supplier;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class CrossingAppTest {
    @TempDir Path dir;
    FakePhoneContext ctx;

    @BeforeEach
    void setUp() {
        ctx = new FakePhoneContext(dir);
    }

    private static CrossingGame meadow() {
        return new CrossingGame(i -> Row.meadow());
    }

    private static CrossingGame pond() {
        return new CrossingGame(i -> i == 1 ? Row.pads(0) : Row.meadow());
    }

    private static CrossingGame river() {
        return new CrossingGame(i -> i == 1 ? Row.rafts(0.05, new double[] {3.0}, new double[] {3.0}) : Row.meadow());
    }

    private CrossingApp open(Supplier<CrossingGame> games) {
        CrossingApp app = new CrossingApp(games);
        app.onOpen(ctx);
        return app;
    }

    private static void tapButton(CrossingApp app) {
        assertTrue(app.onTap(GameShell.START_X, GameShell.START_Y));
    }

    private CrossingApp running(Supplier<CrossingGame> games) {
        CrossingApp app = open(games);
        tapButton(app);
        assertEquals(State.PLAYING, app.state());
        return app;
    }

    private static void press(CrossingApp app, GameInput input) {
        app.onGameInput(input, true);
        app.onGameInput(input, false);
    }

    private static void ticks(CrossingApp app, int n) {
        for (int i = 0; i < n; i++) app.tick();
    }

    private static void hop(CrossingApp app, GameInput input) {
        press(app, input);
        ticks(app, CrossingGame.HOP_TICKS);
    }

    private static void waitOutTheGuard(CrossingApp app) {
        ticks(app, GameShell.OVER_GUARD_TICKS);
    }

    private static List<String> draw(CrossingApp app, float partialTick) {
        RecordingCanvas c = new RecordingCanvas();
        app.draw(c, partialTick);
        return c.calls();
    }

    private static List<String> draw(CrossingApp app) {
        return draw(app, 0f);
    }

    private static boolean drew(List<String> calls, String textPrefix) {
        return calls.stream().anyMatch(s -> s.startsWith("text(" + textPrefix));
    }

    @Test
    void identity() {
        CrossingApp app = new CrossingApp();
        assertEquals("crossing", app.id());
        assertEquals("Hen Hop", app.title());
        assertEquals(new ImageRef.Builtin("app/crossing"), app.icon());
        assertEquals(SoloGames.FOLDER, app.folder());
        assertEquals(AppCategory.GAME, app.category());
        assertEquals(CrossingApp.ID, Game.CROSSING.id());
    }

    @Test
    void isOneOfTheSoloGamesAndRunsInTheShell() {
        assertEquals(1, SoloGames.all().stream().filter(a -> a instanceof CrossingApp && a instanceof GameShell<?>).count());
    }

    @Test
    void menuShowsTheTitleBestAndThreeLinesOfHelpUnshrunk() {
        ctx.scores().submit("crossing", 57);
        CrossingApp app = open(CrossingAppTest::meadow);
        assertEquals(State.MENU, app.state());
        List<String> calls = draw(app);
        assertTrue(drew(calls, "Hen Hop,"));
        assertTrue(drew(calls, "Best 57,"));
        assertTrue(drew(calls, "Tap ahead to hop on, a side to step.,"));
        assertTrue(drew(calls, "Tap the bottom middle to hop back.,"));
        assertTrue(drew(calls, "Or use the move keys. Mind the fox!,"));
        assertTrue(drew(calls, "Start,"));
        assertTrue(drew(calls, "Leaderboard,"));
        assertFalse(drew(calls, "Score,"), "no score is counted on the menu");
        long helpLines = calls.stream().filter(s -> s.startsWith("text(") && s.contains(", 14.0, REGULAR")).count();
        assertEquals(3, helpLines, "all three lines of help are on the card, none shrunk");
    }

    @Test
    void aFreshGameFromARealSeedDrawsWithoutTrouble() {
        CrossingApp app = new CrossingApp();
        app.onOpen(ctx);
        assertFalse(draw(app).isEmpty());
        tapButton(app);
        for (int i = 0; i < 400 && app.state() == State.PLAYING; i++) {
            app.devDrive(i);
            app.tick();
            assertFalse(draw(app, 0.5f).isEmpty());
        }
    }

    @Test
    void theDirectionKeysAreControlsSoKeysAreTakenWhilePlayingAndOnlyThen() {
        CrossingApp app = open(CrossingAppTest::pond);
        assertEquals(KeyCapture.NONE, app.keyCapture());
        tapButton(app);
        assertEquals(KeyCapture.GAME, app.keyCapture());
        app.onPause();
        assertEquals(KeyCapture.NONE, app.keyCapture());
        app.onTap(180, 400);
        assertEquals(KeyCapture.GAME, app.keyCapture());
        hop(app, GameInput.FORWARD);
        assertEquals(State.OVER, app.state());
        assertEquals(KeyCapture.NONE, app.keyCapture());
    }

    @Test
    void theFourDirectionKeysHopOnPress() {
        CrossingApp app = running(CrossingAppTest::meadow);
        assertTrue(app.onGameInput(GameInput.FORWARD, true));
        app.tick();
        assertEquals(1, app.current().hen().row());
        assertTrue(app.onGameInput(GameInput.FORWARD, false));
        ticks(app, 12);
        assertEquals(1, app.current().hen().row(), "letting go does nothing");
        hop(app, GameInput.LEFT);
        assertEquals(3, app.current().hen().column());
        hop(app, GameInput.RIGHT);
        hop(app, GameInput.RIGHT);
        assertEquals(5, app.current().hen().column());
        hop(app, GameInput.FORWARD);
        hop(app, GameInput.BACK);
        assertEquals(1, app.current().hen().row());
        hop(app, GameInput.JUMP);
        assertEquals(2, app.current().hen().row(), "jump hops forward too");
        hop(app, GameInput.SNEAK);
        assertEquals(2, app.current().hen().row());
        assertEquals(5, app.current().hen().column());
    }

    @Test
    void aHeldKeyIsOneHop() {
        CrossingApp app = running(CrossingAppTest::meadow);
        app.onGameInput(GameInput.FORWARD, true);
        for (int i = 0; i < 40; i++) {
            app.onGameInput(GameInput.FORWARD, true);
            app.tick();
        }
        assertEquals(1, app.current().hen().row(), "a held key does not run the hen on");
        app.onGameInput(GameInput.FORWARD, false);
        app.onGameInput(GameInput.FORWARD, true);
        app.tick();
        assertEquals(2, app.current().hen().row());
    }

    @Test
    void movementInputsAreNotTakenOnTheMenu() {
        CrossingApp app = open(CrossingAppTest::meadow);
        assertFalse(app.onGameInput(GameInput.FORWARD, true));
        app.tick();
        assertEquals(0, app.current().hen().row());
    }

    @Test
    void tapZones() {
        assertEquals(Dir.FORWARD, CrossingApp.zone(180, 200));
        assertEquals(Dir.FORWARD, CrossingApp.zone(20, 100), "the whole top half hops on");
        assertEquals(Dir.FORWARD, CrossingApp.zone(340, 389));
        assertEquals(Dir.LEFT, CrossingApp.zone(60, 500));
        assertEquals(Dir.RIGHT, CrossingApp.zone(300, 500));
        assertEquals(Dir.FORWARD, CrossingApp.zone(180, 500));
        assertEquals(Dir.BACK, CrossingApp.zone(180, 700));
        assertEquals(Dir.LEFT, CrossingApp.zone(60, 740));
        assertEquals(Dir.RIGHT, CrossingApp.zone(300, 740));
    }

    @Test
    void tapsHopTheHen() {
        CrossingApp app = running(CrossingAppTest::meadow);
        assertTrue(app.onTap(180, 200));
        ticks(app, 4);
        assertTrue(app.onTap(180, 200));
        ticks(app, 4);
        assertEquals(2, app.current().hen().row());
        app.onTap(60, 500);
        ticks(app, 4);
        assertEquals(3, app.current().hen().column());
        app.onTap(300, 500);
        ticks(app, 4);
        app.onTap(300, 500);
        ticks(app, 4);
        assertEquals(5, app.current().hen().column());
        app.onTap(180, 700);
        ticks(app, 4);
        assertEquals(1, app.current().hen().row());
    }

    @Test
    void backPausesThenLeavesAndTheTapThatContinuesDoesNotHop() {
        CrossingApp app = new CrossingApp(CrossingAppTest::meadow);
        PhoneOS os = new PhoneOS(ctx, List.of(app));
        os.tap(180, 400);
        os.openApp("crossing");
        os.tap(GameShell.START_X, GameShell.START_Y);
        assertEquals(KeyCapture.GAME, os.keyCapture());
        os.tick(true);
        assertTrue(os.back());
        assertEquals(State.PAUSED, app.state());
        assertEquals(KeyCapture.NONE, os.keyCapture());
        long at = app.current().ticks();
        os.tick(true);
        assertEquals(at, app.current().ticks());
        assertTrue(drew(draw(app), "Paused,"));
        os.tap(180, 200);
        assertEquals(State.PLAYING, app.state());
        os.tick(true);
        assertEquals(0, app.current().hen().row(), "the continuing tap is not a hop");
        assertTrue(os.back());
        assertTrue(os.back());
        assertEquals("", os.foregroundAppId());
    }

    @Test
    void aPausedGameHoldsStillMidHop() {
        CrossingApp app = running(CrossingAppTest::river);
        press(app, GameInput.FORWARD);
        ticks(app, 2);
        app.onPause();
        assertEquals(draw(app, 0.1f), draw(app, 0.9f), "nothing moves between frames while paused");
        assertTrue(drew(draw(app), "Paused,"));
    }

    @Test
    void theHenIsDrawnPartWayThroughAHopAndLandsWhereTheRulesHaveIt() {
        CrossingApp app = running(CrossingAppTest::meadow);
        CrossingGame g = app.current();
        float home = (CrossingGame.START_COLUMN + 0.5f) * CrossingApp.CELL;
        assertEquals(home, CrossingApp.henX(g, 0f), 1e-3);
        assertEquals(0f, CrossingApp.henRow(g, 0f), 1e-3);
        press(app, GameInput.FORWARD);
        app.tick();
        assertEquals(1, g.hen().row());
        assertEquals(0f, CrossingApp.henRow(g, 0f), 1e-3, "the hop starts where the hen was");
        assertEquals(0.25f, CrossingApp.henRow(g, 1f), 1e-3);
        ticks(app, 3);
        assertEquals(1f, CrossingApp.henRow(g, 1f), 1e-3, "landed at the end of the fourth tick");
        press(app, GameInput.LEFT);
        ticks(app, 2);
        assertEquals(home - CrossingApp.CELL * 0.5f, CrossingApp.henX(g, 1f), 1e-3, "half way through a sideways hop");
        ticks(app, 2);
        assertEquals(home - CrossingApp.CELL, CrossingApp.henX(g, 1f), 1e-3);
    }

    @Test
    void aHenOnARaftIsDrawnDriftingSmoothlyWithIt() {
        CrossingApp app = running(CrossingAppTest::river);
        CrossingGame g = app.current();
        press(app, GameInput.FORWARD);
        ticks(app, 6);
        float before = CrossingApp.henX(g, 1f);
        app.tick();
        assertEquals(before, CrossingApp.henX(g, 0f), 1e-3, "a tick begins where the last ended");
        assertEquals(before + 0.05f * CrossingApp.CELL, CrossingApp.henX(g, 1f), 1e-3);
        assertEquals((float) g.hen().x() * CrossingApp.CELL, CrossingApp.henX(g, 1f), 1e-3);
    }

    @Test
    void theScoreIsDrawnWhereTheOtherGamesHaveItWhilePlaying() {
        CrossingApp app = running(CrossingAppTest::meadow);
        hop(app, GameInput.FORWARD);
        hop(app, GameInput.FORWARD);
        List<String> calls = draw(app);
        assertTrue(calls.stream().anyMatch(s -> s.startsWith("text(Score, 20.0, 54.0, 14.0, REGULAR")), calls.toString());
        assertTrue(calls.stream().anyMatch(s -> s.startsWith("text(2, 20.0, 72.0, 34.0, SEMIBOLD")));
    }

    @Test
    void theViewFollowsTheHenUpTheField() {
        CrossingApp app = running(CrossingAppTest::meadow);
        List<String> start = draw(app, 1f);
        for (int i = 0; i < 12; i++) hop(app, GameInput.FORWARD);
        ticks(app, 30);
        List<String> later = draw(app, 1f);
        String shadowAtStart = start.stream().filter(s -> s.startsWith("fillRoundRect(") && s.contains(", 24.0, 10.0, 5.0,")).findFirst().orElseThrow();
        String shadowLater = later.stream().filter(s -> s.startsWith("fillRoundRect(") && s.contains(", 24.0, 10.0, 5.0,")).findFirst().orElseThrow();
        assertEquals(shadowAtStart, shadowLater, "the hen is back at the same place on the screen");
    }

    @Test
    void gameOverShowsHowItEndedSavesTheBestAndPlayAgainRestarts() {
        AtomicInteger made = new AtomicInteger();
        CrossingApp app = open(() -> made.getAndIncrement() < 2 ? pond() : meadow());
        tapButton(app);
        CrossingGame first = app.current();
        hop(app, GameInput.FORWARD);
        assertEquals(State.OVER, app.state());
        assertEquals(End.WATER, first.end());
        assertEquals(1, ctx.scores().best("crossing"));
        List<String> calls = draw(app);
        assertTrue(drew(calls, "Splash,"));
        assertTrue(drew(calls, "New best,"));
        assertTrue(drew(calls, "Best 1,"));
        assertTrue(drew(calls, "Play Again,"));
        assertFalse(app.onTap(GameShell.START_X, GameShell.START_Y), "a tap meant for the game does not start the next");
        waitOutTheGuard(app);
        tapButton(app);
        assertNotSame(first, app.current());
        assertEquals(State.PLAYING, app.state());
        assertEquals(0, app.current().hen().row());
    }

    @Test
    void aFatalHopIsShownFinishedWhereTheHenDied() {
        CrossingApp app = running(CrossingAppTest::pond);
        press(app, GameInput.FORWARD);
        app.tick();
        assertEquals(State.OVER, app.state());
        assertEquals(1f, CrossingApp.henRow(app.current(), 1f), 1e-3, "on the water's row, not a quarter of the way there");
        String splash = "fillRoundRect(" + (4.5f * CrossingApp.CELL - 18) + ", " + (CrossingApp.OVER_ROW_Y + CrossingApp.CELL / 2 - 18) + ", ";
        List<String> calls = draw(app);
        assertTrue(calls.stream().anyMatch(s -> s.startsWith(splash) && s.contains(", 36.0, 36.0, 18.0,")),
                "the rings are where the hen went in, clear of the card");
    }

    @Test
    void aHenSweptOffTheFieldLeavesASplashAtTheEdge() {
        CrossingApp app = running(() -> new CrossingGame(
                i -> i == 1 ? Row.rafts(0.125, new double[] {3.0}, new double[] {3.0}) : Row.meadow()));
        press(app, GameInput.FORWARD);
        for (int i = 0; i < 60 && app.state() == State.PLAYING; i++) app.tick();
        assertEquals(State.OVER, app.state());
        assertEquals(End.SWEPT, app.current().end());
        assertTrue(CrossingApp.henX(app.current(), 1f) >= 360, "the hen itself is off the screen");
        List<String> calls = draw(app);
        assertTrue(drew(calls, "Swept Away,"));
        String rings = "fillRoundRect(" + (360 - CrossingApp.EDGE_SPLASH - 18) + ", ";
        assertTrue(calls.stream().anyMatch(s -> s.startsWith(rings) && s.contains(", 36.0, 36.0, 18.0,")),
                "rings just inside the edge it went over");
    }

    @Test
    void crossingTheWholeFieldIsAWin() {
        CrossingApp app = running(CrossingAppTest::meadow);
        for (int i = 0; i < 4 * CrossingGame.MAX_SCORE && app.state() == State.PLAYING; i++) {
            app.current().hop(Dir.FORWARD);
            app.tick();
        }
        assertEquals(State.OVER, app.state());
        assertEquals(End.WON, app.current().end());
        assertTrue(drew(draw(app), "All the Way,"));
        Unsent run = ctx.scores().unsent("Player").get(0);
        assertEquals(CrossingGame.MAX_SCORE, run.score());
        assertTrue(ScoreRules.plausible(run.game(), run.score(), run.seconds()), run.toString());
    }

    @Test
    void anIdleRunEndsWithTheFoxAndRecordsNothing() {
        CrossingApp app = running(CrossingAppTest::meadow);
        ticks(app, CrossingGame.FOX_TICKS);
        assertEquals(State.OVER, app.state());
        assertTrue(drew(draw(app), "Outfoxed,"));
        assertEquals(0, ctx.scores().best("crossing"));
        assertTrue(ctx.scores().unsent("Player").isEmpty());
    }

    @Test
    void aRunWaitsForTheLeaderboardWithItsPlayTime() {
        CrossingApp app = running(CrossingAppTest::meadow);
        for (int i = 0; i < 61; i++) {
            if (i % 8 == 0) press(app, GameInput.FORWARD);
            app.tick();
        }
        app.onClose();
        assertEquals(8, ctx.scores().best("crossing"));
        assertEquals(List.of(new Unsent(Game.CROSSING, 8, 4, "Player")), ctx.scores().unsent("Player"));
    }

    @Test
    void theDevScriptIsAliveForThePlayPictureAndThenLetsTheRunEnd() {
        for (long seed = 1; seed <= 40; seed++) {
            long s = seed;
            CrossingApp app = running(() -> new CrossingGame(s));
            int tick = 0;
            for (; tick < 6000 && app.state() == State.PLAYING; tick++) {
                app.devDrive(tick);
                app.tick();
                if (tick == 99) assertTrue(app.current().score() >= 10, "seed " + seed + ": mid-action at the picture");
            }
            assertTrue(tick > 100, "seed " + seed + ": the run ended after " + tick + " ticks, before the picture");
            assertEquals(State.OVER, app.state(), "seed " + seed + ": the run never ended");
        }
    }

    @Test
    void aStrongScriptedRunStaysInsideTheScoreRules() {
        for (long seed = 1; seed <= 3; seed++) {
            long s = seed;
            FakePhoneContext own = new FakePhoneContext(dir.resolve("strong" + seed));
            CrossingApp app = new CrossingApp(() -> new CrossingGame(s));
            app.onOpen(own);
            tapButton(app);
            CrossingPilot pilot = new CrossingPilot();
            for (int tick = 1; tick <= 6000; tick++) {
                pilot.drive(app.current());
                app.tick();
                assertEquals(State.PLAYING, app.state(), "seed " + seed + ": the run ended at tick " + tick);
                if (tick % 20 == 0) {
                    assertTrue(ScoreRules.plausible(Game.CROSSING, app.current().score(), tick / 20),
                            "seed " + seed + ": " + app.current().score() + " after " + tick / 20 + " s");
                }
            }
            app.onClose();
            List<Unsent> runs = own.scores().unsent("Player");
            assertEquals(1, runs.size());
            Unsent run = runs.get(0);
            assertEquals(300, run.seconds());
            assertTrue(run.score() > 600, "a strong run, not a stroll: " + run.score());
            assertTrue(ScoreRules.plausible(run.game(), run.score(), run.seconds()), run.toString());
        }
    }
}
