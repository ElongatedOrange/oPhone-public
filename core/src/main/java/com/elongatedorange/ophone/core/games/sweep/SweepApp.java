package com.elongatedorange.ophone.core.games.sweep;

import com.elongatedorange.ophone.core.games.GameInfo;
import com.elongatedorange.ophone.core.games.GameShell;
import com.elongatedorange.ophone.core.games.sweep.SweepGame.Status;
import com.elongatedorange.ophone.core.ui.Align;
import com.elongatedorange.ophone.core.ui.Canvas;
import com.elongatedorange.ophone.core.ui.FontWeight;
import com.elongatedorange.ophone.core.ui.ImageRef;
import com.elongatedorange.ophone.core.ui.Theme;
import com.elongatedorange.ophone.protocol.Game;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.function.Supplier;

public final class SweepApp extends GameShell<SweepGame> {
    public static final String ID = "sweep";

    private static final GameInfo INFO = new GameInfo(Game.SWEEP, "Creeper Sweep", List.of(
            "Tap to dig. Switch to Flag to mark.", "Tap a number to open around its flags.",
            "Clear the field fast for a bonus."));

    static final float CELL = 38, BOARD_X = (Theme.SCREEN_W - SweepGame.COLUMNS * CELL) / 2, BOARD_Y = 136;
    static final float TILE = 34, LIP = 3, TILE_RADIUS = 7;
    private static final float TILE_INSET = (CELL - TILE) / 2;
    private static final float BOARD_W = SweepGame.COLUMNS * CELL, BOARD_H = SweepGame.ROWS * CELL;

    static final float MODE_Y = 640, MODE_H = 52, MODE_W = 244, DIG_X = 180 - MODE_W / 4, FLAG_X = 180 + MODE_W / 4;
    private static final float MODE_LEFT = 180 - MODE_W / 2, MODE_TOP = MODE_Y - MODE_H / 2;

    static final int COVER = 0xFF3F7A57, COVER_LIP = 0xFF2A5540, OPEN = 0xFF0F0F11;
    static final int FLAG_RED = 0xFFFF5A4D, FLAG_MODE = 0xFFD9483B, POLE = 0xFFE5E5EA;
    static final int CREEPER_GREEN = 0xFF6BCB4B, CREEPER_DARK = 0xFF12240F, STRUCK = 0xFFB3261E, WRONG = 0xFF7A2A25;
    static final int WON_COVER = 0xFF2F9E55;
    static final ImageRef COVER_TEX = ImageRef.Vanilla.block("moss_block");
    static final ImageRef WON_TEX = ImageRef.Vanilla.block("emerald_block");
    static final ImageRef OPEN_TEX = ImageRef.Vanilla.block("deepslate").tinted(0xFF6E6E6E);
    static final ImageRef STRUCK_TEX = ImageRef.Vanilla.block("tnt_side");
    static final ImageRef WRONG_TEX = ImageRef.Vanilla.block("red_nether_bricks");
    static final ImageRef FLAG_TEX = ImageRef.Vanilla.block("redstone_torch");
    static final ImageRef FLAG_OFF_TEX = ImageRef.Vanilla.block("redstone_torch_off");
    static final ImageRef CREEPER_TEX = ImageRef.Vanilla.entity("creeper/creeper", 64, 32, 8, 8, 8, 8);
    private static final float BLOCK_RADIUS = 3;
    private static final int[] NUMBER = {0, 0xFF64D2FF, 0xFF5EE08A, 0xFFFFD60A, 0xFFFF9F0A, 0xFFFF6B8B, 0xFFBF8BFF,
            0xFFFFFFFF, 0xFFAEAEB2};

    private static final float OPEN_TICKS = 4, RIPPLE = 1;
    private static final float NEVER = Float.MAX_VALUE, SETTLED = 1e9f;

