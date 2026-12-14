package com.elongatedorange.ophone.core.games.glide;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.elongatedorange.ophone.core.data.ScoreStore.Unsent;
import com.elongatedorange.ophone.core.games.GameShell;
import com.elongatedorange.ophone.core.games.GameShell.State;
import com.elongatedorange.ophone.core.games.SoloGames;
import com.elongatedorange.ophone.core.games.glide.GlideGame.End;
import com.elongatedorange.ophone.core.games.glide.GlideGame.Spire;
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
import java.util.function.Supplier;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class GlideAppTest {
    @TempDir Path dir;
    FakePhoneContext ctx;

    @BeforeEach
    void setUp() {
        ctx = new FakePhoneContext(dir);
    }

    private static GlideGame sky() {
        return new GlideGame(List.of());
    }

    private static GlideGame fourPoints() {
        GlideGame probe = sky();
        for (int i = 0; i < 8; i++) probe.tick();
        return new GlideGame(List.of(new Spire(0, 56, GlideGame.START_Y, 2 * GlideGame.FIELD_H, true, probe.y())));
    }

    private GlideApp open(Supplier<GlideGame> games) {
        GlideApp app = new GlideApp(games);
        app.onOpen(ctx);
        return app;
    }

    private static void tapButton(GlideApp app) {
        assertTrue(app.onTap(GameShell.START_X, GameShell.START_Y));
    }

    private GlideApp running(Supplier<GlideGame> games) {
        GlideApp app = open(games);
        tapButton(app);
        assertEquals(State.PLAYING, app.state());
        return app;
    }

    private static void tickUntilOver(GlideApp app) {
        for (int i = 0; i < 200 && app.state() == State.PLAYING; i++) app.tick();
        assertEquals(State.OVER, app.state());
    }

    private static List<String> draw(GlideApp app, float partialTick) {
        RecordingCanvas c = new RecordingCanvas();
        app.draw(c, partialTick);
        return c.calls();
    }

    private static List<String> draw(GlideApp app) {
        return draw(app, 0f);
    }

    private static boolean drew(List<String> calls, String textPrefix) {
        return calls.stream().anyMatch(s -> s.startsWith("text(" + textPrefix));
    }

    private static List<Float> sparkXs(GlideApp app) {
        return draw(app, 1f).stream().filter(s -> s.startsWith("fillRoundRect("))
                .map(s -> s.substring(14, s.length() - 1).split(", "))
                .filter(a -> {
                    int rgb = Integer.parseInt(a[5]) & 0xFFFFFF;
                    return rgb == 0xFFE9A8 || rgb == 0xFF8E5C || rgb == 0xDDE6FF;
                })
                .map(a -> Float.parseFloat(a[0]) + Float.parseFloat(a[2]) / 2).toList();
    }

    private static int sparks(GlideApp app) {
        return sparkXs(app).size();
    }

    @Test
    void identity() {
        GlideApp app = new GlideApp();
        assertEquals("glide", app.id());
        assertEquals("Elytra Glide", app.title());
        assertEquals(new ImageRef.Builtin("app/glide"), app.icon());
        assertEquals(SoloGames.FOLDER, app.folder());
        assertEquals(AppCategory.GAME, app.category());
        assertEquals(GlideApp.ID, Game.GLIDE.id());
    }

    @Test
    void isOneOfTheSoloGamesAndRunsInTheShell() {
        assertEquals(1, SoloGames.all().stream().filter(a -> a instanceof GlideApp && a instanceof GameShell<?>).count());
    }

    @Test
    void menuShowsBestAndHowToPlayInThreeLines() {
        ctx.scores().submit("glide", 41);
        GlideApp app = open(GlideAppTest::sky);
        assertEquals(State.MENU, app.state());
        List<String> calls = draw(app);
        assertTrue(drew(calls, "Elytra Glide,"));
        assertTrue(drew(calls, "Best 41,"));
        assertTrue(drew(calls, "Tap or press jump to fire a rocket.,"));
        assertTrue(drew(calls, "Thread the gaps between the spires,"));
        assertTrue(drew(calls, "and catch firework stars for 3 each.,"));
        assertTrue(drew(calls, "Start,"));
        assertTrue(drew(calls, "Leaderboard,"));
        assertFalse(drew(calls, "Score,"), "no score is counted on the menu");
        long helpLines = calls.stream().filter(s -> s.startsWith("text(") && s.contains(", 14.0, REGULAR")).count();
        assertEquals(3, helpLines, "three lines of help, none shrunk to fit");
    }

    @Test
    void theMenusGameStandsStill() {
        GlideApp app = open(GlideAppTest::sky);
        float y = app.current().y();
        for (int i = 0; i < 50; i++) app.tick();
        assertEquals(y, app.current().y());
        assertEquals(draw(app, 0.1f), draw(app, 0.9f));
    }

    @Test
    void theLeaderboardOpensFromTheMenu() {
        GlideApp app = open(GlideAppTest::sky);
        assertTrue(app.onTap(GameShell.BOARD_X, GameShell.BOARD_Y));
        assertEquals(State.BOARD, app.state());
        assertTrue(app.onBack());
        assertEquals(State.MENU, app.state());
    }

    @Test
    void jumpIsAControlSoKeysAreTakenWhilePlayingAndOnlyThen() {
        GlideApp app = open(GlideAppTest::sky);
        assertEquals(KeyCapture.NONE, app.keyCapture());
        tapButton(app);
        assertEquals(KeyCapture.GAME, app.keyCapture());
        app.onPause();
        assertEquals(KeyCapture.NONE, app.keyCapture());
        app.onTap(180, 400);
        assertEquals(KeyCapture.GAME, app.keyCapture());
        tickUntilOver(app);
        assertEquals(KeyCapture.NONE, app.keyCapture());
    }

    @Test
    void jumpFiresARocketOnThePressAndNotOnTheRelease() {
        GlideApp app = running(GlideAppTest::sky);
        for (int i = 0; i < 15; i++) app.tick();
        assertTrue(app.current().vy() > 0);
        assertTrue(app.onGameInput(GameInput.JUMP, true));
        assertEquals(-GlideGame.KICK, app.current().vy());
        assertEquals(1, app.current().kicks());
        app.tick();
        assertTrue(app.onGameInput(GameInput.JUMP, true), "the key repeating while held");
        assertEquals(1, app.current().kicks(), "a held key fires once");
        assertTrue(app.onGameInput(GameInput.JUMP, false));
        assertEquals(1, app.current().kicks());
        app.onGameInput(GameInput.JUMP, true);
        assertEquals(2, app.current().kicks());
    }

    @Test
    void noOtherKeyDoesAnything() {
        GlideApp app = running(GlideAppTest::sky);
        for (GameInput input : GameInput.values()) {
            if (input == GameInput.JUMP) continue;
            app.onGameInput(input, true);
            app.onGameInput(input, false);
        }
        assertEquals(0, app.current().kicks());
    }

    @Test
    void aTapAnywhereFiresARocket() {
        GlideApp app = running(GlideAppTest::sky);
        assertTrue(app.onTap(20, 760));
        assertTrue(app.onTap(340, 60));
        assertTrue(app.onTap(180, 400));
        assertEquals(3, app.current().kicks());
    }

    @Test
    void nothingIsFiredOnTheMenu() {
        GlideApp app = open(GlideAppTest::sky);
        assertFalse(app.onGameInput(GameInput.JUMP, true));
        app.onTap(180, 200);
        assertEquals(0, app.current().kicks());
        assertEquals(State.MENU, app.state());
    }

    @Test
    void backPausesThenLeavesAndTheContinuingTapFiresNothing() {
        GlideApp app = new GlideApp(GlideAppTest::sky);
        PhoneOS os = new PhoneOS(ctx, List.of(app));
        os.tap(180, 400);
        os.openApp("glide");
        os.tap(GameShell.START_X, GameShell.START_Y);
        for (int i = 0; i < 5; i++) os.tick(true);
        assertEquals(KeyCapture.GAME, os.keyCapture());
        assertTrue(os.back());
        assertEquals(State.PAUSED, app.state());
        assertEquals(KeyCapture.NONE, os.keyCapture());
        float y = app.current().y(), d = app.current().distance();
        os.tick(true);
        assertEquals(y, app.current().y());
        assertEquals(d, app.current().distance());
        List<String> calls = draw(app);
        assertTrue(drew(calls, "Paused,"));
        assertTrue(drew(calls, "Tap to continue,"));
        os.tap(180, 400);
        assertEquals(State.PLAYING, app.state());
        assertEquals(0, app.current().kicks(), "the tap that continues is not also a rocket");
        os.tick(true);
        assertTrue(app.current().distance() > d);
        assertTrue(os.back());
        assertTrue(os.back());
        assertEquals("", os.foregroundAppId());
    }

    @Test
    void nothingMovesWhilePaused() {
        GlideApp app = running(() -> new GlideGame(5));
        for (int t = 0; t < 70; t++) {
            app.devDrive(t);
            app.tick();
        }
        assertNotEquals(draw(app, 0.1f), draw(app, 0.9f), "in play the picture moves between ticks");
        app.onPause();
        assertEquals(draw(app, 0.1f), draw(app, 0.9f));
        for (int i = 0; i < 5; i++) app.tick();
        assertEquals(draw(app, 0.1f), draw(app, 0.5f));
    }

    @Test
    void aRunEndsOnTheCardIsRecordedWithItsTimeAndPlayAgainStartsAnother() {
        GlideApp app = running(GlideAppTest::fourPoints);
        GlideGame first = app.current();
        int ticks = 0;
        while (app.state() == State.PLAYING && ticks < 200) {
            app.tick();
            ticks++;
        }
        assertEquals(State.OVER, app.state());
        assertEquals(End.FLOOR, first.end());
        assertEquals(4, first.score());
        assertEquals(4, ctx.scores().best("glide"));
        int seconds = (ticks + 19) / 20;
        assertEquals(List.of(new Unsent(Game.GLIDE, 4, seconds, "Player")), ctx.scores().unsent("Player"));
        assertTrue(ScoreRules.plausible(Game.GLIDE, 4, seconds));
        List<String> calls = draw(app);
        assertTrue(drew(calls, "Flight Over,"));
        assertTrue(drew(calls, "New best,"));
        assertTrue(drew(calls, "4,"));
        assertTrue(drew(calls, "Best 4,"));
        assertTrue(drew(calls, "Play Again,"));
        assertEquals(draw(app, 0.2f), draw(app, 0.8f), "nothing moves under the card");
        assertFalse(app.onTap(GameShell.START_X, GameShell.START_Y), "a tap meant for the glider does not start the next");
        for (int i = 0; i < GameShell.OVER_GUARD_TICKS; i++) app.tick();
        tapButton(app);
        assertEquals(State.PLAYING, app.state());
        assertNotSame(first, app.current());
        assertEquals(0, app.current().score());
        assertFalse(drew(draw(app), "Flight Over,"));
    }

    @Test
    void leavingARunRecordsItOnce() {
        GlideApp app = running(GlideAppTest::fourPoints);
        for (int i = 0; i < 25; i++) app.tick();
        app.onClose();
        assertEquals(List.of(new Unsent(Game.GLIDE, 4, 2, "Player")), ctx.scores().unsent("Player"));
        app.onOpen(ctx);
        assertEquals(State.MENU, app.state());
        assertTrue(drew(draw(app), "Best 4,"));
        app.onClose();
        assertEquals(1, ctx.scores().unsent("Player").size());
    }

    @Test
    void theScoreIsDrawnWhereEveryGameDrawsIt() {
        GlideApp app = running(GlideAppTest::fourPoints);
        for (int i = 0; i < 25; i++) app.tick();
        List<String> calls = draw(app);
        assertTrue(calls.contains("text(Score, 20.0, 54.0, 14.0, REGULAR, " + 0xFF8E8E93 + ", LEFT)"), calls.toString());
        assertTrue(calls.stream().anyMatch(s -> s.startsWith("text(4, 20.0, 72.0, 34.0, SEMIBOLD, ")));
    }

    @Test
    void aTakenStarLeavesAPlusThreeForAMoment() {
        GlideApp app = running(GlideAppTest::fourPoints);
        while (app.current().stars() == 0) app.tick();
        assertTrue(drew(draw(app), "+3,"));
        for (int i = 0; i < 20; i++) app.tick();
        assertFalse(drew(draw(app), "+3,"));
    }

    @Test
    void aRocketLeavesAShortTrail() {
        GlideApp app = running(GlideAppTest::sky);
        for (int i = 0; i < 3; i++) app.tick();
        assertEquals(0, sparks(app), "the launch leaves none");
        app.onTap(180, 400);
        assertEquals(0, sparks(app));
        app.tick();
        assertEquals(5, sparks(app), "sparks behind the glider");
        float glider = GlideApp.GLIDER_X;
        assertTrue(sparkXs(app).stream().allMatch(x -> x < glider), "behind it: " + sparkXs(app));
        app.tick();
        app.tick();
        assertTrue(sparks(app) > 0);
        for (int t = 0; t < 10; t++) app.tick();
        assertFalse(app.current().over());
        assertEquals(0, sparks(app), "well under a second later the trail has burnt out");
    }

    @Test
    void theGliderTiltsWithItsVerticalSpeed() {
        GlideApp app = running(GlideAppTest::sky);
        app.tick();
        List<String> climbing = draw(app, 1f);
        for (int i = 0; i < 25; i++) app.tick();
        assertTrue(app.current().vy() > 10);
        List<String> diving = draw(app, 1f);
        String gilt = ", " + 0xFFFFC857 + ")";
        long rowsLevelish = climbing.stream().filter(s -> s.startsWith("fillRect(") && s.endsWith(gilt)).count();
        long rowsDiving = diving.stream().filter(s -> s.startsWith("fillRect(") && s.endsWith(gilt)).count();
        assertTrue(rowsLevelish > 0 && rowsDiving > 0);
        assertNotEquals(rowsLevelish, rowsDiving);
    }

    @Test
    void theSpiresDrawnAreNeverNarrowerThanTheSpiresThatCount() {
        GlideApp app = running(() -> new GlideGame(List.of(new Spire(0, 150, 330, 190, false, 0))));
        for (int i = 0; i < 5; i++) app.tick();
        float middle = GlideApp.GLIDER_X + 150 - app.current().distance();
        long stone = draw(app, 1f).stream().filter(s -> s.startsWith("gradient(")).map(s -> s.substring(9).split(", "))
                .filter(a -> Math.abs(Float.parseFloat(a[0]) + Float.parseFloat(a[2]) / 2 - middle) < 0.01f
                        && Float.parseFloat(a[2]) < 100)
                .peek(a -> assertTrue(Float.parseFloat(a[2]) >= GlideGame.SPIRE_W, "a tier " + a[2] + " wide"))
                .count();
        assertEquals(6, stone, "three tiers to each spire of the pair");
    }

    @Test
    void theDevScriptIsAliveForThePlayPictureAndThenLetsTheRunEnd() {
        for (long seed = 1; seed <= 40; seed++) {
            long s = seed;
            GlideApp app = running(() -> new GlideGame(s));
            int tick = 0;
            for (; tick < 6000 && app.state() == State.PLAYING; tick++) {
                app.devDrive(tick);
                app.tick();
                if (tick == 99) assertTrue(app.current().score() >= 1, "seed " + seed + ": something scored by the picture");
            }
            assertTrue(tick > 100, "seed " + seed + ": the run ended after " + tick + " ticks, before the picture");
            assertTrue(tick < 200, "seed " + seed + ": the run went on for " + tick + " ticks");
            assertEquals(State.OVER, app.state(), "seed " + seed + ": the run never ended");
        }
    }

    @Test
    void aStrongRunSurvivesAndStaysInsideTheScoreRules() {
        for (long seed = 1; seed <= 12; seed++) {
            long s = seed;
            FakePhoneContext own = new FakePhoneContext(dir.resolve("strong" + seed));
            GlideApp app = new GlideApp(() -> new GlideGame(s));
            app.onOpen(own);
            tapButton(app);
            GlidePilot pilot = new GlidePilot(seed);
            for (int tick = 1; tick <= 9600; tick++) {
                pilot.fly(app.current());
                app.tick();
                assertEquals(State.PLAYING, app.state(), "seed " + seed + ": the pilot crashed at tick " + tick
                        + " after " + app.current().passed() + " spires: " + app.current().end()
                        + (pilot.stuck() ? " (it saw no way through)" : ""));
                if (app.current().score() > 0) {
                    assertTrue(ScoreRules.plausible(Game.GLIDE, app.current().score(), (tick + 19) / 20),
                            "seed " + seed + ": " + app.current().score() + " after " + tick + " ticks");
                }
            }
            assertEquals(GlideGame.MAX_SPEED, app.current().speed());
            int passed = app.current().passed(), stars = app.current().stars();
            app.onClose();
            List<Unsent> runs = own.scores().unsent("Player");
            assertEquals(1, runs.size());
            Unsent run = runs.get(0);
            assertEquals(480, run.seconds());
            assertEquals(passed + 3 * stars, run.score());
            assertTrue(passed > 330, "seed " + seed + ": " + passed + " spires");
            assertTrue(stars >= passed / 4 - 4, "seed " + seed + ": " + stars + " stars of " + passed / 4);
            assertTrue(ScoreRules.plausible(run.game(), run.score(), run.seconds()), run.toString());
        }
    }
}
