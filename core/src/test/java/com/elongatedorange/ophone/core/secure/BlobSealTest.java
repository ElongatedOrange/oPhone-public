package com.elongatedorange.ophone.core.secure;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.security.SecureRandom;
import java.util.Arrays;
import org.junit.jupiter.api.Test;

class BlobSealTest {
    private static final SecureRandom RANDOM = new SecureRandom();
    private static final int CHUNK = 64 * 1024;
    private static final int SEALED_CHUNK = CHUNK + 16;

    private static byte[] random(int length) {
        byte[] out = new byte[length];
        RANDOM.nextBytes(out);
        return out;
    }

    private static byte[] concat(byte[]... parts) {
        int total = 0;
        for (byte[] part : parts) {
            total += part.length;
        }
        byte[] out = new byte[total];
        int at = 0;
        for (byte[] part : parts) {
            System.arraycopy(part, 0, out, at, part.length);
            at += part.length;
        }
        return out;
    }

    private static byte[] chunk(byte[] blob, int index) {
        int from = 1 + index * SEALED_CHUNK;
        return Arrays.copyOfRange(blob, from, Math.min(blob.length, from + SEALED_CHUNK));
    }

    @Test
    void roundTripsAroundChunkBoundaries() {
        for (int size : new int[] {1, 1000, CHUNK - 1, CHUNK, CHUNK + 1, 2 * CHUNK, 3 * CHUNK + 5, 3 * 1024 * 1024}) {
            byte[] plain = random(size);
            BlobSeal.Sealed sealed = BlobSeal.seal(plain, RANDOM);
            assertEquals(32, sealed.key().length);
            assertEquals(BlobSeal.sealedSize(size), sealed.blob().length);
            assertArrayEquals(plain, BlobSeal.open(sealed.key(), sealed.blob()).orElseThrow(), "size " + size);
        }
    }

    @Test
    void sealedSizeCountsOneTagPerChunk() {
        assertEquals(1 + 16, BlobSeal.sealedSize(0));
        assertEquals(1 + 1 + 16, BlobSeal.sealedSize(1));
        assertEquals(1 + CHUNK + 16, BlobSeal.sealedSize(CHUNK));
        assertEquals(1 + CHUNK + 16 + 1 + 16, BlobSeal.sealedSize(CHUNK + 1));
        assertEquals(1 + 48 * (CHUNK + 16), BlobSeal.sealedSize(3 * 1024 * 1024));
    }

    @Test
    void emptyInputRoundTripsAndIsAuthenticated() {
        BlobSeal.Sealed sealed = BlobSeal.seal(new byte[0], RANDOM);
        assertEquals(17, sealed.blob().length);
        assertArrayEquals(new byte[0], BlobSeal.open(sealed.key(), sealed.blob()).orElseThrow());
        assertTrue(BlobSeal.open(random(32), sealed.blob()).isEmpty());
        assertTrue(BlobSeal.open(sealed.key(), new byte[] {1}).isEmpty());
        assertTrue(BlobSeal.open(sealed.key(), new byte[0]).isEmpty());
    }

    @Test
    void everyBlobGetsItsOwnKey() {
        byte[] plain = random(100);
        BlobSeal.Sealed one = BlobSeal.seal(plain, RANDOM);
        BlobSeal.Sealed two = BlobSeal.seal(plain, RANDOM);
        assertFalse(Arrays.equals(one.key(), two.key()));
        assertFalse(Arrays.equals(one.blob(), two.blob()));
        assertTrue(BlobSeal.open(two.key(), one.blob()).isEmpty());
    }

    @Test
    void truncationIsDetected() {
        BlobSeal.Sealed sealed = BlobSeal.seal(random(3 * CHUNK + 5), RANDOM);
        byte[] blob = sealed.blob();
        for (int chunks = 0; chunks <= 3; chunks++) {
            assertTrue(BlobSeal.open(sealed.key(), Arrays.copyOf(blob, 1 + chunks * SEALED_CHUNK)).isEmpty());
        }
        assertTrue(BlobSeal.open(sealed.key(), Arrays.copyOf(blob, blob.length - 1)).isEmpty());
        assertTrue(BlobSeal.open(sealed.key(), Arrays.copyOf(blob, blob.length - 21)).isEmpty());
        assertTrue(BlobSeal.open(sealed.key(), Arrays.copyOf(blob, 1 + SEALED_CHUNK + 100)).isEmpty());
    }

