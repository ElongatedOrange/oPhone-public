package com.elongatedorange.ophone.media;

import dev.onvoid.webrtc.RTCStats;
import dev.onvoid.webrtc.RTCStatsReport;
import dev.onvoid.webrtc.RTCStatsType;
import com.elongatedorange.ophone.core.call.AudioDevice;
import com.elongatedorange.ophone.core.call.PeerLink;
import com.elongatedorange.ophone.core.call.RelayConfig;
import com.elongatedorange.ophone.protocol.SignalKind;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.Base64;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;

public final class EchoCheck {
    private EchoCheck() {}

    public static void main(String[] args) throws Exception {
        String urls = System.getenv("OPHONE_TURN_URLS");
        String secret = System.getenv("OPHONE_TURN_SECRET");
        String username = System.getenv("OPHONE_TURN_USERNAME");
        String credential = System.getenv("OPHONE_TURN_CREDENTIAL");
        boolean given = username != null && !username.isBlank() && credential != null && !credential.isBlank();
        if (urls == null || urls.isBlank() || (!given && (secret == null || secret.isBlank()))) {
            System.out.println("Set OPHONE_TURN_URLS and OPHONE_TURN_SECRET (deploy/dev/coturn-wsl.sh prints both),"
                    + " or OPHONE_TURN_URLS with OPHONE_TURN_USERNAME and OPHONE_TURN_CREDENTIAL.");
            System.exit(2);
        }
        List<String> turn = Arrays.stream(urls.split(",")).map(String::strip).filter(s -> !s.isEmpty()).toList();
        long expiry = System.currentTimeMillis() / 1000 + 600;

        ExecutorService client = Executors.newSingleThreadExecutor(r -> new Thread(r, "echo-client"));
        RtcMediaEngine a = new RtcMediaEngine(client);
        RtcMediaEngine b = new RtcMediaEngine(client);
        int exit = 1;
        try {
            long loadEnd = System.nanoTime() + TimeUnit.SECONDS.toNanos(15);
            while ((!a.available() || !b.available()) && System.nanoTime() < loadEnd) {
                Thread.sleep(50);
            }
            if (!a.available() || !b.available()) {
                System.out.println("RESULT native library unavailable (not loaded within 15 s)");
                return;
            }
            System.out.println("microphones: " + labels(a.microphones()));
            System.out.println("speakers:    " + labels(a.speakers()));
            b.setMicMuted(true);
            a.setVolume(0f);
            b.setVolume(0.3f);

            Printer pa = new Printer("A");
            Printer pb = new Printer("B");
            PeerLink[] links = client.submit(() -> {
                RelayConfig rb = given ? new RelayConfig(turn, username.strip(), credential.strip())
                        : relay(turn, secret, expiry + ":echo-b");
                RelayConfig ra = given ? rb : relay(turn, secret, expiry + ":echo-a");
                PeerLink lb = b.open(UUID.randomUUID(), rb, false, false, pb);
                pa.other.set(lb);
                PeerLink la = a.open(UUID.randomUUID(), ra, true, false, pa);
                pb.other.set(la);
                return new PeerLink[] {la, lb};
            }).get(5, TimeUnit.SECONDS);

            long end = System.nanoTime() + TimeUnit.SECONDS.toNanos(20);
            while (System.nanoTime() < end && (pa.state != PeerLink.State.CONNECTED
                    || pb.state != PeerLink.State.CONNECTED) && pa.state != PeerLink.State.FAILED
                    && pb.state != PeerLink.State.FAILED) {
                Thread.sleep(100);
            }
            if (pa.state != PeerLink.State.CONNECTED || pb.state != PeerLink.State.CONNECTED) {
                System.out.println("RESULT not connected: A=" + pa.state + " B=" + pb.state);
            } else {
                boolean relayed = printPair("A", ((RtcPeerLink) links[0]).stats().get(5, TimeUnit.SECONDS))
                        & printPair("B", ((RtcPeerLink) links[1]).stats().get(5, TimeUnit.SECONDS));
                System.out.println("playing the microphone back for 10 s (keep the volume low)");
                for (int i = 1; i <= 10; i++) {
                    Thread.sleep(1000);
                    System.out.printf("t=%2ds mic level (A source)=%s  heard level (B inbound)=%s%n", i,
                            level(((RtcPeerLink) links[0]).stats().get(5, TimeUnit.SECONDS),
                                    RTCStatsType.MEDIA_SOURCE),
                            level(((RtcPeerLink) links[1]).stats().get(5, TimeUnit.SECONDS),
                                    RTCStatsType.INBOUND_RTP));
                }
                System.out.println("RESULT " + (relayed ? "relay/relay" : "NOT relay/relay"));
                exit = relayed ? 0 : 1;
            }
            client.submit(links[0]::close).get();
            client.submit(links[1]::close).get();
        } finally {
            a.close();
            b.close();
            client.shutdown();
        }
        System.exit(exit);
    }

