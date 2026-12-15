package com.elongatedorange.ophone.core.secure;

import java.nio.ByteBuffer;
import java.util.Arrays;
import java.util.Optional;

public final class Padding {
    private static final int PREFIX = 4;
    private static final int SMALLEST = 256;
    private static final int LARGEST_DOUBLING = 512 * 1024;
    private static final int STEP = 64 * 1024;

    private Padding() {
    }

    public static int paddedSize(int contentLength) {
        if (contentLength < 0) {
            throw new IllegalArgumentException("length");
        }
        long needed = (long) contentLength + PREFIX;
        long size = SMALLEST;
        while (size < needed && size < LARGEST_DOUBLING) {
            size *= 2;
        }
        if (size < needed) {
            size = (needed + STEP - 1) / STEP * STEP;
        }
        if (size > Integer.MAX_VALUE) {
            throw new IllegalArgumentException("length");
        }
        return (int) size;
    }

    public static byte[] pad(byte[] plain) {
        byte[] out = new byte[paddedSize(plain.length)];
        ByteBuffer.wrap(out).putInt(plain.length).put(plain);
        return out;
    }

    public static Optional<byte[]> unpad(byte[] padded) {
        if (padded == null || padded.length < SMALLEST) {
            return Optional.empty();
        }
        int length = ByteBuffer.wrap(padded).getInt();
        if (length < 0 || length > padded.length - PREFIX || paddedSize(length) != padded.length) {
            return Optional.empty();
        }
        int filler = 0;
        for (int i = PREFIX + length; i < padded.length; i++) {
            filler |= padded[i];
        }
        if (filler != 0) {
            return Optional.empty();
        }
        return Optional.of(Arrays.copyOfRange(padded, PREFIX, PREFIX + length));
    }
}
