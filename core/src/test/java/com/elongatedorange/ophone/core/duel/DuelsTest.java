package com.elongatedorange.ophone.core.duel;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.elongatedorange.ophone.core.duel.DuelView.Status;
import com.elongatedorange.ophone.core.duel.tictactoe.TicTacToe;
import com.elongatedorange.ophone.core.online.OnlineHarness;
import com.elongatedorange.ophone.core.os.NotificationCenter;
import com.elongatedorange.ophone.protocol.Card;
import com.elongatedorange.ophone.protocol.DuelKind;
import com.elongatedorange.ophone.protocol.DuelOp;
import com.elongatedorange.ophone.protocol.Limits;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Consumer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.api.io.TempDir;

@Timeout(value = 120, threadMode = Timeout.ThreadMode.SEPARATE_THREAD)
class DuelsTest {
    static final UUID ALICE = DuelPair.ALICE, BOB = DuelPair.BOB;
    static final DuelKind TTT = DuelKind.TICTACTOE;

    @TempDir Path dir;
    DuelPair p;
    final List<Runnable> undo = new ArrayList<>();

    @BeforeEach
    void setUp() {
        p = new DuelPair(dir);
    }

    @AfterEach
    void tearDown() {
        for (Runnable r : undo.reversed()) r.run();
        undo.clear();
    }

    private Duels a() {
        return p.a.duels();
    }

    private Duels b() {
        return p.b.duels();
    }

    private String started() {
        String id = a().invite(BOB, TTT, "", null).orElseThrow();
        p.pump();
        assertTrue(b().accept(id, "", null));
        p.pump();
        assertEquals(Status.ACTIVE, p.a.game(id).status());
        assertEquals(Status.ACTIVE, p.b.game(id).status());
        return id;
    }

    private void play(String id, int... cells) {
        for (int i = 0; i < cells.length; i++) {
            assertTrue((i % 2 == 0 ? a() : b()).move(id, String.valueOf(cells[i])), "move " + i);
            p.pump();
        }
    }

    private static String board(DuelView v) {
        return v.state() == null ? null : ((TicTacToe.State) v.state()).cells();
    }

    private static Card.Duel card(String id, DuelOp op, int seq, String data) {
        return new Card.Duel(id, TTT, op, seq, data);
    }

    private static String told(Card.Duel c) {
        return c.op() + " " + c.seq() + (c.data().isEmpty() ? "" : " " + c.data());
    }

    private void assertBoth(String id, Status alice, Status bob) {
        assertEquals(alice, p.a.game(id).status(), "Alice");
        assertEquals(bob, p.b.game(id).status(), "Bob");
    }

    private void assertSameBoard(String id) {
        assertEquals(board(p.a.game(id)), board(p.b.game(id)));
    }

    private static void breakDisk(DuelPair.Side s) throws IOException {
        Path tmp = s.accountDir().resolve(DuelStore.FILE + ".tmp");
        Files.createDirectories(tmp);
        Files.writeString(tmp.resolve("in-the-way"), "x");
    }

    private static void mendDisk(DuelPair.Side s) throws IOException {
        Path tmp = s.accountDir().resolve(DuelStore.FILE + ".tmp");
        Files.delete(tmp.resolve("in-the-way"));
        Files.delete(tmp);
    }

    private void hold(boolean held) {
        p.a.held = held;
        p.b.held = held;
    }

    @Test void anInvitationIsAcceptedAndPlayedToAWin() {
        String id = a().invite(BOB, TTT, "", null).orElseThrow();
        assertTrue(id.matches("[A-Za-z0-9_-]{1,32}"));
        assertEquals(Status.INVITED_BY_ME, p.a.game(id).status());
        assertNull(p.a.game(id).state());
        assertEquals(0, p.a.game(id).mySide());
        assertTrue(b().get(id).isEmpty());
        p.pump();
        assertEquals(Status.INVITED_BY_PEER, p.b.game(id).status());
        assertEquals(1, p.b.game(id).mySide());
        assertEquals(ALICE, p.b.game(id).peer());
        assertEquals(List.of("Alice invited you to Tic-Tac-Toe"), p.b.notified());

        assertTrue(b().accept(id, "", null));
        assertEquals(Status.ACTIVE, p.b.game(id).status());
        assertFalse(p.b.game(id).myTurn());
        p.pump();
        assertTrue(p.a.game(id).myTurn());
        assertEquals(List.of("Your move in Tic-Tac-Toe with Bob"), p.a.notified());

        play(id, 0, 3, 1, 4);
        assertBoth(id, Status.ACTIVE, Status.ACTIVE);
        assertEquals("XX.OO....", board(p.a.game(id)));
        assertSameBoard(id);
        play(id, 2);
        assertBoth(id, Status.WON, Status.LOST);
        assertSameBoard(id);
        assertFalse(p.a.game(id).myTurn());
        assertFalse(p.b.game(id).myTurn());
        assertEquals("You lost Tic-Tac-Toe against Alice", p.b.notified().getLast());

        assertEquals(List.of("INVITE 0", "MOVE 2 0", "MOVE 4 1", "MOVE 6 2"), p.a.taken.stream().map(DuelsTest::told).toList());
        assertEquals(List.of("ACCEPT 1", "MOVE 3 3", "MOVE 5 4"), p.b.taken.stream().map(DuelsTest::told).toList());
        assertFalse(p.a.game(id).unsent());
        assertFalse(a().move(id, "8"), "the game is over");
        assertFalse(b().move(id, "8"));
        a().resign(id);
        assertEquals(Status.WON, p.a.game(id).status(), "a finished game cannot be resigned");
    }

    @Test void aFullBoardWithoutALineIsADrawForBoth() {
        String id = started();
        play(id, 0, 1, 2, 4, 3, 5, 7, 6, 8);
        assertBoth(id, Status.DRAW, Status.DRAW);
        assertEquals("Tic-Tac-Toe with Alice ended in a draw", p.b.notified().getLast());
    }

    @Test void aMoveThatIsNotMineToMakeIsRefusedAndNothingIsSent() {
        String id = started();
        int sent = p.a.taken.size() + p.b.taken.size();
        assertFalse(b().move(id, "0"), "not Bob's turn");
        assertTrue(a().move(id, "0"));
        assertFalse(a().move(id, "1"), "not Alice's turn any more");
        p.pump();
        assertFalse(b().move(id, "0"), "taken");
        assertFalse(b().move(id, "9"));
        assertFalse(b().move(id, ""));
        assertFalse(b().move(id, null));
        assertFalse(b().move("no-such-game", "1"));
        p.pump();
        assertEquals(sent + 1, p.a.taken.size() + p.b.taken.size());
        assertEquals("X........", board(p.b.game(id)));
    }

    @Test void decliningEndsTheInvitationOnBothPhones() {
        String id = a().invite(BOB, TTT, "", null).orElseThrow();
        p.pump();
        b().decline(id);
        p.pump();
        assertBoth(id, Status.DECLINED, Status.DECLINED);
        assertEquals("Bob declined Tic-Tac-Toe", p.a.notified().getLast());
        assertFalse(b().accept(id, "", null));
        assertTrue(a().canInvite(BOB, TTT), "a new one can be started");
    }

    @Test void theInviterCanTakeTheInvitationBack() {
        String id = a().invite(BOB, TTT, "", null).orElseThrow();
        p.pump();
        a().resign(id);
        p.pump();
        assertBoth(id, Status.DECLINED, Status.DECLINED);
        assertEquals("Alice took back the invitation to Tic-Tac-Toe", p.b.notified().getLast());
    }

    @Test void resigningIsALossForTheResigner() {
        String id = started();
        play(id, 4);
        a().resign(id);
        assertEquals(Status.LOST, p.a.game(id).status());
        p.pump();
        assertBoth(id, Status.LOST, Status.WON);
        assertEquals("You won Tic-Tac-Toe against Alice", p.b.notified().getLast());
        assertEquals("RESIGN 3", told(p.a.taken.getLast()));
        assertEquals("....X....", board(p.b.game(id)));
    }

    @Test void gamesAreListedPerFriendOldestActivityFirst() {
        String id = started();
        assertEquals(List.of(id), a().forPeer(BOB).stream().map(DuelView::duelId).toList());
        assertEquals(List.of(), a().forPeer(ALICE));
        assertEquals(List.of(id), a().all().stream().map(DuelView::duelId).toList());
        long v = a().version();
        play(id, 4);
        assertTrue(a().version() > v);
        assertEquals(p.a.h.nowMillis, p.a.game(id).lastAt());
    }

    @Test void aGameSurvivesClosingThePhoneOnEitherSide() {
        String id = started();
        play(id, 0, 3, 1);
        assertTrue(Files.exists(p.a.accountDir().resolve(DuelStore.FILE)));
        p.restart(p.b);
        assertEquals(Status.ACTIVE, p.b.game(id).status());
        assertEquals("XX.O.....", board(p.b.game(id)));
        assertTrue(p.b.game(id).myTurn());
        assertFalse(p.b.game(id).unsent());
        assertTrue(b().move(id, "2"));
        p.pump();
        p.restart(p.a);
        assertEquals("XXOO.....", board(p.a.game(id)));
        assertTrue(a().move(id, "4"));
        p.pump();
        assertTrue(b().move(id, "6"));
        p.pump();
        assertTrue(a().move(id, "5"));
        p.pump();
        assertTrue(b().move(id, "7"));
        p.pump();
        assertTrue(a().move(id, "8"));
        p.pump();
        assertBoth(id, Status.WON, Status.LOST);
        assertSameBoard(id);
    }

