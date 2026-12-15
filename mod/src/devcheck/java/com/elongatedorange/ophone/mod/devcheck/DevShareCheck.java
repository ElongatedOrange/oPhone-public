package com.elongatedorange.ophone.mod.devcheck;

import com.elongatedorange.ophone.core.apps.MapsApp;
import com.elongatedorange.ophone.core.apps.MessagesApp;
import com.elongatedorange.ophone.core.data.Settings;
import com.elongatedorange.ophone.core.maps.MapsStore;
import com.elongatedorange.ophone.core.maps.WorldPos;
import com.elongatedorange.ophone.core.online.Online;
import com.elongatedorange.ophone.core.online.OnlineClient;
import com.elongatedorange.ophone.core.online.OnlineGate;
import com.elongatedorange.ophone.core.online.SessionProver;
import com.elongatedorange.ophone.core.online.Transport;
import com.elongatedorange.ophone.core.os.NotificationCenter;
import com.elongatedorange.ophone.core.os.PhoneContext;
import com.elongatedorange.ophone.core.os.PhoneOS;
import com.elongatedorange.ophone.core.phone.PhoneState;
import com.elongatedorange.ophone.mod.OPhoneClient;
import com.elongatedorange.ophone.mod.maps.LiveShareHud;
import com.elongatedorange.ophone.protocol.C2S;
import com.elongatedorange.ophone.protocol.Card;
import com.elongatedorange.ophone.protocol.Cards;
import com.elongatedorange.ophone.protocol.Codec;
import com.elongatedorange.ophone.protocol.ContactState;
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
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.screens.AccessibilityOnboardingScreen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.resources.Identifier;

final class DevShareCheck {
    private static final String LOG = "oPhone dev share check: ";
    private static final int START = 40, STEP = 6;
    private static final int MAP_READY = 130;
    private static final UUID ME = UUID.fromString("00000000-0000-0000-0000-00000000000a");
    private static final UUID BOB = UUID.fromString("00000000-0000-0000-0000-0000000000b0");
    private static final UUID AMY = UUID.fromString("00000000-0000-0000-0000-0000000000a1");
    private static final UUID CAT = UUID.fromString("00000000-0000-0000-0000-0000000000c0");
    private static final UUID DAN = UUID.fromString("00000000-0000-0000-0000-0000000000d0");
    private static final String ROOM = "ab".repeat(32), OTHER_ROOM = "cd".repeat(32);
    private static final String HOST = "play.example.test";
    private static final String OVERWORLD = "minecraft:overworld", NETHER = "minecraft:the_nether";

    private final Path out;
    private final List<Runnable> steps = new ArrayList<>();
    private boolean worldRequested;
    private int ticks;
    private int failures;
    private int waitUntil;
    private ScriptedServer server;
    private Online online;
    private PhoneOS os;
    private MessagesApp messages;
    private MapsStore store;
    private int serverIds;
    private int bx, by, bz;

    private DevShareCheck(Path out) {
        this.out = out;
    }

    static void registerIfRequested(Path out) {
        if (System.getProperty("ophone.devShareCheck") == null) return;
        DevShareCheck check = new DevShareCheck(out);
        ClientTickEvents.END_CLIENT_TICK.register(check::tick);
        HudElementRegistry.addLast(Identifier.fromNamespaceAndPath(OPhoneClient.MOD_ID, "live_share_check"),
                (graphics, delta) -> {
                    Online o = check.online;
                    if (o != null && o.locations().sharingLive()
                            && OPhoneClient.controller().state() == PhoneState.AWAY) {
                        LiveShareHud.draw(graphics, false);
                    }
                });
        OPhoneClient.LOGGER.info(LOG + "enabled");
    }

