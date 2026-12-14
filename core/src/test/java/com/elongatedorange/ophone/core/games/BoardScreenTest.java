package com.elongatedorange.ophone.core.games;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.elongatedorange.ophone.core.online.Boards.GlobalBoards;
import com.elongatedorange.ophone.core.input.KeyCapture;
import com.elongatedorange.ophone.core.input.PhoneKey;
import com.elongatedorange.ophone.core.online.OnlineHarness;
import com.elongatedorange.ophone.core.testing.FakePhoneContext;
import com.elongatedorange.ophone.core.testing.RecordingCanvas;
import com.elongatedorange.ophone.core.ui.Widget;
import com.elongatedorange.ophone.protocol.C2S;
import com.elongatedorange.ophone.protocol.ContactState;
import com.elongatedorange.ophone.protocol.ErrorCode;
import com.elongatedorange.ophone.protocol.Game;
import com.elongatedorange.ophone.protocol.S2C;
import com.elongatedorange.ophone.protocol.S2C.Board;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class BoardScreenTest {
    private static final UUID BOB = UUID.fromString("00000000-0000-0000-0000-0000000000b0");
    private static final UUID CAT = UUID.fromString("00000000-0000-0000-0000-0000000000c0");
    private static final GameInfo INFO = new GameInfo(Game.FORGE, "Test Game", List.of("Help."));

    @TempDir Path dir;
    FakePhoneContext ctx;
    OnlineHarness h;
    BoardScreen screen;
    int left;

    @BeforeEach
    void setUp() {
        ctx = new FakePhoneContext(dir);
        ctx.playerName = "Me";
        h = new OnlineHarness(dir, ctx.scores());
        ctx.online = h.online;
        screen = new BoardScreen(INFO, () -> left++);
    }

    private void openOnline() {
        h.login();
        screen.open(ctx);
        screen.tick();
    }

    private List<String> draw() {
        RecordingCanvas c = new RecordingCanvas();
        screen.draw(c);
        return c.calls();
    }

    private boolean drew(String text) {
        return draw().stream().anyMatch(s -> s.startsWith("text(" + text + ","));
    }

    private List<C2S.ScoresGet> gets() {
        return h.sent(C2S.ScoresGet.class);
    }

    private C2S.ScoresGet lastGet() {
        return gets().getLast();
    }

    private static S2C.ScoreRow row(int rank, UUID who, String name, int score) {
        return new S2C.ScoreRow(rank, who, name, score);
    }

    private void answer(List<S2C.ScoreRow> rows, int myRank, int myBest) {
        C2S.ScoresGet get = lastGet();
        h.receive(new S2C.Scores(get.id(), get.game(), get.board(), rows, myRank, myBest, false));
    }

    private void tapGlobal() {
        assertTrue(screen.onTap(BoardScreen.GLOBAL_X, BoardScreen.TAB_Y));
        screen.tick();
    }

    private void tapContacts() {
        assertTrue(screen.onTap(BoardScreen.CONTACTS_X, BoardScreen.TAB_Y));
        screen.tick();
    }

    private GlobalBoards listed() {
        return h.online.boards().listed();
    }

    private void openGlobalWithRows() {
        h.login();
        h.online.boards().setListed(true);
        h.receive(new S2C.Ok(h.sent(C2S.BoardVisibility.class).getLast().id()));
        screen.open(ctx);
        screen.tick();
        tapGlobal();
        assertEquals(Board.GLOBAL, lastGet().board());
        answer(List.of(row(1, BOB, "Bob", 500), row(2, OnlineHarness.ME, "Me", 120)), 2, 120);
        draw();
    }

    private void tapRowMenu(int i) {
        Widget r = screen.row(i);
        assertNotNull(r);
        screen.onTap(BoardScreen.MENU_X, r.y + r.h / 2);
    }

    private static void tap(BoardScreen s, Widget w) {
        assertNotNull(w);
        assertTrue(s.onTap(w.x + w.w / 2, w.y + w.h / 2));
    }

    @Test
    void contactsIsTheDefaultTabAndItsBoardIsAskedFor() {
        openOnline();
        assertEquals(1, gets().size());
        assertEquals(Game.FORGE, lastGet().game());
        assertEquals(Board.CONTACTS, lastGet().board());
        List<String> calls = draw();
        assertTrue(calls.stream().anyMatch(s -> s.startsWith("text(Leaderboard,")), calls.toString());
        assertTrue(drew("Contacts"));
        assertTrue(drew("Global"));
        assertTrue(drew(BoardScreen.LOADING));
        screen.tick();
        screen.tick();
        assertEquals(1, gets().size(), "one request, not one a tick");
    }

    @Test
    void rowsShowRankNameAndScoreWithMyOwnRowHighlighted() {
        openOnline();
        answer(List.of(row(1, BOB, "Bob", 500), row(2, OnlineHarness.ME, "Me", 120)), 2, 120);
        List<String> calls = draw();
        for (String text : List.of("1", "Bob", "500", "2", "Me", "120")) {
            assertTrue(calls.stream().anyMatch(s -> s.startsWith("text(" + text + ",")), text);
        }
        Widget bob = screen.row(0), me = screen.row(1);
        assertEquals(BoardScreen.LIST_Y, bob.y);
        assertEquals(BoardScreen.LIST_Y + BoardScreen.ROW_H, me.y);
        List<String> highlights = calls.stream()
                .filter(s -> s.startsWith("fillRoundRect(") && s.endsWith(", " + BoardScreen.MINE_BG + ")")).toList();
        assertEquals(1, highlights.size(), calls.toString());
        assertTrue(highlights.getFirst().contains(", " + (me.y + BoardScreen.MINE_INSET) + ", "), highlights.toString());
        assertFalse(calls.stream().anyMatch(s -> s.startsWith("text(You: ")), "I am in the rows: no footer");
        assertFalse(drew(BoardScreen.NOT_VERIFIED), "only the global board carries the small print");
    }

    @Test
    void aFooterShowsMyPlaceWhenIAmOutsideTheRows() {
        openOnline();
        answer(List.of(row(1, BOB, "Bob", 500)), 57, 120);
        assertTrue(drew("You: #57 · 120"), draw().toString());
    }

    @Test
    void noFooterWithoutAScore() {
        openOnline();
        answer(List.of(row(1, BOB, "Bob", 500)), 0, 0);
        assertFalse(draw().stream().anyMatch(s -> s.startsWith("text(You: ")));
    }

    @Test
    void rowsOfBlockedPlayersAreNotDrawn() {
        openOnline();
        h.receive(new S2C.Blocked(List.of(new S2C.Contact(BOB, "Bob", ContactState.FRIEND))));
        answer(List.of(row(1, BOB, "Bob", 500), row(2, CAT, "Cat", 300)), 0, 0);
        assertFalse(drew("Bob"));
        assertFalse(drew("500"));
        assertTrue(drew("Cat"));
        assertEquals(BoardScreen.LIST_Y, screen.row(0).y);
        assertNull(screen.row(1));
    }

    @Test
    void aNamelessRowIsAnUnknownPlayer() {
        openOnline();
        answer(List.of(row(1, BOB, "", 500)), 0, 0);
        assertTrue(drew("Unknown player"));
    }

    @Test
    void anEmptyBoardSaysSo() {
        openOnline();
        answer(List.of(), 0, 0);
        assertTrue(drew(BoardScreen.NO_SCORES));
        assertFalse(drew(BoardScreen.LOADING));
    }

    @Test
    void aBoardThatCouldNotBeLoadedSaysSo() {
        openOnline();
        h.receive(new S2C.Error(lastGet().id(), ErrorCode.RATE_LIMITED));
        assertEquals("Couldn't load. Tap to retry.", BoardScreen.FAILED);
        assertTrue(drew(BoardScreen.FAILED));
        screen.tick();
        assertEquals(1, gets().size());
        assertTrue(screen.onTap(180, BoardScreen.LIST_Y + 20));
        assertEquals(2, gets().size(), "the tap asks again at once");
        assertTrue(drew(BoardScreen.LOADING));
        answer(List.of(row(1, BOB, "Bob", 500)), 0, 0);
        assertTrue(drew("Bob"));
    }

    @Test
    void aLongBoardScrolls() {
        openOnline();
        List<S2C.ScoreRow> rows = new ArrayList<>();
        for (int i = 1; i <= 50; i++) {
            rows.add(row(i, new UUID(7, i), "Player" + i, 1000 - i));
        }
        answer(rows, 0, 0);
        draw();
        float before = screen.row(0).y;
        assertTrue(screen.onScroll(180, 400, -100));
        draw();
        assertEquals(before - 100, screen.row(0).y);
    }

    @Test
    void theFirstOpeningOfGlobalAsksBeforeAnyRows() {
        openOnline();
        tapGlobal();
        screen.tick();
        assertTrue(draw().stream().anyMatch(s -> s.contains("Show your name")), draw().toString());
        assertEquals(BoardScreen.ASK, "Show your name on global leaderboards?");
        assertEquals(1, gets().size(), "no global rows are asked for before the answer");
        assertFalse(drew(BoardScreen.LOADING));
        assertTrue(h.sent(C2S.BoardVisibility.class).isEmpty());

        assertTrue(drew("Show my name"));
        assertTrue(drew("No"));
        assertTrue(screen.onTap(BoardScreen.ASK_YES_X, BoardScreen.ASK_YES_Y));
        assertEquals(GlobalBoards.LISTED, listed());
        assertTrue(ctx.notifications().all().isEmpty());
        assertEquals(1, h.sent(C2S.BoardVisibility.class).size());
        assertTrue(h.sent(C2S.BoardVisibility.class).getFirst().global());
        screen.tick();
        assertEquals(Board.GLOBAL, lastGet().board());
        assertFalse(draw().stream().anyMatch(s -> s.contains("Show your name")));
    }

    @Test
    void theQuestionIsWholeOnTheScreen() {
        openOnline();
        tapGlobal();
        RecordingCanvas c = new RecordingCanvas();
        screen.draw(c);
        String asked = String.join(" ", c.calls().stream()
                .filter(s -> s.startsWith("text(") && (s.contains("Show your") || s.contains("leaderboards?")))
                .map(s -> s.substring(5, s.indexOf(','))).distinct().toList());
        assertEquals(BoardScreen.ASK, asked);
    }

    @Test
    void anAnswerThatCannotBeSavedSaysSoAsSettingsDoes() throws java.io.IOException {
        openOnline();
        tapGlobal();
        java.nio.file.Files.createDirectories(
                h.accountsRoot.resolve(OnlineHarness.ME.toString()).resolve("boards.json").resolve("in-the-way"));
        assertTrue(screen.onTap(BoardScreen.ASK_YES_X, BoardScreen.ASK_YES_Y));
        assertEquals(GlobalBoards.LISTED, listed());
        assertEquals(1, ctx.notifications().all().size());
        assertEquals("Couldn't save settings", ctx.notifications().all().getFirst().title());
    }

    @Test
    void aSecondAccountOnTheSameInstallIsAskedToo() {
        openOnline();
        tapGlobal();
        assertTrue(screen.onTap(BoardScreen.ASK_YES_X, BoardScreen.ASK_YES_Y));
        h.receive(new S2C.Ok(h.sent(C2S.BoardVisibility.class).getLast().id()));

        h.username = "Second";
        ctx.playerName = "Second";
        h.tick(1);
        h.transport.open();
        h.receive(new S2C.Welcome(BOB, "Second", "tok"));
        h.tick(3);
        screen.open(ctx);
        tapGlobal();
        assertTrue(draw().stream().anyMatch(s -> s.contains("Show your name")), "the second account is asked");
        assertEquals(1, h.sent(C2S.BoardVisibility.class).size(), "and nothing was sent for it");
    }

    @Test
    void answeringNoHidesMeAndShowsTheBoardWithoutAskingAgain() {
        openOnline();
        tapGlobal();
        assertTrue(screen.onTap(BoardScreen.ASK_NO_X, BoardScreen.ASK_NO_Y));
        assertEquals(GlobalBoards.HIDDEN, listed());
        assertFalse(h.sent(C2S.BoardVisibility.class).getFirst().global());
        screen.tick();
        assertEquals(Board.GLOBAL, lastGet().board());

        screen.open(ctx);
        tapGlobal();
        assertFalse(draw().stream().anyMatch(s -> s.contains("Show your name")));
    }

    @Test
    void leavingTheQuestionUnansweredAsksAgainNextTime() {
        openOnline();
        tapGlobal();
        tapContacts();
        assertFalse(draw().stream().anyMatch(s -> s.contains("Show your name")));
        assertEquals(GlobalBoards.UNASKED, listed());
        tapGlobal();
        assertTrue(draw().stream().anyMatch(s -> s.contains("Show your name")));
    }

    @Test
    void theGlobalBoardSaysScoresAreNotVerified() {
        openGlobalWithRows();
        assertEquals("Scores are not verified", BoardScreen.NOT_VERIFIED);
        assertTrue(drew(BoardScreen.NOT_VERIFIED));
        assertTrue(drew("Bob"));
    }

    @Test
    void aGlobalRowsMenuReportsItsScore() {
        openGlobalWithRows();
        assertEquals(KeyCapture.NONE, screen.keyCapture());
        tapRowMenu(0);
        assertNotNull(screen.menuItem());
        assertTrue(drew("Report"));
        tap(screen, screen.menuItem());
        assertTrue(drew("Report Bob"), draw().toString());

        tap(screen, screen.reportField());
        assertEquals(KeyCapture.TEXT, screen.keyCapture());
        for (char ch : "too high".toCharArray()) assertTrue(screen.onChar(ch));
        assertTrue(screen.onKey(PhoneKey.BACKSPACE, true));
        tap(screen, screen.sendReportButton());

        List<C2S.ReportScore> sent = h.sent(C2S.ReportScore.class);
        assertEquals(1, sent.size());
        assertEquals(BOB, sent.getFirst().about());
        assertEquals(Game.FORGE, sent.getFirst().game());
        assertEquals(500, sent.getFirst().score());
        assertEquals("too hig", sent.getFirst().reason());
        assertEquals("Report sent.", BoardScreen.REPORT_SENT);
        assertTrue(drew(BoardScreen.REPORT_SENT));
        assertEquals(KeyCapture.NONE, screen.keyCapture());

        h.receive(new S2C.Error(sent.getFirst().id(), ErrorCode.BAD_REQUEST));
        assertTrue(drew(BoardScreen.REPORT_SENT), "the line is the same whatever the server answers");
    }

    @Test
    void enterSendsTheReport() {
        openGlobalWithRows();
        tapRowMenu(0);
        tap(screen, screen.menuItem());
        tap(screen, screen.reportField());
        screen.onChar('x');
        assertTrue(screen.onKey(PhoneKey.ENTER, true));
        assertEquals(1, h.sent(C2S.ReportScore.class).size());
    }

    @Test
    void aBlankReasonSendsNothing() {
        openGlobalWithRows();
        tapRowMenu(0);
        tap(screen, screen.menuItem());
        tap(screen, screen.sendReportButton());
        assertTrue(h.sent(C2S.ReportScore.class).isEmpty());
        assertFalse(drew(BoardScreen.REPORT_SENT));
    }

    @Test
    void myOwnRowAndContactsRowsHaveNoMenu() {
        openGlobalWithRows();
        tapRowMenu(1);
        assertNull(screen.menuItem());

        tapContacts();
        C2S.ScoresGet contacts = gets().getFirst();
        assertEquals(Board.CONTACTS, contacts.board());
        h.receive(new S2C.Scores(contacts.id(), Game.FORGE, Board.CONTACTS, List.of(row(1, BOB, "Bob", 500)), 0, 0,
                true));
        assertTrue(drew("Bob"));
        tapRowMenu(0);
        assertNull(screen.menuItem());
    }

    @Test
    void aTapElsewhereClosesTheMenu() {
        openGlobalWithRows();
        tapRowMenu(0);
        assertTrue(screen.onTap(40, 700));
        assertNull(screen.menuItem());
        assertFalse(drew("Report Bob"));
    }

    @Test
    void backUndoesOneLevelAtATime() {
        openGlobalWithRows();
        tapRowMenu(0);
        tap(screen, screen.menuItem());
        tap(screen, screen.reportField());
        assertTrue(screen.onBack(), "blurs the field");
        assertEquals(KeyCapture.NONE, screen.keyCapture());
        assertTrue(screen.onBack(), "leaves the report");
        assertTrue(drew("Bob"));
        tapRowMenu(0);
        assertTrue(screen.onBack(), "closes the menu");
        assertNull(screen.menuItem());
        assertFalse(screen.onBack(), "nothing left: the shell leaves the board");
        assertEquals(0, left);
    }

    @Test
    void theBackControlLeavesTheBoardAndInAReportTheReport() {
        openGlobalWithRows();
        tapRowMenu(0);
        tap(screen, screen.menuItem());
        assertTrue(screen.onTap(BoardScreen.BACK_X, BoardScreen.BACK_Y));
        assertEquals(0, left);
        assertTrue(drew("Bob"));
        assertTrue(screen.onTap(BoardScreen.BACK_X, BoardScreen.BACK_Y));
        assertEquals(1, left);
    }

    @Test
    void openingAgainStartsOnContactsWithNothingOpen() {
        openGlobalWithRows();
        tapRowMenu(0);
        tap(screen, screen.menuItem());
        screen.open(ctx);
        assertFalse(drew("Report Bob"));
        assertFalse(drew(BoardScreen.NOT_VERIFIED), "back on the Contacts tab");
        assertFalse(drew("Bob"));
        assertTrue(drew(BoardScreen.LOADING));
    }

    @Test
    void offlineShowsTheLineAndTheDeviceBestAndSendsNothing() {
        ctx.scores().submit("forge", 321);
        screen.open(ctx);
        screen.tick();
        assertEquals("You're offline.", BoardScreen.OFFLINE);
        assertTrue(drew(BoardScreen.OFFLINE));
        assertTrue(drew(BoardScreen.DEVICE_BEST));
        assertTrue(drew("321"));
        assertFalse(drew("Contacts"));
        assertFalse(screen.onTap(BoardScreen.GLOBAL_X, BoardScreen.TAB_Y));
        assertTrue(h.sent().isEmpty());
    }

    @Test
    void withTheGateClosedTheBoardShowsItsLineAndTheDeviceBest() {
        ctx.scores().submit("forge", 321);
        h.login();
        h.settings = h.settings.withOnlineConsent(false);
        int sentBefore = h.sent().size();
        screen.open(ctx);
        screen.tick();
        List<String> calls = draw();
        String line = String.join(" ", calls.stream().filter(s -> s.startsWith("text(") && s.contains("online features"))
                .map(s -> s.substring(5, s.indexOf(','))).toList());
        assertTrue("Turn on online features to use this.".contains(line) && !line.isEmpty(), calls.toString());
        assertFalse(drew(BoardScreen.OFFLINE));
        assertTrue(drew("321"));
        assertFalse(drew("Contacts"));
        assertEquals(sentBefore, h.sent().size());
    }

    @Test
    void aTypedReasonSurvivesAConnectionBlip() {
        openGlobalWithRows();
        tapRowMenu(0);
        tap(screen, screen.menuItem());
        tap(screen, screen.reportField());
        for (char ch : "cheat".toCharArray()) screen.onChar(ch);
        h.transport.drop();
        for (int i = 0; i < 5; i++) screen.tick();
        assertTrue(drew("Report Bob"), "the report stays open");
        assertTrue(drew(BoardScreen.OFFLINE));
        assertEquals("cheat", screen.reportField().value());
        assertTrue(screen.onChar('s'), "and can still be typed in");

        assertTrue(screen.onKey(PhoneKey.ENTER, true));
        tap(screen, screen.sendReportButton());
        assertTrue(h.sent(C2S.ReportScore.class).isEmpty(), "Send does nothing while offline");
        assertEquals("cheats", screen.reportField().value());
        assertFalse(drew(BoardScreen.REPORT_SENT));
        String send = draw().stream().filter(s -> s.startsWith("text(Send report,")).findFirst().orElseThrow();
        assertTrue(send.contains(", " + com.elongatedorange.ophone.core.ui.Theme.TEXT_DIM + ", "), send);

        h.tick(40);
        h.transport.open();
        h.receive(new S2C.Welcome(OnlineHarness.ME, "Me", "tok"));
        screen.tick();
        assertFalse(drew(BoardScreen.OFFLINE));
        tap(screen, screen.sendReportButton());
        assertEquals("cheats", h.sent(C2S.ReportScore.class).getFirst().reason());
        assertTrue(drew(BoardScreen.REPORT_SENT));
    }

    @Test
    void turningOnlineFeaturesOffClosesAnOpenReport() {
        openGlobalWithRows();
        tapRowMenu(0);
        tap(screen, screen.menuItem());
        tap(screen, screen.reportField());
        h.settings = h.settings.withOnlineConsent(false);
        screen.tick();
        assertEquals(KeyCapture.NONE, screen.keyCapture());
        assertFalse(drew("Report Bob"));
        assertFalse(screen.onBack());
    }

    @Test
    void pausingBlursTheReasonField() {
        openGlobalWithRows();
        tapRowMenu(0);
        tap(screen, screen.menuItem());
        tap(screen, screen.reportField());
        screen.onPause();
        assertEquals(KeyCapture.NONE, screen.keyCapture());
    }
}
