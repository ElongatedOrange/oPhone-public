package com.elongatedorange.ophone.core.music;

import com.elongatedorange.ophone.core.call.Calls;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Deque;
import java.util.List;
import java.util.Optional;
import java.util.Random;
import java.util.function.Supplier;

public final class MusicPlayer {
    static final int END_TICKS = 5;
    private static final int HISTORY_MAX = 64;

    private final MusicOutput out;
    private final Supplier<Calls.Phase> callPhase;
    private final Random random;

    private Track current;
    private boolean playing;
    private boolean held;
    private int silentTicks;
    private boolean shuffle;
    private boolean repeat;
    private final List<String> round = new ArrayList<>();
    private final Deque<String> history = new ArrayDeque<>();

    public MusicPlayer(MusicOutput out, Supplier<Calls.Phase> callPhase, long shuffleSeed) {
        this.out = out;
        this.callPhase = callPhase;
        this.random = new Random(shuffleSeed);
    }

    public List<Track> tracks() {
        List<Track> tracks = out.tracks();
        return tracks == null ? List.of() : tracks;
    }

    public Optional<Track> current() {
        return Optional.ofNullable(current);
    }

    public boolean playing() {
        return playing;
    }

    public boolean audible() {
        return out.audible();
    }

    public void play(String trackId) {
        Track track = find(trackId);
        if (track == null) return;
        choose(track);
        playing = true;
        if (shuffle) newRound(false);
        begin();
    }

    public void toggle() {
        if (playing) {
            stop();
            return;
        }
        if (current == null || find(current.id()) == null) {
            Track first = following(true);
            if (first == null) return;
            choose(first);
        }
        playing = true;
        begin();
    }

    public void stop() {
        if (!playing) return;
        halt();
    }

    public void next() {
        Track next = following(true);
        if (next == null) return;
        choose(next);
        if (playing) begin();
    }

    public void previous() {
        Track previous = null;
        while (previous == null && !history.isEmpty()) {
            previous = find(history.pop());
        }
        if (previous == null) {
            List<Track> tracks = tracks();
            if (tracks.isEmpty()) return;
            int i = indexOf(tracks, current);
            previous = tracks.get(i <= 0 ? tracks.size() - 1 : i - 1);
        }
        current = previous;
        if (playing) begin();
    }

    public boolean shuffle() {
        return shuffle;
    }

    public void setShuffle(boolean on) {
        if (shuffle == on) return;
        shuffle = on;
        round.clear();
        if (on) newRound(false);
    }

    public boolean repeat() {
        return repeat;
    }

    public void setRepeat(boolean on) {
        repeat = on;
    }

    public boolean heldForCall() {
        return playing && held;
    }

    public void soundsReset() {
        if (!playing || held || current == null) return;
        silentTicks = 0;
        if (inCall()) return;
        if (!out.start(current.id())) halt();
    }

    public void tick() {
        if (!playing || current == null) {
            held = false;
            return;
        }
        if (inCall()) {
            if (!held) {
                held = true;
                out.stop();
            }
            return;
        }
        if (held) {
            begin();
            return;
        }
        if (out.active()) {
            silentTicks = 0;
            return;
        }
        if (++silentTicks < END_TICKS) return;
        Track next = following(repeat);
        if (next == null) {
            halt();
            return;
        }
        choose(next);
        begin();
    }

    private void begin() {
        silentTicks = 0;
        if (inCall()) {
            held = true;
            out.stop();
            return;
        }
        held = false;
        if (out.start(current.id())) return;
        Track next = following(repeat);
        if (next != null) {
            choose(next);
            if (out.start(next.id())) return;
        }
        halt();
    }

    private void halt() {
        playing = false;
        held = false;
        out.stop();
    }

    private void choose(Track track) {
        if (current != null && !current.id().equals(track.id())) {
            history.push(current.id());
            if (history.size() > HISTORY_MAX) history.removeLast();
        }
        current = track;
    }

    private Track following(boolean wrap) {
        List<Track> tracks = tracks();
        if (tracks.isEmpty()) return null;
        if (!shuffle || tracks.size() == 1) {
            int i = indexOf(tracks, current) + 1;
            if (i >= tracks.size()) {
                if (!wrap && current != null) return null;
                i = 0;
            }
            return tracks.get(i);
        }
        Track next = fromRound();
        if (next == null && (wrap || current == null)) {
            newRound(true);
            next = fromRound();
        }
        return next;
    }

    private Track fromRound() {
        while (!round.isEmpty()) {
            Track track = find(round.remove(0));
            if (track != null && (current == null || !track.id().equals(current.id()))) return track;
        }
        return null;
    }

    private void newRound(boolean whole) {
        round.clear();
        for (Track track : tracks()) {
            if (whole || current == null || !track.id().equals(current.id())) round.add(track.id());
        }
        Collections.shuffle(round, random);
        if (whole && current != null && round.size() > 1 && round.get(0).equals(current.id())) {
            Collections.swap(round, 0, 1 + random.nextInt(round.size() - 1));
        }
    }

    private Track find(String id) {
        if (id == null) return null;
        for (Track track : tracks()) {
            if (track.id().equals(id)) return track;
        }
        return null;
    }

    private static int indexOf(List<Track> tracks, Track track) {
        if (track == null) return -1;
        for (int i = 0; i < tracks.size(); i++) {
            if (tracks.get(i).id().equals(track.id())) return i;
        }
        return -1;
    }

    private boolean inCall() {
        Calls.Phase phase;
        try {
            phase = callPhase.get();
        } catch (RuntimeException e) {
            return false;
        }
        return phase != null && phase != Calls.Phase.IDLE && phase != Calls.Phase.ENDED;
    }
}
