package com.elongatedorange.ophone.core.games.dash;

import static com.elongatedorange.ophone.core.games.dash.DashGame.HORSE_PEAK;
import static com.elongatedorange.ophone.core.games.dash.DashGame.JUMP_PEAK;
import static com.elongatedorange.ophone.core.games.dash.DashGame.MOUNT_TICKS;
import static com.elongatedorange.ophone.core.games.dash.DashGame.OFFER_TICKS;

import com.elongatedorange.ophone.core.games.dash.DashGame.End;

final class DashRide {
    private final Mount mount;
    private int saddles;
    private int totems;
    private int price = 1;
    private int rideTicks;
    private boolean forgiven;
    private int offerTicks;
    private End offered = End.NONE;

    DashRide(DashLoadout loadout) {
        this.mount = loadout.mount();
        this.saddles = loadout.saddles();
        this.totems = loadout.totems();
    }

    int saddlesLeft() { return saddles; }

    int totemsLeft() { return totems; }

    int totemPrice() { return price; }

    boolean riding() { return rideTicks > 0; }

    int rideTicks() { return rideTicks; }

    boolean offering() { return offerTicks > 0; }

    int offerTicks() { return offerTicks; }

    End offerCause() { return offering() ? offered : End.NONE; }

    boolean saddleUp() {
        if (saddles == 0 || riding()) return false;
        saddles--;
        rideTicks = MOUNT_TICKS;
        forgiven = false;
        return true;
    }

    void tick(boolean flying) {
        if (riding() && !flying) rideTicks--;
    }

    void throwOff() { rideTicks = 0; }

    float jumpPeak() { return riding() && mount == Mount.HORSE ? HORSE_PEAK : JUMP_PEAK; }

    boolean walksLava(Biome biome) { return riding() && mount == Mount.STRIDER && biome == Biome.NETHER; }

    boolean forgives() {
        if (!riding() || mount != Mount.CAMEL || forgiven) return false;
        forgiven = true;
        return true;
    }

    boolean offer(End end) {
        if (totems < price) return false;
        offerTicks = OFFER_TICKS;
        offered = end;
        return true;
    }

    End countDownOffer() {
        return --offerTicks == 0 ? offered : End.NONE;
    }

    void revive() {
        totems -= price;
        price *= 2;
        offerTicks = 0;
        offered = End.NONE;
    }
}
