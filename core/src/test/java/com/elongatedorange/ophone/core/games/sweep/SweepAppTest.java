package com.elongatedorange.ophone.core.games.sweep;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.elongatedorange.ophone.core.data.ScoreStore.Unsent;
import com.elongatedorange.ophone.core.games.GameShell;
import com.elongatedorange.ophone.core.games.GameShell.State;
import com.elongatedorange.ophone.core.games.SoloGames;
import com.elongatedorange.ophone.core.games.sweep.SweepGame.Status;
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

class SweepAppTest {
    @TempDir Path dir;
    FakePhoneContext ctx;

    @BeforeEach
    void setUp() {
        ctx = new FakePhoneContext(dir);
    }

    private static float cx(int col) { return SweepApp.BOARD_X + col * SweepApp.CELL + SweepApp.CELL / 2; }

    private static float cy(int row) { return SweepApp.BOARD_Y + row * SweepApp.CELL + SweepApp.CELL / 2; }

    private static void tapCell(SweepApp app, int col, int row) {
        assertTrue(app.onTap(cx(col), cy(row)));
    }

    private static void tapFlagMode(SweepApp app) {
        app.onTap(SweepApp.FLAG_X, SweepApp.MODE_Y);
    }

    private static void tapDigMode(SweepApp app) {
        app.onTap(SweepApp.DIG_X, SweepApp.MODE_Y);
    }

    private SweepApp open(Supplier<SweepGame> games) {
        SweepApp app = new SweepApp(games);
        app.onOpen(ctx);
        assertEquals(State.MENU, app.state());
        return app;
    }

    private static void tapButton(SweepApp app) {
        assertTrue(app.onTap(GameShell.START_X, GameShell.START_Y));
    }

    private SweepApp playing(Supplier<SweepGame> games) {
        SweepApp app = open(games);
        tapButton(app);
        assertEquals(State.PLAYING, app.state());
        return app;
    }

    private static SweepGame puzzle() { return new SweepGame(SweepGameTest.puzzle()); }

    private static SweepGame corner() { return new SweepGame(SweepGameTest.corner()); }

    private static void ticks(SweepApp app, int n) {
        for (int i = 0; i < n; i++) app.tick();
    }

    private static void tickUntilOver(SweepApp app) {
        for (int i = 0; i < 400 && app.state() == State.PLAYING; i++) app.tick();
        assertEquals(State.OVER, app.state());
    }

    private static List<String> draw(SweepApp app) {
        RecordingCanvas c = new RecordingCanvas();
        app.draw(c, 0f);
        return c.calls();
    }

    private static boolean drew(List<String> calls, String textPrefix) {
        return calls.stream().anyMatch(s -> s.startsWith("text(" + textPrefix));
    }

    private static long covers(List<String> calls) {
        String start = "image(" + SweepApp.COVER_TEX + ", ";
        String size = ", " + SweepApp.TILE + ", " + (SweepApp.TILE - SweepApp.LIP) + ", ";
        return calls.stream().filter(s -> s.startsWith(start) && s.contains(size)).count();
    }

    private static long colour(List<String> calls, int argb) {
        ImageRef tex = argb == SweepApp.CREEPER_GREEN ? SweepApp.CREEPER_TEX
                : argb == SweepApp.STRUCK ? SweepApp.STRUCK_TEX
                : argb == SweepApp.WRONG ? SweepApp.WRONG_TEX
                : argb == SweepApp.WON_COVER ? SweepApp.WON_TEX : null;
        if (tex != null) {
            String start = "image(" + tex + ", ";
            return calls.stream().filter(s -> s.startsWith(start)).count();
        }
        return calls.stream().filter(s -> s.startsWith("fill") && s.endsWith(", " + argb + ")")).count();
    }

