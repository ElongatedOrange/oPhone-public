package com.elongatedorange.ophone.mod.devcheck;

import com.elongatedorange.ophone.core.apps.MessagesApp;
import com.elongatedorange.ophone.core.apps.duel.BoatsSetup;
import com.elongatedorange.ophone.core.data.Settings;
import com.elongatedorange.ophone.core.duel.DuelKinds;
import com.elongatedorange.ophone.core.duel.DuelView;
import com.elongatedorange.ophone.core.duel.boats.Boats;
import com.elongatedorange.ophone.core.duel.boats.BoatsState;
import com.elongatedorange.ophone.core.duel.boats.Fleet;
import com.elongatedorange.ophone.core.online.Online;
import com.elongatedorange.ophone.core.online.OnlineClient;
import com.elongatedorange.ophone.core.online.OnlineGate;
import com.elongatedorange.ophone.core.online.SessionProver;
import com.elongatedorange.ophone.core.online.Transport;
import com.elongatedorange.ophone.core.os.NotificationCenter;
import com.elongatedorange.ophone.core.os.PhoneContext;
import com.elongatedorange.ophone.core.os.PhoneOS;
import com.elongatedorange.ophone.core.ui.Canvas;
import com.elongatedorange.ophone.mod.OPhoneClient;
import com.elongatedorange.ophone.protocol.C2S;
import com.elongatedorange.ophone.protocol.Card;
import com.elongatedorange.ophone.protocol.Cards;
import com.elongatedorange.ophone.protocol.Codec;
import com.elongatedorange.ophone.protocol.ContactState;
import com.elongatedorange.ophone.protocol.DuelKind;
import com.elongatedorange.ophone.protocol.DuelOp;
import com.elongatedorange.ophone.protocol.ProtocolException;
import com.elongatedorange.ophone.protocol.S2C;
import java.io.IOException;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Proxy;
import java.net.URI;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.Consumer;
import java.util.function.Supplier;
import java.util.function.UnaryOperator;
import java.util.stream.Stream;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.AccessibilityOnboardingScreen;
import net.minecraft.client.gui.screens.TitleScreen;

final class DevBoatsCheck {
    private static final String LOG = "oPhone dev boats check: ";
    private static final int START = 40, STEP = 6;
    private static final UUID ME = UUID.fromString("00000000-0000-0000-0000-00000000000a");
    private static final UUID BOB = UUID.fromString("00000000-0000-0000-0000-0000000000b0");
    private static final DuelKind BOATS = DuelKind.BOATS;
    private static final String BOB_SECRET = Boats.secret("00112233445566778899aabbccddeeff",
            Fleet.parse("40v50v60v70v07h").orElseThrow());
    private static final long LAYOUT_SEED = 24;
    private static final Fleet START_FLEET = Fleet.random(new java.util.Random(LAYOUT_SEED));
    private static final float SETUP_X = 12, SETUP_W = 336, SETUP_BUTTONS_Y = 146 + 470 - 23;

    private final Path out;
    private final List<Runnable> steps = new ArrayList<>();
    private boolean worldRequested;
    private int ticks;
    private int failures;
    private ScriptedServer server;
    private Online online;
    private PhoneOS os;
    private MessagesApp messages;
    private int serverIds;
    private String game;
    private int seq = 1;

    private DevBoatsCheck(Path out) {
        this.out = out;
    }

    static void registerIfRequested(Path out) {
        if (System.getProperty("ophone.devBoatsCheck") == null) return;
        DevBoatsCheck check = new DevBoatsCheck(out);
        ClientTickEvents.END_CLIENT_TICK.register(check::tick);
        OPhoneClient.LOGGER.info(LOG + "enabled");
    }

