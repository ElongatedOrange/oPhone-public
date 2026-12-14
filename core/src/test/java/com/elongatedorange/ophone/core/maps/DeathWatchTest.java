package com.elongatedorange.ophone.core.maps;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class DeathWatchTest {
    private static DeathWatch settled(Object player) {
        DeathWatch w = new DeathWatch();
        for (int i = 0; i <= DeathWatch.JOIN_GRACE_TICKS; i++) {
            assertFalse(w.update(player, false));
        }
        return w;
    }

    @Test void aDeathIsSeenOnceOnTheTickThePlayerBecomesDead() {
        Object player = new Object();
        DeathWatch w = settled(player);
        assertTrue(w.update(player, true));
        assertFalse(w.update(player, true), "still on the death screen");
        assertFalse(w.update(player, true));
    }

    @Test void theRespawnedPlayerIsANewOneAndCanDieAgainAtOnce() {
        Object first = new Object();
        DeathWatch w = settled(first);
        assertTrue(w.update(first, true));
        Object second = new Object();
        assertFalse(w.update(second, false));
        assertTrue(w.update(second, true), "a respawn is not a join: no wait before a death counts");
        Object third = new Object();
        assertFalse(w.update(third, false));
        assertFalse(w.update(third, false));
        assertTrue(w.update(third, true));
    }

    @Test void aPlayerWhoJoinsAlreadyDeadDidNotDieJustNow() {
        DeathWatch w = new DeathWatch();
        Object player = new Object();
        assertFalse(w.update(player, true));
        assertFalse(w.update(player, true));
    }

    @Test void aJoiningPlayerWhoLooksAliveForAMomentBeforeTheirDeathArrivesDidNotDieJustNow() {
        for (int aliveTicks : new int[] {1, 2, 10, DeathWatch.JOIN_GRACE_TICKS - 1}) {
            DeathWatch w = new DeathWatch();
            Object player = new Object();
            for (int i = 0; i < aliveTicks; i++) {
                assertFalse(w.update(player, false));
            }
            assertFalse(w.update(player, true), "dead " + aliveTicks + " ticks after joining");
            assertFalse(w.update(player, true));
        }
    }

    @Test void afterTheFirstMomentsEveryDeathCountsEvenRightAfterJoining() {
        DeathWatch w = new DeathWatch();
        Object player = new Object();
        for (int i = 0; i < DeathWatch.JOIN_GRACE_TICKS; i++) {
            assertFalse(w.update(player, false));
        }
        assertTrue(w.update(player, true));
        assertEquals(60, DeathWatch.JOIN_GRACE_TICKS, "three seconds");
    }

    @Test void afterJoiningDeadTheNextLifeIsWatchedAsUsual() {
        DeathWatch w = new DeathWatch();
        Object joined = new Object();
        assertFalse(w.update(joined, false));
        assertFalse(w.update(joined, true));
        Object respawned = new Object();
        assertFalse(w.update(respawned, false));
        assertTrue(w.update(respawned, true));
    }

    @Test void twoDeathsInARowAreTwoDeaths() {
        Object first = new Object();
        DeathWatch w = settled(first);
        assertTrue(w.update(first, true));
        Object second = new Object();
        assertFalse(w.update(second, false));
        assertTrue(w.update(second, true));
    }

    @Test void leavingTheWorldIsNotDyingAndComingBackIsAJoin() {
        Object player = new Object();
        DeathWatch w = settled(player);
        assertFalse(w.update(null, false));
        assertFalse(w.update(null, true));
        assertFalse(w.update(player, false));
        assertFalse(w.update(player, true), "seen dead moments after coming back: not a new death");
        DeathWatch again = settled(player);
        assertFalse(again.update(null, false));
        for (int i = 0; i < DeathWatch.JOIN_GRACE_TICKS; i++) {
            assertFalse(again.update(player, false));
        }
        assertTrue(again.update(player, true));
    }
}
