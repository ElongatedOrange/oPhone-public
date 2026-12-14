package com.elongatedorange.ophone.core.maps;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import org.junit.jupiter.api.Test;

class SurfaceGridTest {
    private static final int GREEN = 0xFF7FB238;
    private static final int BLUE = 0xFF4040FF;

    private static int[] all(int value) {
        int[] a = new int[256];
        Arrays.fill(a, value);
        return a;
    }

    private static int pixelAt(SurfaceGrid g, int blockX, int blockZ) {
        return g.pixels()[(blockX - g.originX()) + (blockZ - g.originZ()) * SurfaceGrid.SIZE];
    }

    private static int slotOf(SurfaceGrid g, int chunkX, int chunkZ) {
        for (int s = 0; s < SurfaceGrid.SLOTS; s++) {
            if (g.chunkX(s) == chunkX && g.chunkZ(s) == chunkZ) return s;
        }
        throw new AssertionError("chunk " + chunkX + "," + chunkZ + " is not in the grid");
    }

    @Test void nothingIsWantedUntilTheMapIsDrawn() {
        SurfaceGrid g = new SurfaceGrid();
        assertFalse(g.active(0));
        assertFalse(g.active(1000));
    }

    @Test void drawingKeepsItActiveForTwentyTicks() {
        SurfaceGrid g = new SurfaceGrid();
        g.wanted(100);
        assertTrue(g.active(100));
        assertTrue(g.active(120));
        assertFalse(g.active(121));
        g.wanted(121);
        assertTrue(g.active(130));
    }

    @Test void thePictureIsTenChunksAroundTheNearestChunkCorner() {
        SurfaceGrid g = new SurfaceGrid();
        g.recentre(3.5, 3.5);
        assertEquals(-80, g.originX());
        assertEquals(-80, g.originZ());
        g.recentre(8.0, -8.5);
        assertEquals(-64, g.originX());
        assertEquals(-96, g.originZ());
        g.recentre(-1000.2, 5000.9);
        assertEquals(-1008 - 80, g.originX());
        assertEquals(5008 - 80, g.originZ());
    }

    @Test void theLargestMapAlwaysFitsWithRoomToSpare() {
        SurfaceGrid g = new SurfaceGrid();
        for (double x = -40; x < 40; x += 0.37) {
            g.recentre(x, -x);
            assertTrue(x - 64 - g.originX() >= 8 - 1e-9, "west at " + x);
            assertTrue(g.originX() + SurfaceGrid.SIZE - (x + 64) >= 8 - 1e-9, "east at " + x);
            assertTrue(-x - 64 - g.originZ() >= 8 - 1e-9, "north at " + x);
            assertTrue(g.originZ() + SurfaceGrid.SIZE - (-x + 64) >= 8 - 1e-9, "south at " + x);
        }
    }

    @Test void aPositionThatIsNotANumberMovesNothing() {
        SurfaceGrid g = new SurfaceGrid();
        g.recentre(100, 100);
        int ox = g.originX();
        g.recentre(Double.NaN, Double.POSITIVE_INFINITY);
        assertEquals(ox, g.originX());
    }

    @Test void slotsNameTheChunksNorthRowFirst() {
        SurfaceGrid g = new SurfaceGrid();
        g.recentre(0, 0);
        assertEquals(-5, g.chunkX(0));
        assertEquals(-5, g.chunkZ(0));
        assertEquals(4, g.chunkX(9));
        assertEquals(-5, g.chunkZ(9));
        assertEquals(-5, g.chunkX(10));
        assertEquals(-4, g.chunkZ(10));
        assertEquals(4, g.chunkX(99));
        assertEquals(4, g.chunkZ(99));
    }

    @Test void theChunkThePlayerStandsInComesFirstThenItsNeighbours() {
        SurfaceGrid g = new SurfaceGrid();
        g.recentre(5, 5);
        int first = g.nextDue(0, 5, 5);
        assertEquals(0, g.chunkX(first));
        assertEquals(0, g.chunkZ(first));
        g.put(first, all(GREEN), all(64), 0);
        int second = g.nextDue(1, 5, 5);
        assertEquals(0, g.chunkX(second));
        assertEquals(-1, g.chunkZ(second));
    }

