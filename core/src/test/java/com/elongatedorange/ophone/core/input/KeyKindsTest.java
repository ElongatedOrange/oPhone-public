package com.elongatedorange.ophone.core.input;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;

class KeyKindsTest {
    @Test void plainKeyIsOther() {
        assertEquals(KeyKind.OTHER, KeyKinds.classify(false, false, false, false, false, false));
    }

    @Test void eachFlagMapsToItsKind() {
        assertEquals(KeyKind.ESCAPE, KeyKinds.classify(true, false, false, false, false, false));
        assertEquals(KeyKind.PHONE_KEYBIND, KeyKinds.classify(false, true, false, false, false, false));
        assertEquals(KeyKind.MOVEMENT, KeyKinds.classify(false, false, true, false, false, false));
        assertEquals(KeyKind.JUMP, KeyKinds.classify(false, false, false, true, false, false));
        assertEquals(KeyKind.SNEAK, KeyKinds.classify(false, false, false, false, true, false));
        assertEquals(KeyKind.SPRINT, KeyKinds.classify(false, false, false, false, false, true));
    }

    @Test void escapeWinsOverEverything() {
        assertEquals(KeyKind.ESCAPE, KeyKinds.classify(true, true, true, true, true, true));
    }

    @Test void phoneKeybindWinsOverMovement() {
        assertEquals(KeyKind.PHONE_KEYBIND, KeyKinds.classify(false, true, true, true, true, true));
    }

    @Test void movementWinsOverJumpSneakAndSprint() {
        assertEquals(KeyKind.MOVEMENT, KeyKinds.classify(false, false, true, true, true, true));
        assertEquals(KeyKind.JUMP, KeyKinds.classify(false, false, false, true, true, true));
        assertEquals(KeyKind.SNEAK, KeyKinds.classify(false, false, false, false, true, true));
    }
}
