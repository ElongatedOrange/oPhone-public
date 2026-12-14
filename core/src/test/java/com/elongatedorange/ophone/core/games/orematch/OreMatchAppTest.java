package com.elongatedorange.ophone.core.games.orematch;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.elongatedorange.ophone.core.data.ScoreStore;
import com.elongatedorange.ophone.core.data.ScoreStore.Unsent;
import com.elongatedorange.ophone.core.games.GameShell;
import com.elongatedorange.ophone.core.games.GameShell.State;
import com.elongatedorange.ophone.core.games.SoloGames;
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

class OreMatchAppTest {
    private static final int MOVE_TICKS =
            OreMatchGame.SWAP_TICKS + OreMatchGame.CLEAR_TICKS + OreMatchGame.FALL_TICKS;

    @TempDir Path dir;
    FakePhoneContext ctx;

    @BeforeEach
    void setUp() {
        ctx = new FakePhoneContext(dir);
    }

    private static float cx(int col) { return OreMatchApp.BOARD_X + col * OreMatchApp.CELL + OreMatchApp.CELL / 2; }

    private static float cy(int row) { return OreMatchApp.BOARD_Y + row * OreMatchApp.CELL + OreMatchApp.CELL / 2; }

    private static int[] legalSwap(OreMatchGame game) {
        for (int c = 0; c < OreMatchGame.COLUMNS; c++) {
            for (int r = 0; r < OreMatchGame.ROWS; r++) {
                for (int[] d : new int[][] {{1, 0}, {0, 1}}) {
                    int c2 = c + d[0], r2 = r + d[1];
                    if (c2 >= OreMatchGame.COLUMNS || r2 >= OreMatchGame.ROWS) continue;
                    OreMatchGame probe = new OreMatchGame(OreMatchGameTest.copy(game), 0, 30, List.of());
                    if (probe.swap(c, r, c2, r2)) return new int[] {c, r, c2, r2};
                }
            }
        }
        throw new AssertionError("no legal move");
    }

    private OreMatchApp open(Supplier<OreMatchGame> games) {
        OreMatchApp app = new OreMatchApp(games);
        app.onOpen(ctx);
        assertEquals(State.MENU, app.state());
        return app;
    }

    private static void tapButton(OreMatchApp app) {
        assertTrue(app.onTap(GameShell.START_X, GameShell.START_Y));
    }

    private OreMatchApp playing(Supplier<OreMatchGame> games) {
        OreMatchApp app = open(games);
        tapButton(app);
        assertEquals(State.PLAYING, app.state());
        return app;
    }

    private static void tapSwap(OreMatchApp app, int[] s) {
        app.onTap(cx(s[0]), cy(s[1]));
        app.onTap(cx(s[2]), cy(s[3]));
    }

    private static void finishAnimation(OreMatchApp app) {
        for (int i = 0; i < 300; i++) app.tick();
    }

    private static List<String> draw(OreMatchApp app) {
        RecordingCanvas c = new RecordingCanvas();
        app.draw(c, 0f);
        return c.calls();
    }

    private static boolean drew(List<String> calls, String textPrefix) {
        return calls.stream().anyMatch(s -> s.startsWith("text(" + textPrefix));
    }

    private static long tiles(List<String> calls) {
        return calls.stream().filter(s -> s.startsWith("image(Builtin[name=games/orematch/")).count();
    }

    private static boolean selectionDrawn(List<String> calls) {
        return calls.stream().anyMatch(s -> s.startsWith("fillRoundRect(") && s.contains(", 48.0, 48.0, 10.0,"));
    }

    private static OreMatchGame lastMoveGame() {
        Ore[][] g = OreMatchGameTest.pattern();
        g[0][0] = Ore.IRON;
        g[1][0] = Ore.IRON;
        g[2][0] = Ore.DIAMOND;
        g[2][1] = Ore.IRON;
        g[0][1] = Ore.GOLD;
        return new OreMatchGame(g, 1, 1, List.of(Ore.GOLD, Ore.COAL, Ore.REDSTONE), true);
    }

    @Test
    void identity() {
        OreMatchApp app = new OreMatchApp();
        assertEquals("orematch", app.id());
        assertEquals("Ore Match", app.title());
        assertEquals(new ImageRef.Builtin("app/orematch"), app.icon());
        assertEquals(SoloGames.FOLDER, app.folder());
        assertEquals(AppCategory.GAME, app.category());
        assertEquals(OreMatchApp.ID, Game.OREMATCH.id(), "bests are kept under the id the game always had");
    }

