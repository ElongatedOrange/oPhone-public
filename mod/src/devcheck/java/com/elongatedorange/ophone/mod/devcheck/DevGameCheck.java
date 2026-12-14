package com.elongatedorange.ophone.mod.devcheck;

import com.elongatedorange.ophone.core.data.PhotoIndex;
import com.elongatedorange.ophone.core.data.DashStore;
import com.elongatedorange.ophone.core.data.ScoreStore;
import com.elongatedorange.ophone.core.data.Settings;
import com.elongatedorange.ophone.core.games.BoardScreen;
import com.elongatedorange.ophone.core.games.GameInfo;
import com.elongatedorange.ophone.core.games.GameShell;
import com.elongatedorange.ophone.core.games.SoloGame;
import com.elongatedorange.ophone.core.games.SoloGames;
import com.elongatedorange.ophone.core.input.GameInput;
import com.elongatedorange.ophone.core.maps.MapsStore;
import com.elongatedorange.ophone.core.maps.WorldPos;
import com.elongatedorange.ophone.core.music.MusicPlayer;
import com.elongatedorange.ophone.core.online.Boards;
import com.elongatedorange.ophone.core.online.Online;
import com.elongatedorange.ophone.core.online.OnlineClient;
import com.elongatedorange.ophone.core.online.OnlineGate;
import com.elongatedorange.ophone.core.online.SessionProver;
import com.elongatedorange.ophone.core.online.Transport;
import com.elongatedorange.ophone.core.os.App;
import com.elongatedorange.ophone.core.os.NotificationCenter;
import com.elongatedorange.ophone.core.os.PhoneContext;
import com.elongatedorange.ophone.core.os.PhoneOS;
import com.elongatedorange.ophone.core.ui.Align;
import com.elongatedorange.ophone.core.ui.Canvas;
import com.elongatedorange.ophone.core.ui.FontWeight;
import com.elongatedorange.ophone.core.ui.ImageRef;
import com.elongatedorange.ophone.core.ui.Theme;
import com.elongatedorange.ophone.mod.OPhoneClient;
import com.elongatedorange.ophone.protocol.C2S;
import com.elongatedorange.ophone.protocol.Codec;
import com.elongatedorange.ophone.protocol.Game;
import com.elongatedorange.ophone.protocol.ProtocolException;
import com.elongatedorange.ophone.protocol.S2C;
import java.io.IOException;
import java.net.URI;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import java.util.Random;
import java.util.UUID;
import java.util.function.Consumer;
import java.util.function.Supplier;
import java.util.function.UnaryOperator;
import java.util.stream.Stream;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.AccessibilityOnboardingScreen;
import net.minecraft.client.gui.screens.TitleScreen;

final class DevGameCheck {
    private static final String SAMPLE = "sample";
    private static final float NEUTRAL_X = 180, NEUTRAL_Y = 400;
    private static final int START = 60, PLAY_TICKS = 100, MAX_RUN_TICKS = 6000, TICKS_PER_STEP = 200;

    private record Subject(String name, GameShell<?> shell) {}

    private final Path out;
    private final String which;
    private final List<Subject> subjects = new ArrayList<>();
    private boolean worldRequested;
    private int ticks;
    private int failures;
    private boolean finished;
    private CheckContext ctx;
    private Path scoreDir;
    private BoardServer server;

    private int subject = -1;
    private int phase;
    private int runTicks;
    private PhoneOS os;

    private DevGameCheck(Path out, String which) {
        this.out = out;
        this.which = which;
    }

    static void registerIfRequested(Path out) {
        String which = System.getProperty("ophone.devGameCheck");
        if (which == null) return;
        DevGameCheck check = new DevGameCheck(out, which.strip());
        ClientTickEvents.END_CLIENT_TICK.register(check::tick);
        log("enabled for '{}'", check.which);
    }

    private void tick(Minecraft mc) {
        if (finished) return;
        try {
            step(mc);
        } catch (RuntimeException e) {
            OPhoneClient.LOGGER.error("oPhone dev game check failed", e);
            finish(mc);
        }
    }

