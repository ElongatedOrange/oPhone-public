package com.elongatedorange.ophone.media;

import dev.onvoid.webrtc.AddIceCandidateObserver;
import dev.onvoid.webrtc.CreateSessionDescriptionObserver;
import dev.onvoid.webrtc.PeerConnectionObserver;
import dev.onvoid.webrtc.RTCAnswerOptions;
import dev.onvoid.webrtc.RTCBundlePolicy;
import dev.onvoid.webrtc.RTCConfiguration;
import dev.onvoid.webrtc.RTCDegradationPreference;
import dev.onvoid.webrtc.RTCIceCandidate;
import dev.onvoid.webrtc.RTCIceGatheringState;
import dev.onvoid.webrtc.RTCIceServer;
import dev.onvoid.webrtc.RTCOfferOptions;
import dev.onvoid.webrtc.RTCPeerConnection;
import dev.onvoid.webrtc.RTCPeerConnectionIceErrorEvent;
import dev.onvoid.webrtc.RTCPeerConnectionState;
import dev.onvoid.webrtc.RTCRtcpMuxPolicy;
import dev.onvoid.webrtc.RTCRtpCodecCapability;
import dev.onvoid.webrtc.RTCRtpEncodingParameters;
import dev.onvoid.webrtc.RTCRtpSendParameters;
import dev.onvoid.webrtc.RTCRtpSender;
import dev.onvoid.webrtc.RTCRtpTransceiver;
import dev.onvoid.webrtc.RTCRtpTransceiverDirection;
import dev.onvoid.webrtc.RTCRtpTransceiverInit;
import dev.onvoid.webrtc.RTCSdpType;
import dev.onvoid.webrtc.RTCSessionDescription;
import dev.onvoid.webrtc.RTCStatsReport;
import dev.onvoid.webrtc.SetSessionDescriptionObserver;
import dev.onvoid.webrtc.media.MediaStreamTrack;
import dev.onvoid.webrtc.media.MediaType;
import dev.onvoid.webrtc.media.audio.AudioTrack;
import dev.onvoid.webrtc.media.video.VideoTrack;
import com.elongatedorange.ophone.core.call.PeerLink;
import com.elongatedorange.ophone.core.call.RelayConfig;
import com.elongatedorange.ophone.core.call.VideoPreset;
import com.elongatedorange.ophone.protocol.IceRules;
import com.elongatedorange.ophone.protocol.SignalKind;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.Locale;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ScheduledFuture;

final class RtcPeerLink implements PeerLink {
    private static final System.Logger LOG = RtcMediaEngine.LOG;
    private static final String STREAM = "ophone";
    private static final int MAX_PENDING_CANDIDATES = 64;

    private final RtcMediaEngine engine;
    private final UUID peer;
    private final RelayConfig relay;
    private final boolean offerer;
    private final boolean video;
    private final Listener listener;

    private RTCPeerConnection pc;
    private State reported;
    private boolean closed;
    private boolean released;
    private String bundleMid;
    private boolean audioAttached;
    private boolean remoteSet;
    private boolean localSent;
    private int relayCandidates;
    private final List<String> pendingRemote = new ArrayList<>();
    private final List<String> pendingLocal = new ArrayList<>();
    private final List<AudioTrack> remoteAudio = new ArrayList<>();
    private VideoReceiver remoteVideo;
    private volatile boolean vp8Preferred;
    private ScheduledFuture<?> timeout;

    RtcPeerLink(RtcMediaEngine engine, UUID peer, RelayConfig relay, boolean offerer, boolean video,
            Listener listener) {
        this.engine = engine;
        this.peer = peer;
        this.relay = relay;
        this.offerer = offerer;
        this.video = video;
        this.listener = listener;
    }

    static String outgoingCandidate(String raw, boolean filter) {
        if (raw == null) {
            return null;
        }
        return filter ? IceRules.sanitiseCandidate(raw) : raw;
    }

    static boolean incomingAllowed(String candidate, boolean filter) {
        return candidate != null && (!filter || IceRules.candidateAllowed(candidate));
    }

