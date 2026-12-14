package com.elongatedorange.ophone.core.apps.call;

import static org.junit.jupiter.api.Assertions.assertEquals;

import com.elongatedorange.ophone.protocol.Limits;
import org.junit.jupiter.api.Test;

class GroupGridTest {
    @Test void moreTilesGetMoreColumns() {
        assertEquals(2, GroupGrid.columns(1));
        assertEquals(2, GroupGrid.columns(4));
        assertEquals(3, GroupGrid.columns(5));
        assertEquals(3, GroupGrid.columns(9));
        assertEquals(4, GroupGrid.columns(10));
        assertEquals(4, GroupGrid.columns(Limits.CALL_MAX_MEMBERS));
    }

    @Test void aFullCallFitsInFourRows() {
        int n = Limits.CALL_MAX_MEMBERS;
        int cols = GroupGrid.columns(n);
        assertEquals(4, (n + cols - 1) / cols);
    }
}