    private void step(Minecraft mc) {
        if (mc.level == null || mc.player == null) {
            if (!worldRequested && (mc.gui.screen() instanceof TitleScreen
                    || mc.gui.screen() instanceof AccessibilityOnboardingScreen)) {
                worldRequested = true;
                DevCameraCheck.openWorld(mc);
            }
            return;
        }
        if (mc.gui.screen() != null) return;
        ticks++;
        if (ticks < START) return;
        if (ticks == START) {
            begin();
            if (subjects.isEmpty()) {
                finish(mc);
                return;
            }
            OPhoneClient.session().toggleRaised();
            next();
            return;
        }
        Subject s = subjects.get(subject);
        GameShell<?> shell = s.shell();
        switch (phase) {
            case 0 -> {
                expect(s, GameShell.State.MENU, "after opening");
                dump(s, "menu");
                os.tap(GameShell.START_X, GameShell.START_Y);
                expect(s, GameShell.State.PLAYING, "after a tap on Start");
                phase = 1;
            }
            case 1 -> {
                while (runTicks < PLAY_TICKS && shell.state() == GameShell.State.PLAYING) drive(shell);
                if (runTicks < PLAY_TICKS) fail("{}: its script ended the game after only {} ticks", s.name(), runTicks);
                dump(s, "play");
                log("{}: play picture after {} ticks, key capture {}", s.name(), runTicks, os.keyCapture());
                phase = 2;
            }
            case 2 -> {
                os.pauseForeground();
                os.resumeForeground();
                if (runTicks >= PLAY_TICKS) expect(s, GameShell.State.PAUSED, "after the phone went away and came back");
                dump(s, "pause");
                log("{}: key capture while paused {}", s.name(), os.keyCapture());
                os.tap(NEUTRAL_X, NEUTRAL_Y);
                phase = 3;
            }
            case 3 -> {
                for (int i = 0; i < TICKS_PER_STEP && runTicks < MAX_RUN_TICKS
                        && shell.state() == GameShell.State.PLAYING; i++) {
                    drive(shell);
                }
                if (shell.state() == GameShell.State.PLAYING && runTicks < MAX_RUN_TICKS) return;
                if (shell.state() != GameShell.State.OVER) {
                    fail("{}: the game did not end within {} ticks (state {})", s.name(), runTicks, shell.state());
                }
                for (int i = 0; i < GameShell.OVER_GUARD_TICKS; i++) os.tick(true);
                dump(s, "over");
                settle();
                os.tap(GameShell.BOARD_X, GameShell.BOARD_Y);
                settle();
                expect(s, GameShell.State.BOARD, "after a tap on Leaderboard");
                dump(s, "board");
                log("{}: over after {} ticks; after a tap on Leaderboard: state {}, foreground '{}'", s.name(), runTicks,
                        shell.state(), os.foregroundAppId());
                if (!os.foregroundAppId().equals(shell.id())) fail("{}: the Leaderboard tap closed the game", s.name());
                if (which.equals(SAMPLE)) boardStates(s);
                os.back();
                expect(s, GameShell.State.OVER, "after back on the leaderboard");
                os.back();
                if (os.foregroundAppId().equals(shell.id())) fail("{}: back on the game-over card did not leave", s.name());
                if (subject + 1 < subjects.size()) {
                    next();
                } else {
                    finish(mc);
                }
            }
            default -> { }
        }
    }

    private void boardStates(Subject s) {
        os.tap(BoardScreen.GLOBAL_X, BoardScreen.TAB_Y);
        settle();
        dump(s, "board-ask");
        os.tap(BoardScreen.ASK_YES_X, BoardScreen.ASK_YES_Y);
        settle();
        if (ctx.online.boards().listed() != Boards.GlobalBoards.LISTED) fail("the answer was not kept");
        dump(s, "board-global");
        os.tap(BoardScreen.MENU_X, BoardScreen.LIST_Y + BoardScreen.ROW_H / 2);
        dump(s, "board-menu");
        os.tap(BoardScreen.MENU_X - 40, BoardScreen.LIST_Y + BoardScreen.ROW_H + 23);
        dump(s, "board-report");
        os.back();
        server.drop();
        settle();
        dump(s, "board-offline");
        ctx.settings = ctx.settings.withOnlineConsent(false);
        settle();
        dump(s, "board-gate");
        log("{}: leaderboard states written; the stand-in server got {}", s.name(), server.seen);
    }

