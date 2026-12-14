package com.elongatedorange.ophone.core.duel.chess;

import com.elongatedorange.ophone.protocol.Limits;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;

public final class ChessState {
    public static final char EMPTY = '.';
    public static final String START_FEN = "rnbqkbnr/pppppppp/8/8/8/8/PPPPPPPP/RNBQKBNR w KQkq - 0 1";
    public static final int MAX_PLIES = 1990;
    public static final int FIFTY_MOVES = 100;

    public enum Ending { NONE, CHECKMATE, STALEMATE, REPETITION, FIFTY_MOVES, MATERIAL, MOVE_LIMIT }

    private static final int WK = 1, WQ = 2, BK = 4, BQ = 8;
    private static final int[][] KNIGHT = {{1, 2}, {2, 1}, {2, -1}, {1, -2}, {-1, -2}, {-2, -1}, {-2, 1}, {-1, 2}};
    private static final int[][] DIRS = {{1, 0}, {-1, 0}, {0, 1}, {0, -1}, {1, 1}, {1, -1}, {-1, 1}, {-1, -1}};
    private static final char[] PROMOTIONS = {'q', 'r', 'b', 'n'};

    private final char[] sq;
    private final boolean white;
    private final int castling, ep, halfmove, plies;
    private final ChessMove last;
    private final String taken;
    private String[] seen;
    private List<ChessMove> legal;
    private Ending ending;

    private ChessState(char[] sq, boolean white, int castling, int ep, int halfmove, int plies, ChessMove last,
                       String taken) {
        this.sq = sq;
        this.white = white;
        this.castling = castling;
        this.ep = ep;
        this.halfmove = halfmove;
        this.plies = plies;
        this.last = last;
        this.taken = taken;
    }

    public static ChessState initial() {
        return fromFen(START_FEN);
    }

    public static ChessState fromFen(String fen) {
        return fromFen(fen, 0);
    }

    static ChessState fromFen(String fen, int plies) {
        if (fen == null || fen.length() > 100) return null;
        String[] part = fen.trim().split(" +");
        if (part.length < 4 || part.length > 6) return null;
        String[] ranks = part[0].split("/", -1);
        if (ranks.length != 8) return null;
        char[] b = new char[64];
        Arrays.fill(b, EMPTY);
        int kings = 0, kingsBlack = 0;
        for (int i = 0; i < 8; i++) {
            int rank = 7 - i, file = 0;
            for (char ch : ranks[i].toCharArray()) {
                if (ch >= '1' && ch <= '8') {
                    file += ch - '0';
                    continue;
                }
                if ("PNBRQKpnbrqk".indexOf(ch) < 0 || file > 7) return null;
                if ((ch == 'P' || ch == 'p') && (rank == 0 || rank == 7)) return null;
                if (ch == 'K') kings++;
                if (ch == 'k') kingsBlack++;
                b[file++ + 8 * rank] = ch;
            }
            if (file != 8) return null;
        }
        if (kings != 1 || kingsBlack != 1) return null;
        if (!part[1].equals("w") && !part[1].equals("b")) return null;
        boolean white = part[1].equals("w");
        int rights = 0;
        if (!part[2].equals("-")) {
            if (part[2].isEmpty() || part[2].length() > 4) return null;
            for (char ch : part[2].toCharArray()) {
                switch (ch) {
                    case 'K' -> rights |= b[4] == 'K' && b[7] == 'R' ? WK : 0;
                    case 'Q' -> rights |= b[4] == 'K' && b[0] == 'R' ? WQ : 0;
                    case 'k' -> rights |= b[60] == 'k' && b[63] == 'r' ? BK : 0;
                    case 'q' -> rights |= b[60] == 'k' && b[56] == 'r' ? BQ : 0;
                    default -> {
                        return null;
                    }
                }
            }
        }
        int passed = -1;
        if (!part[3].equals("-")) {
            int s = part[3].length() == 2 ? ChessMove.square(part[3].charAt(0), part[3].charAt(1)) : -1;
            if (s < 0) return null;
            if (white && s / 8 == 5 && b[s] == EMPTY && b[s - 8] == 'p' && b[s + 8] == EMPTY) passed = s;
            if (!white && s / 8 == 2 && b[s] == EMPTY && b[s + 8] == 'P' && b[s - 8] == EMPTY) passed = s;
        }
        int clock = 0;
        if (part.length > 4) {
            if (!part[4].matches("[0-9]{1,4}")) return null;
            clock = Integer.parseInt(part[4]);
        }
        if (part.length > 5 && !part[5].matches("[0-9]{1,5}")) return null;
        ChessState state = new ChessState(b, white, rights, passed, clock, plies, null, "");
        if (state.kingAttacked(!white)) return null;
        state.seen = new String[] {state.key()};
        return state;
    }

