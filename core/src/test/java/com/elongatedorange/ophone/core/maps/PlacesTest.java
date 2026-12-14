package com.elongatedorange.ophone.core.maps;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.elongatedorange.ophone.protocol.Card;
import com.elongatedorange.ophone.protocol.Cards;
import com.elongatedorange.ophone.protocol.Limits;
import com.elongatedorange.ophone.protocol.ProtocolException;
import org.junit.jupiter.api.Test;

class PlacesTest {
    private static final String OVERWORLD = "minecraft:overworld";

    private static boolean wireAccepts(String dimension, int x, int y, int z) {
        try {
            Cards.decode(Cards.encode(new Card.Location(x, y, z, dimension, null, "Server")));
            return true;
        } catch (ProtocolException | RuntimeException e) {
            return false;
        }
    }

    @Test void anOrdinaryPlaceCanBeShared() {
        assertTrue(Places.shareable(OVERWORLD, 10, 64, -20));
        assertTrue(Places.shareable("mod:deep/dark_1.2-x", 0, 0, 0));
        assertTrue(Places.shareable("x".repeat(Limits.DIMENSION_MAX), Limits.COORD_MAX, Limits.Y_MAX, -Limits.COORD_MAX));
        assertTrue(Places.shareable(OVERWORLD, -Limits.COORD_MAX, Limits.Y_MIN, Limits.COORD_MAX));
    }

    @Test void aDimensionTheWireWouldRefuseCannotBeShared() {
        for (String bad : new String[] {null, "", "x".repeat(Limits.DIMENSION_MAX + 1), "Minecraft:Overworld", "a b",
                "a\nb", "wörld"}) {
            assertFalse(Places.shareable(bad, 0, 0, 0), String.valueOf(bad));
        }
    }

    @Test void coordinatesTheWireWouldRefuseCannotBeShared() {
        assertFalse(Places.shareable(OVERWORLD, Limits.COORD_MAX + 1, 0, 0));
        assertFalse(Places.shareable(OVERWORLD, -Limits.COORD_MAX - 1, 0, 0));
        assertFalse(Places.shareable(OVERWORLD, 0, 0, Limits.COORD_MAX + 1));
        assertFalse(Places.shareable(OVERWORLD, 0, 0, Integer.MIN_VALUE));
        assertFalse(Places.shareable(OVERWORLD, 0, Limits.Y_MAX + 1, 0));
        assertFalse(Places.shareable(OVERWORLD, 0, Limits.Y_MIN - 1, 0));
    }

    @Test void shareableAgreesWithTheProtocol() {
        Object[][] cases = {
                {OVERWORLD, 1, 2, 3}, {"x".repeat(64), 0, 0, 0}, {"x".repeat(65), 0, 0, 0}, {"A", 0, 0, 0},
                {OVERWORLD, 30_000_000, 2048, -30_000_000}, {OVERWORLD, 30_000_001, 0, 0}, {OVERWORLD, 0, 2049, 0},
                {OVERWORLD, 0, -2049, 0}, {"a b", 0, 0, 0}};
        for (Object[] c : cases) {
            String d = (String) c[0];
            int x = (int) c[1];
            int y = (int) c[2];
            int z = (int) c[3];
            assertTrue(Places.shareable(d, x, y, z) == wireAccepts(d, x, y, z), d + " " + x + " " + y + " " + z);
        }
    }

    @Test void theWaypointAndDeathFormsAskTheSameQuestion() {
        assertTrue(Places.shareable(new Waypoint("a", "Home", OVERWORLD, 1, 2, 3, 0)));
        assertFalse(Places.shareable(new Waypoint("a", "Home", "Odd Dimension", 1, 2, 3, 0)));
        assertTrue(Places.shareable(new Death(OVERWORLD, 1, 2, 3, 5L)));
        assertFalse(Places.shareable(new Death(OVERWORLD, 1, 5000, 3, 5L)));
        assertFalse(Places.shareable((Waypoint) null));
        assertFalse(Places.shareable((Death) null));
    }
}
