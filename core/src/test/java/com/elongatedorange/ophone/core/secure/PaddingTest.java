package com.elongatedorange.ophone.core.secure;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Arrays;
import java.util.Random;
import org.junit.jupiter.api.Test;

class PaddingTest {
    private static final int KIB = 1024;
    private static final int[] LADDER = {
        256, 512, 1024, 2048, 4096, 8 * KIB, 16 * KIB, 32 * KIB, 64 * KIB, 128 * KIB, 256 * KIB, 512 * KIB,
        576 * KIB, 640 * KIB, 704 * KIB
    };

    private static byte[] content(int length) {
        byte[] out = new byte[length];
        new Random(length).nextBytes(out);
        return out;
    }

    @Test
    void emptyContentFillsTheSmallestBucket() {
        byte[] padded = Padding.pad(new byte[0]);
        assertEquals(256, padded.length);
        assertArrayEquals(new byte[256], padded);
        assertArrayEquals(new byte[0], Padding.unpad(padded).orElseThrow());
    }

    @Test
    void everyBucketBoundaryRoundTrips() {
        for (int i = 0; i < LADDER.length - 1; i++) {
            int bucket = LADDER[i];
            int next = LADDER[i + 1];
            for (int length : new int[] {bucket - 5, bucket - 4}) {
                byte[] plain = content(length);
                byte[] padded = Padding.pad(plain);
                assertEquals(bucket, padded.length, "length " + length);
                assertEquals(bucket, Padding.paddedSize(length));
                assertArrayEquals(plain, Padding.unpad(padded).orElseThrow());
            }
            for (int length : new int[] {bucket - 3, bucket, bucket + 1}) {
                byte[] plain = content(length);
                byte[] padded = Padding.pad(plain);
                assertEquals(next, padded.length, "length " + length);
                assertEquals(next, Padding.paddedSize(length));
                assertArrayEquals(plain, Padding.unpad(padded).orElseThrow());
            }
        }
    }

    @Test
    void lengthPrefixIsBigEndianAndTheRestIsZero() {
        byte[] padded = Padding.pad(new byte[] {7, 8, 9});
        assertArrayEquals(new byte[] {0, 0, 0, 3, 7, 8, 9, 0}, Arrays.copyOf(padded, 8));
        for (int i = 7; i < padded.length; i++) {
            assertEquals(0, padded[i]);
        }
    }

    @Test
    void threeMebibytesOfMediaStillPads() {
        int length = 3 * KIB * KIB;
        assertEquals(length + 64 * KIB, Padding.paddedSize(length));
        assertEquals(length, Padding.paddedSize(length - 4));
    }

    @Test
    void malformedInputDoesNotUnpad() {
        assertTrue(Padding.unpad(null).isEmpty());
        assertTrue(Padding.unpad(new byte[0]).isEmpty());
        assertTrue(Padding.unpad(new byte[3]).isEmpty());
        assertTrue(Padding.unpad(new byte[255]).isEmpty());
        assertTrue(Padding.unpad(new byte[257]).isEmpty());
        assertTrue(Padding.unpad(new byte[300]).isEmpty());
        assertTrue(Padding.unpad(new byte[512 * KIB + 1024]).isEmpty());
    }

    @Test
    void declaredLengthMustFitAndMatchTheBucket() {
        byte[] tooLong = new byte[256];
        tooLong[3] = (byte) 253;
        assertTrue(Padding.unpad(tooLong).isEmpty());
        byte[] negative = new byte[256];
        negative[0] = (byte) 0x80;
        assertTrue(Padding.unpad(negative).isEmpty());
        byte[] huge = new byte[256];
        Arrays.fill(huge, 0, 4, (byte) 0x7f);
        assertTrue(Padding.unpad(huge).isEmpty());
        byte[] oversizedBucket = new byte[512];
        oversizedBucket[3] = 10;
        assertTrue(Padding.unpad(oversizedBucket).isEmpty());
    }

    @Test
    void nonZeroFillDoesNotUnpad() {
        byte[] padded = Padding.pad(new byte[] {1, 2, 3});
        for (int i = 7; i < padded.length; i++) {
            byte[] altered = padded.clone();
            altered[i] = 1;
            assertTrue(Padding.unpad(altered).isEmpty(), "index " + i);
        }
    }

    @Test
    void sizesThatCannotBeRepresentedAreRefused() {
        assertThrows(IllegalArgumentException.class, () -> Padding.paddedSize(-1));
        assertThrows(IllegalArgumentException.class, () -> Padding.paddedSize(Integer.MAX_VALUE));
    }
}
