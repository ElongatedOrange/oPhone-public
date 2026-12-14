package com.elongatedorange.ophone.core.games.sweep;

import com.elongatedorange.ophone.core.games.SoloGame;
import java.util.ArrayDeque;
import java.util.Random;

public final class SweepGame implements SoloGame {
    public static final int COLUMNS = 9, ROWS = 12, CREEPERS = 20, SAFE = COLUMNS * ROWS - CREEPERS;
    public static final int CELL_POINTS = 10, BONUS_PER_SECOND = 5, PAR_SECONDS = 600;
    public static final int MIN_RUN_TICKS = 141;
    public static final int REVEAL_TICKS = 30, CHEER_TICKS = 24;

    public enum Status { PLAYING, WON, LOST }

    private final Random random;
    private final boolean[][] creeper = new boolean[COLUMNS][ROWS];
    private final boolean[][] open = new boolean[COLUMNS][ROWS];
    private final boolean[][] flag = new boolean[COLUMNS][ROWS];
    private final int[][] around = new int[COLUMNS][ROWS];
    private boolean placed;
    private int creepers = CREEPERS;
    private int opened;
    private int flags;
    private int ticks;
    private Status status = Status.PLAYING;
    private int endedTick = -1;
    private int overTick = -1;
    private int bonus;
    private int struckColumn = -1, struckRow = -1;
    private boolean over;

    public SweepGame(long seed) {
        random = new Random(seed);
    }

    SweepGame(boolean[][] creepers) {
        random = new Random(0);
        int n = 0;
        for (int c = 0; c < COLUMNS; c++) {
            for (int r = 0; r < ROWS; r++) {
                creeper[c][r] = creepers[c][r];
                if (creepers[c][r]) n++;
            }
        }
        this.creepers = n;
        count();
        placed = true;
    }

    public boolean uncover(int col, int row) {
        if (status != Status.PLAYING || !inField(col, row) || flag[col][row]) return false;
        if (open[col][row]) return openAround(col, row);
        if (!placed) place(col, row);
        if (creeper[col][row]) {
            strike(col, row);
            return true;
        }
        flood(col, row);
        checkWon();
        return true;
    }

    public boolean toggleFlag(int col, int row) {
        if (status != Status.PLAYING || !inField(col, row) || open[col][row]) return false;
        flag[col][row] = !flag[col][row];
        flags += flag[col][row] ? 1 : -1;
        return true;
    }

    private boolean openAround(int col, int row) {
        int number = around[col][row];
        if (number == 0) return false;
        int flagged = 0, covered = 0;
        for (int c = Math.max(0, col - 1); c <= Math.min(COLUMNS - 1, col + 1); c++) {
            for (int r = Math.max(0, row - 1); r <= Math.min(ROWS - 1, row + 1); r++) {
                if (flag[c][r]) flagged++;
                else if (!open[c][r]) covered++;
            }
        }
        if (flagged != number || covered == 0) return false;
        for (int c = Math.max(0, col - 1); c <= Math.min(COLUMNS - 1, col + 1); c++) {
            for (int r = Math.max(0, row - 1); r <= Math.min(ROWS - 1, row + 1); r++) {
                if (!flag[c][r] && !open[c][r] && creeper[c][r]) {
                    strike(c, r);
                    return true;
                }
            }
        }
        for (int c = Math.max(0, col - 1); c <= Math.min(COLUMNS - 1, col + 1); c++) {
            for (int r = Math.max(0, row - 1); r <= Math.min(ROWS - 1, row + 1); r++) {
                if (!flag[c][r] && !open[c][r]) flood(c, r);
            }
        }
        checkWon();
        return true;
    }

    private void flood(int col, int row) {
        ArrayDeque<int[]> todo = new ArrayDeque<>();
        open[col][row] = true;
        opened++;
        todo.add(new int[] {col, row});
        while (!todo.isEmpty()) {
            int[] at = todo.poll();
            if (around[at[0]][at[1]] != 0) continue;
            for (int c = Math.max(0, at[0] - 1); c <= Math.min(COLUMNS - 1, at[0] + 1); c++) {
                for (int r = Math.max(0, at[1] - 1); r <= Math.min(ROWS - 1, at[1] + 1); r++) {
                    if (open[c][r] || flag[c][r]) continue;
                    open[c][r] = true;
                    opened++;
                    todo.add(new int[] {c, r});
                }
            }
        }
    }

    private void strike(int col, int row) {
        struckColumn = col;
        struckRow = row;
        end(Status.LOST, REVEAL_TICKS);
    }

    private void checkWon() {
        if (opened < COLUMNS * ROWS - creepers) return;
        end(Status.WON, CHEER_TICKS);
        bonus = BONUS_PER_SECOND * Math.max(0, PAR_SECONDS - endedSeconds());
    }

    private void end(Status how, int shownFor) {
        status = how;
        endedTick = ticks;
        overTick = Math.max(ticks + shownFor, MIN_RUN_TICKS);
    }

    private void place(int firstCol, int firstRow) {
        int[] free = new int[COLUMNS * ROWS];
        int n = 0;
        for (int c = 0; c < COLUMNS; c++) {
            for (int r = 0; r < ROWS; r++) {
                if (Math.abs(c - firstCol) <= 1 && Math.abs(r - firstRow) <= 1) continue;
                free[n++] = c * ROWS + r;
            }
        }
        for (int i = 0; i < creepers; i++) {
            int pick = i + random.nextInt(n - i);
            int cell = free[pick];
            free[pick] = free[i];
            creeper[cell / ROWS][cell % ROWS] = true;
        }
        count();
        placed = true;
    }

    private void count() {
        for (int col = 0; col < COLUMNS; col++) {
            for (int row = 0; row < ROWS; row++) {
                int n = 0;
                for (int c = Math.max(0, col - 1); c <= Math.min(COLUMNS - 1, col + 1); c++) {
                    for (int r = Math.max(0, row - 1); r <= Math.min(ROWS - 1, row + 1); r++) {
                        if (creeper[c][r] && (c != col || r != row)) n++;
                    }
                }
                around[col][row] = n;
            }
        }
    }

    private static boolean inField(int col, int row) {
        return col >= 0 && row >= 0 && col < COLUMNS && row < ROWS;
    }

    @Override
    public void tick() {
        if (over) return;
        ticks++;
        if (status != Status.PLAYING && ticks >= overTick) over = true;
    }

    @Override public boolean over() { return over; }

    @Override public int score() { return opened * CELL_POINTS + bonus; }

    public Status status() { return status; }

    public boolean started() { return placed; }

    public boolean open(int col, int row) { return open[col][row]; }

    public boolean flagged(int col, int row) { return flag[col][row]; }

    public boolean creeper(int col, int row) { return creeper[col][row]; }

    public int number(int col, int row) { return open[col][row] ? around[col][row] : -1; }

    public int opened() { return opened; }

    public int flags() { return flags; }

    public int creepersLeft() { return Math.max(0, creepers - flags); }

    public int ticks() { return ticks; }

    public int endedTick() { return endedTick; }

    public int overTick() { return overTick; }

    public int endedSeconds() { return ((endedTick < 0 ? ticks : endedTick) + 19) / 20; }

    public int struckColumn() { return struckColumn; }

    public int struckRow() { return struckRow; }
}
