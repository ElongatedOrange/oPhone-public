package com.elongatedorange.ophone.core.apps.duel;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.elongatedorange.ophone.core.duel.DuelPair;
import com.elongatedorange.ophone.core.duel.DuelView;
import com.elongatedorange.ophone.core.duel.DuelView.Status;
import com.elongatedorange.ophone.core.duel.Duels;
import com.elongatedorange.ophone.core.duel.GuessGame;
import com.elongatedorange.ophone.core.duel.TestKinds;
import com.elongatedorange.ophone.core.testing.RecordingCanvas;
import com.elongatedorange.ophone.core.ui.Canvas;
import com.elongatedorange.ophone.protocol.DuelKind;
import com.elongatedorange.ophone.protocol.DuelOp;
import java.nio.file.Path;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.api.io.TempDir;

@Timeout(value = 120, threadMode = Timeout.ThreadMode.SEPARATE_THREAD)
class DuelScreenTest {
    static final DuelKind KIND = DuelKind.BOATS;

    static final class PickThree implements DuelSetup {
        boolean ready, broken;
        int draws;

        @Override public void draw(Canvas c) {
            if (broken) throw new IllegalStateException("set-up");
            draws++;
            c.fillRect(DuelScreen.BOARD_X, DuelScreen.BOARD_Y, 10, 10, 0xFF123456);
        }

        @Override public boolean onTap(float x, float y) {
            if (broken) throw new IllegalStateException("set-up");
            if (y < DuelScreen.BOARD_Y || y >= DuelScreen.BOARD_Y + DuelScreen.BOARD_H) return false;
            ready = true;
            return true;
        }

        @Override public Optional<String> data() {
            if (broken) throw new IllegalStateException("set-up");
            return ready ? Optional.of(GuessGame.commit("3")) : Optional.empty();
        }

        @Override public Optional<String> secret() {
            return Optional.of("3");
        }
    }

    static final class GuessBoard implements DuelBoard {
        String next;
        boolean broken, brokenSetup, noSetup, readySetup, plain;
        PickThree made;

        @Override public void draw(Canvas c, DuelView v, float x, float y, float w, float h) {
            if (broken) throw new IllegalStateException("board");
            c.fillRect(x, y, w, h, 0xFF654321);
        }

        @Override public void drawMini(Canvas c, DuelView v, float x, float y, float size) { }

        @Override public String onTap(DuelView v, float x, float y) {
            if (broken) throw new IllegalStateException("board");
            return next;
        }

        @Override public DuelSetup setup() {
            if (noSetup) throw new IllegalStateException("board");
            if (plain) return null;
            made = new PickThree();
            made.broken = brokenSetup;
            made.ready = readySetup;
            return made;
        }
    }

    @TempDir Path dir;
    DuelPair p;
    Runnable undo;
    final GuessBoard board = new GuessBoard();
    DuelScreen.Host host;
    int couldNotStart;

    @BeforeEach
    void setUp() {
        p = new DuelPair(dir);
        undo = TestKinds.register(KIND, "Guess", new GuessGame(), () -> board);
        host = new DuelScreen.Host() {
            @Override public Duels duels() { return p.a.duels(); }

            @Override public String name(UUID peer) { return "Bob"; }

            @Override public void couldNotStart() { couldNotStart++; }
        };
    }

    @AfterEach
    void tearDown() {
        undo.run();
    }

    private static RecordingCanvas draw(DuelScreen s) {
        RecordingCanvas c = new RecordingCanvas();
        s.draw(c);
        return c;
    }

    private static boolean shows(DuelScreen s, String text) {
        return draw(s).calls().stream().anyMatch(call -> call.startsWith("text(" + text + ", "));
    }

