package com.elongatedorange.ophone.core.games;

import com.elongatedorange.ophone.core.input.GameInput;
import com.elongatedorange.ophone.core.input.KeyCapture;
import com.elongatedorange.ophone.core.input.PhoneKey;
import com.elongatedorange.ophone.core.os.App;
import com.elongatedorange.ophone.core.os.PhoneContext;
import com.elongatedorange.ophone.core.ui.Align;
import com.elongatedorange.ophone.core.ui.Canvas;
import com.elongatedorange.ophone.core.ui.FontWeight;
import com.elongatedorange.ophone.core.ui.ImageRef;
import com.elongatedorange.ophone.core.ui.Theme;
import com.elongatedorange.ophone.core.ui.Widget;
import com.elongatedorange.ophone.core.ui.widgets.Button;
import com.elongatedorange.ophone.protocol.AppCategory;
import java.util.EnumSet;
import java.util.List;
import java.util.Objects;
import java.util.Random;
import java.util.Set;
import java.util.function.LongFunction;
import java.util.function.LongSupplier;

public abstract class GameShell<G extends SoloGame> implements App {
    public enum State { MENU, PLAYING, PAUSED, OVER, BOARD, EXTRA }

    public static final float START_X = 180, START_Y = 498;
    public static final float BOARD_X = 180, BOARD_Y = 556;
    public static final float EXTRA_X = 180, EXTRA_Y = 614;
    public static final int OVER_GUARD_TICKS = 10;

    private static final float CARD_X = 12, CARD_W = 336, CARD_R = 28, CARD_MID = CARD_X + CARD_W / 2;
    private static final int CARD_BG = 0xF21C1C1E, SCRIM = 0xB3000000, RAISED = 0xFF2C2C2E;
    private static final float BUTTON_W = 288, BUTTON_H = 48, BUTTON_X = START_X - BUTTON_W / 2;
    private static final float CARD_BOTTOM = BOARD_Y + BUTTON_H / 2 + 24;
    private static final float EXTRA_CARD_BOTTOM = EXTRA_Y + BUTTON_H / 2 + 24;
    private static final float BUTTONS_TOP = START_Y - BUTTON_H / 2;
    private static final float TEXT_W = CARD_W - 48;

    private static final float ICON = 60, ICON_R = 12;
    private static final float MENU_ICON_DY = 24, MENU_TITLE_DY = 96, MENU_BEST_DY = 132, MENU_HELP_DY = 166;
    private static final float HELP_SIZE = 14, HELP_LINE = 20, HELP_GAP = 10, HELP_BOTTOM_GAP = 22;
    private static final float HELP_MAX_H = BUTTONS_TOP - HELP_BOTTOM_GAP - MENU_HELP_DY - (Theme.STATUS_BAR_H + 8);

    private static final float OVER_TOP = BUTTONS_TOP - 190;
    private static final float PAUSE_W = 220, PAUSE_H = 148, PAUSE_X = (Theme.SCREEN_W - PAUSE_W) / 2, PAUSE_Y = 316;

    private final GameInfo info;
    private final LongFunction<G> newGame;
    private final LongSupplier seeds;
    private final Button start = new Button("Start", this::start);
    private final Button playAgain = new Button("Play Again", this::start);
    private final QuietButton board = new QuietButton("Leaderboard", this::openBoard);
    private final Set<GameInput> held = EnumSet.noneOf(GameInput.class);
    private final BoardScreen boardScreen;
    private State boardFrom = State.MENU;
    private QuietButton extra;
    private GameScreen extraScreen;

    private PhoneContext ctx;
    private G game;
    private State state = State.MENU;
    private int best;
    private int playTicks;
    private int overTicks;
    private boolean recorded;
    private boolean newBest;
    private boolean pointerArmed;
    private boolean pointerHeld;
    private float pointerX, pointerY;

    protected GameShell(GameInfo info, LongFunction<G> newGame) {
        this(info, newGame, new Random()::nextLong);
    }

    protected GameShell(GameInfo info, LongFunction<G> newGame, LongSupplier seeds) {
        this.info = Objects.requireNonNull(info, "info");
        this.newGame = Objects.requireNonNull(newGame, "newGame");
        this.seeds = Objects.requireNonNull(seeds, "seeds");
        this.boardScreen = new BoardScreen(info, this::closeBoard);
        for (Widget b : List.of(start, playAgain)) place(b, BUTTONS_TOP);
        place(board, BOARD_Y - BUTTON_H / 2);
    }

