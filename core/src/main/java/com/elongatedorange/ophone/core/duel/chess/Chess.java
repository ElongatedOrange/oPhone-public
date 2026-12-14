package com.elongatedorange.ophone.core.duel.chess;

import com.elongatedorange.ophone.core.duel.DuelRules;
import com.elongatedorange.ophone.protocol.DuelOp;
import java.util.Optional;

public final class Chess implements DuelRules<ChessState> {
    public static final String VERSION = "chess1";

    @Override
    public String fixedSetup() {
        return VERSION;
    }

    @Override
    public boolean setupOk(String data) {
        return VERSION.equals(data);
    }

    @Override
    public ChessState start(String inviteData, String acceptData) {
        return VERSION.equals(inviteData) && VERSION.equals(acceptData) ? ChessState.initial() : null;
    }

    @Override
    public Optional<ChessState> apply(ChessState state, int side, DuelOp op, String data) {
        if (state == null || op != DuelOp.MOVE || data == null || data.length() > ChessMove.TEXT_MAX
                || side != turn(state)) {
            return Optional.empty();
        }
        ChessMove move = ChessMove.parse(data);
        return move == null ? Optional.empty() : state.play(move);
    }

    @Override
    public int turn(ChessState state) {
        if (state == null || state.ending() != ChessState.Ending.NONE) return -1;
        return state.whiteToMove() ? 0 : 1;
    }

    @Override
    public Result result(ChessState state) {
        return switch (state.ending()) {
            case NONE -> Result.ONGOING;
            case CHECKMATE -> state.whiteToMove() ? Result.WON_1 : Result.WON_0;
            case STALEMATE, REPETITION, FIFTY_MOVES, MATERIAL, MOVE_LIMIT -> Result.DRAW;
        };
    }
}
