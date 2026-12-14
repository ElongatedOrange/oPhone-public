package com.elongatedorange.ophone.core.games.dash;

import com.elongatedorange.ophone.core.data.DashStore;
import com.elongatedorange.ophone.core.games.GameShell;
import com.elongatedorange.ophone.core.games.dash.DashShopScreen.Tab;
import java.util.ArrayList;
import java.util.List;

public final class DashShopTakes {
    public static final int WALLET = 2_750;
    static final int TURN = 30;
    static final int SETTLE = 3;

    public record Step(float x, float y, int ticks, String shot) { }

    private DashShopTakes() {}

    public static DashStore seededStore() {
        DashStore s = DashStore.inMemory();
        s.credit(WALLET);
        s.unlock(Chaser.SKELETON);
        s.unlock(Mount.HORSE);
        s.setLevel(PowerUp.ELYTRA, 3);
        s.setLevel(PowerUp.LEAPING, DashStore.MAX_LEVEL);
        s.setLevel(PowerUp.ALLAY, 2);
        s.addSaddles(4);
        s.addTotems(DashStore.MAX_HELD);
        return s;
    }

    public static List<Step> steps() {
        List<Step> out = new ArrayList<>();
        out.add(new Step(GameShell.EXTRA_X, GameShell.EXTRA_Y, TURN, "dash-shop-chaser-zombie.png"));
        for (int i = 1; i < Chaser.values().length; i++) {
            Chaser c = DashShopScreen.CHASERS.get(i);
            out.add(new Step(DashShopScreen.NEXT_X, DashShopScreen.NAV_Y, TURN, "dash-shop-chaser-" + DashTakes.lower(c) + ".png"));
            if (c == Chaser.ENDERMAN) out.add(action("dash-shop-chaser-confirm.png"));
        }
        out.add(tab(Tab.MOUNTS, TURN, "dash-shop-mount-pig.png"));
        for (int i = 1; i < Mount.values().length; i++) {
            Mount m = DashShopScreen.MOUNTS.get(i);
            out.add(new Step(DashShopScreen.NEXT_X, DashShopScreen.NAV_Y, TURN, "dash-shop-mount-" + DashTakes.lower(m) + ".png"));
        }
        out.add(tab(Tab.UPGRADES, SETTLE, "dash-shop-upgrades.png"));
        int elytra = PowerUp.ELYTRA.ordinal();
        out.add(new Step(DashShopScreen.ROW_BUTTON_X, DashShopScreen.rowButtonY(elytra), SETTLE, "dash-shop-upgrade-confirm.png"));
        out.add(new Step(DashShopScreen.ROW_BUTTON_X, DashShopScreen.rowButtonY(elytra), SETTLE, "dash-shop-upgraded.png"));
        out.add(tab(Tab.ITEMS, SETTLE, "dash-shop-items.png"));
        out.add(new Step(DashShopScreen.ROW_BUTTON_X, DashShopScreen.rowButtonY(0), SETTLE, "dash-shop-items-confirm.png"));
        out.add(new Step(DashShopScreen.BACK_X, DashShopScreen.BACK_Y, SETTLE, "dash-shop-back.png"));
        return out;
    }

    public static List<Step> unreadableSteps() {
        return List.of(new Step(GameShell.EXTRA_X, GameShell.EXTRA_Y, SETTLE, "dash-shop-unreadable-chasers.png"),
                tab(Tab.UPGRADES, SETTLE, "dash-shop-unreadable-upgrades.png"),
                tab(Tab.ITEMS, SETTLE, "dash-shop-unreadable-items.png"));
    }

    private static Step tab(Tab tab, int ticks, String shot) {
        return new Step(DashShopScreen.tabX(tab), DashShopScreen.TAB_Y, ticks, shot);
    }

    private static Step action(String shot) {
        return new Step(DashShopScreen.ACTION_X, DashShopScreen.ACTION_Y, SETTLE, shot);
    }
}
