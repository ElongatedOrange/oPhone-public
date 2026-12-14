package com.elongatedorange.ophone.core.games.crossing;

import com.elongatedorange.ophone.core.games.GameInfo;
import com.elongatedorange.ophone.core.games.GameShell;
import com.elongatedorange.ophone.core.games.crossing.CrossingGame.Dir;
import com.elongatedorange.ophone.core.games.crossing.CrossingGame.End;
import com.elongatedorange.ophone.core.games.crossing.CrossingGame.Hen;
import com.elongatedorange.ophone.core.games.crossing.CrossingGame.Kind;
import com.elongatedorange.ophone.core.games.crossing.CrossingGame.Row;
import com.elongatedorange.ophone.core.input.GameInput;
import com.elongatedorange.ophone.core.ui.Align;
import com.elongatedorange.ophone.core.ui.Canvas;
import com.elongatedorange.ophone.core.ui.FontWeight;
import com.elongatedorange.ophone.core.ui.ImageRef;
import com.elongatedorange.ophone.core.ui.Theme;
import com.elongatedorange.ophone.protocol.Game;
import java.util.Collections;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;
import java.util.function.Supplier;

public final class CrossingApp extends GameShell<CrossingGame> {
    public static final String ID = "crossing";

    private static final GameInfo INFO = new GameInfo(Game.CROSSING, "Hen Hop", List.of(
            "Tap ahead to hop on, a side to step.",
            "Tap the bottom middle to hop back.",
            "Or use the move keys. Mind the fox!"));

    static final float CELL = Theme.SCREEN_W / (float) CrossingGame.COLUMNS, VIEW_ROW_Y = 540;
    static final float TOP_HALF = Theme.SCREEN_H / 2f, LEFT_THIRD = Theme.SCREEN_W / 3f,
            RIGHT_THIRD = 2 * Theme.SCREEN_W / 3f, BACK_STRIP = 660;
    static final float OVER_ROW_Y = 216;
    private static final int ROWS_BELOW = 7, ROWS_ABOVE = 15;
    private static final float VIEW_EASE = 0.3f;
    private static final float HOP_LIFT = 12;
    static final float EDGE_SPLASH = 20;
    private static final int FOX_SHOWS = 40;
    private static final float FOX_ROWS = 7;

    private static final int GRASS_A = 0xFF1D3A2A, GRASS_B = 0xFF21412F, HEDGE = 0xFF142A1E, BUSH = 0xFF1B3626;
    private static final int TUFT = 0xFF2F5C41, STEM = 0xFF3C7A52;
    private static final int[] PETALS = {0xFFFFD60A, 0xFFFF9F0A, 0xFFBF5AF2, 0xFFF2F2F7, 0xFFFF6B8A};
    private static final int ROCK = 0xFF5B616B, ROCK_LIGHT = 0xFF7D8490, ROCK_DARK = 0xFF41464E;
    private static final int GRAVEL = 0xFF25211E, SLEEPER = 0xFF4B3625, RAIL = 0xFFA9AFBA, RAIL_LIGHT = 0xFFD5D9E0;
    private static final int CART = 0xFF636B7A, CART_RIM = 0xFF8B93A1, CART_IN = 0xFF2A2E36, LAMP = 0xFFFFE08A;
    private static final int BEAM_NEAR = 0x26FFE08A, BEAM_FAR = 0x12FFE08A;
    private static final int[] ORES = {0xFFFFC857, 0xFF64D2FF, 0xFFFF6B5E, 0xFF5BD68A};
    private static final int WATER = 0xFF11304B, WATER_DEEP = 0xFF0E2940, RIPPLE = 0x3D9CC9F0, RING = 0xB3CFE8FF;
    private static final int PLANK = 0xFF8C5C2E, PLANK_LIGHT = 0xFFA9743F, PLANK_DARK = 0xFF6B4320, ROPE = 0xFFD9C48F;
    private static final int PAD = 0xFF2C8A57, PAD_LIGHT = 0xFF43B374, BLOSSOM = 0xFFFF9EC4, BLOSSOM_HEART = 0xFFFFD60A;
    private static final int HEN = 0xFFF6F1E7, HEN_SHADE = 0xFFD9D0C0, COMB = 0xFFFF453A, BEAK = 0xFFFF9F0A, EYE = 0xFF1C1C1E;
    private static final int FOX = 0xFFE8742A, FOX_DARK = 0xFF8F3F12, FOX_WHITE = 0xFFF6EDE0;
    private static final int SHADOW = 0x59000000, EDGE = 0x33000000, HUD_PLATE = 0xB81C1C1E, GOLD = 0xFFFFD60A;
    private static final int METER_BACK = 0x33FFFFFF, METER_WARM = 0xFFFF9F0A;

