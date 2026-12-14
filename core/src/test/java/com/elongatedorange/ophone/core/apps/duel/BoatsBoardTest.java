package com.elongatedorange.ophone.core.apps.duel;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.elongatedorange.ophone.core.duel.DuelView;
import com.elongatedorange.ophone.core.duel.DuelView.Status;
import com.elongatedorange.ophone.core.duel.boats.Boats;
import com.elongatedorange.ophone.core.duel.boats.BoatsState;
import com.elongatedorange.ophone.core.duel.boats.Fleet;
import com.elongatedorange.ophone.core.testing.RecordingCanvas;
import com.elongatedorange.ophone.protocol.DuelKind;
import com.elongatedorange.ophone.protocol.DuelOp;
import com.elongatedorange.ophone.core.duel.DuelPair;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class BoatsBoardTest {
    static final Fleet MINE = Fleet.parse("00h02h04h60v06h").orElseThrow();
    static final Fleet THEIRS = Fleet.parse("40v50v60v70v07h").orElseThrow();
    static final String SALT_SEEN = "000102030405060708090a0b0c0d0e0f", SALT_UNSEEN = "0f0e0d0c0b0a09080706050403020100",
            SALT_THEIRS = "aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa";

    final Boats rules = new Boats();
    final BoatsBoard board = new BoatsBoard();

    private BoatsState start(String mySalt) {
        return rules.start(Boats.commit(Boats.secret(mySalt, MINE)), Boats.commit(Boats.secret(SALT_THEIRS, THEIRS)));
    }

    private BoatsState played(String mySalt, int... squares) {
        BoatsState s = start(mySalt);
        for (int i = 0; i < squares.length; i++) {
            int side = i % 2;
            String secret = side == 0 ? Boats.secret(mySalt, MINE) : Boats.secret(SALT_THEIRS, THEIRS);
            String shot = "" + squares[i] % 8 + squares[i] / 8;
            s = rules.apply(s, side, DuelOp.MOVE, rules.compose(s, side, secret, shot)).orElseThrow();
        }
        return s;
    }

    private static DuelView view(BoatsState s, Status status, boolean myTurn) {
        return new DuelView("g", DuelKind.BOATS, new UUID(1, 2), 0, status, s, myTurn, 0, false);
    }

    private static DuelView view(BoatsState s, boolean myTurn) {
        return view(s, s == null ? Status.INVITED_BY_ME : Status.ACTIVE, myTurn);
    }

    private static DuelView withSecret(DuelView v, String secret) {
        return new DuelView(v.duelId(), v.kind(), v.peer(), v.mySide(), v.status(), v.state(), v.myTurn(), v.lastAt(),
                v.unsent(), Optional.ofNullable(secret));
    }

    private List<String> drawn(DuelView v) {
        RecordingCanvas c = new RecordingCanvas();
        board.draw(c, v, DuelScreen.BOARD_X, DuelScreen.BOARD_Y, DuelScreen.BOARD_W, DuelScreen.BOARD_H);
        return c.calls();
    }

    private static long coloured(List<String> calls, int argb) {
        return calls.stream().filter(s -> s.endsWith(", " + argb + ")")).count();
    }

    private static boolean says(List<String> calls, String text) {
        return calls.stream().anyMatch(s -> s.startsWith("text(" + text + ", "));
    }

    private static float bottom(List<String> calls) {
        float max = 0;
        for (String call : calls) {
            String[] a = call.substring(call.indexOf('(') + 1, call.length() - 1).split(", ");
            if (call.startsWith("fillRect(") || call.startsWith("fillRoundRect(")) {
                max = Math.max(max, Float.parseFloat(a[1]) + Float.parseFloat(a[3]));
                assertTrue(Float.parseFloat(a[0]) >= DuelScreen.BOARD_X - 0.01f, call);
                assertTrue(Float.parseFloat(a[0]) + Float.parseFloat(a[2]) <= DuelScreen.BOARD_X + DuelScreen.BOARD_W
                        + 0.01f, call);
                assertTrue(Float.parseFloat(a[1]) >= DuelScreen.BOARD_Y - 0.01f, call);
            } else if (call.startsWith("text(")) {
                max = Math.max(max, Float.parseFloat(a[a.length - 5]) + Float.parseFloat(a[a.length - 4]));
            }
        }
        return max;
    }

    @Test void twoPondsOfSixtyFourSquaresAreDrawnInsideTheBoxWithNoPicture() {
        List<String> calls = drawn(view(start(SALT_UNSEEN), true));
        assertEquals(2 * 64, coloured(calls, BoatsBoard.WATER) + coloured(calls, BoatsBoard.WATER_DEEP));
        assertTrue(says(calls, BoatsBoard.THEIRS) && says(calls, BoatsBoard.MINE));
        assertTrue(says(calls, BoatsBoard.THEIR_FLEET) && says(calls, BoatsBoard.MY_FLEET));
        assertTrue(says(calls, BoatsBoard.FIRE));
        assertFalse(calls.stream().anyMatch(s -> s.startsWith("image(")));
        assertTrue(bottom(calls) <= DuelScreen.BOARD_Y + DuelScreen.BOARD_H, "bottom " + bottom(calls));
        assertEquals(0, coloured(calls, BoatsBoard.FLAME) + coloured(calls, BoatsBoard.SPLASH));
    }

    @Test void aGameNotYetAcceptedIsTwoEmptyPondsAndTakesNoTap() {
        List<String> calls = drawn(view(null, false));
        assertEquals(2 * 64, coloured(calls, BoatsBoard.WATER) + coloured(calls, BoatsBoard.WATER_DEEP));
        assertEquals(0, coloured(calls, BoatsBoard.HULL) - 10, "only the ten small boats of the two tallies");
        assertNull(board.onTap(view(null, false), 180, 300));
        assertNull(board.onTap(null, 180, 300));
        board.draw(new RecordingCanvas(), null, 0, 0, 336, 470);
        board.drawMini(new RecordingCanvas(), null, 0, 0, 72);
        DuelView other = new DuelView("g", DuelKind.BOATS, new UUID(1, 2), 0, Status.ACTIVE, "not a pond", true, 0,
                false);
        assertEquals(calls.size(), drawn(other).size());
        assertNull(board.onTap(other, 180, 300));
    }

    @Test void aTapOnASquareNotYetShotFiresThereWhenItIsMyTurn() {
        DuelView mine = view(played(SALT_UNSEEN, 4, 0), true);
        drawn(mine);
        for (int square = 0; square < 64; square++) {
            float[] at = board.squareCentre(square);
            String want = square == 4 ? null : "" + square % 8 + square / 8;
            assertEquals(want, board.onTap(mine, at[0], at[1]), "square " + square);
            assertNull(board.onTap(view(played(SALT_UNSEEN, 4, 0), false), at[0], at[1]), "not my turn");
        }
        float[] first = board.squareCentre(0), last = board.squareCentre(63);
        assertNull(board.onTap(mine, first[0] - 20, first[1]), "left of the pond");
        assertNull(board.onTap(mine, last[0] + 20, last[1]));
        assertNull(board.onTap(mine, last[0], last[1] + 40), "my own pond is not shot at");
        assertNull(board.onTap(mine, Float.NaN, 1e9f));
        assertNull(new BoatsBoard().onTap(mine, first[0], first[1]), "not drawn yet");
        assertTrue(rules.apply((BoatsState) mine.state(), 0, DuelOp.MOVE, rules.compose((BoatsState) mine.state(), 0,
                Boats.secret(SALT_UNSEEN, MINE), board.onTap(mine, last[0], last[1]))).isPresent());
    }

    @Test void myShotsAreASplashOrAFlameAndASunkBoatIsDrawnWhole() {
        BoatsState s = played(SALT_UNSEEN, 7, 63, 15, 62, 0, 61, 5);
        List<String> calls = drawn(view(s, false));
        assertEquals(1 + 3, coloured(calls, BoatsBoard.SPLASH) > 0 ? 4 : 0);
        assertTrue(coloured(calls, BoatsBoard.FLAME) >= 2);
        assertEquals(1, coloured(calls, BoatsBoard.WRECK) - 1, "the sunk boat on their pond, and one in the tally");
        assertTrue(coloured(calls, BoatsBoard.AIMED) > 0, "my last shot is not answered yet");
        assertEquals(0, coloured(calls, BoatsBoard.HULL) - 9, "none of their boats afloat is shown");
        assertTrue(says(calls, "4 shots"));
        assertFalse(says(calls, BoatsBoard.FIRE));
    }

    @Test void myOwnBoatsAreDrawnFromTheSecretThisPhoneKeeps() {
        BoatsState s = played(SALT_SEEN, 7, 6);
        String secret = Boats.secret(SALT_SEEN, MINE);
        assertEquals(10, coloured(drawn(view(s, true)), BoatsBoard.HULL), "the tallies only: no secret, no boats");
        assertEquals(15, coloured(drawn(withSecret(view(s, true), secret)), BoatsBoard.HULL), "and my five boats");
        for (String bad : new String[] {"", "nonsense", SALT_SEEN + ":00h00h04h60v06h", SALT_SEEN + ":00h04h02h60v06h"}) {
            assertEquals(10, coloured(drawn(withSecret(view(s, true), bad)), BoatsBoard.HULL), bad);
        }
        assertTrue(coloured(drawn(view(s, true)), BoatsBoard.FLAME) >= 1);
        RecordingCanvas c = new RecordingCanvas();
        new BoatsBoard().draw(c, withSecret(view(s, true), secret), DuelScreen.BOARD_X, DuelScreen.BOARD_Y,
                DuelScreen.BOARD_W, DuelScreen.BOARD_H);
        assertEquals(15, coloured(c.calls(), BoatsBoard.HULL));
    }

    @Test void afterAPhoneWasClosedAndOpenedMidGameItsOwnBoatsAreStillOnItsPond(@TempDir Path dir) {
        DuelPair p = new DuelPair(dir);
        String mine = Boats.secret(SALT_SEEN, MINE), theirs = Boats.secret(SALT_THEIRS, THEIRS);
        String id = p.a.duels().invite(DuelPair.BOB, DuelKind.BOATS, Boats.commit(mine), mine).orElseThrow();
        p.pump();
        assertTrue(p.b.duels().accept(id, Boats.commit(theirs), theirs));
        p.pump();
        assertTrue(p.a.duels().move(id, "70"));
        p.pump();
        assertTrue(p.b.duels().move(id, "60"));
        p.pump();
        for (DuelPair.Side side : List.of(p.a, p.b)) {
            p.restart(side);
            DuelView v = side.game(id);
            assertEquals(Status.ACTIVE, v.status());
            List<String> calls = new ArrayList<>();
            RecordingCanvas c = new RecordingCanvas();
            new BoatsBoard().draw(c, v, DuelScreen.BOARD_X, DuelScreen.BOARD_Y, DuelScreen.BOARD_W, DuelScreen.BOARD_H);
            calls.addAll(c.calls());
            assertEquals(15, coloured(calls, BoatsBoard.HULL), side.name + "'s five boats and the two tallies");
            RecordingCanvas mini = new RecordingCanvas();
            new BoatsBoard().drawMini(mini, v, 0, 0, 72);
            assertEquals(0, coloured(mini.calls(), BoatsBoard.HULL), "never on the thread's small board");
        }
    }

    @Test void theSmallBoardIsTheirPondWithMyShotsAndNeverMyFleet() {
        RecordingCanvas c = new RecordingCanvas();
        board.drawMini(c, withSecret(view(played(SALT_SEEN, 7, 6, 0, 63), true), Boats.secret(SALT_SEEN, MINE)), 10, 20,
                72);
        assertTrue(c.calls().getFirst().startsWith("fillRoundRect(10.0, 20.0, 72.0, 72.0, "));
        assertEquals(64, coloured(c.calls(), BoatsBoard.WATER) + coloured(c.calls(), BoatsBoard.WATER_DEEP));
        assertEquals(0, coloured(c.calls(), BoatsBoard.HULL));
        assertTrue(coloured(c.calls(), BoatsBoard.FLAME) > 0 && coloured(c.calls(), BoatsBoard.SPLASH) > 0);
        assertFalse(c.calls().stream().anyMatch(s -> s.startsWith("text(") || s.startsWith("image(")));
        DuelView mine = view(start(SALT_UNSEEN), true);
        drawn(mine);
        float[] at = board.squareCentre(9);
        board.drawMini(c, mine, 10, 20, 72);
        assertEquals("11", board.onTap(mine, at[0], at[1]));
    }

    private BoatsState finished(boolean honest) {
        BoatsState s = start(SALT_UNSEEN);
        int[] water = {8, 9, 10, 11, 24, 25, 26, 27, 40, 41, 42, 43, 58};
        int n = 0;
        for (Fleet.Boat b : THEIRS.boats()) {
            for (int square : b.squares()) {
                String shot = "" + square % 8 + square / 8;
                s = rules.apply(s, 0, DuelOp.MOVE, rules.compose(s, 0, Boats.secret(SALT_UNSEEN, MINE), shot))
                        .orElseThrow();
                if (n == water.length) break;
                String back = "" + water[n] % 8 + water[n] / 8;
                n++;
                s = rules.apply(s, 1, DuelOp.MOVE, rules.compose(s, 1, Boats.secret(SALT_THEIRS, THEIRS), back))
                        .orElseThrow();
            }
        }
        s = rules.apply(s, 1, DuelOp.REVEAL, honest ? Boats.secret(SALT_THEIRS, THEIRS) : "nothing").orElseThrow();
        return s;
    }

    @Test void whileTheFleetsAreComparedTheBoardSaysSoAndWhenSettledBothFleetsAreShown() {
        BoatsState shown = finished(true);
        List<String> calls = drawn(view(shown, Status.ACTIVE, false));
        assertTrue(says(calls, BoatsBoard.SETTLING));
        assertEquals(5 + 5, coloured(calls, BoatsBoard.WRECK), "their five wrecks, on the pond and in the tally");
        BoatsState both = rules.apply(shown, 0, DuelOp.REVEAL, Boats.secret(SALT_UNSEEN, MINE)).orElseThrow();
        calls = drawn(view(both, Status.WON, false));
        assertTrue(says(calls, BoatsBoard.SHOWN));
        assertEquals(5 + 5, coloured(calls, BoatsBoard.HULL), "my five boats afloat, on my pond and in the tally");
        assertEquals(5 + 5, coloured(calls, BoatsBoard.WRECK));
        assertNull(board.onTap(view(both, Status.WON, false), board.squareCentre(0)[0], board.squareCentre(0)[1]));
    }

    @Test void aGameVoidForAFleetThatDidNotMatchSaysSoPlainly() {
        BoatsState s = finished(false);
        assertEquals(1, s.cheat());
        List<String> calls = drawn(view(s, Status.VOID, false));
        assertTrue(says(calls, BoatsBoard.NO_MATCH));
        assertTrue(calls.stream().anyMatch(c -> c.startsWith("text(" + BoatsBoard.NO_MATCH)
                && c.contains(", " + com.elongatedorange.ophone.core.ui.Theme.DANGER + ", ")));
        assertNotNull(BoatsBoard.note(view(s, Status.VOID, false), s));
        assertNull(BoatsBoard.note(view(start(SALT_UNSEEN), Status.VOID, false), start(SALT_UNSEEN)));
        assertNull(BoatsBoard.note(view(start(SALT_UNSEEN), Status.EXPIRED, false), start(SALT_UNSEEN)));
    }
}
