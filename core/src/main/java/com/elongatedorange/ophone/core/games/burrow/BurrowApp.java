package com.elongatedorange.ophone.core.games.burrow;

import com.elongatedorange.ophone.core.games.GameInfo;
import com.elongatedorange.ophone.core.games.GameShell;
import com.elongatedorange.ophone.core.games.burrow.BurrowGame.Dir;
import com.elongatedorange.ophone.core.input.GameInput;
import com.elongatedorange.ophone.core.ui.Align;
import com.elongatedorange.ophone.core.ui.Canvas;
import com.elongatedorange.ophone.core.ui.FontWeight;
import com.elongatedorange.ophone.core.ui.Theme;
import com.elongatedorange.ophone.protocol.Game;
import java.util.Arrays;
import java.util.Collections;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;
import java.util.function.LongFunction;
import java.util.function.LongSupplier;

public final class BurrowApp extends GameShell<BurrowGame> {
    public static final String ID = "burrow";

    private static final GameInfo INFO = new GameInfo(Game.BURROW, "Silverfish Burrow", List.of(
            "Eat ore crumbs to grow longer.",
            "Avoid walls, blocks and your tail.",
            "Steer: move keys, taps or swipes."));

    public static final float CELL = 23;
    public static final float FIELD_W = BurrowGame.COLS * CELL, FIELD_H = BurrowGame.ROWS * CELL;
    public static final float FIELD_X = (Theme.SCREEN_W - FIELD_W) / 2, FIELD_Y = 150;
    public static final float SWIPE = 20;
    private static final float TAP_DEAD = 4;

    private static final int BG_TOP = 0xFF171A22, BG_BOTTOM = 0xFF0C0E12, FRAME = 0xFF07080A;
    private static final int[] STONE = {0xFF3A404C, 0xFF363C47, 0xFF3F4552, 0xFF333843};
    private static final int STONE_FLECK = 0xFF4B5261, STONE_SEAM = 0xFF2A2E37;
    private static final int TUNNEL = 0xFF14161B, TUNNEL_GRIT = 0xFF1C1F26;
    private static final int BODY_HEAD = 0xFFE4E7F0, BODY_TAIL = 0xFF8B91A6, LINK = 0xFF6A7085, SHEEN = 0x40FFFFFF;
    private static final int EYE = 0xFF16181D, FEELER = 0xFFB9BECC;
    private static final int BLOCK_SIDE = 0xFF23262E, BLOCK_TOP = 0xFF7B8395, BLOCK_CRACK = 0xFF2B2F38;
    private static final int INFESTED = 0xFFB58CFF, PIP_OFF = 0xFF3A3A3C;
    private static final int[] CRUMB = {0xFFF2B84B, 0xFF4FD1C5, 0xFFFF7A90, 0xFF7C9BFF};
    private static final int WON = 0xFFF2D27A;

    private static final int POP_TICKS = 10, BLOCK_POP_TICKS = 6;
    private static final int DEV_STEER_TICKS = 130;

    private final boolean[] tunnel = new boolean[BurrowGame.CELLS];
    private int seenCrumbs, seenBlocks;
    private int popTicks, popX, popY, popColor;
    private int blockTicks;
    private boolean tapPending, anchored;
    private float tapX, tapY, anchorX, anchorY;

    public BurrowApp() {
        super(INFO, BurrowGame::new);
    }

    BurrowApp(LongFunction<BurrowGame> newGame) {
        super(INFO, newGame, counter());
    }

    private static LongSupplier counter() {
        long[] next = {0};
        return () -> next[0]++;
    }

    BurrowGame current() { return game(); }

    @Override
    protected void onNewGame(BurrowGame game) {
        Arrays.fill(tunnel, false);
        dig(game);
        seenCrumbs = game.crumbs();
        seenBlocks = game.blocks();
        popTicks = 0;
        blockTicks = 0;
        tapPending = false;
        anchored = false;
    }

    private void dig(BurrowGame game) {
        for (int i = 0; i < game.length(); i++) tunnel[game.segmentY(i) * BurrowGame.COLS + game.segmentX(i)] = true;
    }