    @Test void aStepIsOnDiskBeforeItIsSent() {
        Solo s = new Solo(dir.resolve("solo"));
        List<Boolean> onDisk = new ArrayList<>();
        s.onSend = card -> onDisk.add(new DuelStore(s.dir).load().games().stream()
                .anyMatch(g -> g.id().equals(card.duelId()) && g.ops().size() == card.seq() + 1
                        && g.ops().getLast().op() == card.op() && !g.ops().getLast().sent()));
        String id = s.duels.invite(BOB, TTT, "", null).orElseThrow();
        s.take();
        assertTrue(s.duels.receive(BOB, 0, card(id, DuelOp.ACCEPT, 1, "")));
        assertTrue(s.duels.move(id, "4"));
        s.take();
        s.duels.resign(id);
        assertEquals(List.of(true, true, true), onDisk);
        s.take();
        assertTrue(new DuelStore(s.dir).load().games().getFirst().ops().stream().allMatch(DuelStore.Op::sent));
    }

    @Test void anotherAccountOnTheSamePhoneSeesNoneOfTheGames() {
        String id = started();
        UUID second = UUID.fromString("00000000-0000-0000-0000-0000000000a2");
        p.a.h.username = "Alice2";
        p.a.h.tick(1);
        assertTrue(a().all().isEmpty());
        assertTrue(a().get(id).isEmpty());
        assertFalse(a().move(id, "4"));
        assertTrue(a().invite(BOB, TTT, "", null).isEmpty(), "no account: nothing can be started");
        p.a.h.transport.drop();
        p.a.h.tick(20);
        p.a.h.login(second);
        p.friends(p.a, true);
        assertTrue(a().all().isEmpty());
        assertFalse(Files.exists(p.a.h.accountsRoot.resolve(second.toString()).resolve(DuelStore.FILE)));
        String other = a().invite(BOB, TTT, "", null).orElseThrow();
        p.a.h.username = "Alice";
        p.a.h.tick(1);
        p.a.h.transport.drop();
        p.reconnect(p.a);
        assertEquals(Status.ACTIVE, p.a.game(id).status());
        assertTrue(a().get(other).isEmpty());
    }

    @Test void aDamagedFileStartsEmptyAndSaysSoOnce() throws IOException {
        String id = started();
        Files.writeString(p.a.accountDir().resolve(DuelStore.FILE), "{\"games\":[{\"id\":");
        p.restart(p.a);
        assertTrue(a().all().isEmpty());
        assertEquals(List.of(Duels.DAMAGED), p.a.notified());
        p.restart(p.a);
        assertEquals(List.of(), p.a.notified());
        int sent = p.a.taken.size();
        b().resign(id);
        p.pump();
        assertTrue(a().get(id).isEmpty());
        assertEquals(sent, p.a.taken.size());
        assertTrue(a().canInvite(BOB, TTT));
    }

    @Test void aGameWhoseStepsDoNotPlayThroughTheRulesIsVoidOneWithNoFirstStepIsLeftOutAndTheOthersStay() throws IOException {
        String id = started();
        play(id, 4);
        Path file = p.a.accountDir().resolve(DuelStore.FILE);
        String good = Files.readString(file);
        String one = good.substring(good.indexOf('[') + 1, good.lastIndexOf(']'));
        assertTrue(one.contains("\"data\":\"4\""));
        String tampered = one.replace(id, "tampered").replace("\"data\":\"4\"", "\"data\":\"9\"");
        String headless = one.replace(id, "headless").replace("\"op\":\"INVITE\"", "\"op\":\"MOVE\"");
        Files.writeString(file, "{\"v\":1,\"games\":[" + tampered + "," + headless + "," + one + "," + one + "]}");
        p.restart(p.a);
        assertEquals(java.util.Set.of(id, "tampered"), new java.util.HashSet<>(a().all().stream().map(DuelView::duelId).toList()));
        assertEquals("....X....", board(p.a.game(id)));
        assertEquals(Status.ACTIVE, p.a.game(id).status());
        assertEquals(Status.VOID, p.a.game("tampered").status());
        assertEquals(".........", board(p.a.game("tampered")));
        assertEquals(List.of(Duels.BROKEN), p.a.notified());
    }

    @Test void aStepThatCannotBeSavedIsNotMadeAndThePlayerIsToldOnce() throws IOException {
        String id = started();
        breakDisk(p.a);
        assertFalse(a().move(id, "4"));
        assertFalse(a().move(id, "4"));
        a().resign(id);
        assertEquals(Status.ACTIVE, p.a.game(id).status());
        assertEquals(".........", board(p.a.game(id)));
        p.pump();
        assertEquals(1, p.a.notified().stream().filter(Duels.SAVE_FAILED::equals).count());
        assertEquals(".........", board(p.b.game(id)));
        mendDisk(p.a);
        assertTrue(a().move(id, "4"));
    }

    @Test void aReceivedStepThatCannotBeSavedIsNotAcknowledgedAndComesAgain() throws IOException {
        String id = started();
        breakDisk(p.b);
        int acks = p.acks(p.b);
        assertTrue(a().move(id, "4"));
        p.pump();
        assertEquals(acks, p.acks(p.b), "not acknowledged");
        assertEquals(".........", board(p.b.game(id)));
        assertFalse(p.b.game(id).myTurn());
        p.forge(p.b, card(id, DuelOp.MOVE, 9, "?"));
        assertEquals(acks, p.acks(p.b));
        assertEquals(Status.ACTIVE, p.b.game(id).status());
        mendDisk(p.b);
        p.forge(p.b, p.a.taken.getLast());
        assertEquals(acks + 1, p.acks(p.b));
        assertEquals("....X....", board(p.b.game(id)));
        assertTrue(p.b.game(id).myTurn());
    }

    @Test void aStepTheServerDidNotTakeIsShownUnsentAndRetrySendsTheSameStepAgain() {
        String id = started();
        p.a.refused = true;
        assertTrue(a().move(id, "4"));
        assertFalse(p.a.game(id).unsent(), "on its way");
        p.pump();
        assertTrue(p.a.game(id).unsent());
        assertEquals("....X....", board(p.a.game(id)), "my move stands");
        assertEquals(".........", board(p.b.game(id)));
        assertFalse(a().move(id, "5"));
        p.a.refused = false;
        a().retry(id);
        assertFalse(p.a.game(id).unsent());
        p.pump();
        assertFalse(p.a.game(id).unsent());
        assertEquals("MOVE 2 4", told(p.a.taken.getLast()));
        assertEquals("....X....", board(p.b.game(id)));
        assertTrue(p.b.game(id).myTurn());
    }

    @Test void whatWasNotSentGoesOutInOrderAfterTheNextLogin() {
        String id = started();
        p.a.h.transport.drop();
        assertTrue(a().move(id, "4"));
        a().resign(id);
        assertTrue(p.a.game(id).unsent());
        assertEquals(Status.LOST, p.a.game(id).status());
        p.pump();
        assertEquals(".........", board(p.b.game(id)));
        p.reconnect(p.a);
        p.pump();
        assertFalse(p.a.game(id).unsent());
        assertBoth(id, Status.LOST, Status.WON);
        assertEquals("....X....", board(p.b.game(id)));
        assertEquals(List.of("MOVE 2 4", "RESIGN 3"), p.a.taken.stream().skip(1).map(DuelsTest::told).toList());
    }

    @Test void aStepWhoseFateIsNotKnownAfterClosingThePhoneIsSentAgainAndTheSecondCopyDoesNoHarm() {
        String id = started();
        assertTrue(a().move(id, "4"));
        p.forge(p.b, card(id, DuelOp.MOVE, 2, "4"));
        p.a.h.transport.sent.clear();
        int taken = p.a.taken.size();
        p.restart(p.a);
        p.pump();
        assertEquals(taken + 1, p.a.taken.size());
        assertEquals("MOVE 2 4", told(p.a.taken.getLast()));
        assertFalse(p.a.game(id).unsent());
        assertEquals("....X....", board(p.b.game(id)));
        assertBoth(id, Status.ACTIVE, Status.ACTIVE);
        assertTrue(b().move(id, "0"));
        p.pump();
        assertSameBoard(id);
    }

    @Test void stepsWaitWhileTheOtherPlayerIsOfflineAndArriveInOrder() {
        String id = a().invite(BOB, TTT, "", null).orElseThrow();
        p.a.held = true;
        p.pump();
        assertFalse(p.a.game(id).unsent(), "the server has it");
        assertTrue(b().get(id).isEmpty());
        a().resign(id);
        p.pump();
        p.a.held = false;
        p.pump();
        assertBoth(id, Status.DECLINED, Status.DECLINED);
    }

    @Test void everythingDeliveredTwiceGivesTheSameGame() {
        p.twice = true;
        String id = started();
        play(id, 0, 3, 1, 4, 2);
        assertBoth(id, Status.WON, Status.LOST);
        assertSameBoard(id);
        assertEquals(4, p.a.taken.size());
        assertEquals(3, p.b.taken.size(), "no void, no answer to a repeat");
        assertEquals(8, p.acks(p.b), "each copy is acknowledged");
        assertEquals(1, p.b.notified().stream().filter(n -> n.contains("invited")).count());
        assertEquals(2, p.b.notified().stream().filter(n -> n.contains("Your move")).count());
    }

