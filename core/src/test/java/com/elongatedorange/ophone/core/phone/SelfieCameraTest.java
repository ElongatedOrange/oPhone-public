package com.elongatedorange.ophone.core.phone;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class SelfieCameraTest {

    @Test
    void noWallGivesFullDistance() {
        assertEquals(1.4f, SelfieCamera.distance(Double.POSITIVE_INFINITY));
        assertEquals(1.4f, SelfieCamera.distance(5.0));
        assertEquals(1.4f, SelfieCamera.distance(SelfieCamera.RAY_LENGTH));
    }

    @Test
    void wallInRangePullsCameraJustInFrontOfIt() {
        float d = SelfieCamera.distance(0.8);
        assertTrue(d < 0.8f, "camera must stay in front of the wall, got " + d);
        assertTrue(d > 0.6f, "camera should only be pulled in a little, got " + d);
    }

    @Test
    void wallJustPastFullDistanceStillKeepsClearance() {
        float d = SelfieCamera.distance(1.45);
        assertTrue(d < 1.45f && d <= 1.4f, "got " + d);
    }

    @Test
    void wallAtTheEyesNeverPutsCameraBehindThem() {
        assertEquals(0f, SelfieCamera.distance(0.05));
        assertEquals(0f, SelfieCamera.distance(0.0));
        assertEquals(0f, SelfieCamera.distance(-1.0));
    }

    @Test
    void notANumberIsTreatedAsNoWall() {
        assertEquals(1.4f, SelfieCamera.distance(Double.NaN));
    }

    @Test
    void alwaysBetweenEyesAndFullDistance() {
        for (double hit = -2; hit <= 3; hit += 0.01) {
            float d = SelfieCamera.distance(hit);
            assertTrue(d >= 0f && d <= SelfieCamera.DISTANCE, "hit " + hit + " gave " + d);
            if (hit < SelfieCamera.RAY_LENGTH && hit > 0) {
                assertTrue(d < hit, "hit " + hit + " gave " + d);
            }
        }
    }
}
