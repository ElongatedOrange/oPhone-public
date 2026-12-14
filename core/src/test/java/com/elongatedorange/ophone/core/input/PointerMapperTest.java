package com.elongatedorange.ophone.core.input;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;

class PointerMapperTest {
    @Test void startsCentred() {
        var p = new PointerMapper(0.6f);
        assertEquals(180f, p.x());
        assertEquals(390f, p.y());
    }
    @Test void clampsAtAllFourEdges() {
        var p = new PointerMapper(0.6f);
        p.move(10000, 0); assertEquals(360f, p.x());
        p.move(-10000, 0); assertEquals(0f, p.x());
        p.move(0, 10000); assertEquals(780f, p.y());
        p.move(0, -10000); assertEquals(0f, p.y());
    }
    @Test void sensitivityScalesDelta() {
        var p = new PointerMapper(0.6f);
        p.move(10, 0);
        assertEquals(186f, p.x(), 1e-4f);
        assertEquals(390f, p.y());
    }
    @Test void centerResetsPointer() {
        var p = new PointerMapper(0.6f);
        p.move(100, 100); p.center();
        assertEquals(180f, p.x());
        assertEquals(390f, p.y());
    }
}