    @Test void everyChunkIsSampledOnceNearestFirstBeforeAnyIsSampledAgain() {
        SurfaceGrid g = new SurfaceGrid();
        g.recentre(0.5, 0.5);
        List<Integer> order = new ArrayList<>();
        double last = -1;
        for (int tick = 0; tick < SurfaceGrid.SLOTS; tick++) {
            int slot = g.nextDue(tick, 0.5, 0.5);
            assertTrue(slot >= 0);
            assertFalse(order.contains(slot), "slot " + slot + " twice");
            double d = Math.hypot(g.chunkX(slot) * 16 + 8 - 0.5, g.chunkZ(slot) * 16 + 8 - 0.5);
            assertTrue(d >= last - 1e-9, "not nearest first at tick " + tick);
            last = d;
            order.add(slot);
            g.put(slot, all(GREEN), all(64), tick);
        }
        assertEquals(SurfaceGrid.SLOTS, order.size());
    }

    @Test void aSampledChunkIsNotDueAgainForAHundredTicks() {
        SurfaceGrid g = new SurfaceGrid();
        g.recentre(0, 0);
        for (int s = 0; s < SurfaceGrid.SLOTS; s++) g.put(s, all(GREEN), all(64), 50);
        assertEquals(-1, g.nextDue(51, 0, 0));
        assertEquals(-1, g.nextDue(149, 0, 0));
        assertTrue(g.nextDue(150, 0, 0) >= 0);
    }

    @Test void aChunkTheClientDoesNotHoldIsAskedAboutAgainSooner() {
        SurfaceGrid g = new SurfaceGrid();
        g.recentre(0, 0);
        for (int s = 1; s < SurfaceGrid.SLOTS; s++) g.put(s, all(GREEN), all(64), 0);
        g.absent(0, 0);
        assertEquals(-1, g.nextDue(19, 0, 0));
        assertEquals(0, g.nextDue(20, 0, 0));
    }

    @Test void beforeAnythingIsSampledThePictureIsTheFlatTone() {
        SurfaceGrid g = new SurfaceGrid();
        g.recentre(0, 0);
        assertEquals(SurfaceGrid.SIZE * SurfaceGrid.SIZE, g.pixels().length);
        for (int p : g.pixels()) assertEquals(SurfaceGrid.FLAT, p);
    }

    @Test void aChunkIsDrawnWhereItIsNorthUp() {
        SurfaceGrid g = new SurfaceGrid();
        g.recentre(0, 0);
        int[] colours = all(GREEN);
        colours[3 + 5 * 16] = BLUE;
        g.put(slotOf(g, 2, -3), colours, all(70), 0);
        assertEquals(SurfaceGrid.shade(GREEN, 0), pixelAt(g, 32, -48));
        assertEquals(SurfaceGrid.shade(BLUE, 0), pixelAt(g, 35, -43));
        assertEquals(SurfaceGrid.shade(GREEN, 0), pixelAt(g, 47, -33));
        assertEquals(SurfaceGrid.FLAT, pixelAt(g, 48, -33));
        assertEquals(SurfaceGrid.FLAT, pixelAt(g, 32, -49));
    }

    @Test void aColumnIsLighterGoingUpToTheNorthSideAndDarkerGoingDown() {
        int[] heights = all(64);
        for (int x = 0; x < 16; x++) heights[x + 8 * 16] = 66;
        SurfaceGrid g = new SurfaceGrid();
        g.recentre(0, 0);
        g.put(slotOf(g, 0, 0), all(GREEN), heights, 0);
        int level = pixelAt(g, 4, 4);
        int up = pixelAt(g, 4, 8);
        int down = pixelAt(g, 4, 9);
        assertEquals(SurfaceGrid.shade(GREEN, 0), level);
        assertEquals(SurfaceGrid.shade(GREEN, 2), up);
        assertEquals(SurfaceGrid.shade(GREEN, -2), down);
        assertTrue(brightness(up) > brightness(level));
        assertTrue(brightness(down) < brightness(level));
    }