    @Test
    void identity() {
        SweepApp app = new SweepApp();
        assertEquals("sweep", app.id());
        assertEquals("Creeper Sweep", app.title());
        assertEquals(new ImageRef.Builtin("app/sweep"), app.icon());
        assertEquals(SoloGames.FOLDER, app.folder());
        assertEquals(AppCategory.GAME, app.category());
        assertEquals(SweepApp.ID, Game.SWEEP.id());
    }

    @Test
    void isOneOfTheSoloGamesAndRunsInTheShell() {
        assertTrue(SoloGames.all().stream().anyMatch(a -> a instanceof SweepApp && a instanceof GameShell<?>));
    }

    @Test
    void theFieldFitsTheScreenWithCellsBigEnoughToTap() {
        assertTrue(SweepApp.CELL >= 36);
        assertTrue(SweepApp.BOARD_X >= 0);
        assertTrue(SweepApp.BOARD_X + SweepGame.COLUMNS * SweepApp.CELL <= Theme.SCREEN_W);
        float bottom = SweepApp.BOARD_Y + SweepGame.ROWS * SweepApp.CELL;
        assertTrue(bottom < SweepApp.MODE_Y - SweepApp.MODE_H / 2, "the Dig/Flag control is under the field");
        assertTrue(SweepApp.MODE_Y + SweepApp.MODE_H / 2 <= Theme.SCREEN_H - Theme.HOME_BAR_H);
        assertTrue(SweepApp.MODE_H >= 44);
    }

    @Test
    void opensOnTheMenuCardOverACoveredFieldThatTakesNoTaps() {
        ctx.scores().submit("sweep", 1234);
        SweepApp app = open(() -> new SweepGame(3L));
        List<String> calls = draw(app);
        assertTrue(drew(calls, "Creeper Sweep,"));
        assertTrue(drew(calls, "Best 1234,"));
        assertTrue(drew(calls, "Start,"));
        assertTrue(drew(calls, "Leaderboard,"));
        assertEquals(108, covers(calls));
        app.onTap(cx(4), cy(2));
        assertFalse(app.current().started());
    }

    @Test
    void theHelpIsThreeLinesAndNoneIsShrunk() {
        SweepApp app = open(() -> new SweepGame(3L));
        RecordingCanvas c = new RecordingCanvas();
        c.textWidth = (s, size, weight) -> s.length() * size * 0.5f;
        app.draw(c, 0f);
        List<String> help = c.calls().stream()
                .filter(s -> s.startsWith("text(") && s.contains(", 14.0, REGULAR, " + Theme.TEXT + ",")).toList();
        assertEquals(3, help.size(), help.toString());
    }

    @Test
    void theLeaderboardOpensFromTheMenu() {
        SweepApp app = open(() -> new SweepGame(3L));
        assertTrue(app.onTap(GameShell.BOARD_X, GameShell.BOARD_Y));
        assertEquals(State.BOARD, app.state());
        assertTrue(app.onBack());
        assertEquals(State.MENU, app.state());
    }

    @Test
    void drawsScoreTimeAndCreepersLeft() {
        SweepApp app = playing(() -> new SweepGame(3L));
        List<String> calls = draw(app);
        assertTrue(drew(calls, "Score, 20.0, 54.0, 14.0, REGULAR"));
        assertTrue(drew(calls, "0, 20.0, 72.0, 34.0, SEMIBOLD"));
        assertTrue(drew(calls, "Time,"));
        assertTrue(drew(calls, "0:00,"));
        assertTrue(drew(calls, "Creepers,"));
        assertTrue(drew(calls, "20,"));
        assertTrue(drew(calls, "Dig,"));
        assertTrue(drew(calls, "Flag,"));
    }

    @Test
    void aTapUncoversAndTheScoreShowsAtOnce() {
        SweepApp app = playing(SweepAppTest::puzzle);
        tapCell(app, 8, 0);
        assertEquals(15, app.current().opened());
        ticks(app, 20);
        List<String> calls = draw(app);
        assertTrue(drew(calls, "150, 20.0, 72.0,"), "the score counts up with every cell");
        assertTrue(drew(calls, "0:01,"));
        assertEquals(108 - 15, covers(calls));
        assertTrue(drew(calls, "2, " + cx(8) + ","), "the number of the cell at (8,2)");
    }