    private boolean flagChosen;
    private final float[][] openedAt = new float[SweepGame.COLUMNS][SweepGame.ROWS];
    private final float[][] flaggedAt = new float[SweepGame.COLUMNS][SweepGame.ROWS];
    private final float[][] shownAt = new float[SweepGame.COLUMNS][SweepGame.ROWS];

    public SweepApp() {
        super(INFO, SweepGame::new);
    }

    SweepApp(Supplier<SweepGame> newGame) {
        super(INFO, seed -> newGame.get(), () -> 0L);
    }

    SweepGame current() { return game(); }

    boolean flagging() { return flagChosen; }

    @Override protected boolean wantsKeys() { return false; }

    @Override protected String overTitle(SweepGame game) {
        return game.status() == Status.WON ? "Field Cleared" : "Creeper!";
    }

    @Override
    protected void onNewGame(SweepGame game) {
        flagChosen = false;
        for (int c = 0; c < SweepGame.COLUMNS; c++) {
            for (int r = 0; r < SweepGame.ROWS; r++) {
                openedAt[c][r] = game.open(c, r) ? -NEVER : NEVER;
                flaggedAt[c][r] = -NEVER;
                shownAt[c][r] = -NEVER;
            }
        }
    }

    @Override
    protected void tapGame(SweepGame game, float x, float y) {
        if (game.status() != Status.PLAYING) return;
        if (y >= MODE_TOP && y < MODE_TOP + MODE_H && x >= MODE_LEFT && x < MODE_LEFT + MODE_W) {
            flagChosen = x >= 180;
            return;
        }
        if (x < BOARD_X || y < BOARD_Y) return;
        int col = (int) ((x - BOARD_X) / CELL), row = (int) ((y - BOARD_Y) / CELL);
        if (col >= SweepGame.COLUMNS || row >= SweepGame.ROWS) return;
        if (flagging() && !game.open(col, row)) {
            if (game.toggleFlag(col, row) && game.flagged(col, row)) flaggedAt[col][row] = game.ticks();
            return;
        }
        if (!game.uncover(col, row)) return;
        for (int c = 0; c < SweepGame.COLUMNS; c++) {
            for (int r = 0; r < SweepGame.ROWS; r++) {
                if (game.open(c, r) && openedAt[c][r] == NEVER) {
                    openedAt[c][r] = game.ticks() + RIPPLE * Math.max(Math.abs(c - col), Math.abs(r - row));
                }
            }
        }
        if (game.status() == Status.LOST) scheduleReveal(game);
    }

    private void scheduleReveal(SweepGame game) {
        int sc = game.struckColumn(), sr = game.struckRow();
        List<int[]> hidden = new ArrayList<>();
        for (int c = 0; c < SweepGame.COLUMNS; c++) {
            for (int r = 0; r < SweepGame.ROWS; r++) {
                if (game.creeper(c, r) && !game.flagged(c, r) && (c != sc || r != sr)) hidden.add(new int[] {c, r});
            }
        }
        hidden.sort(Comparator.comparingInt(p -> (p[0] - sc) * (p[0] - sc) + (p[1] - sr) * (p[1] - sr)));
        float window = game.overTick() - game.endedTick() - 14;
        float step = Math.min(8f, window / Math.max(1, hidden.size() - 1));
        shownAt[sc][sr] = game.endedTick();
        for (int i = 0; i < hidden.size(); i++) {
            shownAt[hidden.get(i)[0]][hidden.get(i)[1]] = game.endedTick() + 4 + i * step;
        }
    }

    @Override
    public void devDrive(int tick) {
        SweepGame game = game();
        if (tick % 5 != 2 || game.status() != Status.PLAYING) return;
        if (!game.started()) {
            tapCell(SweepGame.COLUMNS / 2, SweepGame.ROWS / 2);
            return;
        }
        int[] move = certainMove(game);
        if (move == null) {
            if (tick < 110) return;
            move = guess(game);
        }
        boolean flag = move[2] == 1;
        if (flag != flagChosen) {
            onTap(flag ? FLAG_X : DIG_X, MODE_Y);
            return;
        }
        tapCell(move[0], move[1]);
    }

