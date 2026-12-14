package com.elongatedorange.ophone.core.maps;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;

import org.junit.jupiter.api.Test;

class ConnectionWatchTest {
    @Test void theNumberChangesWithEveryNewConnectionAndOnlyThen() {
        ConnectionWatch watch = new ConnectionWatch();
        assertEquals(0, watch.generation());
        Object first = new Object();
        int a = watch.update(first);
        assertNotEquals(0, a);
        assertEquals(a, watch.update(first), "the same connection, tick after tick");
        assertEquals(a, watch.generation());

        Object second = new Object();
        int b = watch.update(second);
        assertNotEquals(a, b);
        assertEquals(b, watch.update(second));
    }

    @Test void beingOnNoConnectionKeepsTheNumberAndComingBackOnANewOneChangesIt() {
        ConnectionWatch watch = new ConnectionWatch();
        Object first = new Object();
        int a = watch.update(first);
        assertEquals(a, watch.update(null), "between worlds");
        assertEquals(a, watch.update(null));
        assertEquals(a, watch.update(first), "the same connection again (a new level on it) is not a new one");
        assertNotEquals(a, watch.update(new Object()), "left and joined again");
    }

    @Test void connectionsThatAreEqualButNotTheSameAreDifferentConnections() {
        ConnectionWatch watch = new ConnectionWatch();
        int a = watch.update(new String("connection"));
        assertNotEquals(a, watch.update(new String("connection")));
    }

    @Test void theNumberNeverGoesBackToOneAlreadyUsed() {
        ConnectionWatch watch = new ConnectionWatch();
        Object first = new Object();
        Object second = new Object();
        int a = watch.update(first);
        int b = watch.update(second);
        int c = watch.update(first);
        assertNotEquals(b, c);
        assertNotEquals(a, c);
    }
}
