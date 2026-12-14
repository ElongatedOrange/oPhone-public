package com.elongatedorange.ophone.core.games.dash;

import java.util.Collections;
import java.util.EnumMap;
import java.util.Map;
import java.util.Objects;

public record DashLoadout(Map<PowerUp, Integer> levels, int saddles, int totems, Mount mount, Chaser chaser) {
    public static final int MAX_LEVEL = 5;
    static final int ELYTRA_TICKS = 200, ELYTRA_TICKS_A_LEVEL = 50, POWER_TICKS = 240, POWER_TICKS_A_LEVEL = 60;

    public static final DashLoadout STARTER = allAt(1, 0, 0);
    public static final DashLoadout FULL = allAt(MAX_LEVEL, 3, 3);

    public DashLoadout {
        Map<PowerUp, Integer> clamped = new EnumMap<>(PowerUp.class);
        for (PowerUp p : PowerUp.values()) {
            Integer level = levels == null ? null : levels.get(p);
            clamped.put(p, level == null ? 1 : Math.clamp(level, 1, MAX_LEVEL));
        }
        levels = Collections.unmodifiableMap(clamped);
        saddles = Math.max(0, saddles);
        totems = Math.max(0, totems);
        Objects.requireNonNull(mount, "mount");
        Objects.requireNonNull(chaser, "chaser");
    }

    private static DashLoadout allAt(int level, int saddles, int totems) {
        Map<PowerUp, Integer> levels = new EnumMap<>(PowerUp.class);
        for (PowerUp p : PowerUp.values()) levels.put(p, level);
        return new DashLoadout(levels, saddles, totems, Mount.PIG, Chaser.ZOMBIE);
    }

    public int level(PowerUp p) { return levels.get(p); }

    public int duration(PowerUp p) {
        int above = level(p) - 1;
        return p == PowerUp.ELYTRA ? ELYTRA_TICKS + ELYTRA_TICKS_A_LEVEL * above : POWER_TICKS + POWER_TICKS_A_LEVEL * above;
    }
}
