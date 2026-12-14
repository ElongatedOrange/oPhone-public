package com.elongatedorange.ophone.core.games;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.elongatedorange.ophone.core.call.Calls.Phase;
import com.elongatedorange.ophone.core.data.ScoreStore;
import com.elongatedorange.ophone.core.data.ScoreStore.Unsent;
import com.elongatedorange.ophone.core.games.GameShell.State;
import com.elongatedorange.ophone.core.input.GameInput;
import com.elongatedorange.ophone.core.input.KeyCapture;
import com.elongatedorange.ophone.core.input.PhoneKey;
import com.elongatedorange.ophone.core.online.OnlineHarness;
import com.elongatedorange.ophone.core.os.PhoneOS;
import com.elongatedorange.ophone.core.testing.FakePhoneContext;
import com.elongatedorange.ophone.core.testing.RecordingCanvas;
import com.elongatedorange.ophone.core.ui.Align;
import com.elongatedorange.ophone.core.ui.Canvas;
import com.elongatedorange.ophone.core.ui.FontWeight;
import com.elongatedorange.ophone.core.ui.ImageRef;
import com.elongatedorange.ophone.core.ui.Theme;
import com.elongatedorange.ophone.protocol.AppCategory;
import com.elongatedorange.ophone.protocol.C2S;
import com.elongatedorange.ophone.protocol.Game;
import com.elongatedorange.ophone.protocol.S2C;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class GameShellTest {
    private static final GameInfo INFO = new GameInfo(Game.DASH, "Test Game",
            List.of("Line one of the help.", "", "Line two of the help."));

    static final class Scripted implements SoloGame {
        final long seed;
        int ticks;
        int perTick = 1;
        int endsAfter = Integer.MAX_VALUE;
        boolean ended;

        Scripted(long seed) {
            this.seed = seed;
        }

        @Override public void tick() { ticks++; }

        @Override public boolean over() { return ended || ticks >= endsAfter; }

        @Override public int score() { return ticks * perTick; }
    }

    static class TestShell extends GameShell<Scripted> {
        final List<String> events = new ArrayList<>();
        final List<Scripted> made;
        boolean keys = true;
        int boardsOpened;
        boolean throwInAfterTick;
        int endsAfter = Integer.MAX_VALUE;

        TestShell() {
            this(new ArrayList<>(), new long[] {100});
        }

        private TestShell(List<Scripted> made, long[] next) {
            super(INFO, seed -> {
                Scripted g = new Scripted(seed);
                made.add(g);
                return g;
            }, () -> next[0]++);
            this.made = made;
        }

        Scripted current() { return game(); }

        @Override
        protected void drawGame(Canvas c, Scripted game, float partialTick, boolean playing) {
            c.text("game " + game.seed + " playing=" + playing + " partial=" + partialTick, 0, 0, 10,
                    FontWeight.REGULAR, Theme.TEXT, Align.LEFT);
        }

        @Override protected void tapGame(Scripted game, float x, float y) { events.add("tap " + x + " " + y); }

        @Override
        protected void inputGame(Scripted game, GameInput input, boolean down) {
            events.add((down ? "down " : "up ") + input);
        }

        @Override
        protected void pointerGame(Scripted game, float x, float y, boolean held) {
            events.add("pointer " + x + " " + y + " " + held);
        }

        @Override
        protected void afterTick(Scripted game) {
            if (throwInAfterTick) throw new IllegalStateException("boom");
            events.add("afterTick " + game.ticks);
        }

        @Override protected boolean wantsKeys() { return keys; }

        @Override protected void openBoard() { boardsOpened++; }

        final List<Scripted> recordedRuns = new ArrayList<>();
        boolean throwInRunRecorded;

        @Override
        protected void onRunRecorded(Scripted game) {
            recordedRuns.add(game);
            if (throwInRunRecorded) throw new IllegalStateException("boom");
        }
    }

    @TempDir Path dir;
    FakePhoneContext ctx;

    @BeforeEach
    void setUp() {
        ctx = new FakePhoneContext(dir);
        ctx.playerName = "Alice";
    }

    private TestShell open() {
        TestShell shell = new TestShell();
        shell.onOpen(ctx);
        return shell;
    }

    private TestShell playing() {
        TestShell shell = open();
        tapStart(shell);
        return shell;
    }

    private static void tapStart(GameShell<?> shell) {
        assertTrue(shell.onTap(GameShell.START_X, GameShell.START_Y));
    }

    private static void ticks(GameShell<?> shell, int n) {
        for (int i = 0; i < n; i++) shell.tick();
    }

    private static void playOut(TestShell shell, int n) {
        shell.current().endsAfter = shell.current().ticks + n;
        ticks(shell, n);
        assertEquals(State.OVER, shell.state());
    }

    private static List<String> draw(GameShell<?> shell) {
        RecordingCanvas c = new RecordingCanvas();
        shell.draw(c, 0.25f);
        return c.calls();
    }

    private static boolean drew(List<String> calls, String textPrefix) {
        return calls.stream().anyMatch(s -> s.startsWith("text(" + textPrefix));
    }

    private static int index(List<String> calls, String prefix) {
        for (int i = 0; i < calls.size(); i++) if (calls.get(i).startsWith(prefix)) return i;
        return -1;
    }

    @Test
    void identityComesFromTheGameInfo() {
        TestShell shell = new TestShell();
        assertEquals("dash", shell.id());
        assertEquals("Test Game", shell.title());
        assertEquals(new ImageRef.Builtin("app/dash"), shell.icon());
        assertEquals("Games", shell.folder());
        assertEquals(SoloGames.FOLDER, shell.folder());
        assertEquals(AppCategory.GAME, shell.category());
        assertEquals(State.MENU, shell.state());
        assertEquals(KeyCapture.NONE, shell.keyCapture());
    }

    @Test
    void theDefaultSeedsGiveADifferentGameEachTime() {
        List<Long> seeds = new ArrayList<>();
        GameShell<Scripted> shell = new GameShell<>(INFO, seed -> {
            seeds.add(seed);
            return new Scripted(seed);
        }) {
            @Override protected void drawGame(Canvas c, Scripted game, float partialTick, boolean playing) { }
        };
        shell.onOpen(ctx);
        tapStart(shell);
        assertEquals(2, seeds.size());
        assertFalse(seeds.get(0).equals(seeds.get(1)));
    }

    @Test
    void gameInfoKeepsItsOwnCopyOfTheHelp() {
        List<String> help = new ArrayList<>(List.of("One"));
        GameInfo info = new GameInfo(Game.DASH, "T", help);
        help.add("Two");
        assertEquals(List.of("One"), info.help());
        assertEquals("dash", info.id());
        assertEquals(new ImageRef.Builtin("app/dash"), info.icon());
    }

    @Test
    void menuCardShowsTitleBestHelpStartAndLeaderboardOverTheStillGame() {
        ctx.scores().submit("dash", 321);
        TestShell shell = open();
        List<String> calls = draw(shell);
        assertTrue(drew(calls, "game 100 playing=false partial=1.0,"), calls.toString());
        assertTrue(calls.stream().anyMatch(s -> s.startsWith("image(Builtin[name=app/dash]")));
        assertTrue(drew(calls, "Test Game,"));
        assertTrue(drew(calls, "Best 321,"));
        assertTrue(drew(calls, "Line one of the help.,"));
        assertTrue(drew(calls, "Line two of the help.,"));
        assertTrue(drew(calls, "Start,"));
        assertTrue(drew(calls, "Leaderboard,"));
        assertFalse(drew(calls, "Paused,"));
        assertTrue(index(calls, "text(game 100") < index(calls, "text(Test Game,"), "the card is over the game");
    }

    @Test
    void theCardStaysBelowTheStatusBarHoweverLongTheHelp() {
        List<String> lines = new ArrayList<>();
        for (int i = 0; i < 30; i++) lines.add("Help " + i);
        GameShell<Scripted> shell = new GameShell<>(new GameInfo(Game.DASH, "Long", lines), Scripted::new) {
            @Override protected void drawGame(Canvas c, Scripted game, float partialTick, boolean playing) { }
        };
        shell.onOpen(ctx);
        RecordingCanvas c = new RecordingCanvas();
        shell.draw(c, 0f);
        String card = c.calls().stream().filter(s -> s.startsWith("fillRoundRect(12.0, ")).findFirst().orElseThrow();
        float top = Float.parseFloat(card.split(", ")[1]);
        assertTrue(top >= Theme.STATUS_BAR_H, card);
        assertTrue(drew(c.calls(), "Help 0,"));
        assertFalse(drew(c.calls(), "Help 29,"));
    }

    @Test
    void startBeginsANewGameFromTheNextSeed() {
        TestShell shell = open();
        Scripted backdrop = shell.current();
        assertEquals(100, backdrop.seed);
        tapStart(shell);
        assertEquals(State.PLAYING, shell.state());
        assertNotSame(backdrop, shell.current());
        assertEquals(101, shell.current().seed);
        assertEquals(KeyCapture.GAME, shell.keyCapture());
        List<String> calls = draw(shell);
        assertTrue(drew(calls, "game 101 playing=true partial=0.25,"), calls.toString());
        assertFalse(drew(calls, "Start,"));
        assertEquals(List.of(), shell.events, "the tap on Start is not a tap in the game");
    }

    @Test
    void tapsOutsideTheMenuButtonsDoNothing() {
        TestShell shell = open();
        assertFalse(shell.onTap(180, 60));
        assertFalse(shell.onTap(5, GameShell.START_Y));
        assertEquals(State.MENU, shell.state());
    }

    @Test
    void theLeaderboardButtonCallsTheHook() {
        TestShell shell = open();
        assertTrue(shell.onTap(GameShell.BOARD_X, GameShell.BOARD_Y));
        assertEquals(1, shell.boardsOpened);
        assertEquals(State.MENU, shell.state());
    }

    static final class ExtraScreen implements GameScreen {
        final List<String> events = new ArrayList<>();
        boolean keepOnBack;

        @Override
        public void draw(Canvas c, float partialTick) {
            c.text("extra screen " + partialTick, 0, 0, 10, FontWeight.REGULAR, Theme.TEXT, Align.LEFT);
        }

        @Override
        public boolean onTap(float x, float y) {
            events.add("tap " + x + " " + y);
            return true;
        }

        @Override
        public boolean onBack() {
            events.add("back");
            return keepOnBack;
        }

        @Override public void tick() { events.add("tick"); }
    }

    static final class ExtraShell extends GameShell<Scripted> {
        ExtraScreen screen = new ExtraScreen();
        int opened;
        final List<Scripted> recorded = new ArrayList<>();

        ExtraShell() {
            super(INFO, Scripted::new, () -> 1);
        }

        Scripted current() { return game(); }

        @Override
        protected void drawGame(Canvas c, Scripted game, float partialTick, boolean playing) {
            c.text("game", 0, 0, 10, FontWeight.REGULAR, Theme.TEXT, Align.LEFT);
        }

        @Override protected String menuExtra() { return "Extras"; }

        @Override
        protected GameScreen openMenuExtra() {
            opened++;
            screen = new ExtraScreen();
            return screen;
        }

        void closeFromTheScreen() { closeMenuExtra(); }

        @Override protected void onRunRecorded(Scripted game) { recorded.add(game); }
    }

    private static void tapExtra(GameShell<?> shell) {
        assertTrue(shell.onTap(GameShell.EXTRA_X, GameShell.EXTRA_Y));
        assertEquals(State.EXTRA, shell.state());
    }

    private static float[] cardBox(List<String> calls) {
        String card = calls.stream().filter(s -> s.startsWith("fillRoundRect(12.0, ")).findFirst().orElseThrow();
        String[] p = card.substring("fillRoundRect(".length(), card.length() - 1).split(", ");
        return new float[] {Float.parseFloat(p[0]), Float.parseFloat(p[1]), Float.parseFloat(p[2]), Float.parseFloat(p[3])};
    }

    @Test
    void aMenuExtraButtonOpensItsScreenAndBackReturns() {
        ExtraShell shell = new ExtraShell();
        shell.onOpen(ctx);
        List<String> menu = draw(shell);
        assertTrue(drew(menu, "Extras,"), menu.toString());
        assertTrue(index(menu, "text(Leaderboard,") < index(menu, "text(Extras,"), "under Leaderboard");
        float top = GameShell.EXTRA_Y - 24;
        assertTrue(menu.contains("fillRoundRect(36.0, " + top + ", 288.0, 48.0, 12.0, " + 0xFF2C2C2E + ")"),
                "a quiet button the shape of Leaderboard's, under it: " + menu);
        float[] card = cardBox(menu);
        assertTrue(card[1] + card[3] >= top + 48 + 16, "the card holds the button: " + menu);
        assertTrue(card[1] + card[3] <= Theme.SCREEN_H - Theme.HOME_BAR_H, "above the home bar");

        tapExtra(shell);
        assertEquals(1, shell.opened);
        assertEquals(KeyCapture.NONE, shell.keyCapture());
        List<String> calls = draw(shell);
        assertTrue(drew(calls, "extra screen 0.25,"), calls.toString());
        assertFalse(drew(calls, "game,"), "the screen covers the game");
        assertFalse(drew(calls, "Start,"));

        int ticks = shell.current().ticks;
        ticks(shell, 3);
        assertEquals(List.of("tick", "tick", "tick"), shell.screen.events);
        assertEquals(ticks, shell.current().ticks, "the game stands still");
        assertTrue(shell.onTap(GameShell.START_X, GameShell.START_Y));
        assertEquals("tap 180.0 498.0", shell.screen.events.get(3));
        assertEquals(State.EXTRA, shell.state(), "Start is not under the screen");
        assertFalse(shell.onGameInput(GameInput.JUMP, true));
        assertFalse(shell.onScroll(10, 10, 1));
        assertFalse(shell.onKey(PhoneKey.ENTER, true));

        shell.screen.keepOnBack = true;
        assertTrue(shell.onBack());
        assertEquals(State.EXTRA, shell.state());
        shell.screen.keepOnBack = false;
        Scripted behind = shell.current();
        assertTrue(shell.onBack());
        assertEquals(State.MENU, shell.state());
        assertNotSame(behind, shell.current(), "the menu's game is made afresh, to show what the screen changed");
        shell.onClose();
        assertEquals(List.of(), shell.recorded, "the menu's new game is not a run: closing records nothing");
        shell.onOpen(ctx);
        assertTrue(drew(draw(shell), "Extras,"));
        assertFalse(shell.onBack(), "back on the card leaves the app");

        tapExtra(shell);
        assertEquals(2, shell.opened);
        behind = shell.current();
        shell.closeFromTheScreen();
        assertEquals(State.MENU, shell.state());
        assertNotSame(behind, shell.current(), "made afresh on this way back too");
        tapStart(shell);
        assertEquals(State.PLAYING, shell.state());

        shell.current().endsAfter = shell.current().ticks + 1;
        ticks(shell, 1 + GameShell.OVER_GUARD_TICKS);
        assertEquals(State.OVER, shell.state());
        assertFalse(drew(draw(shell), "Extras,"));
        assertFalse(shell.onTap(GameShell.EXTRA_X, GameShell.EXTRA_Y));
        assertEquals(State.OVER, shell.state());
        assertEquals(2, shell.opened);

        tapStart(shell);
        shell.onClose();
        shell.onOpen(ctx);
        tapExtra(shell);
        shell.onClose();
        shell.onOpen(ctx);
        assertEquals(State.MENU, shell.state());
        assertTrue(drew(draw(shell), "Start,"));
    }

    @Test
    void gamesWithoutAMenuExtraAreUnchanged() {
        BoardShell shell = boardShell();
        int dim = Theme.TEXT_DIM, accent = Theme.ACCENT, quiet = 0xFF2C2C2E;
        assertEquals(List.of(
                "text(game, 0.0, 0.0, 10.0, REGULAR, -1, LEFT)",
                "fillRect(0.0, 0.0, 360.0, 780.0, -1291845632)",
                "fillRoundRect(12.0, 236.0, 336.0, 368.0, 28.0, -233038818)",
                "image(Builtin[name=app/dash], 150.0, 260.0, 60.0, 60.0, 12.0)",
                "text(Test Game, 180.0, 332.0, 28.0, SEMIBOLD, -1, CENTER)",
                "text(Best 0, 180.0, 368.0, 16.0, REGULAR, " + dim + ", CENTER)",
                "text(Line one of the help., 180.0, 405.0, 14.0, REGULAR, -1, CENTER)",
                "text(Line two of the help., 180.0, 435.0, 14.0, REGULAR, -1, CENTER)",
                "fillRoundRect(36.0, 474.0, 288.0, 48.0, 12.0, " + accent + ")",
                "text(Start, 180.0, 489.5, 17.0, SEMIBOLD, -1, CENTER)",
                "fillRoundRect(36.0, 532.0, 288.0, 48.0, 12.0, " + quiet + ")",
                "text(Leaderboard, 180.0, 547.5, 17.0, SEMIBOLD, " + accent + ", CENTER)"), draw(shell));
        assertFalse(shell.onTap(GameShell.EXTRA_X, GameShell.EXTRA_Y), "no button where an extra would be");
        assertEquals(State.MENU, shell.state());

        tapStart(shell);
        shell.current().endsAfter = 3;
        ticks(shell, 20);
        assertEquals(State.OVER, shell.state());
        assertEquals(List.of(
                "text(game, 0.0, 0.0, 10.0, REGULAR, -1, LEFT)",
                "fillRect(0.0, 0.0, 360.0, 780.0, -1291845632)",
                "fillRoundRect(12.0, 284.0, 336.0, 320.0, 28.0, -233038818)",
                "text(Game Over, 180.0, 312.0, 26.0, SEMIBOLD, -1, CENTER)",
                "text(New best, 180.0, 356.0, 14.0, SEMIBOLD, " + Theme.OK + ", CENTER)",
                "text(3, 180.0, 374.0, 52.0, SEMIBOLD, -1, CENTER)",
                "text(Best 3, 180.0, 432.0, 16.0, REGULAR, " + dim + ", CENTER)",
                "fillRoundRect(36.0, 474.0, 288.0, 48.0, 12.0, " + accent + ")",
                "text(Play Again, 180.0, 489.5, 17.0, SEMIBOLD, -1, CENTER)",
                "fillRoundRect(36.0, 532.0, 288.0, 48.0, 12.0, " + quiet + ")",
                "text(Leaderboard, 180.0, 547.5, 17.0, SEMIBOLD, " + accent + ", CENTER)"), draw(shell));
    }

    private BoardShell boardShell() {
        BoardShell shell = new BoardShell();
        shell.onOpen(ctx);
        return shell;
    }

    static final class BoardShell extends GameShell<Scripted> {
        BoardShell() {
            super(INFO, Scripted::new, () -> 1);
        }

        Scripted current() { return game(); }

        @Override
        protected void drawGame(Canvas c, Scripted game, float partialTick, boolean playing) {
            c.text("game", 0, 0, 10, FontWeight.REGULAR, Theme.TEXT, Align.LEFT);
        }
    }

    private static void tapBoard(GameShell<?> shell) {
        assertTrue(shell.onTap(GameShell.BOARD_X, GameShell.BOARD_Y));
        assertEquals(State.BOARD, shell.state());
    }

    @Test
    void leaderboardOpensTheBoardFromTheMenuAndBackReturnsToIt() {
        BoardShell shell = boardShell();
        tapBoard(shell);
        List<String> calls = draw(shell);
        assertTrue(drew(calls, "Leaderboard,"), calls.toString());
        assertFalse(drew(calls, "Start,"));
        assertFalse(drew(calls, "game,"), "the board covers the game");
        assertEquals(KeyCapture.NONE, shell.keyCapture());

        assertTrue(shell.onBack());
        assertEquals(State.MENU, shell.state());
        assertTrue(drew(draw(shell), "Start,"));
        assertFalse(shell.onBack());
        tapStart(shell);
        assertEquals(State.PLAYING, shell.state());
    }

    @Test
    void theBoardsOwnBackControlReturnsToTheCard() {
        BoardShell shell = boardShell();
        tapBoard(shell);
        assertTrue(shell.onTap(BoardScreen.BACK_X, BoardScreen.BACK_Y));
        assertEquals(State.MENU, shell.state());
    }

    @Test
    void fromTheGameOverCardTheBoardReturnsToItAndPlayAgainWorksAtOnce() {
        BoardShell shell = boardShell();
        tapStart(shell);
        shell.current().endsAfter = 5;
        ticks(shell, 5 + GameShell.OVER_GUARD_TICKS);
        assertEquals(State.OVER, shell.state());
        tapBoard(shell);
        assertTrue(shell.onBack());
        assertEquals(State.OVER, shell.state());
        assertTrue(drew(draw(shell), "Play Again,"));
        tapStart(shell);
        assertEquals(State.PLAYING, shell.state());
    }

    @Test
    void theGameStandsStillAndTakesNoInputBehindTheBoard() {
        BoardShell shell = boardShell();
        tapBoard(shell);
        Scripted game = shell.current();
        ticks(shell, 10);
        assertEquals(0, game.ticks);
        assertFalse(shell.onGameInput(GameInput.LEFT, true));
        shell.onPointer(10, 10, true);
        shell.onPause();
        shell.onResume();
        assertEquals(State.BOARD, shell.state());
        assertTrue(ctx.scores().unsent("Alice").isEmpty());
    }

    @Test
    void closingOnTheBoardOpensOnTheMenuNextTime() {
        BoardShell shell = boardShell();
        tapBoard(shell);
        shell.onClose();
        shell.onOpen(ctx);
        assertEquals(State.MENU, shell.state());
        assertTrue(drew(draw(shell), "Start,"));
    }

    @Test
    void theBoardAsksForThisGamesContactsBoardAndShowsItsRows() {
        OnlineHarness h = new OnlineHarness(dir.resolve("online"), ctx.scores());
        ctx.online = h.online;
        h.username = "Alice";
        h.login();
        BoardShell shell = boardShell();
        tapBoard(shell);
        ticks(shell, 3);
        List<C2S.ScoresGet> gets = h.sent(C2S.ScoresGet.class);
        assertEquals(1, gets.size());
        assertEquals(Game.DASH, gets.getFirst().game());
        assertEquals(S2C.Board.CONTACTS, gets.getFirst().board());
        h.receive(new S2C.Scores(gets.getFirst().id(), Game.DASH, S2C.Board.CONTACTS,
                List.of(new S2C.ScoreRow(1, OnlineHarness.ME, "Alice", 77)), 1, 77, false));
        assertTrue(drew(draw(shell), "77,"));
        assertTrue(shell.onScroll(180, 400, -10), "the list takes the scroll");
    }

    @Test
    void scrollAndKeysReachTheGameOnlyWhilePlayingAndTheBoardOnlyOnTheBoard() {
        List<String> got = new ArrayList<>();
        GameShell<Scripted> shell = new GameShell<>(INFO, Scripted::new, () -> 1) {
            @Override protected void drawGame(Canvas c, Scripted game, float partialTick, boolean playing) { }

            @Override
            protected boolean scrollGame(Scripted game, float x, float y, float amount) {
                got.add("scroll " + amount);
                return true;
            }

            @Override
            protected boolean keyGame(Scripted game, PhoneKey key, boolean down) {
                got.add("key " + key + " " + down);
                return true;
            }
        };
        shell.onOpen(ctx);
        assertFalse(shell.onScroll(180, 400, -10), "menu");
        assertFalse(shell.onKey(PhoneKey.ENTER, true));
        assertFalse(shell.onChar('a'));
        tapBoard(shell);
        assertFalse(shell.onScroll(180, 400, -10), "the board (offline) takes none, and the game gets none");
        assertFalse(shell.onKey(PhoneKey.ENTER, true));
        assertTrue(shell.onBack());
        assertTrue(got.isEmpty(), got.toString());

        tapStart(shell);
        assertTrue(shell.onScroll(180, 400, -10));
        assertTrue(shell.onKey(PhoneKey.ENTER, true));
        assertFalse(shell.onChar('a'), "a playing game never captures text");
        assertEquals(List.of("scroll -10.0", "key ENTER true"), got);
        shell.onPause();
        assertFalse(shell.onScroll(180, 400, -10), "paused");
        assertFalse(shell.onKey(PhoneKey.ENTER, false));
        assertEquals(2, got.size());
    }

    @Test
    void typingAReportReasonCapturesTextThroughTheShell() {
        OnlineHarness h = new OnlineHarness(dir.resolve("online"), ctx.scores());
        ctx.online = h.online;
        h.username = "Alice";
        h.login();
        h.online.boards().setListed(false);
        h.receive(new S2C.Ok(h.sent(C2S.BoardVisibility.class).getLast().id()));
        BoardShell shell = boardShell();
        tapBoard(shell);
        assertTrue(shell.onTap(BoardScreen.GLOBAL_X, BoardScreen.TAB_Y));
        ticks(shell, 1);
        C2S.ScoresGet get = h.sent(C2S.ScoresGet.class).getLast();
        UUID bob = UUID.fromString("00000000-0000-0000-0000-0000000000b0");
        h.receive(new S2C.Scores(get.id(), Game.DASH, S2C.Board.GLOBAL,
                List.of(new S2C.ScoreRow(1, bob, "Bob", 500)), 0, 0, false));
        draw(shell);
        assertTrue(shell.onTap(BoardScreen.MENU_X, BoardScreen.LIST_Y + BoardScreen.ROW_H / 2));
        assertTrue(shell.onTap(BoardScreen.MENU_X - 40, BoardScreen.LIST_Y + BoardScreen.ROW_H + 20));
        assertTrue(drew(draw(shell), "Report Bob,"));
        assertTrue(shell.onTap(180, BoardScreen.REPORT_FIELD_Y + 10));
        assertEquals(KeyCapture.TEXT, shell.keyCapture());
        assertTrue(shell.onChar('a'));
        assertTrue(shell.onKey(PhoneKey.ENTER, true));
        assertEquals("a", h.sent(C2S.ReportScore.class).getFirst().reason());
        assertEquals(KeyCapture.NONE, shell.keyCapture());
        assertTrue(shell.onBack());
        assertEquals(State.BOARD, shell.state(), "back left the report, not the board");
    }

    @Test
    void theGameTicksOncePerShellTickWhilePlayingAndNeverOtherwise() {
        TestShell shell = open();
        ticks(shell, 5);
        assertEquals(0, shell.current().ticks, "not on the menu");
        tapStart(shell);
        ticks(shell, 3);
        assertEquals(3, shell.current().ticks);
        assertEquals(List.of("afterTick 1", "afterTick 2", "afterTick 3"), shell.events);
        shell.onPause();
        shell.onResume();
        ticks(shell, 5);
        assertEquals(3, shell.current().ticks, "not while paused");
        shell.onTap(180, 400);
        ticks(shell, 2);
        assertEquals(5, shell.current().ticks);
        Scripted run = shell.current();
        playOut(shell, 1);
        ticks(shell, 20);
        assertEquals(6, run.ticks, "not once it is over");
        assertEquals(6, shell.events.stream().filter(e -> e.startsWith("afterTick")).count());
    }

    @Test
    void aGameEndedByATapGoesToTheCardOnTheNextTickWithoutBeingTickedAgain() {
        TestShell shell = playing();
        ticks(shell, 4);
        shell.current().ended = true;
        shell.tick();
        assertEquals(State.OVER, shell.state());
        assertEquals(4, shell.current().ticks);
        assertEquals(4, ctx.scores().best("dash"));
    }

    @Test
    void pauseShowsThePauseCardAndStaysPausedUntilATap() {
        TestShell shell = playing();
        ticks(shell, 2);
        shell.onPause();
        assertEquals(State.PAUSED, shell.state());
        assertEquals(KeyCapture.NONE, shell.keyCapture());
        shell.onResume();
        assertEquals(State.PAUSED, shell.state(), "coming back to the phone does not resume the game by itself");
        List<String> calls = draw(shell);
        assertTrue(drew(calls, "game 101 playing=false partial=1.0,"), calls.toString());
        assertTrue(drew(calls, "Paused,"));
        assertTrue(drew(calls, "Tap to continue,"));
        shell.events.clear();
        assertTrue(shell.onTap(60, 400));
        assertEquals(State.PLAYING, shell.state());
        assertEquals(List.of(), shell.events, "the tap that continues is not a tap in the game");
        assertEquals(KeyCapture.GAME, shell.keyCapture());
        assertTrue(shell.onTap(60, 400));
        assertEquals(List.of("tap 60.0 400.0"), shell.events);
    }

    @Test
    void pauseOffAPlayingGameDoesNothing() {
        TestShell shell = open();
        shell.onPause();
        shell.onResume();
        assertEquals(State.MENU, shell.state());
        tapStart(shell);
        playOut(shell, 3);
        shell.onPause();
        shell.onResume();
        assertEquals(State.OVER, shell.state());
    }

    @Test
    void quittingTheGameRecordsAPausedRunAndOneKeptUnderACall() {
        TestShell shell = new TestShell();
        PhoneOS os = new PhoneOS(ctx, List.of(shell, new CallStub()));
        os.tap(180, 400);
        os.openApp("dash");
        os.tap(GameShell.START_X, GameShell.START_Y);
        for (int i = 0; i < 26; i++) os.tick(true);
        os.lock();
        assertEquals(State.PAUSED, shell.state());
        assertEquals(List.of(), ctx.scores().unsent("Alice"));
        os.shutdown();
        assertEquals(List.of(new Unsent(Game.DASH, 26, 2, "Alice")), ctx.scores().unsent("Alice"));
        os.shutdown();
        assertEquals(1, ctx.scores().unsent("Alice").size(), "once");
    }

    @Test
    void quittingTheGameDuringACallRecordsTheRunKeptUnderIt() {
        TestShell shell = new TestShell();
        Phase[] phase = {Phase.IDLE};
        PhoneOS os = new PhoneOS(ctx, List.of(shell, new CallStub()));
        os.setCallPhase(() -> phase[0]);
        os.tap(180, 400);
        os.openApp("dash");
        os.tap(GameShell.START_X, GameShell.START_Y);
        for (int i = 0; i < 26; i++) os.tick(true);
        phase[0] = Phase.ACTIVE;
        os.presentCall();
        assertEquals("ocall", os.foregroundAppId());
        os.shutdown();
        assertEquals(List.of(new Unsent(Game.DASH, 26, 2, "Alice")), ctx.scores().unsent("Alice"));
    }

    @Test
    void aGameThatNamesItsControlsIsGivenNoOthers() {
        TestShell shell = new TestShell() {
            @Override public java.util.Set<GameInput> gameInputs() { return java.util.EnumSet.of(GameInput.JUMP); }
        };
        PhoneOS os = new PhoneOS(ctx, List.of(shell));
        os.tap(180, 400);
        os.openApp("dash");
        assertEquals(java.util.Set.of(GameInput.JUMP), os.gameInputs());
        os.tap(GameShell.START_X, GameShell.START_Y);
        assertEquals(KeyCapture.GAME, os.keyCapture());
        assertTrue(os.gameInput(GameInput.JUMP, true));
        assertFalse(os.gameInput(GameInput.LEFT, true));
        assertFalse(shell.onGameInput(GameInput.FORWARD, true), "nor when handed one directly");
        assertEquals(List.of("down JUMP"), shell.events.stream().filter(e -> e.startsWith("down")).toList());
        assertEquals(GameInput.ALL, new TestShell().gameInputs(), "a game that says nothing takes them all");
    }

    @Test
    void loweringOrLockingPausesThroughTheOs() {
        TestShell shell = new TestShell();
        PhoneOS os = new PhoneOS(ctx, List.of(shell));
        os.tap(180, 400);
        os.openApp("dash");
        os.tap(GameShell.START_X, GameShell.START_Y);
        os.tick(true);
        assertEquals(KeyCapture.GAME, os.keyCapture());

        os.pauseForeground();
        assertEquals(State.PAUSED, shell.state());
        os.tick(true);
        os.resumeForeground();
        os.tick(true);
        assertEquals(State.PAUSED, shell.state());
        assertEquals(1, shell.current().ticks);
        assertEquals(KeyCapture.NONE, os.keyCapture());
        os.tap(180, 400);
        assertEquals(State.PLAYING, shell.state());

        os.lock();
        assertEquals(State.PAUSED, shell.state());
        os.tap(180, 400);
        assertEquals(State.PAUSED, shell.state(), "the unlocking tap does not continue the game");
        os.tap(180, 400);
        assertEquals(State.PLAYING, shell.state());
        os.tick(true);
        assertEquals(2, shell.current().ticks);
    }

    private static final class CallStub implements com.elongatedorange.ophone.core.os.App {
        @Override public String id() { return PhoneOS.CALL_APP_ID; }

        @Override public String title() { return "Call"; }

        @Override public ImageRef icon() { return new ImageRef.Builtin("app/ocall"); }

        @Override public void draw(Canvas c, float partialTick) { }
    }

    @Test
    void anIncomingCallPausesTheRunAndTheSameRunContinuesAfterIt() {
        TestShell shell = new TestShell();
        Phase[] phase = {Phase.IDLE};
        PhoneOS os = new PhoneOS(ctx, List.of(shell, new CallStub()));
        os.setCallPhase(() -> phase[0]);
        os.tap(180, 400);
        os.openApp("dash");
        os.tap(GameShell.START_X, GameShell.START_Y);
        for (int i = 0; i < 25; i++) os.tick(true);
        os.gameInput(GameInput.LEFT, true);
        Scripted run = shell.current();

        phase[0] = Phase.INCOMING;
        os.presentCall();
        assertEquals("ocall", os.foregroundAppId());
        assertEquals(State.PAUSED, shell.state());
        assertEquals("up LEFT", shell.events.get(shell.events.size() - 1), "held keys are let go");
        assertEquals(0, ctx.scores().best("dash"), "the call did not end and record the run");
        phase[0] = Phase.ACTIVE;
        for (int i = 0; i < 40; i++) os.tick(true);
        os.tap(180, 400);
        assertEquals(25, run.ticks, "nothing reaches the game while the call is in front");

        phase[0] = Phase.IDLE;
        os.tick(true);
        assertEquals("dash", os.foregroundAppId());
        assertSame(run, shell.current());
        assertEquals(State.PAUSED, shell.state(), "back on its pause card, not a fresh menu");
        assertTrue(drew(draw(shell), "Tap to continue,"));
        os.tick(true);
        assertEquals(25, run.ticks);
        os.tap(180, 400);
        assertEquals(State.PLAYING, shell.state());
        os.tick(true);
        assertEquals(26, run.ticks);
        assertEquals(0, ctx.scores().best("dash"));
        assertTrue(os.back());
        assertTrue(os.back());
        assertEquals(List.of(new Unsent(Game.DASH, 26, 2, "Alice")), ctx.scores().unsent("Alice"), "recorded once");
    }

    @Test
    void aCallOverALockedPausedRunLeavesItPausedBehindTheLockScreen() {
        TestShell shell = new TestShell();
        Phase[] phase = {Phase.IDLE};
        PhoneOS os = new PhoneOS(ctx, List.of(shell, new CallStub()));
        os.setCallPhase(() -> phase[0]);
        os.tap(180, 400);
        os.openApp("dash");
        os.tap(GameShell.START_X, GameShell.START_Y);
        os.tick(true);
        os.lock();
        phase[0] = Phase.INCOMING;
        os.presentCall();
        phase[0] = Phase.IDLE;
        os.tick(true);
        assertTrue(os.locked());
        assertEquals("dash", os.foregroundAppId());
        assertEquals(State.PAUSED, shell.state());
        assertEquals(0, ctx.scores().best("dash"));
    }

    @Test
    void leavingTheCallForHomeClosesAndRecordsTheSuspendedRun() {
        TestShell shell = new TestShell();
        Phase[] phase = {Phase.ACTIVE};
        PhoneOS os = new PhoneOS(ctx, List.of(shell, new CallStub()));
        os.setCallPhase(() -> phase[0]);
        os.tap(180, 400);
        os.openApp("dash");
        os.tap(GameShell.START_X, GameShell.START_Y);
        for (int i = 0; i < 5; i++) os.tick(true);
        os.presentCall();
        os.back();
        assertEquals(State.MENU, shell.state());
        assertEquals(5, ctx.scores().best("dash"));
    }

    @Test
    void aRunThatEndsWithTheRulesThrowingIsNotRecorded() {
        TestShell shell = new TestShell();
        List<String> failures = new ArrayList<>();
        PhoneOS os = new PhoneOS(ctx, List.of(shell));
        os.setFailureReporter((what, e) -> failures.add(what));
        os.tap(180, 400);
        os.openApp("dash");
        os.tap(GameShell.START_X, GameShell.START_Y);
        for (int i = 0; i < 30; i++) os.tick(true);
        shell.throwInAfterTick = true;
        os.tick(true);
        assertEquals("", os.foregroundAppId(), "the OS closed it");
        assertEquals(List.of("Test Game: tick"), failures);
        assertEquals(0, ctx.scores().best("dash"), "a broken run is not a score");
        assertEquals(List.of(), ctx.scores().unsent("Alice"));
        assertEquals(State.MENU, shell.state());

        shell.throwInAfterTick = false;
        os.openApp("dash");
        os.tap(GameShell.START_X, GameShell.START_Y);
        for (int i = 0; i < 4; i++) os.tick(true);
        os.back();
        os.back();
        assertEquals(4, ctx.scores().best("dash"), "the next run counts as usual");
    }

    @Test
    void aRunThatEndsWithTheDrawingThrowingIsNotRecorded() {
        TestShell shell = new TestShell() {
            @Override
            protected void drawGame(Canvas c, Scripted game, float partialTick, boolean playing) {
                if (playing && game.ticks >= 3) throw new IllegalStateException("boom");
            }
        };
        PhoneOS os = new PhoneOS(ctx, List.of(shell));
        os.tap(180, 400);
        os.openApp("dash");
        os.tap(GameShell.START_X, GameShell.START_Y);
        for (int i = 0; i < 3; i++) os.tick(true);
        os.draw(new RecordingCanvas(), 0f);
        assertEquals("", os.foregroundAppId());
        assertEquals(0, ctx.scores().best("dash"));
        assertEquals(List.of(), ctx.scores().unsent("Alice"));
    }

    @Test
    void aRunThatEndsWithAnInputHookThrowingIsNotRecorded() {
        TestShell shell = new TestShell() {
            @Override protected void tapGame(Scripted game, float x, float y) { throw new IllegalStateException("boom"); }
        };
        PhoneOS os = new PhoneOS(ctx, List.of(shell));
        os.tap(180, 400);
        os.openApp("dash");
        os.tap(GameShell.START_X, GameShell.START_Y);
        for (int i = 0; i < 3; i++) os.tick(true);
        os.tap(180, 300);
        assertEquals("", os.foregroundAppId());
        assertEquals(0, ctx.scores().best("dash"));
    }

    @Test
    void backPausesAPlayingGameAndLeavesFromAnywhereElse() {
        TestShell shell = open();
        assertFalse(shell.onBack(), "menu");
        tapStart(shell);
        assertTrue(shell.onBack());
        assertEquals(State.PAUSED, shell.state());
        assertFalse(shell.onBack(), "paused");
        shell.onTap(180, 400);
        playOut(shell, 2);
        assertFalse(shell.onBack(), "game over");
    }

    @Test
    void firstBackPausesSecondBackLeavesAndRecordsTheRun() {
        TestShell shell = new TestShell();
        PhoneOS os = new PhoneOS(ctx, List.of(shell));
        os.tap(180, 400);
        os.openApp("dash");
        os.tap(GameShell.START_X, GameShell.START_Y);
        for (int i = 0; i < 30; i++) os.tick(true);
        assertTrue(os.back());
        assertEquals("dash", os.foregroundAppId());
        assertEquals(0, ctx.scores().best("dash"), "pausing records nothing");
        assertTrue(os.back());
        assertEquals("", os.foregroundAppId());
        assertEquals(30, ctx.scores().best("dash"));
        assertEquals(List.of(new Unsent(Game.DASH, 30, 2, "Alice")), ctx.scores().unsent("Alice"));
    }

    @Test
    void keysAreCapturedOnlyWhilePlayingAndOnlyIfTheGameWantsThem() {
        TestShell shell = open();
        assertEquals(KeyCapture.NONE, shell.keyCapture());
        assertFalse(shell.onGameInput(GameInput.LEFT, true), "not on the menu");
        tapStart(shell);
        assertEquals(KeyCapture.GAME, shell.keyCapture());
        shell.keys = false;
        assertEquals(KeyCapture.NONE, shell.keyCapture());
        shell.keys = true;
        shell.onPause();
        assertEquals(KeyCapture.NONE, shell.keyCapture());
        assertFalse(shell.onGameInput(GameInput.LEFT, true), "not while paused");
        shell.onTap(180, 400);
        playOut(shell, 1);
        assertEquals(KeyCapture.NONE, shell.keyCapture());
        assertFalse(shell.onGameInput(GameInput.LEFT, true), "not when over");
        assertEquals(List.of(), shell.events.stream().filter(e -> e.contains("LEFT")).toList());
    }

    @Test
    void aHeldKeyArrivesOnceAndItsReleaseOnce() {
        TestShell shell = playing();
        assertTrue(shell.onGameInput(GameInput.LEFT, true));
        assertTrue(shell.onGameInput(GameInput.LEFT, true));
        assertTrue(shell.onGameInput(GameInput.LEFT, true));
        assertTrue(shell.onGameInput(GameInput.JUMP, true));
        assertTrue(shell.onGameInput(GameInput.LEFT, false));
        assertTrue(shell.onGameInput(GameInput.LEFT, false));
        assertTrue(shell.onGameInput(GameInput.LEFT, true));
        assertEquals(List.of("down LEFT", "down JUMP", "up LEFT", "down LEFT"), shell.events);
    }

    @Test
    void pauseReleasesEveryHeldKey() {
        TestShell shell = playing();
        shell.onGameInput(GameInput.LEFT, true);
        shell.onGameInput(GameInput.SNEAK, true);
        shell.onPause();
        assertEquals(List.of("down LEFT", "down SNEAK", "up LEFT", "up SNEAK"), shell.events);
        shell.onTap(180, 400);
        shell.events.clear();
        shell.onGameInput(GameInput.LEFT, false);
        shell.onGameInput(GameInput.LEFT, true);
        assertEquals(List.of("down LEFT"), shell.events);
    }

    @Test
    void aNewRunStartsWithNoKeysHeld() {
        TestShell shell = playing();
        shell.onGameInput(GameInput.RIGHT, true);
        playOut(shell, 1);
        ticks(shell, GameShell.OVER_GUARD_TICKS);
        tapStart(shell);
        shell.events.clear();
        shell.onGameInput(GameInput.RIGHT, true);
        assertEquals(List.of("down RIGHT"), shell.events);
    }

    @Test
    void thePointerReachesTheGameOnlyWhilePlaying() {
        TestShell shell = open();
        shell.onPointer(10, 20, false);
        tapStart(shell);
        shell.onPointer(11, 21, false);
        shell.onPointer(12, 22, true);
        shell.onPause();
        shell.onPointer(13, 23, false);
        assertEquals(List.of("pointer 11.0 21.0 false", "pointer 12.0 22.0 true", "pointer 12.0 22.0 false"),
                shell.events, "the pause lets go of a held pointer where it was");
    }

    @Test
    void thePressThatStartedOrContinuedIsNotAHeldPointerInTheGame() {
        TestShell shell = playing();
        shell.onPointer(180, 500, true);
        shell.tick();
        shell.onPointer(181, 500, true);
        shell.onPointer(182, 500, false);
        shell.onPointer(183, 500, true);
        assertEquals(List.of("pointer 180.0 500.0 false", "afterTick 1", "pointer 181.0 500.0 false",
                "pointer 182.0 500.0 false", "pointer 183.0 500.0 true"), shell.events);

        shell.onPause();
        shell.events.clear();
        shell.onTap(60, 400);
        shell.onPointer(60, 400, true);
        shell.onPointer(60, 400, false);
        shell.onPointer(60, 401, true);
        assertEquals(List.of("pointer 60.0 400.0 false", "pointer 60.0 400.0 false", "pointer 60.0 401.0 true"),
                shell.events);
    }

    @Test
    void aFinishedRunIsRecordedOnceWithItsPlayTimeRoundedUp() {
        TestShell shell = playing();
        shell.current().perTick = 3;
        ticks(shell, 10);
        shell.onPause();
        ticks(shell, 100);
        shell.onTap(180, 400);
        playOut(shell, 11);
        assertEquals(63, ctx.scores().best("dash"));
        assertEquals(List.of(new Unsent(Game.DASH, 63, 2, "Alice")), ctx.scores().unsent("Alice"), "21 ticks: 2 s");
    }

    @Test
    void playTimeOfExactlyWholeSecondsIsNotRoundedFurther() {
        TestShell shell = playing();
        playOut(shell, 40);
        assertEquals(List.of(new Unsent(Game.DASH, 40, 2, "Alice")), ctx.scores().unsent("Alice"));
    }

    @Test
    void gameOverCardShowsScoreBestPlayAgainAndLeaderboard() {
        ctx.scores().submit("dash", 900);
        TestShell shell = playing();
        playOut(shell, 7);
        List<String> calls = draw(shell);
        assertTrue(drew(calls, "game 101 playing=false partial=1.0,"), calls.toString());
        assertTrue(drew(calls, "Game Over,"));
        assertTrue(drew(calls, "Score,"));
        assertTrue(drew(calls, "7,"));
        assertTrue(drew(calls, "Best 900,"));
        assertTrue(drew(calls, "Play Again,"));
        assertTrue(drew(calls, "Leaderboard,"));
        assertFalse(drew(calls, "New best,"));
    }

    @Test
    void aNewBestIsCalledOut() {
        ctx.scores().submit("dash", 3);
        TestShell shell = playing();
        playOut(shell, 7);
        List<String> calls = draw(shell);
        assertTrue(drew(calls, "New best,"));
        assertTrue(drew(calls, "Best 7,"));
        shell.onClose();
        shell.onOpen(ctx);
        assertTrue(drew(draw(shell), "Best 7,"), "and the menu shows it next time");
    }

    @Test
    void theCardIgnoresTapsForAMomentThenPlayAgainStartsANewRun() {
        TestShell shell = playing();
        Scripted first = shell.current();
        playOut(shell, 5);
        assertFalse(shell.onTap(GameShell.START_X, GameShell.START_Y), "a tap meant for the game");
        assertFalse(shell.onTap(GameShell.BOARD_X, GameShell.BOARD_Y));
        assertEquals(0, shell.boardsOpened);
        ticks(shell, GameShell.OVER_GUARD_TICKS - 1);
        assertFalse(shell.onTap(GameShell.START_X, GameShell.START_Y));
        shell.tick();
        assertFalse(shell.onTap(180, 100), "outside the buttons");
        assertTrue(shell.onTap(GameShell.BOARD_X, GameShell.BOARD_Y));
        assertEquals(1, shell.boardsOpened);
        assertEquals(State.OVER, shell.state());
        tapStart(shell);
        assertEquals(State.PLAYING, shell.state());
        assertNotSame(first, shell.current());
        assertEquals(102, shell.current().seed);
        assertEquals(0, shell.current().ticks);
        assertFalse(drew(draw(shell), "Game Over,"));
    }

    @Test
    void aRunIsNeverRecordedTwice() {
        SwappableScores scores = new SwappableScores(dir);
        TestShell shell = new TestShell();
        shell.onOpen(scores);
        tapStart(shell);
        playOut(shell, 5);
        assertEquals(5, scores.store.best("dash"));
        scores.store = new ScoreStore(dir.resolve("second"));
        ticks(shell, 30);
        assertFalse(shell.onBack());
        shell.onClose();
        assertEquals(0, scores.store.best("dash"), "the finished run was recorded again on leaving");

        shell.onOpen(scores);
        tapStart(shell);
        ticks(shell, 8);
        shell.onPause();
        shell.onClose();
        assertEquals(8, scores.store.best("dash"));
        scores.store = new ScoreStore(dir.resolve("third"));
        shell.onClose();
        assertEquals(0, scores.store.best("dash"), "closing twice recorded twice");
    }

    @Test
    void closingWhilePlayingOrPausedRecordsTheRunAndClosingOnTheMenuDoesNot() {
        TestShell shell = open();
        shell.onClose();
        assertEquals(0, ctx.scores().best("dash"));

        shell.onOpen(ctx);
        tapStart(shell);
        ticks(shell, 12);
        shell.onClose();
        assertEquals(12, ctx.scores().best("dash"));
        assertEquals(State.MENU, shell.state());

        shell.onOpen(ctx);
        tapStart(shell);
        ticks(shell, 50);
        shell.onPause();
        shell.onClose();
        assertEquals(50, ctx.scores().best("dash"));
        assertEquals(List.of(new Unsent(Game.DASH, 50, 3, "Alice")), ctx.scores().unsent("Alice"));
    }

    @Test
    void aScoreOfZeroIsNotRecorded() {
        TestShell shell = playing();
        shell.current().perTick = 0;
        playOut(shell, 30);
        assertEquals(0, ctx.scores().best("dash"));
        assertEquals(List.of(), ctx.scores().unsent("Alice"));
        assertFalse(java.nio.file.Files.exists(dir.resolve("scores.json")));
        assertTrue(drew(draw(shell), "Best 0,"));
        assertFalse(drew(draw(shell), "New best,"));
    }

    @Test
    void theRunIsQueuedUnderThePlayerNameInUseWhenItEnded() {
        TestShell shell = playing();
        ctx.playerName = "Bob";
        playOut(shell, 20);
        assertEquals(List.of(), ctx.scores().unsent("Alice"));
        assertEquals(List.of(new Unsent(Game.DASH, 20, 1, "Bob")), ctx.scores().unsent("Bob"));
    }

    @Test
    void aScoreStoreThatThrowsNeverBlocksPlay() {
        FakePhoneContext failing = new FakePhoneContext(dir) {
            @Override public ScoreStore scores() { throw new IllegalStateException("disk gone"); }

            @Override public String playerName() { throw new IllegalStateException("no session"); }
        };
        TestShell shell = new TestShell();
        shell.onOpen(failing);
        assertTrue(drew(draw(shell), "Best 0,"));
        tapStart(shell);
        playOut(shell, 6);
        List<String> calls = draw(shell);
        assertTrue(drew(calls, "Game Over,"));
        assertTrue(drew(calls, "Best 6,"), "the card falls back to this run's score");
        ticks(shell, GameShell.OVER_GUARD_TICKS);
        tapStart(shell);
        assertEquals(State.PLAYING, shell.state());
        shell.tick();
        shell.onClose();
        assertEquals(State.MENU, shell.state());
    }

    @Test
    void aNamelessSessionStillCountsForTheDevice() {
        FakePhoneContext nameless = new FakePhoneContext(dir) {
            @Override public String playerName() { throw new IllegalStateException("no session"); }
        };
        TestShell shell = new TestShell();
        shell.onOpen(nameless);
        tapStart(shell);
        playOut(shell, 6);
        assertEquals(6, nameless.scores().best("dash"));
    }

    @Test
    void reopeningShowsTheMenuWithAFreshGame() {
        TestShell shell = playing();
        Scripted run = shell.current();
        ticks(shell, 3);
        shell.onGameInput(GameInput.LEFT, true);
        shell.onClose();
        shell.onOpen(ctx);
        assertEquals(State.MENU, shell.state());
        assertNotSame(run, shell.current());
        assertEquals(KeyCapture.NONE, shell.keyCapture());
        assertTrue(drew(draw(shell), "Start,"));
        assertTrue(drew(draw(shell), "Best 3,"));
        tapStart(shell);
        shell.events.clear();
        shell.onGameInput(GameInput.LEFT, true);
        assertEquals(List.of("down LEFT"), shell.events);
    }

    @Test
    void theSubclassSeesItsPlayTimeAndBest() {
        ctx.scores().submit("dash", 44);
        TestShell shell = playing();
        assertEquals(0, shell.playTicks());
        assertEquals(44, shell.best());
        ticks(shell, 7);
        shell.onPause();
        ticks(shell, 7);
        assertEquals(7, shell.playTicks());
        assertSame(shell.made.get(1), shell.current());
    }

    @Test
    void aGameMayNameItsOwnEnding() {
        TestShell shell = new TestShell() {
            @Override protected String overTitle(Scripted game) { return "Field cleared"; }
        };
        shell.onOpen(ctx);
        tapStart(shell);
        playOut(shell, 2);
        assertTrue(drew(draw(shell), "Field cleared,"));
        assertFalse(drew(draw(shell), "Game Over,"));
    }

    private static final class HoldingShell extends TestShell {
        boolean hold;

        @Override protected boolean holding(Scripted game) { return hold; }
    }

    private HoldingShell openHolding() {
        HoldingShell shell = new HoldingShell();
        shell.onOpen(ctx);
        tapStart(shell);
        return shell;
    }

    @Test
    void aHeldGameIsNotTickedButAfterTickRuns() {
        HoldingShell shell = openHolding();
        shell.hold = true;
        ticks(shell, 5);
        assertEquals(0, shell.current().ticks, "the game is not ticked");
        assertEquals(List.of("afterTick 0", "afterTick 0", "afterTick 0", "afterTick 0", "afterTick 0"), shell.events);
        assertEquals(5, shell.playTicks());
        shell.hold = false;
        shell.tick();
        assertEquals(1, shell.current().ticks);
        assertEquals(6, shell.playTicks());
    }

    @Test
    void aHeldEndingWaitsBeforeTheOverCard() {
        HoldingShell shell = openHolding();
        ticks(shell, 4);
        shell.current().ended = true;
        shell.hold = true;
        shell.events.clear();
        ticks(shell, 3);
        assertEquals(State.PLAYING, shell.state());
        assertEquals(4, shell.current().ticks, "no game tick while held");
        assertEquals(4, shell.playTicks(), "not counted once the game is over");
        assertEquals(List.of("afterTick 4", "afterTick 4", "afterTick 4"), shell.events);
        assertTrue(ctx.scores().unsent("Alice").isEmpty(), "not recorded yet");
        shell.hold = false;
        shell.tick();
        assertEquals(State.OVER, shell.state());
        assertEquals(List.of(new Unsent(Game.DASH, 4, 1, "Alice")), ctx.scores().unsent("Alice"));
        assertEquals(4, shell.current().ticks, "the over game is not ticked again");
    }

    @Test
    void closingDuringAHeldEndingRecordsOnce() {
        for (boolean over : new boolean[] {true, false}) {
            freshContext();
            HoldingShell shell = openHolding();
            ticks(shell, 4);
            shell.current().ended = over;
            shell.hold = true;
            ticks(shell, 2);
            shell.onClose();
            shell.onClose();
            assertEquals(List.of(new Unsent(Game.DASH, 4, 1, "Alice")), ctx.scores().unsent("Alice"),
                    "once, over=" + over);
        }
    }

    private void freshContext() {
        ctx = new FakePhoneContext(dir.resolve("run" + System.nanoTime()));
        ctx.playerName = "Alice";
    }

    @Test
    void pausingStopsAHold() {
        HoldingShell shell = openHolding();
        shell.hold = true;
        ticks(shell, 2);
        shell.onPause();
        shell.events.clear();
        ticks(shell, 5);
        assertEquals(List.of(), shell.events, "no afterTick while paused");
        assertEquals(2, shell.playTicks());
    }

    private static float aim(com.elongatedorange.ophone.core.games.glide.GlideGame g) {
        for (var s : g.visible()) {
            if (s.x() + com.elongatedorange.ophone.core.games.glide.GlideGame.SPIRE_W / 2 + 13 >= g.distance()) return s.gapCentre() + 20;
        }
        return com.elongatedorange.ophone.core.games.glide.GlideGame.START_Y;
    }

    @Test
    void otherGamesAreUnchanged() {
        int[] drove = new int[1];
        GameShell<com.elongatedorange.ophone.core.games.glide.GlideGame> shell = new GameShell<>(
                new GameInfo(Game.GLIDE, "Glide", List.of("x")), com.elongatedorange.ophone.core.games.glide.GlideGame::new, () -> 7L) {
            @Override protected void drawGame(Canvas c, com.elongatedorange.ophone.core.games.glide.GlideGame game, float p, boolean playing) {}

            @Override protected void afterTick(com.elongatedorange.ophone.core.games.glide.GlideGame game) { drove[0]++; }

            @Override
            protected void inputGame(com.elongatedorange.ophone.core.games.glide.GlideGame game, GameInput input, boolean down) {
                if (down) game.kick();
            }
        };
        shell.onOpen(ctx);
        tapStart(shell);
        int n = 0;
        while (shell.state() == State.PLAYING && n < 10_000) {
            if (shell.game().y() > aim(shell.game())) {
                shell.onGameInput(GameInput.JUMP, true);
                shell.onGameInput(GameInput.JUMP, false);
            }
            shell.tick();
            n++;
        }
        assertEquals(1355, n);
        assertEquals(1355, drove[0]);
        assertEquals(1355, shell.playTicks());
        assertEquals(List.of(new Unsent(Game.GLIDE, 67, 68, "Alice")), ctx.scores().unsent("Alice"));
        assertEquals(State.OVER, shell.state());
    }

    @Test
    void onRunRecordedIsCalledOncePerRecordedRun() {
        TestShell shell = open();
        shell.onClose();
        assertEquals(List.of(), shell.recordedRuns, "the menu's game is not a run");

        shell.onOpen(ctx);
        tapStart(shell);
        Scripted ended = shell.current();
        playOut(shell, 5);
        assertEquals(List.of(ended), shell.recordedRuns, "a run that ends, as it is recorded");
        ticks(shell, 30);
        shell.onClose();
        assertEquals(List.of(ended), shell.recordedRuns, "not again on closing");

        shell.onOpen(ctx);
        tapStart(shell);
        Scripted closed = shell.current();
        ticks(shell, 7);
        shell.onClose();
        shell.onClose();
        assertEquals(List.of(ended, closed), shell.recordedRuns, "closed mid-run, once");

        shell.onOpen(ctx);
        tapStart(shell);
        Scripted paused = shell.current();
        ticks(shell, 3);
        shell.onPause();
        shell.onClose();
        assertEquals(List.of(ended, closed, paused), shell.recordedRuns, "closed while paused, once");

        int scores = ctx.scores().unsent("Alice").size();
        shell.onOpen(ctx);
        tapStart(shell);
        Scripted zero = shell.current();
        zero.perTick = 0;
        playOut(shell, 4);
        assertEquals(scores, ctx.scores().unsent("Alice").size(), "a score of 0 is not a score");
        assertEquals(List.of(ended, closed, paused, zero), shell.recordedRuns, "a score of 0 is still a run");
    }

    @Test
    void onRunRecordedIsCalledWhenTheScoreStoreThrows() {
        FakePhoneContext failing = new FakePhoneContext(dir) {
            @Override public ScoreStore scores() { throw new IllegalStateException("disk gone"); }
        };
        TestShell shell = new TestShell();
        shell.onOpen(failing);
        tapStart(shell);
        Scripted ended = shell.current();
        playOut(shell, 6);
        ticks(shell, GameShell.OVER_GUARD_TICKS);
        tapStart(shell);
        Scripted closed = shell.current();
        ticks(shell, 2);
        shell.onClose();
        assertEquals(List.of(ended, closed), shell.recordedRuns);
    }

    @Test
    void onRunRecordedIsNotCalledForASpoiltRun() {
        TestShell shell = new TestShell();
        PhoneOS os = new PhoneOS(ctx, List.of(shell));
        os.setFailureReporter((what, e) -> { });
        os.tap(180, 400);
        os.openApp("dash");
        os.tap(GameShell.START_X, GameShell.START_Y);
        for (int i = 0; i < 5; i++) os.tick(true);
        shell.throwInAfterTick = true;
        os.tick(true);
        assertEquals("", os.foregroundAppId(), "the OS closed it");
        assertEquals(List.of(), shell.recordedRuns);
    }

    @Test
    void aThrowingOnRunRecordedIsTheGamesFailureAndTheRunStaysRecorded() {
        TestShell shell = new TestShell();
        List<String> failures = new ArrayList<>();
        PhoneOS os = new PhoneOS(ctx, List.of(shell));
        os.setFailureReporter((what, e) -> failures.add(what));
        os.tap(180, 400);
        os.openApp("dash");
        os.tap(GameShell.START_X, GameShell.START_Y);
        shell.throwInRunRecorded = true;
        shell.current().endsAfter = 5;
        for (int i = 0; i < 5; i++) os.tick(true);
        assertEquals(List.of("Test Game: tick"), failures, "reported like any hook that throws");
        assertEquals("", os.foregroundAppId(), "the OS closed it");
        assertEquals(1, shell.recordedRuns.size(), "once: closing did not record it again");
        assertEquals(5, ctx.scores().best("dash"), "the score was recorded first");
        assertEquals(State.MENU, shell.state());

        os.openApp("dash");
        os.tap(GameShell.START_X, GameShell.START_Y);
        for (int i = 0; i < 8; i++) os.tick(true);
        os.back();
        os.back();
        assertEquals(2, shell.recordedRuns.size(), "closing mid-run while it throws: once");
        assertEquals(State.MENU, shell.state(), "the shell is left on its menu");
        assertEquals(List.of("Test Game: tick", "Test Game: onClose"), failures);
        assertEquals(8, ctx.scores().best("dash"), "the score was recorded first");
    }

    private static final class SwappableScores extends FakePhoneContext {
        ScoreStore store;

        SwappableScores(Path dir) {
            super(dir);
            store = new ScoreStore(dir.resolve("first"));
        }

        @Override public ScoreStore scores() { return store; }
    }
}