    public static boolean isWhite(char piece) {
        return piece >= 'A' && piece <= 'Z';
    }

    public char at(int square) {
        return square < 0 || square > 63 ? EMPTY : sq[square];
    }

    public boolean whiteToMove() {
        return white;
    }

    public ChessMove lastMove() {
        return last;
    }

    public int halfmoveClock() {
        return halfmove;
    }

    public int plies() {
        return plies;
    }

    public int repetitions() {
        int n = 0;
        String now = seen[seen.length - 1];
        for (String key : seen) {
            if (key.equals(now)) n++;
        }
        return n;
    }

    public String taken(boolean ofWhite) {
        StringBuilder out = new StringBuilder();
        for (char kind : "QRBNP".toCharArray()) {
            char piece = ofWhite ? kind : Character.toLowerCase(kind);
            for (int i = 0; i < taken.length(); i++) {
                if (taken.charAt(i) == piece) out.append(piece);
            }
        }
        return out.toString();
    }

    public int kingSquare(boolean ofWhite) {
        char king = ofWhite ? 'K' : 'k';
        for (int s = 0; s < 64; s++) {
            if (sq[s] == king) return s;
        }
        return -1;
    }

    public boolean inCheck() {
        return kingAttacked(white);
    }

    private boolean kingAttacked(boolean ofWhite) {
        int king = kingSquare(ofWhite);
        return king >= 0 && attacked(king, !ofWhite);
    }

    public String fen() {
        StringBuilder out = new StringBuilder();
        for (int rank = 7; rank >= 0; rank--) {
            int empty = 0;
            for (int file = 0; file < 8; file++) {
                char piece = sq[file + 8 * rank];
                if (piece == EMPTY) {
                    empty++;
                    continue;
                }
                if (empty > 0) out.append(empty);
                empty = 0;
                out.append(piece);
            }
            if (empty > 0) out.append(empty);
            if (rank > 0) out.append('/');
        }
        out.append(white ? " w " : " b ");
        if (castling == 0) out.append('-');
        if ((castling & WK) != 0) out.append('K');
        if ((castling & WQ) != 0) out.append('Q');
        if ((castling & BK) != 0) out.append('k');
        if ((castling & BQ) != 0) out.append('q');
        out.append(' ').append(ep < 0 ? "-" : ChessMove.name(ep));
        return out.append(' ').append(halfmove).append(' ').append(plies / 2 + 1).toString();
    }

    @Override
    public String toString() {
        return fen();
    }

    private String key() {
        boolean takable = false;
        if (ep >= 0) {
            for (ChessMove m : legalMoves()) {
                if (m.to() == ep && (sq[m.from()] == 'P' || sq[m.from()] == 'p')) takable = true;
            }
        }
        return new String(sq) + (white ? 'w' : 'b') + (char) ('a' + castling) + (takable ? ChessMove.name(ep) : "-");
    }

    public List<ChessMove> legalMoves() {
        if (legal == null) {
            List<ChessMove> out = new ArrayList<>(40);
            for (ChessMove m : pseudoLegal()) {
                if (!after(m).kingAttacked(white)) out.add(m);
            }
            legal = List.copyOf(out);
        }
        return legal;
    }

    public List<ChessMove> legalFrom(int square) {
        List<ChessMove> out = new ArrayList<>();
        for (ChessMove m : legalMoves()) {
            if (m.from() == square) out.add(m);
        }
        return out;
    }

