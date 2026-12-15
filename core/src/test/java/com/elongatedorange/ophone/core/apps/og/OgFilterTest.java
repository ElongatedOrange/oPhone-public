package com.elongatedorange.ophone.core.apps.og;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;

class OgFilterTest {
    private static void same(int expected, int actual) {
        assertEquals(Integer.toHexString(expected), Integer.toHexString(actual));
    }

    @Test
    void noneLeavesEveryColourAlone() {
        for (int rgb : new int[] {0x000000, 0xFFFFFF, 0xC86432, 0x123456}) {
            same(rgb, OgFilter.NONE.apply(rgb));
        }
    }

    @Test
    void monoIsTheLumaOfTheColour() {
        same(0x4C4C4C, OgFilter.MONO.apply(0xFF0000));
        same(0x969696, OgFilter.MONO.apply(0x00FF00));
        same(0x1D1D1D, OgFilter.MONO.apply(0x0000FF));
        same(0xFFFFFF, OgFilter.MONO.apply(0xFFFFFF));
        same(0x000000, OgFilter.MONO.apply(0x000000));
    }

    @Test
    void sepiaIsTheStandardMatrixClamped() {
        same(0xFFFFEF, OgFilter.SEPIA.apply(0xFFFFFF));
        same(0x000000, OgFilter.SEPIA.apply(0x000000));
        same(0x645945, OgFilter.SEPIA.apply(0xFF0000));
        same(0xA59372, OgFilter.SEPIA.apply(0xC86432));
    }

    @Test
    void vividRaisesSaturationThenContrast() {
        same(0x808080, OgFilter.VIVID.apply(0x808080));
        same(0xFF0000, OgFilter.VIVID.apply(0xFF0000));
        same(0xF35608, OgFilter.VIVID.apply(0xC86432));
        same(0xFFFFFF, OgFilter.VIVID.apply(0xFFFFFF));
        same(0x000000, OgFilter.VIVID.apply(0x000000));
    }

    @Test
    void netherTintsTowardsRedThenRaisesContrast() {
        same(0x725140, OgFilter.NETHER.apply(0x646464));
        same(0xFFE2B8, OgFilter.NETHER.apply(0xFFFFFF));
        same(0x000000, OgFilter.NETHER.apply(0x000000));
    }

    @Test
    void theBitsAboveTheColourAreKept() {
        for (OgFilter f : OgFilter.values()) {
            assertEquals(0xFF, f.apply(0xFF336699) >>> 24, f.name());
            assertEquals(0, f.apply(0x00336699) >>> 24, f.name());
        }
    }
}
