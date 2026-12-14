package com.elongatedorange.ophone.protocol;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class IceRulesTest {
    private static final String RELAY =
            "candidate:1 1 udp 41885439 203.0.113.5 50000 typ relay raddr 0.0.0.0 rport 0 generation 0 ufrag abcd";

    @Test
    void allowsAnonymisedRelay() {
        assertTrue(IceRules.candidateAllowed(RELAY));
        assertTrue(IceRules.candidateAllowed(RELAY.replace(" udp ", " UDP ")));
        assertTrue(IceRules.candidateAllowed(RELAY.replace(" udp ", " tcp ") + " tcptype passive"));
        assertTrue(IceRules.candidateAllowed("candidate:1 1 udp 41885439 203.0.113.5 50000 typ relay"));
        assertTrue(IceRules.candidateAllowed("candidate:1 1 udp 1 2001:db8::1 50000 typ relay generation 0"));
    }

    @Test
    void refusesEverythingElse() {
        assertFalse(IceRules.candidateAllowed(null));
        assertFalse(IceRules.candidateAllowed(""));
        for (String t : new String[] {"host", "srflx", "prflx", "RELAY", "Relay", "bogus"}) {
            assertFalse(IceRules.candidateAllowed(RELAY.replace("typ relay", "typ " + t)), t);
        }
        assertFalse(IceRules.candidateAllowed(RELAY.replace("raddr 0.0.0.0 rport 0", "raddr 198.51.100.7 rport 4242")));
        assertFalse(IceRules.candidateAllowed(RELAY.replace("rport 0", "rport 4242")));
        assertFalse(IceRules.candidateAllowed(RELAY.replace("raddr 0.0.0.0 rport 0", "raddr 0.0.0.0")));
        assertFalse(IceRules.candidateAllowed(
                "candidate:1 1 udp 1 3f2c0a7e-1111-2222-3333-444444444444.local 50000 typ host"));
        assertFalse(IceRules.candidateAllowed(RELAY + "\n"));
        assertFalse(IceRules.candidateAllowed(RELAY + "\r\na=candidate:2 1 udp 1 198.51.100.7 1 typ host"));
        assertFalse(IceRules.candidateAllowed(RELAY.replace("ufrag", "uf\u0007rag")));
        assertFalse(IceRules.candidateAllowed(RELAY.replace("ufrag", "uf\trag")));
        assertFalse(IceRules.candidateAllowed(RELAY + "  "));
        assertFalse(IceRules.candidateAllowed(RELAY.replace("udp 4", "udp  4")));
        assertFalse(IceRules.candidateAllowed(RELAY.replace(" udp ", " sctp ")));
        assertFalse(IceRules.candidateAllowed(RELAY.replace("candidate:1", "candidate:")));
        assertFalse(IceRules.candidateAllowed("a=" + RELAY));
        assertFalse(IceRules.candidateAllowed(RELAY.replace("50000", "70000")));
        assertFalse(IceRules.candidateAllowed(RELAY.replace(" 1 udp", " x udp")));
        assertFalse(IceRules.candidateAllowed(RELAY + " raddr 198.51.100.7 rport 4242"));
        assertFalse(IceRules.candidateAllowed(
                "candidate:1 1 udp 1 203.0.113.5 50000 typ relay generation 0 raddr 198.51.100.7 rport 4242"));
        assertFalse(IceRules.candidateAllowed(RELAY + " dangling"));
        String longOne = RELAY + " ufrag2 " + "x".repeat(Limits.CANDIDATE_MAX);
        assertFalse(IceRules.candidateAllowed(longOne));
    }

    @Test
    void limitIsInclusive() {
        String base = "candidate:1 1 udp 1 203.0.113.5 50000 typ relay generation 0 ufrag ";
        String atLimit = base + "x".repeat(Limits.CANDIDATE_MAX - base.length());
        assertEquals(Limits.CANDIDATE_MAX, atLimit.length());
        assertTrue(IceRules.candidateAllowed(atLimit));
        assertFalse(IceRules.candidateAllowed(atLimit + "x"));
    }

    @Test
    void sanitiseCandidate() {
        String leaky = RELAY.replace("raddr 0.0.0.0 rport 0", "raddr 198.51.100.7 rport 4242");
        String clean = IceRules.sanitiseCandidate(leaky);
        assertEquals(RELAY, clean);
        assertTrue(IceRules.candidateAllowed(clean));
        assertEquals(RELAY, IceRules.sanitiseCandidate(RELAY));
        assertEquals("candidate:1 1 udp 1 203.0.113.5 50000 typ relay",
                IceRules.sanitiseCandidate("candidate:1 1 udp 1 203.0.113.5 50000 typ relay"));
        assertNull(IceRules.sanitiseCandidate(RELAY.replace("typ relay", "typ host")));
        assertNull(IceRules.sanitiseCandidate(RELAY.replace("typ relay", "typ srflx")));
        assertNull(IceRules.sanitiseCandidate(RELAY + "\n"));
        assertNull(IceRules.sanitiseCandidate(null));
        assertNull(IceRules.sanitiseCandidate("candidate:1 1 udp 1 203.0.113.5 50000 typ relay generation 0 raddr 1.2.3.4 rport 5"));
        String v6 = IceRules.sanitiseCandidate("candidate:1 1 udp 1 203.0.113.5 50000 typ relay raddr 2001:db8::9 rport 7");
        assertNotNull(v6);
        assertTrue(IceRules.candidateAllowed(v6));
    }

    @Test
    void candidateAddressMustBeALiteral() {
        String bare = "candidate:1 1 udp 1 ADDR 50000 typ relay raddr 0.0.0.0 rport 0 generation 0";
        for (String ok : new String[] {"203.0.113.5", "0.0.0.0", "255.255.255.255", "2001:db8::1", "::1", "::",
                "2001:DB8:0:0:0:0:0:1", "fe80::1:2:3:4", "::ffff:192.0.2.1", "64:ff9b::192.0.2.33", "1:2:3:4:5:6:7::"}) {
            assertTrue(IceRules.candidateAllowed(bare.replace("ADDR", ok)), ok);
            assertEquals(bare.replace("ADDR", ok), IceRules.sanitiseCandidate(bare.replace("ADDR", ok)), ok);
        }
        for (String bad : new String[] {"relay.example.com", "localhost", "example", "a.b.c.d",
                "3f2c0a7e-1111-2222-3333-444444444444.local", "host.local", "203.0.113.5.example.com", "203.0.113",
                "203.0.113.5.6", "203.0.113.256", "203.0.113.05", "203.0.113.", "0x7f.0.0.1", "2130706433",
                "[2001:db8::1]", "2001:db8::1%eth0", "2001:db8:::1", "2001::db8::1", "1:2:3:4:5:6:7:8:9", "1:2:3:4:5:6:7",
                "12345::1", "g::1", ":1", "1:", "::ffff:192.0.2.256", "1:2:3:4:5:6:7:192.0.2.1", "192.0.2.1::",
                "203.0.113.5,198.51.100.7", "203.0.113.5/24"}) {
            assertFalse(IceRules.candidateAllowed(bare.replace("ADDR", bad)), bad);
            assertNull(IceRules.sanitiseCandidate(bare.replace("ADDR", bad)), bad);
        }
        String related = "candidate:1 1 udp 1 203.0.113.5 50000 typ relay raddr ADDR rport 7";
        assertNull(IceRules.sanitiseCandidate(related.replace("ADDR", "pc.example.com")));
        assertNull(IceRules.sanitiseCandidate(related.replace("ADDR", "abc.local")));
        assertEquals(related.replace("ADDR", "0.0.0.0").replace("rport 7", "rport 0"),
                IceRules.sanitiseCandidate(related.replace("ADDR", "2001:db8::9")));
    }

    @Test
    void candidateRegressions() {
        String v6 = "candidate:1 1 udp 41885439 2001:db8:1::5 50000 typ relay raddr 0.0.0.0 rport 0 generation 0";
        assertTrue(IceRules.candidateAllowed(v6));
        String v6Related = v6.replace("raddr 0.0.0.0", "raddr ::");
        assertFalse(IceRules.candidateAllowed(v6Related));
        assertEquals(v6, IceRules.sanitiseCandidate(v6Related));
        assertTrue(IceRules.candidateAllowed(IceRules.sanitiseCandidate(v6Related)));
        assertFalse(IceRules.candidateAllowed(RELAY.replace("raddr 0.0.0.0", "raddr ::")));
        assertFalse(IceRules.candidateAllowed(RELAY.replace("typ relay", "TYP relay")));
        assertFalse(IceRules.candidateAllowed(RELAY.replace("typ relay", "Typ relay")));
        assertNull(IceRules.sanitiseCandidate(RELAY.replace("typ relay", "TYP relay")));
        assertFalse(IceRules.candidateAllowed(RELAY.replace("raddr", "RADDR")));
        assertFalse(IceRules.candidateAllowed(RELAY.replace("rport", "RPORT")));
        assertFalse(IceRules.candidateAllowed(RELAY.replace("typ relay", "typ  relay")));
        assertFalse(IceRules.candidateAllowed(RELAY.replace(" typ", "  typ")));
        assertFalse(IceRules.candidateAllowed(" " + RELAY));
        assertFalse(IceRules.candidateAllowed(RELAY + " "));
        assertFalse(IceRules.candidateAllowed(RELAY.replace(" typ", "\u00a0typ")));
        assertNull(IceRules.sanitiseCandidate(RELAY.replace("typ relay", "typ  relay")));
        assertFalse(IceRules.candidateAllowed(RELAY + " ufrag2 raddr"));
        String captured = "candidate:1693558974 1 udp 58401023 172.29.45.120 49171 typ relay raddr 0.0.0.0 rport 0"
                + " generation 0 ufrag iRGG network-id 7";
        assertTrue(IceRules.candidateAllowed(captured));
        assertEquals(captured, IceRules.sanitiseCandidate(captured));
    }

    @Test
    void sdpRegressions() {
        assertFalse(IceRules.sdpAllowed(SDP + " a=candidate:1 1 udp 1 203.0.113.5 5 typ host\r\n"));
        assertFalse(IceRules.sdpAllowed(SDP.replace("c=IN IP4 0.0.0.0", "c=IN IP4 0.0.0.0 198.51.100.7")));
        assertFalse(IceRules.sdpAllowed(SDP.replace("IN IP4 127.0.0.1", "IN IP4 127.0.0.1 extra")));
        assertFalse(IceRules.sdpAllowed(SDP.replace("IN IP4 127.0.0.1", "IN IP4")));
        assertFalse(IceRules.sdpAllowed(SDP.replace("127.0.0.1", "pc.example.com")));
        assertFalse(IceRules.sdpAllowed(SDP.replace("127.0.0.1", "abc.local")));
        assertFalse(IceRules.sdpAllowed(SDP.replace("c=IN IP4 0.0.0.0", "c=IN IP4 pc.example.com")));
        assertFalse(IceRules.sdpAllowed(SDP.replace("a=rtcp:9 IN IP4 0.0.0.0", "a=rtcp:9 IN IP4 abc.local")));
        String named = SDP.replace("127.0.0.1", "pc.example.com").replace("c=IN IP4 0.0.0.0", "c=IN IP4 abc.local");
        assertEquals(SDP.replace("127.0.0.1", "0.0.0.0"), IceRules.sanitiseSdp(named));
        assertNull(IceRules.sanitiseSdp(SDP.replace("c=IN IP4 0.0.0.0", "c=IN IP4 0.0.0.0 198.51.100.7")));
    }

    private static final String SDP = String.join("\r\n",
            "v=0",
            "o=- 4611731400430051336 2 IN IP4 127.0.0.1",
            "s=-",
            "t=0 0",
            "m=audio 9 UDP/TLS/RTP/SAVPF 111",
            "c=IN IP4 0.0.0.0",
            "a=rtcp:9 IN IP4 0.0.0.0",
            "a=ice-ufrag:abcd",
            "a=mid:0",
            "") ;

    @Test
    void sdpAllowed() {
        assertTrue(IceRules.sdpAllowed(SDP));
        assertTrue(IceRules.sdpAllowed(SDP.replace("\r\n", "\n")));
        assertTrue(IceRules.sdpAllowed(SDP.replace("IN IP4 0.0.0.0", "IN IP6 ::")));
        assertTrue(IceRules.sdpAllowed(SDP.replace("127.0.0.1", "0.0.0.0")));
        assertTrue(IceRules.sdpAllowed(SDP.replace("IN IP4 127.0.0.1", "IN IP6 ::")));
        assertFalse(IceRules.sdpAllowed(null));
        assertFalse(IceRules.sdpAllowed(SDP + "a=candidate:1 1 udp 1 203.0.113.5 5 typ relay\r\n"));
        assertFalse(IceRules.sdpAllowed(SDP + "a=candidate:1 1 udp 1 203.0.113.5 5 typ relay"));
        assertFalse(IceRules.sdpAllowed(SDP + "a=remote-candidates:1 198.51.100.7 5\r\n"));
        assertFalse(IceRules.sdpAllowed(SDP.replace("c=IN IP4 0.0.0.0", "c=IN IP4 198.51.100.7")));
        assertFalse(IceRules.sdpAllowed(SDP.replace("c=IN IP4 0.0.0.0", "c=IN IP6 2001:db8::1")));
        assertFalse(IceRules.sdpAllowed(SDP.replace("c=IN IP4 0.0.0.0", "c=IN IP4 0.0.0.0/127")));
        assertFalse(IceRules.sdpAllowed(SDP.replace("127.0.0.1", "198.51.100.7")));
        assertFalse(IceRules.sdpAllowed(SDP.replace("o=- 4611731400430051336 2 IN IP4 127.0.0.1", "o=garbage")));
        assertFalse(IceRules.sdpAllowed(SDP.replace("a=rtcp:9 IN IP4 0.0.0.0", "a=rtcp:9 IN IP4 198.51.100.7")));
        assertFalse(IceRules.sdpAllowed(SDP + "a=x\ra=candidate:1 1 udp 1 203.0.113.5 5 typ host\r\n"));
        assertFalse(IceRules.sdpAllowed("x".repeat(Limits.SDP_MAX + 1)));
    }

    @Test
    void sanitiseSdpKeepsOtherLinesByteForByte() {
        String leaky = SDP.replace("127.0.0.1", "198.51.100.7")
                .replace("c=IN IP4 0.0.0.0", "c=IN IP4 198.51.100.7")
                .replace("a=mid:0", "a=candidate:1 1 udp 1 198.51.100.7 5 typ host\r\na=mid:0")
                .replace("a=rtcp:9 IN IP4 0.0.0.0", "a=rtcp:9 IN IP4 198.51.100.7");
        String clean = IceRules.sanitiseSdp(leaky);
        assertNotNull(clean);
        assertTrue(IceRules.sdpAllowed(clean));
        assertEquals(SDP.replace("127.0.0.1", "0.0.0.0").replace("a=rtcp:9 IN IP4 0.0.0.0\r\n", ""), clean);
        assertEquals(SDP.replace("127.0.0.1", "0.0.0.0"), IceRules.sanitiseSdp(SDP));
        String mixed = "v=0\no=- 1 2 IN IP4 127.0.0.1\r\ns=-\nc=IN IP6 ::\r\nz=  odd  ";
        assertEquals("v=0\no=- 1 2 IN IP4 0.0.0.0\r\ns=-\nc=IN IP6 ::\r\nz=  odd  ", IceRules.sanitiseSdp(mixed));
        assertEquals("a=x\r\n", IceRules.sanitiseSdp("a=x\r\na=candidate:1 1 udp 1 198.51.100.7 5 typ host\r\n"));
        assertEquals("a=x\r", IceRules.sanitiseSdp("a=x\ra=candidate:1 1 udp 1 198.51.100.7 5 typ host"));
    }

    @Test
    void sanitiseSdpReturnsNullWhenUnsalvageable() {
        assertNull(IceRules.sanitiseSdp(null));
        assertNull(IceRules.sanitiseSdp("x".repeat(Limits.SDP_MAX + 1)));
        assertNull(IceRules.sanitiseSdp("o=garbage\r\n"));
    }
}
