package com.elongatedorange.ophone.core.games.bounce;

import com.elongatedorange.ophone.core.games.GameInfo;
import com.elongatedorange.ophone.core.games.GameShell;
import com.elongatedorange.ophone.core.games.bounce.BounceGame.Block;
import com.elongatedorange.ophone.core.games.bounce.BounceGame.Bounce;
import com.elongatedorange.ophone.core.games.bounce.BounceGame.Kind;
import com.elongatedorange.ophone.core.input.GameInput;
import com.elongatedorange.ophone.core.ui.Align;
import com.elongatedorange.ophone.core.ui.Canvas;
import com.elongatedorange.ophone.core.ui.FigurePose;
import com.elongatedorange.ophone.core.ui.FontWeight;
import com.elongatedorange.ophone.core.ui.Theme;
import com.elongatedorange.ophone.protocol.Game;
import java.util.Collections;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;
import java.util.function.Supplier;

public final class BounceApp extends GameShell<BounceGame> {
    public static final String ID = "bounce";

    private static final GameInfo INFO = new GameInfo(Game.BOUNCE, "Slime Bounce", List.of(
            "Bounce up the blocks. Don't fall.",
            "Hold left or right to steer,",
            "or press and hold where to go."));

    static final float UNIT = (float) (Theme.SCREEN_W / BounceGame.WIDTH);
    private static final float W = Theme.SCREEN_W, H = Theme.SCREEN_H;
    private static final float FIGURE = (float) BounceGame.FIGURE_H * UNIT;
    private static final float BLOCK_H = 16;

    static final int SLIME = 0xFF63D873, HONEY = 0xFFF2A93B, ICE = 0xFFA9D8FF, MOVING = 0xFF3FD0C9, PAD = 0xFFFF5C8A;
    private static final int SLIME_CORE = 0xFF2E9E4B, SLIME_LIGHT = 0xFFB9F5C0;
    private static final int HONEY_DRIP = 0xFFD9862A, HONEY_LIGHT = 0xFFFFD98A;
    private static final int ICE_LIGHT = 0xFFE4F3FF, ICE_DARK = 0xFF6FA8DC;
    private static final int MOVING_CORE = 0xFF1C8F92, MOVING_LIGHT = 0xFFB5F3EE, TRACK = 0x2EFFFFFF;
    private static final int PAD_BASE = 0xFF7A2B4A, PAD_LIGHT = 0xFFFFC2D4;

    private static final float[] SKY_AT = {0, 120, 320, 650};
    private static final int[] SKY_TOP = {0xFF12303F, 0xFF1D3A78, 0xFF2A1A5C, 0xFF05060F};
    private static final int[] SKY_BOTTOM = {0xFF1E5548, 0xFF3A70A8, 0xFF6B3E90, 0xFF191440};

    private static final int MARK_EVERY = 25;
    private static final int RING_TICKS = 6, SHARD_TICKS = 12, SQUASH_TICKS = 5;
    private static final int DEV_CLIMB_TICKS = 110;
    private static final double DEV_CLIMB_HEIGHT = 15;

    private boolean left, right, pointerHeld;
    private float pointerX;
    private double x, y, camera, prevX, prevY, prevCamera;

    public BounceApp() {
        super(INFO, BounceGame::new);
    }

    BounceApp(Supplier<BounceGame> newGame) {
        super(INFO, seed -> newGame.get(), () -> 0L);
    }

    BounceGame current() { return game(); }

    @Override
    protected void onNewGame(BounceGame game) {
        left = right = pointerHeld = false;
        x = prevX = game.x();
        y = prevY = game.y();
        camera = prevCamera = game.cameraBottom();
    }

    @Override
    protected void afterTick(BounceGame game) {
        prevX = x;
        prevY = y;
        prevCamera = camera;
        x = game.x();
        y = game.y();
        camera = game.cameraBottom();
        if (x - prevX > BounceGame.WIDTH / 2) prevX += BounceGame.WIDTH;
        else if (prevX - x > BounceGame.WIDTH / 2) prevX -= BounceGame.WIDTH;
    }

