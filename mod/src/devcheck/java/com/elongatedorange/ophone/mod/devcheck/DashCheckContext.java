package com.elongatedorange.ophone.mod.devcheck;

import com.elongatedorange.ophone.core.data.DashStore;
import com.elongatedorange.ophone.core.data.PhotoIndex;
import com.elongatedorange.ophone.core.data.ScoreStore;
import com.elongatedorange.ophone.core.data.Settings;
import com.elongatedorange.ophone.core.maps.MapsStore;
import com.elongatedorange.ophone.core.maps.WorldPos;
import com.elongatedorange.ophone.core.music.MusicPlayer;
import com.elongatedorange.ophone.core.online.Online;
import com.elongatedorange.ophone.core.os.NotificationCenter;
import com.elongatedorange.ophone.core.os.PhoneContext;
import com.elongatedorange.ophone.core.phone.CameraZoom;
import com.elongatedorange.ophone.core.ui.ImageRef;
import java.util.Objects;
import java.util.Optional;
import java.util.function.Consumer;
import java.util.function.Supplier;
import java.util.function.UnaryOperator;

final class DashCheckContext implements PhoneContext {
    private final PhoneContext real;
    private final DashStore dashStore;

    DashCheckContext(PhoneContext real, DashStore dashStore) {
        this.real = Objects.requireNonNull(real, "real");
        this.dashStore = Objects.requireNonNull(dashStore, "dashStore");
    }

    @Override public DashStore dashStore() { return dashStore; }

    @Override public Settings settings() { return real.settings(); }

    @Override public boolean updateSettings(UnaryOperator<Settings> change) { return real.updateSettings(change); }

    @Override public NotificationCenter notifications() { return real.notifications(); }

    @Override public PhotoIndex photos() { return real.photos(); }

    @Override public ScoreStore scores() { return real.scores(); }

    @Override public void play(String soundId) { real.play(soundId); }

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

    @Override public Online online() { return real.online(); }

    @Override public CameraZoom cameraZoom() { return real.cameraZoom(); }
}
