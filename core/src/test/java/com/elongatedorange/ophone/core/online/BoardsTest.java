package com.elongatedorange.ophone.core.online;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.elongatedorange.ophone.core.online.Boards.GlobalBoards;
import com.elongatedorange.ophone.core.online.Boards.Load;
import com.elongatedorange.ophone.core.online.Boards.View;
import com.elongatedorange.ophone.protocol.C2S;
import com.elongatedorange.ophone.protocol.ErrorCode;
import com.elongatedorange.ophone.protocol.Game;
import com.elongatedorange.ophone.protocol.Limits;
import com.elongatedorange.ophone.protocol.S2C;
import com.elongatedorange.ophone.protocol.S2C.Board;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class BoardsTest {
    private static final UUID BOB = UUID.fromString("00000000-0000-0000-0000-0000000000b0");

    @TempDir Path dir;
    OnlineHarness h;
    Boards boards;

    @BeforeEach
    void setUp() {
        h = new OnlineHarness(dir);
        boards = h.online.boards();
    }

    private List<C2S.ScoreSubmit> submits() {
        return h.sent(C2S.ScoreSubmit.class);
    }

    private List<C2S.ScoresGet> gets() {
        return h.sent(C2S.ScoresGet.class);
    }

    private List<C2S.BoardVisibility> visibilities() {
        return h.sent(C2S.BoardVisibility.class);
    }

    private static S2C.ScoreRow row(int rank, UUID who, String name, int score) {
        return new S2C.ScoreRow(rank, who, name, score);
    }

    private void answer(C2S.ScoresGet get, List<S2C.ScoreRow> rows, int myRank, int myBest, boolean listed) {
        h.receive(new S2C.Scores(get.id(), get.game(), get.board(), rows, myRank, myBest, listed));
    }

    private void reconnect(UUID account) {
        int connects = h.transport.connects;
        h.tick(2 * OnlineClient.TICKS_PER_SECOND);
        assertEquals(connects + 1, h.transport.connects);
        h.transport.open();
        h.receive(new S2C.Welcome(account, h.username, "tok"));
        assertEquals(OnlineStatus.ONLINE, h.online.status());
    }

    @Test
    void aWaitingRunIsSubmittedOnceOnlineAndForgottenOnOk() {
        h.scores.record(Game.FORGE, 120, 45, "Me");
        h.tick(3);
        assertTrue(submits().isEmpty(), "nothing before the login");
        h.login();
        h.tick(1);
        assertEquals(1, submits().size());
        C2S.ScoreSubmit s = submits().getFirst();
        assertEquals(Game.FORGE, s.game());
        assertEquals(120, s.score());
        assertEquals(45, s.seconds());
        h.tick(5);
        assertEquals(1, submits().size(), "not sent again while its answer is awaited");
        h.receive(new S2C.Ok(s.id()));
        assertTrue(h.scores.unsent("Me").isEmpty());
        h.tick(5);
        assertEquals(1, submits().size());
    }

    @Test
    void runsAreSubmittedOneAtATime() {
        h.scores.record(Game.FORGE, 120, 45, "Me");
        h.scores.record(Game.DASH, 300, 60, "Me");
        h.login();
        h.tick(3);
        assertEquals(1, submits().size());
        h.receive(new S2C.Ok(submits().getFirst().id()));
        h.tick(1);
        assertEquals(2, submits().size());
        assertEquals(Game.DASH, submits().get(1).game());
        h.receive(new S2C.Ok(submits().get(1).id()));
        h.tick(3);
        assertEquals(2, submits().size());
        assertTrue(h.scores.unsent("Me").isEmpty());
    }

    @Test
    void anImplausibleRunIsNeverQueued() {
        h.scores.record(Game.FORGE, 999_999, 1, "Me");
        h.login();
        h.tick(5);
        assertTrue(h.scores.unsent("Me").isEmpty());
        assertTrue(submits().isEmpty());
    }

    @Test
    void aRunTheServerRefusesAnywayIsDroppedNotRetriedAndDoesNotBlockALowerRun() {
        h.scores.record(Game.FORGE, 500, 45, "Me");
        h.login();
        h.tick(1);
        h.receive(new S2C.Error(submits().getFirst().id(), ErrorCode.BAD_REQUEST));
        assertTrue(h.scores.unsent("Me").isEmpty());
        h.nowMillis += 3_600_000;
        h.tick(5);
        assertEquals(1, submits().size());
        h.scores.record(Game.FORGE, 200, 45, "Me");
        h.tick(1);
        assertEquals(2, submits().size());
        assertEquals(200, submits().get(1).score());
        h.receive(new S2C.Ok(submits().get(1).id()));
        assertTrue(h.scores.unsent("Me").isEmpty());
    }

    @Test
    void aRateLimitedRunIsKeptAndTriedAgainLater() {
        h.scores.record(Game.FORGE, 120, 45, "Me");
        h.login();
        h.tick(1);
        h.receive(new S2C.Error(submits().getFirst().id(), ErrorCode.RATE_LIMITED));
        assertEquals(1, h.scores.unsent("Me").size());
        h.tick(40);
        assertEquals(1, submits().size(), "backs off");
        h.nowMillis += Boards.SUBMIT_BACKOFF_MS;
        h.tick(1);
        assertEquals(2, submits().size());
        h.receive(new S2C.Ok(submits().get(1).id()));
        assertTrue(h.scores.unsent("Me").isEmpty());
    }

    @Test
    void aRunWhoseConnectionWasLostIsKeptAndSentAfterTheNextLogin() {
        h.scores.record(Game.FORGE, 120, 45, "Me");
        h.login();
        h.tick(1);
        assertEquals(1, submits().size());
        h.transport.drop();
        assertEquals(1, h.scores.unsent("Me").size());
        h.tick(3);
        assertEquals(1, submits().size(), "nothing while offline");
        reconnect(OnlineHarness.ME);
        h.tick(1);
        assertEquals(2, submits().size());
    }

    @Test
    void aRunMadeUnderAnotherNameIsNeverSubmittedForThisAccount() {
        h.scores.record(Game.FORGE, 120, 45, "Other");
        h.login();
        h.tick(5);
        assertTrue(submits().isEmpty());
        assertEquals(1, h.scores.unsent("Other").size());

        h.scores.record(Game.DASH, 50, 20, "Me");
        h.playerName = "Other";
        h.tick(5);
        assertTrue(submits().isEmpty());
        h.playerName = "me";
        h.tick(1);
        assertEquals(1, submits().size());
        assertEquals(Game.DASH, submits().getFirst().game());
    }

    @Test
    void nothingIsSubmittedWhileTheGateDisallows() {
        h.scores.record(Game.FORGE, 120, 45, "Me");
        h.login();
        h.settings = h.settings.withOnlineConsent(false);
        h.tick(5);
        assertTrue(submits().isEmpty());
        assertEquals(1, h.scores.unsent("Me").size());
    }

    @Test
    void aViewIsNeverNullAndAsksNothing() {
        View v = boards.view(Game.FORGE, Board.CONTACTS);
        assertNotNull(v);
        assertEquals(Load.IDLE, v.load());
        assertTrue(v.rows().isEmpty());
        h.login();
        boards.view(Game.FORGE, Board.GLOBAL);
        h.tick(3);
        assertTrue(gets().isEmpty());
    }

    @Test
    void refreshAsksOnceAndTheAnswerIsTheView() {
        h.login();
        boards.refresh(Game.FORGE, Board.CONTACTS);
        boards.refresh(Game.FORGE, Board.CONTACTS);
        assertEquals(1, gets().size());
        assertEquals(Game.FORGE, gets().getFirst().game());
        assertEquals(Board.CONTACTS, gets().getFirst().board());
        assertEquals(Load.LOADING, boards.view(Game.FORGE, Board.CONTACTS).load());
        assertEquals(Load.IDLE, boards.view(Game.FORGE, Board.GLOBAL).load());

        List<S2C.ScoreRow> rows = List.of(row(1, BOB, "Bob", 500), row(2, OnlineHarness.ME, "Me", 120));
        answer(gets().getFirst(), rows, 2, 120, false);
        View v = boards.view(Game.FORGE, Board.CONTACTS);
        assertEquals(Load.READY, v.load());
        assertEquals(rows, v.rows());
        assertEquals(2, v.myRank());
        assertEquals(120, v.myBest());
        assertTrue(boards.mine(rows.get(1)));
        assertFalse(boards.mine(rows.get(0)));
    }

    @Test
    void eachBoardHasItsOwnRequest() {
        h.login();
        boards.refresh(Game.FORGE, Board.CONTACTS);
        boards.refresh(Game.FORGE, Board.GLOBAL);
        boards.refresh(Game.DASH, Board.CONTACTS);
        assertEquals(3, gets().size());
    }

    @Test
    void aViewUnderThirtySecondsOldIsKept() {
        h.login();
        boards.refresh(Game.FORGE, Board.CONTACTS);
        answer(gets().getFirst(), List.of(row(1, BOB, "Bob", 500)), 0, 0, false);
        h.nowMillis += 29_000;
        boards.refresh(Game.FORGE, Board.CONTACTS);
        assertEquals(1, gets().size());
        h.nowMillis += 1_000;
        boards.refresh(Game.FORGE, Board.CONTACTS);
        assertEquals(2, gets().size());
        View v = boards.view(Game.FORGE, Board.CONTACTS);
        assertEquals(Load.LOADING, v.load());
        assertEquals(1, v.rows().size(), "the old rows stay while the new ones load");
    }

    @Test
    void anErrorFailsTheViewAndItIsNotAskedAgainAtOnce() {
        h.login();
        boards.refresh(Game.FORGE, Board.GLOBAL);
        h.receive(new S2C.Error(gets().getFirst().id(), ErrorCode.RATE_LIMITED));
        assertEquals(Load.FAILED, boards.view(Game.FORGE, Board.GLOBAL).load());
        boards.refresh(Game.FORGE, Board.GLOBAL);
        assertEquals(1, gets().size());
        h.nowMillis += Boards.RETRY_MS;
        boards.refresh(Game.FORGE, Board.GLOBAL);
        assertEquals(2, gets().size());
    }

    @Test
    void aLostConnectionFailsALoadingView() {
        h.login();
        boards.refresh(Game.FORGE, Board.GLOBAL);
        h.transport.drop();
        assertEquals(Load.FAILED, boards.view(Game.FORGE, Board.GLOBAL).load());
        boards.refresh(Game.FORGE, Board.GLOBAL);
        assertEquals(1, gets().size(), "nothing is asked while offline");
    }

    @Test
    void nothingIsAskedOrShownWhileTheGateDisallows() {
        h.login();
        boards.refresh(Game.FORGE, Board.CONTACTS);
        answer(gets().getFirst(), List.of(row(1, BOB, "Bob", 500)), 0, 0, false);
        h.settings = h.settings.withOnlineConsent(false);
        assertTrue(boards.view(Game.FORGE, Board.CONTACTS).rows().isEmpty());
        h.nowMillis += 60_000;
        boards.refresh(Game.FORGE, Board.CONTACTS);
        assertEquals(1, gets().size());
    }

    @Test
    void aSubmittedRunMakesThatGamesViewsStale() {
        h.login();
        boards.refresh(Game.FORGE, Board.CONTACTS);
        boards.refresh(Game.DASH, Board.CONTACTS);
        answer(gets().get(0), List.of(), 0, 0, false);
        answer(gets().get(1), List.of(), 0, 0, false);
        h.scores.record(Game.FORGE, 120, 45, "Me");
        h.tick(1);
        h.receive(new S2C.Ok(submits().getFirst().id()));
        boards.refresh(Game.DASH, Board.CONTACTS);
        assertEquals(2, gets().size());
        boards.refresh(Game.FORGE, Board.CONTACTS);
        assertEquals(3, gets().size());
    }

    @Test
    void anotherAccountSeesNoneOfTheLastOnesViews() {
        h.login();
        boards.refresh(Game.FORGE, Board.CONTACTS);
        answer(gets().getFirst(), List.of(row(1, BOB, "Bob", 500)), 0, 0, false);
        h.username = "Second";
        h.tick(1);
        h.transport.open();
        h.receive(new S2C.Welcome(BOB, "Second", "tok"));
        assertEquals(OnlineStatus.ONLINE, h.online.status());
        View v = boards.view(Game.FORGE, Board.CONTACTS);
        assertEquals(Load.IDLE, v.load());
        assertTrue(v.rows().isEmpty());
    }

    @Test
    void aSubmitWithNoAnswerInThirtySecondsIsKeptAndTriedAgainMuchLater() {
        h.scores.record(Game.FORGE, 120, 45, "Me");
        h.login();
        h.tick(1);
        h.nowMillis += Boards.ANSWER_TIMEOUT_MS - 1;
        h.tick(1);
        assertEquals(1, submits().size());
        h.nowMillis += 1;
        h.tick(2);
        assertEquals(1, submits().size(), "backs off as after RATE_LIMITED");
        assertEquals(1, h.scores.unsent("Me").size());
        h.receive(new S2C.Ok(submits().getFirst().id()));
        assertEquals(1, h.scores.unsent("Me").size(), "an answer after the timeout settles nothing");
        h.nowMillis += Boards.SUBMIT_BACKOFF_MS;
        h.tick(1);
        assertEquals(2, submits().size());
    }

    @Test
    void aFetchWithNoAnswerInThirtySecondsFailsAndRetryAsksAtOnce() {
        h.login();
        boards.refresh(Game.FORGE, Board.CONTACTS);
        h.nowMillis += Boards.ANSWER_TIMEOUT_MS;
        h.tick(1);
        assertEquals(Load.FAILED, boards.view(Game.FORGE, Board.CONTACTS).load());
        boards.refresh(Game.FORGE, Board.CONTACTS);
        assertEquals(1, gets().size(), "not by itself at once");
        boards.retry(Game.FORGE, Board.CONTACTS);
        assertEquals(2, gets().size());
        answer(gets().getFirst(), List.of(row(1, BOB, "Bob", 1)), 0, 0, false);
        assertEquals(Load.LOADING, boards.view(Game.FORGE, Board.CONTACTS).load(), "the late answer is not this request's");
        answer(gets().get(1), List.of(row(1, BOB, "Bob", 500)), 0, 0, false);
        assertEquals(500, boards.view(Game.FORGE, Board.CONTACTS).rows().getFirst().score());
    }

    @Test
    void aVisibilityChangeWithNoAnswerInThirtySecondsIsSentAgainLater() {
        h.login();
        boards.setListed(true);
        h.nowMillis += Boards.ANSWER_TIMEOUT_MS;
        h.tick(1);
        assertEquals(1, visibilities().size());
        h.nowMillis += Boards.VISIBILITY_RETRY_MS;
        h.tick(1);
        assertEquals(2, visibilities().size());
        assertTrue(visibilities().get(1).global());
    }

    @Test
    void anAnswerToNoRequestWedgesNothing() {
        h.scores.record(Game.FORGE, 120, 45, "Me");
        h.login();
        h.receive(new S2C.Ok(0));
        h.receive(new S2C.Error(0, ErrorCode.BAD_REQUEST));
        h.receive(new S2C.Scores(0, Game.FORGE, Board.CONTACTS, List.of(row(1, BOB, "Bob", 9)), 1, 9, true));
        assertEquals(Load.IDLE, boards.view(Game.FORGE, Board.CONTACTS).load());
        assertEquals(GlobalBoards.UNASKED, boards.listed());
        assertEquals(1, h.scores.unsent("Me").size());
        h.tick(1);
        boards.refresh(Game.FORGE, Board.CONTACTS);
        boards.setListed(true);
        h.receive(new S2C.Ok(0));
        h.receive(new S2C.Error(0, ErrorCode.RATE_LIMITED));
        h.receive(new S2C.Scores(0, Game.FORGE, Board.CONTACTS, List.of(), 0, 0, false));
        assertEquals(1, h.scores.unsent("Me").size());
        assertEquals(Load.LOADING, boards.view(Game.FORGE, Board.CONTACTS).load());
        h.receive(new S2C.Ok(submits().getFirst().id()));
        h.receive(new S2C.Ok(visibilities().getFirst().id()));
        answer(gets().getFirst(), List.of(), 0, 0, true);
        assertTrue(h.scores.unsent("Me").isEmpty());
        assertEquals(Load.READY, boards.view(Game.FORGE, Board.CONTACTS).load());
        assertEquals(GlobalBoards.LISTED, boards.listed());
    }

    @Test
    void aReportLeavesNothingWaiting() {
        h.scores.record(Game.FORGE, 120, 45, "Me");
        h.login();
        assertTrue(boards.report(Game.FORGE, row(1, BOB, "Bob", 500), "why"));
        h.nowMillis += 10 * Boards.ANSWER_TIMEOUT_MS;
        h.tick(1);
        assertEquals(1, submits().size(), "runs still go out");
        assertTrue(boards.report(Game.FORGE, row(1, BOB, "Bob", 500), "again"));
        assertEquals(2, h.sent(C2S.ReportScore.class).size());
    }

    private void confirm() {
        h.receive(new S2C.Ok(visibilities().getLast().id()));
    }

    private void restart(UUID account, String name) {
        h = new OnlineHarness(dir);
        h.username = name;
        boards = h.online.boards();
        h.login(account);
    }

    @Test
    void setListedKeepsTheAnswerWithTheAccountAndTellsTheServer() {
        assertFalse(boards.canAnswer(), "no account in use yet");
        boards.setListed(true);
        assertEquals(GlobalBoards.UNASKED, boards.listed());
        h.login();
        assertTrue(boards.canAnswer());
        assertEquals(GlobalBoards.UNASKED, boards.listed());
        h.tick(3);
        assertTrue(visibilities().isEmpty(), "nothing is said before the player has answered");

        assertTrue(boards.setListed(true));
        assertEquals(GlobalBoards.LISTED, boards.listed());
        assertEquals(1, visibilities().size());
        assertTrue(visibilities().getFirst().global());
        assertTrue(Files.exists(h.accountsRoot.resolve(OnlineHarness.ME.toString()).resolve(Boards.FILE)));
        confirm();
        h.tick(5);
        assertEquals(1, visibilities().size());
        boards.setListed(false);
        assertEquals(GlobalBoards.HIDDEN, boards.listed());
        assertEquals(2, visibilities().size());
        assertFalse(visibilities().get(1).global());
    }

    @Test
    void aSecondAccountOnTheSameInstallIsNotListedAndIsStillToBeAsked() {
        h.login();
        boards.setListed(true);
        confirm();

        h.username = "Second";
        h.tick(1);
        assertFalse(boards.canAnswer());
        h.transport.open();
        h.receive(new S2C.Welcome(BOB, "Second", "tok"));
        h.tick(5);
        assertEquals(1, visibilities().size(), "nothing is sent for the second account");
        assertEquals(GlobalBoards.UNASKED, boards.listed());
        boards.refresh(Game.FORGE, Board.GLOBAL);
        answer(gets().getLast(), List.of(), 0, 0, false);
        assertEquals(GlobalBoards.UNASKED, boards.listed());
        h.tick(5);
        assertEquals(1, visibilities().size());

        restart(OnlineHarness.ME, "Me");
        assertEquals(GlobalBoards.LISTED, boards.listed(), "the first account's answer is still its own");
        restart(BOB, "Second");
        assertEquals(GlobalBoards.UNASKED, boards.listed());
    }

    @Test
    void aConfirmedAnswerIsNotSentAgainOnLogin() {
        h.login();
        boards.setListed(true);
        confirm();
        h.transport.drop();
        reconnect(OnlineHarness.ME);
        h.tick(5);
        assertEquals(1, visibilities().size());
        restart(OnlineHarness.ME, "Me");
        h.tick(5);
        assertTrue(visibilities().isEmpty());
        assertEquals(GlobalBoards.LISTED, boards.listed());
    }

    @Test
    void aPendingAnswerSurvivesADisconnectAndIsSentOnceAfterReconnect() {
        h.login();
        boards.setListed(true);
        h.transport.drop();
        assertEquals(GlobalBoards.LISTED, boards.listed());
        reconnect(OnlineHarness.ME);
        h.tick(5);
        assertEquals(2, visibilities().size());
        assertTrue(visibilities().get(1).global());
        confirm();
        h.transport.drop();
        reconnect(OnlineHarness.ME);
        h.tick(5);
        assertEquals(2, visibilities().size(), "once confirmed it is not sent again");
    }

    @Test
    void aPendingAnswerSurvivesARestart() {
        h.login();
        boards.setListed(false);
        restart(OnlineHarness.ME, "Me");
        assertEquals(GlobalBoards.HIDDEN, boards.listed());
        h.tick(1);
        assertEquals(1, visibilities().size());
        assertFalse(visibilities().getFirst().global());
    }

    @Test
    void anAnswerGivenWhileOfflineWaitsForTheLogin() {
        h.login();
        h.transport.drop();
        boards.setListed(true);
        assertEquals(GlobalBoards.LISTED, boards.listed());
        assertTrue(visibilities().isEmpty());
        reconnect(OnlineHarness.ME);
        h.tick(1);
        assertEquals(1, visibilities().size());
    }

    @Test
    void aRefusedVisibilityChangeStaysPendingAndIsSentAgainLater() {
        h.login();
        boards.setListed(true);
        h.receive(new S2C.Error(visibilities().getFirst().id(), ErrorCode.RATE_LIMITED));
        h.tick(20);
        assertEquals(1, visibilities().size());
        h.nowMillis += Boards.VISIBILITY_RETRY_MS;
        h.tick(1);
        assertEquals(2, visibilities().size());
    }

    @Test
    void aChangeOfMindWhileTheFirstAnswerIsOnItsWayIsSentAfterIt() {
        h.login();
        boards.setListed(true);
        boards.setListed(false);
        assertEquals(1, visibilities().size());
        confirm();
        h.tick(1);
        assertEquals(2, visibilities().size());
        assertFalse(visibilities().get(1).global());
    }

    @Test
    void changingTheAnswerMakesTheGlobalViewsStale() {
        h.login();
        boards.setListed(false);
        confirm();
        boards.refresh(Game.FORGE, Board.GLOBAL);
        answer(gets().getFirst(), List.of(), 0, 0, false);
        boards.setListed(true);
        confirm();
        boards.refresh(Game.FORGE, Board.GLOBAL);
        assertEquals(2, gets().size());
    }

    @Test
    void anUnaskedAccountTheServerAlreadyListsCountsAsAnswered() {
        h.login();
        boards.refresh(Game.FORGE, Board.CONTACTS);
        answer(gets().getFirst(), List.of(), 0, 0, true);
        assertEquals(GlobalBoards.LISTED, boards.listed());
        h.tick(3);
        assertTrue(visibilities().isEmpty(), "the server already has it");
    }

    @Test
    void anAccountHiddenOnAnotherInstallIsHiddenHereAndNothingIsSent() {
        h.login();
        boards.setListed(true);
        confirm();
        h.transport.drop();
        reconnect(OnlineHarness.ME);
        h.tick(5);
        boards.refresh(Game.FORGE, Board.CONTACTS);
        answer(gets().getFirst(), List.of(), 0, 0, false);
        assertEquals(GlobalBoards.HIDDEN, boards.listed());
        h.tick(5);
        assertEquals(1, visibilities().size(), "this device never lists them again");
        restart(OnlineHarness.ME, "Me");
        h.tick(5);
        assertEquals(GlobalBoards.HIDDEN, boards.listed());
        assertTrue(visibilities().isEmpty());
    }

    @Test
    void anAccountListedOnAnotherInstallIsListedHere() {
        h.login();
        boards.setListed(false);
        confirm();
        boards.refresh(Game.FORGE, Board.CONTACTS);
        answer(gets().getFirst(), List.of(), 0, 0, true);
        assertEquals(GlobalBoards.LISTED, boards.listed());
        h.tick(5);
        assertEquals(1, visibilities().size());
    }

    @Test
    void whatTheServerHoldsDoesNotOverrideAnAnswerStillOnItsWay() {
        h.login();
        boards.refresh(Game.FORGE, Board.CONTACTS);
        boards.setListed(true);
        answer(gets().getFirst(), List.of(), 0, 0, false);
        assertEquals(GlobalBoards.LISTED, boards.listed());
        confirm();
        assertEquals(GlobalBoards.LISTED, boards.listed());
    }

    @Test
    void aDamagedAnswerFileIsNotAsked() throws IOException {
        h.login();
        boards.setListed(true);
        confirm();
        Files.writeString(h.accountsRoot.resolve(OnlineHarness.ME.toString()).resolve(Boards.FILE), "{\"global\":7");
        restart(OnlineHarness.ME, "Me");
        h.tick(5);
        assertEquals(GlobalBoards.UNASKED, boards.listed());
        assertTrue(visibilities().isEmpty());
    }

    @Test
    void anAnswerThatCannotBeWrittenStillHoldsAndIsSent() throws IOException {
        h.login();
        Path file = h.accountsRoot.resolve(OnlineHarness.ME.toString()).resolve(Boards.FILE);
        Files.createDirectories(file.resolve("in-the-way"));
        assertFalse(boards.setListed(true));
        assertEquals(GlobalBoards.LISTED, boards.listed());
        assertEquals(1, visibilities().size());
    }

    @Test
    void theAnswerIsHiddenWhileTheGateDisallows() {
        h.login();
        boards.setListed(true);
        h.settings = h.settings.withOnlineConsent(false);
        assertFalse(boards.canAnswer());
        assertEquals(GlobalBoards.UNASKED, boards.listed());
        boards.setListed(false);
        h.settings = h.settings.withOnlineConsent(true);
        assertEquals(GlobalBoards.LISTED, boards.listed());
    }

    @Test
    void aReportNamesThePlayerTheGameAndTheScore() {
        h.login();
        boards.report(Game.FORGE, row(1, BOB, "Bob", 500), "  impossible  ");
        List<C2S.ReportScore> sent = h.sent(C2S.ReportScore.class);
        assertEquals(1, sent.size());
        assertEquals(BOB, sent.getFirst().about());
        assertEquals(Game.FORGE, sent.getFirst().game());
        assertEquals(500, sent.getFirst().score());
        assertEquals("impossible", sent.getFirst().reason());
    }

    @Test
    void aReportsReasonIsCutToTheLimit() {
        h.login();
        boards.report(Game.FORGE, row(1, BOB, "Bob", 500), "x".repeat(Limits.REPORT_REASON_MAX + 50));
        assertEquals(Limits.REPORT_REASON_MAX, h.sent(C2S.ReportScore.class).getFirst().reason().length());
    }

    @Test
    void noReportAboutOneselfWithoutAReasonOrOffline() {
        assertFalse(boards.report(Game.FORGE, row(1, BOB, "Bob", 500), "offline"));
        h.login();
        assertFalse(boards.report(Game.FORGE, row(1, OnlineHarness.ME, "Me", 500), "me"));
        assertFalse(boards.report(Game.FORGE, row(1, BOB, "Bob", 500), "   "));
        assertFalse(boards.report(Game.FORGE, null, "nobody"));
        assertTrue(h.sent(C2S.ReportScore.class).isEmpty());
    }
}