    @Test
    void aTapAnywhereInACellCountsForThatCell() {
        SweepApp app = playing(SweepAppTest::puzzle);
        app.onTap(SweepApp.BOARD_X + 2 * SweepApp.CELL + 0.5f, SweepApp.BOARD_Y + 0.5f);
        assertTrue(app.current().open(2, 0));
        app.onTap(SweepApp.BOARD_X + 3 * SweepApp.CELL - 0.5f, SweepApp.BOARD_Y + 3 * SweepApp.CELL - 0.5f);
        assertTrue(app.current().open(2, 2));
        assertEquals(2, app.current().opened());
        app.onTap(SweepApp.BOARD_X - 2, cy(5));
        app.onTap(cx(4), SweepApp.BOARD_Y + 12 * SweepApp.CELL + 3);
        app.onTap(cx(4), SweepApp.BOARD_Y - 3);
        assertEquals(2, app.current().opened(), "taps beside the field do nothing");
    }

    @Test
    void theFlagControlMakesTapsFlagAndDigMakesThemUncoverAgain() {
        SweepApp app = playing(SweepAppTest::puzzle);
        assertFalse(app.flagging());
        tapFlagMode(app);
        assertTrue(app.flagging());
        tapCell(app, 1, 1);
        assertTrue(app.current().flagged(1, 1));
        assertEquals(0, app.current().opened());
        tapCell(app, 1, 1);
        assertFalse(app.current().flagged(1, 1), "a second tap takes the flag off");
        tapCell(app, 3, 1);
        tapFlagMode(app);
        assertTrue(app.flagging(), "Flag is a choice, not a switch: tapping it again keeps it");
        tapDigMode(app);
        assertFalse(app.flagging());
        tapCell(app, 3, 1);
        assertEquals(Status.PLAYING, app.current().status(), "a flagged cell is safe from a slip");
        tapCell(app, 2, 0);
        assertTrue(app.current().open(2, 0));
    }

    @Test
    void theChosenModeIsDrawnDifferently() {
        SweepApp app = playing(SweepAppTest::puzzle);
        List<String> dig = draw(app);
        tapFlagMode(app);
        List<String> flag = draw(app);
        assertTrue(colour(flag, SweepApp.FLAG_MODE) >= 2, "the Flag half and the field's edge take the flag colour");
        assertEquals(0, colour(dig, SweepApp.FLAG_MODE));
    }

    @Test
    void thePlayerKeepsTheirKeysEvenWhilePlaying() {
        SweepApp app = open(SweepAppTest::puzzle);
        assertEquals(KeyCapture.NONE, app.keyCapture());
        tapButton(app);
        assertEquals(KeyCapture.NONE, app.keyCapture());
        app.onGameInput(GameInput.SNEAK, true);
        assertFalse(app.flagging(), "only the Flag control flags");
        tapCell(app, 2, 0);
        assertTrue(app.current().open(2, 0));
        assertEquals(0, app.current().flags());
    }

    @Test
    void theTapThatContinuesAPausedGameIsNotATapOnTheField() {
        SweepApp app = playing(SweepAppTest::puzzle);
        tapFlagMode(app);
        app.onPause();
        assertEquals(State.PAUSED, app.state());
        app.onTap(cx(1), cy(1));
        assertEquals(State.PLAYING, app.state());
        assertTrue(app.flagging(), "the chosen mode is kept through a pause");
        assertFalse(app.current().flagged(1, 1));
        assertFalse(app.current().open(1, 1));
    }

    @Test
    void theHelpSaysHowToFlagAndHowToOpenAroundANumber() {
        List<String> calls = draw(open(SweepAppTest::puzzle));
        assertTrue(drew(calls, "Tap to dig. Switch to Flag to mark.,"));
        assertTrue(drew(calls, "Tap a number to open around its flags.,"));
        assertTrue(drew(calls, "Clear the field fast for a bonus.,"));
        assertFalse(calls.stream().anyMatch(c -> c.toLowerCase().contains("sneak")));
    }

