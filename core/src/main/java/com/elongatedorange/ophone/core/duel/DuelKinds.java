package com.elongatedorange.ophone.core.duel;

import com.elongatedorange.ophone.core.apps.duel.DuelBoard;
import com.elongatedorange.ophone.core.apps.duel.TicTacToeBoard;
import com.elongatedorange.ophone.core.duel.tictactoe.TicTacToe;
import com.elongatedorange.ophone.protocol.DuelKind;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.function.Supplier;

public final class DuelKinds {
    private record Kind(String title, DuelRules<?> rules, Supplier<DuelBoard> board) {}

    private static final Map<DuelKind, Kind> KINDS = new EnumMap<>(DuelKind.class);

    static {
        KINDS.put(DuelKind.TICTACTOE, new Kind("Tic-Tac-Toe", new TicTacToe(), TicTacToeBoard::new));
        KINDS.put(DuelKind.CHESS, new Kind("Chess", new com.elongatedorange.ophone.core.duel.chess.Chess(),
                com.elongatedorange.ophone.core.apps.duel.ChessBoard::new));
        KINDS.put(DuelKind.BOATS, new Kind("Boat Battle", new com.elongatedorange.ophone.core.duel.boats.Boats(),
                com.elongatedorange.ophone.core.apps.duel.BoatsBoard::new));
    }

    private DuelKinds() {}

    static Runnable replace(DuelKind kind, String title, DuelRules<?> rules, Supplier<DuelBoard> board) {
        Kind before = title == null ? KINDS.remove(kind) : KINDS.put(kind, new Kind(title, rules, board));
        return () -> {
            if (before == null) KINDS.remove(kind);
            else KINDS.put(kind, before);
        };
    }

    public static List<DuelKind> kinds() {
        return List.copyOf(KINDS.keySet());
    }

    public static DuelRules<?> rules(DuelKind kind) {
        Kind k = kind == null ? null : KINDS.get(kind);
        return k == null ? null : k.rules();
    }

    public static DuelBoard board(DuelKind kind) {
        Kind k = kind == null ? null : KINDS.get(kind);
        return k == null ? null : k.board().get();
    }

    public static String title(DuelKind kind) {
        Kind k = kind == null ? null : KINDS.get(kind);
        return k == null ? "Game" : k.title();
    }
}
