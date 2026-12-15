package com.elongatedorange.ophone.core.testing;

import com.elongatedorange.ophone.core.data.PhotoIndex;
import com.elongatedorange.ophone.core.data.ScoreStore;
import com.elongatedorange.ophone.core.data.Settings;
import com.elongatedorange.ophone.core.maps.MapsStore;
import com.elongatedorange.ophone.core.maps.WorldPos;
import com.elongatedorange.ophone.core.music.MusicOutput;
import com.elongatedorange.ophone.core.music.MusicPlayer;
import com.elongatedorange.ophone.core.music.Track;
import com.elongatedorange.ophone.core.online.OgMedia;
import com.elongatedorange.ophone.core.online.Online;
import com.elongatedorange.ophone.core.online.OnlineClient;
import com.elongatedorange.ophone.core.online.OnlineGate;
import com.elongatedorange.ophone.core.online.SessionProver;
import com.elongatedorange.ophone.core.online.Transport;
import com.elongatedorange.ophone.core.os.NotificationCenter;
import com.elongatedorange.ophone.core.os.PhoneContext;
import com.elongatedorange.ophone.core.phone.ReelPlayer;
import com.elongatedorange.ophone.core.ui.ImageRef;
import java.net.URI;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Consumer;
import java.util.function.Supplier;
import java.util.function.UnaryOperator;

public class FakePhoneContext implements PhoneContext {
    public Settings settings = Settings.defaults();
    public final List<String> played = new ArrayList<>();
    public final List<String> openedApps = new ArrayList<>();
    public final List<ImageRef.Feed> capturedFeeds = new ArrayList<>();
    public Optional<byte[]> captureResult = Optional.empty();
    public boolean deferred;
    public boolean saveSucceeds = true;
    public Error backgroundError;
    public long worldTime;
    public boolean raining;
    public boolean thundering;
    public int moonPhase;
    public String playerName = "Player";
    public Optional<WorldPos> position = Optional.empty();
    public Online online;
    public MusicPlayer music = new MusicPlayer(new MusicOutput() {
        @Override public List<Track> tracks() { return List.of(); }
        @Override public boolean start(String trackId) { return false; }
        @Override public void stop() { }
        @Override public boolean active() { return false; }
        @Override public boolean audible() { return true; }
    }, () -> null, 0L);

    private final List<Runnable> pending = new ArrayList<>();
    private final NotificationCenter notifications = new NotificationCenter(() -> settings.doNotDisturb());
    private final PhotoIndex photos;
    private final com.elongatedorange.ophone.core.data.ClipIndex clips;
    public boolean framesAvailable = true;
    public com.elongatedorange.ophone.core.phone.FrameSink frameSink;
    public long nanos;
    private final ScoreStore scores;
    private final MapsStore maps;
    private final Path dir;

    public static final class FakeReelPlayer implements ReelPlayer {
        public Path playedPath;
        public float soundVolume;
        public String musicTrack;
        public int musicStartMillis;
        public float musicVolume;
        public int plays;
        public boolean paused;
        public boolean muted;
        public int stopped;
        public long position;
        public int fromMillis;
        public int toMillis;
        public final List<Track> tracks = new ArrayList<>();

        @Override
        public void play(Path reel, int fromMillis, int toMillis, float soundVolume, String musicTrack,
                         int musicStartMillis, float musicVolume) {
            this.fromMillis = fromMillis;
            this.toMillis = toMillis;
            play(reel, soundVolume, musicTrack, musicStartMillis, musicVolume);
        }

        @Override
        public void play(Path reel, float soundVolume, String musicTrack, int musicStartMillis, float musicVolume) {
            plays++;
            playedPath = reel;
            this.soundVolume = soundVolume;
            this.musicTrack = musicTrack;
            this.musicStartMillis = musicStartMillis;
            this.musicVolume = musicVolume;
            paused = false;
        }

        @Override public void pause(boolean paused) { this.paused = paused; }

        @Override public void mute(boolean muted) { this.muted = muted; }

        @Override public void stop() { stopped++; }

        @Override public long positionMillis() { return position; }

        @Override public List<Track> musicTracks() { return List.copyOf(tracks); }
    }

    public static final class FakeOgHttp implements OgMedia.Http {
        public final List<String> requested = new ArrayList<>();
        public final List<String> uploaded = new ArrayList<>();
        public final Map<String, byte[]> served = new LinkedHashMap<>();
        public int uploadStatus = 200;
        private final Map<String, Consumer<OgMedia.Answer>> waiting = new LinkedHashMap<>();

        @Override
        public void get(String path, String token, Consumer<OgMedia.Answer> done) {
            requested.add(path);
            if (served.containsKey(path)) {
                done.accept(OgMedia.Answer.of(served.get(path)));
            } else {
                waiting.put(path, done);
            }
        }

        @Override
        public void put(String path, String token, byte[] body, Consumer<Integer> status) {
            uploaded.add(path);
            status.accept(uploadStatus);
        }

        public void answer(String path, byte[] bytes) {
            Consumer<OgMedia.Answer> done = waiting.remove(path);
            if (done != null) done.accept(OgMedia.Answer.of(bytes));
        }
    }

