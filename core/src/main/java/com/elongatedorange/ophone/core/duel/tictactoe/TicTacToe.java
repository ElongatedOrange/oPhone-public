package com.elongatedorange.ophone.core.duel.tictactoe;

import com.elongatedorange.ophone.core.duel.DuelRules;
import com.elongatedorange.ophone.protocol.DuelOp;
import java.util.Optional;

public final class TicTacToe implements DuelRules<TicTacToe.State> {
    public static final char EMPTY = '.', X = 'X', O = 'O';

    private static final int[][] LINES = {
            {0, 1, 2}, {3, 4, 5}, {6, 7, 8}, {0, 3, 6}, {1, 4, 7}, {2, 5, 8}, {0, 4, 8}, {2, 4, 6}};

    public record State(String cells) {
        public char at(int cell) {
            return cell < 0 || cell >= cells.length() ? EMPTY : cells.charAt(cell);
        }

        public int[] winningLine() {
            for (int[] line : LINES) {
                char mark = at(line[0]);
                if (mark != EMPTY && mark == at(line[1]) && mark == at(line[2])) return line.clone();
            }
            return null;
        }

        private int marks() {
            int n = 0;
            for (int i = 0; i < cells.length(); i++) {
                if (cells.charAt(i) != EMPTY) n++;
            }
            return n;
        }
    }

    public static char markOf(int side) {
        return side == 0 ? X : O;
    }

    @Override
    public State start(String inviteData, String acceptData) {
        return "".equals(inviteData) && "".equals(acceptData) ? new State(".........") : null;
    }

    @Override
    public Optional<State> apply(State state, int side, DuelOp op, String data) {
        if (state == null || op != DuelOp.MOVE || data == null || data.length() != 1 || turn(state) != side) {
            return Optional.empty();
        }
        int cell = data.charAt(0) - '0';
        if (cell < 0 || cell > 8 || state.at(cell) != EMPTY) return Optional.empty();
        StringBuilder next = new StringBuilder(state.cells());
        next.setCharAt(cell, markOf(side));
        return Optional.of(new State(next.toString()));
    }

    @Override
    public int turn(State state) {
        return result(state) != Result.ONGOING ? -1 : state.marks() % 2;
    }

    @Override
    public Result result(State state) {
        int[] line = state.winningLine();
        if (line != null) return state.at(line[0]) == X ? Result.WON_0 : Result.WON_1;
        return state.marks() == 9 ? Result.DRAW : Result.ONGOING;
    }
}
