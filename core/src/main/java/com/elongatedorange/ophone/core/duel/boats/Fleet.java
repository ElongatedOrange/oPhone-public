package com.elongatedorange.ophone.core.duel.boats;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Random;

public record Fleet(List<Boat> boats) {
    public static final int SIZE = 8, SQUARES = SIZE * SIZE;
    public static final List<Integer> LENGTHS = List.of(4, 3, 3, 2, 2);
    public static final int HULL = 14;
    public static final int TEXT = 3 * 5;

    public static final char MISS = 'm', HIT = 'h';

    public record Boat(int col, int row, boolean across, int length) {
        public boolean inPond() {
            return col >= 0 && row >= 0 && length > 0 && (across ? col + length : col + 1) <= SIZE
                    && (across ? row + 1 : row + length) <= SIZE;
        }

        public int[] squares() {
            int[] out = new int[Math.max(0, length)];
            for (int i = 0; i < out.length; i++) out[i] = (across ? row : row + i) * SIZE + (across ? col + i : col);
            return out;
        }

        public int first() {
            return row * SIZE + col;
        }

        public boolean covers(int square) {
            int c = square % SIZE, r = square / SIZE;
            return square >= 0 && (across ? r == row && c >= col && c < col + length
                    : c == col && r >= row && r < row + length);
        }

        public Boat movedTo(int col, int row) {
            int maxCol = SIZE - (across ? length : 1), maxRow = SIZE - (across ? 1 : length);
            return new Boat(Math.max(0, Math.min(maxCol, col)), Math.max(0, Math.min(maxRow, row)), across, length);
        }

        public Boat turned() {
            return new Boat(col, row, !across, length).movedTo(col, row);
        }
    }

    public Fleet {
        boats = List.copyOf(boats);
    }

    private static final String FALLBACK = "00h02h04h60v06h";

    public boolean legal() {
        if (boats.size() != LENGTHS.size()) return false;
        for (int i = 1; i < boats.size(); i++) {
            Boat before = boats.get(i - 1), b = boats.get(i);
            if (before.length() == b.length() && before.first() >= b.first()) return false;
        }
        boolean[] taken = new boolean[SQUARES];
        for (int i = 0; i < boats.size(); i++) {
            Boat b = boats.get(i);
            if (b.length() != LENGTHS.get(i) || !b.inPond()) return false;
            for (int square : b.squares()) {
                if (taken[square]) return false;
                taken[square] = true;
            }
        }
        return true;
    }

    public Fleet canonical() {
        List<Boat> out = new ArrayList<>(boats);
        out.sort(java.util.Comparator.comparingInt((Boat b) -> -b.length()).thenComparingInt(Boat::first));
        return new Fleet(out);
    }

    public boolean playable() {
        return canonical().legal();
    }

    public int boatAt(int square) {
        for (int i = 0; i < boats.size(); i++) {
            if (boats.get(i).covers(square)) return i;
        }
        return -1;
    }

    public boolean overlaps(int boat) {
        for (int square : boats.get(boat).squares()) {
            for (int i = 0; i < boats.size(); i++) {
                if (i != boat && boats.get(i).covers(square)) return true;
            }
        }
        return false;
    }

    public Fleet with(int boat, Boat changed) {
        List<Boat> out = new ArrayList<>(boats);
        out.set(boat, changed);
        return new Fleet(out);
    }

    public char outcome(List<Integer> shots, int k) {
        int boat = boatAt(shots.get(k));
        if (boat < 0) return MISS;
        List<Integer> made = shots.subList(0, k + 1);
        for (int square : boats.get(boat).squares()) {
            if (!made.contains(square)) return HIT;
        }
        return (char) ('0' + boats.get(boat).length());
    }

    public boolean allSunk(List<Integer> shots) {
        for (Boat b : boats) {
            for (int square : b.squares()) {
                if (!shots.contains(square)) return false;
            }
        }
        return true;
    }

    public String format() {
        StringBuilder sb = new StringBuilder(TEXT);
        for (Boat b : boats) sb.append(b.col()).append(b.row()).append(b.across() ? 'h' : 'v');
        return sb.toString();
    }

    public static Optional<Fleet> parse(String text) {
        if (text == null || text.length() != TEXT) return Optional.empty();
        List<Boat> boats = new ArrayList<>();
        for (int i = 0; i < LENGTHS.size(); i++) {
            int col = text.charAt(3 * i) - '0', row = text.charAt(3 * i + 1) - '0';
            char way = text.charAt(3 * i + 2);
            if (col < 0 || col >= SIZE || row < 0 || row >= SIZE || (way != 'h' && way != 'v')) {
                return Optional.empty();
            }
            boats.add(new Boat(col, row, way == 'h', LENGTHS.get(i)));
        }
        return Optional.of(new Fleet(boats));
    }

    public static Fleet random(Random random) {
        for (int layout = 0; layout < RANDOM_TRIES; layout++) {
            List<Boat> boats = new ArrayList<>();
            boolean[] taken = new boolean[SQUARES];
            for (int length : LENGTHS) {
                Boat placed = null;
                for (int tries = 0; tries < 50 && placed == null; tries++) {
                    boolean across = random.nextBoolean();
                    Boat b = new Boat(random.nextInt(SIZE - (across ? length : 1) + 1),
                            random.nextInt(SIZE - (across ? 1 : length) + 1), across, length);
                    boolean free = true;
                    for (int square : b.squares()) free &= !taken[square];
                    if (free) placed = b;
                }
                if (placed == null) break;
                for (int square : placed.squares()) taken[square] = true;
                boats.add(placed);
            }
            if (boats.size() == LENGTHS.size()) return new Fleet(boats).canonical();
        }
        return parse(FALLBACK).orElseThrow();
    }

    static final int RANDOM_TRIES = 100;
}
