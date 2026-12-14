package com.elongatedorange.ophone.protocol;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Optional;
import org.junit.jupiter.api.Test;

class ScoreRulesTest {
    private static final Object[][] TABLE = {
            {Game.DASH, 1_000_000, 650, 1},
            {Game.OREMATCH, 150_000, 1500, 15},
            {Game.FORGE, 2_000_000, 2000, 10},
            {Game.SWEEP, 3880, 800, 8},
            {Game.GLIDE, 50_000, 8, 2},
            {Game.BOUNCE, 500_000, 20, 2},
            {Game.SLICE, 50_000, 15, 3},
            {Game.CROSSING, 100_000, 6, 1},
            {Game.BURROW, 3300, 70, 2},
    };

    @Test
    void theTableCoversEveryGame() {
        assertEquals(Game.values().length, TABLE.length);
        for (int i = 0; i < TABLE.length; i++) {
            assertEquals(Game.values()[i], TABLE[i][0]);
        }
    }

    @Test
    void eachRowsBoundaries() {
        for (Object[] row : TABLE) {
            Game g = (Game) row[0];
            int max = (int) row[1];
            int perSecond = (int) row[2];
            int minSeconds = (int) row[3];
            String name = g.name();
            assertEquals(max, ScoreRules.maxScore(g), name);

            long ceiling = Math.min(max, (long) perSecond * Limits.SCORE_SECONDS_MAX);
            assertTrue(ScoreRules.plausible(g, (int) ceiling, Limits.SCORE_SECONDS_MAX), name);
            assertFalse(ScoreRules.plausible(g, (int) ceiling + 1, Limits.SCORE_SECONDS_MAX), name);
            assertFalse(ScoreRules.plausible(g, max + 1, Limits.SCORE_SECONDS_MAX), name);
            assertFalse(ScoreRules.plausible(g, Integer.MAX_VALUE, Limits.SCORE_SECONDS_MAX), name);

            assertTrue(ScoreRules.plausible(g, 1, minSeconds), name);
            assertFalse(ScoreRules.plausible(g, 0, minSeconds), name);
            assertFalse(ScoreRules.plausible(g, -1, minSeconds), name);

            for (int seconds : new int[] {minSeconds, minSeconds + 1}) {
                int line = Math.min(max, perSecond * seconds);
                assertTrue(ScoreRules.plausible(g, line, seconds), name);
                assertFalse(ScoreRules.plausible(g, line + 1, seconds), name);
            }
            assertEquals(1 >= minSeconds, ScoreRules.plausible(g, Math.min(max, perSecond), 1), name);
            assertFalse(ScoreRules.plausible(g, perSecond + 1, 1), name);

            assertFalse(ScoreRules.plausible(g, 1, minSeconds - 1), name);
            assertFalse(ScoreRules.plausible(g, 1, 0), name);
            assertFalse(ScoreRules.plausible(g, 1, -1), name);
            assertFalse(ScoreRules.plausible(g, 1, Integer.MIN_VALUE), name);

            assertTrue(ScoreRules.plausible(g, 1, Limits.SCORE_SECONDS_MAX), name);
            assertFalse(ScoreRules.plausible(g, 1, Limits.SCORE_SECONDS_MAX + 1), name);
            assertFalse(ScoreRules.plausible(g, 1, Integer.MAX_VALUE), name);
        }
    }

    @Test
    void gameIdsAreLowerCaseNames() {
        assertEquals("dash", Game.DASH.id());
        assertEquals("orematch", Game.OREMATCH.id());
        for (Game g : Game.values()) {
            assertEquals(g.name().toLowerCase(java.util.Locale.ROOT), g.id());
            assertEquals(Optional.of(g), Game.byId(g.id()));
        }
        assertEquals(Optional.empty(), Game.byId("DASH"));
        assertEquals(Optional.empty(), Game.byId("chess"));
        assertEquals(Optional.empty(), Game.byId(""));
        assertEquals(Optional.empty(), Game.byId(null));
    }
}