    private void settle() {
        for (int i = 0; i < 4; i++) {
            os.tick(true);
            ctx.online.tick();
            server.pump();
        }
    }

    private void drive(GameShell<?> shell) {
        shell.devDrive(runTicks);
        os.tick(true);
        runTicks++;
    }

    private void begin() {
        if (which.equals(SAMPLE)) {
            subjects.add(new Subject(SAMPLE, new SampleApp()));
        } else {
            for (App app : SoloGames.all()) {
                if (app instanceof GameShell<?> shell && (which.equals("all") || which.equals(app.id()))) {
                    subjects.add(new Subject(app.id(), shell));
                }
            }
        }
        if (subjects.isEmpty()) {
            fail("no game on the shell matches '{}' (the games on it: {})", which, SoloGames.all().stream()
                    .filter(a -> a instanceof GameShell<?>).map(App::id).toList());
            return;
        }
        try {
            scoreDir = Files.createTempDirectory("ophone-game-check");
        } catch (IOException e) {
            throw new IllegalStateException("no directory for the throwaway scores", e);
        }
        ctx = new CheckContext(OPhoneClient.context(), new ScoreStore(scoreDir));
        server = new BoardServer(ctx.playerName());
        Supplier<OnlineGate> gate = () -> OnlineGate.evaluate(true, true, true, false, ctx.settings.onlineConsent());
        SessionProver prover = new SessionProver() {
            @Override public String username() { return ctx.playerName(); }

            @Override public void prove(String serverId, Consumer<Boolean> done) { done.accept(true); }
        };
        OnlineClient client = new OnlineClient(server, prover, URI.create("ws://localhost:1/ws"), "0.5.0",
                Runnable::run, gate);
        ctx.online = new Online(client, gate, scoreDir.resolve("accounts"), ctx.photos(), ctx.notifications(),
                ctx::updateSettings, System::currentTimeMillis, ctx::background, ctx::settings, () -> null,
                ctx.scores(), ctx::playerName);
        ctx.online.tick();
        server.login();
    }

    private void next() {
        subject++;
        phase = 0;
        runTicks = 0;
        Subject s = subjects.get(subject);
        os = new PhoneOS(ctx, List.of(s.shell()));
        os.setFailureReporter((what, e) -> {
            failures++;
            OPhoneClient.LOGGER.error("oPhone dev game check: FAIL " + s.name() + " threw in " + what, e);
        });
        os.tap(NEUTRAL_X, NEUTRAL_Y);
        os.openApp(s.shell().id());
    }

    private void finish(Minecraft mc) {
        finished = true;
        if (scoreDir != null) {
            try (Stream<Path> tree = Files.walk(scoreDir)) {
                for (Path p : tree.sorted(Comparator.reverseOrder()).toList()) Files.deleteIfExists(p);
            } catch (IOException ignored) {
            }
        }
        if (failures == 0) {
            log("done: PASS, {} game(s)", subjects.size());
        } else {
            OPhoneClient.LOGGER.error("oPhone dev game check: done: FAIL, {} problem(s) above", failures);
        }
        mc.stop();
    }

    private void expect(Subject s, GameShell.State state, String when) {
        if (s.shell().state() != state) fail("{}: state {} {}, not {}", s.name(), s.shell().state(), when, state);
    }

    private void dump(Subject s, String state) {
        OPhoneClient.screenTarget().debugDraw(os, out.resolve("game-" + s.name() + "-" + state + ".png"));
    }

    private void fail(String message, Object... args) {
        failures++;
        OPhoneClient.LOGGER.error("oPhone dev game check: FAIL " + message, args);
    }

    private static void log(String message, Object... args) {
        OPhoneClient.LOGGER.info("oPhone dev game check: " + message, args);
    }

    private static final class CheckContext implements PhoneContext {
        private final PhoneContext real;
        private final ScoreStore store;
        private final DashStore dashStore = DashStore.inMemory();
        Settings settings;
        Online online;

