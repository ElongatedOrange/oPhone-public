package com.elongatedorange.ophone.core.call;

import com.elongatedorange.ophone.protocol.IceRules;
import com.elongatedorange.ophone.protocol.S2C;
import com.elongatedorange.ophone.protocol.SignalKind;
import java.nio.ByteBuffer;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.LongSupplier;

final class CallLinks {
    interface Events {
        void signal(UUID peer, SignalKind kind, String data);

        void linkState(UUID peer, PeerLink.State state);

        default CallSecurity.Verdict check(S2C.CallSignal signal) {
            return CallSecurity.Verdict.PLAIN;
        }

        default void refused(UUID peer) {}

        default boolean held(UUID peer) {
            return false;
        }
    }

    static final int CONNECTING_TICKS = 30 * Calls.TICKS_PER_SECOND;
    static final int MAX_GIVE_UPS = 2;

    private static final class Entry {
        final UUID peer;
        PeerLink link;
        PeerLink.State state = PeerLink.State.CONNECTING;
        long connectingSince;
        CallSecurity.Verdict verdict;

        Entry(UUID peer) {
            this.peer = peer;
        }
    }

    private final Map<UUID, Entry> links = new LinkedHashMap<>();
    private final Map<UUID, Integer> givenUp = new HashMap<>();
    private boolean retry;
    private final LongSupplier ticks;
    private final Events events;
    private VideoSink videoSink;
    private final Set<UUID> videoOff = new HashSet<>();

    CallLinks(LongSupplier ticks, Events events) {
        this.ticks = ticks;
        this.events = events;
    }

    static boolean offerer(UUID self, UUID other) {
        int c = Long.compareUnsigned(self.getMostSignificantBits(), other.getMostSignificantBits());
        if (c == 0) {
            c = Long.compareUnsigned(self.getLeastSignificantBits(), other.getLeastSignificantBits());
        }
        return c > 0;
    }

    int reconcile(MediaEngine engine, RelayConfig relay, UUID self, List<S2C.CallMember> members, boolean video) {
        Set<UUID> present = new HashSet<>();
        for (S2C.CallMember m : members) {
            present.add(m.uuid());
        }
        for (Entry e : List.copyOf(links.values())) {
            if (!present.contains(e.peer)) {
                links.remove(e.peer);
                close(e);
                gone(e.peer);
            }
        }
        givenUp.keySet().retainAll(present);
        videoOff.retainAll(present);
        int opened = 0;
        for (S2C.CallMember m : members) {
            if (!m.attached()) {
                givenUp.remove(m.uuid());
                continue;
            }
            if (m.uuid().equals(self) || links.containsKey(m.uuid())
                    || givenUp.getOrDefault(m.uuid(), 0) >= MAX_GIVE_UPS || events.held(m.uuid())) {
                continue;
            }
            Entry e = new Entry(m.uuid());
            e.connectingSince = ticks.getAsLong();
            links.put(m.uuid(), e);
            e.link = engine.open(m.uuid(), relay, offerer(self, m.uuid()), video, listener(e));
            opened++;
        }
        return opened;
    }

    void route(S2C.CallSignal s) {
        Entry e = s.from() == null ? null : links.get(s.from());
        if (e == null || e.link == null || s.kind() == null) {
            return;
        }
        if (events.held(e.peer)) {
            refuse(e);
        } else if (s.kind() == SignalKind.CANDIDATE) {
            if (IceRules.candidateAllowed(s.data())) {
                e.link.remoteCandidate(s.data());
            }
        } else if (IceRules.sdpAllowed(s.data())) {
            CallSecurity.Verdict verdict = events.check(s);
            if (verdict == null || verdict == CallSecurity.Verdict.REFUSED) {
                refuse(e);
                return;
            }
            e.verdict = verdict;
            e.link.remoteDescription(s.kind(), s.data());
        }
    }

    private void refuse(Entry e) {
        links.remove(e.peer);
        close(e);
        gone(e.peer);
        givenUp.put(e.peer, MAX_GIVE_UPS);
        events.refused(e.peer);
    }