    @Override
    public void remoteDescription(SignalKind kind, String sdp) {
        if ((kind != SignalKind.OFFER && kind != SignalKind.ANSWER) || !IceRules.sdpAllowed(sdp)) {
            LOG.log(System.Logger.Level.DEBUG, "refused a remote description from {0}", peer);
            return;
        }
        engine.post(() -> applyRemote(kind, sdp));
    }

    @Override
    public void remoteCandidate(String candidate) {
        if (!incomingAllowed(candidate, engine.candidateFilter)) {
            LOG.log(System.Logger.Level.DEBUG, "refused a remote candidate from {0}", peer);
            return;
        }
        engine.post(() -> addRemoteCandidate(candidate));
    }

    @Override
    public void close() {
        engine.post(this::closeOnWorker);
    }

    void start() {
        if (closed) {
            return;
        }
        setState(State.CONNECTING);
        if (!engine.loaded()) {
            fail("native WebRTC library unavailable");
            return;
        }
        try {
            engine.ensureMedia();
            pc = engine.factory().createPeerConnection(configuration(), new Observer());
            engine.connectionCreated(this);
            if (offerer) {
                addOffererMedia();
                pc.createOffer(new RTCOfferOptions(), created(SignalKind.OFFER));
            }
        } catch (Throwable t) {
            LOG.log(System.Logger.Level.WARNING, "could not start a call link", t);
            fail("start failed");
        }
    }

    private void armTimeout() {
        if (timeout != null) {
            return;
        }
        timeout = engine.schedule(() -> {
            if (!dead() && reported == State.CONNECTING) {
                fail("not connected within " + engine.connectTimeoutValue().toSeconds() + " s");
            }
        }, engine.connectTimeoutValue());
    }

    private boolean dead() {
        return closed || released || pc == null;
    }

    boolean live() {
        return !closed && !released;
    }

    boolean holdsConnection() {
        return pc != null && live();
    }

    boolean vp8Preferred() {
        return vp8Preferred;
    }

    boolean sendsVideo() {
        return video;
    }

    RTCConfiguration configuration() {
        List<String> urls = new ArrayList<>();
        if (relay != null) {
            for (String url : relay.urls()) {
                String u = url == null ? "" : url.toLowerCase(Locale.ROOT);
                if (u.startsWith("turn:") || u.startsWith("turns:")) {
                    urls.add(url);
                }
            }
        }
        RTCConfiguration cfg = new RTCConfiguration();
        if (!urls.isEmpty()) {
            RTCIceServer server = new RTCIceServer();
            server.urls = urls;
            server.username = relay.username();
            server.password = relay.credential();
            cfg.iceServers = List.of(server);
        } else {
            cfg.iceServers = List.of();
        }
        cfg.iceTransportPolicy = engine.policy;
        cfg.bundlePolicy = RTCBundlePolicy.MAX_BUNDLE;
        cfg.rtcpMuxPolicy = RTCRtcpMuxPolicy.REQUIRE;
        return cfg;
    }

    private void addOffererMedia() {
        RTCRtpTransceiverInit audio = new RTCRtpTransceiverInit();
        audio.direction = RTCRtpTransceiverDirection.SEND_RECV;
        audio.streamIds = List.of(STREAM);
        RTCRtpEncodingParameters encoding = new RTCRtpEncodingParameters();
        encoding.maxBitrate = RtcMediaEngine.OPUS_MAX_BITRATE;
        audio.sendEncodings = List.of(encoding);
        pc.addTransceiver(engine.audioTrack(), audio);
        audioAttached = true;
        if (video) {
            RTCRtpTransceiverInit v = new RTCRtpTransceiverInit();
            v.direction = RTCRtpTransceiverDirection.SEND_RECV;
            v.streamIds = List.of(STREAM);
            preferVp8(pc.addTransceiver(engine.videoTrack(), v));
        }
    }