    private static final Set<GameInput> INPUTS = Collections.unmodifiableSet(EnumSet.of(GameInput.LEFT, GameInput.RIGHT));

    @Override public Set<GameInput> gameInputs() { return INPUTS; }

    @Override
    protected void inputGame(BounceGame game, GameInput input, boolean down) {
        if (input == GameInput.LEFT) left = down;
        else if (input == GameInput.RIGHT) right = down;
        else return;
        steer(game);
    }

    @Override
    protected void pointerGame(BounceGame game, float px, float py, boolean held) {
        if (held == pointerHeld && (!held || px == pointerX)) return;
        pointerHeld = held;
        pointerX = px;
        steer(game);
    }

    private void steer(BounceGame game) {
        if (left || right) game.steer((right ? 1 : 0) - (left ? 1 : 0));
        else if (pointerHeld) game.steerTo(pointerX / UNIT);
        else game.steer(0);
    }

    @Override
    protected String overTitle(BounceGame game) { return "You Fell"; }

    @Override
    public void devDrive(int tick) {
        BounceGame game = game();
        boolean climb = tick < DEV_CLIMB_TICKS || game.height() < DEV_CLIMB_HEIGHT;
        game.steer(climb ? BounceGame.pilot(game) : BounceGame.dodge(game));
    }

    @Override
    protected void drawGame(Canvas c, BounceGame game, float partialTick, boolean playing) {
        float cam = (float) (prevCamera + (camera - prevCamera) * partialTick);
        float age = game.ticks() - 1 + partialTick;
        drawSky(c, cam);
        if (state() != State.MENU) drawMarks(c, cam);
        Bounce bounce = game.lastBounce();
        if (bounce != null && bounce.kind() != Kind.ICE) drawRing(c, bounce, age - bounce.tick(), cam);
        for (Block b : game.blocks()) drawBlock(c, b, cam, partialTick, age);
        if (bounce != null && bounce.kind() == Kind.ICE) drawShards(c, bounce, age - bounce.tick(), cam);
        drawFigure(c, game, cam, partialTick, playing);
        if (state() != State.MENU) {
            c.text("Height", 20, 54, 14, FontWeight.REGULAR, Theme.TEXT_DIM, Align.LEFT);
            c.text(Integer.toString(game.score()), 20, 72, 34, FontWeight.SEMIBOLD, Theme.TEXT, Align.LEFT);
        }
    }

    private static float rowOf(double height, float cam) {
        return H - (float) (height - cam) * UNIT;
    }

    private static void drawSky(Canvas c, float cam) {
        float h = Math.max(0, cam);
        c.gradient(0, 0, W, H, sky(SKY_TOP, h), sky(SKY_BOTTOM, h));
        int haze = (int) (0x16 * clamp(1 - Math.abs(h - 150) / 260f));
        if (haze > 0) {
            float scroll = cam * UNIT * 0.5f;
            int first = (int) Math.floor(scroll / 210f);
            for (int i = first - 1; i <= first + 4; i++) {
                float w = 110 + hash(i, 7, 120);
                c.fillRoundRect(hash(i, 3, 420) - 60, H - (i * 210f - scroll), w, 26, 13, haze << 24 | 0xFFFFFF);
            }
        }
        int spores = (int) (0x50 * clamp(1 - h / 220f)), stars = (int) (0xD0 * clamp((h - 200) / 400f));
        float scroll = cam * UNIT * 0.3f;
        int first = (int) Math.floor(scroll / 34f);
        for (int i = first - 1; i <= first + 24; i++) {
            float sx = hash(i, 11, 360), sy = H - (i * 34f - scroll);
            float size = 2 + hash(i, 5, 3);
            if (spores > 0) c.fillRoundRect(sx, sy, size + 1, size + 1, (size + 1) / 2, spores << 24 | 0xC8F5B0);
            if (stars > 0) c.fillRect((sx * 7 + 90) % 360, sy + 13, size - 1, size - 1, stars << 24 | 0xFFFFFF);
        }
    }

