package com.elongatedorange.ophone.core.secure;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.util.Arrays;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class SealerTest {
    private static final SecureRandom RANDOM = new SecureRandom();
    private static final Identity ALICE = Identity.generate(RANDOM);
    private static final Identity BOB = Identity.generate(RANDOM);
    private static final Identity MALLORY = Identity.generate(RANDOM);
    private static final UUID ALICE_ID = UUID.randomUUID();
    private static final UUID BOB_ID = UUID.randomUUID();
    private static final UUID MALLORY_ID = UUID.randomUUID();
    private static final String MESSAGE_ID = "m-1";
    private static final byte[] PLAIN = "hello bob".getBytes(StandardCharsets.UTF_8);

    private static byte[] sealed(byte[] plain) {
        return Sealer.seal(ALICE, ALICE_ID, BOB.publicBundle(), BOB_ID, MESSAGE_ID, plain, RANDOM);
    }

    private static Optional<byte[]> opened(byte[] sealed) {
        return Sealer.open(BOB, BOB_ID, ALICE.publicBundle(), ALICE_ID, MESSAGE_ID, sealed);
    }

    private static void assertUnreadable(Optional<byte[]> result) {
        assertTrue(result.isEmpty());
    }

    @Test
    void roundTripsAtSeveralSizes() {
        for (int size : new int[] {0, 1, 1000, 300 * 1024}) {
            byte[] plain = new byte[size];
            RANDOM.nextBytes(plain);
            byte[] sealed = sealed(plain);
            assertEquals(size + Sealer.OVERHEAD, sealed.length);
            assertArrayEquals(plain, opened(sealed).orElseThrow());
        }
    }

    @Test
    void layoutIsVersionThenOneTimeKeyThenNonceThenCiphertext() {
        byte[] sealed = sealed(PLAIN);
        assertEquals(1, sealed[0]);
        assertEquals(61, Sealer.OVERHEAD);
        assertEquals(1 + 32 + 12 + PLAIN.length + 16, sealed.length);
        assertFalse(Arrays.equals(ALICE.sealKey(), Arrays.copyOfRange(sealed, 1, 33)));
    }

    @Test
    void sealingTwiceGivesDifferentBytes() {
        byte[] one = sealed(PLAIN);
        byte[] two = sealed(PLAIN);
        assertFalse(Arrays.equals(one, two));
        assertFalse(Arrays.equals(Arrays.copyOfRange(one, 1, 33), Arrays.copyOfRange(two, 1, 33)));
    }

    @Test
    void anotherRecipientCannotOpen() {
        byte[] sealed = sealed(PLAIN);
        assertUnreadable(Sealer.open(MALLORY, BOB_ID, ALICE.publicBundle(), ALICE_ID, MESSAGE_ID, sealed));
        assertUnreadable(Sealer.open(MALLORY, MALLORY_ID, ALICE.publicBundle(), ALICE_ID, MESSAGE_ID, sealed));
    }

    @Test
    void wrongRecipientIdDoesNotOpen() {
        assertUnreadable(Sealer.open(BOB, MALLORY_ID, ALICE.publicBundle(), ALICE_ID, MESSAGE_ID, sealed(PLAIN)));
    }

    @Test
    void wrongSenderKeyDoesNotOpen() {
        assertUnreadable(Sealer.open(BOB, BOB_ID, MALLORY.publicBundle(), ALICE_ID, MESSAGE_ID, sealed(PLAIN)));
    }

    @Test
    void wrongSenderIdDoesNotOpen() {
        assertUnreadable(Sealer.open(BOB, BOB_ID, ALICE.publicBundle(), MALLORY_ID, MESSAGE_ID, sealed(PLAIN)));
    }

    @Test
    void senderCannotBeImpersonatedWithoutTheirPrivateKey() {
        byte[] forged = Sealer.seal(MALLORY, ALICE_ID, BOB.publicBundle(), BOB_ID, MESSAGE_ID, PLAIN, RANDOM);
        assertUnreadable(opened(forged));
    }

    @Test
    void wrongMessageIdDoesNotOpen() {
        assertUnreadable(Sealer.open(BOB, BOB_ID, ALICE.publicBundle(), ALICE_ID, "m-2", sealed(PLAIN)));
    }

    @Test
    void anyAlteredByteDoesNotOpen() {
        byte[] sealed = sealed(PLAIN);
        assertArrayEquals(PLAIN, opened(sealed).orElseThrow());
        for (int i = 0; i < sealed.length; i++) {
            for (int bit : new int[] {0x01, 0x80}) {
                byte[] altered = sealed.clone();
                altered[i] ^= (byte) bit;
                assertUnreadable(opened(altered));
            }
        }
    }

    @Test
    void anyTruncationDoesNotOpen() {
        byte[] sealed = sealed(PLAIN);
        for (int length = 0; length < sealed.length; length++) {
            assertUnreadable(opened(Arrays.copyOf(sealed, length)));
        }
        assertUnreadable(opened(Arrays.copyOf(sealed, sealed.length + 1)));
    }

    @Test
    void unknownVersionDoesNotOpen() {
        for (int version : new int[] {0, 2, 255}) {
            byte[] sealed = sealed(PLAIN);
            sealed[0] = (byte) version;
            assertUnreadable(opened(sealed));
        }
    }

    @Test
    void hostileInputNeverThrows() {
        assertUnreadable(opened(null));
        assertUnreadable(opened(new byte[0]));
        byte[] junk = new byte[500];
        RANDOM.nextBytes(junk);
        junk[0] = 1;
        assertUnreadable(opened(junk));
        byte[] zeroKey = sealed(PLAIN);
        Arrays.fill(zeroKey, 1, 33, (byte) 0);
        assertUnreadable(opened(zeroKey));
        byte[] sealed = sealed(PLAIN);
        assertUnreadable(Sealer.open(BOB, BOB_ID, null, ALICE_ID, MESSAGE_ID, sealed));
        assertUnreadable(Sealer.open(BOB, BOB_ID, ALICE.publicBundle(), ALICE_ID, null, sealed));
        assertUnreadable(Sealer.open(BOB, null, ALICE.publicBundle(), ALICE_ID, MESSAGE_ID, sealed));
        assertUnreadable(Sealer.open(null, BOB_ID, ALICE.publicBundle(), ALICE_ID, MESSAGE_ID, sealed));
        PublicIdentity shortKey = new PublicIdentity(new byte[5], ALICE.signKey(), new byte[64]);
        assertUnreadable(Sealer.open(BOB, BOB_ID, shortKey, ALICE_ID, MESSAGE_ID, sealed));
        PublicIdentity lowOrder = new PublicIdentity(new byte[32], ALICE.signKey(), new byte[64]);
        assertUnreadable(Sealer.open(BOB, BOB_ID, lowOrder, ALICE_ID, MESSAGE_ID, sealed));
    }

    @Test
    void sealingToALowOrderKeyIsRefused() {
        PublicIdentity lowOrder = new PublicIdentity(new byte[32], BOB.signKey(), new byte[64]);
        assertThrows(
                IllegalArgumentException.class,
                () -> Sealer.seal(ALICE, ALICE_ID, lowOrder, BOB_ID, MESSAGE_ID, PLAIN, RANDOM));
    }

    @Test
    void messageToSelfRoundTrips() {
        byte[] sealed = Sealer.seal(ALICE, ALICE_ID, ALICE.publicBundle(), ALICE_ID, MESSAGE_ID, PLAIN, RANDOM);
        assertArrayEquals(
                PLAIN,
                Sealer.open(ALICE, ALICE_ID, ALICE.publicBundle(), ALICE_ID, MESSAGE_ID, sealed).orElseThrow());
    }

    @Test
    void messageIdsThatDifferOnlyByFieldBoundaryDoNotCollide() {
        UUID one = new UUID(0, 1);
        byte[] sealed = Sealer.seal(ALICE, one, BOB.publicBundle(), BOB_ID, "ab", PLAIN, RANDOM);
        assertUnreadable(Sealer.open(BOB, BOB_ID, ALICE.publicBundle(), one, "a", sealed));
        assertUnreadable(Sealer.open(BOB, BOB_ID, ALICE.publicBundle(), one, "abc", sealed));
        assertTrue(Sealer.open(BOB, BOB_ID, ALICE.publicBundle(), one, "ab", sealed).isPresent());
    }

    @Test
    void aNoteAndAMessageNeverOpenAsEachOtherWhateverTheMessageIsCalled() {
        byte[] note = Sealer.sealNote(ALICE, ALICE_ID, BOB.publicBundle(), BOB_ID, PLAIN, RANDOM);
        assertArrayEquals(PLAIN, Sealer.openNote(BOB, BOB_ID, ALICE.publicBundle(), ALICE_ID, note).orElseThrow());
        assertUnreadable(Sealer.open(BOB, BOB_ID, ALICE.publicBundle(), ALICE_ID, "live", note));

        byte[] message = Sealer.seal(ALICE, ALICE_ID, BOB.publicBundle(), BOB_ID, "live", PLAIN, RANDOM);
        assertUnreadable(Sealer.openNote(BOB, BOB_ID, ALICE.publicBundle(), ALICE_ID, message));
        assertUnreadable(Sealer.openNote(BOB, BOB_ID, null, ALICE_ID, note));
    }
}