    @Test
    void theClockShowsTheSecondsTheBonusCounts() {
        SweepApp app = playing(SweepAppTest::corner);
        ticks(app, 101);
        assertTrue(drew(draw(app), "0:06,"));
        tapCell(app, 8, 11);
        ticks(app, 5);
        List<String> calls = draw(app);
        assertTrue(drew(calls, "0:06,"), "the clock stops where the field was cleared");
        assertTrue(drew(calls, "Cleared in 6 s   +" + 5 * (600 - 6) + ","));
    }

    @Test
    void tappingAnOpenNumberWithItsFlagsOutOpensTheRestInEitherMode() {
        SweepApp app = playing(SweepAppTest::puzzle);
        tapCell(app, 2, 0);
        tapFlagMode(app);
        tapCell(app, 1, 1);
        tapCell(app, 3, 1);
        tapCell(app, 2, 0);
        assertEquals(4, app.current().opened());
        assertFalse(app.current().flagged(2, 0));
    }

    @Test
    void aNewGameStartsInDigMode() {
        SweepApp app = playing(SweepAppTest::puzzle);
        tapFlagMode(app);
        tapDigMode(app);
        tapFlagMode(app);
        tapCell(app, 0, 0);
        tapDigMode(app);
        tapCell(app, 1, 1);
        tickUntilOver(app);
        ticks(app, GameShell.OVER_GUARD_TICKS);
        tapButton(app);
        assertEquals(State.PLAYING, app.state());
        assertFalse(app.flagging());
        assertEquals(0, app.current().flags());
    }

    @Test
    void aCreeperEndsTheGameAfterTheyHaveAllBeenShown() {
        SweepApp app = playing(SweepAppTest::puzzle);
        tapCell(app, 8, 0);
        ticks(app, 200);
        tapFlagMode(app);
        tapCell(app, 0, 0);
        tapCell(app, 3, 1);
        tapDigMode(app);
        tapCell(app, 1, 1);
        assertEquals(Status.LOST, app.current().status());
        app.tick();
        assertEquals(State.PLAYING, app.state(), "the card waits for the creepers to be shown");
        tapCell(app, 0, 5);
        assertFalse(app.current().open(0, 5), "the field takes nothing more");
        tickUntilOver(app);
        assertEquals(200 + SweepGame.REVEAL_TICKS, app.current().ticks());
        List<String> calls = draw(app);
        assertTrue(drew(calls, "Creeper!,"));
        assertTrue(drew(calls, "150,"));
        assertEquals(10, colour(calls, SweepApp.CREEPER_GREEN));
        assertEquals(1, colour(calls, SweepApp.STRUCK), "the one that was uncovered is marked");
        assertEquals(1, colour(calls, SweepApp.WRONG), "and so is the flag that was wrong");
        assertEquals(150, ctx.scores().best("sweep"));
        assertEquals(List.of(new Unsent(Game.SWEEP, 150, 12, "Player")), ctx.scores().unsent("Player"));
    }

    @Test
    void aQuickLossWaitsUntilTheRunIsOneALeaderboardTakes() {
        SweepApp app = playing(SweepAppTest::puzzle);
        tapCell(app, 8, 0);
        ticks(app, 10);
        tapCell(app, 1, 1);
        for (int t = 10; t < SweepGame.MIN_RUN_TICKS; t++) {
            assertEquals(State.PLAYING, app.state(), "tick " + t);
            app.tick();
        }
        assertEquals(State.OVER, app.state());
        List<Unsent> runs = ctx.scores().unsent("Player");
        assertEquals(List.of(new Unsent(Game.SWEEP, 150, 8, "Player")), runs);
        assertTrue(ScoreRules.plausible(Game.SWEEP, runs.get(0).score(), runs.get(0).seconds()));
    }

