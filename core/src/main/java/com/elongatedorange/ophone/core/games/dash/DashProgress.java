package com.elongatedorange.ophone.core.games.dash;

import com.elongatedorange.ophone.core.data.DashStore;
import com.elongatedorange.ophone.core.games.GameScreen;
import com.elongatedorange.ophone.core.os.PhoneContext;
import java.util.Objects;
import java.util.function.Supplier;

final class DashProgress {
    private final Supplier<DashLoadout> fixed;
    private Supplier<PhoneContext> context = () -> null;
    private PhoneContext shopContext;
    private DashStore store;
    private DashShop shop;

    private DashProgress(Supplier<DashLoadout> fixed) {
        this.fixed = fixed;
    }

    static DashProgress fromStore() {
        return new DashProgress(null);
    }

    static DashProgress fixed(Supplier<DashLoadout> loadout) {
        return new DashProgress(Objects.requireNonNull(loadout, "loadout"));
    }

    void bind(Supplier<PhoneContext> context) {
        this.context = Objects.requireNonNull(context, "context");
    }

    DashShop shop() {
        if (fixed != null) return null;
        PhoneContext ctx = context.get();
        if (ctx == null) return null;
        if (ctx != shopContext) {
            store = ctx.dashStore();
            shop = new DashShop(store);
            shopContext = ctx;
        }
        return shop;
    }

    String menuExtra() {
        return fixed == null ? "Shop" : null;
    }

    GameScreen openShop(Runnable leave) {
        DashShop s = shop();
        return s == null ? null : new DashShopScreen(store, s, leave);
    }

    DashLoadout loadout() {
        if (fixed != null) return fixed.get();
        DashShop s = shop();
        return s == null ? DashLoadout.STARTER : s.loadout();
    }

    void settle(DashGame game) {
        DashShop s = shop();
        if (s != null) s.settle(game);
    }
}
