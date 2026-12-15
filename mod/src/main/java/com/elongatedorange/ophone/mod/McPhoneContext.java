package com.elongatedorange.ophone.mod;

import com.elongatedorange.ophone.core.data.LoadOutcome;
import com.elongatedorange.ophone.core.data.PhotoIndex;
import com.elongatedorange.ophone.core.data.DashStore;
import com.elongatedorange.ophone.core.data.ScoreStore;
import com.elongatedorange.ophone.core.data.Settings;
import com.elongatedorange.ophone.core.data.SettingsStore;
import com.elongatedorange.ophone.core.maps.MapsStore;
import com.elongatedorange.ophone.core.maps.WorldKeySecret;
import com.elongatedorange.ophone.core.maps.WorldPos;
import com.elongatedorange.ophone.core.music.MusicPlayer;
import com.elongatedorange.ophone.core.online.OgMedia;
import com.elongatedorange.ophone.core.online.Online;
import com.elongatedorange.ophone.core.os.Notification;
import com.elongatedorange.ophone.core.os.NotificationCenter;
import com.elongatedorange.ophone.core.os.PhoneContext;
import com.elongatedorange.ophone.core.ui.ImageRef;
import com.elongatedorange.ophone.mod.camera.WorldCapture;
import com.elongatedorange.ophone.mod.maps.WorldTracker;
import com.elongatedorange.ophone.mod.music.McMusicOutput;
import com.elongatedorange.ophone.mod.og.McReelPlayer;
import com.elongatedorange.ophone.protocol.Game;
import java.nio.file.Path;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.function.Consumer;
import java.util.function.Supplier;
import java.util.function.UnaryOperator;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.Util;
import net.minecraft.world.attribute.EnvironmentAttributes;
import net.minecraft.world.phys.Vec3;

public final class McPhoneContext implements PhoneContext {
    private final SettingsStore settingsStore;
    private Settings settings;
    private final NotificationCenter notifications;
    private final PhotoIndex photos;
    private final com.elongatedorange.ophone.core.data.ClipIndex clips;
    private WorldCapture.StreamSpec recording;
    private com.elongatedorange.ophone.core.phone.FrameSink recordingFrames;
    private final com.elongatedorange.ophone.mod.camera.GameSoundTap soundTap =
            new com.elongatedorange.ophone.mod.camera.GameSoundTap();
    private final com.elongatedorange.ophone.core.phone.MicCapture voice =
            new com.elongatedorange.ophone.core.phone.MicCapture();
    private final ScoreStore scores;
    private final DashStore dashStore;
    private final MapsStore maps;
    private final WorldTracker worldTracker;
    private final WorldCapture capture;
    private Consumer<String> appOpener = id -> {};
    private Online online;
    private com.elongatedorange.ophone.mod.update.Updates updates;
    private final McMusicOutput musicOutput = new McMusicOutput();
    private MusicPlayer music;
    private final McReelPlayer reelPlayer = new McReelPlayer();
    private OgMedia ogMedia;
    private static final java.util.Set<String> UNKNOWN_SOUNDS = java.util.concurrent.ConcurrentHashMap.newKeySet();

    McPhoneContext(Path dataDir, WorldCapture capture) {
        this.capture = capture;
        this.settingsStore = new SettingsStore(dataDir);
        this.settings = settingsStore.load();
        this.notifications = new NotificationCenter(() -> settings.doNotDisturb());
        this.photos = new PhotoIndex(dataDir.resolve("photos"));
        this.clips = new com.elongatedorange.ophone.core.data.ClipIndex(dataDir.resolve("videos"));
        this.scores = new ScoreStore(dataDir);
        this.dashStore = new DashStore(dataDir);
        this.maps = new MapsStore(dataDir.resolve("maps"));
        this.maps.setLoadProblemListener((worldKey, outcome) -> reportMapsLoad(outcome));
        WorldKeySecret keySecret = new WorldKeySecret(dataDir);
        keySecret.setLoadProblemListener(this::reportMapsKeyLoad);
        this.worldTracker = new WorldTracker(maps, keySecret);
        reportSettingsLoad(settingsStore.lastLoadOutcome());
        reportDashLoad(dashStore);
    }

    void setUpdates(com.elongatedorange.ophone.mod.update.Updates updates) {
        this.updates = updates;
    }