    public Optional<ChessState> play(ChessMove move) {
        if (move == null || ending() != Ending.NONE || !legalMoves().contains(move)) return Optional.empty();
        ChessState next = after(move);
        String key = next.key();
        if (next.halfmove == 0) {
            next.seen = new String[] {key};
        } else {
            next.seen = Arrays.copyOf(seen, seen.length + 1);
            next.seen[seen.length] = key;
        }
        return Optional.of(next);
    }

    public Ending ending() {
        if (ending == null) ending = findEnding();
        return ending;
    }

    private Ending findEnding() {
        if (legalMoves().isEmpty()) return inCheck() ? Ending.CHECKMATE : Ending.STALEMATE;
        if (bareKings()) return Ending.MATERIAL;
        if (repetitions() >= 3) return Ending.REPETITION;
        if (halfmove >= FIFTY_MOVES) return Ending.FIFTY_MOVES;
        if (plies >= MAX_PLIES) return Ending.MOVE_LIMIT;
        return Ending.NONE;
    }

    private boolean bareKings() {
        int minors = 0;
        for (char piece : sq) {
            switch (piece) {
                case EMPTY, 'K', 'k' -> { }
                case 'B', 'b', 'N', 'n' -> minors++;
                default -> {
                    return false;
                }
            }
        }
        return minors <= 1;
    }

    private ChessState after(ChessMove m) {
        char[] b = sq.clone();
        int from = m.from(), to = m.to();
        char piece = b[from];
        char prey = b[to];
        boolean pawn = piece == 'P' || piece == 'p';
        int passed = -1;
        b[from] = EMPTY;
        if (pawn) {
            if (to == ep) {
                prey = b[to + (white ? -8 : 8)];
                b[to + (white ? -8 : 8)] = EMPTY;
            } else if (Math.abs(to - from) == 16) {
                passed = (from + to) / 2;
            }
            if (m.promotion() != 0) piece = white ? Character.toUpperCase(m.promotion()) : m.promotion();
        } else if ((piece == 'K' || piece == 'k') && Math.abs(to - from) == 2) {
            int rookFrom = to > from ? from + 3 : from - 4, rookTo = to > from ? from + 1 : from - 1;
            b[rookTo] = b[rookFrom];
            b[rookFrom] = EMPTY;
        }
        b[to] = piece;
        int rights = castling & ~rightsOf(from) & ~rightsOf(to);
        boolean capture = prey != EMPTY;
        return new ChessState(b, !white, rights, passed, pawn || capture ? 0 : halfmove + 1, plies + 1, m,
                capture ? taken + prey : taken);
    }

    private static int rightsOf(int square) {
        return switch (square) {
            case 0 -> WQ;
            case 4 -> WK | WQ;
            case 7 -> WK;
            case 56 -> BQ;
            case 60 -> BK | BQ;
            case 63 -> BK;
            default -> 0;
        };
    }

    private List<ChessMove> pseudoLegal() {
        List<ChessMove> out = new ArrayList<>(48);
        for (int s = 0; s < 64; s++) {
            char piece = sq[s];
            if (piece == EMPTY || isWhite(piece) != white) continue;
            switch (Character.toLowerCase(piece)) {
                case 'p' -> pawn(out, s);
                case 'n' -> {
                    for (int[] d : KNIGHT) step(out, s, d[0], d[1]);
                }
                case 'b' -> slide(out, s, 4, 8);
                case 'r' -> slide(out, s, 0, 4);
                case 'q' -> slide(out, s, 0, 8);
                case 'k' -> {
                    for (int[] d : DIRS) step(out, s, d[0], d[1]);
                    castle(out, s);
                }
                default -> { }
            }
        }
        return out;
    }