    private static void place(Widget b, float y) {
        b.x = BUTTON_X;
        b.y = y;
        b.w = BUTTON_W;
        b.h = BUTTON_H;
    }

    protected abstract void drawGame(Canvas c, G game, float partialTick, boolean playing);

    protected void tapGame(G game, float x, float y) {}

    protected void inputGame(G game, GameInput input, boolean down) {}

    protected void pointerGame(G game, float x, float y, boolean held) {}

    protected boolean scrollGame(G game, float x, float y, float amount) { return false; }

    protected boolean keyGame(G game, PhoneKey key, boolean down) { return false; }

    protected void afterTick(G game) {}

    protected boolean holding(G game) { return false; }

    protected void onNewGame(G game) {}

    protected void onRunRecorded(G game) {}

    protected boolean wantsKeys() { return true; }

    @Override public Set<GameInput> gameInputs() { return GameInput.ALL; }

    protected String overTitle(G game) { return "Game Over"; }

    public void devDrive(int tick) {}

    protected void openBoard() {
        if (ctx == null || (state != State.MENU && state != State.OVER)) return;
        boardFrom = state;
        state = State.BOARD;
        boardScreen.open(ctx);
    }

    private void closeBoard() {
        if (state == State.BOARD) state = boardFrom;
    }

    protected String menuExtra() { return null; }

    protected GameScreen openMenuExtra() { return null; }

    protected final void closeMenuExtra() {
        if (state != State.EXTRA) return;
        state = State.MENU;
        extraScreen = null;
        replaceGame();
        recorded = true;
    }

    private void openExtra() {
        if (ctx == null || state != State.MENU) return;
        GameScreen screen = openMenuExtra();
        if (screen == null) return;
        extraScreen = screen;
        state = State.EXTRA;
    }

    private QuietButton extraButton() {
        String label = menuExtra();
        if (label == null) return null;
        if (extra == null || !extra.label.equals(label)) {
            extra = new QuietButton(label, this::openExtra);
            place(extra, EXTRA_Y - BUTTON_H / 2);
        }
        return extra;
    }

    public final State state() { return state; }

    protected final G game() { return game; }

    protected final int playTicks() { return playTicks; }

    protected final int best() { return best; }

    protected final PhoneContext context() { return ctx; }

    protected final void play(String soundId) {
        if (ctx == null) return;
        try {
            ctx.play(soundId);
        } catch (RuntimeException ignored) {
        }
    }

    @Override public final String id() { return info.id(); }

    @Override public final String title() { return info.title(); }

    @Override public final ImageRef icon() { return info.icon(); }

    @Override public final String folder() { return SoloGames.FOLDER; }

    @Override public final AppCategory category() { return AppCategory.GAME; }

    @Override
    public final KeyCapture keyCapture() {
        if (state == State.BOARD) return boardScreen.keyCapture();
        return state == State.PLAYING && wantsKeys() ? KeyCapture.GAME : KeyCapture.NONE;
    }

    @Override
    public final void onOpen(PhoneContext ctx) {
        this.ctx = ctx;
        state = State.MENU;
        extraScreen = null;
        best = readBest();
        replaceGame();
        recorded = true;
    }

    private void start() {
        replaceGame();
        recorded = false;
        state = State.PLAYING;
    }

    private void replaceGame() {
        game = newGame.apply(seeds.getAsLong());
        held.clear();
        pointerArmed = false;
        pointerHeld = false;
        playTicks = 0;
        overTicks = 0;
        newBest = false;
        onNewGame(game);
    }

    @Override
    public final void onPause() {
        if (state == State.BOARD) boardScreen.onPause();
        if (state != State.PLAYING) return;
        state = State.PAUSED;
        letGo();
    }

    private void letGo() {
        List<GameInput> down = List.copyOf(held);
        held.clear();
        guarded(() -> {
            for (GameInput input : down) inputGame(game, input, false);
        });
        if (pointerHeld) {
            pointerHeld = false;
            guarded(() -> pointerGame(game, pointerX, pointerY, false));
        }
    }

    private void guarded(Runnable gameCode) {
        try {
            gameCode.run();
        } catch (RuntimeException | LinkageError e) {
            recorded = true;
            throw e;
        }
    }

    @Override public final void onResume() {}

    @Override
    public final void onClose() {
        try {
            if (state == State.PLAYING || state == State.PAUSED) finishRun();
        } finally {
            state = State.MENU;
            extraScreen = null;
            held.clear();
            pointerHeld = false;
        }
    }