    private static int sky(int[] colours, float height) {
        int i = 0;
        while (i < SKY_AT.length - 2 && height >= SKY_AT[i + 1]) i++;
        float t = clamp((height - SKY_AT[i]) / (SKY_AT[i + 1] - SKY_AT[i]));
        int a = colours[i], b = colours[i + 1], out = 0xFF000000;
        for (int shift = 16; shift >= 0; shift -= 8) {
            int from = a >> shift & 0xFF, to = b >> shift & 0xFF;
            out |= Math.round(from + (to - from) * t) << shift;
        }
        return out;
    }

    private static float clamp(float t) {
        return Math.max(0, Math.min(1, t));
    }

    private static int hash(int i, int salt, int below) {
        int h = i * 0x9E3779B1 + salt * 0x7F4A7C15;
        h ^= h >>> 15;
        h *= 0x85EBCA6B;
        h ^= h >>> 13;
        return Math.floorMod(h, below);
    }

    private void drawMarks(Canvas c, float cam) {
        int first = Math.max(1, (int) Math.ceil(cam / MARK_EVERY));
        for (int m = first; m * MARK_EVERY < cam + BounceGame.VIEW_H; m++) {
            float row = rowOf(m * MARK_EVERY, cam);
            c.fillRect(W - 22, row - 1, 22, 2, 0x50FFFFFF);
            c.text(Integer.toString(m * MARK_EVERY), W - 8, row + 5, 11, FontWeight.REGULAR, 0x80FFFFFF, Align.RIGHT);
        }
        int best = best();
        if (best <= 0) return;
        float row = rowOf(best, cam);
        if (row < 0 || row > H) return;
        for (float dash = 4; dash < W; dash += 16) c.fillRect(dash, row - 1, 8, 2, 0xB30A84FF);
        c.text("Best", W - 8, row - 16, 11, FontWeight.SEMIBOLD, Theme.ACCENT, Align.RIGHT);
    }

    private static void drawRing(Canvas c, Bounce bounce, float age, float cam) {
        if (age < 0 || age >= RING_TICKS) return;
        boolean launch = bounce.kind() == Kind.LAUNCH;
        float w = 70 + age * (launch ? 26 : 12), row = rowOf(bounce.top(), cam);
        int alpha = (int) ((launch ? 0x90 : 0x60) * (1 - age / RING_TICKS));
        float left = (float) bounce.x() * UNIT - w / 2;
        c.fillRoundRect(left, row - 3 - age, w, 6 + 2 * age, 3 + age, alpha << 24 | (launch ? PAD & 0xFFFFFF : 0xFFFFFF));
    }

    private static void drawShards(Canvas c, Bounce bounce, float age, float cam) {
        if (age < 0 || age >= SHARD_TICKS) return;
        float mid = (float) bounce.x() * UNIT, row = rowOf(bounce.top(), cam);
        int alpha = (int) (0xFF * (1 - age / SHARD_TICKS));
        for (int i = 0; i < 5; i++) {
            float sx = mid + (i - 2) * (12 + age * 3.5f), sy = row + 2 + age * age * 0.45f + (i % 2) * 5;
            c.fillRect(sx - 4, sy, 8 - i % 2 * 3, 6, alpha << 24 | ((i % 2 == 0 ? ICE : ICE_LIGHT) & 0xFFFFFF));
        }
    }

    private static void drawBlock(Canvas c, Block b, float cam, float partialTick, float age) {
        float row = rowOf(b.top(), cam);
        if (row < -40 || row > H + 10) return;
        float since = age - b.bouncedAt();
        if (since >= 0 && since < SQUASH_TICKS) row += SQUASH_TICKS - since;
        float w = (float) b.halfWidth() * 2 * UNIT;
        float left = (float) (b.x() - b.vx() * (1 - partialTick) - b.halfWidth()) * UNIT;
        if (b.kind() == Kind.MOVING) {
            float from = (float) (b.lo() - b.halfWidth()) * UNIT, to = (float) (b.hi() + b.halfWidth()) * UNIT;
            c.fillRoundRect(from, row + BLOCK_H / 2 - 1, to - from, 2, 1, TRACK);
        }
        shape(c, b.kind(), left, row, w);
        if (left < 0) shape(c, b.kind(), left + W, row, w);
        else if (left + w > W) shape(c, b.kind(), left - W, row, w);
    }

