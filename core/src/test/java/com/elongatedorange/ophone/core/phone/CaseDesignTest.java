package com.elongatedorange.ophone.core.phone;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;

class CaseDesignTest {
    @Test
    void aColourSavedBeforeDesignsExistedIsAPlainCase() {
        assertEquals(CaseDesign.PLAIN, CaseDesign.of(0xFF1C1C1E));
        assertEquals(CaseDesign.PLAIN, CaseDesign.of(0x001C1C1E));
        assertEquals(0xFF1C1C1E, CaseDesign.colour(0x001C1C1E));
    }

    @Test
    void everyDesignSurvivesBeingPackedWithAColourAndSharedWithOthers() {
        for (CaseDesign design : CaseDesign.values()) {
            int packed = design.on(0xFF0A84FF);
            assertEquals(design, CaseDesign.of(packed), design.name());
            assertEquals(0xFF0A84FF, CaseDesign.colour(packed), design.name());
            assertEquals(design, CaseDesign.of(CaseDesign.shared(packed)), design.name());
            assertEquals(0x0A84FF, CaseDesign.shared(packed) & 0xFFFFFF, design.name());
        }
        assertEquals(0x445566, CaseDesign.shared(0xFF445566));
    }

    @Test
    void aDesignThisVersionDoesNotKnowFallsBackToPlain() {
        assertEquals(CaseDesign.PLAIN, CaseDesign.of(0x7F123456));
        assertEquals(0x123456, CaseDesign.shared(0x7F123456));
    }

    @Test
    void changingTheDesignKeepsTheColourAndPlainIsStoredTheOldWay() {
        int lava = CaseDesign.LAVA.on(0xFFFF453A);
        assertEquals(0xFFFF453A, CaseDesign.PLAIN.on(lava));
        assertEquals(CaseDesign.CARBON, CaseDesign.of(CaseDesign.CARBON.on(lava)));
    }
}