    private void voided(Card.Duel forged) {
        String id = forged.duelId();
        String before = board(p.b.game(id));
        int acks = p.acks(p.b);
        p.forge(p.b, forged);
        assertEquals(acks + 1, p.acks(p.b), "acknowledged");
        assertEquals(Status.VOID, p.b.game(id).status());
        assertEquals(before, board(p.b.game(id)), "the board is untouched");
        p.pump();
        assertEquals(Duels.VOID, p.b.taken.getLast().data());
        assertEquals(DuelOp.RESIGN, p.b.taken.getLast().op());
        assertEquals(Status.VOID, p.a.game(id).status(), "and the other phone ends the same way");
        assertEquals("Tic-Tac-Toe with Alice is void", p.b.notified().getLast());
        assertFalse(b().move(id, "8"));
        assertFalse(a().move(id, "8"));
        assertFalse(p.b.game(id).myTurn());
        p.restart(p.b);
        assertEquals(Status.VOID, p.b.game(id).status());
        assertEquals(before, board(p.b.game(id)));
    }

    @Test void aMoveOutOfTurnMakesTheGameVoidOnBothPhones() {
        String id = started();
        play(id, 4, 0);
        p.forge(p.b, card(id, DuelOp.MOVE, 4, "8"));
        assertEquals("O...X...X", board(p.b.game(id)));
        voided(card(id, DuelOp.MOVE, 5, "7"));
    }

    @Test void anIllegalMoveMakesTheGameVoid() {
        String id = started();
        play(id, 4, 0);
        voided(card(id, DuelOp.MOVE, 4, "4"));
    }

    @Test void aMoveThatIsNotAMoveMakesTheGameVoid() {
        String id = started();
        voided(card(id, DuelOp.MOVE, 2, "x".repeat(Limits.DUEL_DATA_MAX)));
    }

    @Test void aGapInTheSequenceMakesTheGameVoid() {
        String id = started();
        voided(card(id, DuelOp.MOVE, 4, "4"));
    }

    @Test void anOlderStepThatIsNotTheOneHeldMakesTheGameVoid() {
        String id = started();
        play(id, 4, 0);
        voided(card(id, DuelOp.MOVE, 2, "5"));
    }

    @Test void theWrongKindOfGameMakesTheGameVoid() {
        String id = started();
        voided(new Card.Duel(id, DuelKind.CHESS, DuelOp.MOVE, 2, "4"));
    }

    @Test void aSecondInvitationForTheSameGameMakesItVoid() {
        String id = started();
        voided(card(id, DuelOp.INVITE, 2, ""));
    }

    @Test void aStepThatIsNotOneOfAGameBeingPlayedMakesItVoid() {
        String id = started();
        voided(card(id, DuelOp.ACCEPT, 2, ""));
    }

    @Test void aRevealNobodyOwesMakesTheGameVoid() {
        String id = started();
        voided(card(id, DuelOp.REVEAL, 2, "4"));
    }

    @Test void aResignationWithOddWordsMakesTheGameVoid() {
        String id = started();
        voided(card(id, DuelOp.RESIGN, 2, "you lose"));
    }

    @Test void aDeclineOfAGameBeingPlayedMakesItVoid() {
        String id = started();
        voided(card(id, DuelOp.DECLINE, 2, ""));
    }

    @Test void aMoveBeforeTheInvitationIsAcceptedMakesItVoid() {
        String id = a().invite(BOB, TTT, "", null).orElseThrow();
        p.pump();
        p.forge(p.b, card(id, DuelOp.MOVE, 1, "4"));
        assertEquals(Status.VOID, p.b.game(id).status());
        assertNull(p.b.game(id).state());
        p.pump();
        assertEquals(Status.VOID, p.a.game(id).status());
        assertFalse(b().accept(id, "", null));
    }

    @Test void theInviterCannotAcceptTheirOwnInvitation() {
        String id = a().invite(BOB, TTT, "", null).orElseThrow();
        p.pump();
        p.forge(p.b, card(id, DuelOp.ACCEPT, 1, ""));
        assertEquals(Status.VOID, p.b.game(id).status());
        assertNull(p.b.game(id).state());
    }

    @Test void anAcceptWithDataTheRulesDoNotTakeMakesItVoid() {
        String id = a().invite(BOB, TTT, "", null).orElseThrow();
        p.pump();
        p.forge(p.a, card(id, DuelOp.ACCEPT, 1, "extra"));
        assertEquals(Status.VOID, p.a.game(id).status());
        assertNull(p.a.game(id).state());
    }

    @Test void aGameThatIsOverIsNotChangedByAnythingThatArrives() {
        String id = started();
        play(id, 0, 3, 1, 4, 2);
        int sent = p.b.taken.size();
        for (Card.Duel late : List.of(card(id, DuelOp.MOVE, 7, "8"), card(id, DuelOp.MOVE, 3, "8"),
                card(id, DuelOp.RESIGN, 7, ""), card(id, DuelOp.RESIGN, 7, Duels.VOID),
                card(id, DuelOp.DECLINE, 1, ""), card(id, DuelOp.INVITE, 0, "x"), card(id, DuelOp.REVEAL, 7, "1"),
                card(id, DuelOp.ACCEPT, 7, ""), new Card.Duel(id, DuelKind.CHESS, DuelOp.MOVE, 7, "e2e4"))) {
            int acks = p.acks(p.b);
            p.forge(p.b, late);
            assertEquals(acks + 1, p.acks(p.b));
            assertEquals(Status.LOST, p.b.game(id).status(), late.toString());
            assertEquals("XXXOO....", board(p.b.game(id)));
        }
        p.pump();
        assertEquals(sent, p.b.taken.size(), "nothing is answered");
        assertEquals(Status.WON, p.a.game(id).status());
    }

    @Test void aVoidGameStaysVoidAndIsNotAnsweredAgain() {
        String id = started();
        voided(card(id, DuelOp.MOVE, 4, "4"));
        int sent = p.b.taken.size() + p.a.taken.size();
        p.forge(p.b, card(id, DuelOp.MOVE, 2, "4"));
        p.forge(p.b, card(id, DuelOp.RESIGN, 3, Duels.VOID));
        p.forge(p.b, card(id, DuelOp.RESIGN, 3, ""));
        p.forge(p.a, card(id, DuelOp.RESIGN, 9, Duels.VOID));
        p.pump();
        assertEquals(sent, p.b.taken.size() + p.a.taken.size());
        assertBoth(id, Status.VOID, Status.VOID);
    }

    @Test void aStepForAGameThisPhoneDoesNotKnowIsDroppedWithoutAnAnswer() {
        int acks = p.acks(p.b);
        for (DuelOp op : DuelOp.values()) {
            if (op != DuelOp.INVITE) p.forge(p.b, card("unknown", op, 1, ""));
        }
        p.forge(p.b, card("unknown", DuelOp.INVITE, 3, ""));
        assertEquals(acks + DuelOp.values().length, p.acks(p.b));
        assertTrue(b().all().isEmpty());
        assertEquals(0, p.pump());
        assertEquals(List.of(), p.b.notified());
    }

    @Test void nothingFromSomeoneWhoIsNotAFriendChangesAnything() {
        String id = started();
        p.friends(p.b, false);
        assertEquals(Status.EXPIRED, p.b.game(id).status());
        int acks = p.acks(p.b);
        int sent = p.b.h.sent().size() - acks;
        int notified = p.b.notified().size();
        assertTrue(a().move(id, "4"));
        String fresh = "f".repeat(32);
        p.forge(p.b, card(fresh, DuelOp.INVITE, 0, ""));
        p.pump();
        assertEquals(acks + 2, p.acks(p.b), "acknowledged, so the server stops offering them");
        assertTrue(b().get(fresh).isEmpty());
        assertEquals(".........", board(p.b.game(id)));
        assertEquals(sent, p.b.h.sent().size() - p.acks(p.b), "and nothing goes back: Alice cannot tell");
        assertEquals(Status.ACTIVE, p.a.game(id).status());
        assertFalse(p.a.game(id).unsent());
        assertEquals(notified, p.b.notified().size());
    }

    @Test void aStrangerHandedStraightToTheEngineIsDroppedToo() {
        Solo s = new Solo(dir.resolve("solo"));
        String id = s.duels.invite(BOB, TTT, "", null).orElseThrow();
        s.take();
        s.friendly = false;
        int sent = s.sent.size();
        assertTrue(s.duels.receive(BOB, 0, card(id, DuelOp.ACCEPT, 1, "")));
        assertTrue(s.duels.receive(BOB, 0, card("new", DuelOp.INVITE, 0, "")));
        assertTrue(s.duels.receive(null, 0, card(id, DuelOp.ACCEPT, 1, "")));
        assertTrue(s.duels.receive(BOB, 0, null));
        assertTrue(s.duels.receive(BOB, 0, new Card.Duel(id, TTT, DuelOp.ACCEPT, 1, null)));
        s.friendly = true;
        assertTrue(s.duels.receive(BOB, 0, new Card.Duel(null, TTT, DuelOp.ACCEPT, 1, "")));
        assertTrue(s.duels.receive(BOB, 0, new Card.Duel(id, null, DuelOp.ACCEPT, 1, "")));
        assertTrue(s.duels.receive(BOB, 0, new Card.Duel(id, TTT, null, 1, "")));
        assertTrue(s.duels.receive(BOB, 0, card(id, DuelOp.ACCEPT, -1, "")));
        assertTrue(s.duels.receive(BOB, 0, card(id, DuelOp.ACCEPT, Limits.DUEL_SEQ_MAX + 1, "")));
        assertTrue(s.duels.receive(BOB, 0, card(id, DuelOp.ACCEPT, 1, "x".repeat(Limits.DUEL_DATA_MAX + 1))));
        assertEquals(Status.INVITED_BY_ME, s.duels.get(id).orElseThrow().status());
        assertEquals(1, s.duels.all().size());
        assertEquals(sent, s.sent.size());
    }