    private void attachAnswererMedia() {
        for (RTCRtpTransceiver t : pc.getTransceivers()) {
            MediaStreamTrack track = t.getReceiver().getTrack();
            String kind = track == null ? "" : track.getKind();
            if (MediaStreamTrack.AUDIO_TRACK_KIND.equals(kind) && !audioAttached) {
                t.setDirection(RTCRtpTransceiverDirection.SEND_RECV);
                RTCRtpSender sender = t.getSender();
                sender.replaceTrack(engine.audioTrack());
                sender.setStreams(List.of(STREAM));
                audioAttached = true;
            } else if (MediaStreamTrack.VIDEO_TRACK_KIND.equals(kind)) {
                t.setDirection(video ? RTCRtpTransceiverDirection.SEND_RECV : RTCRtpTransceiverDirection.INACTIVE);
                if (video) {
                    RTCRtpSender sender = t.getSender();
                    sender.replaceTrack(engine.videoTrack());
                    sender.setStreams(List.of(STREAM));
                    preferVp8(t);
                }
            } else {
                t.setDirection(RTCRtpTransceiverDirection.INACTIVE);
            }
        }
    }

    private void capAudioBitrate() {
        for (RTCRtpTransceiver t : pc.getTransceivers()) {
            MediaStreamTrack track = t.getReceiver().getTrack();
            if (track != null && MediaStreamTrack.AUDIO_TRACK_KIND.equals(track.getKind())) {
                capAudioBitrate(t.getSender());
            }
        }
    }

    private static void capAudioBitrate(RTCRtpSender sender) {
        RTCRtpSendParameters p = sender.getParameters();
        if (p.encodings == null || p.encodings.isEmpty()) {
            return;
        }
        for (RTCRtpEncodingParameters e : p.encodings) {
            e.maxBitrate = RtcMediaEngine.OPUS_MAX_BITRATE;
        }
        sender.setParameters(p);
    }

    private static final Set<String> VP8_REPAIR = Set.of("RTX", "RED", "ULPFEC");

    private void preferVp8(RTCRtpTransceiver t) {
        try {
            List<RTCRtpCodecCapability> codecs = engine.factory().getRtpReceiverCapabilities(MediaType.VIDEO)
                    .getCodecs();
            List<RTCRtpCodecCapability> ordered = new ArrayList<>();
            for (RTCRtpCodecCapability c : codecs) {
                if ("VP8".equalsIgnoreCase(c.getName())) {
                    ordered.add(c);
                }
            }
            if (ordered.isEmpty()) {
                return;
            }
            for (RTCRtpCodecCapability c : codecs) {
                if (c.getName() != null && VP8_REPAIR.contains(c.getName().toUpperCase(Locale.ROOT))) {
                    ordered.add(c);
                }
            }
            t.setCodecPreferences(ordered);
            List<RTCRtpCodecCapability> set = t.getCodecPreferences();
            vp8Preferred = set != null && !set.isEmpty() && "VP8".equalsIgnoreCase(set.getFirst().getName());
        } catch (RuntimeException e) {
            LOG.log(System.Logger.Level.WARNING, "could not restrict video to VP8; libwebrtc's default list applies",
                    e);
        }
    }

    void applyVideoCap() {
        VideoPreset preset = engine.cameraPreset();
        if (dead() || !video || preset == null) {
            return;
        }
        for (RTCRtpTransceiver t : pc.getTransceivers()) {
            MediaStreamTrack track = t.getReceiver().getTrack();
            if (track == null || !MediaStreamTrack.VIDEO_TRACK_KIND.equals(track.getKind())) {
                continue;
            }
            RTCRtpSender sender = t.getSender();
            RTCRtpSendParameters p = sender.getParameters();
            if (p.encodings == null || p.encodings.isEmpty()) {
                continue;
            }
            for (RTCRtpEncodingParameters e : p.encodings) {
                e.maxBitrate = preset.kbps * 1000;
                e.maxFramerate = (double) preset.fps;
            }
            p.degradationPreference = RTCDegradationPreference.MAINTAIN_RESOLUTION;
            sender.setParameters(p);
        }
    }

    private CreateSessionDescriptionObserver created(SignalKind kind) {
        return new CreateSessionDescriptionObserver() {
            @Override
            public void onSuccess(RTCSessionDescription description) {
                engine.post(() -> setLocal(kind, description));
            }

            @Override
            public void onFailure(String error) {
                engine.post(() -> fail("could not create the " + kind + ": " + error));
            }
        };
    }

