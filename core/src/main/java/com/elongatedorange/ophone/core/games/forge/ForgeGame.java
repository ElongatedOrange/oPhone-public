package com.elongatedorange.ophone.core.games.forge;

import com.elongatedorange.ophone.core.games.SoloGame;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Deque;
import java.util.List;
import java.util.Random;

public final class ForgeGame implements SoloGame {
    public static final int SIZE = 5, CELLS = SIZE * SIZE;
    public static final int EMPTY = 0, COAL = 1, COPPER = 2, IRON = 3, GOLD = 4, REDSTONE = 5, EMERALD = 6,
            DIAMOND = 7, NETHERITE = 8, COBBLE = 9;
    public static final int DROP_TICKS = 4, FUSE_TICKS = 10, END_TICKS = 30;
    public static final int GROUP = 3, CLEAR_POINTS = 50_000;
    private static final int[] FIRST_MIX = {6, 3, 1}, DEEP_MIX = {4, 3, 3};
    public static final int DEEPEST_LOW = GOLD, UNDER_TOP = 3;
    public static final int ORPHAN_SHARE = 2;
    public static final int COBBLE_FROM = 40;
    public static final int MAX_SCORE = 2_000_000, PER_SECOND = 2000, MIN_SECONDS = 10;
    private static final int MIN_TICKS = (MIN_SECONDS - 1) * 20 + 1;

    public enum Phase { IDLE, DROP, FUSE, END }

    public record Fuse(int cell, int tier, List<Integer> from, int step, int points, List<Integer> cobble) {}

    private final Random rng;
    private final int[] board = new int[CELLS];
    private final Deque<Integer> scripted = new ArrayDeque<>();
    private int next, afterNext;
    private int dealt;
    private int placements;
    private int ticks;
    private int points;
    private int highest;
    private Phase phase = Phase.IDLE;
    private int busy;
    private int active = -1;
    private int queued = -1;
    private int step;
    private int fuses;
    private Fuse lastFuse;
    private int endTicks;
    private boolean over;

    public ForgeGame(long seed) {
        this(seed, new int[CELLS]);
    }

    ForgeGame(long seed, int[] start, int... upcoming) {
        if (start.length != CELLS) throw new IllegalArgumentException("board of " + start.length);
        rng = new Random(seed);
        System.arraycopy(start, 0, board, 0, CELLS);
        for (int ore : upcoming) scripted.add(ore);
        next = draw();
        afterNext = draw();
    }

    public int at(int cell) { return board[cell]; }

    public int next() { return next; }

    public int afterNext() { return afterNext; }

    public int placements() { return placements; }

    public int ticks() { return ticks; }

    public int points() { return points; }

    public int highest() { return highest; }

    public Phase phase() { return phase; }

    public int busy() { return busy; }

    public int activeCell() { return active; }

    public int queued() { return queued; }

    public Fuse lastFuse() { return lastFuse; }

    public int fuses() { return fuses; }

    public int endTicks() { return endTicks; }

    public boolean idle() { return phase == Phase.IDLE && !over; }

    @Override public boolean over() { return over; }

    @Override
    public int score() {
        if (ticks < MIN_TICKS) return 0;
        return (int) Math.min(points, allowance());
    }

    private long allowance() {
        return (long) PER_SECOND * ((ticks + 19) / 20);
    }

    public boolean place(int cell) {
        if (over || phase == Phase.END || cell < 0 || cell >= CELLS || board[cell] != EMPTY) return false;
        if (phase != Phase.IDLE) {
            queued = cell;
            return true;
        }
        put(cell);
        return true;
    }

    private void put(int cell) {
        board[cell] = deal();
        placements++;
        active = cell;
        step = 0;
        queued = -1;
        phase = Phase.DROP;
        busy = DROP_TICKS;
    }

    int deal() {
        int ore = next;
        next = afterNext;
        afterNext = draw();
        return ore;
    }