    public final FakeReelPlayer reelPlayer = new FakeReelPlayer();
    public static final java.util.UUID OG_ACCOUNT = java.util.UUID.fromString("00000000-0000-0000-0000-00000000000a");

    public final FakeOgHttp ogHttp = new FakeOgHttp();
    public Optional<String> ogToken = Optional.of("token");
    public long ogNow = 1_000_000L;
    public final OgMedia ogMedia;

    public FakePhoneContext(Path dir) {
        this.ogMedia = new OgMedia(ogHttp, () -> ogToken, dir, () -> ogNow);
        this.ogMedia.bind(OG_ACCOUNT);
        this.photos = new PhotoIndex(dir.resolve("photos"));
        this.clips = new com.elongatedorange.ophone.core.data.ClipIndex(dir.resolve("clips"));
        this.scores = new ScoreStore(dir);
        this.maps = new MapsStore(dir.resolve("maps"));
        this.dir = dir;
    }

    @Override public Settings settings() { return settings; }

    @Override
    public boolean updateSettings(UnaryOperator<Settings> change) {
        settings = change.apply(settings);
        return saveSucceeds;
    }

    @Override public NotificationCenter notifications() { return notifications; }

    @Override public PhotoIndex photos() { return photos; }

    @Override public com.elongatedorange.ophone.core.data.ClipIndex clips() { return clips; }

    @Override
    public boolean startFrames(ImageRef.Feed feed, int width, int height, int fps,
                               com.elongatedorange.ophone.core.phone.FrameSink frames) {
        if (!framesAvailable) return false;
        frameSink = frames;
        return true;
    }

    @Override public void stopFrames() { frameSink = null; }

    public static final class FakeVoice implements com.elongatedorange.ophone.core.phone.VoiceSource {
        public boolean available = true;
        public int starts;
        public int stops;
        public String device;
        public com.elongatedorange.ophone.core.phone.VoiceMixer mixer;

        @Override
        public boolean start(String preferredDevice, com.elongatedorange.ophone.core.phone.VoiceMixer to) {
            starts++;
            device = preferredDevice;
            if (!available) return false;
            mixer = to;
            return true;
        }

        @Override
        public void stop() {
            stops++;
            mixer = null;
        }
    }

    public final FakeVoice voice = new FakeVoice();

    @Override public com.elongatedorange.ophone.core.phone.VoiceSource voice() { return voice; }

    @Override public long nanoTime() { return nanos; }

    @Override public ReelPlayer reelPlayer() { return reelPlayer; }

    @Override public Optional<OgMedia> ogMedia() { return Optional.of(ogMedia); }

    @Override public ScoreStore scores() { return scores; }

    @Override public void play(String soundId) { played.add(soundId); }

    @Override public long worldTime() { return worldTime; }

    @Override public boolean raining() { return raining; }

    @Override public boolean thundering() { return thundering; }

    @Override public int moonPhase() { return moonPhase; }

    @Override
    public void capture(ImageRef.Feed feed, Consumer<Optional<byte[]>> result) {
        capturedFeeds.add(feed);
        Optional<byte[]> value = captureResult;
        run(() -> result.accept(value));
    }

    @Override
    public <T> void background(Supplier<T> work, Consumer<Optional<T>> then) {
        run(() -> {
            Optional<T> value;
            try {
                if (backgroundError != null) throw backgroundError;
                value = Optional.ofNullable(work.get());
            } catch (Throwable t) {
                value = Optional.empty();
            }
            Optional<T> result = value;
            run(() -> then.accept(result));
        });
    }

    @Override public void openApp(String appId) { openedApps.add(appId); }

    @Override public String playerName() { return playerName; }

    @Override public Optional<WorldPos> position() { return position; }

    @Override public MapsStore maps() { return maps; }

    @Override public MusicPlayer music() { return music; }

    public final com.elongatedorange.ophone.core.phone.CameraZoom zoom = new com.elongatedorange.ophone.core.phone.CameraZoom();

    @Override
    public com.elongatedorange.ophone.core.phone.CameraZoom cameraZoom() {
        return zoom;
    }

    @Override
    public Online online() {
        if (online == null) {
            Transport silent = new Transport() {
                @Override public void connect(URI uri, Listener l) { }
                @Override public void send(String text) { }
                @Override public void close() { }
            };
            SessionProver prover = new SessionProver() {
                @Override public String username() { return "Player"; }
                @Override public void prove(String serverId, Consumer<Boolean> done) { done.accept(false); }
            };
            Supplier<OnlineGate> gate =
                    () -> OnlineGate.evaluate(true, true, true, false, settings.onlineConsent());
            OnlineClient client = new OnlineClient(silent, prover, URI.create("ws://localhost:8787/ws"), "0.2.0",
                    Runnable::run, gate);
            online = new Online(client, gate, dir.resolve("accounts"), photos, notifications, this::updateSettings,
                    () -> 0L, this::background, this::settings, () -> null, scores, this::playerName,
                    this::position);
            online.setClips(clips);
        }
        return online;
    }

    public void runPending() {
        while (!pending.isEmpty()) {
            pending.remove(0).run();
        }
    }

    private void run(Runnable step) {
        if (deferred) {
            pending.add(step);
        } else {
            step.run();
        }
    }
}