    @Override
    protected void afterTick(BurrowGame game) {
        if (popTicks > 0) popTicks--;
        if (blockTicks > 0) blockTicks--;
        if (game.crumbs() != seenCrumbs) {
            popColor = CRUMB[seenCrumbs % CRUMB.length];
            seenCrumbs = game.crumbs();
            popTicks = POP_TICKS;
            popX = game.segmentX(0);
            popY = game.segmentY(0);
        }
        if (game.blocks() != seenBlocks) {
            seenBlocks = game.blocks();
            blockTicks = BLOCK_POP_TICKS;
        }
        tunnel[game.segmentY(0) * BurrowGame.COLS + game.segmentX(0)] = true;
    }

    @Override
    protected String overTitle(BurrowGame game) { return game.won() ? "Burrow Filled" : "Dead End"; }

    private static final Set<GameInput> INPUTS = Collections.unmodifiableSet(EnumSet.of(GameInput.FORWARD, GameInput.BACK, GameInput.LEFT, GameInput.RIGHT));

    @Override public Set<GameInput> gameInputs() { return INPUTS; }

    @Override
    protected void inputGame(BurrowGame game, GameInput input, boolean down) {
        if (!down) return;
        switch (input) {
            case FORWARD -> game.turn(Dir.UP);
            case BACK -> game.turn(Dir.DOWN);
            case LEFT -> game.turn(Dir.LEFT);
            case RIGHT -> game.turn(Dir.RIGHT);
            default -> { }
        }
    }

    @Override
    protected void tapGame(BurrowGame game, float x, float y) {
        if (tapPending) resolveTap(game);
        tapPending = true;
        tapX = anchorX = x;
        tapY = anchorY = y;
        anchored = true;
    }

    @Override
    protected void pointerGame(BurrowGame game, float x, float y, boolean held) {
        if (!held) {
            if (tapPending) resolveTap(game);
            anchored = false;
            return;
        }
        if (!anchored) return;
        float dx = x - anchorX, dy = y - anchorY;
        if (Math.max(Math.abs(dx), Math.abs(dy)) < SWIPE) return;
        tapPending = false;
        anchored = false;
        game.turn(Math.abs(dx) >= Math.abs(dy) ? (dx < 0 ? Dir.LEFT : Dir.RIGHT) : (dy < 0 ? Dir.UP : Dir.DOWN));
    }

    private void resolveTap(BurrowGame game) {
        tapPending = false;
        float dx = tapX - centreX(game.segmentX(0)), dy = tapY - centreY(game.segmentY(0));
        Dir across = dx < 0 ? Dir.LEFT : Dir.RIGHT, along = dy < 0 ? Dir.UP : Dir.DOWN;
        boolean acrossFirst = Math.abs(dx) >= Math.abs(dy);
        Dir going = game.planned();
        Dir want = acrossFirst ? across : along;
        if (want == going || want == going.opposite()) {
            if (Math.abs(acrossFirst ? dy : dx) < TAP_DEAD) return;
            want = acrossFirst ? along : across;
        }
        game.turn(want);
    }

    @Override
    public void devDrive(int tick) {
        if (tick < DEV_STEER_TICKS) steer(game());
    }

    static void steer(BurrowGame game) {
        if (game.over() || game.planned() != game.heading()) return;
        int hx = game.segmentX(0), hy = game.segmentY(0);
        Dir best = null, roomiest = null;
        int bestSteps = Integer.MAX_VALUE, mostRoom = -1;
        for (Dir d : Dir.values()) {
            if (d == game.heading().opposite()) continue;
            int x = hx + d.dx, y = hy + d.dy;
            if (game.blocked(x, y)) continue;
            int[] reach = reach(game, x, y);
            if (reach[0] > mostRoom) {
                mostRoom = reach[0];
                roomiest = d;
            }
            if (reach[1] >= 0 && reach[0] >= game.length() && reach[1] < bestSteps) {
                bestSteps = reach[1];
                best = d;
            }
        }
        Dir go = best != null ? best : roomiest;
        if (go != null) game.turn(go);
    }

