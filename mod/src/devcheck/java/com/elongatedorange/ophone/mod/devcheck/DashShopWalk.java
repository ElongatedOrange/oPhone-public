package com.elongatedorange.ophone.mod.devcheck;

import com.elongatedorange.ophone.core.data.DashStore;
import com.elongatedorange.ophone.core.games.dash.DashApp;
import com.elongatedorange.ophone.core.games.dash.DashShopTakes;
import com.elongatedorange.ophone.core.os.PhoneContext;
import com.elongatedorange.ophone.core.os.PhoneOS;
import com.elongatedorange.ophone.mod.OPhoneClient;
import java.nio.file.Path;
import java.util.List;

final class DashShopWalk {
    private final PhoneOS os;
    private final DashStore store;
    private final List<DashShopTakes.Step> steps;
    private final Path out;
    private int step = -1, wait;

    DashShopWalk(PhoneContext real, DashStore store, List<DashShopTakes.Step> steps, Path out) {
        this.store = store;
        this.steps = steps;
        this.out = out;
        os = new PhoneOS(new DashCheckContext(real, store), List.of(new DashApp()));
        os.tap(180, 400);
        os.openApp(DashApp.ID);
    }

    boolean tick() {
        if (wait > 0) {
            os.tick(true);
            if (--wait == 0) photograph();
            return false;
        }
        if (++step >= steps.size()) return true;
        DashShopTakes.Step s = steps.get(step);
        os.tap(s.x(), s.y());
        wait = s.ticks();
        if (wait == 0) photograph();
        return false;
    }

    private void photograph() {
        String shot = steps.get(step).shot();
        if (shot == null) return;
        OPhoneClient.screenTarget().debugDraw(os, out.resolve(shot));
        OPhoneClient.LOGGER.info("oPhone dev dash check: {} (the shop; store {}, wallet {}, chaser {}, mount {})", shot,
                store.writable() ? "in memory" : "unreadable", store.writable() ? store.diamonds() : "?", store.chaser(),
                store.mount());
    }
}
