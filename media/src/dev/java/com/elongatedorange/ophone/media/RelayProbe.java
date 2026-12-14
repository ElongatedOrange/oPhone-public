package com.elongatedorange.ophone.media;

import dev.onvoid.webrtc.CreateSessionDescriptionObserver;
import dev.onvoid.webrtc.PeerConnectionFactory;
import dev.onvoid.webrtc.PeerConnectionObserver;
import dev.onvoid.webrtc.RTCConfiguration;
import dev.onvoid.webrtc.RTCDataChannelInit;
import dev.onvoid.webrtc.RTCIceCandidate;
import dev.onvoid.webrtc.RTCIceGatheringState;
import dev.onvoid.webrtc.RTCIceServer;
import dev.onvoid.webrtc.RTCIceTransportPolicy;
import dev.onvoid.webrtc.RTCOfferOptions;
import dev.onvoid.webrtc.RTCPeerConnection;
import dev.onvoid.webrtc.RTCPeerConnectionIceErrorEvent;
import dev.onvoid.webrtc.RTCSessionDescription;
import dev.onvoid.webrtc.SetSessionDescriptionObserver;
import dev.onvoid.webrtc.media.audio.HeadlessAudioDeviceModule;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

public final class RelayProbe {
    private RelayProbe() {}

    public static void main(String[] args) throws Exception {
        String urls = env("OPHONE_TURN_URLS", "turn:turn.cloudflare.com:3478?transport=udp,"
                + "turn:turn.cloudflare.com:3478?transport=tcp,turns:turn.cloudflare.com:443?transport=tcp,"
                + "turn:turn.cloudflare.com:80?transport=tcp");
        String username = env("OPHONE_TURN_USERNAME", "probe-not-a-real-user");
        String credential = env("OPHONE_TURN_CREDENTIAL", "probe-not-a-real-credential");
        boolean real = System.getenv("OPHONE_TURN_CREDENTIAL") != null;
        System.out.println(real ? "probing with the given credentials" : "probing with made-up credentials (expect a refusal from the relay)");
        HeadlessAudioDeviceModule adm = new HeadlessAudioDeviceModule();
        PeerConnectionFactory factory = new PeerConnectionFactory(adm);
        boolean allOk = true;
        try {
            for (String url : Arrays.stream(urls.split(",")).map(String::strip).filter(s -> !s.isEmpty()).toList()) {
                allOk &= probe(factory, url, username, credential, real);
            }
        } finally {
            factory.dispose();
            adm.dispose();
        }
        System.out.println("RESULT " + (allOk ? "every URL answered as expected" : "at least one URL did not"));
        System.exit(allOk ? 0 : 1);
    }

    private static String env(String key, String def) {
        String v = System.getenv(key);
        return v == null || v.isBlank() ? def : v.strip();
    }

    private static boolean probe(PeerConnectionFactory factory, String url, String username, String credential,
            boolean real) throws InterruptedException {
        RTCIceServer server = new RTCIceServer();
        server.urls = List.of(url);
        server.username = username;
        server.password = credential;
        RTCConfiguration cfg = new RTCConfiguration();
        cfg.iceServers = List.of(server);
        cfg.iceTransportPolicy = RTCIceTransportPolicy.RELAY;

        AtomicInteger relay = new AtomicInteger();
        AtomicInteger other = new AtomicInteger();
        List<String> errors = new CopyOnWriteArrayList<>();
        CountDownLatch done = new CountDownLatch(1);
        RTCPeerConnection pc = factory.createPeerConnection(cfg, new PeerConnectionObserver() {
            @Override
            public void onIceCandidate(RTCIceCandidate candidate) {
                if (candidate != null && candidate.sdp != null) {
                    (candidate.sdp.contains(" typ relay") ? relay : other).incrementAndGet();
                }
            }

            @Override
            public void onIceGatheringChange(RTCIceGatheringState state) {
                if (state == RTCIceGatheringState.COMPLETE) {
                    done.countDown();
                }
            }

            @Override
            public void onIceCandidateError(RTCPeerConnectionIceErrorEvent event) {
                String e = event.getErrorCode() + " " + event.getErrorText();
                if (!errors.contains(e)) {
                    errors.add(e);
                }
            }
        });
        try {
            pc.createDataChannel("probe", new RTCDataChannelInit());
            pc.createOffer(new RTCOfferOptions(), new CreateSessionDescriptionObserver() {
                @Override
                public void onSuccess(RTCSessionDescription description) {
                    pc.setLocalDescription(description, new SetSessionDescriptionObserver() {
                        @Override
                        public void onSuccess() {}

                        @Override
                        public void onFailure(String error) {
                            errors.add("setLocalDescription: " + error);
                            done.countDown();
                        }
                    });
                }

                @Override
                public void onFailure(String error) {
                    errors.add("createOffer: " + error);
                    done.countDown();
                }
            });
            boolean finished = done.await(20, TimeUnit.SECONDS);
            boolean refused = errors.stream().anyMatch(e -> e.matches("[3-6][0-9][0-9] .*"));
            boolean ok = other.get() == 0 && (real ? relay.get() > 0 : refused);
            System.out.println((ok ? "ok    " : "FAIL  ") + url + ": relay candidates " + relay.get()
                    + ", other candidates " + other.get() + ", relay answers " + errors
                    + (finished ? "" : ", gathering did not finish in 20 s"));
            return ok;
        } finally {
            pc.close();
        }
    }
}
