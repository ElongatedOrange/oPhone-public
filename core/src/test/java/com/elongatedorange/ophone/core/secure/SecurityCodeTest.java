package com.elongatedorange.ophone.core.secure;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.security.SecureRandom;
import java.util.Arrays;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class SecurityCodeTest {
    private static final SecureRandom RANDOM = new SecureRandom();
    private static final UUID LOW = UUID.fromString("00000000-0000-0000-0000-000000000001");
    private static final UUID HIGH = UUID.fromString("ffffffff-ffff-ffff-ffff-fffffffffffe");
    private static final String LOW_HALF = "664787422712774300284683234505";
    private static final String HIGH_HALF = "511481198498003260764167229389";

    private static byte[] filled(int value) {
        byte[] out = new byte[32];
        Arrays.fill(out, (byte) value);
        return out;
    }

    private static byte[] randomKey() {
        byte[] out = new byte[32];
        RANDOM.nextBytes(out);
        return out;
    }

    @Test
    void knownAnswer() {
        assertEquals(LOW_HALF, SecurityCode.half(LOW, filled(0x11)));
        assertEquals(HIGH_HALF, SecurityCode.half(HIGH, filled(0x22)));
        assertEquals(LOW_HALF + HIGH_HALF, SecurityCode.of(LOW, filled(0x11), HIGH, filled(0x22)));
    }

    @Test
    void isSixtyDigitsShownAsTwelveGroupsOfFive() {
        for (int i = 0; i < 5; i++) {
            String code = SecurityCode.of(UUID.randomUUID(), randomKey(), UUID.randomUUID(), randomKey());
            assertTrue(code.matches("\\d{60}"), code);
            List<String> groups = SecurityCode.groups(code);
            assertEquals(12, groups.size());
            assertTrue(groups.stream().allMatch(g -> g.matches("\\d{5}")), code);
            assertEquals(code, String.join("", groups));
        }
        assertEquals(List.of("66478", "74227", "12774", "30028", "46832", "34505"), SecurityCode.groups(LOW_HALF));
        assertThrows(IllegalArgumentException.class, () -> SecurityCode.groups("1234"));
        assertThrows(IllegalArgumentException.class, () -> SecurityCode.groups(null));
    }

    @Test
    void bothSidesComputeTheSameCode() {
        for (int i = 0; i < 5; i++) {
            UUID a = UUID.randomUUID();
            UUID b = UUID.randomUUID();
            byte[] keyA = randomKey();
            byte[] keyB = randomKey();
            assertEquals(SecurityCode.of(a, keyA, b, keyB), SecurityCode.of(b, keyB, a, keyA));
        }
        assertEquals(
                SecurityCode.of(LOW, filled(0x11), HIGH, filled(0x22)),
                SecurityCode.of(HIGH, filled(0x22), LOW, filled(0x11)));
    }

    @Test
    void eachHalfDependsOnlyOnItsOwnParty() {
        String code = SecurityCode.of(LOW, filled(0x11), HIGH, filled(0x22));
        String otherPeer = SecurityCode.of(LOW, filled(0x11), HIGH, filled(0x33));
        assertEquals(code.substring(0, 30), otherPeer.substring(0, 30));
        assertNotEquals(code.substring(30), otherPeer.substring(30));
        String otherSelf = SecurityCode.of(LOW, filled(0x44), HIGH, filled(0x22));
        assertNotEquals(code.substring(0, 30), otherSelf.substring(0, 30));
        assertEquals(code.substring(30), otherSelf.substring(30));
        assertEquals(SecurityCode.half(HIGH, filled(0x22)), code.substring(30));
    }

    @Test
    void halvesAreInAccountOrderWhateverTheArgumentOrder() {
        UUID between = UUID.fromString("80000000-0000-0000-0000-000000000000");
        String code = SecurityCode.of(between, filled(0x55), LOW, filled(0x11));
        assertEquals(LOW_HALF + SecurityCode.half(between, filled(0x55)), code);
        assertEquals(SecurityCode.half(between, filled(0x55)) + HIGH_HALF,
                SecurityCode.of(HIGH, filled(0x22), between, filled(0x55)));
    }

    @Test
    void changesWhenEitherKeyChanges() {
        String code = SecurityCode.of(LOW, filled(0x11), HIGH, filled(0x22));
        byte[] changed = filled(0x11);
        changed[31] ^= 1;
        assertNotEquals(code, SecurityCode.of(LOW, changed, HIGH, filled(0x22)));
        changed = filled(0x22);
        changed[0] ^= 1;
        assertNotEquals(code, SecurityCode.of(LOW, filled(0x11), HIGH, changed));
    }

    @Test
    void changesWhenKeysOrAccountsAreSwapped() {
        String code = SecurityCode.of(LOW, filled(0x11), HIGH, filled(0x22));
        assertNotEquals(code, SecurityCode.of(LOW, filled(0x22), HIGH, filled(0x11)));
        assertNotEquals(code, SecurityCode.of(LOW, filled(0x11), UUID.randomUUID(), filled(0x22)));
        assertNotEquals(SecurityCode.half(LOW, filled(0x11)), SecurityCode.half(HIGH, filled(0x11)));
    }

    @Test
    void identitiesGiveTheSameCodeAsTheirSignKeys() {
        Identity a = Identity.generate(RANDOM);
        Identity b = Identity.generate(RANDOM);
        assertEquals(
                SecurityCode.of(LOW, a.signKey(), HIGH, b.signKey()),
                SecurityCode.of(HIGH, b.publicBundle().signKey(), LOW, a.publicBundle().signKey()));
    }

    @Test
    void refusesKeysOfTheWrongLength() {
        assertThrows(IllegalArgumentException.class, () -> SecurityCode.of(LOW, new byte[31], HIGH, filled(1)));
        assertThrows(IllegalArgumentException.class, () -> SecurityCode.of(LOW, filled(1), HIGH, null));
        assertThrows(IllegalArgumentException.class, () -> SecurityCode.half(LOW, new byte[33]));
    }
}