    @Test void aFriendCannotTouchAGameWithSomeoneElse() {
        Solo s = new Solo(dir.resolve("solo"));
        UUID cara = UUID.fromString("00000000-0000-0000-0000-0000000000c0");
        String id = s.duels.invite(BOB, TTT, "", null).orElseThrow();
        assertTrue(s.duels.receive(BOB, 0, card(id, DuelOp.ACCEPT, 1, "")));
        int sent = s.sent.size();
        for (Card.Duel c : List.of(card(id, DuelOp.MOVE, 2, "4"), card(id, DuelOp.RESIGN, 2, ""),
                card(id, DuelOp.RESIGN, 2, Duels.VOID), card(id, DuelOp.INVITE, 0, ""),
                card(id, DuelOp.MOVE, 9, "?"))) {
            assertTrue(s.duels.receive(cara, 0, c));
        }
        assertEquals(Status.ACTIVE, s.duels.get(id).orElseThrow().status());
        assertEquals(BOB, s.duels.get(id).orElseThrow().peer());
        assertEquals(sent, s.sent.size());
        assertTrue(s.duels.forPeer(cara).isEmpty());
    }

    @Test void rulesThatThrowHaveRefusedAndNothingEscapes() {
        undo.add(TestKinds.register(DuelKind.BOATS, "Boom", new GuessGame() {
            @Override public Optional<State> apply(State s, int side, DuelOp op, String data) {
                throw new IllegalStateException("boom");
            }
        }, () -> null));
        String id = a().invite(BOB, DuelKind.BOATS, "c1", "3").orElseThrow();
        p.pump();
        assertTrue(b().accept(id, "c4", "2"));
        p.pump();
        assertFalse(a().move(id, "5"));
        p.forge(p.b, new Card.Duel(id, DuelKind.BOATS, DuelOp.MOVE, 2, "5-"));
        assertEquals(Status.VOID, p.b.game(id).status());
    }

    @Test void aMoveAndAResignationThatCrossEndTheSameWayOnBothPhones() {
        String id = started();
        hold(true);
        assertTrue(a().move(id, "4"));
        b().resign(id);
        p.pump();
        hold(false);
        p.pump();
        assertBoth(id, Status.WON, Status.LOST);
        assertEquals(2, p.b.taken.size(), "no void");
        assertEquals(2, p.a.taken.size());
    }

    @Test void bothResigningAtOnceIsADrawOnBothPhones() {
        String id = started();
        hold(true);
        a().resign(id);
        b().resign(id);
        p.pump();
        assertBoth(id, Status.LOST, Status.LOST);
        hold(false);
        p.pump();
        assertBoth(id, Status.DRAW, Status.DRAW);
        p.restart(p.a);
        assertEquals(Status.DRAW, p.a.game(id).status());
    }

    @Test void acceptingAnInvitationJustTakenBackIsVoidOnBothPhones() {
        String id = a().invite(BOB, TTT, "", null).orElseThrow();
        p.pump();
        hold(true);
        a().resign(id);
        assertTrue(b().accept(id, "", null));
        p.pump();
        hold(false);
        p.pump();
        assertBoth(id, Status.VOID, Status.VOID);
        p.restart(p.a);
        assertEquals(Status.VOID, p.a.game(id).status());
    }

    @Test void bothInvitingAtOnceDeclinesBothInvitations() {
        hold(true);
        String one = a().invite(BOB, TTT, "", null).orElseThrow();
        String two = b().invite(ALICE, TTT, "", null).orElseThrow();
        p.pump();
        hold(false);
        p.pump();
        assertEquals(Status.DECLINED, p.a.game(one).status());
        assertEquals(Status.DECLINED, p.b.game(two).status());
        assertTrue(a().get(two).isEmpty());
        assertTrue(a().canInvite(BOB, TTT));
    }

    @Test void oneOpenGameOfAKindWithAFriend() {
        String id = a().invite(BOB, TTT, "", null).orElseThrow();
        assertFalse(a().canInvite(BOB, TTT));
        assertTrue(a().invite(BOB, TTT, "", null).isEmpty());
        p.pump();
        assertFalse(b().canInvite(ALICE, TTT), "the invited side has it open too");
        String second = "s".repeat(20);
        p.forge(p.b, card(second, DuelOp.INVITE, 0, ""));
        assertTrue(b().get(second).isEmpty());
        p.pump();
        assertEquals("DECLINE 1", told(p.b.taken.getLast()));
        assertEquals(second, p.b.taken.getLast().duelId());
        assertEquals(Status.INVITED_BY_PEER, p.b.game(id).status());
        assertEquals(1, b().all().size());
        assertEquals(Status.INVITED_BY_ME, p.a.game(id).status(), "an answer to a game Alice never made changes nothing");
        int sent = p.b.taken.size();
        for (int i = 0; i < 30; i++) p.forge(p.b, card("flood-" + i, DuelOp.INVITE, 0, ""));
        p.pump();
        assertEquals(sent, p.b.taken.size());
        assertEquals(1, b().all().size());
        p.b.h.nowMillis += Duels.DECLINE_EVERY;
        p.forge(p.b, card("later", DuelOp.INVITE, 0, ""));
        p.pump();
        assertEquals(sent + 1, p.b.taken.size());
        assertEquals("later", p.b.taken.getLast().duelId());
    }

    @Test void anInvitationToAKindThisPhoneCannotPlayIsDroppedWithoutAWord() {
        undo.add(TestKinds.remove(DuelKind.CHESS));
        assertFalse(a().canInvite(BOB, DuelKind.CHESS));
        assertTrue(a().invite(BOB, DuelKind.CHESS, "", null).isEmpty());
        p.forge(p.b, new Card.Duel("chess-1", DuelKind.CHESS, DuelOp.INVITE, 0, ""));
        assertTrue(b().all().isEmpty());
        p.pump();
        assertTrue(p.b.taken.isEmpty());
        assertEquals(List.of(), p.b.notified());
    }

    @Test void anInvitationWithDataTheRulesDoNotTakeIsDeclinedAndNotKeptAtMostOnceAMinute() {
        int acks = p.acks(p.b);
        p.forge(p.b, card("with-data", DuelOp.INVITE, 0, "surprise"));
        p.forge(p.b, card("with-data-2", DuelOp.INVITE, 0, "surprise"));
        assertTrue(b().all().isEmpty());
        p.pump();
        assertEquals(List.of("DECLINE 1"), p.b.taken.stream().map(DuelsTest::told).toList());
        assertEquals("with-data", p.b.taken.getFirst().duelId());
        assertEquals(acks + 2, p.acks(p.b), "taken, so they do not come again");
        assertEquals(List.of(), p.b.notified());
        assertTrue(a().invite(BOB, TTT, "surprise", null).isEmpty());
        assertTrue(a().invite(BOB, TTT, "x".repeat(Limits.DUEL_DATA_MAX + 1), null).isEmpty());
    }

    @Test void twentyOpenGamesInAll() {
        Solo s = new Solo(dir.resolve("solo"));
        for (int i = 0; i < Duels.OPEN_MAX; i++) {
            UUID f = new UUID(7, i);
            if (i % 2 == 0) {
                assertTrue(s.duels.invite(f, TTT, "", null).isPresent());
            } else {
                assertTrue(s.duels.receive(f, 0, card("in-" + i, DuelOp.INVITE, 0, "")));
                assertTrue(s.duels.get("in-" + i).isPresent());
            }
        }
        UUID extra = new UUID(7, 99);
        assertFalse(s.duels.canInvite(extra, TTT));
        assertTrue(s.duels.invite(extra, TTT, "", null).isEmpty());
        s.sent.clear();
        assertTrue(s.duels.receive(extra, 0, card("one-too-many", DuelOp.INVITE, 0, "")));
        assertTrue(s.duels.get("one-too-many").isEmpty());
        assertEquals(List.of(new Card.Duel("one-too-many", TTT, DuelOp.DECLINE, 1, "")), s.sent);
        s.duels.decline("in-1");
        assertTrue(s.duels.canInvite(extra, TTT));
    }

    @Test void anInvitationNobodyAnswersExpiresAfterSevenDays() {
        String id = a().invite(BOB, TTT, "", null).orElseThrow();
        p.pump();
        p.a.h.nowMillis += Duels.INVITE_TTL;
        p.a.h.tick(20);
        assertEquals(Status.INVITED_BY_ME, p.a.game(id).status());
        p.a.h.nowMillis += 1;
        p.a.h.tick(20);
        assertEquals(Status.EXPIRED, p.a.game(id).status());
        assertTrue(a().canInvite(BOB, TTT));
        assertTrue(b().accept(id, "", null));
        p.pump();
        assertEquals(Status.EXPIRED, p.a.game(id).status());
        assertEquals(List.of("INVITE 0", "RESIGN 1 void"), p.a.taken.stream().map(DuelsTest::told).toList());
        assertEquals(Status.VOID, p.b.game(id).status());
        assertTrue(b().canInvite(ALICE, TTT), "the kind is free again on Bob's phone");
        p.forge(p.a, card(id, DuelOp.MOVE, 2, "4"));
        p.forge(p.a, card(id, DuelOp.ACCEPT, 1, ""));
        p.pump();
        assertEquals(2, p.a.taken.size(), "told once, not for every step");
        p.restart(p.a);
        assertEquals(Status.EXPIRED, p.a.game(id).status(), "kept across a restart");
        p.forge(p.a, card(id, DuelOp.MOVE, 2, "4"));
        p.pump();
        assertEquals(2, p.a.taken.size());
    }