    boolean allVerified() {
        return !links.isEmpty() && links.values().stream().allMatch(e -> e.verdict == CallSecurity.Verdict.VERIFIED);
    }

    boolean verified(UUID peer) {
        Entry e = links.get(peer);
        return e != null && e.verdict == CallSecurity.Verdict.VERIFIED;
    }

    boolean plain(UUID peer) {
        Entry e = links.get(peer);
        return e != null && e.verdict == CallSecurity.Verdict.PLAIN;
    }


    PeerLink.State state(UUID peer) {
        Entry e = links.get(peer);
        if (e != null) {
            return e.state;
        }
        return givenUp.containsKey(peer) ? PeerLink.State.FAILED : null;
    }

    List<UUID> expire() {
        long now = ticks.getAsLong();
        List<UUID> out = new ArrayList<>();
        for (Entry e : List.copyOf(links.values())) {
            boolean failed = e.state == PeerLink.State.FAILED;
            if (failed || (e.state == PeerLink.State.CONNECTING && now - e.connectingSince >= CONNECTING_TICKS)) {
                links.remove(e.peer);
                close(e);
                gone(e.peer);
                if (givenUp.merge(e.peer, 1, Integer::sum) < MAX_GIVE_UPS && failed) {
                    retry = true;
                }
                out.add(e.peer);
            }
        }
        return out;
    }

    boolean takeRetry() {
        boolean r = retry;
        retry = false;
        return r;
    }

    boolean isEmpty() {
        return links.isEmpty();
    }

    void setVideoSink(VideoSink sink) {
        videoSink = sink;
    }

    void showVideo(UUID peer, boolean show) {
        if (show) {
            videoOff.remove(peer);
        } else if (videoOff.add(peer)) {
            gone(peer);
        }
    }

    void closeAll() {
        List<Entry> all = new ArrayList<>(links.values());
        links.clear();
        givenUp.clear();
        retry = false;
        videoOff.clear();
        for (Entry e : all) {
            close(e);
        }
        VideoSink sink = videoSink;
        if (sink != null) {
            try {
                sink.clear();
            } catch (RuntimeException ignored) {
            }
        }
    }

    private void gone(UUID peer) {
        VideoSink sink = videoSink;
        if (sink != null) {
            try {
                sink.gone(peer);
            } catch (RuntimeException ignored) {
            }
        }
    }

    private static void close(Entry e) {
        if (e.link == null) {
            return;
        }
        try {
            e.link.close();
        } catch (RuntimeException ignored) {
        }
    }

    private boolean current(Entry e) {
        return links.get(e.peer) == e;
    }

    private PeerLink.Listener listener(Entry e) {
        return new PeerLink.Listener() {
            @Override
            public void localDescription(SignalKind kind, String sdp) {
                if (current(e) && kind != SignalKind.CANDIDATE && IceRules.sdpAllowed(sdp)) {
                    events.signal(e.peer, kind, sdp);
                }
            }

            @Override
            public void localCandidate(String candidate) {
                if (current(e) && IceRules.candidateAllowed(candidate)) {
                    events.signal(e.peer, SignalKind.CANDIDATE, candidate);
                }
            }

            @Override
            public void state(PeerLink.State s) {
                if (!current(e) || s == null || s == PeerLink.State.CLOSED) {
                    return;
                }
                if (s == PeerLink.State.CONNECTING && e.state != PeerLink.State.CONNECTING) {
                    e.connectingSince = ticks.getAsLong();
                }
                e.state = s;
                events.linkState(e.peer, s);
            }

            @Override
            public void videoFrame(ByteBuffer rgba, int width, int height) {
                VideoSink sink = videoSink;
                if (sink == null || !current(e) || rgba == null || videoOff.contains(e.peer)) {
                    return;
                }
                try {
                    sink.frame(e.peer, rgba, width, height);
                } catch (RuntimeException ignored) {
                }
            }
        };
    }
}
