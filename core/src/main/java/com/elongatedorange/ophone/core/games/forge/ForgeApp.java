package com.elongatedorange.ophone.core.games.forge;

import com.elongatedorange.ophone.core.games.GameInfo;
import com.elongatedorange.ophone.core.games.GameShell;
import com.elongatedorange.ophone.core.games.forge.ForgeGame.Fuse;
import com.elongatedorange.ophone.core.games.forge.ForgeGame.Phase;
import com.elongatedorange.ophone.core.ui.Align;
import com.elongatedorange.ophone.core.ui.Canvas;
import com.elongatedorange.ophone.core.ui.FontWeight;
import com.elongatedorange.ophone.core.ui.Theme;
import com.elongatedorange.ophone.protocol.Game;
import java.util.List;
import java.util.function.Supplier;

public final class ForgeApp extends GameShell<ForgeGame> {
    public static final String ID = "forge";

    private static final GameInfo INFO = new GameInfo(Game.FORGE, "Ore Forge", List.of(
            "Tap an empty cell to place an ore.",
            "Three alike that touch fuse into one",
            "of the next tier. Chains score more."));

    static final float BOARD_X = 20, BOARD_Y = 222, CELL = 64;
    private static final float BOARD_W = CELL * ForgeGame.SIZE, PANEL_PAD = 8, PANEL_R = 22;
    private static final float SLOT = 58, SLOT_R = 13, TILE = 56;
    private static final float NEXT_X = 316, NEXT_Y = 94, NEXT_SIZE = 44, AFTER_X = 268, AFTER_SIZE = 28;
    private static final float LADDER_Y = BOARD_Y + BOARD_W + 36, CAPTION_Y = LADDER_Y + 26, LADDER_STEP = BOARD_W / 8, LADDER_TILE = 24;
    private static final float GATHER = 0.5f;
    private static final float END_STAGGER = 0.7f, END_FADE = 5f, BANNER_AT = 8f;

    private static final int BG_TOP = 0xFF15171D, BG_BOTTOM = 0xFF09090B, GLOW = 0x30FF7A1A, GLOW_NONE = 0x00FF7A1A;
    private static final int PANEL = 0xFF1C1C1E, SLOT_COLOR = 0xFF28282C, CHAIN = 0xFFFF9F0A;
    private static final int COBBLE_CRACK = 0xFF55555A;

    private static final int[] FACE = {0, 0xFF3D434C, 0xFFD9793F, 0xFFDAD5C8, 0xFFF5C518, 0xFFE23A2E, 0xFF22C55E,
            0xFF38D6E0, 0xFF7A52C7, 0xFF85858A};
    private static final int[] LIP = {0, 0xFF24272D, 0xFF9C4F22, 0xFF9B968A, 0xFFB08A00, 0xFF9C1F17, 0xFF14803C,
            0xFF1A8F99, 0xFF4A2E85, 0xFF5A5A5F};
    private static final int[] STONE = {0, 0xFF17191D, 0xFFF6B285, 0xFFF8F5EE, 0xFFFFE98A, 0xFFFF8A7F, 0xFF8AF3B0,
            0xFFB4F7FA, 0xFFBDA3F0, 0xFF85858A};
    private static final int[] MARK = {0, 0xFF8D95A1, 0xFF9C4F22, 0xFF7C776C, 0xFF8F7000, 0xFF9C1F17, 0xFF14803C,
            0xFF1A8F99, 0xFF4A2E85, 0};

    private static final int DEV_PLAY_TICKS = 60, DEV_FUSE_TICK = 91, DEV_END_TICK = 110, DEV_PACE = 4;

    private int hover = -1;

    public ForgeApp() {
        super(INFO, ForgeGame::new);
    }

    ForgeApp(Supplier<ForgeGame> newGame) {
        super(INFO, seed -> newGame.get(), () -> 0L);
    }

    ForgeGame current() { return game(); }

    @Override protected boolean wantsKeys() { return false; }

    @Override protected String overTitle(ForgeGame game) { return "Board Full"; }

    @Override
    protected void onNewGame(ForgeGame game) {
        hover = -1;
    }

    static float centreX(int cell) { return BOARD_X + (cell % ForgeGame.SIZE + 0.5f) * CELL; }

    static float centreY(int cell) { return BOARD_Y + (cell / ForgeGame.SIZE + 0.5f) * CELL; }