    private static int[] reach(BurrowGame game, int fromX, int fromY) {
        int[] steps = new int[BurrowGame.CELLS];
        Arrays.fill(steps, -1);
        int[] queue = new int[BurrowGame.CELLS];
        int head = 0, tail = 0, toCrumb = -1;
        queue[tail++] = fromY * BurrowGame.COLS + fromX;
        steps[queue[0]] = 0;
        while (head < tail) {
            int c = queue[head++], x = c % BurrowGame.COLS, y = c / BurrowGame.COLS;
            if (game.hasCrumb() && x == game.crumbX() && y == game.crumbY()) toCrumb = steps[c];
            for (Dir d : Dir.values()) {
                int nx = x + d.dx, ny = y + d.dy;
                if (game.blocked(nx, ny)) continue;
                int n = ny * BurrowGame.COLS + nx;
                if (steps[n] >= 0) continue;
                steps[n] = steps[c] + 1;
                queue[tail++] = n;
            }
        }
        return new int[] {tail, toCrumb};
    }

    static float centreX(float col) { return FIELD_X + (col + 0.5f) * CELL; }

    static float centreY(float row) { return FIELD_Y + (row + 0.5f) * CELL; }

    private static int hash(int x, int y) {
        int h = x * 0x9E3779B1 + y * 0x85EBCA6B;
        h ^= h >>> 15;
        h *= 0x2C1B3C6D;
        return (h ^ (h >>> 13)) & 0x7FFFFFFF;
    }

    private static int mix(int a, int b, float t) {
        int out = 0;
        for (int shift = 0; shift <= 24; shift += 8) {
            int ca = (a >>> shift) & 0xFF, cb = (b >>> shift) & 0xFF;
            out |= (Math.round(ca + (cb - ca) * t) & 0xFF) << shift;
        }
        return out;
    }

    private static int alpha(int rgb, float a) {
        return (Math.round(255 * Math.clamp(a, 0f, 1f)) << 24) | (rgb & 0xFFFFFF);
    }

    @Override
    protected void drawGame(Canvas c, BurrowGame game, float partialTick, boolean playing) {
        c.gradient(0, 0, Theme.SCREEN_W, Theme.SCREEN_H, BG_TOP, BG_BOTTOM);
        c.fillRoundRect(FIELD_X - 5, FIELD_Y - 5, FIELD_W + 10, FIELD_H + 10, 9, FRAME);
        drawStone(c, game);
        float time = playTicks() + (playing ? partialTick : 0f);
        if (game.hasCrumb()) drawCrumb(c, game, time);
        c.pushClip(FIELD_X - 4, FIELD_Y - 4, FIELD_W + 8, FIELD_H + 8);
        drawSilverfish(c, game, partialTick);
        c.popClip();
        drawPop(c, playing ? partialTick : 0f);
        if (state() != State.MENU) drawHud(c, game);
    }

    private void drawStone(Canvas c, BurrowGame game) {
        for (int y = 0; y < BurrowGame.ROWS; y++) {
            for (int x = 0; x < BurrowGame.COLS; x++) {
                float px = FIELD_X + x * CELL, py = FIELD_Y + y * CELL;
                int h = hash(x, y);
                if (tunnel[y * BurrowGame.COLS + x] && !game.blockAt(x, y)) {
                    c.fillRect(px, py, CELL, CELL, TUNNEL);
                    if (h % 3 == 0) c.fillRect(px + 4 + h % 13, py + 5 + (h >> 4) % 12, 2, 2, TUNNEL_GRIT);
                    continue;
                }
                c.fillRect(px, py, CELL, CELL, STONE_SEAM);
                c.fillRect(px + 0.5f, py + 0.5f, CELL - 1, CELL - 1, STONE[h % STONE.length]);
                if ((h >> 3) % 3 == 0) c.fillRect(px + 3 + (h >> 5) % 14, py + 3 + (h >> 9) % 14, 3, 2, STONE_FLECK);
                if ((h >> 7) % 4 == 0) c.fillRect(px + 2 + (h >> 11) % 10, py + 6 + (h >> 14) % 12, 8, 1, STONE_SEAM);
                if (game.blockAt(x, y)) drawBlock(c, game, x, y, px, py);
            }
        }
    }

