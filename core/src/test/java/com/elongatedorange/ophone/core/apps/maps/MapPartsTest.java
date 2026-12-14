package com.elongatedorange.ophone.core.apps.maps;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.elongatedorange.ophone.core.testing.RecordingCanvas;
import com.elongatedorange.ophone.core.ui.FontWeight;
import java.util.List;
import org.junit.jupiter.api.Test;

class MapPartsTest {
    private static final long MINUTE = 60_000L, HOUR = 60 * MINUTE, DAY = 24 * HOUR;

    private static float[] bounds(RecordingCanvas c) {
        float left = Float.MAX_VALUE, top = Float.MAX_VALUE, right = -Float.MAX_VALUE, bottom = -Float.MAX_VALUE;
        for (String call : c.calls()) {
            String[] a = call.substring(call.indexOf('(') + 1, call.length() - 1).split(", ");
            float x = Float.parseFloat(a[0]), y = Float.parseFloat(a[1]), w = Float.parseFloat(a[2]),
                    h = Float.parseFloat(a[3]);
            assertTrue(w >= 0 && h > 0, call);
            left = Math.min(left, x);
            top = Math.min(top, y);
            right = Math.max(right, x + w);
            bottom = Math.max(bottom, y + h);
        }
        return new float[] {left, top, right, bottom};
    }

    @Test void theArrowsTipTurnsClockwiseFromUp() {
        float[] up = Shapes.arrow(100, 100, 10, 0);
        assertEquals(100f, up[0], 0.001f);
        assertEquals(90f, up[1], 0.001f);
        float[] right = Shapes.arrow(100, 100, 10, 90);
        assertEquals(110f, right[0], 0.001f);
        assertEquals(100f, right[1], 0.001f);
        float[] down = Shapes.arrow(100, 100, 10, 180);
        assertEquals(110f, down[1], 0.001f);
        float[] left = Shapes.arrow(100, 100, 10, 270);
        assertEquals(90f, left[0], 0.001f);
    }

    @Test void theNeedleIsTheSlimmerArrow() {
        float[] arrow = Shapes.arrow(0, 0, 10, 0), needle = Shapes.needle(0, 0, 10, 0);
        assertEquals(arrow[1], needle[1], 0.001f, "the same tip");
        assertTrue(needle[2] < arrow[2], "a narrower wing");
        float[] right = Shapes.needle(100, 100, 10, 90);
        assertEquals(110f, right[0], 0.001f);
    }

    @Test void aPolygonIsFilledInsideItsCorners() {
        RecordingCanvas c = new RecordingCanvas();
        Shapes.polygon(c, new float[] {10, 10, 30, 10, 30, 20, 10, 20}, 0xFF112233);
        assertEquals(20, c.calls().size(), "one row for each half unit");
        float[] b = bounds(c);
        assertEquals(List.of(10f, 10f, 30f, 20f), List.of(b[0], b[1], b[2], b[3]));

        c = new RecordingCanvas();
        Shapes.polygon(c, Shapes.arrow(50, 50, 10, 0), 0xFFFFFFFF);
        b = bounds(c);
        assertTrue(b[0] >= 42 && b[2] <= 58 && b[1] >= 40 && b[3] <= 59, List.of(b[0], b[1], b[2], b[3]).toString());
        assertTrue(c.calls().size() > (b[3] - b[1]) / Shapes.STEP, "some rows are split by the notch");
    }

    @Test void shapesWithBadNumbersDrawNothing() {
        RecordingCanvas c = new RecordingCanvas();
        Shapes.polygon(c, new float[] {0, 0, Float.NaN, 5, 5, 5}, 1);
        Shapes.polygon(c, new float[] {0, 0, 5, Float.POSITIVE_INFINITY, 5, 5}, 1);
        Shapes.polygon(c, new float[] {0, 0, 5, 1e9f, 5, 5}, 1);
        Shapes.polygon(c, new float[] {0, 0, 5, 5}, 1);
        Shapes.line(c, 1, 1, 1, 1, 2, 1);
        Shapes.ring(c, Float.NaN, 0, 5, 3, 1);
        Shapes.ring(c, 0, 0, 3, 5, 1);
        Shapes.corners(c, 0, 0, 10, 10, 0, 1);
        assertTrue(c.calls().isEmpty(), c.calls().toString());
    }

