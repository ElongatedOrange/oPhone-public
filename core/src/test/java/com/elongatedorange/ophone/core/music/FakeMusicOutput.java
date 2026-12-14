package com.elongatedorange.ophone.core.music;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

public final class FakeMusicOutput implements MusicOutput {
    public List<Track> tracks;
    public final List<String> log = new ArrayList<>();
    public final Set<String> failing = new HashSet<>();
    public boolean active;
    public boolean audible = true;

    public FakeMusicOutput(String... ids) {
        List<Track> list = new ArrayList<>();
        for (String id : ids) list.add(new Track(id, "Artist - " + id));
        this.tracks = List.copyOf(list);
    }

    @Override public List<Track> tracks() { return tracks; }

    @Override
    public boolean start(String trackId) {
        log.add("start " + trackId);
        if (failing.contains(trackId)) return false;
        active = true;
        return true;
    }

    @Override
    public void stop() {
        log.add("stop");
        active = false;
    }

    @Override public boolean active() { return active; }

    @Override public boolean audible() { return audible; }

    public List<String> started() {
        List<String> out = new ArrayList<>();
        for (String line : log) {
            if (line.startsWith("start ")) out.add(line.substring(6));
        }
        return out;
    }
}