    @Test void aMoveForAGameThatRanOutOfTimeHereClosesItOnTheOtherPhone() {
        String id = started();
        play(id, 4);
        p.b.h.nowMillis += Duels.IDLE_TTL + 1;
        p.b.h.tick(20);
        assertEquals(Status.EXPIRED, p.b.game(id).status());
        int notes = p.b.notified().size();
        p.forge(p.b, card(id, DuelOp.MOVE, 2, "4"));
        p.pump();
        assertEquals(1, p.b.taken.size());
        assertEquals(Status.ACTIVE, p.a.game(id).status());
        p.forge(p.b, card(id, DuelOp.MOVE, 4, "8"));
        p.pump();
        assertEquals("RESIGN 3 void", told(p.b.taken.getLast()));
        assertEquals(Status.VOID, p.a.game(id).status());
        assertEquals(Status.EXPIRED, p.b.game(id).status());
        assertEquals("....X....", board(p.b.game(id)));
        assertEquals(notes, p.b.notified().size(), "nothing new for Bob: his game was over already");
    }

    @Test void aGameClosedWhileThePlayersWereNotFriendsIsClosedOnTheOtherPhoneOnceTheyAreAgain() {
        String id = started();
        p.friends(p.b, false);
        assertEquals(Status.EXPIRED, p.b.game(id).status());
        int sent = p.b.taken.size();
        assertTrue(a().move(id, "4"));
        p.pump();
        assertEquals(sent, p.b.taken.size(), "not friends: silent");
        p.friends(p.b, true);
        p.pump();
        assertEquals(sent, p.b.taken.size(), "nothing by itself");
        assertEquals(Status.ACTIVE, p.a.game(id).status(), "Alice still waits");
        p.forge(p.b, card(id, DuelOp.ACCEPT, 1, ""));
        p.forge(p.b, card(id, DuelOp.MOVE, 2, "4"));
        p.pump();
        assertEquals(sent + 1, p.b.taken.size());
        assertEquals("RESIGN 2 void", told(p.b.taken.getLast()));
        assertEquals(Status.EXPIRED, p.b.game(id).status());
        assertEquals(Status.VOID, p.a.game(id).status(), "and the kind is free again on both phones");
        assertTrue(a().canInvite(BOB, TTT));
        p.forge(p.b, card(id, DuelOp.MOVE, 2, "4"));
        p.pump();
        assertEquals(sent + 1, p.b.taken.size(), "told once");
    }

    @Test void aStepTheServerDroppedUnseenIsSentAgainAndTheGameGoesOn() {
        String id = started();
        p.a.held = true;
        assertTrue(a().move(id, "4"));
        p.pump();
        assertFalse(p.a.game(id).unsent(), "the server took it");
        long made = p.a.game(id).lastAt();
        p.a.h.nowMillis += Duels.QUEUE_TTL;
        p.b.h.nowMillis += Duels.QUEUE_TTL;
        p.a.h.tick(20);
        assertEquals(1, p.a.taken.stream().filter(c -> c.seq() == 2).count(), "not before the server's time is up");
        p.dropHeld(p.a);
        p.a.held = false;
        p.a.h.nowMillis += 1;
        p.b.h.nowMillis += 1;
        p.a.h.tick(20);
        p.pump();
        assertEquals(2, p.a.taken.stream().filter(c -> c.seq() == 2).count());
        assertEquals("MOVE 2 4", told(p.a.taken.getLast()));
        assertEquals("....X....", board(p.b.game(id)));
        assertTrue(p.b.game(id).myTurn());
        assertEquals(made, p.a.game(id).lastAt(), "the game's time still counts from when the move was made");
        assertFalse(p.a.game(id).unsent());
        p.a.h.tick(200);
        p.restart(p.a);
        p.a.h.tick(200);
        p.pump();
        assertEquals(2, p.a.taken.stream().filter(c -> c.seq() == 2).count());
        play2(id);
    }

    private void play2(String id) {
        assertTrue(b().move(id, "0"));
        p.pump();
        assertBoth(id, Status.ACTIVE, Status.ACTIVE);
        assertSameBoard(id);
        assertTrue(p.a.game(id).myTurn());
    }

    @Test void aStepSentAgainThatTheOtherPhoneAlreadyHadChangesNothingThere() {
        String id = started();
        assertTrue(a().move(id, "4"));
        p.pump();
        int bobSent = p.b.taken.size();
        p.a.h.nowMillis += Duels.QUEUE_TTL + 1;
        p.b.h.nowMillis += Duels.QUEUE_TTL + 1;
        p.b.h.tick(20);
        p.a.h.tick(20);
        assertEquals(1, p.pump(), "Alice's move once more; Bob, whose move it is, sends nothing");
        assertEquals("MOVE 2 4", told(p.a.taken.getLast()));
        assertEquals(bobSent, p.b.taken.size());
        assertBoth(id, Status.ACTIVE, Status.ACTIVE);
        assertSameBoard(id);
        play2(id);
    }

    @Test void aStepThatWaitsToBeSentAgainSaysNotSentAndGoesWithTheNextLogin() {
        String id = started();
        assertTrue(a().move(id, "4"));
        p.a.held = true;
        p.pump();
        p.dropHeld(p.a);
        p.a.held = false;
        p.a.refused = true;
        p.a.h.nowMillis += Duels.QUEUE_TTL + 1;
        p.a.h.tick(20);
        p.pump();
        assertTrue(p.a.game(id).unsent());
        p.a.h.tick(200);
        p.pump();
        p.a.refused = false;
        p.friends(p.a, true);
        p.pump();
        assertFalse(p.a.game(id).unsent());
        assertEquals("....X....", board(p.b.game(id)));
    }

    @Test void theGamesWhoseLastStepIsSentAgainGoOneAtATime() {
        Solo s = new Solo(dir.resolve("solo"));
        s.duels.friendsChanged();
        List<String> ids = new ArrayList<>();
        for (DuelKind kind : List.of(TTT, DuelKind.CHESS)) {
            ids.add(s.duels.invite(BOB, kind, "", null).orElseThrow());
            s.take();
            assertTrue(s.duels.receive(BOB, 0, new Card.Duel(ids.getLast(), kind, DuelOp.ACCEPT, 1,
                    DuelKinds.rules(kind).fixedSetup() == null ? "" : DuelKinds.rules(kind).fixedSetup())));
        }
        assertTrue(s.duels.move(ids.get(0), "4"));
        s.take();
        assertTrue(s.duels.move(ids.get(1), "f2f3"));
        s.take();
        s.sent.clear();
        s.now += Duels.QUEUE_TTL + 1;
        for (int i = 0; i < 20; i++) s.duels.tick();
        s.take();
        assertEquals(1, s.sent.size(), "one game now");
        s.now += Duels.RESEND_GAP;
        for (int i = 0; i < 20; i++) s.duels.tick();
        s.take();
        assertEquals(2, s.sent.size(), "the other one after the gap");
        s.now += Duels.RESEND_GAP;
        for (int i = 0; i < 40; i++) s.duels.tick();
        assertEquals(2, s.sent.size());
    }

    @Test void aFinishedGameIsNeverSentAgainOrShownAsNotSent() {
        String id = started();
        a().resign(id);
        p.pump();
        assertFalse(p.b.game(id).open());
        int sent = p.a.taken.size();
        p.a.h.nowMillis += Duels.QUEUE_TTL + 1;
        p.a.held = true;
        p.a.h.tick(200);
        assertEquals(sent, p.a.taken.size(), "nothing of a finished game goes out again");
        assertFalse(p.a.game(id).unsent());
        p.a.refused = true;
        p.a.h.tick(200);
        p.pump();
        assertFalse(p.a.game(id).unsent(), "and it never reads Not sent");
        p.a.h.nowMillis += Duels.FINISHED_TTL;
        p.a.h.tick(20);
        assertTrue(a().get(id).isEmpty(), "it is forgotten like any finished game that owes nothing");
    }

    @Test void aFriendWhoNeverTakesMyStepsCannotPileUpVoidGamesOnMyPhone() {
        p.b.refused = true;
        for (int i = 0; i < 30; i++) {
            p.b.h.nowMillis += 1000;
            p.forge(p.b, card("hostile" + i, DuelOp.INVITE, 0, ""));
            p.forge(p.b, card("hostile" + i, DuelOp.MOVE, 5, "4"));
            p.pump();
            p.b.h.tick(20);
        }
        List<DuelView> kept = b().forPeer(ALICE);
        assertEquals(Duels.OWED_PER_PEER_MAX, kept.size());
        assertEquals("hostile29", kept.getLast().duelId(), "the newest are the ones kept");
        p.restart(p.b);
        p.b.refused = true;
        int before = p.b.h.sent(com.elongatedorange.ophone.protocol.C2S.Send.class).size();
        p.friends(p.b, true);
        p.pump();
        assertTrue(p.b.h.sent(com.elongatedorange.ophone.protocol.C2S.Send.class).size() - before <= Duels.OWED_PER_PEER_MAX);
        assertEquals(Duels.OWED_PER_PEER_MAX, b().forPeer(ALICE).size());
    }

    @Test void finishedGamesThatStillOweAStepCountTowardTheFiftyAndFewAreSentAgainAtOnce() {
        Solo s = new Solo(dir.resolve("solo"));
        List<String> ids = new ArrayList<>();
        for (int i = 0; i < Duels.FINISHED_MAX + 10; i++) {
            s.now += 1000;
            UUID friend = new UUID(7, i + 1);
            String id = s.duels.invite(friend, TTT, "", null).orElseThrow();
            s.take();
            s.duels.decline(id);
            s.refuse();
            ids.add(id);
        }
        for (int i = 0; i < 20; i++) s.duels.tick();
        assertEquals(Duels.FINISHED_MAX, s.duels.all().size());
        assertTrue(s.duels.get(ids.getFirst()).isEmpty(), "the oldest went");
        assertTrue(s.duels.get(ids.getLast()).isPresent());
        s.sent.clear();
        s.duels.friendsChanged();
        assertEquals(Duels.OWED_RESEND_MAX, s.sent.size());
        assertEquals(ids.getLast(), s.sent.getFirst().duelId(), "newest first");
    }