    @Test void insetMovesEveryEdgeIn() {
        float[] square = {0, 0, 10, 0, 10, 10, 0, 10};
        float[] in = Shapes.inset(square, 2);
        float[] want = {2, 2, 8, 2, 8, 8, 2, 8};
        for (int i = 0; i < want.length; i++) assertEquals(want[i], in[i], 0.001f, "corner number " + i);

        float[] arrow = Shapes.arrow(0, 0, 20, 0);
        float[] inner = Shapes.inset(arrow, 2);
        assertEquals(0f, inner[0], 0.001f);
        assertTrue(inner[1] > arrow[1] + 2, "the sharp tip draws back more than the edges");
        assertTrue(inner[5] < arrow[5], "the notch moves up, into the arrow");
    }

    @Test void aRingLeavesItsMiddleOpen() {
        RecordingCanvas c = new RecordingCanvas();
        Shapes.ring(c, 50, 50, 10, 8, 0xFFFFFFFF);
        float[] b = bounds(c);
        assertEquals(40f, b[1], 0.001f);
        assertEquals(60f, b[3], 0.001f);
        assertTrue(b[0] >= 40 && b[2] <= 60);
        for (String call : c.calls()) {
            String[] a = call.substring(call.indexOf('(') + 1, call.length() - 1).split(", ");
            float x = Float.parseFloat(a[0]), y = Float.parseFloat(a[1]), w = Float.parseFloat(a[2]);
            if (Math.abs(y + 0.25f - 50) < 1) assertFalse(x < 50 && x + w > 50, "the middle row covers the centre");
        }
    }

    @Test void cornersCoverOnlyTheCorners() {
        RecordingCanvas c = new RecordingCanvas();
        Shapes.corners(c, 100, 200, 50, 50, 10, 0xFF000000);
        float[] b = bounds(c);
        assertEquals(List.of(100f, 200f, 150f, 250f), List.of(b[0], b[1], b[2], b[3]));
        for (String call : c.calls()) {
            String[] a = call.substring(call.indexOf('(') + 1, call.length() - 1).split(", ");
            float x = Float.parseFloat(a[0]), w = Float.parseFloat(a[2]);
            assertTrue(w <= 10 && (x == 100 || Math.abs(x + w - 150) < 0.001f), call);
        }
    }

    @Test void agesAreShortAndNeverNegative() {
        long now = 10 * DAY;
        assertEquals("Just now", MapText.age(now, now));
        assertEquals("Just now", MapText.age(now, now - 59_999));
        assertEquals("Just now", MapText.age(now, now + HOUR), "a clock set back since");
        assertEquals("1 min ago", MapText.age(now, now - MINUTE));
        assertEquals("5 min ago", MapText.age(now, now - 5 * MINUTE - 30_000));
        assertEquals("59 min ago", MapText.age(now, now - HOUR + 1));
        assertEquals("1 hr ago", MapText.age(now, now - HOUR));
        assertEquals("23 hr ago", MapText.age(now, now - DAY + 1));
        assertEquals("1 day ago", MapText.age(now, now - DAY));
        assertEquals("3 days ago", MapText.age(now, now - 3 * DAY - HOUR));
    }

    @Test void wordsForNumbers() {
        assertEquals("1 block", MapText.blocks(1));
        assertEquals("0 blocks", MapText.blocks(0));
        assertEquals("12, 64, -3", MapText.coordinates(12, 64, -3));
        assertEquals("At your height", MapText.height(0));
        assertEquals("1 block above you", MapText.height(1));
        assertEquals("7 blocks below you", MapText.height(-7));
        assertEquals("Overworld", MapText.dimension("minecraft:overworld"));
        assertEquals("Nether", MapText.dimension("minecraft:the_nether"));
        assertEquals("The End", MapText.dimension("minecraft:the_end"));
        assertEquals("mod:moon", MapText.dimension("mod:moon"));
        assertEquals("", MapText.dimension(null));
    }

