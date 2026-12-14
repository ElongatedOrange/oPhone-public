package com.elongatedorange.ophone.core.input;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.elongatedorange.ophone.core.input.HeldKeySync.Action;
import org.junit.jupiter.api.Test;

class HeldKeySyncTest {
    private final HeldKeySync<String> sync = new HeldKeySync<>();

    @Test void worldRoutedKeyIsLeftAlone() {
        assertEquals(Action.NONE, sync.update("w", Route.WORLD, true, true, true, false));
        assertEquals(Action.NONE, sync.update("w", Route.WORLD, false, true, true, false));
    }

    @Test void heldKeyIsReleasedWhenItBecomesPhoneRouted() {
        assertEquals(Action.RELEASE, sync.update("w", Route.PHONE, true, true, true, false));
    }

    @Test void phoneRoutedKeyThatIsNotDownNeedsNothing() {
        assertEquals(Action.NONE, sync.update("w", Route.PHONE, false, true, true, false));
    }

    @Test void stillHeldKeyIsPressedAgainWhenItReturnsToTheWorld() {
        sync.update("w", Route.PHONE, true, true, true, false);
        assertEquals(Action.PRESS, sync.update("w", Route.WORLD, false, true, true, false));
    }

    @Test void keyPressedWhilePhoneRoutedAndStillHeldIsPressedOnReturn() {
        sync.update("w", Route.PHONE, false, false, true, false);
        assertEquals(Action.PRESS, sync.update("w", Route.WORLD, false, true, true, false));
    }

    @Test void releasedKeyIsNotPressedOnReturn() {
        sync.update("w", Route.PHONE, true, true, true, false);
        assertEquals(Action.NONE, sync.update("w", Route.WORLD, false, false, true, false));
    }

    @Test void pressHappensOnlyOnTheFirstWorldUpdate() {
        sync.update("w", Route.PHONE, true, true, true, false);
        sync.update("w", Route.WORLD, false, false, true, false);
        assertEquals(Action.NONE, sync.update("w", Route.WORLD, false, true, true, false));
    }

    @Test void unrestorableKeyIsNeverPressedAgain() {
        sync.update("sneak", Route.PHONE, true, true, true, false);
        assertEquals(Action.NONE, sync.update("sneak", Route.WORLD, false, true, false, false));
    }

    @Test void keyAlreadyDownIsNotPressedAgain() {
        sync.update("w", Route.PHONE, false, true, true, false);
        assertEquals(Action.NONE, sync.update("w", Route.WORLD, true, true, true, false));
    }

    @Test void keysAreTrackedIndependently() {
        sync.update("w", Route.PHONE, true, true, true, false);
        assertEquals(Action.NONE, sync.update("a", Route.WORLD, false, true, true, false));
        assertEquals(Action.PRESS, sync.update("w", Route.WORLD, false, true, true, false));
    }

    @Test void clearForgetsPhoneRoutedKeys() {
        sync.update("w", Route.PHONE, true, true, true, false);
        sync.clear();
        assertEquals(Action.NONE, sync.update("w", Route.WORLD, false, true, true, false));
    }

    @Test void keyGivenBackWhileFocusedIsNotPressedIntoTheWorld() {
        sync.update("a", Route.PHONE, false, true, true, true);
        assertEquals(Action.NONE, sync.update("a", Route.WORLD, false, true, true, true));
        assertTrue(sync.heldOver("a"), "its repeats must not reach the world");
    }

    @Test void heldOverKeyIsNotPressedWhenThePhoneThenUnfocuses() {
        sync.update("a", Route.PHONE, false, true, true, true);
        sync.update("a", Route.WORLD, false, true, true, true);
        assertEquals(Action.NONE, sync.update("a", Route.WORLD, false, true, true, false));
        assertTrue(sync.heldOver("a"));
    }

    @Test void releasingAHeldOverKeyEndsIt() {
        sync.update("a", Route.PHONE, false, true, true, true);
        sync.update("a", Route.WORLD, false, true, true, true);
        sync.released("a");
        assertFalse(sync.heldOver("a"));
    }

    @Test void aKeySeenUpEndsHeldOver() {
        sync.update("a", Route.PHONE, false, true, true, true);
        sync.update("a", Route.WORLD, false, true, true, true);
        sync.update("a", Route.WORLD, false, false, true, true);
        assertFalse(sync.heldOver("a"), "a release that was missed is caught on the next update");
    }

    @Test void keyNotHeldWhenGivenBackIsNotHeldOver() {
        sync.update("a", Route.PHONE, false, false, true, true);
        assertEquals(Action.NONE, sync.update("a", Route.WORLD, false, false, true, true));
        assertFalse(sync.heldOver("a"));
    }

    @Test void heldOverKeyTakenByThePhoneAgainIsNoLongerHeldOver() {
        sync.update("a", Route.PHONE, false, true, true, true);
        sync.update("a", Route.WORLD, false, true, true, true);
        sync.update("a", Route.PHONE, false, true, true, true);
        assertFalse(sync.heldOver("a"));
    }

    @Test void clearForgetsHeldOverKeys() {
        sync.update("a", Route.PHONE, false, true, true, true);
        sync.update("a", Route.WORLD, false, true, true, true);
        sync.clear();
        assertFalse(sync.heldOver("a"));
    }
}
