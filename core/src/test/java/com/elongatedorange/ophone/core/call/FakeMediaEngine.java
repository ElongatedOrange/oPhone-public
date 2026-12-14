package com.elongatedorange.ophone.core.call;

import com.elongatedorange.ophone.protocol.SignalKind;
import java.nio.ByteBuffer;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

public final class FakeMediaEngine implements MediaEngine {
    public boolean available = true;
    public final Set<String> throwFrom = new HashSet<>();
    public final List<String> calls = new ArrayList<>();
    public final List<FakeLink> links = new ArrayList<>();
    public boolean micMuted;
    public boolean deafened;
    public java.util.Set<UUID> silenced = java.util.Set.of();

    @Override
    public void setSilenced(boolean everyone, java.util.Set<UUID> peers) {
        deafened = everyone;
        silenced = peers;
    }
    public VideoPreset camera;
    public final List<VideoPreset> cameraHistory = new ArrayList<>();
    public boolean closed;
    public List<AudioDevice> microphoneList = List.of(new AudioDevice("mic-1", "Test microphone"));
    public List<AudioDevice> speakerList = List.of(new AudioDevice("spk-1", "Test speaker"));
    public String selectedMicrophone;
    public String selectedSpeaker;
    public float volume = -1;

    private void record(String method) {
        calls.add(method);
        if (throwFrom.contains(method)) {
            throw new IllegalStateException("fake engine: " + method);
        }
    }

    public int count(String method) {
        return (int) calls.stream().filter(method::equals).count();
    }

    public List<FakeLink> openLinks() {
        return links.stream().filter(l -> !l.closed).toList();
    }

    public boolean micOpen() {
        return !openLinks().isEmpty();
    }

    public FakeLink link(UUID peer) {
        for (int i = links.size() - 1; i >= 0; i--) {
            if (links.get(i).peer.equals(peer)) {
                return links.get(i);
            }
        }
        return null;
    }

    public int opened(UUID peer) {
        return (int) links.stream().filter(l -> l.peer.equals(peer)).count();
    }

    @Override
    public boolean available() {
        record("available");
        return available;
    }

    @Override
    public List<AudioDevice> microphones() {
        record("microphones");
        return microphoneList;
    }

    @Override
    public List<AudioDevice> speakers() {
        record("speakers");
        return speakerList;
    }

    @Override
    public void selectMicrophone(String idOrNull) {
        record("selectMicrophone");
        selectedMicrophone = idOrNull;
    }

    @Override
    public void selectSpeaker(String idOrNull) {
        record("selectSpeaker");
        selectedSpeaker = idOrNull;
    }

    @Override
    public void setVolume(float zeroToOne) {
        record("setVolume");
        volume = zeroToOne;
    }

    @Override
    public PeerLink open(UUID peer, RelayConfig relay, boolean offerer, boolean video, PeerLink.Listener listener) {
        record("open");
        FakeLink l = new FakeLink(peer, relay, offerer, video, listener);
        links.add(l);
        return l;
    }

    @Override
    public void setMicMuted(boolean muted) {
        record("setMicMuted");
        micMuted = muted;
    }

    @Override
    public void setCamera(VideoPreset presetOrNull) {
        record("setCamera");
        camera = presetOrNull;
        cameraHistory.add(presetOrNull);
    }

    @Override
    public void pushFrame(ByteBuffer rgba, int width, int height) {
        record("pushFrame");
    }

    @Override
    public void close() {
        record("close");
        closed = true;
        for (FakeLink l : openLinks()) {
            l.close();
        }
    }

    public final class FakeLink implements PeerLink {
        public final UUID peer;
        public final RelayConfig relay;
        public final boolean offerer;
        public final boolean video;
        public final PeerLink.Listener listener;
        public final List<String> remoteDescriptions = new ArrayList<>();
        public final List<String> remoteCandidates = new ArrayList<>();
        public boolean closed;

        FakeLink(UUID peer, RelayConfig relay, boolean offerer, boolean video, PeerLink.Listener listener) {
            this.peer = peer;
            this.relay = relay;
            this.offerer = offerer;
            this.video = video;
            this.listener = listener;
        }

        @Override
        public void remoteDescription(SignalKind kind, String sdp) {
            record("link.remoteDescription");
            remoteDescriptions.add(kind + ":" + sdp);
        }

        @Override
        public void remoteCandidate(String candidate) {
            record("link.remoteCandidate");
            remoteCandidates.add(candidate);
        }

        @Override
        public void close() {
            record("link.close");
            if (closed) {
                return;
            }
            closed = true;
            listener.state(State.CLOSED);
        }

        public void state(State s) {
            listener.state(s);
        }

        public void emitDescription(SignalKind kind, String sdp) {
            listener.localDescription(kind, sdp);
        }

        public void emitCandidate(String candidate) {
            listener.localCandidate(candidate);
        }
    }
}
