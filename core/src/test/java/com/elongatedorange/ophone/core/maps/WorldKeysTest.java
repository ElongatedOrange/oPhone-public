package com.elongatedorange.ophone.core.maps;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.elongatedorange.ophone.core.online.ServerHash;
import com.elongatedorange.ophone.protocol.Limits;
import java.util.List;
import java.util.regex.Pattern;
import org.junit.jupiter.api.Test;

class WorldKeysTest {
    private static final Pattern SERVER = Pattern.compile("s-[0-9a-f]{24}");
    private static final Pattern SINGLE = Pattern.compile("w-[A-Za-z0-9_-]{0,32}-[0-9a-f]{8}");
    private static final byte[] SECRET = new byte[32];
    private static final byte[] OTHER_SECRET = new byte[32];

    static {
        for (int i = 0; i < 32; i++) {
            SECRET[i] = (byte) (i * 7 + 1);
            OTHER_SECRET[i] = (byte) (i * 5 + 3);
        }
    }

    private static String sha256(String text) {
        try {
            return java.util.HexFormat.of().formatHex(java.security.MessageDigest.getInstance("SHA-256")
                    .digest(text.getBytes(java.nio.charset.StandardCharsets.UTF_8)));
        } catch (java.security.NoSuchAlgorithmException e) {
            throw new AssertionError(e);
        }
    }

    private static final List<String> PRIVATE = List.of("localhost", "LocalHost:25565", "127.0.0.1", "127.0.0.1:25566",
            "10.0.0.5", "192.168.1.20:25565", "172.16.4.4", "169.254.1.1", "0.0.0.0", "::1", "[::1]:25565",
            "[fd00::12]:25565", "fe80::1");
    private static final List<String> NASTY = List.of("../../etc", "..\\..\\x", "a/b", "a\\b", "C:\\Users", "a:b", ".",
            "..", "", "   ", "con", "nul.txt", "a b", "wörld", "世界", "a\u0000b", "a\nb", "x".repeat(300), "~", "*?<>|\"",
            "New World (2)");

    @Test void aServerKeyIsTheSameForTheSameServerHoweverItsAddressIsWritten() {
        String key = WorldKeys.server(SECRET, "play.example.net");
        assertTrue(SERVER.matcher(key).matches(), key);
        assertEquals(key, WorldKeys.server(SECRET, "Play.Example.net:25565"));
        assertEquals(key, WorldKeys.server(SECRET, "  play.example.net  "));
        assertEquals(key, WorldKeys.server(SECRET.clone(), "play.example.net"));
        assertNotEquals(key, WorldKeys.server(SECRET, "play.example.net:25566"));
        assertNotEquals(key, WorldKeys.server(SECRET, "other.example.net"));
    }

    @Test void aServerKeyDependsOnTheInstallsSecret() {
        String key = WorldKeys.server(SECRET, "192.168.1.20");
        assertNotEquals(key, WorldKeys.server(OTHER_SECRET, "192.168.1.20"));
        assertNotEquals(WorldKeys.server(SECRET, "play.example.net"),
                WorldKeys.server(OTHER_SECRET, "play.example.net"));
    }

    @Test void aServerKeyIsNotAnythingThatCanBeWorkedOutFromTheAddressAlone() {
        for (String address : List.of("192.168.1.20", "10.0.0.5:25565", "localhost", "play.example.net")) {
            String key = WorldKeys.server(SECRET, address).substring(2);
            String room = ServerHash.of(address);
            assertFalse(room.contains(key), address + ": part of the room hash");
            assertFalse(room.startsWith(key.substring(0, 8)), address);
            for (String guess : List.of(address, address + ":25565", room)) {
                assertFalse(sha256(guess).contains(key), address + ": a plain hash of " + guess);
            }
        }
    }

    @Test void aServerKeyIsAKeyedHashOfTheNormalisedAddress() throws Exception {
        javax.crypto.Mac mac = javax.crypto.Mac.getInstance("HmacSHA256");
        mac.init(new javax.crypto.spec.SecretKeySpec(SECRET, "HmacSHA256"));
        String expected = java.util.HexFormat.of().formatHex(
                mac.doFinal(ServerHash.of("play.example.net").getBytes(java.nio.charset.StandardCharsets.UTF_8)));
        assertEquals("s-" + expected.substring(0, 24), WorldKeys.server(SECRET, "play.example.net"));
    }

    @Test void aServerKeyNeverHoldsTheAddressOrAPathCharacter() {
        for (String address : PRIVATE) {
            String key = WorldKeys.server(SECRET, address);
            assertTrue(SERVER.matcher(key).matches(), address + " -> " + key);
        }
        for (String address : NASTY) {
            String key = WorldKeys.server(SECRET, address);
            assertTrue(SERVER.matcher(key).matches(), address + " -> " + key);
        }
        assertTrue(SERVER.matcher(WorldKeys.server(SECRET, null)).matches());
        assertEquals(WorldKeys.server(SECRET, null), WorldKeys.server(SECRET, "  "));
        assertNotEquals(WorldKeys.server(SECRET, "192.168.1.20"), WorldKeys.server(SECRET, "192.168.1.21"));
    }

