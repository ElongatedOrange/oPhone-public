package com.elongatedorange.ophone.core.ui;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;

class CoverCropTest {
    private static final float EPS = 1e-5f;

    private static void assertRect(CoverCrop.UvRect r, float u0, float v0, float u1, float v1) {
        assertEquals(u0, r.u0(), EPS, "u0");
        assertEquals(v0, r.v0(), EPS, "v0");
        assertEquals(u1, r.u1(), EPS, "u1");
        assertEquals(v1, r.v1(), EPS, "v1");
    }

    @Test
    void equalAspectUsesTheWholeImage() {
        assertRect(CoverCrop.cover(360, 640, 1080, 1920), 0, 0, 1, 1);
        assertRect(CoverCrop.cover(300, 300, 50, 50), 0, 0, 1, 1);
    }

    @Test
    void tallerBoxCropsTheSidesEvenly() {
        float keep = (360f / 780f) / (9f / 16f);
        CoverCrop.UvRect r = CoverCrop.cover(360, 780, 1080, 1920);
        assertRect(r, (1 - keep) / 2, 0, 1 - (1 - keep) / 2, 1);
        assertEquals(1 - keep, r.u0() + (1 - r.u1()), EPS);
    }

    @Test
    void widerBoxCropsTopAndBottomEvenly() {
        assertRect(CoverCrop.cover(100, 100, 900, 1600), 0, 0.21875f, 1, 0.78125f);
        float keep = (9f / 16f) * (9f / 16f);
        assertRect(CoverCrop.cover(160, 90, 900, 1600), 0, (1 - keep) / 2, 1, 1 - (1 - keep) / 2);
    }

    @Test
    void widerImageCropsTheSides() {
        assertRect(CoverCrop.cover(100, 100, 1600, 900), 0.21875f, 0, 0.78125f, 1);
        assertRect(CoverCrop.cover(90, 160, 160, 90), 0.341796875f, 0, 0.658203125f, 1);
    }

    @Test
    void degenerateSizesUseTheWholeImage() {
        assertRect(CoverCrop.cover(0, 100, 1080, 1920), 0, 0, 1, 1);
        assertRect(CoverCrop.cover(100, 100, 0, 0), 0, 0, 1, 1);
        assertRect(CoverCrop.cover(Float.NaN, 100, 10, 10), 0, 0, 1, 1);
    }
}