    @Test void ellipsizeCutsToTheWidthAndNeverSplitsAPair() {
        RecordingCanvas c = new RecordingCanvas();
        assertEquals("short", MapText.ellipsize(c, "short", 12, FontWeight.REGULAR, 40));
        assertEquals("abcd…", MapText.ellipsize(c, "abcdefgh", 12, FontWeight.REGULAR, 40));
        assertEquals("…", MapText.ellipsize(c, "abcdefgh", 12, FontWeight.REGULAR, 3));
        String pair = "ab😀cdef";
        assertEquals("ab…", MapText.ellipsize(c, pair, 12, FontWeight.REGULAR, 32));
    }

    @Test void northOnTheDialFollowsTheYaw() {
        assertEquals(0f, CompassDial.northDegrees(180f));
        assertEquals(0f, CompassDial.northDegrees(-180f));
        assertEquals(180f, CompassDial.northDegrees(0f));
        assertEquals(90f, CompassDial.northDegrees(90f), "looking west, north is to the right");
        assertEquals(270f, CompassDial.northDegrees(-90f));
        assertEquals(0f, CompassDial.northDegrees(Float.NaN));
    }

    @Test void theMapHidesMarksOutsideItAndAlwaysClosesItsClip() {
        RecordingCanvas c = new RecordingCanvas();
        List<MapPainter.Mark> marks = List.of(
                new MapPainter.Mark(MapPainter.Kind.WAYPOINT, 10, 10, 0xFF46A758, "Near", true),
                new MapPainter.Mark(MapPainter.Kind.WAYPOINT, 500, 10, 0xFF46A758, "Far", false),
                new MapPainter.Mark(MapPainter.Kind.DEATH, Double.NaN, 10, 0xFFFF0000, "Nowhere", false));
        MapPainter.draw(c, 12, 100, 336, 20, 0xFF000000,
                new MapPainter.Scene(0, 0, 64, true, 0, 0, true, 0, 0, 0f, marks, null, true));
        String all = String.join("\n", c.calls());
        assertTrue(all.contains("text(Near,"), all);
        assertFalse(all.contains("text(Far,") || all.contains("text(Nowhere,"), all);
        assertEquals(1, c.calls().stream().filter(s -> s.startsWith("pushClip(12.0, 100.0, 336.0, 336.0)")).count());
        assertEquals(1, c.calls().stream().filter(s -> s.equals("popClip()")).count());

        c = new RecordingCanvas();
        MapPainter.draw(c, 12, 100, 336, 20, 0xFF000000, new MapPainter.Scene(Double.NaN, 1e300, 128, true, 0, 0,
                true, 0, 0, Float.NaN, marks, "A line", false));
        assertFalse(String.join("\n", c.calls()).contains("image("), "nothing of the world without a centre");
        assertEquals(1, c.calls().stream().filter(s -> s.equals("popClip()")).count());
    }

    @Test void aLabelStaysInsideTheMap() {
        RecordingCanvas c = new RecordingCanvas();
        MapPainter.draw(c, 0, 0, 320, 0, 0, new MapPainter.Scene(0, 0, 64, false, 0, 0, false, 0, 0, 0f,
                List.of(new MapPainter.Mark(MapPainter.Kind.WAYPOINT, 31.5, 31.5, 0xFF46A758, "Corner", false)), null,
                true));
        String label = c.calls().stream().filter(s -> s.startsWith("text(Corner,")).findFirst().orElseThrow();
        String[] a = label.substring(5, label.length() - 1).split(", ");
        float x = Float.parseFloat(a[1]), y = Float.parseFloat(a[2]);
        float half = c.textWidth("Corner", 12, FontWeight.SEMIBOLD) / 2;
        assertTrue(x + half <= 320 - 4 && y + 12 <= 320 - 4, label);
    }
}
