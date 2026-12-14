package com.elongatedorange.ophone.core.phone;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.elongatedorange.ophone.core.ui.ImageRef.Feed;
import org.junit.jupiter.api.Test;

class CameraZoomTest {
    private final CameraZoom zoom = new CameraZoom();
    private static final float NOTCH = CameraZoom.UNITS_PER_NOTCH;

    @Test
    void theWheelZoomsInAwayAndOutTowardAndEachCameraHasItsOwn() {
        assertEquals(1f, zoom.zoom(Feed.REAR));
        zoom.scroll(Feed.REAR, NOTCH);
        assertEquals(CameraZoom.STEP, zoom.zoom(Feed.REAR), 1e-5f);
        assertEquals(1f, zoom.zoom(Feed.SELFIE), "the other camera is untouched");
        zoom.scroll(Feed.REAR, -NOTCH);
        assertEquals(1f, zoom.zoom(Feed.REAR), "back exactly to 1x");
        zoom.scroll(Feed.SELFIE, -2 * NOTCH);
        assertTrue(zoom.zoom(Feed.SELFIE) < 1f, "out past 1x: wider");
    }

    @Test
    void staysWithinItsRangeAndSnapsTo1x() {
        for (int i = 0; i < 100; i++) zoom.scroll(Feed.REAR, NOTCH);
        assertEquals(CameraZoom.MAX, zoom.zoom(Feed.REAR));
        for (int i = 0; i < 100; i++) zoom.scroll(Feed.REAR, -NOTCH);
        assertEquals(CameraZoom.MIN, zoom.zoom(Feed.REAR));
        zoom.set(Feed.REAR, 1.02f);
        assertEquals(1f, zoom.zoom(Feed.REAR));
        zoom.scroll(Feed.REAR, Float.NaN);
        assertEquals(1f, zoom.zoom(Feed.REAR));
        zoom.set(Feed.SELFIE, 3f);
        zoom.reset();
        assertEquals(1f, zoom.zoom(Feed.SELFIE));
    }

    @Test
    void labels() {
        assertEquals("1x", zoom.label(Feed.REAR));
        zoom.set(Feed.REAR, 2.5f);
        assertEquals("2.5x", zoom.label(Feed.REAR));
        zoom.set(Feed.REAR, 2.04f);
        assertEquals("2x", zoom.label(Feed.REAR));
        zoom.set(Feed.REAR, 0.5f);
        assertEquals("0.5x", zoom.label(Feed.REAR));
    }

    @Test
    void zoomNarrowsTheFieldOfViewByTheTangentOfItsHalfAngle() {
        assertEquals(70f, CameraZoom.zoomedFov(70f, 1f));
        float two = CameraZoom.zoomedFov(70f, 2f);
        assertEquals(Math.tan(Math.toRadians(35)) / 2, Math.tan(Math.toRadians(two / 2)), 1e-5);
        assertTrue(CameraZoom.zoomedFov(70f, 0.5f) > 70f, "below 1x: wider");
        assertTrue(CameraZoom.zoomedFov(110f, CameraZoom.MIN) <= CameraZoom.FOV_MAX);
        assertTrue(CameraZoom.zoomedFov(30f, CameraZoom.MAX) >= CameraZoom.FOV_MIN);
    }

    @Test
    void theFixedZoomNeverMoves() {
        CameraZoom.FIXED.scroll(Feed.REAR, NOTCH);
        CameraZoom.FIXED.set(Feed.SELFIE, 4f);
        assertEquals(1f, CameraZoom.FIXED.zoom(Feed.REAR));
        assertEquals(1f, CameraZoom.FIXED.zoom(Feed.SELFIE));
    }
}