    private void pawn(List<ChessMove> out, int s) {
        int file = s % 8, rank = s / 8, dir = white ? 1 : -1;
        int ahead = s + 8 * dir;
        if (sq[ahead] == EMPTY) {
            pawnTo(out, s, ahead);
            if (rank == (white ? 1 : 6) && sq[ahead + 8 * dir] == EMPTY) out.add(new ChessMove(s, ahead + 8 * dir));
        }
        for (int df = -1; df <= 1; df += 2) {
            if (file + df < 0 || file + df > 7) continue;
            int to = ahead + df;
            char target = sq[to];
            if (to == ep || (target != EMPTY && isWhite(target) != white)) pawnTo(out, s, to);
        }
    }

    private void pawnTo(List<ChessMove> out, int from, int to) {
        if (to / 8 == (white ? 7 : 0)) {
            for (char promotion : PROMOTIONS) out.add(new ChessMove(from, to, promotion));
        } else {
            out.add(new ChessMove(from, to));
        }
    }

    private void step(List<ChessMove> out, int s, int df, int dr) {
        int file = s % 8 + df, rank = s / 8 + dr;
        if (file < 0 || file > 7 || rank < 0 || rank > 7) return;
        char target = sq[file + 8 * rank];
        if (target == EMPTY || isWhite(target) != white) out.add(new ChessMove(s, file + 8 * rank));
    }

    private void slide(List<ChessMove> out, int s, int firstDir, int endDir) {
        for (int d = firstDir; d < endDir; d++) {
            int file = s % 8 + DIRS[d][0], rank = s / 8 + DIRS[d][1];
            while (file >= 0 && file <= 7 && rank >= 0 && rank <= 7) {
                char target = sq[file + 8 * rank];
                if (target == EMPTY || isWhite(target) != white) out.add(new ChessMove(s, file + 8 * rank));
                if (target != EMPTY) break;
                file += DIRS[d][0];
                rank += DIRS[d][1];
            }
        }
    }

    private void castle(List<ChessMove> out, int s) {
        int home = white ? 4 : 60;
        if (s != home) return;
        char rook = white ? 'R' : 'r';
        if ((castling & (white ? WK : BK)) != 0 && sq[home + 1] == EMPTY && sq[home + 2] == EMPTY
                && sq[home + 3] == rook && !attacked(home, !white) && !attacked(home + 1, !white)
                && !attacked(home + 2, !white)) {
            out.add(new ChessMove(home, home + 2));
        }
        if ((castling & (white ? WQ : BQ)) != 0 && sq[home - 1] == EMPTY && sq[home - 2] == EMPTY
                && sq[home - 3] == EMPTY && sq[home - 4] == rook && !attacked(home, !white)
                && !attacked(home - 1, !white) && !attacked(home - 2, !white)) {
            out.add(new ChessMove(home, home - 2));
        }
    }

    private boolean attacked(int s, boolean byWhite) {
        int file = s % 8, rank = s / 8;
        int pawnRank = rank + (byWhite ? -1 : 1);
        char pawn = byWhite ? 'P' : 'p';
        if (pawnRank >= 0 && pawnRank <= 7) {
            if (file > 0 && sq[file - 1 + 8 * pawnRank] == pawn) return true;
            if (file < 7 && sq[file + 1 + 8 * pawnRank] == pawn) return true;
        }
        char knight = byWhite ? 'N' : 'n', king = byWhite ? 'K' : 'k';
        for (int[] d : KNIGHT) {
            int f = file + d[0], r = rank + d[1];
            if (f >= 0 && f <= 7 && r >= 0 && r <= 7 && sq[f + 8 * r] == knight) return true;
        }
        char queen = byWhite ? 'Q' : 'q', rook = byWhite ? 'R' : 'r', bishop = byWhite ? 'B' : 'b';
        for (int d = 0; d < 8; d++) {
            int f = file + DIRS[d][0], r = rank + DIRS[d][1];
            if (f >= 0 && f <= 7 && r >= 0 && r <= 7 && sq[f + 8 * r] == king) return true;
            while (f >= 0 && f <= 7 && r >= 0 && r <= 7) {
                char piece = sq[f + 8 * r];
                if (piece != EMPTY) {
                    if (piece == queen || piece == (d < 4 ? rook : bishop)) return true;
                    break;
                }
                f += DIRS[d][0];
                r += DIRS[d][1];
            }
        }
        return false;
    }
}
