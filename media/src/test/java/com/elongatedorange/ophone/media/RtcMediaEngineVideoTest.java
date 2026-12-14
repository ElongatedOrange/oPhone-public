package com.elongatedorange.ophone.media;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.onvoid.webrtc.RTCIceTransportPolicy;
import dev.onvoid.webrtc.RTCStats;
import dev.onvoid.webrtc.RTCStatsReport;
import dev.onvoid.webrtc.RTCStatsType;
import dev.onvoid.webrtc.media.audio.HeadlessAudioDeviceModule;
import com.elongatedorange.ophone.core.call.PeerLink;
import com.elongatedorange.ophone.core.call.VideoPreset;
import java.nio.ByteBuffer;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class RtcMediaEngineVideoTest {
    private static final String CLIENT = "test-client-thread";
    static final int TOP = 0xDC2828FF;
    static final int CENTRE = 0x28C850FF;
    static final int BOTTOM = 0x283CDCFF;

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

    private RtcMediaEngine loopbackEngine() throws InterruptedException {
        RtcMediaEngine e = new RtcMediaEngine(client, RTCIceTransportPolicy.ALL);
        e.audioModule(HeadlessAudioDeviceModule::new);
        engines.add(e);
        assertTrue(Recorder.await(e::available, 10_000), "native load finished");
        return e;
    }

    static ByteBuffer pattern(int width, int height) {
        ByteBuffer b = ByteBuffer.allocateDirect(width * height * 4);
        for (int y = 0; y < height; y++) {
            for (int x = 0; x < width; x++) {
                int c;
                if (y < height / 4) {
                    c = TOP;
                } else if (y >= height * 3 / 4) {
                    c = BOTTOM;
                } else if (y >= height * 3 / 8 && y < height * 5 / 8) {
                    c = CENTRE;
                } else {
                    c = 0x808080FF;
                }
                b.putInt(c);
            }
        }
        return b.flip();
    }

    static void assertNear(int expected, int actual, int tolerance, String what) {
        for (int shift = 24; shift >= 8; shift -= 8) {
            int e = (expected >>> shift) & 0xFF;
            int a = (actual >>> shift) & 0xFF;
            assertTrue(Math.abs(e - a) <= tolerance, String.format(Locale.ROOT,
                    "%s: expected %08X, got %08X", what, expected, actual));
        }
    }

    private static void pushFrames(RtcMediaEngine engine, ByteBuffer frame, int width, int height, int count, int fps)
            throws InterruptedException {
        long interval = 1_000_000_000L / fps;
        long next = System.nanoTime();
        for (int i = 0; i < count; i++) {
            engine.pushFrame(frame, width, height);
            next += interval;
            long sleep = next - System.nanoTime();
            if (sleep > 0) {
                Thread.sleep(sleep / 1_000_000, (int) (sleep % 1_000_000));
            }
        }
    }

    private PeerLink[] connect(RtcMediaEngine a, RtcMediaEngine b, Recorder ra, Recorder rb) throws Exception {
        PeerLink[] links = client.submit(() -> {
            PeerLink lb = b.open(UUID.randomUUID(), null, false, true, rb);
            ra.forwardTo.set(lb);
            PeerLink la = a.open(UUID.randomUUID(), null, true, true, ra);
            rb.forwardTo.set(la);
            return new PeerLink[] {la, lb};
        }).get(5, TimeUnit.SECONDS);
        assertTrue(Recorder.await(() -> ra.states.contains(PeerLink.State.CONNECTED)
                && rb.states.contains(PeerLink.State.CONNECTED), 10_000), "a=" + ra.states + " b=" + rb.states);
        return links;
    }

    @Test
    void videoArrivesAtThePresetSizeFollowsPresetChangesAndStopsWithTheCamera() throws Exception {
        RtcMediaEngine a = loopbackEngine();
        RtcMediaEngine b = loopbackEngine();
        Recorder ra = new Recorder();
        Recorder rb = new Recorder();
        PeerLink[] links = connect(a, b, ra, rb);

        String offer = ra.descriptions.getFirst();
        String mVideo = offer.substring(offer.indexOf("m=video")).lines().findFirst().orElseThrow();
        String firstPt = mVideo.split(" ")[3];
        assertTrue(offer.contains("a=rtpmap:" + firstPt + " VP8/90000"), mVideo);
        assertTrue(((RtcPeerLink) links[0]).vp8Preferred(), "offerer's codec preferences put VP8 first");
        assertTrue(((RtcPeerLink) links[1]).vp8Preferred(), "answerer's codec preferences put VP8 first");

        for (String sdp : List.of(offer, rb.descriptions.getFirst())) {
            String video = sdp.substring(sdp.indexOf("m=video"));
            List<String> codecs = video.lines().filter(l -> l.startsWith("a=rtpmap:"))
                    .map(l -> l.substring(l.indexOf(' ') + 1, l.indexOf('/')).toUpperCase(Locale.ROOT)).distinct()
                    .toList();
            assertTrue(codecs.contains("VP8"), codecs.toString());
            assertTrue(Set.of("VP8", "RTX", "RED", "ULPFEC").containsAll(codecs), "VP8 only: " + codecs);
            assertFalse(video.toUpperCase(Locale.ROOT).contains("H264"), video);
            assertFalse(video.toUpperCase(Locale.ROOT).contains("H265"), video);
        }

        client.submit(() -> a.setCamera(VideoPreset.HIGH)).get();
        ByteBuffer high = pattern(360, 640);
        pushFrames(a, high, 360, 640, 60, 20);
        assertTrue(Recorder.await(() -> rb.framesOf(360, 640) >= 20, 5_000), "received " + rb.frameSizes.size()
                + " " + rb.frameSizes.stream().distinct().toList());
        int[] s = rb.lastSamples;
        assertNear(TOP, s[0], 24, "top (rows arrive top first)");
        assertNear(CENTRE, s[1], 24, "centre");
        assertNear(BOTTOM, s[2], 24, "bottom");
        assertTrue(rb.frameThreads.stream().allMatch(CLIENT::equals), "frames on the client executor");
        assertTrue(ra.frameSizes.isEmpty(), "b sends nothing: its camera is off");

        RTCStatsReport report = ((RtcPeerLink) links[0]).stats().get(5, TimeUnit.SECONDS);
        assertNotNull(report);
        String codecs = "";
        for (RTCStats st : report.getStats().values()) {
            if (st.getType() == RTCStatsType.CODEC) {
                codecs += st.getAttributes().get("mimeType") + " ";
            }
        }
        assertTrue(codecs.contains("video/VP8"), codecs);
        assertEquals(500_000, ((RtcPeerLink) links[0]).maxBitrate("video"));
        assertEquals(32_000, ((RtcPeerLink) links[0]).audioMaxBitrate());

        int descriptions = ra.descriptions.size() + rb.descriptions.size();
        client.submit(() -> a.setCamera(VideoPreset.LOW)).get();
        assertTrue(Recorder.await(() -> {
            try {
                return ((RtcPeerLink) links[0]).maxBitrate("video") == 150_000;
            } catch (Exception e) {
                return false;
            }
        }, 2_000), "LOW cap applied");
        int before = rb.frameSizes.size();
        pushFrames(a, high, 360, 640, 45, 15);
        assertTrue(Recorder.await(() -> rb.frameSizes.subList(before, rb.frameSizes.size()).stream()
                .filter("180x320"::equals).count() >= 12, 5_000), "after LOW: "
                + rb.frameSizes.subList(before, rb.frameSizes.size()).stream().distinct().toList());
        assertEquals("180x320", rb.frameSizes.getLast());
        s = rb.lastSamples;
        assertNear(TOP, s[0], 24, "top at LOW");
        assertNear(CENTRE, s[1], 24, "centre at LOW");
        assertNear(BOTTOM, s[2], 24, "bottom at LOW");
        assertEquals(descriptions, ra.descriptions.size() + rb.descriptions.size(), "no renegotiation");

        client.submit(() -> a.setCamera(null)).get();
        awaitStable(rb);
        int stopped = rb.frameSizes.size();
        pushFrames(a, high, 360, 640, 20, 20);
        assertEquals(stopped, rb.frameSizes.size(), "no frame while the camera is off");

        client.submit(() -> a.setCamera(VideoPreset.LOW)).get();
        ByteBuffer low = pattern(180, 320);
        Thread streaming = Thread.ofPlatform().start(() -> {
            try {
                pushFrames(a, low, 180, 320, 45, 15);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
        });
        int beforeClose = rb.frameSizes.size();
        assertTrue(Recorder.await(() -> rb.frameSizes.size() >= beforeClose + 5, 3_000), "streaming again");
        client.submit(links[1]::close).get();
        assertTrue(Recorder.await(() -> rb.last() == PeerLink.State.CLOSED, 5_000), "b=" + rb.states);
        streaming.join();
        Thread.sleep(300);
        assertEquals(0, rb.framesAfterEnd, "no frame after CLOSED");
        client.submit(links[0]::close).get();
        assertTrue(Recorder.await(() -> ra.last() == PeerLink.State.CLOSED, 5_000));
    }

    private static void awaitStable(Recorder r) throws InterruptedException {
        long end = System.nanoTime() + 3_000_000_000L;
        int seen = r.frameSizes.size();
        long since = System.nanoTime();
        while (System.nanoTime() < end) {
            Thread.sleep(25);
            int now = r.frameSizes.size();
            if (now != seen) {
                seen = now;
                since = System.nanoTime();
            } else if (System.nanoTime() - since >= 300_000_000L) {
                return;
            }
        }
        throw new AssertionError("frames kept arriving: " + seen);
    }

    @Test
    void oneCameraFeedsEveryLinkAndTheCapSurvivesNegotiationOnBothSides() throws Exception {
        RtcMediaEngine a = loopbackEngine();
        RtcMediaEngine b = loopbackEngine();
        RtcMediaEngine c = loopbackEngine();
        client.submit(() -> {
            a.setCamera(VideoPreset.MEDIUM);
            b.setCamera(VideoPreset.MEDIUM);
        }).get();
        Recorder ab = new Recorder();
        Recorder ba = new Recorder();
        Recorder ac = new Recorder();
        Recorder ca = new Recorder();
        PeerLink[] toB = connect(a, b, ab, ba);
        PeerLink[] toC = connect(a, c, ac, ca);
        for (PeerLink l : new PeerLink[] {toB[0], toB[1], toC[0]}) {
            assertEquals(300_000, ((RtcPeerLink) l).maxBitrate("video"), "offerer and answerer capped");
        }
        assertEquals(-1, ((RtcPeerLink) toC[1]).maxBitrate("video"), "c's camera is off: no cap set");

        ByteBuffer medium = pattern(270, 480);
        Thread fromB = Thread.ofPlatform().start(() -> {
            try {
                pushFrames(b, medium, 270, 480, 40, 20);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
        });
        pushFrames(a, medium, 270, 480, 40, 20);
        fromB.join();
        assertTrue(Recorder.await(() -> ba.framesOf(270, 480) >= 15 && ca.framesOf(270, 480) >= 15
                && ab.framesOf(270, 480) >= 15, 5_000),
                "b got " + ba.frameSizes.size() + ", c got " + ca.frameSizes.size() + ", a got " + ab.frameSizes.size());
        assertNear(CENTRE, ca.lastSamples[1], 24, "centre at c");
        assertTrue(ac.frameSizes.isEmpty(), "c's camera is off");
        for (PeerLink l : new PeerLink[] {toB[0], toB[1], toC[0], toC[1]}) {
            client.submit(l::close).get();
        }
    }

    @Test
    void framesArePacedToThePresetRate() throws Exception {
        RtcMediaEngine a = loopbackEngine();
        RtcMediaEngine b = loopbackEngine();
        Recorder ra = new Recorder();
        Recorder rb = new Recorder();
        connect(a, b, ra, rb);
        client.submit(() -> a.setCamera(VideoPreset.LOW)).get();
        ByteBuffer low = pattern(180, 320);
        long sent0 = a.framesSent();
        long start = System.nanoTime();
        pushFrames(a, low, 180, 320, 120, 60);
        double seconds = (System.nanoTime() - start) / 1e9;
        long sent = a.framesSent() - sent0;
        assertTrue(sent <= Math.round(seconds * VideoPreset.LOW.fps) + 2, sent + " frames in " + seconds + " s");
        assertTrue(sent >= Math.round(seconds * VideoPreset.LOW.fps) / 3, sent + " frames in " + seconds + " s");
    }

    @Test
    void framesAreDroppedWhenTheCameraIsOffOrNoLinkIsOpen() throws Exception {
        RtcMediaEngine a = loopbackEngine();
        ByteBuffer low = pattern(180, 320);
        a.pushFrame(low, 180, 320);
        client.submit(() -> a.setCamera(VideoPreset.LOW)).get();
        Thread.sleep(100);
        pushFrames(a, low, 180, 320, 5, 15);
        a.pushFrame(ByteBuffer.allocateDirect(8), 180, 320);
        Thread.sleep(200);
        assertEquals(0, a.framesSent());
    }
}
