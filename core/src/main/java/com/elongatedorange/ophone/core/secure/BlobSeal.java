package com.elongatedorange.ophone.core.secure;

import java.io.ByteArrayOutputStream;
import java.nio.ByteBuffer;
import java.security.SecureRandom;
import java.util.Optional;

public final class BlobSeal {
    public static final int CHUNK = 64 * 1024;
    private static final int SEALED_CHUNK = CHUNK + Aead.TAG_LENGTH;
    private static final byte VERSION = 1;
    private static final String DOMAIN = "oPhone/blob/v1";

    public record Sealed(byte[] key, byte[] blob) {
    }

    private BlobSeal() {
    }

    public static int sealedSize(int plainLength) {
        return 1 + plainLength + chunkCount(plainLength) * Aead.TAG_LENGTH;
    }

    public static Sealed seal(byte[] plain, SecureRandom random) {
        byte[] key = new byte[Aead.KEY_LENGTH];
        random.nextBytes(key);
        int chunks = chunkCount(plain.length);
        ByteBuffer out = ByteBuffer.allocate(sealedSize(plain.length));
        out.put(VERSION);
        for (int index = 0; index < chunks; index++) {
            int from = index * CHUNK;
            int length = Math.min(CHUNK, plain.length - from);
            boolean last = index == chunks - 1;
            out.put(Aead.seal(key, nonce(index), associated(index, last), plain, from, length));
        }
        return new Sealed(key, out.array());
    }

    public static Optional<byte[]> open(byte[] key, byte[] blob) {
        if (key == null || key.length != Aead.KEY_LENGTH || blob == null
                || blob.length < 1 + Aead.TAG_LENGTH || blob[0] != VERSION) {
            return Optional.empty();
        }
        int sealedLength = blob.length - 1;
        int chunks = (sealedLength + SEALED_CHUNK - 1) / SEALED_CHUNK;
        ByteArrayOutputStream out = new ByteArrayOutputStream(sealedLength);
        for (int index = 0; index < chunks; index++) {
            int from = 1 + index * SEALED_CHUNK;
            int length = Math.min(SEALED_CHUNK, blob.length - from);
            boolean last = index == chunks - 1;
            Optional<byte[]> plain = Aead.open(key, nonce(index), associated(index, last), blob, from, length);
            if (plain.isEmpty()) {
                return Optional.empty();
            }
            out.writeBytes(plain.get());
        }
        return Optional.of(out.toByteArray());
    }

    private static int chunkCount(int plainLength) {
        return Math.max(1, (plainLength + CHUNK - 1) / CHUNK);
    }

    private static byte[] nonce(long index) {
        return ByteBuffer.allocate(Aead.NONCE_LENGTH).putInt(0).putLong(index).array();
    }

    private static byte[] associated(long index, boolean last) {
        return Framing.of(DOMAIN).number(index).number(last ? 1 : 0).toBytes();
    }
}