    @Test void aFinishedGameThatOwesARealStepIsNotDroppedForBeingOneTooManyWithThatFriend() {
        Solo s = new Solo(dir.resolve("solo"));
        s.now += 1000;
        String real = s.duels.invite(BOB, TTT, "", null).orElseThrow();
        s.take();
        s.duels.decline(real);
        s.refuse();
        for (int i = 0; i < Duels.OWED_PER_PEER_MAX + 2; i++) {
            s.now += 1000;
            assertTrue(s.duels.receive(BOB, 0, card("v" + i, DuelOp.INVITE, 0, "")));
            assertTrue(s.duels.receive(BOB, 0, card("v" + i, DuelOp.MOVE, 5, "4")));
            s.refuse();
        }
        for (int i = 0; i < 20; i++) s.duels.tick();
        assertTrue(s.duels.get(real).isPresent(), "kept like any finished game");
        assertTrue(s.duels.get(real).orElseThrow().unsent());
        assertEquals(Duels.OWED_PER_PEER_MAX + 1, s.duels.all().size());
        assertTrue(s.duels.get("v0").isEmpty());
        assertTrue(s.duels.get("v1").isEmpty());
    }

    @Test void anExpiredGameWithAStepThatWasNeverSentDoesNotOfferARetryThatWouldDoNothing() {
        String id = started();
        p.a.refused = true;
        assertTrue(a().move(id, "4"));
        p.pump();
        assertTrue(p.a.game(id).unsent());
        p.a.h.nowMillis += Duels.IDLE_TTL + 1;
        p.a.h.tick(20);
        assertEquals(Status.EXPIRED, p.a.game(id).status());
        assertFalse(p.a.game(id).unsent());
    }

    @Test void deletingTheConversationKeepsAFinishedGameThatStillOwesItsLastStep() {
        String id = started();
        p.a.refused = true;
        a().resign(id);
        p.pump();
        a().forgetFinished(BOB);
        assertEquals(Status.LOST, p.a.game(id).status(), "Bob's phone still waits for the resignation");
        p.a.refused = false;
        a().retry(id);
        p.pump();
        assertEquals(Status.WON, p.b.game(id).status());
        a().forgetFinished(BOB);
        assertTrue(a().get(id).isEmpty());
    }

    @Test void aStepInTheConversationOnScreenIsNotNotifiedAbout() {
        b().setOpenThread(ALICE);
        String id = a().invite(BOB, TTT, "", null).orElseThrow();
        p.pump();
        assertEquals(List.of(), p.b.notified());
        assertTrue(b().accept(id, "", null));
        p.pump();
        b().setOpenThread(null);
        play(id, 4);
        assertEquals(List.of("Your move in Tic-Tac-Toe with Alice"), p.b.notified());
        b().setOpenThread(UUID.randomUUID());
        assertTrue(b().move(id, "0"));
        p.pump();
        assertTrue(a().move(id, "8"));
        p.pump();
        assertEquals(2, p.b.notified().size());
    }

    @Test void aGameNobodyMovesInExpiresAfterFourteenDays() {
        String id = started();
        play(id, 4);
        p.b.h.nowMillis += Duels.IDLE_TTL;
        p.b.h.tick(20);
        assertEquals(Status.ACTIVE, p.b.game(id).status());
        p.b.h.nowMillis += 1;
        p.b.h.tick(20);
        assertEquals(Status.EXPIRED, p.b.game(id).status());
        assertFalse(p.b.game(id).myTurn());
        assertFalse(b().move(id, "0"));
        assertEquals("....X....", board(p.b.game(id)));
        p.pump();
        assertEquals(1, p.b.taken.size());
    }

    @Test void gamesWithSomeoneWhoIsNoLongerAFriendExpireAndNothingIsSent() {
        String done = started();
        a().resign(done);
        p.pump();
        String open = started();
        int sent = p.a.taken.size();
        p.friends(p.a, false);
        assertEquals(Status.EXPIRED, p.a.game(open).status());
        assertEquals(Status.LOST, p.a.game(done).status(), "a finished game stays as it ended");
        assertFalse(a().move(open, "4"));
        a().resign(open);
        a().retry(open);
        assertFalse(a().canInvite(BOB, TTT));
        assertTrue(a().invite(BOB, TTT, "", null).isEmpty());
        p.friends(p.a, true);
        assertEquals(Status.EXPIRED, p.a.game(open).status(), "it does not come back");
        p.pump();
        assertEquals(sent, p.a.taken.size());
    }

    @Test void gamesAreNotExpiredBeforeTheFirstContactsListOfASession() {
        String id = started();
        long now = p.a.h.nowMillis;
        p.a.h = new OnlineHarness(dir.resolve("alice"));
        p.a.h.username = "Alice";
        p.a.h.nowMillis = now;
        p.a.h.login(ALICE);
        p.a.h.tick(40);
        assertEquals(Status.ACTIVE, p.a.game(id).status());
        assertTrue(p.a.game(id).myTurn());
    }

    @Test void finishedGamesAreKeptThirtyDays() {
        String id = started();
        a().resign(id);
        p.pump();
        p.a.h.nowMillis += Duels.FINISHED_TTL;
        p.a.h.tick(20);
        assertTrue(a().get(id).isPresent());
        p.a.h.nowMillis += 1;
        p.a.h.tick(20);
        assertTrue(a().get(id).isEmpty());
        p.restart(p.a);
        assertTrue(a().get(id).isEmpty());
    }

    @Test void atMostFiftyFinishedGamesAreKeptAndTheOldestGoFirst() {
        Solo s = new Solo(dir.resolve("solo"));
        List<String> ids = new ArrayList<>();
        for (int i = 0; i < Duels.FINISHED_MAX + 3; i++) {
            s.now += 1000;
            String id = s.duels.invite(BOB, TTT, "", null).orElseThrow();
            s.take();
            s.duels.decline(id);
            s.take();
            ids.add(id);
        }
        s.now += 1000;
        String open = s.duels.invite(BOB, TTT, "", null).orElseThrow();
        for (int i = 0; i < 20; i++) s.duels.tick();
        assertEquals(Duels.FINISHED_MAX + 1, s.duels.all().size());
        assertTrue(s.duels.get(ids.get(2)).isEmpty());
        assertTrue(s.duels.get(ids.get(3)).isPresent());
        assertTrue(s.duels.get(open).isPresent());
    }

    @Test void theGameOnScreenIsNotNotifiedAbout() {
        String id = started();
        int before = p.b.notified().size();
        b().setOpenDuel(id);
        play(id, 4);
        assertEquals(before, p.b.notified().size());
        assertTrue(b().move(id, "0"));
        p.pump();
        b().setOpenDuel(null);
        assertTrue(a().move(id, "3"));
        p.pump();
        assertEquals("Your move in Tic-Tac-Toe with Alice", p.b.notified().getLast());
        assertEquals(before + 1, p.b.notified().size());
        assertEquals("messages", p.b.h.notifications.all().getFirst().appId());
        assertEquals("Alice", p.b.h.notifications.all().getFirst().title());
    }

    @Test void myOwnStepsAreNotNotified() {
        String id = started();
        int before = p.a.notified().size();
        assertTrue(a().move(id, "4"));
        a().resign(id);
        assertEquals(before, p.a.notified().size());
    }

    @Test void withOnlineFeaturesOffThereAreNoGamesAndNothingCanBeDone() {
        String id = started();
        p.a.h.settings = p.a.h.settings.withOnlineConsent(false);
        assertTrue(a().all().isEmpty());
        assertTrue(a().forPeer(BOB).isEmpty());
        assertTrue(a().get(id).isEmpty());
        assertFalse(a().canInvite(BOB, TTT));
        assertFalse(a().move(id, "4"));
        a().resign(id);
        a().retry(id);
        assertFalse(a().receive(BOB, 0, card(id, DuelOp.RESIGN, 2, "")), "nowhere to keep it: not acknowledged");
        p.a.h.settings = p.a.h.settings.withOnlineConsent(true);
        assertEquals(Status.ACTIVE, p.a.game(id).status());
        assertEquals(".........", board(p.a.game(id)));
    }

    private String guessing(String aliceSecret, String aliceCommit, String bobSecret) {
        undo.add(TestKinds.register(DuelKind.BOATS, "Guess", new GuessGame(), () -> null));
        assertTrue(a().invite(BOB, DuelKind.BOATS, "", aliceSecret).isEmpty(), "set-up data is needed");
        String id = a().invite(BOB, DuelKind.BOATS, aliceCommit, aliceSecret).orElseThrow();
        p.pump();
        assertFalse(b().accept(id, "", bobSecret));
        assertTrue(b().accept(id, GuessGame.commit(bobSecret), bobSecret));
        p.pump();
        return id;
    }

    @Test void aGameWithSecretsIsPlayedAndBothRevealWithoutThePlayers() {
        String id = guessing("3", GuessGame.commit("3"), "8");
        assertTrue(a().move(id, "8"));
        p.pump();
        assertTrue(b().move(id, "1"));
        p.pump();
        assertEquals("MOVE 3 1y", told(p.b.taken.getLast()));
        assertTrue(a().move(id, "0"));
        p.pump();
        assertEquals("MOVE 4 0n", told(p.a.taken.getLast()));
        assertBoth(id, Status.ACTIVE, Status.ACTIVE);
        assertTrue(b().move(id, "3"));
        p.pump();
        assertEquals("REVEAL 6 3", told(p.a.taken.getLast()));
        assertEquals("REVEAL 7 8", told(p.b.taken.getLast()));
        assertBoth(id, Status.DRAW, Status.DRAW);
        assertEquals("Guess with Bob ended in a draw", p.a.notified().getLast());
    }