    private static void shape(Canvas c, Kind kind, float left, float top, float w) {
        float mid = left + w / 2;
        switch (kind) {
            case SLIME -> {
                c.fillRoundRect(left, top, w, BLOCK_H, 7, SLIME);
                c.fillRoundRect(left + 6, top + 6, w - 12, 6, 3, SLIME_CORE);
                c.fillRoundRect(left + 6, top + 2, w * 0.4f, 2, 1, SLIME_LIGHT);
            }
            case HONEY -> {
                c.fillRoundRect(left + w * 0.14f, top + 6, 8, 16, 4, HONEY_DRIP);
                c.fillRoundRect(left + w * 0.5f, top + 6, 9, 22, 4.5f, HONEY_DRIP);
                c.fillRoundRect(left + w * 0.76f, top + 6, 7, 13, 3.5f, HONEY_DRIP);
                c.fillRoundRect(left, top, w, 12, 6, HONEY);
                c.fillRoundRect(left + 6, top + 2, w - 12, 2, 1, HONEY_LIGHT);
            }
            case ICE -> {
                c.fillRoundRect(left, top, w, BLOCK_H, 2, ICE);
                c.fillRect(left, top + BLOCK_H - 3, w, 3, ICE_DARK);
                c.fillRect(left + 4, top + 3, w * 0.28f, 4, ICE_LIGHT);
                c.fillRect(left + w * 0.6f, top + 7, w * 0.26f, 3, ICE_LIGHT);
                c.fillRect(left + w * 0.44f, top, 2, 9, ICE_DARK);
                c.fillRect(left + w * 0.44f - 5, top + 7, 7, 2, ICE_DARK);
            }
            case MOVING -> {
                c.fillRoundRect(left, top, w, BLOCK_H, 8, MOVING);
                c.fillRoundRect(left + 16, top + 5, w - 32, 6, 3, MOVING_CORE);
                c.fillRoundRect(left + 5, top + 5, 6, 6, 3, MOVING_LIGHT);
                c.fillRoundRect(left + w - 11, top + 5, 6, 6, 3, MOVING_LIGHT);
            }
            case LAUNCH -> {
                c.fillRoundRect(left - 5, top - 5, w + 10, BLOCK_H + 12, 11, 0x30FF5C8A);
                c.fillRoundRect(left + 4, top + 5, w - 8, BLOCK_H - 3, 4, PAD_BASE);
                c.fillRoundRect(left, top, w, 7, 3.5f, PAD);
                c.fillRect(mid - 2, top + 9, 4, 2, PAD_LIGHT);
                c.fillRect(mid - 5, top + 11, 10, 2, PAD_LIGHT);
                c.fillRect(mid - 8, top + 13, 16, 2, PAD_LIGHT);
            }
        }
    }

    private void drawFigure(Canvas c, BounceGame game, float cam, float partialTick, boolean playing) {
        float mid = (float) (prevX + (x - prevX) * partialTick) * UNIT;
        float feet = rowOf(prevY + (y - prevY) * partialTick, cam);
        FigurePose pose = pose(game, playing);
        if (game.vy() > BounceGame.SLIME_SPEED) {
            float length = 18 + (float) game.vy() * 40;
            for (int i = -1; i <= 1; i++) c.fillRoundRect(mid + i * 9 - 2, feet + 2 + Math.abs(i) * 5, 4, length, 2, 0x70FF5C8A);
        }
        c.playerFigure(mid - FIGURE / 4, feet - FIGURE, FIGURE, pose);
        if (mid < FIGURE / 4) c.playerFigure(mid + W - FIGURE / 4, feet - FIGURE, FIGURE, pose);
        else if (mid > W - FIGURE / 4) c.playerFigure(mid - W - FIGURE / 4, feet - FIGURE, FIGURE, pose);
    }

    private FigurePose pose(BounceGame game, boolean playing) {
        if (!playing && state() != State.PAUSED) return FigurePose.STAND;
        return game.vy() > 0 ? FigurePose.JUMP : FigurePose.RUN_A;
    }
}
