package com.elongatedorange.ophone.core.games.orematch;

import com.elongatedorange.ophone.core.games.GameInfo;
import com.elongatedorange.ophone.core.games.GameShell;
import com.elongatedorange.ophone.core.games.orematch.OreMatchGame.Cell;
import com.elongatedorange.ophone.core.games.orematch.OreMatchGame.Drop;
import com.elongatedorange.ophone.core.games.orematch.OreMatchGame.Step;
import com.elongatedorange.ophone.core.ui.Align;
import com.elongatedorange.ophone.core.ui.Canvas;
import com.elongatedorange.ophone.core.ui.FontWeight;
import com.elongatedorange.ophone.core.ui.ImageRef;
import com.elongatedorange.ophone.core.ui.Theme;
import com.elongatedorange.ophone.protocol.Game;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.function.Supplier;

public final class OreMatchApp extends GameShell<OreMatchGame> {
    public static final String ID = "orematch";

    private static final GameInfo INFO = new GameInfo(Game.OREMATCH, "Ore Match", List.of(
            "Swap two neighbouring ores to make", "a line of three or more.", "",
            "Chains score more. Thirty moves.", "",
            "Tap an ore, then the one beside it."));

    static final float BOARD_X = 12, BOARD_Y = 232, CELL = 48, TILE = 44;
    private static final float TILE_INSET = (CELL - TILE) / 2, TILE_RADIUS = 8;
    private static final int SELECTION = 0xFF0A84FF;

    private enum Kind { SWAP, CLEAR, FALL, RESHUFFLE }

    private record Phase(Kind kind, int ticks, Step step) {}

    private Ore[][] shown;
    private int shownScore;
    private int selCol = -1, selRow = -1;

    private final List<Phase> phases = new ArrayList<>();
    private int phaseIndex;
    private int phaseTick;
    private int swapC1, swapR1, swapC2, swapR2;

    public OreMatchApp() {
        super(INFO, OreMatchGame::new);
    }

    OreMatchApp(Supplier<OreMatchGame> newGame) {
        super(INFO, seed -> newGame.get(), () -> 0L);
    }

    OreMatchGame current() { return game(); }

    @Override protected boolean wantsKeys() { return false; }

    @Override protected String overTitle(OreMatchGame game) { return "Out of Moves"; }

    @Override
    protected void onNewGame(OreMatchGame game) {
        shown = snapshot(game);
        shownScore = game.score();
        selCol = selRow = -1;
        phases.clear();
        phaseIndex = 0;
        phaseTick = 0;
    }

    private static Ore[][] snapshot(OreMatchGame game) {
        Ore[][] s = new Ore[OreMatchGame.COLUMNS][OreMatchGame.ROWS];
        for (int c = 0; c < OreMatchGame.COLUMNS; c++) {
            for (int r = 0; r < OreMatchGame.ROWS; r++) {
                s[c][r] = game.at(c, r);
            }
        }
        return s;
    }

    private boolean animating() {
        return phaseIndex < phases.size();
    }

    @Override
    protected void afterTick(OreMatchGame game) {
        if (!animating()) return;
        phaseTick++;
        if (phaseTick >= phases.get(phaseIndex).ticks()) {
            endPhase(phases.get(phaseIndex));
            phaseIndex++;
            phaseTick = 0;
            if (animating()) beginPhase(game, phases.get(phaseIndex));
        }
        if (!animating() || !game.settling()) showFinal(game);
    }

    private void showFinal(OreMatchGame game) {
        phases.clear();
        phaseIndex = 0;
        phaseTick = 0;
        shown = snapshot(game);
        shownScore = game.score();
    }

    private void beginPhase(OreMatchGame game, Phase p) {
        switch (p.kind()) {
            case FALL -> {
                for (Drop d : ((Step.Fall) p.step()).drops()) {
                    if (d.fromRow() >= 0) shown[d.col()][d.fromRow()] = null;
                }
            }
            case CLEAR -> {
                for (Cell cell : ((Step.Clear) p.step()).cells()) shown[cell.col()][cell.row()] = null;
            }
            case RESHUFFLE -> shown = snapshot(game);
            default -> { }
        }
    }

    private void endPhase(Phase p) {
        switch (p.kind()) {
            case SWAP -> {
                Ore t = shown[swapC1][swapR1];
                shown[swapC1][swapR1] = shown[swapC2][swapR2];
                shown[swapC2][swapR2] = t;
            }
            case CLEAR -> shownScore += ((Step.Clear) p.step()).points();
            case FALL -> {
                for (Drop d : ((Step.Fall) p.step()).drops()) shown[d.col()][d.toRow()] = d.ore();
            }
            case RESHUFFLE -> { }
        }
    }

    private void startAnimation(OreMatchGame game) {
        phases.clear();
        phases.add(new Phase(Kind.SWAP, OreMatchGame.SWAP_TICKS, null));
        for (Step s : game.lastSteps()) {
            Kind kind = switch (s) {
                case Step.Clear c -> Kind.CLEAR;
                case Step.Fall f -> Kind.FALL;
                case Step.Reshuffle r -> Kind.RESHUFFLE;
            };
            phases.add(new Phase(kind, OreMatchGame.ticks(s), s));
        }
        phaseIndex = 0;
        phaseTick = 0;
    }

    @Override
    protected void tapGame(OreMatchGame game, float x, float y) {
        if (animating() || game.settling()) return;
        int c = (int) Math.floor((x - BOARD_X) / CELL), r = (int) Math.floor((y - BOARD_Y) / CELL);
        if (x < BOARD_X || y < BOARD_Y || c >= OreMatchGame.COLUMNS || r >= OreMatchGame.ROWS) return;
        if (selCol < 0 || Math.abs(selCol - c) + Math.abs(selRow - r) > 1) {
            selCol = c;
            selRow = r;
            return;
        }
        if (selCol != c || selRow != r) trySwap(game, selCol, selRow, c, r);
        selCol = selRow = -1;
    }

