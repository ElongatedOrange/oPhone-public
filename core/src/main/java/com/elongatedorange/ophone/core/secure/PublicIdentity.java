package com.elongatedorange.ophone.core.secure;

import java.util.Arrays;

public record PublicIdentity(byte[] sealKey, byte[] signKey, byte[] sealKeySignature) {
    private static final String DOMAIN = "oPhone/identity/v1";
    private static final byte[] PROBE = probe();

    public PublicIdentity {
        sealKey = copy(sealKey);
        signKey = copy(signKey);
        sealKeySignature = copy(sealKeySignature);
    }

    @Override
    public byte[] sealKey() {
        return sealKey.clone();
    }

    @Override
    public byte[] signKey() {
        return signKey.clone();
    }

    @Override
    public byte[] sealKeySignature() {
        return sealKeySignature.clone();
    }

    public boolean valid() {
        return sealKey.length == Curves.KEY_LENGTH
                && signKey.length == Curves.KEY_LENGTH
                && Curves.ed25519Verify(signKey, signedForm(sealKey), sealKeySignature)
                && Curves.x25519(PROBE, sealKey).isPresent();
    }

    static byte[] signedForm(byte[] sealKey) {
        return Framing.of(DOMAIN).bytes(sealKey).toBytes();
    }

    @Override
    public boolean equals(Object other) {
        return other instanceof PublicIdentity that
                && Arrays.equals(sealKey, that.sealKey)
                && Arrays.equals(signKey, that.signKey)
                && Arrays.equals(sealKeySignature, that.sealKeySignature);
    }

    @Override
    public int hashCode() {
        return 31 * (31 * Arrays.hashCode(sealKey) + Arrays.hashCode(signKey)) + Arrays.hashCode(sealKeySignature);
    }

    @Override
    public String toString() {
        return "PublicIdentity[" + Integer.toHexString(hashCode()) + "]";
    }

    private static byte[] copy(byte[] value) {
        return value == null ? new byte[0] : value.clone();
    }

    private static byte[] probe() {
        byte[] out = new byte[Curves.KEY_LENGTH];
        out[0] = 8;
        return out;
    }
}
