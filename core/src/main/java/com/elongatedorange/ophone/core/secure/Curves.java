package com.elongatedorange.ophone.core.secure;

import java.math.BigInteger;
import java.security.GeneralSecurityException;
import java.security.KeyFactory;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.MessageDigest;
import java.security.PrivateKey;
import java.security.PublicKey;
import java.security.SecureRandom;
import java.security.Signature;
import java.security.interfaces.EdECPrivateKey;
import java.security.interfaces.EdECPublicKey;
import java.security.spec.EdECPoint;
import java.security.spec.EdECPrivateKeySpec;
import java.security.spec.EdECPublicKeySpec;
import java.security.spec.NamedParameterSpec;
import java.security.spec.XECPrivateKeySpec;
import java.security.spec.XECPublicKeySpec;
import java.util.Optional;
import javax.crypto.KeyAgreement;

final class Curves {
    static final int KEY_LENGTH = 32;
    static final int SIGNATURE_LENGTH = 64;
    private static final byte[] BASE_POINT = basePoint();

    record SigningPair(byte[] seed, byte[] publicKey) {
    }

    private Curves() {
    }

    static byte[] x25519Private(SecureRandom random) {
        byte[] out = new byte[KEY_LENGTH];
        random.nextBytes(out);
        return out;
    }

    static byte[] x25519Public(byte[] privateKey) {
        return x25519(privateKey, BASE_POINT).orElseThrow(() -> new IllegalArgumentException("private key"));
    }

    static Optional<byte[]> x25519(byte[] privateKey, byte[] publicKey) {
        if (!hasLength(privateKey, KEY_LENGTH) || !hasLength(publicKey, KEY_LENGTH)) {
            return Optional.empty();
        }
        try {
            KeyFactory factory = KeyFactory.getInstance("X25519");
            PrivateKey mine = factory.generatePrivate(
                    new XECPrivateKeySpec(NamedParameterSpec.X25519, privateKey.clone()));
            PublicKey theirs = factory.generatePublic(
                    new XECPublicKeySpec(NamedParameterSpec.X25519, decodeU(publicKey)));
            KeyAgreement agreement = KeyAgreement.getInstance("X25519");
            agreement.init(mine);
            agreement.doPhase(theirs, true);
            byte[] shared = agreement.generateSecret();
            if (shared.length != KEY_LENGTH || MessageDigest.isEqual(shared, new byte[KEY_LENGTH])) {
                return Optional.empty();
            }
            return Optional.of(shared);
        } catch (GeneralSecurityException | RuntimeException e) {
            return Optional.empty();
        }
    }

    static BigInteger decodeU(byte[] raw) {
        byte[] bigEndian = reversed(raw);
        bigEndian[0] &= 0x7f;
        return new BigInteger(1, bigEndian);
    }

    static SigningPair ed25519Generate(SecureRandom random) {
        try {
            KeyPairGenerator generator = KeyPairGenerator.getInstance("Ed25519");
            generator.initialize(NamedParameterSpec.ED25519, random);
            KeyPair pair = generator.generateKeyPair();
            byte[] seed = ((EdECPrivateKey) pair.getPrivate()).getBytes().orElseThrow();
            return new SigningPair(seed, encodePoint(((EdECPublicKey) pair.getPublic()).getPoint()));
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException(e);
        }
    }

    static byte[] ed25519Sign(byte[] seed, byte[] message) {
        try {
            PrivateKey key = KeyFactory.getInstance("Ed25519")
                    .generatePrivate(new EdECPrivateKeySpec(NamedParameterSpec.ED25519, seed.clone()));
            Signature signer = Signature.getInstance("Ed25519");
            signer.initSign(key);
            signer.update(message);
            return signer.sign();
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException(e);
        }
    }

    static boolean ed25519Verify(byte[] publicKey, byte[] message, byte[] signature) {
        if (!hasLength(publicKey, KEY_LENGTH) || message == null || !hasLength(signature, SIGNATURE_LENGTH)) {
            return false;
        }
        try {
            PublicKey key = KeyFactory.getInstance("Ed25519")
                    .generatePublic(new EdECPublicKeySpec(NamedParameterSpec.ED25519, decodePoint(publicKey)));
            Signature verifier = Signature.getInstance("Ed25519");
            verifier.initVerify(key);
            verifier.update(message);
            return verifier.verify(signature);
        } catch (GeneralSecurityException | RuntimeException e) {
            return false;
        }
    }

    static byte[] encodePoint(EdECPoint point) {
        byte[] bigEndian = point.getY().toByteArray();
        byte[] out = new byte[KEY_LENGTH];
        for (int i = 0; i < bigEndian.length && i < KEY_LENGTH; i++) {
            out[i] = bigEndian[bigEndian.length - 1 - i];
        }
        if (point.isXOdd()) {
            out[KEY_LENGTH - 1] |= (byte) 0x80;
        }
        return out;
    }

    static EdECPoint decodePoint(byte[] raw) {
        byte[] bigEndian = reversed(raw);
        boolean xOdd = (bigEndian[0] & 0x80) != 0;
        bigEndian[0] &= 0x7f;
        return new EdECPoint(xOdd, new BigInteger(1, bigEndian));
    }

    private static boolean hasLength(byte[] value, int length) {
        return value != null && value.length == length;
    }

    private static byte[] reversed(byte[] in) {
        byte[] out = new byte[in.length];
        for (int i = 0; i < in.length; i++) {
            out[i] = in[in.length - 1 - i];
        }
        return out;
    }

    private static byte[] basePoint() {
        byte[] out = new byte[KEY_LENGTH];
        out[0] = 9;
        return out;
    }
}
