package com.elongatedorange.ophone.core.call;

import java.nio.ByteBuffer;
import java.util.List;
import java.util.UUID;

public interface MediaEngine extends AutoCloseable {
    boolean available();

    List<AudioDevice> microphones();

    List<AudioDevice> speakers();

    void selectMicrophone(String idOrNull);

    void selectSpeaker(String idOrNull);

    void setVolume(float zeroToOne);

    PeerLink open(UUID peer, RelayConfig relay, boolean offerer, boolean video, PeerLink.Listener listener);

    void setMicMuted(boolean muted);

    default void setSilenced(boolean everyone, java.util.Set<UUID> peers) {
    }

    void setCamera(VideoPreset presetOrNull);

    void pushFrame(ByteBuffer rgba, int width, int height);

    @Override
    void close();
}