    private void tapCell(int col, int row) {
        onTap(cellX(col) + CELL / 2, cellY(row) + CELL / 2);
    }

    static int[] certainMove(SweepGame game) {
        for (int col = 0; col < SweepGame.COLUMNS; col++) {
            for (int row = 0; row < SweepGame.ROWS; row++) {
                int number = game.number(col, row);
                if (number <= 0) continue;
                int flagged = 0, covered = 0, fc = -1, fr = -1;
                for (int c = Math.max(0, col - 1); c <= Math.min(SweepGame.COLUMNS - 1, col + 1); c++) {
                    for (int r = Math.max(0, row - 1); r <= Math.min(SweepGame.ROWS - 1, row + 1); r++) {
                        if (game.flagged(c, r)) {
                            flagged++;
                        } else if (!game.open(c, r)) {
                            covered++;
                            if (fc < 0) {
                                fc = c;
                                fr = r;
                            }
                        }
                    }
                }
                if (covered == 0) continue;
                if (flagged == number) return new int[] {fc, fr, 0};
                if (flagged + covered == number) return new int[] {fc, fr, 1};
            }
        }
        return null;
    }

    private static int[] guess(SweepGame game) {
        int unknown = 0;
        for (int c = 0; c < SweepGame.COLUMNS; c++) {
            for (int r = 0; r < SweepGame.ROWS; r++) if (!game.open(c, r) && !game.flagged(c, r)) unknown++;
        }
        float elsewhere = unknown == 0 ? 1f : Math.min(1f, (float) game.creepersLeft() / unknown);
        int[] best = null;
        float bestRisk = 2f;
        for (int col = 0; col < SweepGame.COLUMNS; col++) {
            for (int row = 0; row < SweepGame.ROWS; row++) {
                if (game.open(col, row) || game.flagged(col, row)) continue;
                float risk = -1f;
                for (int c = Math.max(0, col - 1); c <= Math.min(SweepGame.COLUMNS - 1, col + 1); c++) {
                    for (int r = Math.max(0, row - 1); r <= Math.min(SweepGame.ROWS - 1, row + 1); r++) {
                        int number = game.number(c, r);
                        if (number <= 0) continue;
                        int flagged = 0, covered = 0;
                        for (int c2 = Math.max(0, c - 1); c2 <= Math.min(SweepGame.COLUMNS - 1, c + 1); c2++) {
                            for (int r2 = Math.max(0, r - 1); r2 <= Math.min(SweepGame.ROWS - 1, r + 1); r2++) {
                                if (game.flagged(c2, r2)) flagged++;
                                else if (!game.open(c2, r2)) covered++;
                            }
                        }
                        risk = Math.max(risk, (float) (number - flagged) / covered);
                    }
                }
                if (risk < 0) risk = elsewhere;
                if (risk < bestRisk) {
                    bestRisk = risk;
                    best = new int[] {col, row, 0};
                }
            }
        }
        return best;
    }