    private void drawBlock(Canvas c, BurrowGame game, int x, int y, float px, float py) {
        float grow = 1f;
        if (blockTicks > 0 && game.lastBlock() == y * BurrowGame.COLS + x) {
            grow = 1f - 0.5f * blockTicks / BLOCK_POP_TICKS;
        }
        float s = (CELL - 2) * grow, bx = px + (CELL - s) / 2, by = py + (CELL - s) / 2;
        c.fillRoundRect(bx, by, s, s, 4, BLOCK_SIDE);
        c.fillRoundRect(bx + 1.5f, by + 1, s - 3, s - 4.5f, 3, BLOCK_TOP);
        c.fillRect(bx + s * 0.22f, by + s * 0.30f, s * 0.34f, 1.5f, BLOCK_CRACK);
        c.fillRect(bx + s * 0.50f, by + s * 0.30f, 1.5f, s * 0.26f, BLOCK_CRACK);
        c.fillRect(bx + s * 0.50f, by + s * 0.54f, s * 0.28f, 1.5f, BLOCK_CRACK);
        c.fillRoundRect(bx + s * 0.26f, by + s * 0.60f, 3, 3, 1.5f, INFESTED);
        c.fillRoundRect(bx + s * 0.62f, by + s * 0.16f, 3, 3, 1.5f, INFESTED);
    }

    private static void drawCrumb(Canvas c, BurrowGame game, float time) {
        int color = CRUMB[game.crumbs() % CRUMB.length];
        float cx = centreX(game.crumbX()), cy = centreY(game.crumbY());
        float breath = 0.5f + 0.5f * (float) Math.sin(time * 0.3f);
        float glow = 18 + 4 * breath;
        c.fillRoundRect(cx - glow / 2, cy - glow / 2, glow, glow, glow / 2, alpha(color, 0.16f + 0.10f * breath));
        c.fillRoundRect(cx - 6.5f, cy - 5.5f, 7, 7, 2, color);
        c.fillRoundRect(cx + 0.5f, cy - 1.5f, 6, 6, 2, mix(color, 0xFFFFFFFF, 0.25f));
        c.fillRoundRect(cx - 4.5f, cy + 1.5f, 5, 5, 1.5f, mix(color, 0xFF000000, 0.2f));
    }

    private void drawSilverfish(Canvas c, BurrowGame game, float partialTick) {
        int n = game.length();
        float p = game.over() || game.steps() == 0 ? 1f
                : Math.min(1f, (game.sinceStep() + partialTick) / game.interval());
        boolean dead = game.over() && !game.won();
        float[] xs = new float[n], ys = new float[n];
        for (int i = 0; i < n; i++) {
            xs[i] = centreX(game.previousX(i) + (game.segmentX(i) - game.previousX(i)) * p);
            ys[i] = centreY(game.previousY(i) + (game.segmentY(i) - game.previousY(i)) * p);
        }
        for (int i = 0; i + 1 < n; i++) {
            float kx = centreX(game.previousX(i)), ky = centreY(game.previousY(i));
            link(c, xs[i + 1], ys[i + 1], kx, ky);
            link(c, kx, ky, xs[i], ys[i]);
        }
        for (int i = n - 1; i >= 1; i--) {
            float fromTail = n - 1 - i;
            float size = fromTail < 3 ? 11 + 2.5f * fromTail : 18;
            int color = mix(BODY_HEAD, BODY_TAIL, 0.25f + 0.75f * i / (n - 1));
            if (game.won()) color = mix(color, WON, 0.5f);
            if (dead) color = mix(color, 0xFF3A3D47, 0.45f);
            plate(c, xs[i], ys[i], size, color);
        }
        drawHead(c, game, xs[0], ys[0], dead);
    }

    private static void link(Canvas c, float ax, float ay, float bx, float by) {
        float x = Math.min(ax, bx) - 5, y = Math.min(ay, by) - 5;
        c.fillRoundRect(x, y, Math.abs(ax - bx) + 10, Math.abs(ay - by) + 10, 5, LINK);
    }

    private static void plate(Canvas c, float cx, float cy, float size, int color) {
        c.fillRoundRect(cx - size / 2, cy - size / 2, size, size, size * 0.36f, color);
        c.fillRoundRect(cx - size / 2 + 2.5f, cy - size / 2 + 2, size - 5, size * 0.3f, size * 0.15f, SHEEN);
    }