    @Override
    public com.elongatedorange.ophone.core.update.Installable callLibrary() {
        return updates == null ? PhoneContext.super.callLibrary() : updates.callLibrary();
    }

    @Override
    public com.elongatedorange.ophone.core.update.Installable modUpdate() {
        return updates == null ? PhoneContext.super.modUpdate() : updates.modUpdate();
    }

    void setAppOpener(Consumer<String> appOpener) {
        this.appOpener = appOpener;
    }

    void setOnline(Online online) {
        this.online = online;
        this.music = new MusicPlayer(musicOutput, () -> online.calls().phase(), System.nanoTime());
    }

    void setOgMedia(OgMedia ogMedia) {
        this.ogMedia = ogMedia;
    }

    void tickReels(Minecraft mc, boolean phoneAway) {
        reelPlayer.tick(mc, phoneAway);
    }

    @Override
    public McReelPlayer reelPlayer() {
        return reelPlayer;
    }

    @Override
    public Optional<OgMedia> ogMedia() {
        return Optional.ofNullable(ogMedia);
    }

    void tickMusic(Minecraft mc) {
        if (music != null) musicOutput.tick(mc, music);
    }

    public McMusicOutput musicOutput() {
        return musicOutput;
    }

    private void reportSettingsLoad(LoadOutcome outcome) {
        String body = switch (outcome) {
            case RESET_CORRUPT -> "Your settings file was damaged, so settings were reset.";
            case UNREADABLE -> "Your settings could not be read. Changes will not be saved.";
            default -> null;
        };
        if (body != null) {
            OPhoneClient.LOGGER.warn("oPhone settings load outcome: {}", outcome);
            notifications.post(new Notification("settings", "Settings", body, System.currentTimeMillis()));
        }
    }

    private void reportDashLoad(DashStore store) {
        String body = store.loadProblem();
        if (body != null) {
            OPhoneClient.LOGGER.warn("oPhone Minecart Dash save load outcome: {}{}", store.lastLoadOutcome(),
                    store.fromNewerVersion() ? " (written by a newer oPhone)" : "");
            notifications.post(new Notification(Game.DASH.id(), "Minecart Dash", body, System.currentTimeMillis()));
        }
    }

    private void reportMapsLoad(LoadOutcome outcome) {
        String body = outcome == LoadOutcome.RESET_CORRUPT
                ? "This world's waypoints file was damaged, so its waypoints and deaths were reset."
                : "This world's waypoints could not be read. Changes will not be saved.";
        OPhoneClient.LOGGER.warn("oPhone maps load outcome: {}", outcome);
        notifications.post(new Notification("maps", "Maps", body, System.currentTimeMillis()));
    }

    private void reportMapsKeyLoad(LoadOutcome outcome) {
        String body = outcome == LoadOutcome.RESET_CORRUPT
                ? "Your maps key file was damaged, so waypoints saved for servers start again."
                : "Your maps key could not be read or saved. Waypoints for servers will not be kept.";
        OPhoneClient.LOGGER.warn("oPhone maps key load outcome: {}", outcome);
        notifications.post(new Notification("maps", "Maps", body, System.currentTimeMillis()));
    }

    WorldTracker worldTracker() {
        return worldTracker;
    }

    @Override public Settings settings() { return settings; }

    @Override
    public boolean updateSettings(UnaryOperator<Settings> change) {
        settings = change.apply(settings);
        boolean saved = settingsStore.save(settings);
        if (!saved) {
            OPhoneClient.LOGGER.warn("oPhone settings could not be saved");
        }
        return saved;
    }

    @Override public NotificationCenter notifications() { return notifications; }

    @Override public PhotoIndex photos() { return photos; }

    @Override public com.elongatedorange.ophone.core.data.ClipIndex clips() { return clips; }

    @Override
    public boolean startFrames(ImageRef.Feed feed, int width, int height, int fps,
                               com.elongatedorange.ophone.core.phone.FrameSink frames) {
        if (capture.streamSpec() != null) return false;
        recording = new WorldCapture.StreamSpec(feed, width, height, fps);
        recordingFrames = frames;
        soundTap.start(frames);
        return true;
    }

    @Override
    public com.elongatedorange.ophone.core.phone.VoiceSource voice() {
        return voice;
    }

