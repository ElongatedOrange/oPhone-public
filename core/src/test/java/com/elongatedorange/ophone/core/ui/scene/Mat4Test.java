package com.elongatedorange.ophone.core.ui.scene;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;

class Mat4Test {
    private static final float EPS = 1e-5f;

    private static void assertVec(Vec3 expected, Vec3 actual) {
        assertEquals(expected.x(), actual.x(), EPS, "x");
        assertEquals(expected.y(), actual.y(), EPS, "y");
        assertEquals(expected.z(), actual.z(), EPS, "z");
    }

    @Test
    void translationMovesPoints() {
        assertVec(new Vec3(1, 2, 3), Mat4.translation(1, 2, 3).transformPoint(new Vec3(0, 0, 0)));
    }

    @Test
    void rotationYQuarterTurnMapsXToMinusZ() {
        assertVec(new Vec3(0, 0, -1),
                Mat4.rotationY((float) (Math.PI / 2)).transformPoint(new Vec3(1, 0, 0)));
    }

    @Test
    void timesAppliesRightFirst() {
        Mat4 m = Mat4.translation(1, 0, 0).times(Mat4.scale(2, 2, 2));
        assertVec(new Vec3(3, 0, 0), m.transformPoint(new Vec3(1, 0, 0)));
    }

    @Test
    void toArrayIsColumnMajor() {
        float[] a = Mat4.translation(1, 2, 3).toArray();
        assertEquals(1f, a[12]);
        assertEquals(2f, a[13]);
        assertEquals(3f, a[14]);
    }

    @Test
    void equalMatricesAreEqual() {
        assertEquals(Mat4.translation(1, 2, 3), Mat4.translation(1, 2, 3));
        assertEquals(Mat4.translation(1, 2, 3).hashCode(), Mat4.translation(1, 2, 3).hashCode());
    }
}
