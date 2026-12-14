package com.elongatedorange.ophone.core.maps;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;

class BearingTest {
    private static final float EPS = 0.01f;

    @Test void straightAheadIsZeroInEveryFacing() {
        assertEquals(0f, Bearing.arrowDegrees(0, 0, 0f, 0, 10), EPS);
        assertEquals(0f, Bearing.arrowDegrees(0, 0, 90f, -10, 0), EPS);
        assertEquals(0f, Bearing.arrowDegrees(0, 0, 180f, 0, -10), EPS);
        assertEquals(0f, Bearing.arrowDegrees(0, 0, -90f, 10, 0), EPS);
    }

    @Test void theFourQuadrantsSeenFacingSouth() {
        assertEquals(45f, Bearing.arrowDegrees(0, 0, 0f, -10, 10), EPS);
        assertEquals(135f, Bearing.arrowDegrees(0, 0, 0f, -10, -10), EPS);
        assertEquals(225f, Bearing.arrowDegrees(0, 0, 0f, 10, -10), EPS);
        assertEquals(315f, Bearing.arrowDegrees(0, 0, 0f, 10, 10), EPS);
    }

    @Test void theCardinalDirectionsSeenFacingSouth() {
        assertEquals(90f, Bearing.arrowDegrees(0, 0, 0f, -10, 0), EPS);
        assertEquals(180f, Bearing.arrowDegrees(0, 0, 0f, 0, -10), EPS);
        assertEquals(270f, Bearing.arrowDegrees(0, 0, 0f, 10, 0), EPS);
    }

    @Test void theStartNeedNotBeTheOrigin() {
        assertEquals(90f, Bearing.arrowDegrees(100, -40, 0f, 90, -40), EPS);
        assertEquals(0f, Bearing.arrowDegrees(-7.5, 3.5, 180f, -7.5, -20), EPS);
    }

    @Test void yawWrapsEitherWay() {
        assertEquals(10f, Bearing.arrowDegrees(0, 0, 170f, 0, -10), EPS);
        assertEquals(350f, Bearing.arrowDegrees(0, 0, -170f, 0, -10), EPS);
        assertEquals(90f, Bearing.arrowDegrees(0, 0, 360f, -10, 0), EPS);
        assertEquals(90f, Bearing.arrowDegrees(0, 0, -720f, -10, 0), EPS);
        assertEquals(0f, Bearing.arrowDegrees(0, 0, 450f, -10, 0), EPS);
        assertEquals(10f, Bearing.arrowDegrees(0, 0, -190f, 0, -10), EPS);
    }

    @Test void theResultIsAlwaysFromZeroUpToButNot360() {
        for (int yaw = -1080; yaw <= 1080; yaw += 7) {
            for (int a = 0; a < 360; a += 11) {
                double r = Math.toRadians(a);
                float d = Bearing.arrowDegrees(3, 4, yaw, 3 + Math.sin(r) * 50, 4 + Math.cos(r) * 50);
                assertEquals(true, d >= 0f && d < 360f, "yaw " + yaw + " angle " + a + " gave " + d);
            }
        }
    }

    @Test void theSamePlaceOrABrokenNumberPointsAhead() {
        assertEquals(0f, Bearing.arrowDegrees(5, 5, 123f, 5, 5), EPS);
        assertEquals(0f, Bearing.arrowDegrees(Double.NaN, 5, 0f, 5, 5), EPS);
        assertEquals(0f, Bearing.arrowDegrees(0, 0, Float.NaN, 5, 5), EPS);
        assertEquals(0f, Bearing.arrowDegrees(0, 0, Float.POSITIVE_INFINITY, 5, 5), EPS);
    }

    @Test void blocksIsTheLevelDistanceRounded() {
        assertEquals(0, Bearing.blocks(1, 1, 1, 1));
        assertEquals(5, Bearing.blocks(0, 0, 3, 4));
        assertEquals(5, Bearing.blocks(-3, 0, 0, -4));
        assertEquals(1, Bearing.blocks(0, 0, 0.6, 0));
        assertEquals(0, Bearing.blocks(0, 0, 0.4, 0));
        assertEquals(60_000_000, Bearing.blocks(-30_000_000, 0, 30_000_000, 0));
        assertEquals(Integer.MAX_VALUE, Bearing.blocks(-1e300, 0, 1e300, 0));
        assertEquals(0, Bearing.blocks(Double.NaN, 0, 1, 0));
    }
}
