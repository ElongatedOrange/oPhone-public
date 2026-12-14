package com.elongatedorange.ophone.core.phone;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class DamageWatchTest {
    private final DamageWatch watch = new DamageWatch();
    private final Object player = new Object();

    @Test void firstSampleIsNeverDamage() {
        assertFalse(watch.update(player, 5f, 10));
    }

    @Test void healthDropIsDamage() {
        watch.update(player, 20f, 0);
        assertTrue(watch.update(player, 18f, 0));
    }

    @Test void hurtTimeRisingIsDamage() {
        watch.update(player, 20f, 0);
        assertTrue(watch.update(player, 20f, 10));
    }

    @Test void hurtTimeCountingDownIsNotDamage() {
        watch.update(player, 20f, 10);
        assertFalse(watch.update(player, 20f, 9));
    }

    @Test void healingIsNotDamage() {
        watch.update(player, 10f, 0);
        assertFalse(watch.update(player, 12f, 0));
    }

    @Test void unchangedIsNotDamage() {
        watch.update(player, 20f, 0);
        assertFalse(watch.update(player, 20f, 0));
    }

    @Test void newPlayerStartsFresh() {
        watch.update(player, 20f, 0);
        assertFalse(watch.update(new Object(), 1f, 10));
    }

    @Test void noPlayerResets() {
        watch.update(player, 20f, 0);
        assertFalse(watch.update(null, 0f, 0));
        assertFalse(watch.update(player, 1f, 0));
    }
}