        CheckContext(PhoneContext real, ScoreStore store) {
            this.real = real;
            this.store = store;
            this.settings = real.settings().withOnlineConsent(true);
        }

        @Override public Settings settings() { return settings; }

        @Override
        public boolean updateSettings(UnaryOperator<Settings> change) {
            settings = change.apply(settings);
            return true;
        }

        @Override public NotificationCenter notifications() { return real.notifications(); }

        @Override public PhotoIndex photos() { return real.photos(); }

        @Override public ScoreStore scores() { return store; }

        @Override public DashStore dashStore() { return dashStore; }

        @Override public void play(String soundId) { }

        @Override public long worldTime() { return real.worldTime(); }

        @Override public boolean raining() { return real.raining(); }

        @Override public boolean thundering() { return real.thundering(); }

        @Override public int moonPhase() { return real.moonPhase(); }

        @Override
        public void capture(ImageRef.Feed feed, Consumer<Optional<byte[]>> result) {
            real.capture(feed, result);
        }

        @Override
        public <T> void background(Supplier<T> work, Consumer<Optional<T>> then) {
            real.background(work, then);
        }

        @Override public void openApp(String appId) { }

        @Override public String playerName() { return real.playerName(); }

        @Override public Optional<WorldPos> position() { return real.position(); }

        @Override public MapsStore maps() { return real.maps(); }

        @Override public MusicPlayer music() { return real.music(); }

        @Override public Online online() { return online; }
    }

    private static final class BoardServer implements Transport {
        private static final UUID ME = UUID.fromString("00000000-0000-0000-0000-00000000000a");
        private static final String[] NAMES = {"Alice", "Bob", "Cat", "Dana", "Eli", "Fern", "Gus", "Hana"};

        private final String name;
        private final List<S2C> answers = new ArrayList<>();
        final List<String> seen = new ArrayList<>();
        private Listener listener;
        private int best;
        private boolean listed;

        BoardServer(String name) {
            this.name = name;
        }

        @Override public void connect(URI uri, Listener l) { listener = l; }

        @Override public void close() { }

        void login() {
            listener.onOpen();
            listener.onText(Codec.encode(new S2C.Welcome(ME, name, "token")));
        }

        void drop() {
            answers.clear();
            listener.onClosed();
        }

        void pump() {
            List<S2C> due = List.copyOf(answers);
            answers.clear();
            for (S2C m : due) listener.onText(Codec.encode(m));
        }

        @Override
        public void send(String text) {
            C2S m;
            try {
                m = Codec.decodeC2S(text);
            } catch (ProtocolException e) {
                return;
            }
            seen.add(m.getClass().getSimpleName());
            switch (m) {
                case C2S.ScoreSubmit s -> {
                    best = Math.max(best, s.score());
                    answers.add(new S2C.Ok(s.id()));
                }
                case C2S.BoardVisibility v -> {
                    listed = v.global();
                    answers.add(new S2C.Ok(v.id()));
                }
                case C2S.ReportScore r -> answers.add(new S2C.Ok(r.id()));
                case C2S.ScoresGet g -> answers.add(g.board() == S2C.Board.GLOBAL ? global(g) : contacts(g));
                default -> { }
            }
        }

        private static UUID player(int i) {
            return new UUID(0x5a, i);
        }

        private S2C.Scores contacts(C2S.ScoresGet g) {
            List<S2C.ScoreRow> rows = new ArrayList<>();
            rows.add(new S2C.ScoreRow(1, player(0), NAMES[0], best + 410));
            int rank = 0;
            if (best > 0) {
                rank = 2;
                rows.add(new S2C.ScoreRow(2, ME, name, best));
            }
            rows.add(new S2C.ScoreRow(rows.size() + 1, player(1), NAMES[1], Math.max(10, best - 20)));
            rows.add(new S2C.ScoreRow(rows.size() + 1, player(2), NAMES[2], 10));
            return new S2C.Scores(g.id(), g.game(), g.board(), rows, rank, best, listed);
        }

