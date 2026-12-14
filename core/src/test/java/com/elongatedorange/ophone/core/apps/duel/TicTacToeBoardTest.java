package com.elongatedorange.ophone.core.apps.duel;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.elongatedorange.ophone.core.duel.DuelView;
import com.elongatedorange.ophone.core.duel.DuelView.Status;
import com.elongatedorange.ophone.core.duel.tictactoe.TicTacToe;
import com.elongatedorange.ophone.core.testing.RecordingCanvas;
import com.elongatedorange.ophone.protocol.DuelKind;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

@Timeout(60)
class TicTacToeBoardTest {
    final TicTacToeBoard board = new TicTacToeBoard();

    private static DuelView view(String cells, boolean myTurn) {
        return new DuelView("g", DuelKind.TICTACTOE, new UUID(1, 2), 0, cells == null ? Status.INVITED_BY_ME
                : Status.ACTIVE, cells == null ? null : new TicTacToe.State(cells), myTurn, 0, false);
    }

    private List<String> drawn(DuelView v) {
        RecordingCanvas c = new RecordingCanvas();
        board.draw(c, v, DuelScreen.BOARD_X, DuelScreen.BOARD_Y, DuelScreen.BOARD_W, DuelScreen.BOARD_H);
        return c.calls();
    }

    private static long coloured(List<String> calls, int argb) {
        return calls.stream().filter(s -> s.endsWith(", " + argb + ")")).count();
    }

    @Test void theBoardIsASquareInTheMiddleOfItsBoxWithNineCells() {
        List<String> calls = drawn(view(".........", true));
        float top = DuelScreen.BOARD_Y + (DuelScreen.BOARD_H - DuelScreen.BOARD_W) / 2;
        assertTrue(calls.getFirst().startsWith("fillRoundRect(" + DuelScreen.BOARD_X + ", " + top + ", "
                + DuelScreen.BOARD_W + ", " + DuelScreen.BOARD_W + ", "), calls.getFirst());
        assertEquals(9, coloured(calls, TicTacToeBoard.CELL));
        assertEquals(0, coloured(calls, TicTacToeBoard.CROSS));
        assertEquals(0, coloured(calls, TicTacToeBoard.RING));
        assertFalse(calls.stream().anyMatch(s -> s.startsWith("image(") || s.startsWith("text(")));
    }

    @Test void crossesAndRingsAreDrawnInTheirCellsAndTheWinningLineIsLit() {
        List<String> calls = drawn(view("XXXOO....", false));
        assertTrue(coloured(calls, TicTacToeBoard.CROSS) > 0);
        assertTrue(coloured(calls, TicTacToeBoard.RING) > 0);
        assertEquals(3, coloured(calls, TicTacToeBoard.WON_CELL));
        assertEquals(6, coloured(calls, TicTacToeBoard.CELL));
        long oneCross = coloured(drawn(view("X........", false)), TicTacToeBoard.CROSS);
        assertEquals(3 * oneCross, coloured(calls, TicTacToeBoard.CROSS));
    }

    @Test void aGameNotYetAcceptedIsAnEmptyBoard() {
        assertEquals(drawn(view(".........", false)), drawn(view(null, false)));
        assertNull(board.onTap(view(null, false), 180, 400));
    }

    @Test void aTapOnAnEmptyCellIsThatCellWhenItIsMyTurn() {
        DuelView mine = view("X...O....", true);
        drawn(mine);
        for (int cell = 0; cell < 9; cell++) {
            float[] at = board.cellCentre(cell);
            assertEquals(cell, board.cellAt(at[0], at[1]));
            assertEquals(cell == 0 || cell == 4 ? null : String.valueOf(cell), board.onTap(mine, at[0], at[1]));
            assertNull(board.onTap(view("X...O....", false), at[0], at[1]), "not my turn");
        }
        assertNull(board.onTap(mine, DuelScreen.BOARD_X + 1, DuelScreen.BOARD_Y + 1), "beside the board");
        assertNull(board.onTap(mine, -5, 1e9f));
        assertNull(board.onTap(null, 180, 400));
    }

    @Test void nothingIsAMoveBeforeTheBoardWasDrawn() {
        assertNull(new TicTacToeBoard().onTap(view(".........", true), 180, 400));
    }

    @Test void theSmallBoardShowsTheSamePositionAndTakesNoPlace() {
        RecordingCanvas c = new RecordingCanvas();
        board.drawMini(c, view("X...O....", false), 10, 20, 72);
        assertTrue(c.calls().getFirst().startsWith("fillRoundRect(10.0, 20.0, 72.0, 72.0, "));
        assertTrue(coloured(c.calls(), TicTacToeBoard.CROSS) > 0);
        assertTrue(coloured(c.calls(), TicTacToeBoard.RING) > 0);
        DuelView mine = view(".........", true);
        drawn(mine);
        float[] at = board.cellCentre(8);
        board.drawMini(c, mine, 10, 20, 72);
        assertEquals("8", board.onTap(mine, at[0], at[1]));
    }
}
