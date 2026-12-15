package com.elongatedorange.ophone.core.phone;

import java.nio.file.Path;
import java.util.List;

public interface ReelPlayer {
    void play(Path reel, float soundVolume, String musicTrack, int musicStartMillis, float musicVolume);

    default void play(Path reel, int fromMillis, int toMillis, float soundVolume, String musicTrack,
                      int musicStartMillis, float musicVolume) {
        play(reel, soundVolume, musicTrack, musicStartMillis, musicVolume);
    }

    void pause(boolean paused);

    void mute(boolean muted);

    void stop();

    long positionMillis();

    List<Track> musicTracks();

    record Track(String id, String title, int millis) {
        public int startWithin(int startMillis) {
            return startMillis < 0 || millis > 0 && startMillis >= millis ? 0 : startMillis;
        }
    }

    ReelPlayer NONE = new ReelPlayer() {
        @Override
        public void play(Path reel, float soundVolume, String musicTrack, int musicStartMillis, float musicVolume) {
        }

        @Override
        public void pause(boolean paused) {
        }

        @Override
        public void mute(boolean muted) {
        }

        @Override
        public void stop() {
        }

        @Override
        public long positionMillis() {
            return 0L;
        }

        @Override
        public List<Track> musicTracks() {
            return List.of();
        }
    };
}
