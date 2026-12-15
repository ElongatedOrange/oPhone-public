package com.elongatedorange.ophone.core.secure;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.security.KeyFactory;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.PublicKey;
import java.security.SecureRandom;
import java.security.interfaces.EdECPublicKey;
import java.security.spec.EdECPublicKeySpec;
import java.security.spec.NamedParameterSpec;
import java.security.spec.XECPublicKeySpec;
import java.util.Arrays;
import java.util.HexFormat;
import java.util.Optional;
import org.junit.jupiter.api.Test;

class IdentityTest {
    private static final SecureRandom RANDOM = new SecureRandom();

    private static final String ALICE_PRIVATE = "77076d0a7318a57d3c16c17251b26645df4c2f87ebc0992ab177fba51db92c2a";
    private static final String ALICE_PUBLIC = "8520f0098930a754748b7ddcb43ef75a0dbf3a0d26381af4eba4a98eaa9b4e6a";
    private static final String BOB_PRIVATE = "5dab087e624a8a4b79e17f8b83800ee66f3bb1292618b6fd1c2f8b27ff88e0eb";
    private static final String BOB_PUBLIC = "de9edb7d7b7dc1b4d35b61c2ece435373f8343c85b78674dadfc7e146f882b4f";
    private static final String SHARED = "4a5d9d5ba4ce2de1728e3bf480350f25e07e21c947d19e3376f09b3c1e161742";

    private static final String[][] RFC8032 = {
        {
            "9d61b19deffd5a60ba844af492ec2cc44449c5697b326919703bac031cae7f60",
            "d75a980182b10ab7d54bfed3c964073a0ee172f3daa62325af021a68f707511a",
            "",
            "e5564300c360ac729086e2cc806e828a84877f1eb8e5d974d873e06522490155"
                    + "5fb8821590a33bacc61e39701cf9b46bd25bf5f0595bbe24655141438e7a100b"
        },
        {
            "4ccd089b28ff96da9db6c346ec114e0f5b8a319f35aba624da8cf6ed4fb8a6fb",
            "3d4017c3e843895a92b70aa74d1b7ebc9c982ccf2ec4968cc0cd55f12af4660c",
            "72",
            "92a009a9f0d4cab8720e820b5f642540a2b27b5416503f8fb3762223ebdb69da"
                    + "085ac1e43e15996e458f3613d0f11d8c387b2eaeb4302aeeb00d291612bb0c00"
        },
        {
            "c5aa8df43f9f837bedb7442f31dcb7b166d38535076f094b85ce3a2e0b4458f7",
            "fc51cd8e6218a1a38da47ed00230f0580816ed13ba3303ac5deb911548908025",
            "af82",
            "6291d657deec24024827e69c3abe01a30ce548a284743a445e3680d7db5ac3ac"
                    + "18ff9b538d16f290ae67f760984dc6594a7c15e9716ed28dc027beceea1ec40a"
        }
    };

    private static byte[] hex(String s) {
        return HexFormat.of().parseHex(s);
    }

    private static byte[] tail(byte[] encoded) {
        return Arrays.copyOfRange(encoded, encoded.length - 32, encoded.length);
    }

    @Test
    void rfc7748PublicKeysFromPrivateKeys() {
        assertArrayEquals(hex(ALICE_PUBLIC), Curves.x25519Public(hex(ALICE_PRIVATE)));
        assertArrayEquals(hex(BOB_PUBLIC), Curves.x25519Public(hex(BOB_PRIVATE)));
    }

    @Test
    void rfc7748SharedSecretBothWays() {
        assertArrayEquals(hex(SHARED), Curves.x25519(hex(ALICE_PRIVATE), hex(BOB_PUBLIC)).orElseThrow());
        assertArrayEquals(hex(SHARED), Curves.x25519(hex(BOB_PRIVATE), hex(ALICE_PUBLIC)).orElseThrow());
    }