    @Test
    void isOneOfTheSoloGamesAndRunsInTheShell() {
        assertTrue(SoloGames.all().stream().anyMatch(a -> a instanceof OreMatchApp && a instanceof GameShell<?>));
    }

    @Test
    void thePlayerKeepsTheirKeysEvenWhilePlaying() {
        OreMatchApp app = open(() -> new OreMatchGame(3));
        assertEquals(KeyCapture.NONE, app.keyCapture());
        tapButton(app);
        assertEquals(KeyCapture.NONE, app.keyCapture());
        app.onGameInput(GameInput.LEFT, true);
        app.onGameInput(GameInput.JUMP, true);
        assertEquals(30, app.current().movesLeft());
    }

    @Test
    void opensOnTheMenuCardOverABoardThatTakesNoTaps() {
        ctx.scores().submit("orematch", 640);
        OreMatchApp app = open(() -> new OreMatchGame(3));
        List<String> calls = draw(app);
        assertTrue(drew(calls, "Best 640,"));
        assertTrue(drew(calls, "Tap an ore, then the one beside it.,"));
        assertTrue(drew(calls, "Start,"));
        assertTrue(drew(calls, "Leaderboard,"));
        assertEquals(56, tiles(calls), "the board is behind the card");
        tapSwap(app, legalSwap(app.current()));
        assertEquals(30, app.current().movesLeft());
        assertFalse(selectionDrawn(draw(app)));
    }

    @Test
    void everyHelpLineFitsTheMenuCard() {
        OreMatchApp app = open(() -> new OreMatchGame(3));
        long helpLines = draw(app).stream().filter(s -> s.startsWith("text(") && s.contains(", 14.0, REGULAR")).count();
        assertEquals(4 + 2, helpLines, "the four lines of help, none shrunk (and the board's Score and Moves labels)");
    }

    @Test
    void theLeaderboardOpensFromTheMenu() {
        OreMatchApp app = open(() -> new OreMatchGame(3));
        assertTrue(app.onTap(GameShell.BOARD_X, GameShell.BOARD_Y));
        assertEquals(State.BOARD, app.state());
        assertTrue(app.onBack());
        assertEquals(State.MENU, app.state());
    }

    @Test
    void drawsScoreMovesAndOneTilePerCell() {
        OreMatchApp app = playing(() -> new OreMatchGame(3));
        List<String> calls = draw(app);
        assertTrue(drew(calls, "Score"));
        assertTrue(drew(calls, "Moves"));
        assertTrue(drew(calls, "30,"));
        assertEquals(56, tiles(calls));
    }

    @Test
    void tapOreThenNeighbourSwapsAndScores() {
        OreMatchApp app = playing(() -> new OreMatchGame(3));
        int[] s = legalSwap(app.current());
        app.onTap(cx(s[0]), cy(s[1]));
        assertTrue(selectionDrawn(draw(app)));
        app.onTap(cx(s[2]), cy(s[3]));
        assertFalse(selectionDrawn(draw(app)));
        assertEquals(29, app.current().movesLeft());
        assertTrue(app.current().score() >= 30);
    }

    @Test
    void illegalNeighbourSwapAndFarTapCostNoMove() {
        OreMatchApp app = playing(() -> new OreMatchGame(OreMatchGameTest.pattern(), 1, 30, List.of(), true));
        tapSwap(app, new int[] {0, 0, 1, 0});
        assertFalse(selectionDrawn(draw(app)), "an illegal swap lets go of the ore");
        app.onTap(cx(0), cy(0));
        app.onTap(cx(3), cy(3));
        assertTrue(selectionDrawn(draw(app)), "a tap far away picks that ore instead");
        app.onTap(cx(3), cy(3));
        assertFalse(selectionDrawn(draw(app)), "a second tap on the ore lets go of it");
        app.onTap(5, 5);
        assertFalse(selectionDrawn(draw(app)), "a tap off the board picks nothing");
        assertEquals(30, app.current().movesLeft());
        assertFalse(app.current().settling());
    }

    @Test
    void tapsAreIgnoredWhileAnimatingAndWorkAfter() {
        OreMatchApp app = playing(() -> new OreMatchGame(3));
        tapSwap(app, legalSwap(app.current()));
        assertEquals(29, app.current().movesLeft());
        tapSwap(app, legalSwap(app.current()));
        assertEquals(29, app.current().movesLeft());
        assertFalse(selectionDrawn(draw(app)), "no ore is picked up during the replay");
        while (app.current().settling()) app.tick();
        tapSwap(app, legalSwap(app.current()));
        assertEquals(28, app.current().movesLeft());
    }

