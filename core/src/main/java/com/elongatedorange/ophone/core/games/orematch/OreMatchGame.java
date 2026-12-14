package com.elongatedorange.ophone.core.games.orematch;

import com.elongatedorange.ophone.core.games.SoloGame;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Deque;
import java.util.List;
import java.util.Random;

public final class OreMatchGame implements SoloGame {
    public static final int COLUMNS = 7;
    public static final int ROWS = 8;
    public static final int START_MOVES = 30;
    public static final int SWAP_TICKS = 5;
    public static final int CLEAR_TICKS = 7;
    public static final int FALL_TICKS = 9;
    public static final int RESHUFFLE_TICKS = 24;
    private static final int SHUFFLE_TRIES = 50;
    private static final int MIN_LINE = 3;

    public record Cell(int col, int row, Ore ore) {}

    public record Drop(int col, int fromRow, int toRow, Ore ore) {}

    public sealed interface Step {
        record Clear(List<Cell> cells, int chain, int points) implements Step {}

        record Fall(List<Drop> drops) implements Step {}

        record Reshuffle() implements Step {}
    }

    private final Ore[][] grid = new Ore[COLUMNS][ROWS];
    private final Random rng;
    private final Deque<Ore> forcedRefills = new ArrayDeque<>();
    private final List<Step> steps = new ArrayList<>();
    private final boolean settles;
    private int score;
    private int moves;
    private int settleTicks;

    public OreMatchGame(long seed) {
        this.rng = new Random(seed);
        this.moves = START_MOVES;
        this.settles = true;
        copyInto(playableBoard(SHUFFLE_TRIES));
    }

    OreMatchGame(Ore[][] grid, long seed, int moves, List<Ore> refills) {
        this(grid, seed, moves, refills, false);
    }

    OreMatchGame(Ore[][] grid, long seed, int moves, List<Ore> refills, boolean settles) {
        this.rng = new Random(seed);
        this.moves = moves;
        this.settles = settles;
        copyInto(grid);
        forcedRefills.addAll(refills);
    }

    public Ore at(int col, int row) {
        return grid[col][row];
    }

    @Override
    public int score() {
        return score;
    }

    public int movesLeft() {
        return moves;
    }

    @Override
    public boolean over() {
        return moves <= 0 && settleTicks == 0;
    }

    public boolean settling() {
        return settleTicks > 0;
    }

    public int settleTicks() {
        return settleTicks;
    }

    @Override
    public void tick() {
        if (settleTicks > 0) settleTicks--;
    }

    public static int ticks(Step step) {
        return switch (step) {
            case Step.Clear c -> CLEAR_TICKS;
            case Step.Fall f -> FALL_TICKS;
            case Step.Reshuffle r -> RESHUFFLE_TICKS;
        };
    }

    public List<Step> lastSteps() {
        return List.copyOf(steps);
    }

    public boolean swap(int c1, int r1, int c2, int r2) {
        if (moves <= 0 || settling() || !inBounds(c1, r1) || !inBounds(c2, r2)
                || Math.abs(c1 - c2) + Math.abs(r1 - r2) != 1) {
            return false;
        }
        if (!swapMakesLine(c1, r1, c2, r2)) {
            return false;
        }
        exchange(c1, r1, c2, r2);
        moves--;
        steps.clear();
        resolve();
        if (moves > 0 && !hasLegalMove()) {
            reshuffle();
        }
        if (settles) {
            settleTicks = SWAP_TICKS;
            for (Step step : steps) settleTicks += ticks(step);
        }
        return true;
    }

    boolean hasLegalMove() {
        return legalMove() != null;
    }

    int[] legalMove() {
        for (int c = 0; c < COLUMNS; c++) {
            for (int r = 0; r < ROWS; r++) {
                if (c + 1 < COLUMNS && swapMakesLine(c, r, c + 1, r)) return new int[] {c, r, c + 1, r};
                if (r + 1 < ROWS && swapMakesLine(c, r, c, r + 1)) return new int[] {c, r, c, r + 1};
            }
        }
        return null;
    }

    void reshuffle() {
        reshuffle(SHUFFLE_TRIES);
    }

    void reshuffle(int maxTries) {
        copyInto(playableBoard(maxTries));
        steps.add(new Step.Reshuffle());
    }