    private static int cellAt(float x, float y) {
        if (x < BOARD_X || y < BOARD_Y || x >= BOARD_X + BOARD_W || y >= BOARD_Y + BOARD_W) return -1;
        return (int) ((y - BOARD_Y) / CELL) * ForgeGame.SIZE + (int) ((x - BOARD_X) / CELL);
    }

    @Override
    protected void tapGame(ForgeGame game, float x, float y) {
        int cell = cellAt(x, y);
        if (cell >= 0) game.place(cell);
    }

    @Override
    protected void pointerGame(ForgeGame game, float x, float y, boolean held) {
        hover = cellAt(x, y);
    }

    @Override
    public void devDrive(int tick) {
        ForgeGame game = game();
        if (!game.idle()) return;
        if (tick == DEV_FUSE_TICK) game.place(choose(game, true));
        else if (tick > DEV_FUSE_TICK && tick < DEV_END_TICK || tick % DEV_PACE != 0) return;
        else if (tick < DEV_PLAY_TICKS) game.place(choose(game, true));
        else if (tick < DEV_FUSE_TICK - ForgeGame.DROP_TICKS) game.place(choose(game, false));
        else if (tick >= DEV_END_TICK) game.place(waste(game));
    }

    static int choose(ForgeGame game) {
        return choose(game, true);
    }

    private static int choose(ForgeGame game, boolean fuse) {
        int[] board = game.cells();
        int ore = game.next(), best = -1;
        long bestValue = Long.MIN_VALUE;
        for (int cell = 0; cell < ForgeGame.CELLS; cell++) {
            if (board[cell] != ForgeGame.EMPTY) continue;
            int same = 0, above = 0, open = 0;
            for (int n : ForgeGame.neighbours(cell)) {
                if (board[n] == ore) same++;
                else if (board[n] == ore + 1) above++;
                else if (board[n] == ForgeGame.EMPTY) open++;
            }
            long worth = ForgeGame.worth(board, cell, ore);
            long value = ore == ForgeGame.COBBLE ? -open
                    : (fuse ? worth : -worth) * 1000L + same * 40 + above * 15 - open * 3;
            if (value > bestValue) {
                bestValue = value;
                best = cell;
            }
        }
        return best;
    }

    private static int waste(ForgeGame game) {
        int[] board = game.cells();
        int best = -1, least = Integer.MAX_VALUE;
        for (int cell = 0; cell < ForgeGame.CELLS; cell++) {
            if (board[cell] != ForgeGame.EMPTY) continue;
            int worth = ForgeGame.worth(board, cell, game.next());
            if (worth < least) {
                least = worth;
                best = cell;
            }
        }
        return best;
    }

    @Override
    protected void drawGame(Canvas c, ForgeGame game, float partialTick, boolean playing) {
        c.gradient(0, 0, Theme.SCREEN_W, Theme.SCREEN_H, BG_TOP, BG_BOTTOM);
        c.gradient(0, Theme.SCREEN_H - 220, Theme.SCREEN_W, 220, GLOW_NONE, GLOW);
        c.fillRoundRect(BOARD_X - PANEL_PAD, BOARD_Y - PANEL_PAD, BOARD_W + 2 * PANEL_PAD, BOARD_W + 2 * PANEL_PAD,
                PANEL_R, PANEL);
        for (int cell = 0; cell < ForgeGame.CELLS; cell++) {
            c.fillRoundRect(centreX(cell) - SLOT / 2, centreY(cell) - SLOT / 2, SLOT, SLOT, SLOT_R, SLOT_COLOR);
        }

        Phase phase = game.phase();
        Fuse fuse = phase == Phase.FUSE ? game.lastFuse() : null;
        float fuseAt = fuse == null ? 0 : progress(game, ForgeGame.FUSE_TICKS, partialTick);
        float drop = phase == Phase.DROP ? progress(game, ForgeGame.DROP_TICKS, partialTick) : 1f;

        for (int cell = 0; cell < ForgeGame.CELLS; cell++) {
            int ore = game.at(cell);
            if (fuse != null && cell == fuse.cell()) continue;
            if (ore == ForgeGame.EMPTY) continue;
            float scale = phase == Phase.DROP && cell == game.activeCell() ? landing(drop) : 1f;
            drawOre(c, ore, centreX(cell), centreY(cell), TILE * scale, 1f);
        }
        if (playing && game.idle() && hover >= 0 && game.at(hover) == ForgeGame.EMPTY) {
            drawOre(c, game.next(), centreX(hover), centreY(hover), TILE * 0.86f, 0.35f);
        }
        if (game.queued() >= 0) {
            drawOre(c, game.next(), centreX(game.queued()), centreY(game.queued()), TILE * 0.86f, 0.5f);
        }
        if (fuse != null) drawFuse(c, game, fuse, fuseAt);
        if (phase == Phase.END) drawEnd(c, game, playing ? partialTick : 0f);

        drawLadder(c, game);
        drawNext(c, game);
        if (state() != State.MENU) {
            c.text("Score", 20, 54, 14, FontWeight.REGULAR, Theme.TEXT_DIM, Align.LEFT);
            c.text(Integer.toString(game.points()), 20, 72, 34, FontWeight.SEMIBOLD, Theme.TEXT, Align.LEFT);
        }
        if (fuse != null) drawGain(c, fuse, fuseAt);
    }