    @Test
    void theReplayEndsOnTheTickTheSwapHasSettled() {
        OreMatchApp app = playing(() -> new OreMatchGame(3));
        for (int move = 0; move < 10; move++) {
            tapSwap(app, legalSwap(app.current()));
            int score = app.current().score();
            assertFalse(drew(draw(app), score + ","), "the points are shown as the clearings play, not before");
            while (app.current().settling()) app.tick();
            List<String> rest = draw(app);
            assertTrue(drew(rest, score + ","));
            assertEquals(56, tiles(rest));
            RecordingCanvas later = new RecordingCanvas();
            app.draw(later, 0.7f);
            assertEquals(rest, later.calls(), "the board is at rest");
        }
    }

    @Test
    void clearedOresShrinkWhileTheClearPhasePlays() {
        OreMatchApp app = playing(OreMatchAppTest::lastMoveGame);
        tapSwap(app, new int[] {2, 0, 2, 1});
        for (int i = 0; i < 8; i++) app.tick();
        RecordingCanvas c = new RecordingCanvas();
        app.draw(c, 0.5f);
        List<String> calls = c.calls();
        String full = "image(Builtin[name=games/orematch/iron], 14.0, 234.0, 44.0, 44.0, 8.0)";
        assertFalse(calls.contains(full), "cleared ore still drawn at full size");
        assertTrue(calls.stream().anyMatch(s -> s.startsWith("image(Builtin[name=games/orematch/iron], 25.0, 245.0, 22.0")),
                "cleared ore should be drawn at half size");
    }

    @Test
    void animationEndsShowingTheFinalBoard() {
        OreMatchApp app = playing(() -> new OreMatchGame(3));
        tapSwap(app, legalSwap(app.current()));
        finishAnimation(app);
        List<String> after = draw(app);
        assertEquals(56, tiles(after));
        assertTrue(drew(after, app.current().score() + ","));
    }

    @Test
    void aPauseHoldsTheReplayStillAndATapContinuesIt() {
        OreMatchApp app = playing(OreMatchAppTest::lastMoveGame);
        tapSwap(app, new int[] {2, 0, 2, 1});
        for (int i = 0; i < 8; i++) app.tick();
        app.onPause();
        assertEquals(State.PAUSED, app.state());
        int left = app.current().settleTicks();
        RecordingCanvas before = new RecordingCanvas();
        app.draw(before, 0.2f);
        assertTrue(drew(before.calls(), "Paused,"));
        app.onResume();
        for (int i = 0; i < 100; i++) app.tick();
        assertEquals(left, app.current().settleTicks(), "a paused game does not settle");
        RecordingCanvas after = new RecordingCanvas();
        app.draw(after, 0.8f);
        assertEquals(before.calls(), after.calls(), "nothing moves while paused");
        assertEquals(State.PAUSED, app.state());

        assertTrue(app.onTap(cx(4), cy(4)));
        assertEquals(State.PLAYING, app.state());
        for (int i = 0; i < left - 1; i++) app.tick();
        assertEquals(State.PLAYING, app.state());
        app.tick();
        assertEquals(State.OVER, app.state(), "the replay took exactly as long as it had left");
    }

    @Test
    void theContinuingTapPicksNoOre() {
        OreMatchApp app = playing(() -> new OreMatchGame(3));
        app.onPause();
        app.onTap(cx(2), cy(2));
        assertEquals(State.PLAYING, app.state());
        assertFalse(selectionDrawn(draw(app)));
    }

    @Test
    void firstBackPausesSecondBackLeavesAndRecordsTheGame() {
        OreMatchApp app = new OreMatchApp(() -> new OreMatchGame(3));
        PhoneOS os = new PhoneOS(ctx, List.of(app));
        os.tap(180, 400);
        os.openApp("orematch");
        os.tap(GameShell.START_X, GameShell.START_Y);
        int[] s = legalSwap(app.current());
        os.tap(cx(s[0]), cy(s[1]));
        os.tap(cx(s[2]), cy(s[3]));
        int score = app.current().score();
        assertTrue(score >= 30);
        for (int i = 0; i < 400; i++) os.tick(true);
        assertTrue(os.back());
        assertEquals(State.PAUSED, app.state());
        assertEquals("orematch", os.foregroundAppId());
        assertEquals(0, ctx.scores().best("orematch"), "pausing does not record");
        assertTrue(os.back());
        assertEquals("", os.foregroundAppId());
        assertEquals(score, ctx.scores().best("orematch"));
        assertEquals(List.of(new Unsent(Game.OREMATCH, score, 20, "Player")), ctx.scores().unsent("Player"));
    }