    private static final int DEV_STEER_TICKS = 130;

    private static final ImageRef GRASS_TEX = ImageRef.Vanilla.block("moss_block");
    private static final ImageRef GRASS_ALT_TEX = ImageRef.Vanilla.block("moss_block").tinted(0xFFDCE8DC);
    private static final ImageRef HEDGE_TEX = ImageRef.Vanilla.block("azalea_leaves");
    private static final ImageRef BUSH_TEX = ImageRef.Vanilla.block("flowering_azalea_leaves");
    private static final ImageRef ROCK_TEX = ImageRef.Vanilla.block("cobblestone");
    private static final ImageRef[] FLOWER_TEX = {ImageRef.Vanilla.block("dandelion"), ImageRef.Vanilla.block("poppy"),
            ImageRef.Vanilla.block("allium"), ImageRef.Vanilla.block("oxeye_daisy"),
            ImageRef.Vanilla.block("pink_tulip")};
    private static final ImageRef TUFT_TEX = ImageRef.Vanilla.block("short_grass").tinted(0xFF7CBD6B);
    private static final ImageRef GRAVEL_TEX = ImageRef.Vanilla.block("gravel").tinted(0xFF9A9A9A);
    private static final ImageRef.Vanilla WATER_TEX = ImageRef.Vanilla.block("water_still").tinted(0xFF3F76E4);
    private static final int WATER_FRAMES = 32;
    private static final ImageRef PAD_TEX = ImageRef.Vanilla.block("lily_pad").tinted(0xFF2F9E4F);
    private static final ImageRef PLANK_TEX = ImageRef.Vanilla.block("oak_planks");
    private static final ImageRef CART_TEX = ImageRef.Vanilla.block("iron_block").tinted(0xFFB8BEC8);
    private static final ImageRef CART_IN_TEX = ImageRef.Vanilla.block("coal_block");
    private static final ImageRef[] ORE_TEX = {ImageRef.Vanilla.block("gold_block"),
            ImageRef.Vanilla.block("diamond_block"), ImageRef.Vanilla.block("redstone_block"),
            ImageRef.Vanilla.block("emerald_block")};

    private static void tiles(Canvas c, ImageRef ref, float x, float y, float w, float h, float cell) {
        c.pushClip(x, y, w, h);
        for (float tx = x; tx < x + w; tx += cell) c.image(ref, tx, y, cell, cell, 0);
        c.popClip();
    }

    private float view, prevView;
    private CrossingPilot pilot = new CrossingPilot();

    public CrossingApp() {
        super(INFO, CrossingGame::new);
    }

    CrossingApp(Supplier<CrossingGame> newGame) {
        super(INFO, seed -> newGame.get(), () -> 0L);
    }

    CrossingGame current() { return game(); }

    @Override
    protected void onNewGame(CrossingGame game) {
        view = prevView = viewTarget(game);
        pilot = new CrossingPilot();
    }

    @Override
    protected void afterTick(CrossingGame game) {
        prevView = view;
        float target = viewTarget(game);
        view += (target - view) * VIEW_EASE;
        if (Math.abs(target - view) < 0.002f) view = target;
    }

    private static float viewTarget(CrossingGame game) {
        return Math.max(game.hen().row(), game.furthest() - 2);
    }

    private static final Set<GameInput> INPUTS = Collections.unmodifiableSet(EnumSet.of(GameInput.FORWARD, GameInput.BACK, GameInput.LEFT, GameInput.RIGHT, GameInput.JUMP));

    @Override public Set<GameInput> gameInputs() { return INPUTS; }

