package com.elongatedorange.ophone.media;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.onvoid.webrtc.RTCConfiguration;
import dev.onvoid.webrtc.RTCIceTransportPolicy;
import dev.onvoid.webrtc.RTCStats;
import dev.onvoid.webrtc.RTCStatsReport;
import dev.onvoid.webrtc.RTCStatsType;
import dev.onvoid.webrtc.media.audio.HeadlessAudioDeviceModule;
import com.elongatedorange.ophone.core.call.PeerLink;
import com.elongatedorange.ophone.core.call.RelayConfig;
import com.elongatedorange.ophone.protocol.IceRules;
import com.elongatedorange.ophone.protocol.SignalKind;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class RtcMediaEngineAudioTest {
    private static final String CLIENT = "test-client-thread";

    private ExecutorService client;
    private final List<RtcMediaEngine> engines = new ArrayList<>();

    @BeforeEach
    void setUp() {
        client = Executors.newSingleThreadExecutor(r -> new Thread(r, CLIENT));
        Natives.require("dev.onvoid.webrtc.PeerConnectionFactory");
    }

    @AfterEach
    void tearDown() throws Exception {
        for (RtcMediaEngine e : engines) {
            e.close();
        }
        client.shutdown();
        client.awaitTermination(5, TimeUnit.SECONDS);
    }

    private RtcMediaEngine loopbackEngine() {
        RtcMediaEngine e = new RtcMediaEngine(client, RTCIceTransportPolicy.ALL);
        e.audioModule(HeadlessAudioDeviceModule::new);
        engines.add(e);
        return loaded(e);
    }

    private RtcMediaEngine shippedEngine() {
        RtcMediaEngine e = new RtcMediaEngine(client);
        e.audioModule(HeadlessAudioDeviceModule::new);
        engines.add(e);
        return loaded(e);
    }

    private static RtcMediaEngine loaded(RtcMediaEngine e) {
        try {
            assertTrue(Recorder.await(e::available, 10_000), "native load finished");
        } catch (InterruptedException ex) {
            throw new AssertionError(ex);
        }
        return e;
    }

    private static final PeerLink.Listener IGNORE = new PeerLink.Listener() {
        @Override
        public void localDescription(SignalKind kind, String sdp) {}

        @Override
        public void localCandidate(String candidate) {}

        @Override
        public void state(PeerLink.State s) {}
    };

    @Test
    void theShippedConstructorIsRelayOnlyWithNoStunServer() {
        RtcMediaEngine shipped = shippedEngine();
        assertEquals(RTCIceTransportPolicy.RELAY, shipped.policy);
        assertTrue(shipped.candidateFilter);
        RelayConfig relay = new RelayConfig(List.of("stun:stun.example.org:3478", "turn:relay.example:3478?transport=udp",
                "STUN:upper.example.org", "turns:relay.example:5349?transport=tcp", "turn:relay.example:3478?transport=tcp"),
                "4102444800:x", "c");
        RTCConfiguration cfg = new RtcPeerLink(shipped, UUID.randomUUID(), relay, true, false, IGNORE).configuration();
        assertEquals(RTCIceTransportPolicy.RELAY, cfg.iceTransportPolicy);
        assertEquals(1, cfg.iceServers.size());
        assertEquals(List.of("turn:relay.example:3478?transport=udp", "turns:relay.example:5349?transport=tcp",
                "turn:relay.example:3478?transport=tcp"), cfg.iceServers.getFirst().urls);
        assertEquals("4102444800:x", cfg.iceServers.getFirst().username);

        RtcMediaEngine loopback = loopbackEngine();
        assertEquals(RTCIceTransportPolicy.ALL, loopback.policy);
        assertFalse(loopback.candidateFilter);
    }

    @Test
    void cloudflaresRelayUrlsAreAllUsedRelayOnlyAndAStunUrlNextToThemNever() {
        RtcMediaEngine shipped = shippedEngine();
        List<String> cloudflare = List.of("turn:turn.cloudflare.com:3478?transport=udp",
                "turn:turn.cloudflare.com:3478?transport=tcp", "turns:turn.cloudflare.com:443?transport=tcp",
                "turn:turn.cloudflare.com:80?transport=tcp", "turns:turn.cloudflare.com:5349?transport=tcp");
        List<String> given = new ArrayList<>(cloudflare);
        given.add(1, "stun:stun.cloudflare.com:3478");
        RelayConfig relay = new RelayConfig(given, "cf-user", "cf-credential");
        RTCConfiguration cfg = new RtcPeerLink(shipped, UUID.randomUUID(), relay, false, true, IGNORE).configuration();
        assertEquals(RTCIceTransportPolicy.RELAY, cfg.iceTransportPolicy);
        assertEquals(1, cfg.iceServers.size());
        assertEquals(cloudflare, cfg.iceServers.getFirst().urls);
        assertEquals("cf-user", cfg.iceServers.getFirst().username);
        assertEquals("cf-credential", cfg.iceServers.getFirst().password);
    }

    private PeerLink[] connect(RtcMediaEngine a, RtcMediaEngine b, RelayConfig relay, boolean video, Recorder ra,
            Recorder rb) throws Exception {
        return client.submit(() -> {
            PeerLink lb = b.open(UUID.randomUUID(), relay, false, video, rb);
            ra.forwardTo.set(lb);
            PeerLink la = a.open(UUID.randomUUID(), relay, true, video, ra);
            rb.forwardTo.set(la);
            return new PeerLink[] {la, lb};
        }).get(5, TimeUnit.SECONDS);
    }

    @Test
    void twoLoopbackEnginesConnectAndClose() throws Exception {
        RtcMediaEngine a = loopbackEngine();
        RtcMediaEngine b = loopbackEngine();
        assertTrue(a.available());
        assertEquals(null, a.failureReason(), "no reason once loaded");
        assertFalse(a.mediaOpen(), "no microphone before the first link");
        Recorder ra = new Recorder();
        Recorder rb = new Recorder();
        PeerLink[] links = connect(a, b, null, false, ra, rb);

        assertTrue(Recorder.await(() -> ra.states.contains(PeerLink.State.CONNECTED)
                && rb.states.contains(PeerLink.State.CONNECTED), 10_000), "a=" + ra.states + " b=" + rb.states);
        assertTrue(a.mediaOpen() && b.mediaOpen(), "the first link opens the microphone");

        assertFalse(ra.candidates.isEmpty(), "the loopback engine gathered candidates");
        for (String c : ra.candidates) {
            assertTrue(c.startsWith("candidate:"), c);
            assertEquals(null, RtcPeerLink.outgoingCandidate(c, true), c);
            assertFalse(RtcPeerLink.incomingAllowed(c, true), c);
        }
        for (String c : rb.candidates) {
            assertEquals(null, RtcPeerLink.outgoingCandidate(c, true), c);
        }

        String offer = ra.descriptions.getFirst();
        assertTrue(offer.startsWith("OFFER\n"));
        String offerSdp = offer.substring("OFFER\n".length());
        assertTrue(IceRules.sdpAllowed(offerSdp), offerSdp);
        assertTrue(offerSdp.contains("m=audio"));
        assertFalse(offerSdp.contains("m=video"), "no video transceiver unless asked");
        assertTrue(rb.descriptions.getFirst().startsWith("ANSWER\n"));
        assertTrue(IceRules.sdpAllowed(rb.descriptions.getFirst().substring("ANSWER\n".length())));

        RTCStatsReport report = ((RtcPeerLink) links[0]).stats().get(5, TimeUnit.SECONDS);
        assertNotNull(report);
        String codecs = "";
        for (RTCStats s : report.getStats().values()) {
            if (s.getType() == RTCStatsType.CODEC) {
                codecs += s.getAttributes().get("mimeType") + " ";
            }
        }
        assertTrue(codecs.toLowerCase(java.util.Locale.ROOT).contains("audio/opus"), codecs);
        assertEquals(32_000, ((RtcPeerLink) links[0]).audioMaxBitrate());
        assertEquals(32_000, ((RtcPeerLink) links[1]).audioMaxBitrate());

        client.submit(links[0]::close).get();
        assertTrue(Recorder.await(() -> ra.last() == PeerLink.State.CLOSED, 5_000), "a=" + ra.states);
        assertTrue(Recorder.await(() -> !a.mediaOpen(), 5_000), "closing the last link releases the microphone");
        client.submit(links[1]::close).get();
        assertTrue(Recorder.await(() -> rb.last() == PeerLink.State.CLOSED, 5_000), "b=" + rb.states);
        assertTrue(Recorder.await(() -> !b.mediaOpen(), 5_000));

        int seen = ra.states.size();
        Thread.sleep(500);
        assertEquals(seen, ra.states.size(), "nothing after CLOSED");
        assertTrue(ra.threads.stream().allMatch(CLIENT::equals), "every callback on the client executor");
        assertTrue(rb.threads.stream().allMatch(CLIENT::equals));
    }

    @Test
    void theChosenDevicesGoBackOnAfterEachCallsFirstPeerConnection() throws Exception {
        RtcMediaEngine a = loopbackEngine();
        Recorder r1 = new Recorder(), r2 = new Recorder();
        PeerLink first = client.submit(() -> a.open(UUID.randomUUID(), null, true, false, r1)).get();
        assertTrue(Recorder.await(() -> !r1.descriptions.isEmpty(), 10_000));
        assertEquals(1, a.deviceApplications());
        PeerLink second = client.submit(() -> a.open(UUID.randomUUID(), null, true, false, r2)).get();
        assertTrue(Recorder.await(() -> !r2.descriptions.isEmpty(), 10_000));
        assertEquals(1, a.deviceApplications(), "a second member does not touch the running devices");
        client.submit(first::close).get();
        client.submit(second::close).get();
        assertTrue(Recorder.await(() -> !a.mediaOpen(), 5_000));
        Recorder r3 = new Recorder();
        PeerLink next = client.submit(() -> a.open(UUID.randomUUID(), null, true, false, r3)).get();
        assertTrue(Recorder.await(() -> !r3.descriptions.isEmpty(), 10_000));
        assertEquals(2, a.deviceApplications(), "the next call puts them back on again");
        client.submit(next::close).get();
    }

    @Test
    void videoAddsASendReceiveVideoTransceiver() throws Exception {
        RtcMediaEngine a = loopbackEngine();
        Recorder ra = new Recorder();
        PeerLink link = client.submit(() -> a.open(UUID.randomUUID(), null, true, true, ra)).get();
        assertTrue(Recorder.await(() -> !ra.descriptions.isEmpty(), 10_000));
        String sdp = ra.descriptions.getFirst();
        int video = sdp.indexOf("m=video");
        assertTrue(video > 0, sdp);
        assertTrue(sdp.substring(video).contains("a=sendrecv"), sdp);
        client.submit(link::close).get();
        assertTrue(Recorder.await(() -> ra.last() == PeerLink.State.CLOSED, 5_000));
    }

    @Test
    void shippedEngineFailsWithoutARelayAndEmitsOnlyRelayCandidates() throws Exception {
        RtcMediaEngine a = shippedEngine();
        RtcMediaEngine b = shippedEngine();
        a.connectTimeout(Duration.ofSeconds(12));
        b.connectTimeout(Duration.ofSeconds(12));
        RelayConfig relay = new RelayConfig(List.of("turn:127.0.0.1:9?transport=udp", "turn:127.0.0.1:9?transport=tcp"),
                "4102444800:test", "not-a-real-credential");
        Recorder ra = new Recorder();
        Recorder rb = new Recorder();
        PeerLink[] links = connect(a, b, relay, false, ra, rb);

        assertTrue(Recorder.await(() -> ra.states.contains(PeerLink.State.FAILED)
                && rb.states.contains(PeerLink.State.FAILED), 20_000), "a=" + ra.states + " b=" + rb.states);
        assertFalse(ra.states.contains(PeerLink.State.CONNECTED));
        assertTrue(Recorder.await(() -> !a.mediaOpen() && !b.mediaOpen(), 5_000), "microphone released on FAILED");
        assertEquals(PeerLink.State.FAILED, ra.last());
        for (String c : ra.candidates) {
            assertTrue(IceRules.candidateAllowed(c), c);
        }
        for (String c : rb.candidates) {
            assertTrue(IceRules.candidateAllowed(c), c);
        }
        client.submit(links[0]::close).get();
        client.submit(links[1]::close).get();
        assertTrue(Recorder.await(() -> ra.last() == PeerLink.State.CLOSED && rb.last() == PeerLink.State.CLOSED,
                5_000));
        Thread.sleep(300);
        client.submit(links[0]::close).get();
        Thread.sleep(300);
        assertEquals(1, ra.states.stream().filter(s -> s == PeerLink.State.CLOSED).count(), "" + ra.states);
        assertEquals(List.of(PeerLink.State.CONNECTING, PeerLink.State.FAILED, PeerLink.State.CLOSED), ra.states);
    }

    @Test
    void aFailedLinkReleasesTheMicrophoneOnlyWhenNoOtherLinkIsLive() throws Exception {
        RtcMediaEngine a = shippedEngine();
        a.connectTimeout(Duration.ofSeconds(1));
        Recorder doomed = new Recorder();
        Recorder waiting = new Recorder();
        RelayConfig none = new RelayConfig(List.of("turn:127.0.0.1:9?transport=tcp"), "4102444800:t", "c");
        PeerLink[] links = client.submit(() -> new PeerLink[] {
                a.open(UUID.randomUUID(), none, true, false, doomed),
                a.open(UUID.randomUUID(), none, false, false, waiting)}).get();
        assertTrue(Recorder.await(() -> doomed.states.contains(PeerLink.State.FAILED), 10_000), "" + doomed.states);
        Thread.sleep(1_500);
        assertTrue(a.mediaOpen(), "the other link is still live, so the microphone stays");
        assertEquals(List.of(PeerLink.State.CONNECTING), waiting.states,
                "the connect timeout only starts at the first description");
        client.submit(links[1]::close).get();
        assertTrue(Recorder.await(() -> !a.mediaOpen(), 5_000), "last live link gone: microphone released");
        client.submit(links[0]::close).get();
        assertTrue(Recorder.await(() -> doomed.last() == PeerLink.State.CLOSED, 5_000), "" + doomed.states);
    }

    @Test
    void shippedEngineIgnoresAnOfferThatCarriesAddresses() throws Exception {
        RtcMediaEngine a = loopbackEngine();
        RtcMediaEngine b = shippedEngine();
        Recorder ra = new Recorder();
        PeerLink offerer = client.submit(() -> a.open(UUID.randomUUID(), null, true, false, ra)).get();
        assertTrue(Recorder.await(() -> !ra.descriptions.isEmpty(), 10_000));
        String offer = ra.descriptions.getFirst().substring("OFFER\n".length());
        String leaky = offer.replaceFirst("(m=audio[^\r\n]*\r\n)",
                "$1a=candidate:1 1 udp 2122260223 192.168.1.20 50000 typ host\r\n");
        assertFalse(IceRules.sdpAllowed(leaky));

        Recorder rb = new Recorder();
        PeerLink answerer = client.submit(() -> {
            PeerLink l = b.open(UUID.randomUUID(), new RelayConfig(List.of(), "u", "c"), false, false, rb);
            l.remoteDescription(SignalKind.OFFER, leaky);
            l.remoteCandidate("candidate:1 1 udp 2122260223 192.168.1.20 50000 typ host");
            return l;
        }).get();
        Thread.sleep(1_500);
        assertTrue(rb.descriptions.isEmpty(), "no answer to a refused offer");
        assertFalse(rb.states.contains(PeerLink.State.CONNECTED), "" + rb.states);
        assertFalse(ra.states.contains(PeerLink.State.CONNECTED), "" + ra.states);
        client.submit(answerer::close).get();
        client.submit(offerer::close).get();
    }
}
