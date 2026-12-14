package com.elongatedorange.ophone.core.games.dash;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class DashLoadoutTest {
    private static DashLoadout allAt(int level) {
        Map<PowerUp, Integer> levels = new EnumMap<>(PowerUp.class);
        for (PowerUp p : PowerUp.values()) levels.put(p, level);
        return new DashLoadout(levels, 0, 0, Mount.PIG, Chaser.ZOMBIE);
    }

    @Test
    void durationsFollowTheLevels() {
        for (int level = 1; level <= 5; level++) {
            DashLoadout l = allAt(level);
            assertEquals(200 + 50 * (level - 1), l.duration(PowerUp.ELYTRA), "elytra at level " + level);
            for (PowerUp p : new PowerUp[] {PowerUp.LEAPING, PowerUp.ALLAY, PowerUp.FORTUNE}) {
                assertEquals(240 + 60 * (level - 1), l.duration(p), p + " at level " + level);
            }
        }
        assertEquals(200, DashLoadout.STARTER.duration(PowerUp.ELYTRA));
        assertEquals(240, DashLoadout.STARTER.duration(PowerUp.FORTUNE));
        assertEquals(400, DashLoadout.FULL.duration(PowerUp.ELYTRA));
        assertEquals(480, DashLoadout.FULL.duration(PowerUp.ALLAY));
    }

    @Test
    void levelsAreClamped() {
        Map<PowerUp, Integer> levels = new EnumMap<>(PowerUp.class);
        levels.put(PowerUp.ELYTRA, 0);
        levels.put(PowerUp.LEAPING, 9);
        levels.put(PowerUp.ALLAY, -3);
        DashLoadout l = new DashLoadout(levels, -2, -1, Mount.HORSE, Chaser.WITHER);
        assertEquals(Map.of(PowerUp.ELYTRA, 1, PowerUp.LEAPING, 5, PowerUp.ALLAY, 1, PowerUp.FORTUNE, 1), l.levels());
        assertEquals(0, l.saddles());
        assertEquals(0, l.totems());
        assertEquals(Mount.HORSE, l.mount());
        assertEquals(Chaser.WITHER, l.chaser());
        assertEquals(l.duration(PowerUp.LEAPING), allAt(5).duration(PowerUp.LEAPING));

        levels.put(PowerUp.ALLAY, 4);
        assertEquals(1, l.levels().get(PowerUp.ALLAY), "a copy: later changes to the map do not reach the loadout");
        assertThrows(UnsupportedOperationException.class, () -> l.levels().put(PowerUp.ALLAY, 3));
    }

    @Test
    void levelsKeepThePowerUpsOrder() {
        Map<PowerUp, Integer> levels = Map.of(PowerUp.FORTUNE, 2, PowerUp.ELYTRA, 3, PowerUp.ALLAY, 4, PowerUp.LEAPING, 5);
        DashLoadout l = new DashLoadout(levels, 0, 0, Mount.PIG, Chaser.ZOMBIE);
        assertEquals(List.of(PowerUp.values()), List.copyOf(l.levels().keySet()));
        assertEquals(List.of(3, 5, 4, 2), List.copyOf(l.levels().values()));
        assertThrows(UnsupportedOperationException.class, () -> l.levels().remove(PowerUp.ELYTRA));
    }

    @Test
    void theStarterAndFullLoadouts() {
        assertEquals(allAt(1), DashLoadout.STARTER);
        DashLoadout full = DashLoadout.FULL;
        for (PowerUp p : PowerUp.values()) assertEquals(5, full.levels().get(p));
        assertEquals(3, full.saddles());
        assertEquals(3, full.totems());
        assertEquals(Mount.PIG, full.mount());
        assertEquals(Chaser.ZOMBIE, full.chaser());
        assertEquals(Mount.PIG, DashLoadout.STARTER.mount());
        assertEquals(Chaser.ZOMBIE, DashLoadout.STARTER.chaser());
    }
}