    @Override
    public final boolean onBack() {
        if (state == State.BOARD) {
            if (!boardScreen.onBack()) closeBoard();
            return true;
        }
        if (state == State.EXTRA) {
            if (!extraScreen.onBack()) closeMenuExtra();
            return true;
        }
        if (state != State.PLAYING) return false;
        onPause();
        return true;
    }

    @Override
    public final void tick() {
        if (state == State.BOARD) {
            boardScreen.tick();
            return;
        }
        if (state == State.EXTRA) {
            extraScreen.tick();
            return;
        }
        if (state == State.OVER) {
            if (overTicks < OVER_GUARD_TICKS) overTicks++;
            return;
        }
        if (state != State.PLAYING) return;
        guarded(() -> {
            if (holding(game)) {
                if (!game.over()) playTicks++;
                afterTick(game);
            } else if (!game.over()) {
                game.tick();
                playTicks++;
                afterTick(game);
            }
            if (game.over() && !holding(game)) {
                state = State.OVER;
                held.clear();
                pointerHeld = false;
                finishRun();
            }
        });
    }

    @Override
    public final boolean onGameInput(GameInput input, boolean down) {
        if (state != State.PLAYING || !gameInputs().contains(input)) return false;
        if (down ? held.add(input) : held.remove(input)) guarded(() -> inputGame(game, input, down));
        return true;
    }

    @Override
    public final void onPointer(float x, float y, boolean held) {
        if (state != State.PLAYING) return;
        if (!held) pointerArmed = true;
        pointerX = x;
        pointerY = y;
        pointerHeld = held && pointerArmed;
        guarded(() -> pointerGame(game, x, y, pointerHeld));
    }

    @Override
    public final boolean onTap(float x, float y) {
        switch (state) {
            case MENU -> {
                QuietButton more = extraButton();
                return start.onTap(x, y) || board.onTap(x, y) || (more != null && more.onTap(x, y));
            }
            case OVER -> { return overTicks >= OVER_GUARD_TICKS && (playAgain.onTap(x, y) || board.onTap(x, y)); }
            case PAUSED -> {
                state = State.PLAYING;
                pointerArmed = false;
                return true;
            }
            case PLAYING -> {
                guarded(() -> tapGame(game, x, y));
                return true;
            }
            case BOARD -> { return boardScreen.onTap(x, y); }
            case EXTRA -> { return extraScreen.onTap(x, y); }
            default -> { return false; }
        }
    }

    @Override
    public final boolean onScroll(float x, float y, float amount) {
        if (state == State.BOARD) return boardScreen.onScroll(x, y, amount);
        if (state != State.PLAYING) return false;
        boolean[] used = new boolean[1];
        guarded(() -> used[0] = scrollGame(game, x, y, amount));
        return used[0];
    }

    @Override
    public final boolean onKey(PhoneKey key, boolean down) {
        if (state == State.BOARD) return boardScreen.onKey(key, down);
        if (state != State.PLAYING) return false;
        boolean[] used = new boolean[1];
        guarded(() -> used[0] = keyGame(game, key, down));
        return used[0];
    }

    @Override
    public final boolean onChar(char c) {
        return state == State.BOARD && boardScreen.onChar(c);
    }

    private int readBest() {
        try {
            return ctx.scores().best(info.id());
        } catch (RuntimeException e) {
            return 0;
        }
    }

    private void finishRun() {
        if (recorded) return;
        recorded = true;
        int score = game.score();
        if (score > 0) recordScore(score);
        guarded(() -> onRunRecorded(game));
    }

    private void recordScore(int score) {
        String name;
        try {
            name = ctx.playerName();
        } catch (RuntimeException e) {
            name = null;
        }
        try {
            ctx.scores().record(info.game(), score, (playTicks + 19) / 20, name);
        } catch (RuntimeException ignored) {
        }
        newBest = score > best;
        best = Math.max(readBest(), Math.max(best, score));
    }

    @Override
    public final void draw(Canvas c, float partialTick) {
        if (game == null) {
            c.fillRect(0, 0, Theme.SCREEN_W, Theme.SCREEN_H, Theme.BG);
            return;
        }
        if (state == State.BOARD) {
            boardScreen.draw(c);
            return;
        }
        if (state == State.EXTRA) {
            extraScreen.draw(c, partialTick);
            return;
        }
        boolean playing = state == State.PLAYING;
        guarded(() -> drawGame(c, game, playing ? partialTick : 1f, playing));
        switch (state) {
            case MENU -> drawMenu(c);
            case PAUSED -> drawPaused(c);
            case OVER -> drawOver(c);
            default -> { }
        }
    }

