package com.elongatedorange.ophone.core.games.burrow;

import com.elongatedorange.ophone.core.games.SoloGame;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import java.util.Random;

public final class BurrowGame implements SoloGame {
    public static final int COLS = 15, ROWS = 22, CELLS = COLS * ROWS;
    public static final int CRUMB_POINTS = 10;
    public static final int START_INTERVAL = 6, MIN_INTERVAL = 3, CRUMBS_PER_QUICKEN = 8;
    public static final int CRUMBS_PER_BLOCK = 5, BLOCK_CLEARANCE = 4, BLOCK_AHEAD_CLEARANCE = 6;
    public static final int START_LENGTH = 3, START_X = 7, START_Y = 11;
    public static final int MAX_QUEUED = 2;

    public enum Dir {
        UP(0, -1), RIGHT(1, 0), DOWN(0, 1), LEFT(-1, 0);

        public final int dx, dy;

        Dir(int dx, int dy) {
            this.dx = dx;
            this.dy = dy;
        }

        public Dir opposite() {
            return values()[(ordinal() + 2) % 4];
        }
    }

    private static final byte FREE = 0, BODY = 1, BLOCK = 2;
    private static final int NONE = -1;

    private final Random rng;
    private final boolean blocksAppear;
    private final byte[] grid = new byte[CELLS];
    private final List<Integer> body = new ArrayList<>();
    private final Deque<Dir> queued = new ArrayDeque<>();
    private Dir heading = Dir.RIGHT;
    private int crumb = NONE;
    private int leftByTail = NONE;
    private int lastBlock = NONE;
    private int sinceStep;
    private int steps;
    private int crumbs;
    private int blocks;
    private boolean over;
    private boolean won;

    public BurrowGame(long seed) {
        this(seed, true);
    }

    BurrowGame(long seed, boolean blocksAppear) {
        this.rng = new Random(seed);
        this.blocksAppear = blocksAppear;
        for (int i = 0; i < START_LENGTH; i++) {
            int cell = cell(START_X - i, START_Y);
            body.add(cell);
            grid[cell] = BODY;
        }
        placeCrumb();
    }

    private static int cell(int x, int y) {
        return y * COLS + x;
    }

    private static boolean inside(int x, int y) {
        return x >= 0 && x < COLS && y >= 0 && y < ROWS;
    }

    @Override public int score() { return crumbs * CRUMB_POINTS; }

    @Override public boolean over() { return over; }

    public boolean won() { return won; }

    public int crumbs() { return crumbs; }

    public int blocks() { return blocks; }

    public int length() { return body.size(); }

    public int segmentX(int i) { return body.get(i) % COLS; }

    public int segmentY(int i) { return body.get(i) / COLS; }

    public int previousX(int i) { return previous(i) % COLS; }

    public int previousY(int i) { return previous(i) / COLS; }

    private int previous(int i) {
        if (steps == 0) return body.get(i);
        if (i + 1 < body.size()) return body.get(i + 1);
        return leftByTail == NONE ? body.get(i) : leftByTail;
    }

    public Dir heading() { return heading; }

    public Dir planned() { return queued.isEmpty() ? heading : queued.peekLast(); }

    public Dir next() { return queued.isEmpty() ? heading : queued.peekFirst(); }

    public boolean hasCrumb() { return crumb != NONE; }

    public int crumbX() { return crumb % COLS; }

    public int crumbY() { return crumb / COLS; }

    public boolean blockAt(int x, int y) { return inside(x, y) && grid[cell(x, y)] == BLOCK; }

    public boolean bodyAt(int x, int y) { return inside(x, y) && grid[cell(x, y)] == BODY; }

    public boolean blocked(int x, int y) { return !inside(x, y) || grid[cell(x, y)] != FREE; }

    public int lastBlock() { return lastBlock; }

    public int interval() {
        return Math.max(MIN_INTERVAL, START_INTERVAL - crumbs / CRUMBS_PER_QUICKEN);
    }

    public int sinceStep() { return sinceStep; }

    public int steps() { return steps; }

    public int crumbsToBlock() { return CRUMBS_PER_BLOCK - crumbs % CRUMBS_PER_BLOCK; }

    public void turn(Dir dir) {
        if (over || dir == null || queued.size() >= MAX_QUEUED) return;
        Dir from = planned();
        if (dir == from || dir == from.opposite()) return;
        queued.addLast(dir);
    }

    @Override
    public void tick() {
        if (over) return;
        if (++sinceStep < interval()) return;
        sinceStep = 0;
        step();
    }

    private void step() {
        if (!queued.isEmpty()) heading = queued.pollFirst();
        int head = body.get(0);
        int x = head % COLS + heading.dx, y = head / COLS + heading.dy;
        int tail = body.get(body.size() - 1);
        if (!inside(x, y)) {
            over = true;
            return;
        }
        int to = cell(x, y);
        boolean eats = to == crumb;
        if (grid[to] == BLOCK || (grid[to] == BODY && (eats || to != tail))) {
            over = true;
            return;
        }
        steps++;
        if (eats) {
            leftByTail = NONE;
        } else {
            body.remove(body.size() - 1);
            grid[tail] = FREE;
            leftByTail = tail;
        }
        body.add(0, to);
        grid[to] = BODY;
        if (!eats) return;
        crumbs++;
        crumb = NONE;
        if (blocksAppear && crumbs % CRUMBS_PER_BLOCK == 0) placeBlock();
        placeCrumb();
    }

    private void placeCrumb() {
        int[] free = new int[CELLS];
        int n = 0;
        for (int c = 0; c < CELLS; c++) {
            if (grid[c] == FREE) free[n++] = c;
        }
        if (n == 0) {
            over = true;
            won = true;
            return;
        }
        crumb = free[rng.nextInt(n)];
    }

    private void placeBlock() {
        int head = body.get(0), hx = head % COLS, hy = head / COLS;
        int[] fit = new int[CELLS];
        int n = 0;
        for (int y = 1; y < ROWS - 1; y++) {
            for (int x = 1; x < COLS - 1; x++) {
                if (grid[cell(x, y)] != FREE) continue;
                if (Math.max(Math.abs(x - hx), Math.abs(y - hy)) < BLOCK_CLEARANCE) continue;
                if (ahead(x - hx, y - hy, heading) || ahead(x - hx, y - hy, next())) continue;
                if (!touchesBlock(x, y)) fit[n++] = cell(x, y);
            }
        }
        if (n == 0) return;
        lastBlock = fit[rng.nextInt(n)];
        grid[lastBlock] = BLOCK;
        blocks++;
    }

    private static boolean ahead(int dx, int dy, Dir way) {
        int along = dx * way.dx + dy * way.dy, aside = dx * way.dy - dy * way.dx;
        return aside == 0 && along >= 1 && along <= BLOCK_AHEAD_CLEARANCE;
    }

    private boolean touchesBlock(int x, int y) {
        for (int dy = -1; dy <= 1; dy++) {
            for (int dx = -1; dx <= 1; dx++) {
                if (grid[cell(x + dx, y + dy)] == BLOCK) return true;
            }
        }
        return false;
    }

    void putBlock(int x, int y) {
        if (grid[cell(x, y)] != FREE || cell(x, y) == crumb) throw new IllegalArgumentException("not free: " + x + ", " + y);
        lastBlock = cell(x, y);
        grid[lastBlock] = BLOCK;
        blocks++;
    }

    void putCrumb(int x, int y) {
        if (grid[cell(x, y)] != FREE) throw new IllegalArgumentException("not a free cell: " + x + ", " + y);
        crumb = cell(x, y);
    }
}