    private static float progress(ForgeGame game, int length, float partialTick) {
        float p = (length - game.busy() + partialTick) / length;
        return Math.max(0f, Math.min(1f, p));
    }

    private static float landing(float p) {
        float back = 1.70158f, q = p - 1;
        return 0.55f + 0.45f * (1 + (back + 1) * q * q * q + back * q * q);
    }

    private static float smooth(float t) { return t * t * (3 - 2 * t); }

    private static void drawFuse(Canvas c, ForgeGame game, Fuse fuse, float p) {
        float tx = centreX(fuse.cell()), ty = centreY(fuse.cell());
        if (p < GATHER) {
            float q = smooth(p / GATHER);
            for (int cell : fuse.cobble()) {
                drawOre(c, ForgeGame.COBBLE, centreX(cell), centreY(cell), TILE * (1 - q), 1f);
            }
            drawOre(c, fuse.tier(), tx, ty, TILE, 1f);
            for (int cell : fuse.from()) {
                float x = centreX(cell) + (tx - centreX(cell)) * q, y = centreY(cell) + (ty - centreY(cell)) * q;
                drawOre(c, fuse.tier(), x, y, TILE * (1 - 0.35f * q), 1f);
            }
            return;
        }
        float q = (p - GATHER) / (1 - GATHER), fade = (1 - q) * (1 - q);
        int made = game.at(fuse.cell());
        float ring = TILE * (1.05f + 0.55f * q);
        c.fillRoundRect(tx - ring / 2, ty - ring / 2, ring, ring, ring * 0.24f, withAlpha(Theme.TEXT, 0.55f * fade));
        if (made != ForgeGame.EMPTY) {
            drawOre(c, made, tx, ty, TILE * (1 + 0.28f * fade), 1f);
        } else {
            drawOre(c, fuse.tier(), tx, ty, TILE * (1 - q), 1f);
        }
    }

    private static void drawGain(Canvas c, Fuse fuse, float p) {
        float alpha = p < 0.75f ? 1f : (1 - p) / 0.25f;
        float x = Math.max(48, Math.min(Theme.SCREEN_W - 48, centreX(fuse.cell())));
        float y = centreY(fuse.cell()) - 46 - 18 * smooth(p);
        String gain = "+" + fuse.points();
        c.text(gain, x + 1, y + 1.5f, 22, FontWeight.SEMIBOLD, withAlpha(Theme.BG, 0.6f * alpha), Align.CENTER);
        c.text(gain, x, y, 22, FontWeight.SEMIBOLD, withAlpha(Theme.TEXT, alpha), Align.CENTER);
        if (fuse.step() > 1) {
            String chain = "Chain x" + fuse.step();
            c.text(chain, x + 1, y - 15.5f, 13, FontWeight.SEMIBOLD, withAlpha(Theme.BG, 0.6f * alpha), Align.CENTER);
            c.text(chain, x, y - 17, 13, FontWeight.SEMIBOLD, withAlpha(CHAIN, alpha), Align.CENTER);
        }
    }

