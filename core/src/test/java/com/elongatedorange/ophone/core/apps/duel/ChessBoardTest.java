package com.elongatedorange.ophone.core.apps.duel;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.elongatedorange.ophone.core.duel.DuelKinds;
import com.elongatedorange.ophone.core.duel.DuelPair;
import com.elongatedorange.ophone.core.duel.DuelView;
import com.elongatedorange.ophone.core.duel.DuelView.Status;
import com.elongatedorange.ophone.core.duel.Duels;
import com.elongatedorange.ophone.core.duel.chess.Chess;
import com.elongatedorange.ophone.core.duel.chess.ChessMove;
import com.elongatedorange.ophone.core.duel.chess.ChessState;
import com.elongatedorange.ophone.core.testing.RecordingCanvas;
import com.elongatedorange.ophone.core.ui.Theme;
import com.elongatedorange.ophone.protocol.Card;
import com.elongatedorange.ophone.protocol.DuelKind;
import com.elongatedorange.ophone.protocol.DuelOp;
import java.nio.file.Path;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class ChessBoardTest {
    static final float X = DuelScreen.BOARD_X, Y = DuelScreen.BOARD_Y, W = DuelScreen.BOARD_W, H = DuelScreen.BOARD_H;
    static final float CELL = W / 8, TOP = Y + (H - W) / 2;

    final ChessBoard board = new ChessBoard();

    private static DuelView view(ChessState s, int mySide) {
        boolean myTurn = s != null && s.ending() == ChessState.Ending.NONE && s.whiteToMove() == (mySide == 0);
        return new DuelView("g", DuelKind.CHESS, new UUID(1, 2), mySide, s == null ? Status.INVITED_BY_ME
                : Status.ACTIVE, s, myTurn, 0, false);
    }

    private static ChessState fen(String fen) {
        ChessState s = ChessState.fromFen(fen);
        assertNotNull(s, fen);
        return s;
    }

    private static ChessState after(ChessState s, String... moves) {
        for (String move : moves) s = s.play(ChessMove.parse(move)).orElseThrow();
        return s;
    }

    private List<String> drawn(DuelView v) {
        RecordingCanvas c = new RecordingCanvas();
        board.draw(c, v, X, Y, W, H);
        return c.calls();
    }

    private static long coloured(List<String> calls, int argb) {
        return calls.stream().filter(s -> s.endsWith(", " + argb + ")")).count();
    }

    private static long squares(List<String> calls, int argb) {
        return calls.stream().filter(s -> s.startsWith("fillRect(") && s.endsWith(", " + CELL + ", " + CELL + ", "
                + argb + ")")).count();
    }

    private String tap(DuelView v, int square) {
        float[] at = board.squareCentre(square, v.mySide());
        return board.onTap(v, at[0], at[1]);
    }

    private static int sq(String name) {
        return ChessMove.parse(name + (name.equals("a1") ? "a2" : "a1")).from();
    }

    @Test void theBoardIsASquareOfSixtyFourInTheMiddleOfItsBoxWithNoTextures() {
        List<String> calls = drawn(view(ChessState.initial(), 0));
        assertEquals(32, squares(calls, ChessBoard.LIGHT));
        assertEquals(32, squares(calls, ChessBoard.DARK));
        assertTrue(calls.contains("fillRect(" + X + ", " + TOP + ", " + CELL + ", " + CELL + ", " + ChessBoard.LIGHT
                + ")"), "a8, top left for White, is a light square");
        assertFalse(calls.stream().anyMatch(s -> s.startsWith("image(") || s.startsWith("playerFigure(")));
        assertTrue(coloured(calls, ChessBoard.IVORY) > 0);
        assertTrue(coloured(calls, ChessBoard.INK) > 0);
        assertEquals(16, calls.stream().filter(s -> s.startsWith("text(")).count());
        assertTrue(calls.stream().anyMatch(s -> s.startsWith("text(a, " + (X + CELL - 2) + ", ")));
        assertTrue(calls.stream().anyMatch(s -> s.startsWith("text(8, " + (X + 2) + ", " + (TOP + 1) + ", ")));
    }

    @Test void aGameNotYetAcceptedIsAnEmptyBoardAndTakesNoTaps() {
        List<String> calls = drawn(view(null, 0));
        assertEquals(32, squares(calls, ChessBoard.LIGHT));
        assertEquals(0, coloured(calls, ChessBoard.IVORY));
        assertNull(board.onTap(view(null, 0), 180, 400));
        assertNull(board.onTap(null, 180, 400));
        drawn(null);
    }

    @Test void nothingIsAMoveBeforeTheBoardWasDrawn() {
        assertNull(new ChessBoard().onTap(view(ChessState.initial(), 0), 180, 400));
    }

    @Test void eachPlayerSeesTheBoardFromTheirOwnSide() {
        ChessState s = ChessState.initial();
        drawn(view(s, 0));
        float[] white = board.squareCentre(sq("e1"), 0);
        assertEquals(X + 4.5f * CELL, white[0], 0.01f);
        assertEquals(TOP + 7.5f * CELL, white[1], 0.01f);
        assertEquals(sq("e1"), board.squareAt(white[0], white[1], false));
        assertEquals(sq("d8"), board.squareAt(white[0], white[1], true), "the same place on Black's screen");
        float[] black = board.squareCentre(sq("e8"), 1);
        assertEquals(X + 3.5f * CELL, black[0], 0.01f);
        assertEquals(TOP + 7.5f * CELL, black[1], 0.01f);
        for (int square = 0; square < 64; square++) {
            for (int side = 0; side < 2; side++) {
                float[] at = board.squareCentre(square, side);
                assertEquals(square, board.squareAt(at[0], at[1], side == 1));
            }
        }
        assertEquals(-1, board.squareAt(X + 5, TOP - 1, false));
        assertEquals(-1, board.squareAt(X - 1, TOP + 5, false));
        assertEquals(-1, board.squareAt(Float.NaN, TOP + 5, false));
        List<String> calls = drawn(view(s, 1));
        assertTrue(calls.stream().anyMatch(t -> t.startsWith("text(h, " + (X + CELL - 2) + ", ")));
        assertTrue(calls.stream().anyMatch(t -> t.startsWith("text(1, " + (X + 2) + ", " + (TOP + 1) + ", ")));
    }

    @Test void aTapOnMyPiecePicksItUpAndDotsWhereItMayGo() {
        DuelView v = view(ChessState.initial(), 0);
        drawn(v);
        assertEquals(0, coloured(drawn(v), ChessBoard.TARGET));
        assertNull(tap(v, sq("g1")));
        assertEquals(sq("g1"), board.picked());
        List<String> calls = drawn(v);
        assertEquals(1, squares(calls, ChessBoard.PICKED));
        assertEquals(2, calls.stream().filter(s -> s.startsWith("fillRoundRect(") && s.endsWith(", "
                + ChessBoard.TARGET + ")")).count(), "f3 and h3");
        assertNull(tap(v, sq("e2")));
        assertEquals(sq("e2"), board.picked());
        assertNull(tap(v, sq("e2")));
        assertEquals(-1, board.picked());
        tap(v, sq("e2"));
        assertNull(tap(v, sq("e5")));
        assertEquals(-1, board.picked());
        assertNull(tap(v, sq("e7")));
        assertEquals(-1, board.picked());
    }

    @Test void aTapOnATargetIsTheMove() {
        DuelView v = view(ChessState.initial(), 0);
        drawn(v);
        tap(v, sq("e2"));
        assertEquals("e2e4", tap(v, sq("e4")));
        assertEquals(-1, board.picked());
        DuelView b = view(after(ChessState.initial(), "e2e4"), 1);
        drawn(b);
        tap(b, sq("g8"));
        assertEquals("g8f6", tap(b, sq("f6")));
    }

    @Test void aPieceThatMayBeTakenIsRinged() {
        DuelView v = view(after(ChessState.initial(), "e2e4", "d7d5"), 0);
        drawn(v);
        tap(v, sq("e4"));
        List<String> calls = drawn(v);
        assertEquals(1, calls.stream().filter(s -> s.startsWith("fillRoundRect(") && s.endsWith(", "
                + ChessBoard.TARGET + ")")).count());
        assertTrue(calls.stream().filter(s -> s.startsWith("fillRect(") && s.endsWith(", " + ChessBoard.TARGET + ")"))
                .count() > 10);
        assertEquals("e4d5", tap(v, sq("d5")));
    }

    @Test void nothingMovesWhenItIsNotMyTurn() {
        DuelView waiting = view(after(ChessState.initial(), "e2e4"), 0);
        drawn(waiting);
        assertNull(tap(waiting, sq("d2")));
        assertEquals(-1, board.picked());
        assertNull(tap(waiting, sq("e7")), "nor the other player's pieces");
        assertEquals(-1, board.picked());
        ChessState mate = after(ChessState.initial(), "f2f3", "e7e5", "g2g4", "d8h4");
        drawn(view(mate, 0));
        assertNull(tap(view(mate, 0), sq("e1")));
        assertEquals(-1, board.picked());
    }

    @Test void aSelectionDoesNotOutliveThePosition() {
        ChessState s = ChessState.initial();
        DuelView v = view(s, 0);
        drawn(v);
        tap(v, sq("e2"));
        DuelView later = view(after(s, "d2d4", "d7d5"), 0);
        assertEquals(0, squares(drawn(later), ChessBoard.PICKED));
        assertEquals(-1, board.picked());
        assertNull(tap(later, sq("e4")), "not e2e4 from a selection made two moves ago");
    }

    @Test void aPawnReachingTheLastRankAsksWhichPiece() {
        DuelView v = view(fen("3n4/4P3/8/8/8/k7/8/4K3 w - - 0 1"), 0);
        drawn(v);
        tap(v, sq("e7"));
        List<String> marked = drawn(v);
        assertEquals(1, marked.stream().filter(s -> s.startsWith("fillRoundRect(") && s.endsWith(", "
                + ChessBoard.TARGET + ")")).count(), "one dot on e8, not four");
        ChessBoard one = new ChessBoard();
        DuelView capture = view(after(ChessState.initial(), "e2e4", "d7d5"), 0);
        one.draw(new RecordingCanvas(), capture, X, Y, W, H);
        float[] e4 = one.squareCentre(sq("e4"), 0);
        one.onTap(capture, e4[0], e4[1]);
        RecordingCanvas ring = new RecordingCanvas();
        one.draw(ring, capture, X, Y, W, H);
        assertEquals(coloured(ring.calls(), ChessBoard.TARGET), coloured(marked, ChessBoard.TARGET),
                "one ring on d8, not four: as many marks as any dot and ring");
        assertNull(tap(v, sq("e8")), "no move yet");
        assertTrue(board.choosing());
        List<String> calls = drawn(v);
        assertTrue(calls.stream().anyMatch(s -> s.startsWith("text(" + ChessBoard.PROMOTE + ", ")));
        assertEquals(4, coloured(calls, ChessBoard.CHOICE));
        float[] rook = board.choiceCentre('r');
        assertEquals("e7e8r", board.onTap(v, rook[0], rook[1]));
        assertFalse(board.choosing());
        assertEquals(-1, board.picked());
        for (char piece : ChessBoard.CHOICES.toCharArray()) {
            tap(v, sq("e7"));
            tap(v, sq("d8"));
            float[] at = board.choiceCentre(piece);
            assertEquals("e7d8" + piece, board.onTap(v, at[0], at[1]));
        }
        DuelView b = view(fen("4k3/8/8/8/8/8/2p5/4K3 b - - 0 1"), 1);
        drawn(b);
        tap(b, sq("c2"));
        tap(b, sq("c1"));
        float[] queen = board.choiceCentre('q');
        assertEquals("c2c1q", board.onTap(b, queen[0], queen[1]));
    }

    @Test void aTapBesideThePickerPutsThePawnBack() {
        DuelView v = view(fen("3n4/4P3/8/8/8/k7/8/4K3 w - - 0 1"), 0);
        drawn(v);
        tap(v, sq("e7"));
        tap(v, sq("e8"));
        assertNull(tap(v, sq("a1")));
        assertFalse(board.choosing());
        assertEquals(-1, board.picked());
        assertFalse(drawn(v).stream().anyMatch(s -> s.startsWith("text(" + ChessBoard.PROMOTE + ", ")));
    }

    @Test void theLastMoveIsTintedAndACheckedKingStandsOnRed() {
        List<String> calls = drawn(view(after(ChessState.initial(), "e2e4"), 1));
        assertEquals(2, squares(calls, ChessBoard.LAST_LIGHT), "e2 and e4 are light squares");
        assertEquals(0, squares(calls, ChessBoard.LAST_DARK));
        assertEquals(2, squares(drawn(view(after(ChessState.initial(), "d2d4"), 1)), ChessBoard.LAST_DARK));
        assertEquals(0, squares(calls, ChessBoard.CHECK));
        assertFalse(calls.stream().anyMatch(s -> s.startsWith("text(Check")));
        List<String> check = drawn(view(after(ChessState.initial(), "e2e4", "f7f6", "d1h5"), 1));
        assertEquals(1, squares(check, ChessBoard.CHECK));
        assertTrue(check.stream().anyMatch(s -> s.startsWith("text(Check, ")));
        float[] king = board.squareCentre(sq("e8"), 1);
        assertTrue(check.contains("fillRect(" + (king[0] - CELL / 2) + ", " + (king[1] - CELL / 2) + ", " + CELL
                + ", " + CELL + ", " + ChessBoard.CHECK + ")"));
    }

    @Test void theLineUnderTheBoardSaysHowTheGameEnded() {
        assertEquals("", ChessBoard.caption(ChessState.initial()));
        assertEquals("Checkmate", ChessBoard.caption(after(ChessState.initial(), "f2f3", "e7e5", "g2g4", "d8h4")));
        assertEquals("Stalemate", ChessBoard.caption(after(fen("7k/8/6K1/8/8/5Q2/8/8 w - - 0 1"), "f3f7")));
        assertEquals("Threefold repetition", ChessBoard.caption(after(ChessState.initial(), "g1f3", "g8f6", "f3g1",
                "f6g8", "g1f3", "g8f6", "f3g1", "f6g8")));
        assertEquals("Fifty-move rule", ChessBoard.caption(fen("8/8/8/4k3/8/8/4K3/R7 w - - 100 1")));
        assertEquals("Insufficient material", ChessBoard.caption(fen("8/8/8/4k3/8/8/8/4KB2 w - - 0 1")));
        List<String> calls = drawn(view(fen("8/8/8/4k3/8/8/8/4KB2 w - - 0 1"), 0));
        assertTrue(calls.stream().anyMatch(s -> s.startsWith("text(Insufficient material, ")));
    }

    @Test void takenPiecesAreLinedUpBesideTheBoard() {
        List<String> calls = drawn(view(after(ChessState.initial(), "e2e4", "d7d5", "e4d5"), 1));
        assertTrue(calls.stream().anyMatch(s -> s.startsWith("fillRoundRect(") && inRow(s, TOP - 7 - 22, 22)),
                "what the other player took of mine is above the board");
        assertFalse(calls.stream().anyMatch(s -> s.startsWith("fillRoundRect(") && inRow(s, TOP + W + 7, 22)));
        List<String> white = drawn(view(after(ChessState.initial(), "e2e4", "d7d5", "e4d5"), 0));
        assertTrue(white.stream().anyMatch(s -> s.startsWith("fillRoundRect(") && inRow(s, TOP + W + 7, 22)),
                "what I took is below the board");
        assertFalse(white.stream().anyMatch(s -> s.startsWith("fillRoundRect(") && inRow(s, TOP - 7 - 22, 22)));
        assertFalse(drawn(view(ChessState.initial(), 0)).stream().anyMatch(s -> s.startsWith("fillRoundRect(")
                && (inRow(s, TOP - 7 - 22, 22) || inRow(s, TOP + W + 7, 22))));
    }

    @Test void theCaptionIsRedOnlyForThePlayerInTrouble() {
        ChessState check = after(ChessState.initial(), "e2e4", "f7f6", "d1h5");
        assertEquals(Theme.DANGER, ChessBoard.captionColour(check, false), "Black is in check");
        assertEquals(Theme.TEXT_DIM, ChessBoard.captionColour(check, true));
        ChessState mate = after(ChessState.initial(), "f2f3", "e7e5", "g2g4", "d8h4");
        assertEquals(Theme.DANGER, ChessBoard.captionColour(mate, true), "White is mated");
        assertEquals(Theme.OK, ChessBoard.captionColour(mate, false), "Black won");
        assertEquals(Theme.TEXT_DIM, ChessBoard.captionColour(fen("8/8/8/4k3/8/8/8/4KB2 w - - 0 1"), true));
        List<String> won = drawn(view(mate, 1));
        assertTrue(won.stream().anyMatch(s -> s.startsWith("text(Checkmate, ") && s.contains(", " + Theme.OK + ", ")));
        List<String> lost = drawn(view(mate, 0));
        assertTrue(lost.stream().anyMatch(s -> s.startsWith("text(Checkmate, ")
                && s.contains(", " + Theme.DANGER + ", ")));
    }

    private static boolean inRow(String call, float top, float height) {
        String[] args = call.substring(call.indexOf('(') + 1).split(", ");
        float y = Float.parseFloat(args[1]);
        return y >= top - 1 && y < top + height;
    }

    @Test void theSmallBoardShowsThePositionFromMySideAndKeepsNothing() {
        RecordingCanvas c = new RecordingCanvas();
        ChessState s = after(ChessState.initial(), "e2e4");
        board.drawMini(c, view(s, 0), 10, 20, 72);
        assertEquals("fillRect(10.0, 83.0, 9.0, 9.0, " + ChessBoard.DARK + ")", c.calls().getFirst(), "a1");
        assertEquals(30, squares72(c.calls(), ChessBoard.LIGHT), "e2 and e4 are tinted");
        assertTrue(coloured(c.calls(), ChessBoard.IVORY) > 0);
        assertFalse(c.calls().stream().anyMatch(t -> t.startsWith("text(")));
        RecordingCanvas flipped = new RecordingCanvas();
        board.drawMini(flipped, view(s, 1), 10, 20, 72);
        assertEquals("fillRect(73.0, 20.0, 9.0, 9.0, " + ChessBoard.DARK + ")", flipped.calls().getFirst(), "a1");
        board.drawMini(new RecordingCanvas(), view(null, 0), 10, 20, 72);
        board.drawMini(new RecordingCanvas(), null, 10, 20, 72);
        DuelView mine = view(ChessState.initial(), 0);
        drawn(mine);
        tap(mine, sq("e2"));
        board.drawMini(new RecordingCanvas(), view(s, 1), 10, 20, 72);
        assertEquals("e2e4", tap(mine, sq("e4")));
    }

    private static long squares72(List<String> calls, int argb) {
        return calls.stream().filter(s -> s.startsWith("fillRect(") && s.endsWith(", 9.0, 9.0, " + argb + ")"))
                .count();
    }

    @Test void invitingAndAcceptingNeedNoSetUpScreenAndATapPlays(@TempDir Path dir) {
        assertNull(board.setup());
        DuelPair p = new DuelPair(dir);
        assertNull(DuelScreen.invite(host(p.a), DuelPair.BOB, DuelKind.CHESS), "invited at once, as Tic-Tac-Toe is");
        String id = p.a.duels().forPeer(DuelPair.BOB).getFirst().duelId();
        p.pump();
        assertEquals(Chess.VERSION, p.a.taken.getFirst().data());
        assertEquals(Status.INVITED_BY_PEER, p.b.game(id).status());
        assertNull(DuelScreen.accept(host(p.b), id));
        p.pump();
        assertEquals(Chess.VERSION, p.b.taken.getFirst().data());
        assertEquals(Status.ACTIVE, p.a.game(id).status());
        DuelScreen playing = DuelScreen.play(host(p.a), id);
        playing.draw(new RecordingCanvas());
        ChessBoard shown = (ChessBoard) playing.board();
        float[] from = shown.squareCentre(sq("e2"), 0), to = shown.squareCentre(sq("e4"), 0);
        playing.onTap(from[0], from[1]);
        playing.onTap(to[0], to[1]);
        p.pump();
        assertEquals("e2e4", p.a.taken.getLast().data());
        assertTrue(p.b.game(id).myTurn());
        p.forge(p.a, new Card.Duel("old-chess", DuelKind.CHESS, DuelOp.INVITE, 0, ""));
        p.forge(p.a, new Card.Duel("new-chess", DuelKind.CHESS, DuelOp.INVITE, 0, "chess2"));
        p.pump();
        assertTrue(p.a.duels().get("old-chess").isEmpty());
        assertTrue(p.a.duels().get("new-chess").isEmpty());
    }

    private static DuelScreen.Host host(DuelPair.Side side) {
        return new DuelScreen.Host() {
            @Override public Duels duels() { return side.duels(); }

            @Override public String name(UUID peer) { return "Friend"; }
        };
    }

    @Test void chessIsRegistered() {
        assertTrue(DuelKinds.kinds().contains(DuelKind.CHESS));
        assertEquals("Chess", DuelKinds.title(DuelKind.CHESS));
        assertTrue(DuelKinds.rules(DuelKind.CHESS) instanceof Chess);
        assertTrue(DuelKinds.board(DuelKind.CHESS) instanceof ChessBoard);
    }

    @Test void everyPieceIsDrawnInsideItsSquareInItsOwnTone() {
        for (char piece : "PNBRQKpnbrqk".toCharArray()) {
            RecordingCanvas c = new RecordingCanvas();
            ChessBoard.piece(c, piece, 100, 200, 42);
            assertFalse(c.calls().isEmpty());
            int own = ChessState.isWhite(piece) ? ChessBoard.IVORY : ChessBoard.INK;
            assertTrue(coloured(c.calls(), own) > 0, String.valueOf(piece));
            for (String call : c.calls()) {
                String[] args = call.substring(call.indexOf('(') + 1, call.length() - 1).split(", ");
                float x = Float.parseFloat(args[0]), y = Float.parseFloat(args[1]);
                float w = Float.parseFloat(args[2]), h = Float.parseFloat(args[3]);
                assertTrue(x >= 100 && y >= 200 && x + w <= 142.01f && y + h <= 242.01f, piece + ": " + call);
            }
        }
    }
}