    @Test
    void truncationOfAWholeNumberOfChunksIsDetected() {
        BlobSeal.Sealed sealed = BlobSeal.seal(random(3 * CHUNK), RANDOM);
        assertTrue(BlobSeal.open(sealed.key(), Arrays.copyOf(sealed.blob(), 1 + 2 * SEALED_CHUNK)).isEmpty());
        assertTrue(BlobSeal.open(sealed.key(), Arrays.copyOf(sealed.blob(), 1 + SEALED_CHUNK)).isEmpty());
    }

    @Test
    void swappedChunksAreDetected() {
        BlobSeal.Sealed sealed = BlobSeal.seal(random(3 * CHUNK + 5), RANDOM);
        byte[] blob = sealed.blob();
        byte[] swapped = concat(new byte[] {blob[0]}, chunk(blob, 1), chunk(blob, 0), chunk(blob, 2), chunk(blob, 3));
        assertEquals(blob.length, swapped.length);
        assertTrue(BlobSeal.open(sealed.key(), swapped).isEmpty());
        byte[] repeated = concat(new byte[] {blob[0]}, chunk(blob, 0), chunk(blob, 0), chunk(blob, 2), chunk(blob, 3));
        assertTrue(BlobSeal.open(sealed.key(), repeated).isEmpty());
        byte[] dropped = concat(new byte[] {blob[0]}, chunk(blob, 0), chunk(blob, 2), chunk(blob, 3));
        assertTrue(BlobSeal.open(sealed.key(), dropped).isEmpty());
    }

    @Test
    void appendedDataIsDetected() {
        BlobSeal.Sealed sealed = BlobSeal.seal(random(2 * CHUNK), RANDOM);
        byte[] blob = sealed.blob();
        assertTrue(BlobSeal.open(sealed.key(), concat(blob, new byte[1])).isEmpty());
        assertTrue(BlobSeal.open(sealed.key(), concat(blob, new byte[16])).isEmpty());
        assertTrue(BlobSeal.open(sealed.key(), concat(blob, chunk(blob, 1))).isEmpty());
        assertTrue(BlobSeal.open(sealed.key(), concat(blob, chunk(blob, 0))).isEmpty());
        BlobSeal.Sealed empty = BlobSeal.seal(new byte[0], RANDOM);
        assertTrue(BlobSeal.open(sealed.key(), concat(blob, chunk(empty.blob(), 0))).isEmpty());
    }

    @Test
    void bitFlipsAreDetected() {
        BlobSeal.Sealed sealed = BlobSeal.seal(random(CHUNK + 40), RANDOM);
        byte[] blob = sealed.blob();
        int[] positions = {0, 1, 2, 100, SEALED_CHUNK - 1, SEALED_CHUNK, SEALED_CHUNK + 1, blob.length - 17, blob.length - 1};
        for (int position : positions) {
            byte[] altered = blob.clone();
            altered[position] ^= 0x10;
            assertTrue(BlobSeal.open(sealed.key(), altered).isEmpty(), "position " + position);
        }
        byte[] key = sealed.key();
        key[5] ^= 1;
        assertTrue(BlobSeal.open(key, blob).isEmpty());
    }

    @Test
    void hostileInputNeverThrows() {
        BlobSeal.Sealed sealed = BlobSeal.seal(random(10), RANDOM);
        assertTrue(BlobSeal.open(null, sealed.blob()).isEmpty());
        assertTrue(BlobSeal.open(sealed.key(), null).isEmpty());
        assertTrue(BlobSeal.open(new byte[31], sealed.blob()).isEmpty());
        assertTrue(BlobSeal.open(sealed.key(), random(5000)).isEmpty());
        byte[] wrongVersion = sealed.blob();
        wrongVersion[0] = 2;
        assertTrue(BlobSeal.open(sealed.key(), wrongVersion).isEmpty());
    }
}