    @Test void thereIsNoServerKeyWithoutAProperSecret() {
        for (byte[] bad : new byte[][] {null, new byte[0], new byte[31]}) {
            assertThrows(IllegalArgumentException.class, () -> WorldKeys.server(bad, "play.example.net"));
        }
    }

    @Test void aSinglePlayerKeyKeepsAReadableFormOfTheFolderName() {
        String key = WorldKeys.singleplayer("New World");
        assertTrue(key.startsWith("w-New_World-"), key);
        assertTrue(SINGLE.matcher(key).matches(), key);
        assertEquals(key, WorldKeys.singleplayer("New World"));
        assertEquals("w-my-world_2-", WorldKeys.singleplayer("my-world_2").substring(0, 13));
    }

    @Test void foldersThatLookAlikeOnceCleanedStillGetDifferentKeys() {
        assertNotEquals(WorldKeys.singleplayer("New World"), WorldKeys.singleplayer("New_World"));
        assertNotEquals(WorldKeys.singleplayer("a/b"), WorldKeys.singleplayer("a\\b"));
        assertNotEquals(WorldKeys.singleplayer("x".repeat(300)), WorldKeys.singleplayer("x".repeat(301)));
        assertNotEquals(WorldKeys.singleplayer("世界"), WorldKeys.singleplayer("世间"));
    }

    @Test void aSinglePlayerKeyNeverHoldsAPathCharacter() {
        for (String folder : NASTY) {
            String key = WorldKeys.singleplayer(folder);
            assertTrue(SINGLE.matcher(key).matches(), folder + " -> " + key);
        }
        assertTrue(SINGLE.matcher(WorldKeys.singleplayer(null)).matches());
    }

    @Test void theTwoKindsOfKeyNeverCollide() {
        assertNotEquals(WorldKeys.server(SECRET, "abc"), WorldKeys.singleplayer("abc"));
        assertTrue(WorldKeys.singleplayer("s-0123456789abcdef01234567").startsWith("w-"));
    }

    @Test void everyKeyIsOneTheStoreAccepts() {
        assertTrue(WorldKeys.isKey(WorldKeys.server(SECRET, "play.example.net")));
        assertTrue(WorldKeys.isKey(WorldKeys.singleplayer("x".repeat(300))));
        assertTrue(WorldKeys.isKey(WorldKeys.singleplayer("")));
        for (String bad : new String[] {null, "", "..", "a/b", "a\\b", "a.b", "a b", "C:", "x".repeat(97)}) {
            assertFalse(WorldKeys.isKey(bad), String.valueOf(bad));
        }
    }

    @Test void theLabelIsTheHostAsWrittenInLowerCaseWithoutThePort() {
        assertEquals("play.example.net", WorldKeys.label("Play.Example.NET:25565"));
        assertEquals("play.example.net", WorldKeys.label("  play.example.net "));
        assertEquals("play.example.net", WorldKeys.label("play.example.net:"));
        assertEquals("mc.example.org", WorldKeys.label("mc.example.org:19132"));
    }

    @Test void aLongHostIsCutToTheLabelLimit() {
        String label = WorldKeys.label("a".repeat(100) + ".example.net:25565");
        assertEquals(Limits.LABEL_MAX, label.length());
        assertEquals("a".repeat(Limits.LABEL_MAX), label);
    }

    @Test void aPrivateAddressNeverAppearsInALabel() {
        for (String address : PRIVATE) {
            assertTrue(ServerHash.isLocal(address), address);
            assertEquals(WorldKeys.PRIVATE_LABEL, WorldKeys.label(address), address);
        }
        assertEquals("Private server", WorldKeys.PRIVATE_LABEL);
    }

    @Test void noNumericAddressAppearsInALabelPublicOnesIncluded() {
        for (String address : List.of("203.0.113.7", "203.0.113.7:25565", "198.51.100.200:4000", "[2001:db8::1]:25565",
                "2001:db8::1", "[2001:DB8::1]", "300.1.1.1", "1.2.3", "0x7f.1", "[fe80::1%eth0]:25565", "g::1")) {
            String label = WorldKeys.label(address);
            assertEquals(WorldKeys.SERVER_LABEL, label, address);
        }
        assertEquals("Server", WorldKeys.SERVER_LABEL);
    }

