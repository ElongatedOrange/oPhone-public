package com.elongatedorange.ophone.mod.devcheck;

import com.elongatedorange.ophone.core.apps.CallApp;
import com.elongatedorange.ophone.core.apps.ContactsApp;
import com.elongatedorange.ophone.core.apps.SettingsApp;
import com.elongatedorange.ophone.core.call.AudioDevice;
import com.elongatedorange.ophone.core.call.MediaEngine;
import com.elongatedorange.ophone.core.call.PeerLink;
import com.elongatedorange.ophone.core.call.RelayConfig;
import com.elongatedorange.ophone.core.call.VideoPreset;
import com.elongatedorange.ophone.core.data.PhotoIndex;
import com.elongatedorange.ophone.core.data.ScoreStore;
import com.elongatedorange.ophone.core.data.Settings;
import com.elongatedorange.ophone.core.maps.MapsStore;
import com.elongatedorange.ophone.core.maps.WorldPos;
import com.elongatedorange.ophone.core.music.MusicPlayer;
import com.elongatedorange.ophone.core.online.Online;
import com.elongatedorange.ophone.core.online.OnlineClient;
import com.elongatedorange.ophone.core.online.OnlineGate;
import com.elongatedorange.ophone.core.online.SessionProver;
import com.elongatedorange.ophone.core.online.Transport;
import com.elongatedorange.ophone.core.os.NotificationCenter;
import com.elongatedorange.ophone.core.os.PhoneContext;
import com.elongatedorange.ophone.core.os.PhoneOS;
import com.elongatedorange.ophone.core.ui.ImageRef;
import com.elongatedorange.ophone.mod.OPhoneClient;
import com.elongatedorange.ophone.protocol.C2S;
import com.elongatedorange.ophone.protocol.Codec;
import com.elongatedorange.ophone.protocol.ContactState;
import com.elongatedorange.ophone.protocol.EndReason;
import com.elongatedorange.ophone.protocol.ErrorCode;
import com.elongatedorange.ophone.protocol.ProtocolException;
import com.elongatedorange.ophone.protocol.S2C;
import com.elongatedorange.ophone.protocol.SignalKind;
import java.io.IOException;
import java.net.URI;
import java.nio.ByteBuffer;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.Consumer;
import java.util.function.Supplier;
import java.util.function.UnaryOperator;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.AccessibilityOnboardingScreen;
import net.minecraft.client.gui.screens.TitleScreen;

final class DevCallCheck {
    private static final String LOG = "oPhone dev call check: ";
    private static final UUID ME = UUID.fromString("00000000-0000-0000-0000-00000000000a");
    private static final UUID BOB = UUID.fromString("00000000-0000-0000-0000-0000000000b0");
    private static final UUID AMY = UUID.fromString("00000000-0000-0000-0000-000000000001");
    private static final UUID ZED = UUID.fromString("f0000000-0000-0000-0000-000000000000");
    private static final UUID CAT = UUID.fromString("00000000-0000-0000-0000-0000000000c0");
    private static final UUID EVE = UUID.fromString("00000000-0000-0000-0000-0000000000e0");
    private static final int START = 60, STEP = 4;

    private final Path out;
    private boolean worldRequested;
    private int ticks;
    private final List<Runnable> steps = new ArrayList<>();

    private ScriptedServer server;
    private StandInEngine engine;
    private Online online;
    private PhoneOS os;
    private CallApp callApp;
    private NotificationCenter notifications;
    private long now = System.currentTimeMillis();

    private DevCallCheck(Path out) {
        this.out = out;
    }

    static void registerIfRequested(Path out) {
        if (System.getProperty("ophone.devCallCheck") == null) return;
        DevCallCheck check = new DevCallCheck(out);
        ClientTickEvents.END_CLIENT_TICK.register(check::tick);
        OPhoneClient.LOGGER.info(LOG + "enabled");
    }

    private void tick(Minecraft mc) {
        try {
            step(mc);
        } catch (RuntimeException e) {
            OPhoneClient.LOGGER.error("oPhone dev call check failed", e);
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
            build(mc);
            script(mc);
        } else if (ticks > START && (ticks - START) % STEP == 0) {
            int i = (ticks - START) / STEP - 1;
            if (i < steps.size()) steps.get(i).run();
        }
    }

