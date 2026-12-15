package com.elongatedorange.ophone.core.music;

public final class OggLength {
    public static final int HEAD_BYTES = 96;
    public static final int TAIL_BYTES = 1 << 17;

    private static final int PAGE_HEADER = 27;
    private static final int SEGMENT_COUNT_AT = 26;
    private static final int GRANULE_AT = 6;
    private static final int RATE_AT = 12;
    private static final byte[] MARK = {'O', 'g', 'g', 'S'};
    private static final byte[] VORBIS = {1, 'v', 'o', 'r', 'b', 'i', 's'};

    private OggLength() {
    }

    public static int millis(byte[] head, byte[] tail) {
        if (head == null || tail == null) {
            return 0;
        }
        long rate = sampleRate(head);
        long samples = lastGranule(tail);
        if (rate <= 0 || samples <= 0) {
            return 0;
        }
        return (int) Math.min(Integer.MAX_VALUE, samples * 1000 / rate);
    }

    private static long sampleRate(byte[] head) {
        if (!at(head, 0, MARK) || head.length <= SEGMENT_COUNT_AT) {
            return 0;
        }
        int packet = PAGE_HEADER + (head[SEGMENT_COUNT_AT] & 0xFF);
        if (!at(head, packet, VORBIS) || head.length < packet + RATE_AT + 4) {
            return 0;
        }
        return little(head, packet + RATE_AT, 4);
    }

    private static long lastGranule(byte[] tail) {
        for (int i = tail.length - GRANULE_AT - 8; i >= 0; i--) {
            if (at(tail, i, MARK) && tail[i + 4] == 0) {
                long granule = little(tail, i + GRANULE_AT, 8);
                if (granule > 0) {
                    return granule;
                }
            }
        }
        return 0;
    }

    private static boolean at(byte[] bytes, int offset, byte[] expected) {
        if (offset < 0 || bytes.length < offset + expected.length) {
            return false;
        }
        for (int i = 0; i < expected.length; i++) {
            if (bytes[offset + i] != expected[i]) {
                return false;
            }
        }
        return true;
    }

    private static long little(byte[] bytes, int offset, int count) {
        long value = 0;
        for (int i = count - 1; i >= 0; i--) {
            value = value << 8 | (bytes[offset + i] & 0xFF);
        }
        return value;
    }
}
