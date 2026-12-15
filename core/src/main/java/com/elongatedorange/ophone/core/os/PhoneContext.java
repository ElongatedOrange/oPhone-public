package com.elongatedorange.ophone.core.os;

import com.elongatedorange.ophone.core.data.DashStore;
import com.elongatedorange.ophone.core.data.ClipIndex;
import com.elongatedorange.ophone.core.data.PhotoIndex;
import com.elongatedorange.ophone.core.data.ScoreStore;
import com.elongatedorange.ophone.core.data.Settings;
import com.elongatedorange.ophone.core.maps.MapsStore;
import com.elongatedorange.ophone.core.maps.WorldPos;
import com.elongatedorange.ophone.core.music.MusicPlayer;
import com.elongatedorange.ophone.core.online.OgMedia;
import com.elongatedorange.ophone.core.online.Online;
import com.elongatedorange.ophone.core.phone.CameraZoom;
import com.elongatedorange.ophone.core.phone.FrameSink;
import com.elongatedorange.ophone.core.phone.ReelPlayer;
import com.elongatedorange.ophone.core.phone.VoiceSource;
import com.elongatedorange.ophone.core.ui.ImageRef;
import com.elongatedorange.ophone.core.update.Installable;
import java.util.Optional;
import java.util.function.Consumer;
import java.util.function.Supplier;
import java.util.function.UnaryOperator;

public interface PhoneContext {
    Settings settings();

    boolean updateSettings(UnaryOperator<Settings> change);

    NotificationCenter notifications();

    PhotoIndex photos();

    ScoreStore scores();

    void play(String soundId);

    long worldTime();

    boolean raining();

    boolean thundering();

    int moonPhase();

    void capture(ImageRef.Feed feed, Consumer<Optional<byte[]>> result);

    <T> void background(Supplier<T> work, Consumer<Optional<T>> then);

    void openApp(String appId);

    String playerName();

    Optional<WorldPos> position();

    MapsStore maps();

    MusicPlayer music();

    Online online();

    default ClipIndex clips() {
        return ClipIndex.none();
    }

    default boolean startFrames(ImageRef.Feed feed, int width, int height, int fps, FrameSink frames) {
        return false;
    }

    default void stopFrames() {
    }

    default VoiceSource voice() {
        return VoiceSource.NONE;
    }

    default long nanoTime() {
        return System.nanoTime();
    }

    default CameraZoom cameraZoom() {
        return CameraZoom.FIXED;
    }

    default DashStore dashStore() {
        return DashStore.inMemory();
    }

    default Installable callLibrary() {
        return Installable.installed("");
    }

    default Installable modUpdate() {
        return Installable.unsupported("");
    }

    default ReelPlayer reelPlayer() {
        return ReelPlayer.NONE;
    }

    default Optional<OgMedia> ogMedia() {
        return Optional.empty();
    }
}