    private void setLocal(SignalKind kind, RTCSessionDescription description) {
        if (dead()) {
            return;
        }
        pc.setLocalDescription(description, new SetSessionDescriptionObserver() {
            @Override
            public void onSuccess() {
                engine.post(() -> sendLocal(kind, description.sdp));
            }

            @Override
            public void onFailure(String error) {
                engine.post(() -> fail("could not set the local " + kind + ": " + error));
            }
        });
    }

    private void sendLocal(SignalKind kind, String sdp) {
        if (dead()) {
            return;
        }
        armTimeout();
        capAudioBitrate();
        applyVideoCap();
        String clean = IceRules.sanitiseSdp(sdp);
        if (clean == null) {
            fail("the local " + kind + " cannot be made safe");
            return;
        }
        deliver(() -> listener.localDescription(kind, clean));
        localSent = true;
        for (String c : pendingLocal) {
            deliver(() -> listener.localCandidate(c));
        }
        pendingLocal.clear();
    }

    private void applyRemote(SignalKind kind, String sdp) {
        if (dead()) {
            return;
        }
        armTimeout();
        RTCSdpType type = kind == SignalKind.OFFER ? RTCSdpType.OFFER : RTCSdpType.ANSWER;
        pc.setRemoteDescription(new RTCSessionDescription(type, sdp), new SetSessionDescriptionObserver() {
            @Override
            public void onSuccess() {
                engine.post(() -> remoteApplied(kind));
            }

            @Override
            public void onFailure(String error) {
                LOG.log(System.Logger.Level.DEBUG, "remote " + kind + " not applied: " + error);
            }
        });
    }

    private void remoteApplied(SignalKind kind) {
        if (dead()) {
            return;
        }
        remoteSet = true;
        if (bundleMid == null) {
            RTCRtpTransceiver[] all = pc.getTransceivers();
            bundleMid = all.length > 0 && all[0].getMid() != null ? all[0].getMid() : "0";
        }
        if (kind == SignalKind.OFFER) {
            attachAnswererMedia();
            pc.createAnswer(new RTCAnswerOptions(), created(SignalKind.ANSWER));
        }
        for (String c : pendingRemote) {
            addCandidate(c);
        }
        pendingRemote.clear();
    }

    private void addRemoteCandidate(String candidate) {
        if (dead()) {
            return;
        }
        if (!remoteSet) {
            if (pendingRemote.size() < MAX_PENDING_CANDIDATES) {
                pendingRemote.add(candidate);
            }
            return;
        }
        addCandidate(candidate);
    }

    private void addCandidate(String candidate) {
        pc.addIceCandidate(new RTCIceCandidate(bundleMid, 0, candidate), new AddIceCandidateObserver() {
            @Override
            public void onSuccess() {}

            @Override
            public void onFailure(String error) {
                LOG.log(System.Logger.Level.DEBUG, "remote candidate not applied: " + error);
            }
        });
    }

    private void localCandidate(String raw) {
        if (dead()) {
            return;
        }
        String out = outgoingCandidate(raw, engine.candidateFilter);
        if (out == null) {
            return;
        }
        relayCandidates++;
        if (localSent) {
            deliver(() -> listener.localCandidate(out));
        } else {
            pendingLocal.add(out);
        }
    }

    private void gathering(RTCIceGatheringState state) {
        if (!dead() && state == RTCIceGatheringState.COMPLETE && engine.candidateFilter && relayCandidates == 0) {
            fail("no relay candidate: the relay is unreachable or refused the credentials");
        }
    }

    private void connection(RTCPeerConnectionState state) {
        if (dead()) {
            return;
        }
        switch (state) {
            case CONNECTED -> {
                if (timeout != null) {
                    timeout.cancel(false);
                }
                setState(State.CONNECTED);
            }
            case FAILED -> fail("ICE failed");
            case NEW, CONNECTING, DISCONNECTED -> setState(State.CONNECTING);
            case CLOSED -> { }
        }
    }