    private static void card(Canvas c, float x, float top, float w, float h) {
        c.fillRect(0, 0, Theme.SCREEN_W, Theme.SCREEN_H, SCRIM);
        c.fillRoundRect(x, top, w, h, CARD_R, CARD_BG);
    }

    private void drawMenu(Canvas c) {
        List<String> help = info.help();
        int shown = 0;
        float helpH = 0;
        while (shown < help.size() && helpH + lineHeight(help.get(shown)) <= HELP_MAX_H) {
            helpH += lineHeight(help.get(shown++));
        }
        float top = BUTTONS_TOP - HELP_BOTTOM_GAP - helpH - MENU_HELP_DY;
        QuietButton more = extraButton();
        card(c, CARD_X, top, CARD_W, (more == null ? CARD_BOTTOM : EXTRA_CARD_BOTTOM) - top);
        c.image(info.icon(), CARD_MID - ICON / 2, top + MENU_ICON_DY, ICON, ICON, ICON_R);
        fit(c, info.title(), top + MENU_TITLE_DY, 28, FontWeight.SEMIBOLD, Theme.TEXT);
        fit(c, "Best " + best, top + MENU_BEST_DY, 16, FontWeight.REGULAR, Theme.TEXT_DIM);
        float y = top + MENU_HELP_DY;
        for (int i = 0; i < shown; i++) {
            String line = help.get(i);
            if (!line.isEmpty()) fit(c, line, y + (HELP_LINE - HELP_SIZE) / 2, HELP_SIZE, FontWeight.REGULAR, Theme.TEXT);
            y += lineHeight(line);
        }
        start.draw(c);
        board.draw(c);
        if (more != null) more.draw(c);
    }

    private static float lineHeight(String helpLine) {
        return helpLine.isEmpty() ? HELP_GAP : HELP_LINE;
    }

    private void drawPaused(Canvas c) {
        card(c, PAUSE_X, PAUSE_Y, PAUSE_W, PAUSE_H);
        float mid = Theme.SCREEN_W / 2f;
        c.fillRoundRect(mid - 12, PAUSE_Y + 26, 8, 26, 3, Theme.TEXT);
        c.fillRoundRect(mid + 4, PAUSE_Y + 26, 8, 26, 3, Theme.TEXT);
        c.text("Paused", mid, PAUSE_Y + 66, 26, FontWeight.SEMIBOLD, Theme.TEXT, Align.CENTER);
        c.text("Tap to continue", mid, PAUSE_Y + 104, 15, FontWeight.REGULAR, Theme.TEXT_DIM, Align.CENTER);
    }

    private void drawOver(Canvas c) {
        card(c, CARD_X, OVER_TOP, CARD_W, CARD_BOTTOM - OVER_TOP);
        fit(c, overTitle(game), OVER_TOP + 28, 26, FontWeight.SEMIBOLD, Theme.TEXT);
        if (newBest) {
            c.text("New best", CARD_MID, OVER_TOP + 72, 14, FontWeight.SEMIBOLD, Theme.OK, Align.CENTER);
        } else {
            c.text("Score", CARD_MID, OVER_TOP + 72, 14, FontWeight.REGULAR, Theme.TEXT_DIM, Align.CENTER);
        }
        fit(c, Integer.toString(game.score()), OVER_TOP + 90, 52, FontWeight.SEMIBOLD, Theme.TEXT);
        fit(c, "Best " + best, OVER_TOP + 148, 16, FontWeight.REGULAR, Theme.TEXT_DIM);
        playAgain.draw(c);
        board.draw(c);
    }

    private static void fit(Canvas c, String s, float y, float size, FontWeight weight, int argb) {
        float w = c.textWidth(s, size, weight);
        float drawn = w > TEXT_W ? size * TEXT_W / w : size;
        c.text(s, CARD_MID, y + (size - drawn) / 2, drawn, weight, argb, Align.CENTER);
    }

    private static final class QuietButton extends Widget {
        private static final float TEXT_SIZE = 17f;

        private final String label;
        private final Runnable onPress;

        QuietButton(String label, Runnable onPress) {
            this.label = label;
            this.onPress = onPress;
        }

        @Override
        public void draw(Canvas c) {
            c.fillRoundRect(x, y, w, h, 12f, RAISED);
            c.text(label, x + w / 2, y + (h - TEXT_SIZE) / 2, TEXT_SIZE, FontWeight.SEMIBOLD, Theme.ACCENT, Align.CENTER);
        }

        @Override
        public boolean onTap(float px, float py) {
            if (!contains(px, py)) return false;
            onPress.run();
            return true;
        }
    }
}
