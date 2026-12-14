package com.elongatedorange.ophone.core.duel.chess;

public record ChessMove(int from, int to, char promotion) {
    public static final int TEXT_MAX = 5;

    public ChessMove(int from, int to) {
        this(from, to, (char) 0);
    }

    public static ChessMove parse(String text) {
        if (text == null || text.length() < 4 || text.length() > TEXT_MAX) return null;
        int from = square(text.charAt(0), text.charAt(1)), to = square(text.charAt(2), text.charAt(3));
        if (from < 0 || to < 0 || from == to) return null;
        char promotion = 0;
        if (text.length() == TEXT_MAX) {
            promotion = text.charAt(4);
            if (promotion != 'q' && promotion != 'r' && promotion != 'b' && promotion != 'n') return null;
        }
        return new ChessMove(from, to, promotion);
    }

    static int square(char file, char rank) {
        return file < 'a' || file > 'h' || rank < '1' || rank > '8' ? -1 : (file - 'a') + 8 * (rank - '1');
    }

    public static String name(int square) {
        if (square < 0 || square > 63) return "??";
        return "" + (char) ('a' + square % 8) + (char) ('1' + square / 8);
    }

    public String text() {
        return name(from) + name(to) + (promotion == 0 ? "" : String.valueOf(promotion));
    }
}