    @Test void aKindWithASetUpShowsItFirstAndInvitesOnlyWhenItIsReady() {
        DuelScreen s = DuelScreen.invite(host, board, DuelPair.BOB, KIND);
        assertNotNull(s);
        assertTrue(s.settingUp());
        assertNull(s.duelId());
        assertTrue(shows(s, "Guess"));
        assertTrue(draw(s).calls().stream().anyMatch(c -> c.endsWith(", " + 0xFF123456 + ")")), "the set-up draws");
        assertFalse(draw(s).calls().stream().anyMatch(c -> c.endsWith(", " + 0xFF654321 + ")")), "not the board");
        assertTrue(p.a.duels().all().isEmpty());
        assertFalse(s.onTap(180, 700), "not the set-up's");
        assertTrue(p.a.duels().all().isEmpty());

        assertTrue(s.onTap(180, 300));
        assertFalse(s.settingUp());
        DuelView v = p.a.game(s.duelId());
        assertEquals(Status.INVITED_BY_ME, v.status());
        p.pump();
        assertEquals("c1", p.a.taken.getFirst().data());
        assertTrue(draw(s).calls().stream().anyMatch(c -> c.endsWith(", " + 0xFF654321 + ")")), "now the board");
        assertTrue(shows(s, "You invited Bob"));
        assertFalse(s.closed());
    }

    @Test void leavingTheSetUpOfAnInvitationSendsNothing() {
        DuelScreen s = DuelScreen.invite(host, board, DuelPair.BOB, KIND);
        assertTrue(s.abandonSetup());
        assertTrue(s.closed());
        assertTrue(p.a.duels().all().isEmpty());
        assertEquals(0, p.pump());
    }

    @Test void acceptingAKindWithASetUpGoesThroughItAndKeepsTheSecret() {
        String id = p.b.duels().invite(DuelPair.ALICE, KIND, GuessGame.commit("8"), "8").orElseThrow();
        p.pump();
        DuelScreen s = DuelScreen.play(host, id);
        draw(s);
        assertTrue(s.onTap(s.buttonCentre(DuelScreen.ACCEPT)[0], s.buttonCentre(DuelScreen.ACCEPT)[1]));
        assertTrue(s.settingUp());
        assertEquals(Status.INVITED_BY_PEER, p.a.game(id).status(), "not accepted yet");
        assertTrue(s.abandonSetup());
        assertFalse(s.closed());
        assertEquals(Status.INVITED_BY_PEER, p.a.game(id).status());
        draw(s);
        assertTrue(s.onTap(s.buttonCentre(DuelScreen.ACCEPT)[0], s.buttonCentre(DuelScreen.ACCEPT)[1]));
        assertTrue(s.onTap(180, 300));
        assertFalse(s.settingUp());
        assertEquals(Status.ACTIVE, p.a.game(id).status());
        p.pump();
        assertEquals("ACCEPT c1", p.a.taken.getLast().op() + " " + p.a.taken.getLast().data());
        assertTrue(p.b.duels().move(id, "3"));
        p.pump();
        board.next = "5";
        draw(s);
        assertTrue(s.onTap(180, 300));
        p.pump();
        assertEquals("5y", p.a.taken.getLast().data());
        assertEquals(DuelOp.MOVE, p.a.taken.getLast().op());
    }

    @Test void theStaticAcceptOpensTheSetUpForSuchAKind() {
        String id = p.b.duels().invite(DuelPair.ALICE, KIND, GuessGame.commit("8"), "8").orElseThrow();
        p.pump();
        DuelScreen s = DuelScreen.accept(host, id);
        assertNotNull(s);
        assertTrue(s.settingUp());
        assertEquals(id, s.duelId());
        assertNull(DuelScreen.accept(host, "no-such-game"));
        assertNull(DuelScreen.play(host, "no-such-game"));
    }

    @Test void aSetUpWhoseInvitationWasTakenBackGivesWayToTheGame() {
        String id = p.b.duels().invite(DuelPair.ALICE, KIND, GuessGame.commit("8"), "8").orElseThrow();
        p.pump();
        DuelScreen s = DuelScreen.accept(host, id);
        p.b.duels().resign(id);
        p.pump();
        assertTrue(shows(s, "Declined"));
        assertFalse(s.settingUp());
        assertFalse(s.onTap(180, 300) && p.a.game(id).status() != Status.DECLINED);
    }

