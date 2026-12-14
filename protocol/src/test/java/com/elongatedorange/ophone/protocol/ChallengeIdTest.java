package com.elongatedorange.ophone.protocol;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.security.SecureRandom;
import org.junit.jupiter.api.Test;

class ChallengeIdTest {
    private static final String HEX39 = "123456789abcdef0123456789abcdef012345678";
    private static final String VALID = "0" + HEX39.substring(0, 39);

    @Test
    void zeroThenThirtyNineLowercaseHexIsValid() {
        assertEquals(40, VALID.length());
        assertTrue(ChallengeId.isValid(VALID));
    }

    @Test
    void everythingElseIsNot() {
        assertFalse(ChallengeId.isValid("1" + HEX39.substring(0, 39)));
        assertFalse(ChallengeId.isValid("-" + HEX39.substring(0, 39)));
        assertFalse(ChallengeId.isValid("0123456789abcdef0123456789abcdef0123456789abcdef"));
        assertFalse(ChallengeId.isValid(VALID.toUpperCase(java.util.Locale.ROOT)));
        assertFalse(ChallengeId.isValid(VALID.substring(0, 39)));
        assertFalse(ChallengeId.isValid(VALID + "0"));
        assertFalse(ChallengeId.isValid(""));
        assertFalse(ChallengeId.isValid(null));
    }

    @Test
    void generatedIdsAreValid() {
        SecureRandom random = new SecureRandom();
        for (int i = 0; i < 1000; i++) {
            String id = ChallengeId.generate(random);
            assertTrue(ChallengeId.isValid(id), id);
        }
    }
}