    static RelayConfig relay(List<String> urls, String secret, String username) throws Exception {
        Mac mac = Mac.getInstance("HmacSHA1");
        mac.init(new SecretKeySpec(secret.getBytes(StandardCharsets.UTF_8), "HmacSHA1"));
        String credential = Base64.getEncoder().encodeToString(mac.doFinal(username.getBytes(StandardCharsets.UTF_8)));
        return new RelayConfig(urls, username, credential);
    }

    private static String labels(List<AudioDevice> devices) {
        return devices.stream().map(AudioDevice::label).toList().toString();
    }

    private static boolean printPair(String name, RTCStatsReport report) {
        if (report == null) {
            System.out.println(name + " no stats");
            return false;
        }
        Map<String, RTCStats> all = report.getStats();
        for (RTCStats s : all.values()) {
            if (s.getType() == RTCStatsType.TRANSPORT) {
                Object pairId = s.getAttributes().get("selectedCandidatePairId");
                RTCStats pair = pairId == null ? null : all.get(pairId.toString());
                if (pair != null) {
                    RTCStats local = all.get(String.valueOf(pair.getAttributes().get("localCandidateId")));
                    RTCStats remote = all.get(String.valueOf(pair.getAttributes().get("remoteCandidateId")));
                    String l = describe(local);
                    String r = describe(remote);
                    System.out.println(name + " selected pair: local " + l + " <-> remote " + r);
                    return local != null && remote != null
                            && "relay".equals(local.getAttributes().get("candidateType"))
                            && "relay".equals(remote.getAttributes().get("candidateType"));
                }
            }
        }
        System.out.println(name + " no selected candidate pair");
        return false;
    }

    private static String describe(RTCStats c) {
        if (c == null) {
            return "?";
        }
        Map<String, Object> m = c.getAttributes();
        return m.get("candidateType") + " " + m.get("protocol") + " " + m.get("address") + ":" + m.get("port")
                + (m.get("relayProtocol") != null ? " (to relay over " + m.get("relayProtocol") + ")" : "");
    }

    private static String level(RTCStatsReport report, RTCStatsType type) {
        if (report != null) {
            for (RTCStats s : report.getStats().values()) {
                if (s.getType() == type && "audio".equals(s.getAttributes().get("kind"))) {
                    Object v = s.getAttributes().get("audioLevel");
                    return v instanceof Number n ? String.format("%.3f", n.doubleValue()) : "-";
                }
            }
        }
        return "-";
    }

    private static final class Printer implements PeerLink.Listener {
        final String name;
        final AtomicReference<PeerLink> other = new AtomicReference<>();
        volatile PeerLink.State state = PeerLink.State.CONNECTING;

        Printer(String name) {
            this.name = name;
        }

        @Override
        public void localDescription(SignalKind kind, String sdp) {
            System.out.println(name + " sends " + kind + " (" + sdp.length() + " chars, sanitised)");
            other.get().remoteDescription(kind, sdp);
        }

        @Override
        public void localCandidate(String candidate) {
            System.out.println(name + " sends " + candidate);
            other.get().remoteCandidate(candidate);
        }

        @Override
        public void state(PeerLink.State s) {
            System.out.println(name + " state " + s);
            state = s;
        }
    }
}