    @Override
    public void stopFrames() {
        WorldCapture.StreamSpec spec = recording;
        recording = null;
        recordingFrames = null;
        soundTap.stop();
        voice.stop();
        if (spec != null && spec.equals(capture.streamSpec())) capture.stopStream();
    }

    public void pumpRecording() {
        WorldCapture.StreamSpec spec = recording;
        com.elongatedorange.ophone.core.phone.FrameSink frames = recordingFrames;
        if (spec == null || frames == null || capture.streamSpec() != null) return;
        try {
            capture.requestStream(spec.feed(), spec.width(), spec.height(), spec.fps(), frames::frame);
        } catch (RuntimeException | LinkageError e) {
            OPhoneClient.LOGGER.error("oPhone: could not start recording", e);
            recording = null;
            recordingFrames = null;
            soundTap.stop();
            voice.stop();
        }
    }

    @Override public ScoreStore scores() { return scores; }

    @Override public DashStore dashStore() { return dashStore; }

    @Override
    public void play(String soundId) {
        playUi(soundId);
    }

    public SoundInstance playUi(String soundId) {
        SimpleSoundInstance sound = soundFor(soundId);
        if (sound == null) {
            if (UNKNOWN_SOUNDS.add(soundId)) OPhoneClient.LOGGER.warn("oPhone sound with no vanilla sound: {}", soundId);
            return null;
        }
        Minecraft.getInstance().getSoundManager().play(sound);
        return sound;
    }

    public static SimpleSoundInstance soundFor(String soundId) {
        return switch (soundId) {
            case "shutter" -> SimpleSoundInstance.forUI(SoundEvents.UI_CARTOGRAPHY_TABLE_TAKE_RESULT, 1.0f);
            case "record_start" -> SimpleSoundInstance.forUI(SoundEvents.NOTE_BLOCK_HAT.value(), 1.4f, 0.5f);
            case "record_stop" -> SimpleSoundInstance.forUI(SoundEvents.NOTE_BLOCK_HAT.value(), 0.9f, 0.5f);
            case "chime" -> SimpleSoundInstance.forUI(SoundEvents.AMETHYST_BLOCK_CHIME, 1.0f);
            case "noteblock" -> SimpleSoundInstance.forUI(SoundEvents.NOTE_BLOCK_HARP, 1.0f);
            case "bell" -> SimpleSoundInstance.forUI(SoundEvents.BELL_BLOCK, 1.0f);
            case "ring_out" -> SimpleSoundInstance.forUI(SoundEvents.NOTE_BLOCK_PLING.value(), 1.0f, 0.15f);
            case "call_connect" -> SimpleSoundInstance.forUI(SoundEvents.NOTE_BLOCK_CHIME.value(), 1.5f, 0.2f);
            case "call_end" -> SimpleSoundInstance.forUI(SoundEvents.NOTE_BLOCK_BASS.value(), 0.8f, 0.25f);
            case "dash.diamond" -> SimpleSoundInstance.forUI(SoundEvents.ITEM_PICKUP, 1.5f, 0.5f);
            case "dash.jump" -> SimpleSoundInstance.forUI(SoundEvents.PLAYER_SMALL_FALL, 1.3f, 0.4f);
            case "dash.land" -> SimpleSoundInstance.forUI(SoundEvents.PLAYER_SMALL_FALL, 0.9f, 0.5f);
            case "dash.slide" -> SimpleSoundInstance.forUI(SoundEvents.PLAYER_ATTACK_SWEEP, 1.2f, 0.35f);
            case "dash.stumble" -> SimpleSoundInstance.forUI(SoundEvents.PLAYER_HURT, 1.0f, 0.6f);
            case "dash.crash" -> SimpleSoundInstance.forUI(SoundEvents.GENERIC_EXPLODE.value(), 1.0f, 0.3f);
            case "dash.caught" -> SimpleSoundInstance.forUI(SoundEvents.ZOMBIE_ATTACK_WOODEN_DOOR, 1.0f, 0.4f);
            case "dash.power.start" -> SimpleSoundInstance.forUI(SoundEvents.BEACON_POWER_SELECT, 1.0f, 0.6f);
            case "dash.power.end" -> SimpleSoundInstance.forUI(SoundEvents.BEACON_DEACTIVATE, 1.0f, 0.6f);
            case "dash.mount" -> SimpleSoundInstance.forUI(SoundEvents.PIG_SADDLE.value(), 1.0f, 0.7f);
            case "dash.thrown" -> SimpleSoundInstance.forUI(SoundEvents.PLAYER_BIG_FALL, 1.0f, 0.7f);
            case "dash.totem" -> SimpleSoundInstance.forUI(SoundEvents.TOTEM_USE, 1.0f, 0.5f);
            case "dash.offer" -> SimpleSoundInstance.forUI(SoundEvents.EXPERIENCE_ORB_PICKUP, 1.0f, 0.6f);
            case "dash.chaser.zombie" -> SimpleSoundInstance.forUI(SoundEvents.ZOMBIE_AMBIENT, 1.0f, 0.6f);
            case "dash.chaser.skeleton" -> SimpleSoundInstance.forUI(SoundEvents.SKELETON_AMBIENT, 1.0f, 0.6f);
            case "dash.chaser.wither" -> SimpleSoundInstance.forUI(SoundEvents.WITHER_AMBIENT, 1.0f, 0.3f);
            case "dash.chaser.creeper" -> SimpleSoundInstance.forUI(SoundEvents.CREEPER_PRIMED, 1.0f, 0.6f);
            case "dash.chaser.enderman" -> SimpleSoundInstance.forUI(SoundEvents.ENDERMAN_AMBIENT, 1.0f, 0.6f);
            case "dash.chaser.warden" -> SimpleSoundInstance.forUI(SoundEvents.WARDEN_ROAR, 1.0f, 0.4f);
            case "dash.biome" -> SimpleSoundInstance.forUI(SoundEvents.NOTE_BLOCK_FLUTE.value(), 1.0f, 0.3f);
            case "dash.portal" -> SimpleSoundInstance.forUI(SoundEvents.PORTAL_TRIGGER, 1.0f, 0.15f);
            default -> null;
        };
    }

