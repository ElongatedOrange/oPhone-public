package com.elongatedorange.ophone.core.music;

import java.util.List;

public interface MusicOutput {
    List<Track> tracks();

    boolean start(String trackId);

    void stop();

    boolean active();

    boolean audible();
}