    @Test void anInvitationThatCannotBeStartedSaysSoAndIsTriedAgainOnTheNextTap() {
        DuelScreen s = DuelScreen.invite(host, board, DuelPair.BOB, KIND);
        p.friends(p.a, false);
        assertTrue(s.onTap(180, 300));
        assertTrue(s.settingUp());
        assertTrue(shows(s, DuelScreen.COULD_NOT_START));
        assertTrue(p.a.duels().all().isEmpty());
        p.friends(p.a, true);
        assertTrue(s.onTap(180, 300));
        assertFalse(s.settingUp());
        assertEquals(1, p.a.duels().all().size());
    }

    @Test void aBoardsMoveIsOnlySentWhenItIsMyTurn() {
        String id = p.b.duels().invite(DuelPair.ALICE, KIND, GuessGame.commit("8"), "8").orElseThrow();
        p.pump();
        assertTrue(p.a.duels().accept(id, GuessGame.commit("3"), "3"));
        p.pump();
        DuelScreen s = DuelScreen.play(host, id);
        board.next = "5";
        DuelScreen own = new DuelScreen(host, board, DuelPair.BOB, KIND, id, null);
        draw(own);
        int sent = p.a.taken.size();
        assertTrue(own.onTap(180, 300));
        p.pump();
        assertEquals(sent, p.a.taken.size());
        assertNotNull(s);
    }

    private String accepted() {
        String id = p.b.duels().invite(DuelPair.ALICE, KIND, GuessGame.commit("8"), "8").orElseThrow();
        p.pump();
        assertTrue(p.a.duels().accept(id, GuessGame.commit("3"), "3"));
        p.pump();
        return id;
    }

    @Test void aBoardThatThrowsLeavesAPlaceholderAndTheRestOfTheScreenWorks() {
        String id = accepted();
        DuelScreen s = new DuelScreen(host, board, DuelPair.BOB, KIND, id, null);
        board.broken = true;
        assertTrue(shows(s, DuelScreen.CANT_SHOW));
        assertTrue(shows(s, "Guess"));
        assertTrue(shows(s, "Waiting for Bob"));
        assertTrue(s.onTap(180, 300), "a tap on the board that throws is swallowed");
        assertEquals(Status.ACTIVE, p.a.game(id).status());
        float[] resign = s.buttonCentre(DuelScreen.RESIGN);
        assertTrue(s.onTap(resign[0], resign[1]));
        draw(s);
        assertTrue(s.onTap(resign[0], resign[1]));
        assertEquals(Status.LOST, p.a.game(id).status());
        board.broken = false;
        assertFalse(shows(s, DuelScreen.CANT_SHOW));
    }

    @Test void aSetUpThatThrowsLeavesAPlaceholderAndSendsNothing() {
        board.brokenSetup = true;
        DuelScreen s = DuelScreen.invite(host, board, DuelPair.BOB, KIND);
        assertNotNull(s);
        assertTrue(shows(s, DuelScreen.CANT_SHOW));
        assertTrue(s.onTap(180, 300));
        assertTrue(shows(s, DuelScreen.COULD_NOT_START));
        assertTrue(p.a.duels().all().isEmpty());
        assertTrue(s.abandonSetup());
        assertTrue(s.closed());
    }

    @Test void aBoardThatCannotSayHowItsGameStartsStartsNothing() {
        board.noSetup = true;
        assertNull(DuelScreen.invite(host, board, DuelPair.BOB, KIND));
        assertTrue(p.a.duels().all().isEmpty());
        String id = p.b.duels().invite(DuelPair.ALICE, KIND, GuessGame.commit("8"), "8").orElseThrow();
        p.pump();
        assertNull(DuelScreen.accept(host, board, p.a.game(id)));
        DuelScreen s = new DuelScreen(host, board, DuelPair.BOB, KIND, id, null);
        draw(s);
        float[] accept = s.buttonCentre(DuelScreen.ACCEPT);
        assertTrue(s.onTap(accept[0], accept[1]));
        assertFalse(s.settingUp());
        assertEquals(Status.INVITED_BY_PEER, p.a.game(id).status());
    }

