package com.elongatedorange.ophone.core.online;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class ServerHashTest {
    @Test
    void sameServerDifferentCaseAndDefaultPortHashEqual() {
        assertEquals(ServerHash.of("Play.Example.net"), ServerHash.of("play.example.net:25565"));
        assertEquals(ServerHash.of("play.example.net"), ServerHash.of("  play.example.net  "));
    }

    @Test
    void differentPortsDiffer() {
        assertNotEquals(ServerHash.of("play.example.net:25565"), ServerHash.of("play.example.net:25566"));
    }

    @Test
    void nullAndBlankAreNull() {
        assertNull(ServerHash.of(null));
        assertNull(ServerHash.of(""));
        assertNull(ServerHash.of("   "));
    }

    @Test
    void hashIs64LowercaseHex() {
        String hash = ServerHash.of("play.example.net");
        assertTrue(hash.matches("[0-9a-f]{64}"), hash);
    }

    @Test
    void emptyPortIsTheDefaultPort() {
        assertEquals(ServerHash.of("play.example.net"), ServerHash.of("play.example.net:"));
        assertEquals(ServerHash.of("[2001:db8::1]"), ServerHash.of("[2001:db8::1]:"));
    }

    @Test
    void bracketedAndBareIpv6WithDefaultPortHashEqual() {
        String bracketed = ServerHash.of("[2001:db8::1]");
        assertEquals(bracketed, ServerHash.of("[2001:db8::1]:25565"));
        assertEquals(bracketed, ServerHash.of("2001:db8::1"));
        assertEquals(bracketed, ServerHash.of("[2001:DB8::1]"));
        assertNotEquals(bracketed, ServerHash.of("[2001:db8::1]:25566"));
        assertEquals(ServerHash.of("[::1]"), ServerHash.of("::1"));
        assertEquals(ServerHash.of("[::1]"), ServerHash.of("[::1]:25565"));
    }

    @Test
    void localAddressesHaveNoRoom() {
        for (String local : new String[] {
                "localhost", "LOCALHOST:25565", "127.0.0.1", "127.8.9.10:25570", "[::1]", "[::1]:25565", "::1",
                "10.0.0.5", "172.16.0.1", "172.31.255.255:25565", "192.168.1.20:25565",
                "169.254.3.4", "[fe80::1]", "fe80::abcd", "[fd12:3456::1]:25565", "fc00::1",
                "0.0.0.0", "[::]", "[::ffff:192.168.1.1]"}) {
            assertTrue(ServerHash.isLocal(local), local);
            assertNull(ServerHash.room(local), local);
        }
    }

    @Test
    void publicAddressesAndHostnamesHaveARoom() {
        for (String open : new String[] {
                "play.example.net", "mc.localhost.example.com", "172.32.0.1", "172.15.255.255",
                "8.8.8.8:25565", "[2001:db8::1]", "192.169.0.1", "11.0.0.1",
                "1:2:3:4:5:6:7:8:9"}) {
            assertFalse(ServerHash.isLocal(open), open);
            assertEquals(ServerHash.of(open), ServerHash.room(open), open);
        }
    }

    @Test
    void blankHasNoRoom() {
        assertNull(ServerHash.room(null));
        assertNull(ServerHash.room(" "));
    }

    private static final String[] NOT_LITERALS = {
            "300.1.1.1", "g::1", "zz:zz:zz", "1.2.3", "999.999.999.999", "010.0.0.1", "1.2.3.4.5",
            "fe80::1%eth0", ":", "a:b", "localhost.", "::1x"};

    @Test
    void literalLookingHostNamesAreNotLiterals() {
        for (String host : NOT_LITERALS) {
            assertFalse(ServerHash.isStrictIpLiteral(host), host);
        }
        for (String host : new String[] {"1.2.3.4", "255.255.255.255", "0.0.0.0", "::1", "::", "fe80::1",
                "2001:db8::1", "::ffff:192.168.1.1", "1:2:3:4:5:6:7:8"}) {
            assertTrue(ServerHash.isStrictIpLiteral(host), host);
        }
    }

    @Test
    void literalLookingHostNamesHaveARoom() {
        for (String host : NOT_LITERALS) {
            if (host.equals("a:b") || host.equals("localhost.")) {
                continue;
            }
            assertFalse(ServerHash.isLocal(host), host);
            assertEquals(ServerHash.of(host), ServerHash.room(host), host);
        }
    }

    @Test
    void localOnlyNamesHaveNoRoom() {
        for (String name : new String[] {"raspberrypi", "RaspberryPi:25570", "localhost.", "a:b", "nas.local",
                "Games.LAN:25565", "mc.home.arpa", "build.internal", "mc.localhost", "minecraft.local.",
                "2130706433"}) {
            assertTrue(ServerHash.isLocal(name), name);
            assertNull(ServerHash.room(name), name);
        }
        for (String open : new String[] {"local.example.net", "lan.example.org", "internal.example.com",
                "mylan.example", "example.locals"}) {
            assertFalse(ServerHash.isLocal(open), open);
        }
    }

    @Test
    void anAddressWrittenWithOtherDigitsAndDotsIsTheAddressItStandsFor() {
        assertEquals(ServerHash.of("192.168.1.5"), ServerHash.of("\uFF11\uFF19\uFF12\uFF0E\uFF11\uFF16\uFF18\uFF0E\uFF11\uFF0E\uFF15"));
        assertEquals("192.168.1.5", ServerHash.host("\uFF11\uFF19\uFF12\uFF0E\uFF11\uFF16\uFF18\uFF0E\uFF11\uFF0E\uFF15"));
        assertTrue(ServerHash.isLocal("\uFF11\uFF19\uFF12\uFF0E\uFF11\uFF16\uFF18\uFF0E\uFF11\uFF0E\uFF15"));
        assertTrue(ServerHash.isLocal("192\u3002168\u30021\u30025"));
        assertTrue(ServerHash.isLocal("192\uFF61168\uFF611\uFF615:25565"));
        assertTrue(ServerHash.isLocal("192.168.1.5."), "a trailing dot");
        assertTrue(ServerHash.isLocal("\uFF11\uFF10.0.0.1\uFF1A\uFF12\uFF15\uFF15\uFF16\uFF15"));
        assertTrue(ServerHash.isLocal("\uFF3B::1\uFF3D"));
        assertEquals("203.0.113.7", ServerHash.host("203\u30020\u3002113\u30027"));
        assertEquals(ServerHash.of("203.0.113.7"), ServerHash.of("203\u30020\u3002113\u30027."));
        assertEquals(ServerHash.of("play.example.net"), ServerHash.of("play.example.net."));
        assertEquals(ServerHash.of("play.example.net"), ServerHash.of("\uFF50lay\u3002example\uFF0Enet"));
    }

    @Test
    void everyTrailingDotIsDroppedNotJustOne() {
        assertEquals("203.0.113.7", ServerHash.host("203.0.113.7..."));
        assertEquals("203.0.113.7", ServerHash.host("203.0.113.7..:25565"));
        assertEquals(ServerHash.of("203.0.113.7"), ServerHash.of("203.0.113.7...."));
        assertEquals(ServerHash.of("play.example.net:25570"), ServerHash.of("play.example.net...:25570"));
        assertEquals("play.example.net", ServerHash.host("play.example.net.."));
        assertTrue(ServerHash.isLocal("192.168.1.5..."), "still the private address it is");
        assertTrue(ServerHash.isLocal("127.0.0.1.."));
        assertTrue(ServerHash.isLocal("localhost..."));
        assertTrue(ServerHash.isLocal("nas.local.."));
        assertNull(ServerHash.room("10.0.0.1...:25565"));
        assertEquals("2001:db8::1", ServerHash.host("[2001:db8::1]"), "an IPv6 address is left as it is");
    }

    @Test
    void anInternationalisedHostIsReadInItsAsciiForm() {
        assertEquals("xn--bcher-kva.example", ServerHash.host("B\u00FCcher.example:25565"));
        assertEquals(ServerHash.of("xn--bcher-kva.example"), ServerHash.of("b\u00FCcher.example"));
        assertFalse(ServerHash.isLocal("b\u00FCcher.example"));
        assertTrue(ServerHash.isLocal("b\u00FCcher"), "without a dot it is a name of one network");
    }

    @Test
    void aHostWithNoAsciiFormHasNoRoomAndNoName() {
        for (String bad : new String[] {"a\u202Eb.example.net", "\uD83D.example.net", "\u00E9".repeat(70) + ".example.net"}) {
            assertNull(ServerHash.host(bad), bad);
            assertNull(ServerHash.of(bad), bad);
            assertNull(ServerHash.room(bad), bad);
            assertFalse(ServerHash.isLocal(bad), bad);
        }
    }
}
