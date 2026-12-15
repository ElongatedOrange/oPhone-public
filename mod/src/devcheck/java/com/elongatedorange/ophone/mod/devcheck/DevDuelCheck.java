package com.elongatedorange.ophone.mod.devcheck;

import com.elongatedorange.ophone.core.apps.MessagesApp;
import com.elongatedorange.ophone.core.data.Settings;
import com.elongatedorange.ophone.core.duel.DuelKinds;
import com.elongatedorange.ophone.core.duel.DuelView;
import com.elongatedorange.ophone.core.online.Online;
import com.elongatedorange.ophone.core.online.OnlineClient;
import com.elongatedorange.ophone.core.online.OnlineGate;
import com.elongatedorange.ophone.core.online.SessionProver;
import com.elongatedorange.ophone.core.online.Transport;
import com.elongatedorange.ophone.core.os.NotificationCenter;
import com.elongatedorange.ophone.core.os.PhoneContext;
import com.elongatedorange.ophone.core.os.PhoneOS;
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

final class DevDuelCheck {
    private static final String LOG = "oPhone dev duel check: ";
    private static final int START = 40, STEP = 6;
    private static final UUID ME = UUID.fromString("00000000-0000-0000-0000-00000000000a");
    private static final UUID BOB = UUID.fromString("00000000-0000-0000-0000-0000000000b0");
    private static final UUID AMY = UUID.fromString("00000000-0000-0000-0000-0000000000a1");
    private static final DuelKind TTT = DuelKind.TICTACTOE;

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

    private DevDuelCheck(Path out) {
        this.out = out;
    }

    static void registerIfRequested(Path out) {
        if (System.getProperty("ophone.devDuelCheck") == null) return;
        DevDuelCheck check = new DevDuelCheck(out);
        ClientTickEvents.END_CLIENT_TICK.register(check::tick);
        OPhoneClient.LOGGER.info(LOG + "enabled");
    }

    private void tick(Minecraft mc) {
        try {
            step(mc);
        } catch (RuntimeException e) {
            OPhoneClient.LOGGER.error("oPhone dev duel check failed", e);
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
        Path dir = out.resolve("duel-check");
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
            server.receive(new S2C.Contacts(List.of(contact(BOB, "Bob"), contact(AMY, "Amy"))));
            long now = System.currentTimeMillis();
            text(BOB, now - 4 * 60_000L, "Back at the base. Fancy a quick game?");
            online.messenger().sendText(BOB, "Always");
            taken();
            messages.openThread(BOB);
        });
        steps.add(() -> os.tap(34, 716));
        steps.add(() -> {
            dump("duel-attach-menu.png");
            os.tap(180, 712);
        });
        steps.add(() -> {
            dump("duel-picker.png");
            if (!online.duels().all().isEmpty()) fail("a game exists before a kind was chosen");
            int entries = DuelKinds.kinds().size() + 1;
            os.tap(180, 738 - entries * 52 + 26 + 52 * DuelKinds.kinds().indexOf(TTT));
        });
        steps.add(() -> {
            List<DuelView> games = online.duels().forPeer(BOB);
            if (games.size() != 1 || games.getFirst().status() != DuelView.Status.INVITED_BY_ME) {
                fail("choosing Tic-Tac-Toe left {} game(s) with Bob", games.size());
                return;
            }
            game = games.getFirst().duelId();
            Card.Duel sent = lastDuel();
            if (sent == null || sent.op() != DuelOp.INVITE || sent.seq() != 0) fail("no invitation was sent");
            taken();
        });
        steps.add(() -> {
            dump("duel-thread-invited.png");
            duel(BOB, DuelOp.ACCEPT, 1, "");
            move("4");
            duel(BOB, DuelOp.MOVE, 3, "1");
            move("0");
            duel(BOB, DuelOp.MOVE, 5, "2");
            if (!status(DuelView.Status.ACTIVE) || !online.duels().get(game).orElseThrow().myTurn()) {
                fail("the game is not mine to move after the scripted moves");
            }
        });
        steps.add(() -> {
            dump("duel-thread.png");
            os.tap(150, 620);
        });
        steps.add(() -> {
            dump("duel-screen.png");
            os.tap(289, 490);
        });
        steps.add(() -> {
            Card.Duel sent = lastDuel();
            if (sent == null || sent.op() != DuelOp.MOVE || sent.seq() != 6 || !sent.data().equals("8")) {
                fail("the tap on the board did not send the move 8 as step 6");
            }
            if (!status(DuelView.Status.WON)) fail("the game is not won after 0-4-8");
            taken();
        });
        steps.add(() -> {
            dump("duel-screen-won.png");
            os.back();
        });
        steps.add(() -> {
            dump("duel-thread-won.png");
            server.receive(new S2C.Message("m" + (++serverIds), AMY, System.currentTimeMillis(), null, null,
                    Cards.encode(new Card.Duel("amys-game", TTT, DuelOp.INVITE, 0, ""))));
            if (online.duels().forPeer(AMY).size() != 1) fail("Amy's invitation did not arrive");
            messages.openThread(AMY);
        });
        steps.add(() -> {
            dump("duel-thread-invitation.png");
            os.back();
        });
        steps.add(() -> dump("duel-list.png"));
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

    private boolean status(DuelView.Status wanted) {
        return online.duels().get(game).map(v -> v.status() == wanted).orElse(false);
    }

    private void move(String cell) {
        if (!online.duels().move(game, cell)) fail("my move {} was refused", cell);
        taken();
    }

    private void duel(UUID from, DuelOp op, int seq, String data) {
        server.receive(new S2C.Message("m" + (++serverIds), from, System.currentTimeMillis(), null, null,
                Cards.encode(new Card.Duel(game, TTT, op, seq, data))));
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
