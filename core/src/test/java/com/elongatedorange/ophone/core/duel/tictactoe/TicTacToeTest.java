package com.elongatedorange.ophone.core.duel.tictactoe;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.elongatedorange.ophone.core.duel.DuelRules.Result;
import com.elongatedorange.ophone.protocol.DuelOp;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

@Timeout(60)
class TicTacToeTest {
    final TicTacToe rules = new TicTacToe();

    private TicTacToe.State play(int... cells) {
        TicTacToe.State s = rules.start("", "");
        for (int cell : cells) {
            int side = rules.turn(s);
            s = rules.apply(s, side, DuelOp.MOVE, String.valueOf(cell)).orElseThrow();
        }
        return s;
    }

    @Test void startsEmptyWithSideZeroToMove() {
        TicTacToe.State s = rules.start("", "");
        assertEquals(".........", s.cells());
        assertEquals(0, rules.turn(s));
        assertEquals(Result.ONGOING, rules.result(s));
    }

    @Test void sideZeroIsXAndTheTurnsAlternate() {
        TicTacToe.State s = play(4);
        assertEquals("....X....", s.cells());
        assertEquals(1, rules.turn(s));
        s = play(4, 0);
        assertEquals("O...X....", s.cells());
        assertEquals(0, rules.turn(s));
    }

    @Test void threeInARowColumnOrDiagonalWins() {
        assertEquals(Result.WON_0, rules.result(play(0, 3, 1, 4, 2)));
        assertEquals(Result.WON_1, rules.result(play(0, 1, 3, 4, 8, 7)));
        assertEquals(Result.WON_0, rules.result(play(0, 1, 4, 2, 8)));
        assertEquals(Result.WON_0, rules.result(play(2, 1, 4, 0, 6)));
        assertArrayEquals(new int[] {0, 1, 2}, play(0, 3, 1, 4, 2).winningLine());
        assertNull(play(0, 3, 1).winningLine());
    }

    @Test void nineMarksWithoutALineIsADraw() {
        TicTacToe.State s = play(0, 1, 2, 4, 3, 5, 7, 6, 8);
        assertEquals(Result.DRAW, rules.result(s));
        assertEquals(-1, rules.turn(s));
    }

    @Test void theNinthMarkCanStillWin() {
        assertEquals(Result.WON_0, rules.result(play(0, 1, 2, 4, 3, 5, 7, 8, 6)));
    }

    @Test void nobodyMovesAfterTheEnd() {
        TicTacToe.State won = play(0, 3, 1, 4, 2);
        assertEquals(-1, rules.turn(won));
        assertTrue(rules.apply(won, 1, DuelOp.MOVE, "5").isEmpty());
        assertTrue(rules.apply(won, 0, DuelOp.MOVE, "5").isEmpty());
    }

    @Test void illegalMovesAreRefusedAndChangeNothing() {
        TicTacToe.State s = play(4);
        assertTrue(rules.apply(s, 0, DuelOp.MOVE, "0").isEmpty(), "not side 0's turn");
        assertTrue(rules.apply(s, 1, DuelOp.MOVE, "4").isEmpty(), "taken");
        for (String bad : new String[] {"", "9", "-1", "10", "a", " 1", "1 ", "01", "１", "1\n"}) {
            assertTrue(rules.apply(s, 1, DuelOp.MOVE, bad).isEmpty(), "'" + bad + "'");
        }
        assertTrue(rules.apply(s, 1, DuelOp.MOVE, null).isEmpty());
        assertTrue(rules.apply(s, 2, DuelOp.MOVE, "0").isEmpty());
        assertTrue(rules.apply(s, -1, DuelOp.MOVE, "0").isEmpty());
        assertTrue(rules.apply(null, 1, DuelOp.MOVE, "0").isEmpty());
        assertEquals("....X....", s.cells());
    }

    @Test void onlyMovesAreSteps() {
        TicTacToe.State s = play(4);
        for (DuelOp op : DuelOp.values()) {
            if (op != DuelOp.MOVE) assertTrue(rules.apply(s, 1, op, "0").isEmpty(), op.name());
        }
    }

    @Test void needsNoSetupDataAndHasNothingHidden() {
        assertTrue(rules.setupOk(""));
        assertFalse(rules.setupOk("x"));
        assertNull(rules.start("x", ""));
        assertNull(rules.start("", "x"));
        TicTacToe.State s = play(4);
        assertEquals("3", rules.compose(s, 1, null, "3"));
        assertEquals(Optional.empty(), rules.reveal(s, 1, null));
    }

    @Test void aStateIsAlwaysAWholeBoard() {
        assertEquals('X', play(4).at(4));
        assertEquals('.', play(4).at(0));
        assertEquals('.', play(4).at(-1));
        assertEquals('.', play(4).at(9));
    }
}