    @Test void aSecretThatDoesNotMatchItsCommitmentEndsVoidOnBothPhones() {
        String id = guessing("5", GuessGame.commit("3"), "8");
        assertTrue(a().move(id, "1"));
        p.pump();
        assertTrue(b().move(id, "1"));
        p.pump();
        assertTrue(a().move(id, "2"));
        p.pump();
        assertTrue(b().move(id, "2"));
        p.pump();
        assertBoth(id, Status.VOID, Status.VOID);
        assertEquals(DuelOp.REVEAL, p.a.taken.getLast().op(), "the reveal itself went out");
        assertEquals(DuelOp.MOVE, p.b.taken.getLast().op(), "and the rules settled it: no void had to be sent");
        assertEquals("Guess with Alice is void", p.b.notified().getLast());
    }

    @Test void theSecretSurvivesClosingThePhoneAndIsNeverSentBeforeItIsOwed() {
        String id = guessing("3", GuessGame.commit("3"), "8");
        p.restart(p.a);
        p.restart(p.b);
        assertTrue(a().move(id, "8"));
        p.pump();
        assertTrue(b().move(id, "3"));
        p.pump();
        assertEquals("MOVE 3 3y", told(p.b.taken.getLast()), "Bob's answer still comes from his secret");
        assertEquals(List.of("INVITE 0 c1", "MOVE 2 8-"), p.a.taken.stream().map(DuelsTest::told).toList());
    }

    @Test void aRevealThatCouldNotBeSavedWhenItFellDueIsMadeLaterWithoutARestart() throws IOException {
        boolean[] armed = {false};
        undo.add(TestKinds.register(DuelKind.BOATS, "Guess", new GuessGame() {
            @Override public Optional<String> reveal(State s, int side, String secret) {
                Optional<String> owed = super.reveal(s, side, secret);
                if (armed[0] && side == 0 && owed.isPresent()) {
                    try {
                        breakDisk(p.a);
                    } catch (IOException e) {
                        throw new java.io.UncheckedIOException(e);
                    }
                    armed[0] = false;
                }
                return owed;
            }
        }, () -> null));
        String id = a().invite(BOB, DuelKind.BOATS, GuessGame.commit("3"), "3").orElseThrow();
        p.pump();
        assertTrue(b().accept(id, GuessGame.commit("8"), "8"));
        p.pump();
        for (String guess : List.of("8", "1", "0")) {
            assertTrue((p.a.game(id).myTurn() ? a() : b()).move(id, guess));
            p.pump();
        }
        armed[0] = true;
        assertTrue(b().move(id, "3"));
        p.pump();
        assertFalse(armed[0]);
        assertEquals(DuelOp.MOVE, p.a.taken.getLast().op(), "no reveal went out");
        assertBoth(id, Status.ACTIVE, Status.ACTIVE);
        mendDisk(p.a);
        p.a.h.tick(20);
        p.pump();
        assertEquals("REVEAL 6 3", told(p.a.taken.getLast()));
        assertBoth(id, Status.DRAW, Status.DRAW);
    }

    @Test void aRevealOwedWhenThePhoneWasClosedIsMadeWhenItOpens() {
        String id = guessing("3", GuessGame.commit("3"), "8");
        for (String guess : List.of("8", "1", "0")) {
            assertTrue((p.a.game(id).myTurn() ? a() : b()).move(id, guess));
            p.pump();
        }
        p.a.held = true;
        assertTrue(b().move(id, "3"));
        p.b.held = true;
        p.pump();
        p.restart(p.a);
        hold(false);
        p.pump();
        assertBoth(id, Status.DRAW, Status.DRAW);
    }

    private static final class Solo {
        final Path dir;
        final List<Card.Duel> sent = new ArrayList<>();
        final List<Consumer<Boolean>> waiting = new ArrayList<>();
        boolean friendly = true;
        Consumer<Card.Duel> onSend = c -> { };
        long now = 1_000_000;
        final Duels duels;

        Solo(Path dir) {
            this.dir = dir;
            duels = new Duels((to, card, accepted) -> {
                onSend.accept((Card.Duel) card);
                sent.add((Card.Duel) card);
                if (accepted != null) waiting.add(accepted);
            }, u -> friendly, u -> Optional.of("Friend"), new NotificationCenter(() -> false), () -> now,
                    () -> true);
            duels.bind(dir);
        }

        void take() {
            while (!waiting.isEmpty()) waiting.remove(0).accept(true);
        }

        void refuse() {
            while (!waiting.isEmpty()) waiting.remove(0).accept(false);
        }
    }

    private String endless(Solo s, int steps) {
        undo.add(TestKinds.register(DuelKind.BOATS, "Endless", new Endless(), () -> null));
        String id = s.duels.invite(BOB, DuelKind.BOATS, "", null).orElseThrow();
        s.take();
        assertTrue(s.duels.receive(BOB, 0, new Card.Duel(id, DuelKind.BOATS, DuelOp.ACCEPT, 1, "")));
        for (int seq = 2; seq < steps; seq++) {
            if (seq % 2 == 0) {
                assertTrue(s.duels.move(id, "m"), "seq " + seq);
                s.take();
            } else {
                assertTrue(s.duels.receive(BOB, 0, new Card.Duel(id, DuelKind.BOATS, DuelOp.MOVE, seq, "m")));
            }
        }
        return id;
    }

    @Test void aGameThatUsesUpItsStepNumbersEndsInADraw() {
        Solo s = new Solo(dir.resolve("solo"));
        String id = endless(s, Limits.DUEL_SEQ_MAX - 1);
        assertEquals(Status.ACTIVE, s.duels.get(id).orElseThrow().status());
        assertTrue(s.duels.receive(BOB, 0, new Card.Duel(id, DuelKind.BOATS, DuelOp.MOVE, Limits.DUEL_SEQ_MAX - 1, "m")));
        DuelView v = s.duels.get(id).orElseThrow();
        assertEquals(Status.DRAW, v.status());
        assertFalse(v.myTurn());
        int sent = s.sent.size();
        assertFalse(s.duels.move(id, "m"));
        s.duels.resign(id);
        assertTrue(s.duels.receive(BOB, 0, new Card.Duel(id, DuelKind.BOATS, DuelOp.MOVE, Limits.DUEL_SEQ_MAX, "m")));
        assertTrue(s.duels.receive(BOB, 0, new Card.Duel(id, DuelKind.BOATS, DuelOp.REVEAL, Limits.DUEL_SEQ_MAX, "m")));
        assertEquals(sent, s.sent.size());
        assertEquals(Status.DRAW, s.duels.get(id).orElseThrow().status());
        assertTrue(s.duels.canInvite(BOB, DuelKind.BOATS), "it is over: the kind is free");
        Solo again = new Solo(dir.resolve("solo"));
        assertEquals(Status.DRAW, again.duels.get(id).orElseThrow().status());
    }

    @Test void aGameMadeVoidAtItsLastNumbersIsStillSentAndReadBack() {
        Solo s = new Solo(dir.resolve("solo"));
        String id = endless(s, Limits.DUEL_SEQ_MAX - 1);
        assertTrue(s.duels.receive(BOB, 0, new Card.Duel(id, DuelKind.BOATS, DuelOp.DECLINE, Limits.DUEL_SEQ_MAX - 1, "")));
        assertEquals(Status.VOID, s.duels.get(id).orElseThrow().status());
        assertEquals(new Card.Duel(id, DuelKind.BOATS, DuelOp.RESIGN, Limits.DUEL_SEQ_MAX - 1, Duels.VOID), s.sent.getLast());
        Solo again = new Solo(dir.resolve("solo"));
        assertEquals(Status.VOID, again.duels.get(id).orElseThrow().status());
    }

    @Test void aStepWhoseCardWouldBeTooLongIsRefusedBeforeItIsMade() {
        Solo s = new Solo(dir.resolve("solo"));
        String id = endless(s, 2);
        String heavy = "\u0001".repeat(Limits.DUEL_DATA_MAX);
        int sent = s.sent.size();
        assertFalse(s.duels.move(id, heavy));
        assertEquals(sent, s.sent.size());
        DuelView v = s.duels.get(id).orElseThrow();
        assertTrue(v.myTurn());
        assertFalse(v.unsent());
        assertTrue(s.duels.move(id, "m"), "the game goes on");
    }

    @Test void afterAStepCouldNotBeSavedWhatFollowsItWaitsInsteadOfMakingTheGameVoid() throws IOException {
        String id = started();
        breakDisk(p.b);
        int acks = p.acks(p.b);
        assertTrue(a().move(id, "4"));
        p.pump();
        mendDisk(p.b);
        p.forge(p.b, card(id, DuelOp.MOVE, 4, "8"));
        assertEquals(acks, p.acks(p.b), "not acknowledged: it comes again too");
        assertEquals(Status.ACTIVE, p.b.game(id).status());
        p.pump();
        assertTrue(p.b.taken.stream().noneMatch(c -> c.op() == DuelOp.RESIGN), "nothing was made void");
        p.forge(p.b, card(id, DuelOp.MOVE, 2, "4"));
        assertEquals(acks + 1, p.acks(p.b));
        assertEquals("....X....", board(p.b.game(id)));
        p.forge(p.b, card(id, DuelOp.MOVE, 6, "8"));
        assertEquals(Status.VOID, p.b.game(id).status());
    }