    @Test
    void gameOverCardWaitsForTheLastMoveSavesBestAndPlayAgainResets() {
        AtomicInteger made = new AtomicInteger();
        OreMatchApp app = open(() -> made.getAndIncrement() < 2 ? lastMoveGame() : new OreMatchGame(9));
        ctx.scores().submit("orematch", 10);
        tapButton(app);
        for (int i = 0; i < 300; i++) app.tick();
        OreMatchGame first = app.current();
        tapSwap(app, new int[] {2, 0, 2, 1});
        assertEquals(0, first.movesLeft());
        assertEquals(30, first.score());
        for (int i = 0; i < MOVE_TICKS - 1; i++) app.tick();
        assertEquals(State.PLAYING, app.state(), "the last move is still playing out");
        assertEquals(10, ctx.scores().best("orematch"));
        assertFalse(drew(draw(app), "Out of Moves,"));
        app.tick();
        assertEquals(State.OVER, app.state());
        assertEquals(30, ctx.scores().best("orematch"));
        assertEquals(List.of(new Unsent(Game.OREMATCH, 30, 17, "Player")), ctx.scores().unsent("Player"));
        List<String> calls = draw(app);
        assertTrue(drew(calls, "Out of Moves,"));
        assertTrue(drew(calls, "New best,"));
        assertTrue(drew(calls, "30,"));
        assertTrue(drew(calls, "Best 30,"));
        assertTrue(drew(calls, "Play Again,"));
        assertTrue(drew(calls, "Leaderboard,"));
        assertEquals(56, tiles(calls), "the finished board is behind the card");
        for (int i = 0; i < GameShell.OVER_GUARD_TICKS; i++) app.tick();
        assertFalse(app.onTap(cx(0), cy(0)));
        assertEquals(30, first.score());
        tapButton(app);
        assertNotSame(first, app.current());
        assertEquals(State.PLAYING, app.state());
        assertEquals(30, app.current().movesLeft());
        assertEquals(0, app.current().score());
        List<String> fresh = draw(app);
        assertFalse(drew(fresh, "Out of Moves,"));
        assertTrue(drew(fresh, "0,"), "the new game shows its own score");
        assertEquals(30, new ScoreStore(dir).best("orematch"));
    }

    @Test
    void bestScoreKeepsAHigherEarlierBest() {
        ctx.scores().submit("orematch", 500);
        OreMatchApp app = playing(OreMatchAppTest::lastMoveGame);
        tapSwap(app, new int[] {2, 0, 2, 1});
        finishAnimation(app);
        List<String> calls = draw(app);
        assertTrue(drew(calls, "30,"));
        assertTrue(drew(calls, "Best 500,"));
        assertFalse(drew(calls, "New best,"));
    }

    @Test
    void failedSaveDoesNotThrowOrBlockPlay() {
        FakePhoneContext failing = new FakePhoneContext(dir) {
            @Override public ScoreStore scores() { throw new IllegalStateException("disk gone"); }
        };
        AtomicInteger made = new AtomicInteger();
        OreMatchApp app = new OreMatchApp(() -> made.getAndIncrement() < 2 ? lastMoveGame() : new OreMatchGame(9));
        app.onOpen(failing);
        tapButton(app);
        tapSwap(app, new int[] {2, 0, 2, 1});
        finishAnimation(app);
        assertTrue(drew(draw(app), "Out of Moves,"));
        tapButton(app);
        assertEquals(30, app.current().movesLeft());
    }

    @Test
    void theDevScriptPlaysAWholeGameThatTheScoreRulesAccept() {
        for (long seed = 1; seed <= 25; seed++) {
            long s = seed;
            FakePhoneContext own = new FakePhoneContext(dir.resolve("script" + seed));
            OreMatchApp app = new OreMatchApp(() -> new OreMatchGame(s));
            app.onOpen(own);
            tapButton(app);
            int tick = 0;
            for (; tick < 6000 && app.state() == State.PLAYING; tick++) {
                app.devDrive(tick);
                app.tick();
            }
            assertEquals(State.OVER, app.state(), "seed " + seed);
            assertEquals(0, app.current().movesLeft());
            assertTrue(tick >= OreMatchGame.START_MOVES * MOVE_TICKS, "seed " + seed + ": over in " + tick + " ticks");
            List<Unsent> runs = own.scores().unsent("Player");
            assertEquals(1, runs.size());
            Unsent run = runs.get(0);
            assertEquals(app.current().score(), run.score());
            assertEquals((tick + 19) / 20, run.seconds(), "the ticks of every replay count as play");
            assertTrue(ScoreRules.plausible(run.game(), run.score(), run.seconds()), "seed " + seed + ": " + run);
        }
    }
}
