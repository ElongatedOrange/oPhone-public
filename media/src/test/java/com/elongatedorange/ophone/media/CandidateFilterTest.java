package com.elongatedorange.ophone.media;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.elongatedorange.ophone.protocol.IceRules;
import org.junit.jupiter.api.Test;

class CandidateFilterTest {
    private static final String HOST = "candidate:1 1 udp 2122260223 192.168.1.20 50000 typ host generation 0";
    private static final String SRFLX =
            "candidate:2 1 udp 1686052607 203.0.113.7 50000 typ srflx raddr 192.168.1.20 rport 50000 generation 0";
    private static final String RELAY =
            "candidate:3 1 udp 41885439 198.51.100.4 49170 typ relay raddr 203.0.113.7 rport 50000 generation 0";

    @Test
    void outgoingKeepsOnlyRelayCandidatesWithTheRelatedAddressHidden() {
        assertNull(RtcPeerLink.outgoingCandidate(HOST, true));
        assertNull(RtcPeerLink.outgoingCandidate(SRFLX, true));
        assertNull(RtcPeerLink.outgoingCandidate(null, true));
        assertEquals("candidate:3 1 udp 41885439 198.51.100.4 49170 typ relay raddr 0.0.0.0 rport 0 generation 0",
                RtcPeerLink.outgoingCandidate(RELAY, true));
    }

    @Test
    void incomingRefusesAnythingButAnAnonymisedRelayCandidate() {
        assertFalse(RtcPeerLink.incomingAllowed(HOST, true));
        assertFalse(RtcPeerLink.incomingAllowed(SRFLX, true));
        assertFalse(RtcPeerLink.incomingAllowed(RELAY, true), "related address not hidden");
        assertTrue(RtcPeerLink.incomingAllowed(RtcPeerLink.outgoingCandidate(RELAY, true), true));
    }

    private static final String CAPTURED_RELAY = "candidate:1693558974 1 udp 58401023 172.29.45.120 49171 typ relay"
            + " raddr 0.0.0.0 rport 0 generation 0 ufrag iRGG network-id 7";
    private static final String CAPTURED_O = "o=- 507171158136794338 2 IN IP4 127.0.0.1";
    private static final String CAPTURED_C = "c=IN IP4 0.0.0.0";

    @Test
    void realLibwebrtcRelayCandidatesPassUnchanged() {
        assertEquals(CAPTURED_RELAY, RtcPeerLink.outgoingCandidate(CAPTURED_RELAY, true));
        assertTrue(RtcPeerLink.incomingAllowed(CAPTURED_RELAY, true));
        String leaky = CAPTURED_RELAY.replace("raddr 0.0.0.0 rport 0", "raddr 192.168.1.20 rport 50321");
        assertFalse(RtcPeerLink.incomingAllowed(leaky, true));
        assertEquals(CAPTURED_RELAY, RtcPeerLink.outgoingCandidate(leaky, true));
    }

    @Test
    void realLibwebrtcDescriptionLinesAreMadeSafe() {
        String sdp = String.join("\r\n", "v=0", CAPTURED_O, "s=-", "t=0 0", "m=audio 9 UDP/TLS/RTP/SAVPF 111",
                CAPTURED_C, "a=rtcp:9 IN IP4 0.0.0.0", "");
        assertTrue(IceRules.sdpAllowed(sdp), "127.0.0.1 in o= is allowed as libwebrtc writes it");
        String clean = IceRules.sanitiseSdp(sdp);
        assertTrue(clean.contains("o=- 507171158136794338 2 IN IP4 0.0.0.0\r\n")
                && clean.contains(CAPTURED_C + "\r\n"), clean);
        assertTrue(IceRules.sdpAllowed(clean));
    }

    @Test
    void peersOnDifferentRelayAddressesAreAcceptedBothWays() {
        String mine = "candidate:11 1 udp 41885439 192.0.2.10 51000 typ relay raddr 0.0.0.0 rport 0 generation 0";
        String theirs = "candidate:12 1 udp 41819903 198.51.100.200 62000 typ relay raddr 0.0.0.0 rport 0 generation 0";
        String theirs6 = "candidate:13 1 udp 41754367 2001:db8:5::9 40000 typ relay raddr 0.0.0.0 rport 0 generation 0";
        for (String c : new String[] {mine, theirs, theirs6}) {
            assertEquals(c, RtcPeerLink.outgoingCandidate(c, true));
            assertTrue(RtcPeerLink.incomingAllowed(c, true), c);
        }
        String named = theirs.replace("198.51.100.200", "turn.cloudflare.com");
        assertNull(RtcPeerLink.outgoingCandidate(named, true));
        assertFalse(RtcPeerLink.incomingAllowed(named, true));
        assertNull(RtcPeerLink.outgoingCandidate(theirs.replace("typ relay", "typ srflx"), true));
        assertFalse(RtcPeerLink.incomingAllowed(theirs.replace("typ relay", "typ prflx"), true));
    }

    @Test
    void theLoopbackTestEngineSkipsTheFilter() {
        assertEquals(HOST, RtcPeerLink.outgoingCandidate(HOST, false));
        assertTrue(RtcPeerLink.incomingAllowed(HOST, false));
    }
}