    @Test void aGameThatEndedWhileAStepWasWaitedForTakesWhatComesAfterwards() throws IOException {
        String id = started();
        breakDisk(p.b);
        int acks = p.acks(p.b);
        assertTrue(a().move(id, "4"));
        p.pump();
        assertEquals(acks, p.acks(p.b));
        mendDisk(p.b);
        b().resign(id);
        assertEquals(Status.LOST, p.b.game(id).status());
        p.forge(p.b, card(id, DuelOp.MOVE, 2, "4"));
        p.forge(p.b, card(id, DuelOp.MOVE, 4, "8"));
        p.forge(p.b, card(id, DuelOp.MOVE, 9, "?"));
        assertEquals(acks + 3, p.acks(p.b), "all taken: nothing is asked for again and again");
        assertEquals(Status.LOST, p.b.game(id).status());
        assertEquals(".........", board(p.b.game(id)));
    }

    @Test void aSecretIsInNoCardEitherPhoneEverSends() {
        String mine = "s3cr3t-of-Alice-K9", theirs = "s3cr3t-of-Bob-Q7";
        undo.add(TestKinds.register(DuelKind.BOATS, "Versioned", new Versioned(), () -> null));
        String id = a().invite(BOB, DuelKind.BOATS, "", mine).orElseThrow();
        p.pump();
        assertTrue(b().accept(id, "", theirs));
        p.pump();
        assertTrue(a().move(id, "m"));
        p.pump();
        p.restart(p.a);
        assertEquals(Optional.of(mine), p.a.game(id).mySecret());
        assertTrue(b().move(id, "m"));
        p.pump();
        a().resign(id);
        p.pump();
        List<Card.Duel> all = new ArrayList<>(p.a.taken);
        all.addAll(p.b.taken);
        assertTrue(all.size() >= 5);
        for (Card.Duel c : all) {
            String text = com.elongatedorange.ophone.protocol.Cards.encode(c) + " " + c;
            assertFalse(text.contains("s3cr3t") || text.contains("K9") || text.contains("Q7"), text);
        }
        assertFalse(p.a.game(id).toString().contains("s3cr3t"));
        assertFalse(p.b.game(id).toString().contains("s3cr3t"));
    }

    @Test void whatFollowsAnInvitationThatCouldNotBeSavedWaitsForItToComeAgain() throws IOException {
        breakDisk(p.b);
        int acks = p.acks(p.b);
        String id = a().invite(BOB, TTT, "", null).orElseThrow();
        p.pump();
        assertTrue(b().all().isEmpty());
        mendDisk(p.b);
        a().decline(id);
        p.pump();
        assertEquals(acks, p.acks(p.b), "neither was acknowledged");
        p.forge(p.b, card(id, DuelOp.INVITE, 0, ""));
        p.forge(p.b, card(id, DuelOp.DECLINE, 1, ""));
        assertEquals(acks + 2, p.acks(p.b));
        assertEquals(Status.DECLINED, p.b.game(id).status());
    }

    @Test void aSavedGameThatNoLongerPlaysThroughIsVoidAndThePlayerIsToldOnce() throws IOException {
        String id = started();
        play(id, 4, 0);
        String second = b().invite(ALICE, TTT, "", null).map(x -> x).orElse(null);
        assertNull(second, "one of a kind");
        Path file = p.a.accountDir().resolve(DuelStore.FILE);
        String json = Files.readString(file);
        assertTrue(json.contains("\"data\":\"0\""), json);
        Files.writeString(file, json.replace("\"data\":\"0\"", "\"data\":\"4\""));
        p.restart(p.a);
        DuelView v = p.a.game(id);
        assertEquals(Status.VOID, v.status(), "still there, not vanished");
        assertEquals("....X....", board(v), "what did play is shown");
        assertEquals(1, p.a.notified().stream().filter(Duels.BROKEN::equals).count());
        p.pump();
        assertEquals("RESIGN 3 void", told(p.a.taken.getLast()));
        assertEquals(Status.VOID, p.b.game(id).status(), "and the other phone is not left waiting");
        p.restart(p.a);
        assertEquals(Status.VOID, p.a.game(id).status());
        assertEquals(0, p.a.notified().stream().filter(Duels.BROKEN::equals).count(), "said once");
    }

    @Test void aFinishedGameWithAStepTheFriendHasNotHadIsNotForgotten() {
        String id = started();
        p.a.refused = true;
        a().resign(id);
        p.pump();
        assertTrue(p.a.game(id).unsent());
        p.a.h.nowMillis += Duels.FINISHED_TTL + 1;
        p.a.h.tick(20);
        assertEquals(Status.LOST, p.a.game(id).status(), "Bob still waits for it");
        p.a.refused = false;
        a().retry(id);
        p.pump();
        assertEquals(Status.WON, p.b.game(id).status());
        p.a.h.tick(20);
        assertTrue(a().get(id).isEmpty(), "sent: now it is old and goes");
    }

    @Test void aFinishedGameWithAnUnsentStepForSomeoneWhoIsNoLongerAFriendIsForgotten() {
        String id = started();
        p.a.refused = true;
        a().resign(id);
        p.pump();
        p.friends(p.a, false);
        p.a.h.nowMillis += Duels.FINISHED_TTL + 1;
        p.a.h.tick(20);
        assertTrue(a().get(id).isEmpty());
    }

    @Test void myOwnSecretIsOnTheViewForMyBoardAlsoAfterARestartAndNowhereElse() {
        undo.add(TestKinds.register(DuelKind.BOATS, "Guess", new GuessGame(), () -> null));
        String id = a().invite(BOB, DuelKind.BOATS, GuessGame.commit("3"), "3").orElseThrow();
        p.pump();
        assertEquals(Optional.of("3"), p.a.game(id).mySecret());
        assertEquals(Optional.empty(), p.b.game(id).mySecret(), "Bob has not set up, and never has Alice's");
        assertTrue(b().accept(id, GuessGame.commit("8"), "8"));
        p.pump();
        assertEquals(Optional.of("8"), p.b.game(id).mySecret());
        p.restart(p.a);
        DuelView v = p.a.game(id);
        assertEquals(Optional.of("3"), v.mySecret(), "read back from this phone's file");
        assertFalse(v.toString().contains("Optional[3]") || v.toString().contains("mySecret=3"), v.toString());
        assertTrue(v.toString().contains("mySecret=<kept>"), v.toString());
        for (Card.Duel c : p.a.taken) assertFalse(c.data().equals("3"), "never in a card before the reveal");
        a().resign(id);
        p.pump();
        String plain = started();
        assertEquals(Optional.empty(), p.a.game(plain).mySecret());
        assertTrue(p.a.game(plain).toString().contains("mySecret=<none>"));
    }

    private static final class Versioned implements DuelRules<Integer> {
        final Endless game = new Endless();

        @Override public String fixedSetup() { return "rules-2"; }

        @Override public boolean setupOk(String data) { return data.equals("rules-2"); }

        @Override public Integer start(String inviteData, String acceptData) { return 0; }

        @Override public Optional<Integer> apply(Integer state, int side, DuelOp op, String data) {
            return game.apply(state, side, op, data);
        }

        @Override public int turn(Integer state) { return game.turn(state); }

        @Override public Result result(Integer state) { return Result.ONGOING; }
    }

    @Test void aKindWithoutASetUpScreenCarriesItsFixedDataInTheInvitationAndTheAcceptance() {
        undo.add(TestKinds.register(DuelKind.BOATS, "Versioned", new Versioned(), () -> null));
        String id = a().invite(BOB, DuelKind.BOATS, "", null).orElseThrow();
        p.pump();
        assertEquals("rules-2", p.a.taken.getLast().data());
        assertEquals(Status.INVITED_BY_PEER, p.b.game(id).status());
        assertTrue(b().accept(id, null, null));
        p.pump();
        assertEquals("ACCEPT 1 rules-2", told(p.b.taken.getLast()));
        assertBoth(id, Status.ACTIVE, Status.ACTIVE);
        a().resign(id);
        p.pump();
        int sent = p.b.taken.size();
        p.forge(p.b, new Card.Duel("older", DuelKind.BOATS, DuelOp.INVITE, 0, ""));
        p.forge(p.b, new Card.Duel("other", DuelKind.BOATS, DuelOp.INVITE, 0, "rules-1"));
        p.pump();
        assertEquals(1, b().all().size());
        assertEquals(sent + 1, p.b.taken.size(), "one answer a minute");
        assertEquals("DECLINE 1", told(p.b.taken.getLast()));
        assertEquals("older", p.b.taken.getLast().duelId());
        String again = a().invite(BOB, DuelKind.BOATS, "", null).orElseThrow();
        p.pump();
        p.forge(p.a, new Card.Duel(again, DuelKind.BOATS, DuelOp.ACCEPT, 1, "rules-1"));
        assertEquals(Status.VOID, p.a.game(again).status());
    }

    @Test void aKindWithNoFixedDataInvitesAndAcceptsWithNoneAsBefore() {
        String id = started();
        assertEquals("", p.a.taken.getFirst().data());
        assertEquals("", p.b.taken.getFirst().data());
        assertEquals(Status.ACTIVE, p.a.game(id).status());
    }

    private static final class Endless implements DuelRules<Integer> {
        @Override public Integer start(String inviteData, String acceptData) { return 0; }

        @Override public Optional<Integer> apply(Integer state, int side, DuelOp op, String data) {
            return op == DuelOp.MOVE && state % 2 == side ? Optional.of(state + 1) : Optional.empty();
        }

        @Override public int turn(Integer state) { return state % 2; }

        @Override public Result result(Integer state) { return Result.ONGOING; }
    }
}