    private void build(Minecraft mc) {
        server = new ScriptedServer();
        engine = new StandInEngine();
        Path dir;
        try {
            dir = Files.createTempDirectory("ophone-devcall");
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
        CallContext ctx = new CallContext(OPhoneClient.context(), dir);
        notifications = ctx.notifications();
        Supplier<OnlineGate> gate = () -> OnlineGate.evaluate(true, true, true, false, true);
        SessionProver prover = new SessionProver() {
            @Override public String username() { return "Me"; }

            @Override public void prove(String serverId, Consumer<Boolean> done) { done.accept(true); }
        };
        OnlineClient client = new OnlineClient(server, prover, URI.create("ws://localhost:1/ws"), "0.2.0",
                Runnable::run, gate);
        online = new Online(client, gate, dir.resolve("accounts"), ctx.photos(), ctx.notifications(),
                ctx::updateSettings, () -> now, ctx.inline(), ctx::settings, () -> engine, ctx.scores(),
                ctx::playerName);
        ctx.online = online;
        Clock clock = new Clock() {
            @Override public ZoneId getZone() { return ZoneId.systemDefault(); }

            @Override public Clock withZone(ZoneId zone) { return this; }

            @Override public Instant instant() { return Instant.ofEpochMilli(now); }
        };
        CallApp calls = new CallApp(clock, id -> os.openApp(id));
        callApp = calls;
        os = new PhoneOS(ctx, List.of(calls, new ContactsApp(who -> { }, who -> calls.call(online, List.of(who)),
                        who -> calls.call(online, List.of(who), true)),
                new SettingsApp(clock, () -> engine)), Set.of(CallApp.ID), clock);
        os.setCallPhase(() -> online.calls().phase());
        os.tap(180, 400);
        os.openApp(CallApp.ID);
        log("built a private phone; foreground '{}'", os.foregroundAppId());
    }

    private void script(Minecraft mc) {
        steps.add(() -> dump("call-offline.png"));
        steps.add(() -> {
            online.tick();
            server.open();
            server.receive(new S2C.Welcome(ME, "Me", "tok"));
            server.receive(new S2C.Contacts(List.of(contact(BOB, "Bob"), contact(AMY, "Amy"), contact(ZED, "Zed"),
                    contact(CAT, "Cat"))));
            server.receive(new S2C.CallIncoming("c0", BOB, false, List.of(member(BOB, "Bob", true, true))));
            server.receive(new S2C.CallEnded("c0", EndReason.NO_ANSWER));
            settle();
            now += 60_000;
            online.calls().start(List.of(AMY), false);
            confirm("c1", AMY);
            server.receive(state("c1", List.of(member(ME, "Me", true, true), member(AMY, "Amy", true, true)),
                    List.of()));
            engine.connectAll();
            now += 65_000;
            online.calls().hangUp();
            settle();
        });
        steps.add(() -> dump("call-recents.png"));
        steps.add(() -> os.tap(340, 100 + 32));
        steps.add(() -> dump("call-recents-menu.png"));
        steps.add(() -> {
            os.tap(250, 100 + 64 + 23);
            os.tap(180, 204);
            for (char ch : "Shouted at me".toCharArray()) os.character(ch);
        });
        steps.add(() -> dump("call-report.png"));
        steps.add(() -> {
            os.tap(180, 269);
            log("report sent: {}", server.sent(C2S.ReportCall.class).size());
        });
        steps.add(() -> dump("call-report-sent.png"));
        steps.add(() -> {
            os.back();
            os.tap(320, 68);
            os.tap(180, 168 + 26);
            os.tap(180, 168 + 52 + 26);
        });
        steps.add(() -> dump("call-pick.png"));
        steps.add(() -> os.tap(100, 705));
        steps.add(() -> dump("call-outgoing.png"));
        steps.add(() -> os.tap(180, 636));
        steps.add(() -> dump("call-ended.png"));
        steps.add(() -> {
            settle();
            server.receive(new S2C.CallIncoming("c2", AMY, false, List.of(member(BOB, "Bob", true, true),
                    member(AMY, "Amy", true, true))));
        });
        steps.add(() -> dump("call-incoming.png"));
        steps.add(() -> {
            os.tap(90, 636);
            settle();
            online.calls().start(List.of(BOB, AMY), false);
            confirm("c3", BOB, AMY);
            server.receive(state("c3", List.of(member(ME, "Me", true, true), member(BOB, "Bob", false, false),
                    member(AMY, "Amy", true, true)), List.of()));
            engine.connectAll();
            server.receive(new S2C.CallEnding("c3", 300));
            now += 83_000;
        });
        steps.add(() -> dump("call-active.png"));
        steps.add(() -> os.tap(40, 672));
        steps.add(() -> dump("call-active-muted.png"));
        steps.add(() -> {
            os.tap(93, 672);
            os.tap(90, 240);
            log("deafened {}, Bob silenced {}", online.calls().deafened(), online.calls().silenced(BOB));
        });
        steps.add(() -> dump("call-active-deafened.png"));
        steps.add(() -> server.receive(state("c3", List.of(member(ME, "Me", true, true),
                member(BOB, "Bob", true, true)), List.of())));
        steps.add(() -> dump("call-active-one.png"));
        steps.add(() -> os.tap(250, 672));
        steps.add(() -> dump("call-add.png"));
        steps.add(() -> {
            os.back();
            os.back();
            log("after back: foreground '{}', phase {}", os.foregroundAppId(), online.calls().phase());
        });
        steps.add(() -> dump("call-return-bar.png"));
        steps.add(() -> {
            os.tap(180, 20);
            log("bar tapped: foreground '{}'", os.foregroundAppId());
            online.calls().hangUp();
            settle();
            engine.available = false;
            os.tap(180, 100 + 32);
        });
        steps.add(() -> dump("call-no-engine.png"));
        steps.add(() -> {
            os.tap(180, 400);
            engine.available = true;
            os.tap(180, 100 + 32);
            server.receive(new S2C.Error(server.lastStartId(), ErrorCode.UNAVAILABLE));
        });
        steps.add(() -> dump("call-network-busy.png"));
        steps.add(() -> {
            os.back();
            os.openApp(ContactsApp.ID);
            os.tap(60, 128 + 40 + 26);
        });
        steps.add(() -> dump("call-contacts-detail.png"));
        steps.add(() -> {
            os.back();
            os.back();
            online.calls().setVideoSink(OPhoneClient.callVideoTextures());
            callApp.call(online, List.of(BOB), true);
            confirm("c5", true, BOB);
            server.receive(state("c5", true, List.of(camera(ME, "Me", true), camera(BOB, "Bob", true)), List.of()));
            engine.connectAll();
            engine.sendTestFrame(BOB, 360, 640);
            now += 42_000;
        });
        steps.add(() -> dump("call-video.png"));
        steps.add(() -> {
            now += 3_001;
            engine.sendTestFrame(BOB, 180, 320);
        });
        steps.add(() -> dump("call-video-controls-hidden.png"));
        steps.add(() -> {
            os.tap(180, 400);
            server.receive(state("c5", true, List.of(camera(ME, "Me", true), camera(BOB, "Bob", false)), List.of()));
        });
        steps.add(() -> dump("call-video-paused.png"));
        steps.add(() -> {
            online.calls().hangUp();
            settle();
            log("call video textures after the call: {}", OPhoneClient.callVideoTextures().size());
            callApp.call(online, List.of(AMY), true);
            confirm("c6", false, AMY);
            server.receive(state("c6", false, List.of(camera(ME, "Me", false), camera(AMY, "Amy", false)),
                    List.of()));
            engine.connectAll();
        });
        steps.add(() -> dump("call-video-voice-only.png"));
        steps.add(() -> {
            online.calls().hangUp();
            settle();
            server.receive(new S2C.CallIncoming("c7", AMY, true, List.of(camera(AMY, "Amy", true),
                    camera(BOB, "Bob", true)), List.of(new S2C.CallInvitee(EVE, "Eve"))));
        });
        steps.add(() -> dump("call-group-invite.png"));
        steps.add(() -> {
            os.tap(90, 636);
            settle();
            callApp.call(online, List.of(BOB, AMY), true);
            confirm("c8", true, BOB, AMY);
            server.receive(state("c8", true, List.of(camera(ME, "Me", true), camera(BOB, "Bob", true),
                    new S2C.CallMember(AMY, "Amy", false, false, true)), List.of()));
            engine.connectAll();
            engine.sendTestFrame(BOB, 180, 320);
            now += 12_000;
        });
        steps.add(() -> dump("call-group-three.png"));
        steps.add(() -> {
            online.calls().invite(ZED);
            server.receive(state("c8", true, List.of(camera(ME, "Me", true), camera(BOB, "Bob", true),
                    new S2C.CallMember(AMY, "Amy", false, false, true)), List.of(ZED)));
        });
        steps.add(() -> dump("call-group-ringing.png"));
        steps.add(() -> {
            server.receive(state("c8", true, List.of(camera(ME, "Me", true), camera(BOB, "Bob", false),
                    new S2C.CallMember(AMY, "Amy", false, false, false), camera(ZED, "Zed", true)), List.of()));
            engine.connectAll();
            engine.sendTestFrame(ZED, 180, 320);
            server.receive(new S2C.CallEnding("c8", 120));
            now += 30_000;
        });
        steps.add(() -> dump("call-group-four.png"));
        steps.add(() -> {
            online.calls().hangUp();
            settle();
            os.back();
            os.openApp(SettingsApp.ID);
            os.scroll(180, 400, -560);
        });
        steps.add(() -> dump("call-settings.png"));
        steps.add(() -> {
            log("done: wrote {} images", dumps);
            mc.stop();
        });
    }

    private int dumps;

    private void dump(String name) {
        for (int i = 0; i < NotificationCenter.BANNER_TICKS; i++) notifications.tick(true);
        OPhoneClient.screenTarget().debugDraw(os, out.resolve(name));
        dumps++;
        log("wrote {} (foreground '{}', phase {})", name, os.foregroundAppId(), online.calls().phase());
    }

    private void settle() {
        for (int i = 0; i < 2 * 20 + 1; i++) online.tick();
    }

    private void confirm(String callId, UUID... rung) {
        confirm(callId, false, rung);
    }

    private void confirm(String callId, boolean video, UUID... rung) {
        server.receive(new S2C.CallStarted(server.lastStartId(), callId));
        server.receive(new S2C.CallRelay(callId, List.of("turn:relay.invalid:3478"), "u", "p", 3900));
        server.receive(state(callId, video, List.of(member(ME, "Me", true, true)), List.of(rung)));
    }

    private static S2C.CallState state(String callId, List<S2C.CallMember> members, List<UUID> ringing) {
        return state(callId, false, members, ringing);
    }

    private static S2C.CallState state(String callId, boolean video, List<S2C.CallMember> members,
                                       List<UUID> ringing) {
        return new S2C.CallState(callId, video, members, ringing, 1_000L, 3600);
    }

    private static S2C.CallMember camera(UUID u, String name, boolean cameraOn) {
        return new S2C.CallMember(u, name, true, cameraOn, true);
    }

    private static S2C.Contact contact(UUID u, String name) {
        return new S2C.Contact(u, name, ContactState.FRIEND);
    }

    private static S2C.CallMember member(UUID u, String name, boolean mic, boolean attached) {
        return new S2C.CallMember(u, name, mic, false, attached);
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

        int lastStartId() {
            return sent(C2S.CallStart.class).getLast().id();
        }
    }

    private static final class StandInEngine implements MediaEngine {
        boolean available = true;
        private final List<PeerLink.Listener> waiting = new ArrayList<>();
        private final Map<UUID, PeerLink.Listener> latest = new HashMap<>();

        void sendTestFrame(UUID peer, int width, int height) {
            ByteBuffer rgba = ByteBuffer.allocateDirect(width * height * 4);
            int[] bars = {0xFFFFFF, 0xFFFF00, 0x00FFFF, 0x00FF00, 0xFF00FF, 0xFF0000, 0x0000FF, 0x202020};
            int border = Math.max(2, width / 60), mark = width / 5;
            for (int y = 0; y < height; y++) {
                for (int x = 0; x < width; x++) {
                    int rgb;
                    if (x < border || y < border || x >= width - border || y >= height - border) {
                        rgb = 0xFFFFFF;
                    } else if (x < border + mark && y < border + mark) {
                        rgb = 0x101010;
                    } else if (y < height * 2 / 3) {
                        rgb = bars[x * bars.length / width];
                    } else {
                        int g = x * 255 / Math.max(1, width - 1);
                        rgb = g << 16 | g << 8 | g;
                    }
                    rgba.put((byte) (rgb >> 16)).put((byte) (rgb >> 8)).put((byte) rgb).put((byte) 0xFF);
                }
            }
            rgba.flip();
            PeerLink.Listener l = latest.get(peer);
            if (l != null) l.videoFrame(rgba, width, height);
        }

        void connectAll() {
            List<PeerLink.Listener> ready = List.copyOf(waiting);
            waiting.clear();
            ready.forEach(l -> l.state(PeerLink.State.CONNECTED));
        }

        @Override public boolean available() { return available; }

        @Override public List<AudioDevice> microphones() {
            return List.of(new AudioDevice("mic-1", "Desk microphone"), new AudioDevice("mic-2", "Headset"));
        }

        @Override public List<AudioDevice> speakers() { return List.of(new AudioDevice("spk-1", "Speakers")); }

        @Override public void selectMicrophone(String idOrNull) { }

        @Override public void selectSpeaker(String idOrNull) { }

        @Override public void setVolume(float zeroToOne) { }

        @Override
        public PeerLink open(UUID peer, RelayConfig relay, boolean offerer, boolean video, PeerLink.Listener l) {
            waiting.add(l);
            latest.put(peer, l);
            return new PeerLink() {
                @Override public void remoteDescription(SignalKind kind, String sdp) { }

                @Override public void remoteCandidate(String candidate) { }

                @Override public void close() { l.state(State.CLOSED); }
            };
        }

        @Override public void setMicMuted(boolean muted) { }

        @Override public void setCamera(VideoPreset presetOrNull) { }

        @Override public void pushFrame(ByteBuffer rgba, int width, int height) { }

        @Override public void close() { }
    }

    private static final class CallContext implements PhoneContext {
        private final PhoneContext base;
        private final NotificationCenter notifications = new NotificationCenter(() -> false);
        private final PhotoIndex photos;
        private Settings settings = Settings.defaults().withOnlineConsent(true);
        Online online;

        CallContext(PhoneContext base, Path dir) {
            this.base = base;
            this.photos = new PhotoIndex(dir.resolve("photos"));
        }

        Online.Background inline() {
            return new Online.Background() {
                @Override
                public <T> void run(Supplier<T> work, Consumer<Optional<T>> then) {
                    then.accept(Optional.ofNullable(work.get()));
                }
            };
        }

        @Override public Settings settings() { return settings; }

        @Override
        public boolean updateSettings(UnaryOperator<Settings> change) {
            settings = change.apply(settings);
            return true;
        }

        @Override public NotificationCenter notifications() { return notifications; }

        @Override public PhotoIndex photos() { return photos; }

        @Override public ScoreStore scores() { return base.scores(); }

        @Override public void play(String soundId) { }

        @Override public String playerName() { return base.playerName(); }

        @Override public Optional<WorldPos> position() { return base.position(); }

        @Override public MapsStore maps() { return base.maps(); }

        @Override public MusicPlayer music() { return base.music(); }

        @Override public long worldTime() { return base.worldTime(); }

        @Override public boolean raining() { return base.raining(); }

        @Override public boolean thundering() { return base.thundering(); }

        @Override public int moonPhase() { return base.moonPhase(); }

        @Override
        public void capture(ImageRef.Feed feed, Consumer<Optional<byte[]>> result) {
            result.accept(Optional.empty());
        }

        @Override
        public <T> void background(Supplier<T> work, Consumer<Optional<T>> then) {
            then.accept(Optional.ofNullable(work.get()));
        }

        @Override public void openApp(String appId) { }

        @Override public Online online() { return online; }
    }
}