    private void tick(Minecraft mc) {
        try {
            step(mc);
        } catch (RuntimeException e) {
            OPhoneClient.LOGGER.error("oPhone dev share check failed", e);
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
        if (ticks == 0) connectHookApplies();
        ticks++;
        if (online != null) online.tick();
        if (os != null) OPhoneClient.screenTarget().debugDraw(os, null);
        if (ticks == START) {
            build(mc);
            script(mc);
        } else if (ticks > START && ticks >= waitUntil && (ticks - START) % STEP == 0 && !steps.isEmpty()) {
            steps.remove(0).run();
        }
    }

    private void build(Minecraft mc) {
        Path dir = out.resolve("share-check");
        try {
            if (Files.exists(dir)) {
                try (Stream<Path> files = Files.walk(dir)) {
                    for (Path file : files.sorted(Comparator.reverseOrder()).toList()) Files.delete(file);
                }
            }
        } catch (IOException e) {
            throw new IllegalStateException("could not empty " + dir.getFileName(), e);
        }
        store = new MapsStore(dir.resolve("maps"));
        PhoneContext real = OPhoneClient.context();
        NotificationCenter quiet = new NotificationCenter(() -> true);
        Settings[] settings = {Settings.defaults().withOnlineConsent(true)};
        Supplier<Optional<WorldPos>> position = () -> real.position().map(p -> new WorldPos(p.worldKey(), ROOM, HOST,
                p.dimension(), p.x(), p.y(), p.z(), p.yaw(), p.surface()));
        PhoneContext ctx = (PhoneContext) Proxy.newProxyInstance(PhoneContext.class.getClassLoader(),
                new Class<?>[] {PhoneContext.class}, (proxy, method, args) -> {
                    switch (method.getName()) {
                        case "maps": return store;
                        case "online": return online;
                        case "notifications": return quiet;
                        case "settings": return settings[0];
                        case "position": return position.get();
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
                () -> settings[0], () -> null, real.scores(), () -> "Me", position);
        Clock clock = Clock.systemDefaultZone();
        MapsApp maps = new MapsApp(clock);
        messages = new MessagesApp(clock, id -> os.openApp(id), (dimension, x, z) -> {
            maps.showPoint(dimension, x, z);
            os.openApp(MapsApp.ID);
        });
        os = new PhoneOS(ctx, List.of(messages, maps), Set.of(MessagesApp.ID), clock);
        os.tap(180, 400);
        bx = (int) Math.floor(mc.player.getX());
        by = (int) Math.floor(mc.player.getY());
        bz = (int) Math.floor(mc.player.getZ());
        mc.player.setYRot(-135f);
        log("built a private phone at home");
    }

    private static byte[] picture() {
        java.awt.image.BufferedImage image = new java.awt.image.BufferedImage(240, 320,
                java.awt.image.BufferedImage.TYPE_INT_RGB);
        for (int y = 0; y < 320; y++) {
            for (int x = 0; x < 240; x++) {
                image.setRGB(x, y, 0xFF000000 | (x * 255 / 240) << 16 | (y * 255 / 320) << 8 | 0x60);
            }
        }
        java.io.ByteArrayOutputStream bytes = new java.io.ByteArrayOutputStream();
        try {
            javax.imageio.ImageIO.write(image, "jpg", bytes);
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
        return bytes.toByteArray();
    }

    private void groupScript(Minecraft mc) {
        UUID crew = UUID.fromString("00000000-0000-0000-0000-00000000c0c0");
        UUID eve = UUID.fromString("00000000-0000-0000-0000-0000000000e0");
        steps.add(() -> {
            online.tick();
            server.open();
            server.receive(new S2C.Welcome(ME, "Me", "tok"));
            server.receive(new S2C.Contacts(List.of(contact(BOB, "Bob"), contact(AMY, "Amy"), contact(CAT, "Cat"),
                    new S2C.Contact(null, "Wrong_Person", ContactState.OUTGOING))));
            server.receive(new S2C.Groups(List.of(new S2C.Group(crew, "Base builders", ME, List.of(
                    new S2C.GroupMember(ME, "Me"), new S2C.GroupMember(BOB, "Bob"), new S2C.GroupMember(AMY, "Amy"),
                    new S2C.GroupMember(eve, "Eve"))))));
            long now = System.currentTimeMillis();
            message(BOB, now - 9 * 60_000L, "Storage room is done", null);
            server.receive(new S2C.Message("g1", BOB, now - 6 * 60_000L, "Who has spare iron?", null, null, crew,
                    null));
            server.receive(new S2C.Message("g2", eve, now - 5 * 60_000L, "I do, coming over", null, null, crew,
                    null));
            server.receive(new S2C.Message("g3", eve, now - 4 * 60_000L, null,
                    java.util.Base64.getEncoder().encodeToString(picture()), null, crew, null));
            online.messenger().sendText(crew, "Nice one");
            taken();
            if (!crew.equals(server.sent(C2S.Send.class).getLast().group())) fail("the group send named no group");
        });
        steps.add(() -> dump("groups-list.png"));
        steps.add(() -> messages.openThread(crew));
        steps.add(() -> {
            dump("groups-thread.png");
            os.altTap(100, 500);
        });
        steps.add(() -> {
            dump("groups-save-picture.png");
            os.tap(20, 300);
            os.tap(330, 60);
        });
        steps.add(() -> {
            dump("groups-menu.png");
            os.tap(20, 300);
            os.tap(34, 716);
        });
        steps.add(() -> {
            dump("groups-attach.png");
            os.back();
            os.back();
            os.tap(320, 70);
        });
        steps.add(() -> {
            dump("groups-new.png");
            os.tap(180, 150);
            for (char ch : "Mine crew".toCharArray()) os.character(ch);
            os.tap(100, 230);
            os.tap(100, 280);
        });
        steps.add(() -> {
            dump("groups-new-filled.png");
            os.back();
            os.back();
            messages.openThread(BOB);
        });
        steps.add(() -> dump("groups-direct-thread.png"));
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

    private void script(Minecraft mc) {
        if ("groups".equals(System.getProperty("ophone.devShareCheck"))) {
            groupScript(mc);
            return;
        }
        steps.add(() -> {
            online.tick();
            server.open();
            server.receive(new S2C.Welcome(ME, "Me", "tok"));
            server.receive(new S2C.Contacts(List.of(contact(BOB, "Bob"), contact(AMY, "Amy"), contact(CAT, "Cat"),
                    contact(DAN, "Dan"))));
            long now = System.currentTimeMillis();
            message(BOB, now - 6 * 60_000L, "Found a village by the river. Come and see?", null);
            message(BOB, now - 5 * 60_000L, null, new Card.Location(bx + 19, by + 3, bz - 13, OVERWORLD, ROOM, HOST));
            online.messenger().sendText(BOB, "On my way");
            taken();
            message(CAT, now - 40 * 60_000L, null,
                    new Card.Location(-2140, 71, 388, OVERWORLD, OTHER_ROOM, "another.example.test"));
            message(DAN, now - 3 * 3_600_000L, null, new Card.Location(31, 64, -8, NETHER, ROOM, HOST));
            message(AMY, now, null, new Card.LiveStart(15, bx - 17, by, bz + 11, OVERWORLD, ROOM, HOST));
            server.receive(new S2C.LiveLocation(AMY, bx - 15, by, bz + 12, OVERWORLD, ROOM, HOST, now + 1));
            messages.openThread(BOB);
        });
        steps.add(() -> {
            dump("share-thread-before.png");
            os.tap(34, 716);
        });
        steps.add(() -> {
            dump("share-attach-menu.png");
            os.tap(180, 660);
        });
        steps.add(() -> {
            dump("share-location-sheet.png");
            os.tap(180, 660);
        });
        steps.add(() -> {
            dump("share-confirm.png");
            if (!server.sent(C2S.Send.class).stream().allMatch(s -> s.card() == null)) {
                fail("a place was sent before the confirmation");
            }
            os.tap(180, 660);
        });
        steps.add(() -> {
            if (server.sent(C2S.Send.class).getLast().card() == null) fail("the confirmation sent no card");
            dump("share-thread-starting.png");
            taken();
            if (!online.locations().sharingLive()) fail("no live share after the server took it");
        });
        steps.add(() -> {
            dump("share-thread.png");
            os.tap(134, 462);
        });
        steps.add(() -> {
            String key = OPhoneClient.context().position().map(WorldPos::worldKey).orElse("");
            if (store.waypoints(key).size() != 1) fail("{} waypoints after Save waypoint", store.waypoints(key).size());
            dump("share-thread-saved.png");
            os.tap(134, 399);
        });
        steps.add(() -> {
            if (!MapsApp.ID.equals(os.foregroundAppId())) fail("Open in Maps left '{}' in front", os.foregroundAppId());
            waitUntil = ticks + MAP_READY;
        });
        steps.add(() -> {
            dump("share-maps-point.png");
            os.tap(286, 414);
        });
        steps.add(() -> {
            dump("share-maps.png");
            os.tap(180, 682);
        });
        steps.add(() -> {
            dump("share-maps-shared.png");
            os.back();
            os.back();
        });
        steps.add(() -> {
            dump("share-home-mark.png");
            os.lock();
        });
        steps.add(() -> {
            dump("share-lock-mark.png");
            if (OPhoneClient.controller().state() != PhoneState.AWAY) fail("the real phone is not away");
            dumpMainView(mc, "share-hud.png");
        });
        steps.add(() -> {
            os.tap(320, 22);
            if (os.locked() || !MapsApp.ID.equals(os.foregroundAppId())) fail("the mark did not open Maps");
        });
        steps.add(() -> {
            dump("share-maps-chip.png");
            os.tap(200, 65);
            if (online.locations().sharingLive()) fail("still sharing after the chip's Stop");
            if (server.sent(C2S.LiveStop.class).isEmpty()) fail("no stop was sent");
        });
        steps.add(() -> {
            dump("share-maps-stopped.png");
            messages.openThread(BOB);
        });
        steps.add(() -> {
            dump("share-thread-ended.png");
            messages.openThread(CAT);
        });
        steps.add(() -> dump("share-thread-other-server.png"));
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

    private void taken() {
        C2S.Send send = server.sent(C2S.Send.class).getLast();
        server.receive(new S2C.Sent(send.clientMsgId(), "srv-" + (++serverIds), System.currentTimeMillis()));
    }

    private void message(UUID from, long at, String text, Card card) {
        server.receive(new S2C.Message("m" + (++serverIds), from, at, text, null,
                card == null ? null : Cards.encode(card)));
    }

    private static S2C.Contact contact(UUID u, String name) {
        return new S2C.Contact(u, name, ContactState.FRIEND);
    }

    private void dump(String name) {
        OPhoneClient.screenTarget().debugDraw(os, out.resolve(name));
    }

    private void dumpMainView(Minecraft mc, String name) {
        Screenshot.takeScreenshot(mc.gameRenderer.mainRenderTarget(), image -> {
            try (image) {
                Files.createDirectories(out);
                image.writeToFile(out.resolve(name));
                log("wrote {} ({}x{})", name, image.getWidth(), image.getHeight());
            } catch (IOException e) {
                OPhoneClient.LOGGER.warn(LOG + "could not write {}", name, e);
            }
        });
    }

    private void connectHookApplies() {
        try {
            Class<?> screen = Class.forName("net.minecraft.client.gui.screens.ConnectScreen");
            for (java.lang.reflect.Method m : screen.getDeclaredMethods()) {
                if (m.getName().contains("ophone$connecting")) {
                    log("the connect screen's hook applied ({})", m.getName());
                    return;
                }
            }
            fail("the connect screen has no merged hook: transfers would be named by the first server's address");
        } catch (ClassNotFoundException | LinkageError | RuntimeException e) {
            OPhoneClient.LOGGER.error(LOG + "the connect screen could not be loaded", e);
            fail("the connect screen could not be loaded");
        }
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
