package com.elongatedorange.ophone.core.games.dash;

import com.elongatedorange.ophone.core.data.DashStore;
import java.util.EnumMap;
import java.util.Map;
import java.util.Objects;

public final class DashShop {
    public enum Result { BOUGHT, TOO_FEW, OWNED, AT_MAX, LOCKED }

    public static final int MAX_HELD = DashStore.MAX_HELD;
    private static final int SADDLE = 100, TOTEM = 300;
    private static final int[] LEVELS = {150, 400, 1_000, 2_500};

    private final DashStore store;

    public DashShop(DashStore store) {
        this.store = Objects.requireNonNull(store, "store");
    }

    public int price(Chaser c) {
        return switch (c) {
            case ZOMBIE -> 0;
            case SKELETON -> 500;
            case CREEPER -> 1_000;
            case ENDERMAN -> 2_500;
            case WITHER -> 5_000;
            case WARDEN -> 10_000;
        };
    }

    public int price(Mount m) {
        return switch (m) {
            case PIG -> 0;
            case HORSE -> 1_500;
            case CAMEL, STRIDER -> 3_000;
        };
    }

    public int levelPrice(int level) {
        if (level < 2 || level > DashStore.MAX_LEVEL) throw new IllegalArgumentException("no price for level " + level);
        return LEVELS[level - 2];
    }

    public int price(PowerUp p) {
        int level = store.level(p);
        return level >= DashStore.MAX_LEVEL ? 0 : levelPrice(level + 1);
    }

    public int priceOfSaddle() { return SADDLE; }

    public int priceOfTotem() { return TOTEM; }

    public Result buy(Chaser c) {
        Objects.requireNonNull(c, "chaser");
        if (!store.writable()) return Result.LOCKED;
        if (store.owns(c)) return Result.OWNED;
        Result paid = pay(price(c));
        if (paid == Result.BOUGHT) {
            store.unlock(c);
            store.select(c);
        }
        return paid;
    }

    public Result buy(Mount m) {
        Objects.requireNonNull(m, "mount");
        if (!store.writable()) return Result.LOCKED;
        if (store.owns(m)) return Result.OWNED;
        Result paid = pay(price(m));
        if (paid == Result.BOUGHT) {
            store.unlock(m);
            store.select(m);
        }
        return paid;
    }

    public Result upgrade(PowerUp p) {
        Objects.requireNonNull(p, "power-up");
        if (!store.writable()) return Result.LOCKED;
        int level = store.level(p);
        if (level >= DashStore.MAX_LEVEL) return Result.AT_MAX;
        Result paid = pay(levelPrice(level + 1));
        if (paid == Result.BOUGHT) store.setLevel(p, level + 1);
        return paid;
    }

    public Result buySaddle() {
        if (!store.writable()) return Result.LOCKED;
        if (store.saddles() >= MAX_HELD) return Result.AT_MAX;
        Result paid = pay(SADDLE);
        if (paid == Result.BOUGHT) store.addSaddles(1);
        return paid;
    }

    public Result buyTotem() {
        if (!store.writable()) return Result.LOCKED;
        if (store.totems() >= MAX_HELD) return Result.AT_MAX;
        Result paid = pay(TOTEM);
        if (paid == Result.BOUGHT) store.addTotems(1);
        return paid;
    }

    private Result pay(int price) {
        return store.diamonds() >= price && store.spend(price) ? Result.BOUGHT : Result.TOO_FEW;
    }

    public DashLoadout loadout() {
        Map<PowerUp, Integer> levels = new EnumMap<>(PowerUp.class);
        for (PowerUp p : PowerUp.values()) levels.put(p, store.level(p));
        return new DashLoadout(levels, store.saddles(), store.totems(), store.mount(), store.chaser());
    }

    public void settle(DashGame game) {
        if (game.diamonds() > 0) store.credit(game.diamonds());
        if (game.saddlesUsed() > 0) store.addSaddles(-game.saddlesUsed());
        if (game.totemsUsed() > 0) store.addTotems(-game.totemsUsed());
    }
}
