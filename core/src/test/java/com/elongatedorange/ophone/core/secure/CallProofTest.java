package com.elongatedorange.ophone.core.secure;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.security.SecureRandom;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class CallProofTest {
    private static final SecureRandom RANDOM = new SecureRandom();
    private static final Identity ALICE = Identity.generate(RANDOM);
    private static final Identity MALLORY = Identity.generate(RANDOM);
    private static final UUID FROM = UUID.randomUUID();
    private static final UUID TO = UUID.randomUUID();
    private static final String CALL = "call-1";
    private static final String PRINT_A =
            "4A:AD:B9:B1:3F:82:18:3B:54:02:12:DF:3E:5D:49:6B:19:E5:7C:AB:4A:AD:B9:B1:3F:82:18:3B:54:02:12:DF";
    private static final String PRINT_B =
            "5B:AD:B9:B1:3F:82:18:3B:54:02:12:DF:3E:5D:49:6B:19:E5:7C:AB:4A:AD:B9:B1:3F:82:18:3B:54:02:12:DF";

    private static String sdp(String... fingerprintLines) {
        StringBuilder out = new StringBuilder();
        out.append("v=0\r\n");
        out.append("o=- 4611731400430051336 2 IN IP4 127.0.0.1\r\n");
        out.append("s=-\r\n");
        out.append("t=0 0\r\n");
        out.append("a=group:BUNDLE 0\r\n");
        out.append("m=audio 9 UDP/TLS/RTP/SAVPF 111\r\n");
        out.append("c=IN IP4 0.0.0.0\r\n");
        out.append("a=ice-ufrag:abcd\r\n");
        out.append("a=ice-pwd:efghijklmnopqrstuvwxyz01\r\n");
        for (String line : fingerprintLines) {
            out.append(line).append("\r\n");
        }
        out.append("a=setup:actpass\r\n");
        out.append("a=mid:0\r\n");
        out.append("a=rtpmap:111 opus/48000/2\r\n");
        return out.toString();
    }

    private static final String SDP = sdp("a=fingerprint:sha-256 " + PRINT_A);

    private static byte[] proof(String sdp) {
        return CallProof.sign(ALICE, CALL, FROM, TO, "OFFER", sdp).orElseThrow();
    }

    private static boolean verifies(String sdp, byte[] proof) {
        return CallProof.verify(ALICE.signKey(), CALL, FROM, TO, "OFFER", sdp, proof);
    }

    @Test
    void anHonestProofVerifies() {
        byte[] proof = proof(SDP);
        assertEquals(64, proof.length);
        assertTrue(verifies(SDP, proof));
    }

    @Test
    void aChangedFingerprintFails() {
        assertFalse(verifies(sdp("a=fingerprint:sha-256 " + PRINT_B), proof(SDP)));
        assertFalse(verifies(sdp("a=fingerprint:sha-1 " + PRINT_A), proof(SDP)));
    }

    @Test
    void swappedFromAndToFails() {
        assertFalse(CallProof.verify(ALICE.signKey(), CALL, TO, FROM, "OFFER", SDP, proof(SDP)));
    }

    @Test
    void anOfferProofIsNotAnAnswerProof() {
        assertFalse(CallProof.verify(ALICE.signKey(), CALL, FROM, TO, "ANSWER", SDP, proof(SDP)));
        assertFalse(CallProof.verify(ALICE.signKey(), CALL, FROM, TO, "offer", SDP, proof(SDP)));
    }

    @Test
    void anotherCallIdFails() {
        assertFalse(CallProof.verify(ALICE.signKey(), "call-2", FROM, TO, "OFFER", SDP, proof(SDP)));
    }

    @Test
    void anotherSignerFails() {
        byte[] forged = CallProof.sign(MALLORY, CALL, FROM, TO, "OFFER", SDP).orElseThrow();
        assertFalse(verifies(SDP, forged));
        assertFalse(CallProof.verify(MALLORY.signKey(), CALL, FROM, TO, "OFFER", SDP, proof(SDP)));
    }

    @Test
    void anExtraFingerprintLineFails() {
        byte[] proof = proof(SDP);
        assertFalse(verifies(sdp("a=fingerprint:sha-256 " + PRINT_A, "a=fingerprint:sha-256 " + PRINT_B), proof));
        assertFalse(verifies(SDP + "a=fingerprint:sha-256 " + PRINT_B + "\r\n", proof));
        assertFalse(verifies(SDP + "  A=Fingerprint:sha-256 " + PRINT_B, proof));
        assertFalse(verifies(SDP.replace("s=-\r\n", "s=-\ra=fingerprint:sha-256 " + PRINT_B + "\r"), proof));
    }

    @Test
    void aRemovedFingerprintLineFails() {
        String two = sdp("a=fingerprint:sha-256 " + PRINT_A, "a=fingerprint:sha-256 " + PRINT_B);
        assertFalse(verifies(SDP, CallProof.sign(ALICE, CALL, FROM, TO, "OFFER", two).orElseThrow()));
    }

    @Test
    void lineEndingsAndAttributeOrderElsewhereDoNotMatter() {
        byte[] proof = proof(SDP);
        assertTrue(verifies(SDP.replace("\r\n", "\n"), proof));
        assertTrue(verifies(SDP.replace("a=setup:actpass\r\na=mid:0\r\n", "a=mid:0\r\na=setup:actpass\r\n"), proof));
        assertTrue(verifies(SDP.replace("a=ice-ufrag:abcd", "a=ice-ufrag:wxyz"), proof));
        assertTrue(verifies("a=fingerprint:sha-256 " + PRINT_A, proof));
    }

    @Test
    void algorithmAndHexCaseAreNormalised() {
        byte[] proof = proof(SDP);
        assertTrue(verifies(sdp("a=fingerprint:SHA-256 " + PRINT_A.toLowerCase()), proof));
        assertTrue(verifies(sdp("a=fingerprint:sha-256   " + PRINT_A + "  "), proof));
    }

    @Test
    void fingerprintOrderAndRepeatsDoNotMatter() {
        String ab = sdp("a=fingerprint:sha-256 " + PRINT_A, "a=fingerprint:sha-256 " + PRINT_B);
        String ba = sdp("a=fingerprint:sha-256 " + PRINT_B, "a=fingerprint:sha-256 " + PRINT_A);
        String aab = sdp("a=fingerprint:sha-256 " + PRINT_A, "a=fingerprint:sha-256 " + PRINT_A,
                "a=fingerprint:sha-256 " + PRINT_B);
        byte[] proof = CallProof.sign(ALICE, CALL, FROM, TO, "OFFER", ab).orElseThrow();
        assertTrue(verifies(ba, proof));
        assertTrue(verifies(aab, proof));
    }

    @Test
    void noFingerprintCannotBeSignedOrVerified() {
        String none = sdp();
        assertTrue(CallProof.sign(ALICE, CALL, FROM, TO, "OFFER", none).isEmpty());
        assertTrue(CallProof.sign(ALICE, CALL, FROM, TO, "OFFER", "").isEmpty());
        assertTrue(CallProof.sign(ALICE, CALL, FROM, TO, "OFFER", null).isEmpty());
        assertFalse(verifies(none, proof(SDP)));
        assertFalse(verifies(null, proof(SDP)));
    }

    @Test
    void aMalformedFingerprintLineCannotBeSignedOrVerified() {
        for (String bad : List.of(
                "a=fingerprint:sha-256",
                "a=fingerprint:",
                "a=fingerprint:sha-256 ZZ:11",
                "a=fingerprint:sha-256 " + PRINT_A + " extra",
                "a=fingerprint:sha-256 4A:AD:")) {
            assertTrue(CallProof.sign(ALICE, CALL, FROM, TO, "OFFER", sdp(bad)).isEmpty(), bad);
            String mixed = sdp("a=fingerprint:sha-256 " + PRINT_A, bad);
            assertTrue(CallProof.sign(ALICE, CALL, FROM, TO, "OFFER", mixed).isEmpty(), bad);
            assertFalse(verifies(mixed, proof(SDP)), bad);
        }
    }

    @Test
    void hostileInputNeverThrows() {
        byte[] proof = proof(SDP);
        assertFalse(verifies(SDP, null));
        assertFalse(verifies(SDP, new byte[10]));
        assertFalse(CallProof.verify(null, CALL, FROM, TO, "OFFER", SDP, proof));
        assertFalse(CallProof.verify(new byte[32], CALL, FROM, TO, "OFFER", SDP, proof));
        assertFalse(CallProof.verify(ALICE.signKey(), null, FROM, TO, "OFFER", SDP, proof));
        assertFalse(CallProof.verify(ALICE.signKey(), CALL, null, TO, "OFFER", SDP, proof));
        assertFalse(CallProof.verify(ALICE.signKey(), CALL, FROM, TO, null, SDP, proof));
    }

    @Test
    void fieldBoundariesAreNotAmbiguous() {
        byte[] proof = CallProof.sign(ALICE, "ab", FROM, TO, "c", SDP).orElseThrow();
        assertFalse(CallProof.verify(ALICE.signKey(), "a", FROM, TO, "bc", SDP, proof));
        assertTrue(CallProof.verify(ALICE.signKey(), "ab", FROM, TO, "c", SDP, proof));
    }
}