    private void drawHead(Canvas c, BurrowGame game, float hx, float hy, boolean dead) {
        Dir d = game.heading();
        float fx = d.dx, fy = d.dy, sx = -d.dy, sy = d.dx;
        for (int side = -1; side <= 1 && !dead; side += 2) {
            float ax = hx + fx * 12.5f + sx * 4.5f * side, ay = hy + fy * 12.5f + sy * 4.5f * side;
            float w = fx != 0 ? 6 : 1.5f, h = fy != 0 ? 6 : 1.5f;
            c.fillRect(ax - w / 2, ay - h / 2, w, h, FEELER);
        }
        int color = dead ? mix(BODY_HEAD, Theme.DANGER, 0.7f) : game.won() ? mix(BODY_HEAD, WON, 0.6f) : BODY_HEAD;
        plate(c, hx, hy, 21, color);
        for (int side = -1; side <= 1; side += 2) {
            float ex = hx + fx * 4.5f + sx * 4.5f * side, ey = hy + fy * 4.5f + sy * 4.5f * side;
            c.fillRoundRect(ex - 2, ey - 2, 4, 4, 2, EYE);
        }
        if (!dead) return;
        float ix = hx + fx * CELL / 2, iy = hy + fy * CELL / 2;
        for (int i = -2; i <= 2; i++) {
            float out = 3 + 2 * Math.abs(i % 2);
            float px = ix + sx * i * 5 - fx * out, py = iy + sy * i * 5 - fy * out;
            c.fillRoundRect(px - 2, py - 2, 4, 4, 1, i % 2 == 0 ? Theme.DANGER : 0xFFFFB3AD);
        }
    }

    private void drawPop(Canvas c, float partialTick) {
        if (popTicks <= 0) return;
        float t = Math.clamp((POP_TICKS - popTicks + partialTick) / POP_TICKS, 0f, 1f);
        float cx = centreX(popX), cy = centreY(popY), size = CELL + 26 * t;
        c.fillRoundRect(cx - size / 2, cy - size / 2, size, size, size / 2, alpha(popColor, 0.35f * (1 - t)));
        float ty = Math.max(FIELD_Y - 4, cy - 30 - 14 * t);
        float tx = Math.clamp(cx, FIELD_X + 16, FIELD_X + FIELD_W - 16);
        c.text("+" + BurrowGame.CRUMB_POINTS, tx, ty, 15, FontWeight.SEMIBOLD, alpha(0xFFFFFF, 1 - t * t), Align.CENTER);
    }

    private static void drawHud(Canvas c, BurrowGame game) {
        c.text("Score", 20, 54, 14, FontWeight.REGULAR, Theme.TEXT_DIM, Align.LEFT);
        c.text(Integer.toString(game.score()), 20, 72, 34, FontWeight.SEMIBOLD, Theme.TEXT, Align.LEFT);
        float right = Theme.SCREEN_W - 20;
        c.text("Next block", right, 54, 14, FontWeight.REGULAR, Theme.TEXT_DIM, Align.RIGHT);
        int eaten = BurrowGame.CRUMBS_PER_BLOCK - game.crumbsToBlock();
        for (int i = 0; i < BurrowGame.CRUMBS_PER_BLOCK; i++) {
            float x = right - (BurrowGame.CRUMBS_PER_BLOCK - i) * 16 + 4;
            c.fillRoundRect(x, 82, 12, 12, 4, i < eaten ? INFESTED : PIP_OFF);
        }
        float under = FIELD_Y + FIELD_H + 16;
        c.text("Length " + game.length(), 20, under, 14, FontWeight.REGULAR, Theme.TEXT_DIM, Align.LEFT);
        int pace = BurrowGame.START_INTERVAL - game.interval() + 1, paces = BurrowGame.START_INTERVAL - BurrowGame.MIN_INTERVAL + 1;
        float px = right - paces * 9 + 4;
        c.text("Pace", px - 8, under, 14, FontWeight.REGULAR, Theme.TEXT_DIM, Align.RIGHT);
        for (int i = 0; i < paces; i++) {
            float h = 8 + 2 * i;
            c.fillRoundRect(px + i * 9, under + 14 - h, 5, h, 1f, i < pace ? Theme.TEXT : PIP_OFF);
        }
    }
}