    @Test
    void aRunLeftBeforeItsEndIsRecordedWithWhatItHad() {
        SweepApp app = playing(SweepAppTest::puzzle);
        tapCell(app, 8, 0);
        ticks(app, 200);
        app.onClose();
        assertEquals(150, ctx.scores().best("sweep"));
        assertEquals(List.of(new Unsent(Game.SWEEP, 150, 10, "Player")), ctx.scores().unsent("Player"));
    }

    @Test
    void clearingTheFieldWinsWithTheBonusAndFlagsEveryCreeper() {
        SweepApp app = playing(SweepAppTest::corner);
        ticks(app, 20 * 30);
        tapCell(app, 8, 11);
        assertEquals(Status.WON, app.current().status());
        tickUntilOver(app);
        List<String> calls = draw(app);
        assertTrue(drew(calls, "Field Cleared,"));
        int score = 1070 + 5 * (600 - 30);
        assertTrue(drew(calls, score + ","));
        assertTrue(drew(calls, "New best,"));
        assertEquals(1, colour(calls, SweepApp.WON_COVER), "the creeper left is flagged for the player");
        assertEquals(score, ctx.scores().best("sweep"));
        assertEquals(20 * 30 + SweepGame.CHEER_TICKS, app.current().ticks());
    }

    @Test
    void underACardNothingMoves() {
        SweepApp app = playing(SweepAppTest::puzzle);
        tapCell(app, 8, 0);
        app.onPause();
        RecordingCanvas a = new RecordingCanvas(), b = new RecordingCanvas();
        app.draw(a, 0.1f);
        app.draw(b, 0.9f);
        assertEquals(a.calls(), b.calls());
    }

    @Test
    void uncoveredCellsOpenOutFromTheTap() {
        SweepApp app = playing(SweepAppTest::puzzle);
        tapCell(app, 8, 0);
        RecordingCanvas at = new RecordingCanvas();
        app.draw(at, 0f);
        assertTrue(covers(at.calls()) > 108 - 15, "the far cells are still covered the moment of the tap");
        ticks(app, 12);
        assertEquals(108 - 15, covers(draw(app)));
    }

    @Test
    void theDevScriptPlaysABelievableGameToItsEnd() {
        for (long seed = 1; seed <= 40; seed++) {
            long s = seed;
            FakePhoneContext own = new FakePhoneContext(dir.resolve("dev" + seed));
            SweepApp app = new SweepApp(() -> new SweepGame(s));
            app.onOpen(own);
            tapButton(app);
            int tick = 0;
            for (; tick < 6000 && app.state() == State.PLAYING; tick++) {
                app.devDrive(tick);
                app.tick();
                if (tick == 99) {
                    assertEquals(Status.PLAYING, app.current().status(), "seed " + seed + ": lost before the picture");
                    assertTrue(app.current().opened() >= 9, "seed " + seed);
                }
            }
            assertTrue(tick > 100, "seed " + seed);
            assertEquals(State.OVER, app.state(), "seed " + seed + ": the game never ended");
            List<Unsent> runs = own.scores().unsent("Player");
            assertEquals(1, runs.size());
            assertTrue(ScoreRules.plausible(Game.SWEEP, runs.get(0).score(), runs.get(0).seconds()), runs.toString());
        }
    }

    @Test
    void theDevScriptOnlyGuessesWhenNothingIsCertain() {
        int won = 0;
        for (long seed = 1; seed <= 40; seed++) {
            long s = seed;
            SweepApp app = new SweepApp(() -> new SweepGame(s));
            app.onOpen(new FakePhoneContext(dir.resolve("solve" + seed)));
            tapButton(app);
            for (int tick = 0; tick < 6000 && app.state() == State.PLAYING; tick++) {
                app.devDrive(tick);
                app.tick();
            }
            if (app.current().status() == Status.WON) won++;
        }
        assertTrue(won >= 1, "a script that reasons wins some fields");
    }
}