    @Test void shadingKeepsTheHueAndIsOpaque() {
        for (int step = -5; step <= 5; step++) {
            int c = SurfaceGrid.shade(0xFF4040FF, step);
            assertEquals(0xFF, c >>> 24);
            assertEquals((c >> 16) & 0xFF, (c >> 8) & 0xFF);
            assertTrue((c & 0xFF) > ((c >> 16) & 0xFF));
        }
        assertEquals(SurfaceGrid.shade(GREEN, 2), SurfaceGrid.shade(GREEN, 40));
        assertEquals(SurfaceGrid.shade(GREEN, -2), SurfaceGrid.shade(GREEN, -40));
        assertTrue(brightness(SurfaceGrid.shade(GREEN, 1)) < brightness(SurfaceGrid.shade(GREEN, 2)));
    }

    @Test void theNorthRowIsShadedAgainstTheChunkToTheNorthWheneverThatArrives() {
        SurfaceGrid g = new SurfaceGrid();
        g.recentre(0, 0);
        g.put(slotOf(g, 0, 0), all(GREEN), all(64), 0);
        assertEquals(SurfaceGrid.shade(GREEN, 0), pixelAt(g, 5, 0));
        g.put(slotOf(g, 0, -1), all(GREEN), all(70), 1);
        assertEquals(SurfaceGrid.shade(GREEN, -6), pixelAt(g, 5, 0));
        assertEquals(SurfaceGrid.shade(GREEN, 0), pixelAt(g, 5, 1));
    }

    @Test void aColumnWithNothingInItIsTheFlatToneAndShadesNothing() {
        int[] colours = all(GREEN);
        int[] heights = all(64);
        colours[2 + 3 * 16] = 0;
        heights[2 + 3 * 16] = -64;
        SurfaceGrid g = new SurfaceGrid();
        g.recentre(0, 0);
        g.put(slotOf(g, 0, 0), colours, heights, 0);
        assertEquals(SurfaceGrid.FLAT, pixelAt(g, 2, 3));
        assertEquals(SurfaceGrid.shade(GREEN, 0), pixelAt(g, 2, 4));
    }

    @Test void aChunkThatWentAwayIsTheFlatToneAgain() {
        SurfaceGrid g = new SurfaceGrid();
        g.recentre(0, 0);
        int slot = slotOf(g, 0, 0);
        g.put(slot, all(GREEN), all(64), 0);
        g.put(slotOf(g, 0, 1), all(GREEN), all(70), 0);
        assertEquals(SurfaceGrid.shade(GREEN, 6), pixelAt(g, 0, 16));
        g.absent(slot, 100);
        assertEquals(SurfaceGrid.FLAT, pixelAt(g, 0, 0));
        assertEquals(SurfaceGrid.FLAT, pixelAt(g, 15, 15));
        assertEquals(SurfaceGrid.shade(GREEN, 0), pixelAt(g, 0, 16));
    }

    @Test void arraysOfTheWrongSizeAndSlotsOutOfRangeAreIgnored() {
        SurfaceGrid g = new SurfaceGrid();
        g.recentre(0, 0);
        g.put(-1, all(GREEN), all(64), 0);
        g.put(SurfaceGrid.SLOTS, all(GREEN), all(64), 0);
        g.put(0, new int[3], all(64), 0);
        g.put(0, all(GREEN), null, 0);
        g.absent(-1, 0);
        g.absent(SurfaceGrid.SLOTS, 0);
        for (int p : g.pixels()) assertEquals(SurfaceGrid.FLAT, p);
        assertEquals(0, g.chunkX(-1));
    }

    @Test void walkingIntoTheNextChunkKeepsWhatIsStillInRangeInItsPlace() {
        SurfaceGrid g = new SurfaceGrid();
        g.recentre(0, 0);
        g.put(slotOf(g, 0, 0), all(GREEN), all(64), 0);
        g.put(slotOf(g, -5, -5), all(BLUE), all(64), 0);
        g.recentre(9, 0);
        assertEquals(-64, g.originX());
        assertEquals(SurfaceGrid.shade(GREEN, 0), pixelAt(g, 3, 3));
        for (int z = g.originZ(); z < g.originZ() + SurfaceGrid.SIZE; z++) {
            assertEquals(SurfaceGrid.FLAT, pixelAt(g, g.originX() + SurfaceGrid.SIZE - 1, z));
        }
        int blue = 0;
        for (int p : g.pixels()) if (p == SurfaceGrid.shade(BLUE, 0)) blue++;
        assertEquals(0, blue);
    }