    @Override
    protected void inputGame(CrossingGame game, GameInput input, boolean down) {
        if (!down) return;
        switch (input) {
            case FORWARD, JUMP -> game.hop(Dir.FORWARD);
            case BACK -> game.hop(Dir.BACK);
            case LEFT -> game.hop(Dir.LEFT);
            case RIGHT -> game.hop(Dir.RIGHT);
            default -> { }
        }
    }

    @Override
    protected void tapGame(CrossingGame game, float x, float y) {
        game.hop(zone(x, y));
    }

    static Dir zone(float x, float y) {
        if (y < TOP_HALF) return Dir.FORWARD;
        if (x < LEFT_THIRD) return Dir.LEFT;
        if (x >= RIGHT_THIRD) return Dir.RIGHT;
        return y >= BACK_STRIP ? Dir.BACK : Dir.FORWARD;
    }

    @Override
    protected String overTitle(CrossingGame game) {
        return switch (game.end()) {
            case CART -> "Run Down";
            case WATER -> "Splash";
            case SWEPT -> "Swept Away";
            case WON -> "All the Way";
            default -> "Outfoxed";
        };
    }

    @Override
    public void devDrive(int tick) {
        if (tick < DEV_STEER_TICKS) pilot.drive(game());
    }

    private float viewAt(float partialTick) {
        return prevView + (view - prevView) * partialTick;
    }

    private static float rowY(float row, float view) {
        return VIEW_ROW_Y - (row - view) * CELL;
    }

    private static float hopPart(CrossingGame game, float partialTick) {
        if (game.over()) return 1f;
        return Math.min(1f, (game.hopAge() + partialTick) / CrossingGame.HOP_TICKS);
    }

    static float henX(CrossingGame game, float partialTick) {
        float part = hopPart(game, partialTick);
        double x = game.hen().x() - game.drift() * (1 - partialTick) - game.hopDx() * (1 - part);
        return (float) x * CELL;
    }

    static float henRow(CrossingGame game, float partialTick) {
        return game.hen().row() - game.hopRows() * (1 - hopPart(game, partialTick));
    }

    @Override
    protected void drawGame(Canvas c, CrossingGame game, float partialTick, boolean playing) {
        float at = state() == State.OVER ? game.hen().row() - (VIEW_ROW_Y - OVER_ROW_Y) / CELL : viewAt(partialTick);
        c.fillRect(0, 0, Theme.SCREEN_W, Theme.SCREEN_H, GRASS_A);
        int first = (int) Math.floor(at) - ROWS_BELOW, last = (int) Math.floor(at) + ROWS_ABOVE;
        double tick = game.ticks() - (1 - partialTick);
        for (int r = last; r >= first; r--) drawGround(c, game, r, rowY(r, at), tick);
        for (int r = last; r >= Math.max(0, first); r--) drawMovers(c, game.row(r), r, rowY(r, at), partialTick, game.ticks());
        drawFoxAndHen(c, game, at, partialTick);
        if (state() != State.MENU) drawHud(c, game);
    }

    private static int mix(int row, int column) {
        int h = row * 0x9E3779B1 + column * 0x85EBCA77;
        h ^= h >>> 15;
        h *= 0x2C1B3C6D;
        h ^= h >>> 12;
        return h & 0x7FFFFFFF;
    }

    private static void drawGround(Canvas c, CrossingGame game, int r, float y, double tick) {
        if (r < 0) {
            for (int col = 0; col < CrossingGame.COLUMNS; col++) {
                c.image(mix(r, col) % 3 == 0 ? BUSH_TEX : HEDGE_TEX, col * CELL, y, CELL, CELL, 0);
            }
            c.fillRect(0, y, Theme.SCREEN_W, CELL, 0x40000000);
            return;
        }
        Row row = game.row(r);
        switch (row.kind()) {
            case GRASS -> drawGrass(c, row, r, y);
            case TRACK -> drawTrack(c, y);
            case RAFTS, PADS -> drawWater(c, row, r, y, tick);
        }
    }

