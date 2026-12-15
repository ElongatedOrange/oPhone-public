package com.elongatedorange.ophone.mod;

import com.elongatedorange.ophone.core.apps.CallApp;
import com.elongatedorange.ophone.core.apps.CameraApp;
import com.elongatedorange.ophone.core.apps.ClockApp;
import com.elongatedorange.ophone.core.apps.ContactsApp;
import com.elongatedorange.ophone.core.apps.MapsApp;
import com.elongatedorange.ophone.core.apps.MessagesApp;
import com.elongatedorange.ophone.core.apps.MusicApp;
import com.elongatedorange.ophone.core.apps.PhotosApp;
import com.elongatedorange.ophone.core.apps.SettingsApp;
import com.elongatedorange.ophone.core.apps.call.AudioChoices;
import com.elongatedorange.ophone.core.data.Settings;
import com.elongatedorange.ophone.core.games.SoloGames;
import com.elongatedorange.ophone.core.games.dash.DashLoadout;
import com.elongatedorange.ophone.core.games.dash.Mount;
import com.elongatedorange.ophone.core.input.FocusGuard;
import com.elongatedorange.ophone.core.input.PointerMapper;
import com.elongatedorange.ophone.core.online.JdkWsTransport;
import com.elongatedorange.ophone.core.online.OgHttp;
import com.elongatedorange.ophone.core.online.OgMedia;
import com.elongatedorange.ophone.core.online.Online;
import com.elongatedorange.ophone.core.online.OnlineClient;
import com.elongatedorange.ophone.core.online.OnlineConfig;
import com.elongatedorange.ophone.core.online.OnlineGate;
import com.elongatedorange.ophone.core.online.PeerPhoneAnimator;
import com.elongatedorange.ophone.core.os.App;
import com.elongatedorange.ophone.core.os.DistinctFailures;
import com.elongatedorange.ophone.core.os.PhoneOS;
import com.elongatedorange.ophone.core.os.PhoneSession;
import com.elongatedorange.ophone.core.phone.DamageWatch;
import com.elongatedorange.ophone.core.phone.PhoneController;
import com.elongatedorange.ophone.core.phone.PhoneState;
import com.elongatedorange.ophone.mod.call.CallMedia;
import com.elongatedorange.ophone.mod.update.Updates;
import com.elongatedorange.ophone.mod.call.CallSounds;
import com.elongatedorange.ophone.mod.call.IncomingCallHud;
import com.elongatedorange.ophone.mod.call.OnCallHud;
import com.elongatedorange.ophone.mod.call.VideoCapture;
import com.elongatedorange.ophone.mod.camera.WorldCapture;
import com.elongatedorange.ophone.mod.input.FocusInput;
import com.elongatedorange.ophone.mod.maps.LiveShareHud;
import com.elongatedorange.ophone.mod.maps.SurfaceMap;
import com.elongatedorange.ophone.mod.online.LoggingTransport;
import com.elongatedorange.ophone.mod.online.McAccountInfo;
import com.elongatedorange.ophone.mod.online.McSessionProver;
import com.elongatedorange.ophone.mod.online.PresenceLink;
import com.elongatedorange.ophone.mod.render.CallVideoTextures;
import com.elongatedorange.ophone.mod.render.HandRenderer;
import com.elongatedorange.ophone.mod.render.PhotoTextures;
import com.elongatedorange.ophone.mod.render.ScreenTarget;
import java.net.URI;
import java.nio.file.Path;
import java.time.Clock;
import java.util.ArrayList;
import java.util.List;
import java.util.ServiceLoader;
import java.util.Set;
import java.util.function.Supplier;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientLifecycleEvents;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.hud.VanillaHudElements;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public class OPhoneClient implements ClientModInitializer {
    public static final String MOD_ID = "ophone";
    public static final Logger LOGGER = LoggerFactory.getLogger(MOD_ID);

    private static PhoneSession session;
    private static PointerMapper pointer;
    private static FocusInput focusInput;
    private static McPhoneContext context;
    private static final DamageWatch damageWatch = new DamageWatch();
    private static final ScreenTarget screenTarget = new ScreenTarget();
    private static final com.elongatedorange.ophone.core.phone.CameraZoom cameraZoom = new com.elongatedorange.ophone.core.phone.CameraZoom();
    private static final WorldCapture worldCapture = new WorldCapture();
    private static PhotoTextures photoTextures;
    private static com.elongatedorange.ophone.mod.render.ClipTextures clipTextures;
    private static com.elongatedorange.ophone.mod.render.ClipTextures reelTextures;
    private static com.elongatedorange.ophone.mod.render.ClipTextures draftTextures;
    private static OgMedia ogMedia;
    private static final long REEL_UNSEEN_NANOS = 2_000_000_000L;
    private static final DistinctFailures appFailures = new DistinctFailures();
    private static Online online;
    private static McAccountInfo accountInfo;
    private static PresenceLink presence;
    private static final CallMedia callMedia = new CallMedia();
    private static Updates updates;
    private static final VideoCapture videoCapture = new VideoCapture(worldCapture, callMedia, () -> online.calls());
    private static final AudioChoices audioChoices = new AudioChoices();
    private static final CallVideoTextures callVideoTextures = new CallVideoTextures();
    private static final SurfaceMap surfaceMap = new SurfaceMap();
    private static CallSounds callSounds;

    public static PhoneController controller() { return session.controller(); }

    public static PhoneOS os() { return session.os(); }

    public static PointerMapper pointer() { return pointer; }

    public static FocusInput focusInput() { return focusInput; }

    public static Settings settings() { return context.settings(); }

    public static ScreenTarget screenTarget() { return screenTarget; }

    public static WorldCapture worldCapture() { return worldCapture; }

    public static com.elongatedorange.ophone.core.phone.CameraZoom cameraZoom() { return cameraZoom; }

    public static VideoCapture videoCapture() { return videoCapture; }

    public static PhotoTextures photoTextures() { return photoTextures; }

    public static com.elongatedorange.ophone.mod.render.ClipTextures clipTextures() { return clipTextures; }

    public static com.elongatedorange.ophone.mod.render.ClipTextures reelTextures() { return reelTextures; }

    public static com.elongatedorange.ophone.mod.render.ClipTextures draftTextures() { return draftTextures; }

    public static OgMedia ogMedia() { return ogMedia; }

    public static CallVideoTextures callVideoTextures() { return callVideoTextures; }

    public static SurfaceMap surfaceMap() { return surfaceMap; }

    public static PhoneSession session() { return session; }

    public static McPhoneContext context() { return context; }

    public static PeerPhoneAnimator peerAnimator() { return presence.animator(); }

    private static java.util.Optional<Path> clipFile(String id) {
        if (!id.startsWith(MESSAGE_CLIP)) {
            return context.clips().path(id);
        }
        int slash = id.indexOf('/');
        if (slash < 0) {
            return java.util.Optional.empty();
        }
        try {
            java.util.UUID peer = java.util.UUID.fromString(id.substring(MESSAGE_CLIP.length(), slash));
            return online.messages().flatMap(store -> store.videoPath(peer, id.substring(slash + 1)));
        } catch (IllegalArgumentException e) {
            return java.util.Optional.empty();
        }
    }

    private static final String MESSAGE_CLIP = "msg:";

    @Override
    public void onInitializeClient() {
        Path dataDir = FabricLoader.getInstance().getGameDir().resolve(MOD_ID);
        context = new McPhoneContext(dataDir, worldCapture);
        updates = Updates.create(FabricLoader.getInstance().getGameDir(), dataDir);
        context.setUpdates(updates);
        online = createOnline(dataDir);
        context.setOnline(online);
        online.calls().setVideoSink(callVideoTextures);
        videoCapture.registerReloadListener();
        online.setClips(context.clips());
        clipTextures = new com.elongatedorange.ophone.mod.render.ClipTextures(OPhoneClient::clipFile);
        draftTextures = new com.elongatedorange.ophone.mod.render.ClipTextures(OPhoneClient::clipFile, false);
        context.clips().setDeleteListener(id -> Minecraft.getInstance().schedule(() -> {
            clipTextures.release(id);
            draftTextures.release(id);
            photoTextures.release(id);
        }));
        reelTextures = new com.elongatedorange.ophone.mod.render.ClipTextures(ogMedia::reelFile, false);
        photoTextures = new PhotoTextures(id -> context.photos().path(id).or(() -> context.clips().poster(id)),
                (peer, file) -> online.messages().flatMap(store -> store.photoPath(peer, file)),
                ogMedia::thumbFile, ogMedia::photoFile);
        context.photos().setDeleteListener(id -> Minecraft.getInstance().schedule(() -> photoTextures.release(id)));
        Clock clock = Clock.systemDefaultZone();
        MapsApp maps = new MapsApp(clock);
        MessagesApp messages = new MessagesApp(clock, context::openApp, (dimension, x, z) -> {
            maps.showPoint(dimension, x, z);
            context.openApp(MapsApp.ID);
        });
        CallApp calls = new CallApp(clock, context::openApp);
        messages.setCaller((who, video) -> calls.call(online, who, video));
        List<App> apps = new ArrayList<>(List.of(messages, calls, new CameraApp(clock),
                new PhotosApp(clock, messages::openThread), new SettingsApp(clock, callMedia::engine),
                new ContactsApp(messages::openThread, who -> calls.call(online, List.of(who)),
                        who -> calls.call(online, List.of(who), true))));
        apps.add(maps);
        apps.add(new ClockApp(clock));
        apps.add(new MusicApp());
        apps.add(new com.elongatedorange.ophone.core.apps.NotesApp(
                new com.elongatedorange.ophone.core.data.NoteStore(dataDir.resolve("notes")), clock));
        apps.add(new com.elongatedorange.ophone.core.apps.CalculatorApp());
        com.elongatedorange.ophone.core.apps.og.OrangeGramApp orangeGram =
                new com.elongatedorange.ophone.core.apps.og.OrangeGramApp(clock);
        apps.add(orangeGram);
        orangeGram.attach(online, context.notifications());
        messages.setPostOpener(postId -> {
            context.openApp(com.elongatedorange.ophone.core.apps.og.OrangeGramApp.ID);
            orangeGram.openTarget(com.elongatedorange.ophone.core.apps.og.OrangeGramApp.POST_TARGET + postId);
        });
        boolean devLoadout = Boolean.getBoolean("ophone.dashFull") || System.getProperty("ophone.devDashCheck") != null;
        apps.addAll(devLoadout ? SoloGames.all(devDashLoadout()) : SoloGames.all());
        PhoneOS os = new PhoneOS(context, apps,
                Set.of(MessagesApp.ID, CallApp.ID, CameraApp.ID, SettingsApp.ID), clock);
        context.setAppOpener(os::openApp);
        orangeGram.setLeave(os::back);
        com.elongatedorange.ophone.core.ui.Motion.enable(System::nanoTime);
        os.setFailureReporter(OPhoneClient::reportAppFailure);
        session = new PhoneSession(new PhoneController(), os);
        os.setCallPhase(() -> online.calls().phase());
        session.setAnswerCall(() -> online.calls().answer());
        session.setRaiseAnswers(() -> true);
        callSounds = new CallSounds(context);
        pointer = new PointerMapper();
        focusInput = new FocusInput(session, pointer);

        Keybinds.register();
        ClientLifecycleEvents.CLIENT_STARTED.register(OPhoneClient::checkKeybindDefaults);
        ClientTickEvents.START_CLIENT_TICK.register(mc -> focusInput.syncHeldKeys());
        ClientTickEvents.END_CLIENT_TICK.register(mc -> context.tickMusic(mc));
        ClientTickEvents.END_CLIENT_TICK.register(OPhoneClient::endTick);
        HandRenderer.registerLayer();
        IncomingCallHud.register(() -> session, () -> online.calls());
        OnCallHud.register(() -> session, () -> online.calls());
        LiveShareHud.register(() -> session, () -> online);
        HudElementRegistry.replaceElement(VanillaHudElements.CROSSHAIR, crosshair -> (graphics, delta) -> {
            if (session.controller().state() != PhoneState.FOCUSED) crosshair.extractRenderState(graphics, delta);
        });
        ClientLifecycleEvents.CLIENT_STOPPING.register(mc -> {
            try {
                session.os().shutdown();
            } catch (Throwable t) {
                LOGGER.debug("oPhone: could not close the open app while stopping", t);
            }
            try {
                online.calls().quit();
            } catch (Throwable t) {
                LOGGER.debug("oPhone: could not hang up while stopping", t);
            }
            screenTarget.close();
            worldCapture.close();
            context.reelPlayer().stop();
            photoTextures.close();
            clipTextures.close();
            reelTextures.close();
            draftTextures.close();
            callVideoTextures.close();
            surfaceMap.close();
            callMedia.close();
        });
        if (FabricLoader.getInstance().isDevelopmentEnvironment()) {
            screenTarget.requestDebugDump(FabricLoader.getInstance().getGameDir().resolve("ophone-debug").resolve("screen.png"));
            ServiceLoader.load(DevCheck.class).forEach(DevCheck::register);
        }
        LOGGER.info("oPhone loaded");
    }

    private static void endTick(Minecraft mc) {
        while (Keybinds.raise().consumeClick()) {
            session.raiseKey();
        }
        while (Keybinds.focus().consumeClick()) {
            session.toggleFocus();
        }

        session.levelSeen(mc.level);
        if (mc.level == null) {
            focusInput.reset();
        }

        LocalPlayer player = mc.player;
        if (FocusGuard.shouldSuspend(mc.gui.screen() != null, player != null && player.isAlive(), mc.level != null,
                phoneHidden(mc))) {
            session.suspendFocus();
        }

        boolean damaged = player != null
                ? damageWatch.update(player, player.getHealth(), player.hurtTime)
                : damageWatch.update(null, 0f, 0);
        if (damaged && context.settings().lowerOnDamage() && controller().state() != PhoneState.AWAY) {
            session.forceAway();
        }

        context.worldTracker().tick(mc);
        surfaceMap.tick(mc, context.worldTracker().position());
        focusInput.sendPointer();
        session.tick();
        focusInput.tick();
        worldCapture.tick();
        context.tickReels(mc, controller().state() == PhoneState.AWAY);
        reelTextures.releaseUnseenFor(REEL_UNSEEN_NANOS);
        draftTextures.releaseUnseenFor(REEL_UNSEEN_NANOS);
        updates.tick(context.settings().onlineConsent(), context.notifications());
        callMedia.tick(context.settings().onlineConsent(), updates.callLibraryReady());
        audioChoices.tick(callMedia.engine(), context.settings());
        online.calls().setPhoneAway(controller().state() == PhoneState.AWAY);
        online.calls().setInWorld(mc.level != null);
        if (accountInfo.ready()) {
            online.tick();
        }
        callSounds.tick(online.calls().phase());
        presence.tick(mc, accountInfo.ready(), controller().state(), session.os().foregroundCategory(),
                context.settings());
    }

    private static Online createOnline(Path dataDir) {
        FabricLoader loader = FabricLoader.getInstance();
        boolean dev = loader.isDevelopmentEnvironment();
        McAccountInfo account = new McAccountInfo(dev);
        accountInfo = account;
        Supplier<OnlineGate> gate = () -> account.ready()
                ? OnlineGate.evaluate(account.onlineAccount(), account.multiplayerAllowed(), account.chatAllowed(),
                        account.banned(), context.settings().onlineConsent())
                : OnlineGate.checking();
        URI uri = OnlineConfig.resolve(System.getProperty("ophone.server"), dataDir.resolve("server.txt"), dev,
                LOGGER::warn);
        String modVersion = loader.getModContainer(MOD_ID)
                .map(mod -> mod.getMetadata().getVersion().getFriendlyString())
                .orElseThrow();
        OnlineClient client = new OnlineClient(new LoggingTransport(new JdkWsTransport()),
                new McSessionProver(context, dev), uri, modVersion, task -> Minecraft.getInstance().schedule(task), gate);
        client.onStatus(status -> LOGGER.info("oPhone online status: {}", status));
        presence = new PresenceLink(client, gate);
        LOGGER.info("oPhone control server: {}", uri);
        Online made = new Online(client, gate, dataDir.resolve("accounts"), context.photos(),
                context.notifications(), context::updateSettings, System::currentTimeMillis, context::background,
                context::settings, callMedia::engine, context.scores(), context::playerName, context::position);
        OgHttp ogHttp = new OgHttp(client.endpoint());
        ogMedia = new OgMedia(ogHttp, client::sessionToken, dataDir, System::currentTimeMillis);
        made.og().uploadThrough(ogHttp);
        made.setOgMedia(ogMedia);
        context.setOgMedia(ogMedia);
        return made;
    }

    public static boolean phoneHidden(Minecraft mc) {
        LocalPlayer player = mc.player;
        return player != null
                && FocusGuard.phoneHidden(mc.gui.hud.isHidden(), player.isSpectator(), mc.getCameraEntity() == player);
    }

    public static boolean phoneNotDrawn(Minecraft mc) {
        LocalPlayer player = mc.player;
        return player != null && FocusGuard.phoneHidden(false, player.isSpectator(), mc.getCameraEntity() == player);
    }

    private static void reportAppFailure(String what, Throwable failure) {
        if (appFailures.firstTime(failure)) {
            LOGGER.error("oPhone: {} failed; the app was closed if it was open. Repeats of this failure are not logged",
                    what, failure);
            if (appFailures.full()) {
                LOGGER.error("oPhone: {} distinct app failures logged; further ones are not", DistinctFailures.LIMIT);
            }
        }
    }

    private static java.util.function.Supplier<DashLoadout> devDashLoadout() {
        DashLoadout full = DashLoadout.FULL;
        String named = System.getProperty("ophone.dashMount");
        if (named == null || named.isBlank()) return () -> full;
        Mount mount;
        try {
            mount = Mount.valueOf(named.trim().toUpperCase(java.util.Locale.ROOT));
        } catch (IllegalArgumentException e) {
            LOGGER.warn("oPhone: no dash mount {}; riding the {}", named, full.mount());
            return () -> full;
        }
        DashLoadout withMount = new DashLoadout(full.levels(), full.saddles(), full.totems(), mount, full.chaser());
        LOGGER.info("oPhone: dev dash runs start with the full loadout on the {}", mount);
        return () -> withMount;
    }

    private static void checkKeybindDefaults(Minecraft mc) {
        List<String> clashes = Keybinds.defaultClashes(mc.options.keyMappings);
        if (clashes.isEmpty()) {
            LOGGER.info("oPhone keybind defaults clash with no other mapping");
        } else {
            LOGGER.warn("oPhone keybind defaults clash with: {}", clashes);
        }
    }
}
