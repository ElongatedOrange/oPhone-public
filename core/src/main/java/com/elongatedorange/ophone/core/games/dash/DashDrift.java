package com.elongatedorange.ophone.core.games.dash;

final class DashDrift {
    static final float DRIFT_EASE = 0.5f;

    private float drift;
    private int driftTicks;
    private float driftT;
    private float drawnAt;
    private int drawnTick = -1;
    private float drawnT;
    private int shellTicks;

    void reset() {
        drift = driftT = 0f;
        driftTicks = 0;
        drawnTick = -1;
        shellTicks = 0;
    }

    void tick() { shellTicks++; }

    void drawn(float at, float t) {
        drawnAt = at;
        drawnTick = shellTicks;
        drawnT = t;
    }

    float drawnT() {
        return drawnTick == shellTicks ? drawnT : 0f;
    }

    float at(DashGame game, int animTicks, float t) {
        if (drift == 0f) return 0f;
        float since = Math.max(0f, animTicks - driftTicks + t - driftT);
        return Math.copySign(Math.max(0f, Math.abs(drift) - DRIFT_EASE * game.speed() * since), drift);
    }

    void resync(DashGame game, boolean wasMoving, boolean moving, int animTicks) {
        if (moving == wasMoving || drawnTick < 0) return;
        float t = moving && drawnTick == shellTicks ? drawnT : 0f;
        drift = drawnAt - game.distance() - game.speed() * t;
        driftTicks = animTicks;
        driftT = t;
    }
}