    private void tick(Minecraft mc) {
        try {
            step(mc);
        } catch (RuntimeException e) {
            OPhoneClient.LOGGER.error("oPhone dev boats check failed", e);
            mc.stop();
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
        if (online != null) online.tick();
        if (ticks == START) {
            build();
            script(mc);
        } else if (ticks > START && (ticks - START) % STEP == 0 && !steps.isEmpty()) {
            steps.remove(0).run();
        }
    }

    private void build() {
        Path dir = out.resolve("boats-check");
        try {
            if (Files.exists(dir)) {
                try (Stream<Path> files = Files.walk(dir)) {
                    for (Path file : files.sorted(Comparator.reverseOrder()).toList()) Files.delete(file);
                }
            }
        } catch (IOException e) {
            throw new IllegalStateException("could not empty " + dir.getFileName(), e);
        }
        PhoneContext real = OPhoneClient.context();
        NotificationCenter quiet = new NotificationCenter(() -> true);
        Settings[] settings = {Settings.defaults().withOnlineConsent(true)};
        PhoneContext ctx = (PhoneContext) Proxy.newProxyInstance(PhoneContext.class.getClassLoader(),
                new Class<?>[] {PhoneContext.class}, (proxy, method, args) -> {
                    switch (method.getName()) {
                        case "online": return online;
                        case "notifications": return quiet;
                        case "settings": return settings[0];
                        case "openApp":
                            os.openApp((String) args[0]);
                            return null;
                        case "updateSettings":
                            @SuppressWarnings("unchecked")
                            UnaryOperator<Settings> change = (UnaryOperator<Settings>) args[0];
                            settings[0] = change.apply(settings[0]);
                            return true;
                        default:
                            try {
                                return method.invoke(real, args);
                            } catch (InvocationTargetException e) {
                                throw e.getCause();
                            }
                    }
                });
        server = new ScriptedServer();
        Supplier<OnlineGate> gate = () -> OnlineGate.evaluate(true, true, true, false, true);
        SessionProver prover = new SessionProver() {
            @Override public String username() { return "Me"; }

            @Override public void prove(String serverId, Consumer<Boolean> done) { done.accept(true); }
        };
        OnlineClient client = new OnlineClient(server, prover, URI.create("ws://localhost:1/ws"), "0.2.0",
                Runnable::run, gate);
        Online.Background inline = new Online.Background() {
            @Override
            public <T> void run(Supplier<T> work, Consumer<Optional<T>> then) {
                then.accept(Optional.ofNullable(work.get()));
            }
        };
        online = new Online(client, gate, dir.resolve("accounts"), real.photos(), quiet,
                change -> settings[0] = change.apply(settings[0]), System::currentTimeMillis, inline,
                () -> settings[0], () -> null, real.scores(), () -> "Me");
        Clock clock = Clock.systemDefaultZone();
        messages = new MessagesApp(clock, id -> os.openApp(id));
        os = new PhoneOS(ctx, List.of(messages), Set.of(MessagesApp.ID), clock);
        os.tap(180, 400);
        log("built a private phone at home");
    }

    private void script(Minecraft mc) {
        steps.add(() -> {
            online.tick();
            server.open();
            server.receive(new S2C.Welcome(ME, "Me", "tok"));
            server.receive(new S2C.Contacts(List.of(contact(BOB, "Bob"))));
            text(BOB, System.currentTimeMillis() - 4 * 60_000L, "Bet you can't find my boats");
            online.messenger().sendText(BOB, "Watch me");
            taken();
            messages.openThread(BOB);
        });
        steps.add(() -> {
            dump("boats-thread-before.png");
            os.tap(34, 716);
        });
        steps.add(() -> {
            dump("boats-menu.png");
            os.tap(180, 712);
        });
        steps.add(() -> {
            dump("boats-picker.png");
            BoatsSetup.layoutSeed(LAYOUT_SEED);
            int entries = DuelKinds.kinds().size() + 1;
            os.tap(180, 738 - entries * 52 + 26 + 52 * DuelKinds.kinds().indexOf(BOATS));
        });
        steps.add(() -> {
            BoatsSetup.layoutSeed(null);
            dump("boats-setup.png");
            if (!online.duels().all().isEmpty()) fail("a game exists before Ready");
            if (shows(BoatsSetup.CHOSEN) || !shows(BoatsSetup.HINT)) fail("a boat is chosen before any tap");
            int first = START_FLEET.boats().get(0).first();
            tapSetup(first % 8, first / 8);
        });
        steps.add(() -> {
            if (!shows(BoatsSetup.CHOSEN)) fail("the tap on the long boat did not choose it");
            dump("boats-setup-chosen.png");
            for (int square = 0; square < 64; square++) {
                Fleet moved = START_FLEET.with(0, START_FLEET.boats().get(0).movedTo(square % 8, square / 8));
                if (START_FLEET.boatAt(square) >= 0 || moved.playable()) continue;
                tapSetup(square % 8, square / 8);
                return;
            }
            fail("no square from which the long boat overlaps another");
        });
        steps.add(() -> {
            if (!shows(BoatsSetup.OVERLAP)) fail("two boats on one square are not warned about");
            dump("boats-setup-overlap.png");
            os.tap(SETUP_X + SETUP_W - 40, SETUP_BUTTONS_Y);
        });
        steps.add(() -> {
            dump("boats-setup-overlap-ready.png");
            if (!online.duels().all().isEmpty()) fail("Ready sent an invitation for overlapping boats");
            os.tap(SETUP_X + SETUP_W / 2, SETUP_BUTTONS_Y);
        });
        steps.add(() -> {
            dump("boats-setup-shuffled.png");
            os.tap(SETUP_X + SETUP_W - 40, SETUP_BUTTONS_Y);
        });
        steps.add(() -> {
            List<DuelView> games = online.duels().forPeer(BOB);
            Card.Duel sent = lastDuel();
            if (games.size() != 1 || sent == null || sent.op() != DuelOp.INVITE
                    || !sent.data().matches("2:[0-9a-f]{64}")) {
                fail("Ready did not send an invitation with a commitment");
                return;
            }
            game = games.getFirst().duelId();
            taken();
            duel(DuelOp.ACCEPT, Boats.commit(BOB_SECRET));
            int[] mine = {7, 15, 18, 6, 14, 22, 43, 12, 33};
            int[] bobs = {27, 12, 44, 50, 9, 36, 21, 62, 3};
            for (int i = 0; i < mine.length; i++) {
                move(mine[i]);
                bobShoots(bobs[i]);
            }
            if (!online.duels().get(game).map(DuelView::myTurn).orElse(false)) fail("it is not my turn mid-game");
        });
        steps.add(() -> {
            dump("boats-screen.png");
            os.back();
        });
        steps.add(() -> {
            dump("boats-thread.png");
            os.tap(150, 620);
        });
        steps.add(() -> {
            dump("boats-screen-again.png");
            float side = 8 * 28, pad = side / 60, pitch = (side - 2 * pad) / 8;
            os.tap(12 + (336 - side) / 2 + pad + 4.5f * pitch, 146 + 18 + pad + 0.5f * pitch);
        });
        steps.add(() -> {
            Card.Duel sent = lastDuel();
            if (sent == null || sent.op() != DuelOp.MOVE || !sent.data().endsWith("40")) {
                fail("the tap on their pond did not fire at column 4 of the top row");
                return;
            }
            taken();
            seq++;
        });
        steps.add(() -> {
            dump("boats-screen-fired.png");
            int[] mine = {20, 28, 5, 13, 21, 56, 57};
            int[] bobs = {40, 17, 59, 30, 47, 1, 54};
            for (int i = 0; i < mine.length; i++) {
                bobShoots(bobs[i]);
                move(mine[i]);
            }
            duel(DuelOp.REVEAL, BOB_SECRET);
            Card.Duel shown = lastDuel();
            if (shown == null || shown.op() != DuelOp.REVEAL) fail("my phone did not show its fleet in answer");
            else taken();
            if (!status(DuelView.Status.WON)) fail("the game is not won after both fleets were shown");
        });
        steps.add(() -> {
            dump("boats-screen-won.png");
            os.back();
        });
        steps.add(() -> dump("boats-thread-won.png"));
        steps.add(() -> {
            if (failures == 0) {
                log("done: PASS");
            } else {
                OPhoneClient.LOGGER.error(LOG + "done: FAIL, {} problem(s) above", failures);
            }
        });
        steps.add(() -> { });
        steps.add(mc::stop);
    }

    private boolean shows(String line) {
        boolean[] seen = {false};
        Canvas listening = (Canvas) Proxy.newProxyInstance(Canvas.class.getClassLoader(),
                new Class<?>[] {Canvas.class}, (proxy, method, args) -> {
                    if (method.getName().equals("text") && line.equals(args[0])) seen[0] = true;
                    return method.getReturnType() == float.class ? 0f : null;
                });
        os.draw(listening, 0f);
        return seen[0];
    }

    private void tapSetup(int col, int row) {
        float pad = SETUP_W / 60, pitch = (SETUP_W - 2 * pad) / 8;
        os.tap(SETUP_X + pad + (col + 0.5f) * pitch, 146 + 24 + pad + (row + 0.5f) * pitch);
    }

    private boolean status(DuelView.Status wanted) {
        return online.duels().get(game).map(v -> v.status() == wanted).orElse(false);
    }

    private static String at(int square) {
        return "" + square % 8 + square / 8;
    }

    private void move(int square) {
        if (!online.duels().move(game, at(square))) {
            fail("my shot at {} was refused", at(square));
            return;
        }
        taken();
        seq++;
    }

    private void bobShoots(int square) {
        BoatsState state = (BoatsState) online.duels().get(game).orElseThrow().state();
        duel(DuelOp.MOVE, new Boats().compose(state, 1, BOB_SECRET, at(square)));
    }

    private void duel(DuelOp op, String data) {
        server.receive(new S2C.Message("m" + (++serverIds), BOB, System.currentTimeMillis(), null, null,
                Cards.encode(new Card.Duel(game, BOATS, op, seq++, data))));
    }

    private Card.Duel lastDuel() {
        for (C2S.Send send : server.sent(C2S.Send.class).reversed()) {
            if (send.card() == null) continue;
            try {
                return Cards.decode(send.card()) instanceof Card.Duel d ? d : null;
            } catch (ProtocolException e) {
                return null;
            }
        }
        return null;
    }

    private void taken() {
        C2S.Send send = server.sent(C2S.Send.class).getLast();
        server.receive(new S2C.Sent(send.clientMsgId(), "srv-" + (++serverIds), System.currentTimeMillis()));
    }

    private void text(UUID from, long at, String text) {
        server.receive(new S2C.Message("m" + (++serverIds), from, at, text, null, null));
    }

    private static S2C.Contact contact(UUID u, String name) {
        return new S2C.Contact(u, name, ContactState.FRIEND);
    }

    private void dump(String name) {
        OPhoneClient.screenTarget().debugDraw(os, out.resolve(name));
    }

    private void fail(String message, Object... args) {
        failures++;
        OPhoneClient.LOGGER.error(LOG + "FAIL " + message, args);
    }

    private static void log(String message, Object... args) {
        OPhoneClient.LOGGER.info(LOG + message, args);
    }

    private static final class ScriptedServer implements Transport {
        private Listener listener;
        private final List<String> sent = new ArrayList<>();

        @Override public void connect(URI uri, Listener l) { listener = l; }

        @Override public void send(String text) { sent.add(text); }

        @Override public void close() { }

        void open() { listener.onOpen(); }

        void receive(S2C m) {
            listener.onText(Codec.encode(m));
            List<S2C.AccountKey> keyless = new java.util.ArrayList<>();
            if (m instanceof S2C.Contacts contacts) {
                contacts.list().forEach(c -> keyless.add(S2C.AccountKey.none(c.uuid())));
            }
            if (m instanceof S2C.Groups groups) {
                groups.list().forEach(g -> g.members().forEach(x -> keyless.add(S2C.AccountKey.none(x.uuid()))));
            }
            if (!keyless.isEmpty()) {
                listener.onText(Codec.encode(new S2C.Keys(keyless.stream().distinct().toList())));
            }
        }

        <T extends C2S> List<T> sent(Class<T> type) {
            List<T> found = new ArrayList<>();
            for (String text : sent) {
                try {
                    C2S m = Codec.decodeC2S(text);
                    if (type.isInstance(m)) found.add(type.cast(m));
                } catch (ProtocolException e) {
                }
            }
            return found;
        }
    }
}
