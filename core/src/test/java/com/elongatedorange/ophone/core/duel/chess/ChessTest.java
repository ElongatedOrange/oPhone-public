package com.elongatedorange.ophone.core.duel.chess;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.elongatedorange.ophone.core.duel.DuelPair;
import com.elongatedorange.ophone.core.duel.DuelRules.Result;
import com.elongatedorange.ophone.core.duel.DuelView.Status;
import com.elongatedorange.ophone.core.duel.chess.ChessState.Ending;
import com.elongatedorange.ophone.protocol.Card;
import com.elongatedorange.ophone.protocol.DuelKind;
import com.elongatedorange.ophone.protocol.DuelOp;
import com.elongatedorange.ophone.protocol.Limits;
import java.nio.file.Path;
import java.util.List;
import java.util.Optional;
import java.util.Random;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class ChessTest {
    static final String V = Chess.VERSION;
    final Chess rules = new Chess();

    private ChessState play(String... moves) {
        return play(rules.start(V, V), moves);
    }

    private ChessState play(ChessState s, String... moves) {
        for (String move : moves) {
            int side = rules.turn(s);
            Optional<ChessState> next = rules.apply(s, side, DuelOp.MOVE, move);
            assertTrue(next.isPresent(), move + " is refused in " + s.fen());
            s = next.get();
        }
        return s;
    }

    private static ChessState fen(String fen) {
        ChessState s = ChessState.fromFen(fen);
        assertNotNull(s, fen);
        return s;
    }

    private boolean legal(ChessState s, String move) {
        return rules.apply(s, s.whiteToMove() ? 0 : 1, DuelOp.MOVE, move).isPresent();
    }

    @Test void sideZeroIsWhiteAndMovesFirst() {
        ChessState s = rules.start(V, V);
        assertEquals("rnbqkbnr/pppppppp/8/8/8/8/PPPPPPPP/RNBQKBNR w KQkq - 0 1", s.fen());
        assertEquals(0, rules.turn(s));
        assertEquals(Result.ONGOING, rules.result(s));
        assertEquals(20, s.legalMoves().size());
        assertTrue(rules.apply(s, 1, DuelOp.MOVE, "e7e5").isEmpty(), "Black does not start");
        assertTrue(rules.apply(s, 1, DuelOp.MOVE, "e2e4").isEmpty(), "side 1 does not move White");
        ChessState next = play("e2e4");
        assertEquals("rnbqkbnr/pppppppp/8/8/4P3/8/PPPP1PPP/RNBQKBNR b KQkq e3 0 1", next.fen());
        assertEquals(1, rules.turn(next));
        assertTrue(rules.apply(next, 0, DuelOp.MOVE, "d2d4").isEmpty(), "not twice in a row");
        assertEquals(new ChessMove(12, 28), next.lastMove());
        assertEquals(ChessState.START_FEN, s.fen(), "a state never changes");
    }

    @Test void bothPhonesMustNameTheseRules() {
        assertEquals("chess1", V);
        assertTrue(rules.setupOk(V));
        for (String other : new String[] {"", "chess2", "chess", "chess1 ", "CHESS1", "x".repeat(256)}) {
            assertFalse(rules.setupOk(other), other);
            assertNull(rules.start(other, V), other);
            assertNull(rules.start(V, other), other);
        }
        assertFalse(rules.setupOk(null));
        assertNull(rules.start(null, V));
        assertNull(rules.start(V, null));
        assertEquals(V, rules.fixedSetup());
        assertEquals("e2e4", rules.compose(rules.start(V, V), 0, null, "e2e4"));
        assertEquals(Optional.empty(), rules.reveal(rules.start(V, V), 0, null));
    }

    @Test void anIllegalMoveIsRefusedAndChangesNothing() {
        ChessState s = play("e2e4", "e7e5");
        String before = s.fen();
        for (String bad : new String[] {"", "e", "e2", "e2e", "e4e6", "e4e3", "e4d5", "e4f5", "e1d1", "e1e3", "a1a3", "f1f3",
                "g1g3", "d1d3", "e7e6", "d7d5", "e3e4", "e4e5", "e4e5q", "d2d4q", "e9e4", "i2i4", "a0a1", "E4E5",
                "d2d4 ", " d2d4", "d2-d4", "d2d4x", "d2d4qq", "e1e1", "d2d2", "0000", "d2d４", "d2d4\n", "O-O",
                "Nf3", "x".repeat(Limits.DUEL_DATA_MAX), "d2d4".repeat(500)}) {
            assertTrue(rules.apply(s, 0, DuelOp.MOVE, bad).isEmpty(), "'" + bad + "'");
        }
        assertTrue(rules.apply(s, 0, DuelOp.MOVE, null).isEmpty());
        assertTrue(rules.apply(null, 0, DuelOp.MOVE, "d2d4").isEmpty());
        for (int side : new int[] {-1, 1, 2, Integer.MAX_VALUE}) {
            assertTrue(rules.apply(s, side, DuelOp.MOVE, "d2d4").isEmpty(), "side " + side);
        }
        for (DuelOp op : DuelOp.values()) {
            if (op != DuelOp.MOVE) assertTrue(rules.apply(s, 0, op, "d2d4").isEmpty(), op.name());
        }
        assertEquals(before, s.fen());
        assertTrue(rules.apply(s, 0, DuelOp.MOVE, "d2d4").isPresent());
    }

    @Test void moveTextIsReadStrictly() {
        assertEquals(new ChessMove(12, 28), ChessMove.parse("e2e4"));
        assertEquals(new ChessMove(52, 60, 'q'), ChessMove.parse("e7e8q"));
        assertEquals("e7e8n", new ChessMove(52, 60, 'n').text());
        assertEquals("a1h8", new ChessMove(0, 63).text());
        for (String bad : new String[] {"e7e8k", "e7e8p", "e7e8Q", "e7e8 ", "h9h8", "a1a1", "é2e4", "e2e4e5"}) {
            assertNull(ChessMove.parse(bad), bad);
        }
        assertNull(ChessMove.parse(null));
        assertEquals("??", ChessMove.name(64));
        assertEquals("??", ChessMove.name(-1));
    }

    @Test void aMoveMayNotLeaveTheKingAttacked() {
        ChessState pinned = play("d2d4", "e7e6", "b1c3", "f8b4", "a2a3", "a7a6");
        assertFalse(legal(pinned, "c3e4"));
        assertFalse(legal(pinned, "c3d5"));
        assertTrue(legal(pinned, "a3b4"));
        ChessState check = play("e2e4", "f7f6", "d1h5");
        assertTrue(check.inCheck());
        assertEquals(List.of(new ChessMove(54, 46)), check.legalMoves(), "only g7g6");
        assertFalse(legal(check, "e8f7"));
        assertFalse(legal(check, "a7a6"));
        ChessState kings = fen("8/8/8/3k4/8/3K4/8/7R w - - 0 1");
        assertFalse(legal(kings, "d3d4"));
        assertFalse(legal(kings, "d3e4"));
        assertTrue(legal(kings, "d3e3"));
        ChessState black = play(kings, "h1h6");
        assertFalse(legal(black, "d5d6"));
        assertTrue(legal(black, "d5e5"));
    }

    private static final String CASTLE = "r3k2r/pppppppp/8/8/8/8/PPPPPPPP/R3K2R w KQkq - 0 1";

    @Test void castlingMovesTheKingTwoAndTheRookOver() {
        assertEquals("r3k2r/pppppppp/8/8/8/8/PPPPPPPP/R4RK1 b kq - 1 1", play(fen(CASTLE), "e1g1").fen());
        assertEquals("r3k2r/pppppppp/8/8/8/8/PPPPPPPP/2KR3R b kq - 1 1", play(fen(CASTLE), "e1c1").fen());
        assertEquals("r4rk1/pppppppp/8/8/8/8/PPPPPPPP/R4RK1 w - - 2 2", play(fen(CASTLE), "e1g1", "e8g8").fen());
        assertEquals("2kr3r/pppppppp/8/8/8/8/PPPPPPPP/2KR3R w - - 2 2", play(fen(CASTLE), "e1c1", "e8c8").fen());
    }

    @Test void noCastlingOnceTheKingOrThatRookHasMoved() {
        ChessState kingMoved = play(fen(CASTLE), "e1f1", "a7a6", "f1e1", "a6a5");
        assertFalse(legal(kingMoved, "e1g1"));
        assertFalse(legal(kingMoved, "e1c1"));
        ChessState rookMoved = play(fen(CASTLE), "h1g1", "h8g8", "g1h1", "g8h8");
        assertFalse(legal(rookMoved, "e1g1"));
        assertTrue(legal(rookMoved, "e1c1"), "the other rook has not moved");
        ChessState black = play(rookMoved, "a1b1");
        assertFalse(legal(black, "e8g8"));
        assertTrue(legal(black, "e8c8"));
    }

    @Test void noCastlingWithARookThatWasTaken() {
        ChessState s = play(fen("r3k2r/8/8/8/8/8/6b1/R3K2R b KQkq - 0 1"), "g2h1", "a1a2", "h1d5", "a2h2", "a8a7",
                "h2h1", "a7a8");
        assertEquals('R', s.at(7));
        assertFalse(legal(s, "e1g1"));
        assertFalse(legal(s, "e1c1"), "that rook moved");
    }

    @Test void noCastlingThroughPiecesOutOfThroughOrIntoCheck() {
        assertFalse(legal(fen("r3k2r/8/8/8/8/8/8/R2QK1NR w KQkq - 0 1"), "e1g1"), "a knight between");
        assertFalse(legal(fen("r3k2r/8/8/8/8/8/8/R2QK1NR w KQkq - 0 1"), "e1c1"), "a queen between");
        assertFalse(legal(fen("r3k2r/8/8/8/8/8/8/RN2K2R w KQkq - 0 1"), "e1c1"), "a knight on b1");
        String inCheck = "4k3/8/8/8/8/8/4r3/R3K2R w KQ - 0 1";
        assertFalse(legal(fen(inCheck), "e1g1"));
        assertFalse(legal(fen(inCheck), "e1c1"));
        String through = "4k3/8/8/8/8/8/3r1r2/R3K2R w KQ - 0 1";
        assertFalse(legal(fen(through), "e1g1"));
        assertFalse(legal(fen(through), "e1c1"));
        String into = "4k3/8/8/8/8/8/2r3r1/R3K2R w KQ - 0 1";
        assertFalse(legal(fen(into), "e1g1"));
        assertFalse(legal(fen(into), "e1c1"));
        String rookOnly = "4k3/8/8/8/8/8/1r5r/R3K2R w KQ - 0 1";
        assertTrue(legal(fen(rookOnly), "e1c1"));
        assertTrue(legal(fen(rookOnly), "e1g1"), "the rook on h2 covers h1, not g1");
    }

    @Test void blackCastlesByTheSameRules() {
        assertTrue(legal(fen("r3k2r/7R/8/8/8/8/8/4K3 b kq - 0 1"), "e8g8"), "only the rook is attacked");
        assertFalse(legal(fen("r3k2r/6R1/8/8/8/8/8/4K3 b kq - 0 1"), "e8g8"), "g8 is attacked");
        assertTrue(legal(fen("r3k2r/6R1/8/8/8/8/8/4K3 b kq - 0 1"), "e8c8"));
        assertFalse(legal(fen("r3k2r/3R4/8/8/8/8/8/4K3 b kq - 0 1"), "e8c8"), "d8 is attacked");
        assertFalse(legal(fen("r3k2r/8/8/8/8/8/8/4RK2 b kq - 0 1"), "e8g8"), "in check");
    }

    @Test void theKingDoesNotCastleFromAnotherSquareOrWithoutTheRight() {
        assertFalse(legal(fen("4k3/8/8/8/8/8/8/R3K2R w - - 0 1"), "e1g1"));
        assertFalse(legal(fen("4k3/8/8/8/8/8/8/R2K3R w KQ - 0 1"), "d1f1"), "the rights are dropped: no king on e1");
        assertEquals("4k3/8/8/8/8/8/8/R2K3R w - - 0 1", fen("4k3/8/8/8/8/8/8/R2K3R w KQ - 0 1").fen());
    }

    @Test void enPassantTakesThePawnThatJustPassed() {
        ChessState s = play("e2e4", "a7a6", "e4e5", "d7d5");
        assertEquals("rnbqkbnr/1pp1pppp/p7/3pP3/8/8/PPPP1PPP/RNBQKBNR w KQkq d6 0 3", s.fen());
        ChessState taken = play(s, "e5d6");
        assertEquals("rnbqkbnr/1pp1pppp/p2P4/8/8/8/PPPP1PPP/RNBQKBNR b KQkq - 0 3", taken.fen());
        ChessState b = play("a2a3", "d7d5", "a3a4", "d5d4", "e2e4");
        assertEquals("rnbqkbnr/ppp1pppp/8/8/P7/4p3/1PPP1PPP/RNBQKBNR w KQkq - 0 4", play(b, "d4e3").fen());
    }

    @Test void enPassantOnlyOnTheVeryNextMove() {
        ChessState s = play("e2e4", "a7a6", "e4e5", "d7d5", "h2h3", "h7h6");
        assertFalse(legal(s, "e5d6"));
        ChessState slow = play("e2e4", "d7d6", "e4e5", "a7a6", "h2h3", "d6d5");
        assertFalse(legal(slow, "e5d6"));
        assertTrue(legal(fen("4k3/8/8/3pP3/8/8/8/4K3 w - d6 0 1"), "e5d6"));
        assertEquals('p', play(fen("4k3/8/8/2Bp4/8/8/8/4K3 w - d6 0 1"), "c5d6").at(35), "a bishop takes nothing");
    }

    @Test void enPassantMayNotUncoverTheKing() {
        ChessState s = fen("7k/8/8/K1pP3r/8/8/8/8 w - c6 0 1");
        assertFalse(legal(s, "d5c6"));
        assertTrue(legal(s, "d5d6"));
    }

    @Test void aPawnOnTheLastRankBecomesTheNamedPiece() {
        String fen = "3n4/4P3/8/8/8/k7/8/4K3 w - - 0 1";
        assertEquals('Q', play(fen(fen), "e7e8q").at(60));
        assertEquals('R', play(fen(fen), "e7e8r").at(60));
        assertEquals('B', play(fen(fen), "e7e8b").at(60));
        assertEquals('N', play(fen(fen), "e7e8n").at(60));
        assertEquals('N', play(fen(fen), "e7d8n").at(59), "taking");
        assertEquals(8, fen(fen).legalFrom(52).size());
        assertFalse(legal(fen(fen), "e7e8"), "the piece must be named");
        assertFalse(legal(fen(fen), "e7e8k"));
        assertFalse(legal(fen(fen), "e7e8p"));
        assertFalse(legal(fen(fen), "e7e8Q"));
        assertFalse(legal(fen(fen), "e1e2q"), "only a pawn promotes");
        ChessState black = fen("4k3/8/8/8/8/8/2p5/4K3 b - - 0 1");
        assertEquals('q', play(black, "c2c1q").at(2));
        assertEquals('n', play(black, "c2c1n").at(2));
        assertFalse(legal(black, "c2c1"));
        assertFalse(legal(play("e2e4", "e7e5"), "e4e5q"));
        assertFalse(legal(play("e2e4", "d7d5"), "e4d5q"), "not before the last rank");
    }

    @Test void checkmateWins() {
        ChessState fools = play("f2f3", "e7e5", "g2g4", "d8h4");
        assertEquals(Ending.CHECKMATE, fools.ending());
        assertEquals(Result.WON_1, rules.result(fools));
        assertEquals(-1, rules.turn(fools));
        ChessState scholars = play("e2e4", "e7e5", "f1c4", "b8c6", "d1h5", "g8f6", "h5f7");
        assertEquals(Result.WON_0, rules.result(scholars));
        assertTrue(scholars.inCheck());
        for (int side = 0; side < 2; side++) {
            assertTrue(rules.apply(scholars, side, DuelOp.MOVE, "e8f7").isEmpty(), "nobody moves after the end");
            assertTrue(rules.apply(scholars, side, DuelOp.MOVE, "a2a3").isEmpty());
        }
    }

    @Test void checkIsNotTheEnd() {
        ChessState check = play("e2e4", "f7f6", "d1h5");
        assertEquals(Result.ONGOING, rules.result(check));
        assertEquals(1, rules.turn(check));
    }

    @Test void stalemateIsADraw() {
        ChessState s = play(fen("7k/8/6K1/8/8/5Q2/8/8 w - - 0 1"), "f3f7");
        assertFalse(s.inCheck());
        assertTrue(s.legalMoves().isEmpty());
        assertEquals(Ending.STALEMATE, s.ending());
        assertEquals(Result.DRAW, rules.result(s));
        assertEquals(-1, rules.turn(s));
    }

    @Test void theThirdTimeAPositionStandsIsADraw() {
        String[] there = {"g1f3", "g8f6", "f3g1", "f6g8"};
        ChessState s = play(there);
        assertEquals(2, s.repetitions());
        assertEquals(Result.ONGOING, rules.result(s));
        s = play(s, "g1f3", "g8f6", "f3g1");
        assertEquals(Result.ONGOING, rules.result(s));
        s = play(s, "f6g8");
        assertEquals(3, s.repetitions());
        assertEquals(Ending.REPETITION, s.ending());
        assertEquals(Result.DRAW, rules.result(s));
        assertTrue(rules.apply(s, 0, DuelOp.MOVE, "e2e4").isEmpty());
    }

    @Test void positionsWithOtherCastlingRightsAreNotTheSame() {
        ChessState s = play("e2e4", "e7e5", "e1e2", "e8e7", "e2e1", "e7e8", "e1e2", "e8e7", "e2e1", "e7e8", "e1e2");
        assertEquals(Result.ONGOING, rules.result(s), "Ke2 stood three times, the first with Black's rights");
        assertEquals(2, s.repetitions());
        s = play(s, "e8e7");
        assertEquals(Ending.REPETITION, s.ending());
    }

    @Test void anEnPassantChanceMakesAPositionAnotherOne() {
        ChessState s = play("e2e4", "g8f6", "e4e5", "d7d5", "g1f3", "f6g8", "f3g1", "g8f6", "g1f3", "f6g8", "f3g1",
                "g8f6");
        assertEquals(2, s.repetitions(), "the first time is not counted");
        ChessState t = play("g1f3", "g8f6", "f3g1", "f6g8", "g1f3", "g8f6", "f3g1", "f6g8");
        assertEquals(Ending.REPETITION, t.ending());
        ChessState u = play("a2a4", "g8f6", "g1f3", "f6g8", "f3g1", "g8f6", "g1f3", "f6g8", "f3g1");
        assertEquals(3, u.repetitions(), "a4 with nothing to take it: the same position from the first time on");
    }

    @Test void fiftyMovesWithoutACaptureOrAPawnMoveIsADraw() {
        ChessState s = fen("8/8/8/4k3/8/8/4K3/R7 w - - 98 1");
        s = play(s, "a1a2");
        assertEquals(99, s.halfmoveClock());
        assertEquals(Result.ONGOING, rules.result(s));
        s = play(s, "e5e6");
        assertEquals(Ending.FIFTY_MOVES, s.ending());
        assertEquals(Result.DRAW, rules.result(s));
        assertEquals(0, play(fen("8/8/8/4k3/8/8/r3K3/R7 w - - 99 1"), "a1a2").halfmoveClock());
        assertEquals(0, play(fen("8/8/8/4k3/8/8/P3K3/R7 w - - 99 1"), "a2a3").halfmoveClock());
        assertEquals(Result.ONGOING, rules.result(play(fen("8/8/8/4k3/8/8/P3K3/R7 w - - 99 1"), "a2a3")));
    }

    @Test void mateOnTheHundredthHalfMoveIsStillMate() {
        ChessState s = play(fen("7k/8/6K1/8/8/8/8/R7 w - - 99 1"), "a1a8");
        assertEquals(Ending.CHECKMATE, s.ending());
        assertEquals(Result.WON_0, rules.result(s));
    }

    @Test void bareKingsAndOneMinorPieceCannotWin() {
        ChessState s = play(fen("8/8/8/8/8/8/4p1k1/4K3 w - - 0 1"), "e1e2");
        assertEquals(Ending.MATERIAL, s.ending());
        assertEquals(Result.DRAW, rules.result(s));
        assertEquals(-1, rules.turn(s));
        assertEquals(Ending.MATERIAL, fen("8/8/8/8/4k3/8/8/4KB2 w - - 0 1").ending());
        assertEquals(Ending.MATERIAL, fen("8/8/8/8/4k3/8/8/4KN2 b - - 0 1").ending());
        assertEquals(Ending.MATERIAL, fen("8/8/5n2/8/4k3/8/8/4K3 w - - 0 1").ending());
        for (String enough : new String[] {"8/8/8/8/4k3/8/8/4KR2 w - - 0 1", "8/8/8/8/8/4k3/7P/4K3 w - - 0 1",
                "8/8/8/8/4k3/8/8/3QK3 w - - 0 1", "8/8/8/8/4k3/8/8/3NKN2 w - - 0 1", "8/8/8/8/4k3/8/8/3BKN2 w - - 0 1",
                "8/8/5b2/8/4k3/8/8/4KB2 w - - 0 1", "8/8/5n2/8/4k3/8/8/4KN2 w - - 0 1"}) {
            assertEquals(Ending.NONE, fen(enough).ending(), enough);
        }
    }

    @Test void aVeryLongGameIsADrawBeforeTheThreadGameIsFull() {
        assertEquals(1990, ChessState.MAX_PLIES);
        assertTrue(ChessState.MAX_PLIES + 2 < Limits.DUEL_SEQ_MAX, "with the invitation and its acceptance");
        ChessState s = ChessState.fromFen("6k1/8/8/8/8/8/8/K6R w - - 0 1", ChessState.MAX_PLIES - 2);
        s = play(s, "h1h2");
        assertEquals(Result.ONGOING, rules.result(s));
        s = play(s, "g8f8");
        assertEquals(ChessState.MAX_PLIES, s.plies());
        assertEquals(Ending.MOVE_LIMIT, s.ending());
        assertEquals(Result.DRAW, rules.result(s));
        assertEquals(-1, rules.turn(s));
        assertTrue(rules.apply(s, 0, DuelOp.MOVE, "h2h3").isEmpty());
        assertTrue(rules.apply(s, 1, DuelOp.MOVE, "h2h3").isEmpty());
    }

    @Test void takenPiecesAreKeptAsTheyWereWhenTaken() {
        assertEquals("", play().taken(true));
        ChessState s = play("e2e4", "d7d5", "e4d5", "d8d5", "b1c3", "d5g2", "f1g2");
        assertEquals("qp", s.taken(false), "most valuable first");
        assertEquals("PP", s.taken(true));
        assertEquals("p", play("e2e4", "a7a6", "e4e5", "d7d5", "e5d6").taken(false));
        ChessState promoted = play(fen("1r2k3/P7/8/8/8/8/8/4K3 w - - 0 1"), "a7a8q");
        assertEquals("", promoted.taken(true));
        assertEquals("", promoted.taken(false));
        ChessState retaken = play(promoted, "b8a8");
        assertEquals("Q", retaken.taken(true), "a queen was taken, and no pawn");
        ChessState takes = play(fen("1r2k3/P7/8/8/8/8/8/4K3 w - - 0 1"), "a7b8n");
        assertEquals("r", takes.taken(false));
        assertEquals("", takes.taken(true));
    }

    @Test void aPositionTextThatIsNoPositionIsRefused() {
        for (String bad : new String[] {"", "x", "8/8/8/8/8/8/8/8 w - - 0 1", "4k3/8/8/8/8/8/8/8 w - - 0 1",
                "4k3/8/8/8/8/8/8/3KK3 w - - 0 1", "4k3/8/8/8/8/8/8/4K3 x - - 0 1", "4k3/8/8/8/8/8/8/4K3 w X - 0 1",
                "4k3/8/8/8/8/8/8/4K2P w - - 0 1", "P3k3/8/8/8/8/8/8/4K3 w - - 0 1", "4k3/9/8/8/8/8/8/4K3 w - - 0 1",
                "4k3/7/8/8/8/8/8/4K3 w - - 0 1", "4k3/8/8/8/8/8/8/4K3/8 w - - 0 1", "4k3/8/8/8/8/8/8/4K3 w - z9 0 1",
                "4k3/8/8/8/8/8/8/4K3 w - - -1 1", "4k3/8/8/8/8/8/4R3/4K3 w - - 0 1", "4k3/8/8/8/8/8/8/4K3",
                "4x3/8/8/8/8/8/8/4K3 w - - 0 1", "x".repeat(5000)}) {
            assertNull(ChessState.fromFen(bad), bad);
        }
        assertNull(ChessState.fromFen(null));
        assertEquals("4k3/8/8/8/8/8/8/4K3 w - - 0 1", fen("4k3/8/8/8/8/8/8/4K3 w - e6 0 1").fen(), "no such pawn");
        assertEquals('.', fen(ChessState.START_FEN).at(-1));
        assertEquals('.', fen(ChessState.START_FEN).at(64));
        assertEquals(4, fen(ChessState.START_FEN).kingSquare(true));
        assertEquals(60, fen(ChessState.START_FEN).kingSquare(false));
    }

    @Test void randomGamesAlwaysEndAndEveryPositionReadsBackTheSame() {
        Random random = new Random(23);
        int[] endings = new int[Ending.values().length];
        for (int game = 0; game < 60; game++) {
            ChessState s = rules.start(V, V);
            while (rules.result(s) == Result.ONGOING) {
                List<ChessMove> moves = s.legalMoves();
                assertFalse(moves.isEmpty());
                ChessState again = fen(s.fen());
                assertEquals(moves, again.legalMoves(), s.fen());
                ChessMove move = moves.get(random.nextInt(moves.size()));
                assertEquals(move, ChessMove.parse(move.text()));
                s = rules.apply(s, rules.turn(s), DuelOp.MOVE, move.text()).orElseThrow();
                assertTrue(s.plies() <= ChessState.MAX_PLIES);
            }
            endings[s.ending().ordinal()]++;
            assertEquals(-1, rules.turn(s));
        }
        assertEquals(0, endings[Ending.NONE.ordinal()]);
    }

    @Test void twoPhonesPlayAGameToMate(@TempDir Path dir) {
        DuelPair p = new DuelPair(dir);
        String id = p.a.duels().invite(DuelPair.BOB, DuelKind.CHESS, V, null).orElseThrow();
        p.pump();
        assertTrue(p.b.duels().accept(id, V, null));
        p.pump();
        assertTrue(p.a.game(id).myTurn(), "who invited is White");
        assertFalse(p.b.duels().move(id, "e7e5"));
        assertFalse(p.a.duels().move(id, "e2e5"));
        assertTrue(p.a.duels().move(id, "f2f3"));
        p.pump();
        assertTrue(p.b.duels().move(id, "e7e5"));
        p.pump();
        assertTrue(p.a.duels().move(id, "g2g4"));
        p.pump();
        assertTrue(p.b.duels().move(id, "d8h4"));
        p.pump();
        assertEquals(Status.LOST, p.a.game(id).status());
        assertEquals(Status.WON, p.b.game(id).status());
        assertEquals(((ChessState) p.a.game(id).state()).fen(), ((ChessState) p.b.game(id).state()).fen());
        p.restart(p.a);
        assertEquals(Status.LOST, p.a.game(id).status());
        assertEquals("rnb1kbnr/pppp1ppp/8/4p3/6Pq/5P2/PPPPP2P/RNBQKBNR w KQkq - 1 3",
                ((ChessState) p.a.game(id).state()).fen());
    }

    @Test void anInvitationMadeWithNoDataNamesTheRules(@TempDir Path dir) {
        DuelPair p = new DuelPair(dir);
        String id = p.a.duels().invite(DuelPair.BOB, DuelKind.CHESS, "", null).orElseThrow();
        p.pump();
        assertTrue(p.b.duels().accept(id, null, null));
        p.pump();
        assertEquals(V, p.a.taken.getFirst().data());
        assertEquals(V, p.b.taken.getFirst().data());
        assertEquals(Status.ACTIVE, p.a.game(id).status());
        assertTrue(p.a.duels().invite(DuelPair.BOB, DuelKind.CHESS, "chess2", null).isEmpty());
    }

    @Test void anIllegalMoveFromTheOtherPhoneIsNotPlayed(@TempDir Path dir) {
        DuelPair p = new DuelPair(dir);
        String id = p.a.duels().invite(DuelPair.BOB, DuelKind.CHESS, V, null).orElseThrow();
        p.pump();
        p.b.duels().accept(id, V, null);
        p.pump();
        p.a.duels().move(id, "e2e4");
        p.pump();
        String before = ((ChessState) p.a.game(id).state()).fen();
        p.forge(p.a, new Card.Duel(id, DuelKind.CHESS, DuelOp.MOVE, 3, "e7e4"));
        p.pump();
        assertEquals(Status.VOID, p.a.game(id).status());
        assertEquals(before, ((ChessState) p.a.game(id).state()).fen(), "the board is as it was");
    }
}
