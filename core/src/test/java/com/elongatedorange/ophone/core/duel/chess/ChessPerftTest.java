package com.elongatedorange.ophone.core.duel.chess;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;

class ChessPerftTest {
    static long perft(ChessState s, int depth) {
        if (depth == 0) return 1;
        if (depth == 1) return s.legalMoves().size();
        long nodes = 0;
        for (ChessMove m : s.legalMoves()) nodes += perft(s.play(m).orElseThrow(), depth - 1);
        return nodes;
    }

    private static void counts(String fen, long... expected) {
        ChessState s = ChessState.fromFen(fen);
        for (int depth = 1; depth <= expected.length; depth++) {
            assertEquals(expected[depth - 1], perft(s, depth), "depth " + depth + " from " + fen);
        }
    }

    @Test void theStartingPosition() {
        counts(ChessState.START_FEN, 20, 400, 8902, 197_281);
    }

    @Test void castlingBothSidesEnPassantAndPins() {
        counts("r3k2r/p1ppqpb1/bn2pnp1/3PN3/1p2P3/2N2Q1p/PPPBBPPP/R3K2R w KQkq - 0 1", 48, 2039, 97_862);
    }

    @Test void castlingAndPromotions() {
        counts("r3k2r/Pppp1ppp/1b3nbN/nP6/BBP1P3/q4N2/Pp1P2PP/R2Q1RK1 w kq - 0 1", 6, 264, 9467);
        counts("r2q1rk1/pP1p2pp/Q4n2/bbp1p3/Np6/1B3NBn/pPPP1PPP/R3K2R b KQ - 0 1", 6, 264, 9467);
    }

    @Test void aPromotionThatGivesCheckAndCastlingRightsThatGo() {
        counts("rnbq1k1r/pp1Pbppp/2p5/8/2B5/8/PPP1NnPP/RNBQK2R w KQ - 1 8", 44, 1486, 62_379);
    }

    @Test void enPassantThatWouldUncoverTheKing() {
        counts("8/2p5/3p4/KP5r/1R3p1k/8/4P1P1/8 w - - 0 1", 14, 191, 2812, 43_238);
    }
}