    private void track(RTCRtpTransceiver transceiver) {
        if (dead()) {
            return;
        }
        MediaStreamTrack track = transceiver.getReceiver().getTrack();
        if (track instanceof AudioTrack audio) {
            audio.setVolume(engine.volumeFor(peer));
            remoteAudio.add(audio);
        } else if (track instanceof VideoTrack remote && video && remoteVideo == null) {
            remoteVideo = VideoReceiver.attach(engine, listener, remote);
        }
    }

    UUID peer() {
        return peer;
    }

    void applyVolume(float volume) {
        for (AudioTrack t : remoteAudio) {
            t.setVolume(volume);
        }
    }

    void closeOnWorker() {
        if (closed) {
            return;
        }
        releaseNative();
        setState(State.CLOSED);
        closed = true;
        engine.linkClosed(this);
    }

    private void fail(String reason) {
        if (closed || reported == State.FAILED) {
            return;
        }
        LOG.log(System.Logger.Level.INFO, "call link to " + peer + " failed: " + reason);
        setState(State.FAILED);
        releaseNative();
        engine.linkReleased();
    }

    private void releaseNative() {
        if (released) {
            return;
        }
        released = true;
        if (timeout != null) {
            timeout.cancel(false);
        }
        stopVideo();
        if (pc != null) {
            try {
                pc.close();
            } catch (Throwable t) {
                LOG.log(System.Logger.Level.DEBUG, "peer connection close failed", t);
            }
            pc = null;
        }
        remoteAudio.clear();
        pendingLocal.clear();
        pendingRemote.clear();
    }

    private void stopVideo() {
        if (remoteVideo != null) {
            remoteVideo.stop();
            remoteVideo = null;
        }
    }

    private void setState(State s) {
        if (closed || s == reported || reported == State.CLOSED || (reported == State.FAILED && s != State.CLOSED)) {
            return;
        }
        if (s == State.FAILED || s == State.CLOSED) {
            stopVideo();
        }
        reported = s;
        deliver(() -> listener.state(s));
    }

    private void deliver(Runnable call) {
        engine.deliver(call);
    }

    CompletableFuture<RTCStatsReport> stats() {
        CompletableFuture<RTCStatsReport> f = new CompletableFuture<>();
        engine.post(() -> {
            if (dead()) {
                f.complete(null);
            } else {
                pc.getStats(f::complete);
            }
        });
        return f;
    }

    int audioMaxBitrate() throws Exception {
        return maxBitrate(MediaStreamTrack.AUDIO_TRACK_KIND);
    }

    int maxBitrate(String kind) throws Exception {
        CompletableFuture<Integer> f = new CompletableFuture<>();
        engine.post(() -> {
            int max = -1;
            if (!dead()) {
                for (RTCRtpTransceiver t : pc.getTransceivers()) {
                    MediaStreamTrack r = t.getReceiver().getTrack();
                    if (r != null && kind.equals(r.getKind())) {
                        RTCRtpSendParameters p = t.getSender().getParameters();
                        if (p.encodings != null && !p.encodings.isEmpty() && p.encodings.getFirst().maxBitrate != null) {
                            max = p.encodings.getFirst().maxBitrate;
                        }
                    }
                }
            }
            f.complete(max);
        });
        return f.get(5, java.util.concurrent.TimeUnit.SECONDS);
    }

    private final class Observer implements PeerConnectionObserver {
        @Override
        public void onIceCandidate(RTCIceCandidate candidate) {
            if (candidate != null) {
                String sdp = candidate.sdp;
                engine.post(() -> localCandidate(sdp));
            }
        }

        @Override
        public void onIceGatheringChange(RTCIceGatheringState state) {
            engine.post(() -> gathering(state));
        }

        @Override
        public void onConnectionChange(RTCPeerConnectionState state) {
            engine.post(() -> connection(state));
        }

        @Override
        public void onTrack(RTCRtpTransceiver transceiver) {
            engine.post(() -> track(transceiver));
        }

        @Override
        public void onIceCandidateError(RTCPeerConnectionIceErrorEvent event) {
            LOG.log(System.Logger.Level.DEBUG, "relay error " + event.getErrorCode() + " " + event.getErrorText()
                    + " from " + event.getUrl());
        }
    }
}