    static Ore[][] fallbackBoard() {
        Ore[][] g = new Ore[COLUMNS][ROWS];
        for (int c = 0; c < COLUMNS; c++) {
            for (int r = 0; r < ROWS; r++) {
                g[c][r] = Ore.values()[(c + 2 * r) % Ore.values().length];
            }
        }
        g[0][1] = Ore.COAL;
        return g;
    }

    private Ore[][] playableBoard(int maxTries) {
        for (int i = 0; i < maxTries; i++) {
            Ore[][] candidate = randomMatchFreeBoard();
            if (hasLegalMove(candidate)) {
                return candidate;
            }
        }
        return fallbackBoard();
    }

    private Ore[][] randomMatchFreeBoard() {
        Ore[][] g = new Ore[COLUMNS][ROWS];
        Ore[] all = Ore.values();
        for (int r = 0; r < ROWS; r++) {
            for (int c = 0; c < COLUMNS; c++) {
                Ore o;
                do {
                    o = all[rng.nextInt(all.length)];
                } while ((c >= 2 && g[c - 1][r] == o && g[c - 2][r] == o)
                        || (r >= 2 && g[c][r - 1] == o && g[c][r - 2] == o));
                g[c][r] = o;
            }
        }
        return g;
    }

    private boolean hasLegalMove(Ore[][] candidate) {
        OreMatchGame probe = new OreMatchGame(candidate, 0, START_MOVES, List.of());
        return probe.hasLegalMove();
    }

    private void copyInto(Ore[][] source) {
        for (int c = 0; c < COLUMNS; c++) {
            System.arraycopy(source[c], 0, grid[c], 0, ROWS);
        }
    }

    private static boolean inBounds(int c, int r) {
        return c >= 0 && c < COLUMNS && r >= 0 && r < ROWS;
    }

    private void exchange(int c1, int r1, int c2, int r2) {
        Ore t = grid[c1][r1];
        grid[c1][r1] = grid[c2][r2];
        grid[c2][r2] = t;
    }

    private boolean swapMakesLine(int c1, int r1, int c2, int r2) {
        exchange(c1, r1, c2, r2);
        boolean line = lineThrough(c1, r1) || lineThrough(c2, r2);
        exchange(c1, r1, c2, r2);
        return line;
    }

    private boolean lineThrough(int c, int r) {
        return run(c, r, 1, 0) >= MIN_LINE || run(c, r, 0, 1) >= MIN_LINE;
    }

    private int run(int c, int r, int dc, int dr) {
        Ore o = grid[c][r];
        int n = 1;
        for (int s = 1; inBounds(c + dc * s, r + dr * s) && grid[c + dc * s][r + dr * s] == o; s++) n++;
        for (int s = 1; inBounds(c - dc * s, r - dr * s) && grid[c - dc * s][r - dr * s] == o; s++) n++;
        return n;
    }

    private void resolve() {
        for (int chain = 1; ; chain++) {
            boolean[][] matched = new boolean[COLUMNS][ROWS];
            List<Cell> cells = new ArrayList<>();
            for (int c = 0; c < COLUMNS; c++) {
                for (int r = 0; r < ROWS; r++) {
                    if (lineThrough(c, r)) {
                        matched[c][r] = true;
                        cells.add(new Cell(c, r, grid[c][r]));
                    }
                }
            }
            if (cells.isEmpty()) {
                return;
            }
            int points = cells.size() * 10 * chain;
            score += points;
            steps.add(new Step.Clear(List.copyOf(cells), chain, points));
            for (Cell cell : cells) {
                grid[cell.col()][cell.row()] = null;
            }
            steps.add(new Step.Fall(collapseAndRefill()));
        }
    }

    private List<Drop> collapseAndRefill() {
        List<Drop> drops = new ArrayList<>();
        for (int c = 0; c < COLUMNS; c++) {
            int write = ROWS - 1;
            for (int r = ROWS - 1; r >= 0; r--) {
                Ore o = grid[c][r];
                if (o == null) continue;
                if (write != r) {
                    grid[c][write] = o;
                    grid[c][r] = null;
                    drops.add(new Drop(c, r, write, o));
                }
                write--;
            }
            int gaps = write + 1;
            for (int r = 0; r < gaps; r++) {
                Ore o = nextRefill();
                grid[c][r] = o;
                drops.add(new Drop(c, r - gaps, r, o));
            }
        }
        return List.copyOf(drops);
    }

    private Ore nextRefill() {
        Ore forced = forcedRefills.poll();
        return forced != null ? forced : Ore.values()[rng.nextInt(Ore.values().length)];
    }
}
