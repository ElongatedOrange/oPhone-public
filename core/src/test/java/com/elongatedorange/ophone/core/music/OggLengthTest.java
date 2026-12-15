package com.elongatedorange.ophone.core.music;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import org.junit.jupiter.api.Test;

class OggLengthTest {
    private static byte[] page(long granule, byte[] packet) {
        ByteBuffer b = ByteBuffer.allocate(28 + packet.length).order(ByteOrder.LITTLE_ENDIAN);
        b.put(new byte[] {'O', 'g', 'g', 'S', 0, 0});
        b.putLong(granule);
        b.putInt(7).putInt(0).putInt(0);
        b.put((byte) 1).put((byte) packet.length);
        b.put(packet);
        return b.array();
    }

    private static byte[] head(int rate) {
        ByteBuffer b = ByteBuffer.allocate(30).order(ByteOrder.LITTLE_ENDIAN);
        b.put((byte) 1).put(new byte[] {'v', 'o', 'r', 'b', 'i', 's'});
        b.putInt(0).put((byte) 2).putInt(rate);
        return page(0, b.array());
    }

    private static byte[] joined(byte[]... parts) {
        int n = 0;
        for (byte[] p : parts) n += p.length;
        ByteBuffer b = ByteBuffer.allocate(n);
        for (byte[] p : parts) b.put(p);
        return b.array();
    }

    @Test
    void theLastPageSaysHowManySamplesTheTrackHas() {
        byte[] tail = joined(new byte[] {9, 9, 9}, page(44_100, new byte[5]), page(44_100L * 185, new byte[9]));
        assertEquals(185_000, OggLength.millis(head(44_100), tail));
        assertEquals(92_500, OggLength.millis(head(48_000), page(48_000L * 185 / 2, new byte[3])));
    }

    @Test
    void aPageThatEndsNoPacketIsPassedOver() {
        byte[] tail = joined(page(22_050, new byte[4]), page(-1, new byte[4]));
        assertEquals(500, OggLength.millis(head(44_100), tail));
    }

    @Test
    void anythingElseHasNoKnownLength() {
        assertEquals(0, OggLength.millis(new byte[0], new byte[0]));
        assertEquals(0, OggLength.millis(null, null));
        assertEquals(0, OggLength.millis(head(44_100), new byte[] {'O', 'g', 'g', 'S', 0, 0, 1}));
        assertEquals(0, OggLength.millis(head(0), page(44_100, new byte[1])));
        assertEquals(0, OggLength.millis(page(0, new byte[30]), page(44_100, new byte[1])));
        assertEquals(0, OggLength.millis(head(44_100), new byte[200]));
        byte[] cut = java.util.Arrays.copyOf(head(44_100), 30);
        assertEquals(0, OggLength.millis(cut, page(44_100, new byte[1])));
    }
}