    private void trySwap(OreMatchGame game, int c1, int r1, int c2, int r2) {
        shown = snapshot(game);
        if (!game.swap(c1, r1, c2, r2)) return;
        swapC1 = c1;
        swapR1 = r1;
        swapC2 = c2;
        swapR2 = r2;
        startAnimation(game);
    }

    @Override
    public void devDrive(int tick) {
        OreMatchGame game = game();
        int[] move = animating() || game.settling() ? null : game.legalMove();
        if (move == null) return;
        onTap(cellX(move[0]) + CELL / 2, cellY(move[1]) + CELL / 2);
        onTap(cellX(move[2]) + CELL / 2, cellY(move[3]) + CELL / 2);
    }

    @Override
    protected void drawGame(Canvas c, OreMatchGame game, float partialTick, boolean playing) {
        c.fillRect(0, 0, Theme.SCREEN_W, Theme.SCREEN_H, Theme.BG);
        c.text("Score", 20, 54, 14, FontWeight.REGULAR, Theme.TEXT_DIM, Align.LEFT);
        c.text(Integer.toString(shownScore), 20, 72, 34, FontWeight.SEMIBOLD, Theme.TEXT, Align.LEFT);
        c.text("Moves", 340, 54, 14, FontWeight.REGULAR, Theme.TEXT_DIM, Align.RIGHT);
        c.text(Integer.toString(game.movesLeft()), 340, 72, 34, FontWeight.SEMIBOLD, Theme.TEXT, Align.RIGHT);
        drawBoard(c, playing ? partialTick : 0f);
    }

    private void drawBoard(Canvas c, float partialTick) {
        c.fillRoundRect(BOARD_X - 4, BOARD_Y - 4, CELL * OreMatchGame.COLUMNS + 8, CELL * OreMatchGame.ROWS + 8, 14,
                Theme.SURFACE);
        if (selCol >= 0) {
            c.fillRoundRect(cellX(selCol), cellY(selRow), CELL, CELL, 10, SELECTION);
        }
        Phase phase = animating() ? phases.get(phaseIndex) : null;
        float p = phase == null ? 0 : Math.min(1f, (phaseTick + partialTick) / phase.ticks());
        for (int col = 0; col < OreMatchGame.COLUMNS; col++) {
            for (int row = 0; row < OreMatchGame.ROWS; row++) {
                Ore ore = shown[col][row];
                if (ore == null) continue;
                float x = cellX(col), y = cellY(row);
                if (phase != null && phase.kind() == Kind.SWAP) {
                    if (col == swapC1 && row == swapR1) {
                        x += (swapC2 - swapC1) * CELL * p;
                        y += (swapR2 - swapR1) * CELL * p;
                    } else if (col == swapC2 && row == swapR2) {
                        x += (swapC1 - swapC2) * CELL * p;
                        y += (swapR1 - swapR2) * CELL * p;
                    }
                }
                tile(c, ore, x, y, 1f);
            }
        }
        if (phase == null) return;
        switch (phase.kind()) {
            case CLEAR -> {
                for (Cell cell : ((Step.Clear) phase.step()).cells()) {
                    tile(c, cell.ore(), cellX(cell.col()), cellY(cell.row()), 1f - p);
                }
            }
            case FALL -> {
                for (Drop d : ((Step.Fall) phase.step()).drops()) {
                    float row = d.fromRow() + (d.toRow() - d.fromRow()) * p;
                    drawClipped(c, d.ore(), cellX(d.col()), BOARD_Y + row * CELL + TILE_INSET);
                }
            }
            case RESHUFFLE -> c.text("No moves left - reshuffling", BOARD_X + CELL * OreMatchGame.COLUMNS / 2f,
                    BOARD_Y + CELL * OreMatchGame.ROWS + 14, 15, FontWeight.SEMIBOLD, Theme.TEXT_DIM, Align.CENTER);
            default -> { }
        }
    }

    private void drawClipped(Canvas c, Ore ore, float x, float y) {
        c.pushClip(BOARD_X, BOARD_Y, CELL * OreMatchGame.COLUMNS, CELL * OreMatchGame.ROWS);
        tile(c, ore, x, y, TILE, TILE_RADIUS);
        c.popClip();
    }

    private void tile(Canvas c, Ore ore, float cellX, float cellY, float scale) {
        float size = TILE * scale;
        float off = (CELL - size) / 2;
        tile(c, ore, cellX + off, cellY + off, size, TILE_RADIUS * scale);
    }

    static final int TILE_BG = 0xFF26262C;

    private static void tile(Canvas c, Ore ore, float x, float y, float size, float radius) {
        c.fillRoundRect(x, y, size, size, radius, TILE_BG);
        float inset = size * 0.1f;
        c.image(texture(ore), x + inset, y + inset, size - 2 * inset, size - 2 * inset, 0);
    }

    static ImageRef texture(Ore ore) {
        return ImageRef.Vanilla.item(switch (ore) {
            case COAL -> "coal";
            case IRON -> "raw_iron";
            case COPPER -> "raw_copper";
            case GOLD -> "raw_gold";
            case REDSTONE -> "redstone";
            case DIAMOND -> "diamond";
        });
    }

    private static float cellX(int col) { return BOARD_X + col * CELL; }

    private static float cellY(int row) { return BOARD_Y + row * CELL; }
}