    private static void drawEnd(Canvas c, ForgeGame game, float partialTick) {
        float at = game.endTicks() + partialTick;
        for (int cell = 0; cell < ForgeGame.CELLS; cell++) {
            float dark = Math.max(0f, Math.min(1f, (at - cell * END_STAGGER) / END_FADE));
            if (dark <= 0) continue;
            c.fillRoundRect(centreX(cell) - SLOT / 2, centreY(cell) - SLOT / 2, SLOT, SLOT, SLOT_R,
                    withAlpha(Theme.BG, 0.62f * dark));
        }
        if (at < BANNER_AT || game.over()) return;
        float mid = Theme.SCREEN_W / 2f, y = BOARD_Y + BOARD_W / 2 - 24;
        c.fillRoundRect(mid - 96, y, 192, 48, 24, 0xF21C1C1E);
        c.text("Board full", mid, y + 13, 22, FontWeight.SEMIBOLD, Theme.DANGER, Align.CENTER);
    }

    private static void drawNext(Canvas c, ForgeGame game) {
        c.text("Next", Theme.SCREEN_W - 20, 54, 14, FontWeight.REGULAR, Theme.TEXT_DIM, Align.RIGHT);
        drawOre(c, game.afterNext(), AFTER_X, NEXT_Y + (NEXT_SIZE - AFTER_SIZE) / 2, AFTER_SIZE, 0.6f);
        drawOre(c, game.next(), NEXT_X, NEXT_Y, NEXT_SIZE, 1f);
    }

    private static void drawLadder(Canvas c, ForgeGame game) {
        int reached = Math.max(ForgeGame.IRON, game.highest());
        for (int tier = ForgeGame.COAL; tier <= ForgeGame.NETHERITE; tier++) {
            float x = BOARD_X + (tier - 0.5f) * LADDER_STEP;
            drawOre(c, tier, x, LADDER_Y, LADDER_TILE, tier <= reached ? 1f : 0.28f);
            if (tier < ForgeGame.NETHERITE) {
                c.fillRoundRect(x + LADDER_STEP / 2 - 1.5f, LADDER_Y - 1.5f, 3, 3, 1.5f, Theme.TEXT_DIM);
            }
        }
        String caption = game.next() == ForgeGame.COBBLE ? "Cobblestone goes when ores fuse beside it"
                : "Three alike fuse into the next ore";
        c.text(caption, Theme.SCREEN_W / 2f, CAPTION_Y, 13, FontWeight.REGULAR, Theme.TEXT_DIM, Align.CENTER);
    }

    private static void drawOre(Canvas c, int ore, float cx, float cy, float size, float alpha) {
        if (ore < ForgeGame.COAL || ore > ForgeGame.COBBLE || size <= 0.5f) return;
        float x = cx - size / 2, y = cy - size / 2, r = size * 0.22f, lip = size * 0.08f;
        c.fillRoundRect(x, y, size, size, r, withAlpha(LIP[ore], alpha));
        c.fillRoundRect(x, y, size, size - lip, r, withAlpha(FACE[ore], alpha));
        float my = cy - lip / 2;
        if (ore == ForgeGame.COBBLE) {
            int crack = withAlpha(COBBLE_CRACK, alpha);
            float u = size / 14f;
            c.fillRect(cx - 4 * u, my - 3 * u, 5 * u, u, crack);
            c.fillRect(cx, my - 3 * u, u, 3 * u, crack);
            c.fillRect(cx - 2 * u, my + u, 6 * u, u, crack);
            c.fillRect(cx - 2 * u, my + u, u, 3 * u, crack);
            c.fillRect(cx + 3 * u, my - u, u, 2 * u, crack);
            return;
        }
        float stone = size * 0.52f;
        c.fillRoundRect(cx - stone / 2, my - stone / 2, stone, stone, stone * 0.3f, withAlpha(STONE[ore], alpha));
        float glint = stone * 0.2f;
        c.fillRoundRect(cx - stone / 2 + glint * 0.7f, my - stone / 2 + glint * 0.7f, glint, glint, glint / 2,
                withAlpha(Theme.TEXT, (ore == ForgeGame.COAL ? 0.25f : 0.7f) * alpha));
        if (size >= 40) {
            float text = stone * 0.74f;
            c.text(Integer.toString(ore), cx, my - text / 2, text, FontWeight.SEMIBOLD, withAlpha(MARK[ore], alpha),
                    Align.CENTER);
        }
    }

    private static int withAlpha(int argb, float alpha) {
        int a = Math.round((argb >>> 24) * Math.max(0f, Math.min(1f, alpha)));
        return a << 24 | argb & 0xFFFFFF;
    }
}