    @Test
    void rawSealKeyDecodesToTheSameKeyTheJdkEncodes() throws Exception {
        KeyPairGenerator generator = KeyPairGenerator.getInstance("X25519");
        KeyFactory factory = KeyFactory.getInstance("X25519");
        for (int i = 0; i < 64; i++) {
            KeyPair pair = generator.generateKeyPair();
            byte[] raw = tail(pair.getPublic().getEncoded());
            PublicKey rebuilt = factory.generatePublic(
                    new XECPublicKeySpec(NamedParameterSpec.X25519, Curves.decodeU(raw)));
            assertArrayEquals(pair.getPublic().getEncoded(), rebuilt.getEncoded());
        }
    }

    @Test
    void lowOrderPointsGiveNoSharedSecret() {
        byte[] zero = new byte[32];
        byte[] one = new byte[32];
        one[0] = 1;
        byte[] order8 = hex("e0eb7a7c3b41b8ae1656e3faf19fc46ada098deb9c32b1fd866205165f49b800");
        assertEquals(Optional.empty(), Curves.x25519(hex(ALICE_PRIVATE), zero));
        assertEquals(Optional.empty(), Curves.x25519(hex(ALICE_PRIVATE), one));
        assertEquals(Optional.empty(), Curves.x25519(hex(ALICE_PRIVATE), order8));
    }

    @Test
    void wrongLengthKeysGiveNoSharedSecret() {
        assertEquals(Optional.empty(), Curves.x25519(new byte[31], hex(BOB_PUBLIC)));
        assertEquals(Optional.empty(), Curves.x25519(hex(ALICE_PRIVATE), new byte[33]));
        assertEquals(Optional.empty(), Curves.x25519(hex(ALICE_PRIVATE), null));
    }

    @Test
    void rfc8032SignaturesAreReproducedAndVerified() {
        for (String[] vector : RFC8032) {
            byte[] seed = hex(vector[0]);
            byte[] publicKey = hex(vector[1]);
            byte[] message = hex(vector[2]);
            byte[] signature = hex(vector[3]);
            Identity identity = Identity.restore(hex(ALICE_PRIVATE), seed, publicKey);
            assertArrayEquals(signature, identity.sign(message));
            assertArrayEquals(publicKey, identity.signKey());
            assertTrue(Identity.verify(publicKey, message, signature));
            byte[] altered = signature.clone();
            altered[0] ^= 1;
            assertFalse(Identity.verify(publicKey, message, altered));
            assertFalse(Identity.verify(publicKey, new byte[] {9}, signature));
        }
    }

    @Test
    void rawSignKeyRoundTripsThroughTheJdkEncoding() throws Exception {
        KeyPairGenerator generator = KeyPairGenerator.getInstance("Ed25519");
        KeyFactory factory = KeyFactory.getInstance("Ed25519");
        boolean sawOdd = false;
        boolean sawEven = false;
        for (int i = 0; i < 64; i++) {
            KeyPair pair = generator.generateKeyPair();
            EdECPublicKey jdk = (EdECPublicKey) pair.getPublic();
            byte[] raw = tail(jdk.getEncoded());
            sawOdd |= jdk.getPoint().isXOdd();
            sawEven |= !jdk.getPoint().isXOdd();
            assertArrayEquals(raw, Curves.encodePoint(jdk.getPoint()));
            PublicKey rebuilt = factory.generatePublic(
                    new EdECPublicKeySpec(NamedParameterSpec.ED25519, Curves.decodePoint(raw)));
            assertArrayEquals(jdk.getEncoded(), rebuilt.getEncoded());
        }
        assertTrue(sawOdd && sawEven);
    }

    @Test
    void restoreDerivesTheSealKeyAndRefusesAMismatchedSignKey() {
        Identity alice = Identity.restore(hex(ALICE_PRIVATE), hex(RFC8032[0][0]), hex(RFC8032[0][1]));
        assertArrayEquals(hex(ALICE_PUBLIC), alice.sealKey());
        assertThrows(
                IllegalArgumentException.class,
                () -> Identity.restore(hex(ALICE_PRIVATE), hex(RFC8032[0][0]), hex(RFC8032[1][1])));
        assertThrows(
                IllegalArgumentException.class,
                () -> Identity.restore(new byte[31], hex(RFC8032[0][0]), hex(RFC8032[0][1])));
        assertThrows(
                IllegalArgumentException.class,
                () -> Identity.restore(hex(ALICE_PRIVATE), new byte[5], hex(RFC8032[0][1])));
    }