    @Override
    protected void drawGame(Canvas c, SweepGame game, float partialTick, boolean playing) {
        c.fillRect(0, 0, Theme.SCREEN_W, Theme.SCREEN_H, Theme.BG);
        boolean ended = game.status() != Status.PLAYING;
        float now = playing ? game.ticks() + partialTick : SETTLED;

        c.text("Score", 20, 54, 14, FontWeight.REGULAR, Theme.TEXT_DIM, Align.LEFT);
        c.text(Integer.toString(game.score()), 20, 72, 34, FontWeight.SEMIBOLD, Theme.TEXT, Align.LEFT);
        int seconds = game.endedSeconds();
        c.text("Time", 180, 54, 14, FontWeight.REGULAR, Theme.TEXT_DIM, Align.CENTER);
        c.text(seconds / 60 + ":" + (seconds % 60 < 10 ? "0" : "") + seconds % 60, 180, 72, 34, FontWeight.SEMIBOLD,
                Theme.TEXT, Align.CENTER);
        c.text("Creepers", 340, 54, 14, FontWeight.REGULAR, Theme.TEXT_DIM, Align.RIGHT);
        c.text(Integer.toString(game.status() == Status.WON ? 0 : game.creepersLeft()), 340, 72, 34,
                FontWeight.SEMIBOLD, Theme.TEXT, Align.RIGHT);

        boolean flagging = flagging() && !ended;
        if (flagging) c.fillRoundRect(BOARD_X - 7, BOARD_Y - 7, BOARD_W + 14, BOARD_H + 14, 15, FLAG_MODE);
        c.fillRoundRect(BOARD_X - 4, BOARD_Y - 4, BOARD_W + 8, BOARD_H + 8, 12, Theme.SURFACE);
        for (int col = 0; col < SweepGame.COLUMNS; col++) {
            for (int row = 0; row < SweepGame.ROWS; row++) drawCell(c, game, col, row, now);
        }

        if (ended) {
            drawResult(c, game);
        } else {
            drawMode(c, flagging);
        }
    }

    private void drawCell(Canvas c, SweepGame game, int col, int row, float now) {
        float x = cellX(col) + TILE_INSET, y = cellY(row) + TILE_INSET;
        float mx = cellX(col) + CELL / 2, my = cellY(row) + CELL / 2;
        if (game.open(col, row)) {
            float age = now - openedAt[col][row];
            if (age < 0) {
                cover(c, x, y, 1f, COVER, COVER_LIP);
                return;
            }
            c.image(OPEN_TEX, x, y, TILE, TILE, BLOCK_RADIUS);
            int number = game.number(col, row);
            if (number > 0) {
                c.text(Integer.toString(number), mx, my - 11, 22, FontWeight.SEMIBOLD, NUMBER[number], Align.CENTER);
            }
            if (age < OPEN_TICKS) cover(c, x, y, 1f - age / OPEN_TICKS, COVER, COVER_LIP);
            return;
        }
        Status status = game.status();
        boolean creeper = status != Status.PLAYING && game.creeper(col, row);
        if (status == Status.LOST && creeper && !game.flagged(col, row)) {
            float age = now - shownAt[col][row];
            if (age < 0) {
                cover(c, x, y, 1f, COVER, COVER_LIP);
                return;
            }
            boolean struck = col == game.struckColumn() && row == game.struckRow();
            if (struck) {
                if (age < 8) {
                    float grow = 3 + age * 2.5f;
                    int alpha = (int) (200 * (1 - age / 8));
                    c.fillRoundRect(x - grow, y - grow, TILE + 2 * grow, TILE + 2 * grow, TILE_RADIUS + grow,
                            alpha << 24 | (FLAG_RED & 0xFFFFFF));
                }
                c.image(STRUCK_TEX, x, y, TILE, TILE, BLOCK_RADIUS);
            } else {
                c.image(OPEN_TEX, x, y, TILE, TILE, BLOCK_RADIUS);
            }
            face(c, mx, my, 24 * pop(age));
            return;
        }
        if (status == Status.WON && creeper) {
            float age = now - (game.endedTick() + (col + row) * 0.8f);
            if (age < 0 && !game.flagged(col, row)) {
                cover(c, x, y, 1f, COVER, COVER_LIP);
                return;
            }
            cover(c, x, y, 1f, age < 0 ? COVER : WON_COVER, COVER_LIP);
            flag(c, mx, my, game.flagged(col, row) ? 1f : pop(age), FLAG_RED);
            return;
        }
        if (!game.flagged(col, row)) {
            cover(c, x, y, 1f, COVER, COVER_LIP);
            return;
        }
        if (status == Status.LOST && !creeper) {
            c.image(WRONG_TEX, x, y, TILE, TILE, BLOCK_RADIUS);
            flag(c, mx, my, 1f, POLE);
            return;
        }
        cover(c, x, y, 1f, COVER, COVER_LIP);
        flag(c, mx, my, pop(now - flaggedAt[col][row]), FLAG_RED);
    }

