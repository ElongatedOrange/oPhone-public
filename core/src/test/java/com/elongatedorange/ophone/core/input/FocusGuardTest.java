package com.elongatedorange.ophone.core.input;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class FocusGuardTest {
    @Test void suspendsWhenVanillaScreenOpen() { assertTrue(FocusGuard.shouldSuspend(true, true, true, false)); }
    @Test void suspendsWhenDead() { assertTrue(FocusGuard.shouldSuspend(false, false, true, false)); }
    @Test void suspendsWhenNotInWorld() { assertTrue(FocusGuard.shouldSuspend(false, true, false, false)); }
    @Test void suspendsWhenThePhoneCannotBeSeen() { assertTrue(FocusGuard.shouldSuspend(false, true, true, true)); }
    @Test void doesNotSuspendInNormalPlay() { assertFalse(FocusGuard.shouldSuspend(false, true, true, false)); }

    @Test void phoneIsHiddenWithTheHudHidden() { assertTrue(FocusGuard.phoneHidden(true, false, true)); }
    @Test void phoneIsHiddenInSpectatorMode() { assertTrue(FocusGuard.phoneHidden(false, true, true)); }
    @Test void phoneIsHiddenWhenTheCameraIsAnotherEntity() { assertTrue(FocusGuard.phoneHidden(false, false, false)); }
    @Test void phoneIsShownInNormalPlay() { assertFalse(FocusGuard.phoneHidden(false, false, true)); }
}
