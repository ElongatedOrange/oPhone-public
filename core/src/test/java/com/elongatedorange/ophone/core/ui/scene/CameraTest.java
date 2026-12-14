package com.elongatedorange.ophone.core.ui.scene;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class CameraTest {
    private static final float ASPECT = 360f / 780f;
    private static final Camera CAM =
            new Camera(new Vec3(0, 2.8f, -4.5f), new Vec3(0, 1, 6), 70f, 0.05f, 120f);

    @Test
    void targetProjectsToCentre() {
        Vec3 p = CAM.project(new Vec3(0, 1, 6), ASPECT);
        assertEquals(0.5f, p.x(), 1e-4f);
        assertEquals(0.5f, p.y(), 1e-4f);
    }

    @Test
    void laneZeroIsLeftOfLaneTwo() {
        float left = CAM.project(new Vec3(1.5f, 0, 10), ASPECT).x();
        float right = CAM.project(new Vec3(-1.5f, 0, 10), ASPECT).x();
        assertTrue(left < 0.5f && 0.5f < right, left + " " + right);
    }

    @Test
    void fartherIsHigherOnTheGround() {
        float far = CAM.project(new Vec3(0, 0, 30), ASPECT).y();
        float near = CAM.project(new Vec3(0, 0, 5), ASPECT).y();
        assertTrue(far < near, far + " " + near);
    }

    @Test
    void depthGrowsWithDistance() {
        float near = CAM.project(new Vec3(0, 0, 5), ASPECT).z();
        float far = CAM.project(new Vec3(0, 0, 30), ASPECT).z();
        assertTrue(far > near, far + " " + near);
    }
}