    private static void drawGrass(Canvas c, Row row, int r, float y) {
        tiles(c, (r & 1) == 0 ? GRASS_TEX : GRASS_ALT_TEX, 0, y, Theme.SCREEN_W, CELL, CELL);
        for (int col = 0; col < CrossingGame.COLUMNS; col++) {
            float x = col * CELL;
            int h = mix(r, col);
            if (!row.open(col)) {
                c.fillRoundRect(x + 5, y + 8, 32, 30, 5, SHADOW);
                c.image(ROCK_TEX, x + 4, y + 4, 32, 32, 5);
            } else if (h % 5 == 0) {
                c.image(FLOWER_TEX[h / 2000 % FLOWER_TEX.length], x + 2 + h / 5 % 14, y + 2 + h / 100 % 12, 24, 24, 0);
            } else if (h % 5 == 1) {
                c.image(TUFT_TEX, x + 2 + h / 5 % 14, y + 4 + h / 120 % 10, 24, 24, 0);
            }
        }
    }

    private static void drawTrack(Canvas c, float y) {
        tiles(c, GRAVEL_TEX, 0, y, Theme.SCREEN_W, CELL, CELL);
        for (float x = 7; x < Theme.SCREEN_W; x += 20) c.fillRoundRect(x, y + 6, 6, 28, 2, SLEEPER);
        for (float rail : new float[] {y + 11, y + 26}) {
            c.fillRect(0, rail, Theme.SCREEN_W, 3, RAIL);
            c.fillRect(0, rail, Theme.SCREEN_W, 1, RAIL_LIGHT);
        }
        c.fillRect(0, y, Theme.SCREEN_W, 2, EDGE);
    }

    private static void drawWater(Canvas c, Row row, int r, float y, double tick) {
        tiles(c, WATER_TEX.frame((int) Math.floor(tick / 2), WATER_FRAMES), 0, y, Theme.SCREEN_W, CELL, CELL);
        if ((r & 1) != 0) c.fillRect(0, y, Theme.SCREEN_W, CELL, 0x1F000000);
        float span = Theme.SCREEN_W + 40;
        for (int n = 0; n < 4; n++) {
            int h = mix(r, 31 + n);
            double x = (h % 4000 / 10.0 + row.velocity() * tick * CELL * 0.6) % span;
            if (x < 0) x += span;
            c.fillRoundRect((float) x - 30, y + 6 + n * 8 + h / 4000 % 4, 12 + h / 16000 % 10, 2, 1, RIPPLE);
        }
        c.fillRect(0, y, Theme.SCREEN_W, 2, EDGE);
        if (row.kind() != Kind.PADS) return;
        for (int col = 0; col < CrossingGame.COLUMNS; col++) {
            if (!row.open(col)) continue;
            float x = col * CELL;
            int h = mix(r, col);
            c.image(PAD_TEX, x + 2, y + 2, 36, 36, 0);
            if (h % 3 == 0) {
                c.fillRoundRect(x + 23, y + 22, 9, 9, 4.5f, BLOSSOM);
                c.fillRoundRect(x + 26, y + 25, 3, 3, 1.5f, BLOSSOM_HEART);
            }
        }
    }

    private static void drawMovers(Canvas c, Row row, int r, float y, float partialTick, long tick) {
        if (row.movers() == 0) return;
        double back = row.velocity() * (1 - partialTick);
        boolean right = row.velocity() >= 0;
        for (int m = 0; m < row.movers(); m++) {
            float x = (float) (row.left(m, tick) - back) * CELL, w = (float) row.length(m) * CELL;
            if (x > Theme.SCREEN_W + 50 || x + w < -50) continue;
            if (row.kind() == Kind.TRACK) drawCart(c, x, y, w, right, mix(r, m) % ORE_TEX.length);
            else drawRaft(c, x, y, w);
        }
    }

    private static void drawCart(Canvas c, float x, float y, float w, boolean right, int ore) {
        if (right) {
            c.fillRect(x + w, y + 11, 24, 18, BEAM_NEAR);
            c.fillRect(x + w + 24, y + 13, 20, 14, BEAM_FAR);
        } else {
            c.fillRect(x - 24, y + 11, 24, 18, BEAM_NEAR);
            c.fillRect(x - 44, y + 13, 20, 14, BEAM_FAR);
        }
        c.fillRoundRect(x + 2, y + 9, w, 28, 7, SHADOW);
        c.pushClip(x, y + 5, w, 29);
        for (float tx = x; tx < x + w; tx += 29) c.image(CART_TEX, tx, y + 5, 29, 29, 0);
        c.popClip();
        c.fillRoundRect(x + 4, y + 9, w - 8, 21, 3, CART_IN);
        ImageRef load = ORE_TEX[ore];
        for (float ox = x + 7; ox + 15 <= x + w - 5; ox += 17) c.image(load, ox, y + 12, 15, 15, 2);
        c.fillRoundRect(right ? x + w - 4 : x - 1, y + 14, 5, 11, 2, LAMP);
    }

