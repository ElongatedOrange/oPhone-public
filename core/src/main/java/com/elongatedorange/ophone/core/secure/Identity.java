package com.elongatedorange.ophone.core.secure;

import java.security.SecureRandom;
import java.util.Optional;

public final class Identity {
    private static final byte[] CHECK = {0x6f, 0x50};

    private final byte[] sealPrivate;
    private final byte[] sealPublic;
    private final byte[] signSeed;
    private final byte[] signPublic;

    private Identity(byte[] sealPrivate, byte[] sealPublic, byte[] signSeed, byte[] signPublic) {
        this.sealPrivate = sealPrivate;
        this.sealPublic = sealPublic;
        this.signSeed = signSeed;
        this.signPublic = signPublic;
    }

    public static Identity generate(SecureRandom random) {
        byte[] sealPrivate = Curves.x25519Private(random);
        Curves.SigningPair signing = Curves.ed25519Generate(random);
        return new Identity(sealPrivate, Curves.x25519Public(sealPrivate), signing.seed(), signing.publicKey());
    }

    public static Identity restore(byte[] sealPrivate, byte[] signSeed, byte[] signPublic) {
        requireLength(sealPrivate);
        requireLength(signSeed);
        requireLength(signPublic);
        if (!Curves.ed25519Verify(signPublic, CHECK, Curves.ed25519Sign(signSeed, CHECK))) {
            throw new IllegalArgumentException("signing keys do not match");
        }
        return new Identity(sealPrivate.clone(), Curves.x25519Public(sealPrivate), signSeed.clone(), signPublic.clone());
    }

    public byte[] sealKey() {
        return sealPublic.clone();
    }

    public byte[] signKey() {
        return signPublic.clone();
    }

    public byte[] sealPrivate() {
        return sealPrivate.clone();
    }

    public byte[] signSeed() {
        return signSeed.clone();
    }

    public PublicIdentity publicBundle() {
        return new PublicIdentity(sealPublic, signPublic, sign(PublicIdentity.signedForm(sealPublic)));
    }

    public byte[] sign(byte[] message) {
        return Curves.ed25519Sign(signSeed, message);
    }

    public static boolean verify(byte[] signKey, byte[] message, byte[] signature) {
        return Curves.ed25519Verify(signKey, message, signature);
    }

    Optional<byte[]> agree(byte[] peerSealKey) {
        return Curves.x25519(sealPrivate, peerSealKey);
    }

    private static void requireLength(byte[] key) {
        if (key == null || key.length != Curves.KEY_LENGTH) {
            throw new IllegalArgumentException("key length");
        }
    }
}