        private S2C.Scores global(C2S.ScoresGet g) {
            List<S2C.ScoreRow> rows = new ArrayList<>();
            for (int i = 0; i < 50; i++) {
                String who = NAMES[i % NAMES.length] + (i < NAMES.length ? "" : Integer.toString(i * 7 % 90 + 10));
                rows.add(new S2C.ScoreRow(i + 1, player(i), who, 98_400 - i * 1_730));
            }
            return new S2C.Scores(g.id(), g.game(), g.board(), rows, best > 0 ? 212 : 0, best, listed);
        }
    }

    private static final class SampleGame implements SoloGame {
        static final float LEFT = 45, RIGHT = 315, TRAY_HALF = 40, TRAY_Y = 640, TOP = 110;
        private static final float TRAY_SPEED = 9, MISSES = 3;

        private final Random random;
        float tray = 180, blockX, blockY;
        int direction, caught, missed;

        SampleGame(long seed) {
            random = new Random(seed);
            drop();
        }

        private void drop() {
            blockX = LEFT + random.nextFloat() * (RIGHT - LEFT);
            blockY = TOP;
        }

        @Override
        public void tick() {
            tray = Math.clamp(tray + direction * TRAY_SPEED, LEFT, RIGHT);
            blockY += 9 + caught * 0.5f;
            if (blockY < TRAY_Y) return;
            if (Math.abs(blockX - tray) <= TRAY_HALF) caught++; else missed++;
            drop();
        }

        @Override public boolean over() { return missed >= MISSES; }

        @Override public int score() { return caught * 10; }
    }

    private static final class SampleApp extends GameShell<SampleGame> {
        private static final int[] BLOCKS = {0xFF4FD1C5, 0xFFF6C453, 0xFFE8795B, 0xFF9B8CFF};

        SampleApp() {
            super(new GameInfo(Game.FORGE, "Sample Game", List.of(
                    "Catch the falling blocks on the tray.", "Three misses end the run.", "",
                    "Keys: move left and right", "Tap: the side to move towards")), SampleGame::new);
        }

        @Override
        protected void drawGame(Canvas c, SampleGame game, float partialTick, boolean playing) {
            c.gradient(0, 0, Theme.SCREEN_W, Theme.SCREEN_H, 0xFF16213E, 0xFF0B1020);
            c.text("Score", 20, 54, 14, FontWeight.REGULAR, Theme.TEXT_DIM, Align.LEFT);
            c.text(Integer.toString(game.score()), 20, 72, 34, FontWeight.SEMIBOLD, Theme.TEXT, Align.LEFT);
            for (int i = 0; i < 3; i++) {
                c.fillRoundRect(Theme.SCREEN_W - 32 - i * 20, 60, 12, 12, 6, i < 3 - game.missed ? Theme.OK : 0xFF3A3A3C);
            }
            c.fillRoundRect(20, SampleGame.TRAY_Y + 34, Theme.SCREEN_W - 40, 4, 2, 0xFF2C2C2E);
            c.fillRoundRect(game.blockX - 17, game.blockY - 34, 34, 34, 8, BLOCKS[game.caught % BLOCKS.length]);
            c.fillRoundRect(game.tray - SampleGame.TRAY_HALF, SampleGame.TRAY_Y, 2 * SampleGame.TRAY_HALF, 16, 8,
                    Theme.TEXT);
        }

        @Override
        protected void inputGame(SampleGame game, GameInput input, boolean down) {
            int way = input == GameInput.LEFT ? -1 : input == GameInput.RIGHT ? 1 : 0;
            if (way == 0) return;
            if (down) game.direction = way; else if (game.direction == way) game.direction = 0;
        }

        @Override
        protected void pointerGame(SampleGame game, float x, float y, boolean held) {
            if (held) game.direction = x < game.tray ? -1 : 1;
        }

        @Override
        public void devDrive(int tick) {
            SampleGame game = game();
            float off = tick < 140 ? game.blockX - game.tray : 0;
            GameInput want = off < -6 ? GameInput.LEFT : off > 6 ? GameInput.RIGHT : null;
            for (GameInput input : List.of(GameInput.LEFT, GameInput.RIGHT)) onGameInput(input, input == want);
        }
    }
}