    private int draw() {
        dealt++;
        if (!scripted.isEmpty()) return scripted.poll();
        if (dealt >= COBBLE_FROM && rng.nextInt(10) == 0) return COBBLE;
        int top = 0;
        boolean[] present = new boolean[COBBLE + 1];
        for (int ore : board) {
            present[ore] = true;
            if (ore != COBBLE) top = Math.max(top, ore);
        }
        int low = Math.max(COAL, Math.min(DEEPEST_LOW, top - UNDER_TOP));
        int[] mix = low == COAL ? FIRST_MIX : DEEP_MIX;
        int[] share = new int[NETHERITE + 1];
        int all = 0;
        for (int tier = COAL; tier < low + mix.length; tier++) {
            share[tier] = tier >= low ? mix[tier - low] : present[tier] ? ORPHAN_SHARE : 0;
            all += share[tier];
        }
        int roll = rng.nextInt(all);
        for (int tier = COAL; ; tier++) {
            roll -= share[tier];
            if (roll < 0) return tier;
        }
    }

    @Override
    public void tick() {
        if (over) return;
        ticks++;
        switch (phase) {
            case DROP, FUSE -> {
                if (--busy <= 0) resolve();
            }
            case END -> {
                endTicks++;
                if (endTicks >= END_TICKS && ticks >= MIN_TICKS && points <= allowance()) over = true;
            }
            case IDLE -> { }
        }
    }

    private void resolve() {
        int tier = board[active];
        if (tier >= COAL && tier <= NETHERITE) {
            List<Integer> group = group(board, active);
            if (group.size() >= GROUP) {
                fuse(tier, group);
                return;
            }
        }
        phase = Phase.IDLE;
        for (int ore : board) {
            if (ore == EMPTY) {
                if (queued >= 0 && board[queued] == EMPTY) put(queued);
                queued = -1;
                return;
            }
        }
        queued = -1;
        phase = Phase.END;
    }

    private void fuse(int tier, List<Integer> group) {
        step++;
        List<Integer> from = new ArrayList<>();
        List<Integer> cobble = new ArrayList<>();
        for (int cell : group) {
            if (cell != active) from.add(cell);
            board[cell] = EMPTY;
        }
        for (int cell : group) {
            for (int n : neighbours(cell)) {
                if (board[n] == COBBLE) {
                    board[n] = EMPTY;
                    cobble.add(n);
                }
            }
        }
        from.sort(null);
        cobble.sort(null);
        int earned;
        if (tier == NETHERITE) {
            earned = CLEAR_POINTS;
        } else {
            board[active] = tier + 1;
            highest = Math.max(highest, tier + 1);
            earned = fusePoints(tier + 1) * step;
        }
        points = (int) Math.min(MAX_SCORE, (long) points + earned);
        lastFuse = new Fuse(active, tier, List.copyOf(from), step, earned, List.copyOf(cobble));
        fuses++;
        phase = Phase.FUSE;
        busy = FUSE_TICKS;
    }

    public static int fusePoints(int made) {
        int p = 10;
        for (int t = COPPER; t < made; t++) p *= 3;
        return p;
    }

    static List<Integer> group(int[] board, int cell) {
        int tier = board[cell];
        List<Integer> group = new ArrayList<>();
        boolean[] seen = new boolean[CELLS];
        group.add(cell);
        seen[cell] = true;
        for (int i = 0; i < group.size(); i++) {
            for (int n : neighbours(group.get(i))) {
                if (!seen[n] && board[n] == tier) {
                    seen[n] = true;
                    group.add(n);
                }
            }
        }
        return group;
    }

    static int[] neighbours(int cell) {
        int col = cell % SIZE, row = cell / SIZE;
        int[] out = new int[4];
        int n = 0;
        if (row > 0) out[n++] = cell - SIZE;
        if (col > 0) out[n++] = cell - 1;
        if (col < SIZE - 1) out[n++] = cell + 1;
        if (row < SIZE - 1) out[n++] = cell + SIZE;
        return Arrays.copyOf(out, n);
    }

    static int settle(int[] board, int cell, int ore) {
        board[cell] = ore;
        if (ore < COAL || ore > NETHERITE) return 0;
        int total = 0;
        for (int step = 1; ; step++) {
            int tier = board[cell];
            List<Integer> group = group(board, cell);
            if (group.size() < GROUP) return total;
            for (int c : group) board[c] = EMPTY;
            for (int c : group) {
                for (int n : neighbours(c)) if (board[n] == COBBLE) board[n] = EMPTY;
            }
            if (tier == NETHERITE) return total + CLEAR_POINTS;
            board[cell] = tier + 1;
            total += fusePoints(tier + 1) * step;
        }
    }

    static int worth(int[] board, int cell, int ore) {
        return settle(board.clone(), cell, ore);
    }

    int[] cells() { return board.clone(); }
}
