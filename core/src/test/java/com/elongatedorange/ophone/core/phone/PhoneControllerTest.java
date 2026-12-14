package com.elongatedorange.ophone.core.phone;

import static com.elongatedorange.ophone.core.phone.PhoneState.AWAY;
import static com.elongatedorange.ophone.core.phone.PhoneState.FOCUSED;
import static com.elongatedorange.ophone.core.phone.PhoneState.OUT;
import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;

class PhoneControllerTest {
    @Test void raiseKeyTogglesAwayAndOut() {
        var c = new PhoneController();
        c.toggleRaised(); assertEquals(OUT, c.state());
        c.toggleRaised(); assertEquals(AWAY, c.state());
    }
    @Test void focusKeyFromAwayGoesStraightToFocused() {
        var c = new PhoneController(); c.toggleFocus();
        assertEquals(FOCUSED, c.state());
    }
    @Test void focusKeyTogglesOutAndFocused() {
        var c = new PhoneController(); c.toggleRaised();
        c.toggleFocus(); assertEquals(FOCUSED, c.state());
        c.toggleFocus(); assertEquals(OUT, c.state());
    }
    @Test void raiseKeyWhileFocusedPutsPhoneAway() {
        var c = new PhoneController(); c.toggleFocus(); c.toggleRaised();
        assertEquals(AWAY, c.state());
    }
    @Test void suspendFocusDropsToOutNotAway() {
        var c = new PhoneController(); c.toggleFocus(); c.suspendFocus();
        assertEquals(OUT, c.state());
    }
    @Test void suspendFocusWhenNotFocusedDoesNothing() {
        var c = new PhoneController(); c.toggleRaised(); c.suspendFocus();
        assertEquals(OUT, c.state());
        var away = new PhoneController(); away.suspendFocus();
        assertEquals(AWAY, away.state());
    }
    @Test void forceAwayFromAnyState() {
        var c = new PhoneController(); c.toggleFocus(); c.forceAway();
        assertEquals(AWAY, c.state());
        assertEquals(0f, c.focusProgress(0f));
        assertEquals(0f, c.focusProgress(1f));
    }
    @Test void forceAwaySnapsRaiseProgressToZeroWithoutAnimating() {
        var c = new PhoneController(); c.toggleFocus();
        for (int i = 0; i < 6; i++) c.tick();
        c.forceAway();
        assertEquals(0f, c.raiseProgress(0f));
        assertEquals(0f, c.raiseProgress(1f));
    }
    @Test void raiseProgressReachesOneAfterSixTicks() {
        var c = new PhoneController(); c.toggleRaised();
        for (int i = 0; i < 6; i++) c.tick();
        assertEquals(1f, c.raiseProgress(1f));
        c.tick();
        assertEquals(1f, c.raiseProgress(0f));
    }
    @Test void raiseProgressIsStillRisingAfterFiveTicks() {
        var c = new PhoneController(); c.toggleRaised();
        for (int i = 0; i < 5; i++) c.tick();
        assertEquals(5f / 6f, c.raiseProgress(1f), 1e-6f);
    }
    @Test void raiseProgressInterpolatesBetweenPreviousAndCurrentTick() {
        var c = new PhoneController(); c.toggleRaised();
        for (int i = 0; i < 5; i++) c.tick();
        assertEquals(4f / 6f, c.raiseProgress(0f), 1e-6f);
        assertEquals(4.5f / 6f, c.raiseProgress(0.5f), 1e-6f);
        assertEquals(5f / 6f, c.raiseProgress(1f), 1e-6f);
    }
    @Test void focusProgressReachesOneAfterFiveTicks() {
        var c = new PhoneController(); c.toggleFocus();
        for (int i = 0; i < 5; i++) c.tick();
        assertEquals(1f, c.focusProgress(1f));
    }
    @Test void toggleFocusFromAwayStartsBothAnimations() {
        var c = new PhoneController(); c.toggleFocus();
        for (int i = 0; i < 5; i++) c.tick();
        assertEquals(5f / 6f, c.raiseProgress(1f), 1e-6f);
        assertEquals(1f, c.focusProgress(1f));
        c.tick();
        assertEquals(1f, c.raiseProgress(1f));
    }
    @Test void raiseProgressLowersBackToZeroAfterSixTicks() {
        var c = new PhoneController(); c.toggleRaised();
        for (int i = 0; i < 6; i++) c.tick();
        c.toggleRaised();
        for (int i = 0; i < 5; i++) c.tick();
        assertEquals(1f / 6f, c.raiseProgress(1f), 1e-6f);
        c.tick();
        assertEquals(0f, c.raiseProgress(1f));
    }
    @Test void progressIsClampedToUnitRange() {
        var c = new PhoneController(); c.toggleRaised();
        for (int i = 0; i < 5; i++) c.tick();
        assertEquals(1f, c.raiseProgress(3f));
        assertEquals(0f, c.raiseProgress(-5f));
    }
}