    @Override
    public long worldTime() {
        ClientLevel level = Minecraft.getInstance().level;
        return level == null ? 0L : level.getOverworldClockTime();
    }

    @Override
    public boolean raining() {
        ClientLevel level = Minecraft.getInstance().level;
        return level != null && level.isRaining();
    }

    @Override
    public boolean thundering() {
        ClientLevel level = Minecraft.getInstance().level;
        return level != null && level.isThundering();
    }

    @Override
    public int moonPhase() {
        Minecraft mc = Minecraft.getInstance();
        ClientLevel level = mc.level;
        if (level == null) return 0;
        Vec3 pos = mc.player == null ? Vec3.ZERO : mc.player.position();
        return level.environmentAttributes().getValue(EnvironmentAttributes.MOON_PHASE, pos).index();
    }

    @Override
    public void capture(ImageRef.Feed feed, Consumer<Optional<byte[]>> result) {
        capture.capturePng(feed, result);
    }

    @Override
    public <T> void background(Supplier<T> work, Consumer<Optional<T>> then) {
        CompletableFuture<T> future;
        try {
            future = CompletableFuture.supplyAsync(work, Util.ioPool());
        } catch (RuntimeException e) {
            OPhoneClient.LOGGER.error("oPhone: could not start background work", e);
            Minecraft.getInstance().schedule(() -> then.accept(Optional.empty()));
            return;
        }
        future.whenComplete((value, error) -> {
            if (error != null) {
                OPhoneClient.LOGGER.error("oPhone: background work failed", error);
            }
            Optional<T> result = error == null ? Optional.ofNullable(value) : Optional.empty();
            Minecraft.getInstance().schedule(() -> then.accept(result));
        });
    }

    @Override
    public void openApp(String appId) {
        appOpener.accept(appId);
    }

    @Override
    public String playerName() {
        String name = Minecraft.getInstance().getUser().getName();
        return name == null ? "" : name;
    }

    @Override
    public Optional<WorldPos> position() {
        return worldTracker.position();
    }

    @Override
    public MapsStore maps() {
        return maps;
    }

    @Override
    public MusicPlayer music() {
        return music;
    }

    @Override
    public Online online() {
        return online;
    }

    @Override
    public com.elongatedorange.ophone.core.phone.CameraZoom cameraZoom() {
        return OPhoneClient.cameraZoom();
    }
}