    @Test void aChunkKeepsItsTurnWhenThePictureMovesAndNewOnesAreDueAtOnce() {
        SurfaceGrid g = new SurfaceGrid();
        g.recentre(0, 0);
        for (int s = 0; s < SurfaceGrid.SLOTS; s++) g.put(s, all(GREEN), all(64), 0);
        g.recentre(0, 9);
        int due = 0;
        for (int tick = 1; tick < 50; tick++) {
            int slot = g.nextDue(tick, 0, 9);
            if (slot < 0) break;
            assertEquals(5, g.chunkZ(slot));
            g.put(slot, all(GREEN), all(64), tick);
            due++;
        }
        assertEquals(10, due);
    }

    @Test void aJumpFurtherThanThePictureStartsAfresh() {
        SurfaceGrid g = new SurfaceGrid();
        g.recentre(0, 0);
        for (int s = 0; s < SurfaceGrid.SLOTS; s++) g.put(s, all(GREEN), all(64), 0);
        g.recentre(5000, 0);
        for (int p : g.pixels()) assertEquals(SurfaceGrid.FLAT, p);
        assertTrue(g.nextDue(1, 5000, 0) >= 0);
    }

    @Test void clearingForgetsThePictureAndEveryTurn() {
        SurfaceGrid g = new SurfaceGrid();
        g.recentre(0, 0);
        for (int s = 0; s < SurfaceGrid.SLOTS; s++) g.put(s, all(GREEN), all(64), 0);
        assertTrue(g.takeUpload(0));
        g.clear();
        for (int p : g.pixels()) assertEquals(SurfaceGrid.FLAT, p);
        assertTrue(g.nextDue(1, 0, 0) >= 0);
        assertTrue(g.takeUpload(1), "the cleared picture must replace the old one at once");
    }

    @Test void anUploadOnlyWhenThePictureChangedAndAtMostEveryTenTicks() {
        SurfaceGrid g = new SurfaceGrid();
        g.recentre(0, 0);
        assertTrue(g.takeUpload(0), "the first picture, flat as it is");
        assertFalse(g.takeUpload(50), "nothing changed");
        g.put(0, all(GREEN), all(64), 51);
        assertTrue(g.takeUpload(51));
        g.put(1, all(GREEN), all(64), 52);
        assertFalse(g.takeUpload(52));
        assertFalse(g.takeUpload(60));
        assertTrue(g.takeUpload(61));
        assertFalse(g.takeUpload(100));
    }

    @Test void samplingTheSameTerrainAgainIsNotAChange() {
        SurfaceGrid g = new SurfaceGrid();
        g.recentre(0, 0);
        g.put(0, all(GREEN), all(64), 0);
        assertTrue(g.takeUpload(0));
        g.put(0, all(GREEN), all(64), 100);
        assertFalse(g.takeUpload(100));
        g.put(0, all(BLUE), all(64), 200);
        assertTrue(g.takeUpload(200));
        g.absent(5, 300);
        assertFalse(g.takeUpload(300));
    }

    @Test void movingThePictureIsAChange() {
        SurfaceGrid g = new SurfaceGrid();
        g.recentre(0, 0);
        g.put(slotOf(g, 0, 0), all(GREEN), all(64), 0);
        assertTrue(g.takeUpload(0));
        g.recentre(1, 1);
        assertFalse(g.takeUpload(20));
        g.recentre(9, 0);
        assertTrue(g.takeUpload(40));
        assertNotEquals(-80, g.originX());
    }

    private static int brightness(int argb) {
        return ((argb >> 16) & 0xFF) + ((argb >> 8) & 0xFF) + (argb & 0xFF);
    }
}
