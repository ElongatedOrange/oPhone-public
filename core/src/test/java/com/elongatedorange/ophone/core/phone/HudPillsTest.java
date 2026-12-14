package com.elongatedorange.ophone.core.phone;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class HudPillsTest {
    @Test void aPillShowsWithThePhoneAwayWhateverTheCamera() {
        assertTrue(HudPills.shows(true, false, PhoneState.AWAY, true, false, true));
        assertTrue(HudPills.shows(true, false, PhoneState.AWAY, false, false, true));
    }

    @Test void withThePhoneUpInFirstPersonThePhonesOwnScreenSaysIt() {
        assertFalse(HudPills.shows(true, false, PhoneState.OUT, true, false, true));
        assertFalse(HudPills.shows(true, false, PhoneState.FOCUSED, true, false, true));
    }

    @Test void withThePhoneUpInThirdPersonTheScreenIsOutOfSightSoThePillShows() {
        assertTrue(HudPills.shows(true, false, PhoneState.OUT, false, false, true));
        assertTrue(HudPills.shows(true, false, PhoneState.FOCUSED, false, false, true));
    }

    @Test void f1HidesItAndThereIsNoneOutsideAWorldOrWhenNothingRuns() {
        for (PhoneState phone : PhoneState.values()) {
            for (boolean firstPerson : new boolean[] {true, false}) {
                for (boolean hidden : new boolean[] {true, false}) {
                    assertFalse(HudPills.shows(true, true, phone, firstPerson, hidden, true), "F1 " + phone);
                    assertFalse(HudPills.shows(false, false, phone, firstPerson, hidden, true), "no world " + phone);
                    assertFalse(HudPills.shows(true, false, phone, firstPerson, hidden, false),
                            "nothing running " + phone);
                }
            }
        }
    }

    @Test void whileSpectatingOrLookingThroughAnotherEntityThePhoneIsNotDrawnSoThePillShows() {
        for (PhoneState phone : PhoneState.values()) {
            assertTrue(HudPills.shows(true, false, phone, true, true, true), phone.toString());
            assertTrue(HudPills.shows(true, false, phone, false, true, true), phone.toString());
            assertFalse(HudPills.shows(true, true, phone, true, true, true), "F1 still hides it, " + phone);
        }
    }

    @Test void theScreenIsInSightOnlyWithThePhoneUpAndDrawnInFirstPerson() {
        for (PhoneState phone : PhoneState.values()) {
            assertEquals(phone == PhoneState.AWAY, HudPills.screenOutOfSight(phone, true, false), phone.toString());
            assertTrue(HudPills.screenOutOfSight(phone, false, false), phone.toString());
            assertTrue(HudPills.screenOutOfSight(phone, true, true), phone.toString());
        }
    }
}