    @Test
    void generatedIdentitiesAreDistinctAndUsable() {
        Identity a = Identity.generate(RANDOM);
        Identity b = Identity.generate(RANDOM);
        assertEquals(32, a.sealKey().length);
        assertEquals(32, a.signKey().length);
        assertFalse(Arrays.equals(a.sealKey(), b.sealKey()));
        assertFalse(Arrays.equals(a.signKey(), b.signKey()));
        assertArrayEquals(a.agree(b.sealKey()).orElseThrow(), b.agree(a.sealKey()).orElseThrow());
        byte[] message = {1, 2, 3};
        byte[] signature = a.sign(message);
        assertEquals(64, signature.length);
        assertTrue(Identity.verify(a.signKey(), message, signature));
        assertFalse(Identity.verify(b.signKey(), message, signature));
    }

    @Test
    void restoredIdentityMatchesTheGeneratedOne() {
        Identity a = Identity.generate(RANDOM);
        Identity again = Identity.restore(a.sealPrivate(), a.signSeed(), a.signKey());
        assertArrayEquals(a.sealKey(), again.sealKey());
        assertArrayEquals(a.signKey(), again.signKey());
        assertArrayEquals(a.sign(new byte[] {7}), again.sign(new byte[] {7}));
    }

    @Test
    void verifyNeverThrowsOnHostileInput() {
        Identity a = Identity.generate(RANDOM);
        byte[] signature = a.sign(new byte[0]);
        assertFalse(Identity.verify(null, new byte[0], signature));
        assertFalse(Identity.verify(new byte[31], new byte[0], signature));
        assertFalse(Identity.verify(a.signKey(), null, signature));
        assertFalse(Identity.verify(a.signKey(), new byte[0], null));
        assertFalse(Identity.verify(a.signKey(), new byte[0], new byte[63]));
        byte[] allOnes = new byte[32];
        Arrays.fill(allOnes, (byte) 0xff);
        assertFalse(Identity.verify(allOnes, new byte[0], signature));
    }

    @Test
    void publicBundleIsSelfSigned() {
        Identity a = Identity.generate(RANDOM);
        PublicIdentity bundle = a.publicBundle();
        assertArrayEquals(a.sealKey(), bundle.sealKey());
        assertArrayEquals(a.signKey(), bundle.signKey());
        assertTrue(bundle.valid());
        assertFalse(Identity.verify(a.signKey(), a.sealKey(), bundle.sealKeySignature()));
    }

    @Test
    void bundleWithASwappedSealKeyIsInvalid() {
        Identity a = Identity.generate(RANDOM);
        Identity b = Identity.generate(RANDOM);
        PublicIdentity honest = a.publicBundle();
        assertFalse(new PublicIdentity(b.sealKey(), honest.signKey(), honest.sealKeySignature()).valid());
        assertFalse(new PublicIdentity(honest.sealKey(), b.signKey(), honest.sealKeySignature()).valid());
        assertFalse(new PublicIdentity(honest.sealKey(), honest.signKey(), new byte[64]).valid());
        assertFalse(new PublicIdentity(null, null, null).valid());
        assertFalse(new PublicIdentity(new byte[3], honest.signKey(), honest.sealKeySignature()).valid());
    }

    @Test
    void bundleWithASignedLowOrderSealKeyIsInvalid() {
        Identity a = Identity.generate(RANDOM);
        byte[] lowOrder = new byte[32];
        byte[] signature = a.sign(PublicIdentity.signedForm(lowOrder));
        assertFalse(new PublicIdentity(lowOrder, a.signKey(), signature).valid());
    }

    @Test
    void bundlesCompareByValueAndDoNotShareArrays() {
        Identity a = Identity.generate(RANDOM);
        PublicIdentity one = a.publicBundle();
        PublicIdentity two = new PublicIdentity(one.sealKey(), one.signKey(), one.sealKeySignature());
        assertEquals(one, two);
        assertEquals(one.hashCode(), two.hashCode());
        assertNotEquals(one, Identity.generate(RANDOM).publicBundle());
        one.sealKey()[0] ^= 1;
        assertEquals(one, two);
        assertTrue(one.valid());
    }
}