    private static void drawRaft(Canvas c, float x, float y, float w) {
        c.fillRoundRect(x + 2, y + 8, w, 30, 6, SHADOW);
        c.pushClip(x, y + 4, w, 31);
        for (float tx = x; tx < x + w; tx += 31) c.image(PLANK_TEX, tx, y + 4, 31, 31, 0);
        c.popClip();
        c.fillRect(x, y + 32, w, 3, PLANK_DARK);
        c.fillRoundRect(x + 9, y + 3, 4, 33, 2, ROPE);
        c.fillRoundRect(x + w - 13, y + 3, 4, 33, 2, ROPE);
    }

    private void drawFoxAndHen(Canvas c, CrossingGame game, float at, float partialTick) {
        float x = henX(game, partialTick);
        float y = rowY(henRow(game, partialTick), at) + CELL / 2;
        float part = hopPart(game, partialTick);
        float lift = part < 1 ? HOP_LIFT * (float) Math.sin(Math.PI * part) : 0;
        End end = game.end();
        if (end == End.WATER || end == End.SWEPT) {
            drawSplash(c, Math.max(EDGE_SPLASH, Math.min(Theme.SCREEN_W - EDGE_SPLASH, x)), y, game.hen());
            if (end == End.SWEPT) drawFeathers(c, Math.max(EDGE_SPLASH, Math.min(Theme.SCREEN_W - EDGE_SPLASH, x)), y);
            return;
        }
        if (end == End.FOX) {
            drawFeathers(c, x, y);
            drawHen(c, x - 7, y + 2, 0, Dir.LEFT, true);
            drawFox(c, x + 8, y + 4);
            return;
        }
        if (end == End.CART) {
            drawFeathers(c, x, y);
            drawHen(c, x, y, 0, game.facing(), true);
            return;
        }
        float idle = game.idleTicks() - (1 - partialTick);
        if (idle > FOX_SHOWS) {
            float behind = 1 + FOX_ROWS * (1 - idle / CrossingGame.FOX_TICKS);
            drawFox(c, x, y + behind * CELL);
        }
        drawHen(c, x, y, lift, game.facing(), false);
    }

    private static void drawHen(Canvas c, float x, float ground, float lift, Dir facing, boolean flat) {
        float fx = facing == Dir.LEFT ? -1 : facing == Dir.RIGHT ? 1 : 0;
        float fy = facing == Dir.FORWARD ? -1 : facing == Dir.BACK ? 1 : 0;
        float shade = 24 - lift * 0.6f;
        c.fillRoundRect(x - shade / 2, ground + 5, shade, 10, 5, SHADOW);
        float y = ground - lift - 1;
        float bw = flat ? 30 : 24, bh = flat ? 17 : 22;
        c.fillRoundRect(x - fx * 12 - 5, y - fy * 12 - 5, 10, 10, 4, HEN_SHADE);
        float ww = fx == 0 ? 8 : 13, wh = fx == 0 ? 13 : 8, reach = flat ? 14 : 10;
        c.fillRoundRect(x - fy * reach - ww / 2, y + fx * reach - wh / 2 + 1, ww, wh, 4, HEN_SHADE);
        c.fillRoundRect(x + fy * reach - ww / 2, y - fx * reach - wh / 2 + 1, ww, wh, 4, HEN_SHADE);
        c.fillRoundRect(x - bw / 2, y - bh / 2, bw, bh, bh / 2, HEN);
        float hx = x + fx * 9, hy = y + fy * 9;
        c.fillRoundRect(hx - 7, hy - 7, 14, 14, 7, HEN);
        c.fillRoundRect(hx + fx * 8 - 3, hy + fy * 8 - 3, 6, 6, 2, BEAK);
        float cw = 5 + 4 * Math.abs(fx), ch = 5 + 4 * Math.abs(fy);
        c.fillRoundRect(hx - fx * 2 - cw / 2, hy - fy * 2 - ch / 2, cw, ch, 2.5f, COMB);
        c.fillRoundRect(hx + fx * 3 - fy * 5 - 1.25f, hy + fy * 3 + fx * 5 - 1.25f, 2.5f, 2.5f, 1.25f, EYE);
        c.fillRoundRect(hx + fx * 3 + fy * 5 - 1.25f, hy + fy * 3 - fx * 5 - 1.25f, 2.5f, 2.5f, 1.25f, EYE);
    }