    @Test void aNumericAddressInOtherDigitsOrDotsIsStillNumeric() {
        assertEquals(WorldKeys.PRIVATE_LABEL, WorldKeys.label(
                "\uFF11\uFF19\uFF12\uFF0E\uFF11\uFF16\uFF18\uFF0E\uFF11\uFF0E\uFF15"));
        assertEquals(WorldKeys.SERVER_LABEL, WorldKeys.label("203\u30020\u3002113\u30027"));
        assertEquals(WorldKeys.SERVER_LABEL, WorldKeys.label("203\u30020\u3002113\u30027\uFF1A25565"));
        assertEquals(WorldKeys.SERVER_LABEL, WorldKeys.label("203.0.113.7."));
        assertEquals(WorldKeys.SERVER_LABEL, WorldKeys.label("\uFF12\uFF10\uFF13.0.113.7."));
        assertEquals(WorldKeys.PRIVATE_LABEL, WorldKeys.label("192.168.1.5."));
        assertEquals(WorldKeys.SERVER_LABEL, WorldKeys.label("\uFF3B2001:db8::1\uFF3D"));
    }

    @Test void anyNumberOfTrailingDotsLeavesANumericAddressNumeric() {
        for (String address : List.of("203.0.113.7..", "203.0.113.7...", "203.0.113.7....:25565", "203.0.113.7..:25565",
                "\uFF12\uFF10\uFF13.0.113.7\u3002\u3002", "0x7f.1..", "1.2.3...")) {
            assertEquals(WorldKeys.SERVER_LABEL, WorldKeys.label(address), address);
        }
        for (String address : List.of("192.168.1.5..", "192.168.1.5...", "10.0.0.1...:25565", "127.0.0.1....")) {
            assertEquals(WorldKeys.PRIVATE_LABEL, WorldKeys.label(address), address);
        }
        assertEquals("play.example.net", WorldKeys.label("play.example.net..."));
        assertEquals(WorldKeys.server(SECRET, "play.example.net"), WorldKeys.server(SECRET, "play.example.net..."));
        assertEquals(WorldKeys.server(SECRET, "203.0.113.7"), WorldKeys.server(SECRET, "203.0.113.7..."));
    }

    @Test void aNameThatSpellsOutAnIpv4AddressIsLabelledAsANumericAddress() {
        for (String address : List.of("203.0.113.7.nip.io", "203.0.113.7.nip.io:25565", "mc.203.0.113.7.sslip.io",
                "203.0.113.7.example.net.", "a.b.1.2.3.4.c.d", "999.0.113.7.nip.io", "001.002.003.004.example.net",
                "\uFF12\uFF10\uFF13.0.113.7.nip.io")) {
            String label = WorldKeys.label(address);
            assertEquals(WorldKeys.SERVER_LABEL, label, address);
        }
        for (String address : List.of("mc1.2.3.example.net", "1.2.3.example.net", "play1.2.3.4x.example.net",
                "s1.s2.s3.s4.example.net", "1234.5.6.example.net", "v1.20.4.play.example.net")) {
            assertEquals(ServerHash.host(address), WorldKeys.label(address), address);
        }
    }

    @Test void anInternationalisedHostIsLabelledInItsAsciiForm() {
        assertEquals("xn--bcher-kva.example", WorldKeys.label("B\u00FCcher.example:25565"));
        assertEquals("play.example.net", WorldKeys.label("\uFF30lay.example.net."));
    }

    @Test void aNameOfOneNetworkOnlyIsAPrivateServer() {
        for (String address : List.of("raspberrypi", "RaspberryPi:25565", "localhost", "nas.local", "games.lan:25570",
                "mc.home.arpa", "build.internal", "mc.localhost", "nas.local.")) {
            assertEquals(WorldKeys.PRIVATE_LABEL, WorldKeys.label(address), address);
        }
        assertEquals("local.example.net", WorldKeys.label("local.example.net"));
    }

    @Test void aHostWithNoAsciiFormStillHasItsOwnKey() {
        String one = WorldKeys.server(SECRET, "a\u202Eb.example.net");
        assertTrue(WorldKeys.isKey(one));
        assertFalse(one.equals(WorldKeys.server(SECRET, "c\u202Ed.example.net")));
        assertFalse(one.equals(WorldKeys.server(SECRET, null)));
    }

    @Test void aLabelIsNeverEmptyAndNeverHoldsAControlCharacter() {
        assertEquals(WorldKeys.SERVER_LABEL, WorldKeys.label(null));
        assertEquals(WorldKeys.SERVER_LABEL, WorldKeys.label("   "));
        assertEquals(WorldKeys.SERVER_LABEL, WorldKeys.label(":25565"));
        assertEquals("ab.example.net", WorldKeys.label("a\u0000b\u007f.example.net"));
        assertEquals(WorldKeys.SERVER_LABEL, WorldKeys.label("a\u0000b\u202e.example.net"), "no ASCII form");
        for (String address : NASTY) {
            String label = WorldKeys.label(address);
            assertFalse(label.isEmpty(), address);
            assertTrue(label.length() <= Limits.LABEL_MAX, address);
            for (int i = 0; i < label.length(); i++) {
                int type = Character.getType(label.charAt(i));
                assertFalse(type == Character.CONTROL || type == Character.FORMAT || type == Character.SURROGATE
                        || type == Character.LINE_SEPARATOR || type == Character.PARAGRAPH_SEPARATOR, address);
            }
        }
    }
}