    private static float pop(float age) {
        if (age >= 3) return 1f;
        if (age <= 0) return 0.4f;
        float p = age / 3;
        return 0.4f + 0.6f * p + 0.8f * p * (1 - p);
    }

    private static void cover(Canvas c, float x, float y, float scale, int face, int lip) {
        ImageRef tex = face == WON_COVER ? WON_TEX : COVER_TEX;
        if (scale >= 1f) {
            c.fillRoundRect(x, y, TILE, TILE, BLOCK_RADIUS, lip);
            c.image(tex, x, y, TILE, TILE - LIP, BLOCK_RADIUS);
            return;
        }
        float size = TILE * scale, off = (TILE - size) / 2;
        c.image(tex, x + off, y + off, size, size, BLOCK_RADIUS * scale);
    }

    private static void flag(Canvas c, float mx, float my, float s, int pennant) {
        float size = 26 * s;
        c.image(pennant == POLE ? FLAG_OFF_TEX : FLAG_TEX, mx - size / 2, my - size / 2 - 2 * s, size, size, 0);
    }

    private static void face(Canvas c, float mx, float my, float size) {
        c.image(CREEPER_TEX, mx - size / 2, my - size / 2, size, size, 0);
    }

    private void drawMode(Canvas c, boolean flagging) {
        c.fillRoundRect(MODE_LEFT, MODE_TOP, MODE_W, MODE_H, 16, Theme.SURFACE);
        float half = MODE_W / 2 - 6;
        c.fillRoundRect(flagging ? 180 + 2 : MODE_LEFT + 4, MODE_TOP + 4, half, MODE_H - 8, 12,
                flagging ? FLAG_MODE : Theme.ACCENT);

        int digText = flagging ? Theme.TEXT_DIM : Theme.TEXT, flagText = flagging ? Theme.TEXT : Theme.TEXT_DIM;
        float digW = c.textWidth("Dig", 17, FontWeight.SEMIBOLD), flagW = c.textWidth("Flag", 17, FontWeight.SEMIBOLD);
        float digLeft = DIG_X - (16 + 8 + digW) / 2;
        c.fillRoundRect(digLeft, MODE_Y - 8, 16, 16, 4, flagging ? COVER_LIP : Theme.TEXT);
        c.fillRoundRect(digLeft + 4, MODE_Y - 4, 8, 8, 2, flagging ? Theme.SURFACE : Theme.ACCENT);
        c.text("Dig", digLeft + 24, MODE_Y - 8.5f, 17, FontWeight.SEMIBOLD, digText, Align.LEFT);
        float flagLeft = FLAG_X - (16 + 8 + flagW) / 2;
        flag(c, flagLeft + 8, MODE_Y, 0.8f, flagging ? Theme.TEXT : FLAG_RED);
        c.text("Flag", flagLeft + 24, MODE_Y - 8.5f, 17, FontWeight.SEMIBOLD, flagText, Align.LEFT);
    }

    private static void drawResult(Canvas c, SweepGame game) {
        boolean won = game.status() == Status.WON;
        int bonus = game.score() - game.opened() * SweepGame.CELL_POINTS;
        String line = won ? "Cleared in " + game.endedSeconds() + " s   +" + bonus : "That one was a creeper";
        c.text(line, 180, MODE_Y - 9, 18, FontWeight.SEMIBOLD, won ? Theme.OK : FLAG_RED, Align.CENTER);
    }

    private static float cellX(int col) { return BOARD_X + col * CELL; }

    private static float cellY(int row) { return BOARD_Y + row * CELL; }
}