    @Test void aKindWhoseBoardCannotBeMadeHasNoScreen() {
        undo.run();
        undo = TestKinds.register(KIND, "Guess", new GuessGame(), () -> {
            throw new IllegalStateException("no board");
        });
        String id = p.b.duels().invite(DuelPair.ALICE, KIND, GuessGame.commit("8"), "8").orElseThrow();
        p.pump();
        assertNull(DuelScreen.play(host, id));
        assertNull(DuelScreen.accept(host, id));
        assertNull(DuelScreen.invite(host, DuelPair.BOB, KIND));
        assertEquals(1, p.a.duels().all().size());
    }

    @Test void aSetUpThatIsReadyIsOnlySentByATapNeverByADraw() {
        board.readySetup = true;
        DuelScreen s = DuelScreen.invite(host, board, DuelPair.BOB, KIND);
        for (int i = 0; i < 5; i++) draw(s);
        assertTrue(s.settingUp());
        assertTrue(p.a.duels().all().isEmpty());
        assertEquals(0, p.pump());
        s.onTap(180, 700);
        assertFalse(s.settingUp());
        assertEquals(1, p.a.duels().all().size());
    }

    @Test void aMoveThatIsRefusedIsSaidUntilTheNextTap() {
        String id = accepted();
        assertTrue(p.b.duels().move(id, "3"));
        p.pump();
        DuelScreen s = new DuelScreen(host, board, DuelPair.BOB, KIND, id, null);
        assertTrue(p.a.game(id).myTurn());
        board.next = "not a guess";
        draw(s);
        int sent = p.a.taken.size();
        assertTrue(s.onTap(180, 300));
        p.pump();
        assertEquals(sent, p.a.taken.size());
        assertTrue(shows(s, DuelScreen.MOVE_FAILED));
        board.next = null;
        assertTrue(s.onTap(180, 300));
        assertFalse(shows(s, DuelScreen.MOVE_FAILED));
        assertTrue(shows(s, "Your move"));
    }

    @Test void anInvitationWithNoSetUpThatCannotBeMadeIsReportedToTheThread() {
        board.plain = true;
        assertNull(DuelScreen.invite(host, board, DuelPair.BOB, KIND));
        assertEquals(1, couldNotStart);
        assertTrue(p.a.duels().all().isEmpty());
        board.plain = false;
        board.noSetup = true;
        assertNull(DuelScreen.invite(host, board, DuelPair.BOB, KIND));
        assertEquals(2, couldNotStart);
    }

    @Test void anAcceptanceWithNoSetUpThatCannotBeMadeIsReportedOrShown() {
        String id = p.b.duels().invite(DuelPair.ALICE, KIND, GuessGame.commit("8"), "8").orElseThrow();
        p.pump();
        board.plain = true;
        assertNull(DuelScreen.accept(host, id), "from the thread's card");
        assertEquals(1, couldNotStart);
        assertEquals(Status.INVITED_BY_PEER, p.a.game(id).status());
        DuelScreen s = DuelScreen.play(host, id);
        draw(s);
        float[] accept = s.buttonCentre(DuelScreen.ACCEPT);
        assertTrue(s.onTap(accept[0], accept[1]));
        assertEquals(Status.INVITED_BY_PEER, p.a.game(id).status());
        assertTrue(shows(s, DuelScreen.COULD_NOT_START));
        assertEquals(1, couldNotStart, "said on the screen, not twice");
        s.onTap(180, 130);
        assertFalse(shows(s, DuelScreen.COULD_NOT_START));
        assertTrue(shows(s, "Bob invited you"));
    }

    @Test void aStartThatWorksReportsNothing() {
        board.readySetup = true;
        DuelScreen s = DuelScreen.invite(host, board, DuelPair.BOB, KIND);
        s.onTap(180, 700);
        assertFalse(s.settingUp());
        assertEquals(0, couldNotStart);
    }
}