    private static void drawFeathers(Canvas c, float x, float y) {
        float[][] at = {{-19, -13}, {17, -16}, {22, 6}, {-23, 9}, {3, -22}, {-6, 19}};
        for (int i = 0; i < at.length; i++) {
            boolean wide = i % 2 == 0;
            c.fillRoundRect(x + at[i][0] - (wide ? 4 : 2), y + at[i][1] - (wide ? 2 : 4), wide ? 8 : 4, wide ? 4 : 8, 2, HEN);
        }
    }

    private static void drawSplash(Canvas c, float x, float y, Hen hen) {
        int water = (hen.row() & 1) == 0 ? WATER : WATER_DEEP;
        c.fillRoundRect(x - 18, y - 18, 36, 36, 18, RIPPLE);
        c.fillRoundRect(x - 14, y - 14, 28, 28, 14, water);
        c.fillRoundRect(x - 10, y - 10, 20, 20, 10, RING);
        c.fillRoundRect(x - 7, y - 7, 14, 14, 7, water);
        c.fillRoundRect(x - 2, y - 2, 4, 4, 2, RING);
        c.fillRoundRect(x - 22, y - 20, 4, 4, 2, RING);
        c.fillRoundRect(x + 18, y - 17, 3, 3, 1.5f, RING);
        c.fillRoundRect(x + 14, y + 17, 4, 4, 2, RING);
    }

    private static void drawFox(Canvas c, float x, float y) {
        c.fillRoundRect(x - 11, y + 4, 24, 14, 6, SHADOW);
        c.fillRoundRect(x - 4, y + 9, 9, 17, 4.5f, FOX);
        c.fillRoundRect(x - 3.5f, y + 20, 8, 7, 3.5f, FOX_WHITE);
        c.fillRoundRect(x - 10, y - 6, 20, 22, 9, FOX);
        c.fillRoundRect(x - 11, y - 13, 7, 9, 2.5f, FOX_DARK);
        c.fillRoundRect(x + 4, y - 13, 7, 9, 2.5f, FOX_DARK);
        c.fillRoundRect(x - 9, y - 17, 18, 15, 7, FOX);
        c.fillRoundRect(x - 4, y - 21, 8, 9, 3.5f, FOX_WHITE);
        c.fillRoundRect(x - 1.5f, y - 22, 3, 3, 1.5f, EYE);
        c.fillRoundRect(x - 6, y - 13, 2.5f, 2.5f, 1.25f, EYE);
        c.fillRoundRect(x + 3.5f, y - 13, 2.5f, 2.5f, 1.25f, EYE);
    }

    private void drawHud(Canvas c, CrossingGame game) {
        String score = Integer.toString(game.score());
        boolean fox = game.idleTicks() > FOX_SHOWS && !game.over();
        float plate = Math.max(fox ? 116 : 64, c.textWidth(score, 34, FontWeight.SEMIBOLD) + 24);
        c.fillRoundRect(8, 46, plate, fox ? 84 : 68, 16, HUD_PLATE);
        boolean fresh = game.score() > 0 && game.idleTicks() < CrossingGame.HOP_TICKS && !game.over();
        c.text("Score", 20, 54, 14, FontWeight.REGULAR, Theme.TEXT_DIM, Align.LEFT);
        c.text(score, 20, 72, 34, FontWeight.SEMIBOLD, fresh ? GOLD : Theme.TEXT, Align.LEFT);
        if (!fox) return;
        float near = Math.min(1f, (float) game.idleTicks() / CrossingGame.FOX_TICKS);
        c.fillRoundRect(20, 114, 92, 6, 3, METER_BACK);
        c.fillRoundRect(20, 114, 92 * near, 6, 3, near > 0.7f ? Theme.DANGER : METER_WARM);
    }
}
