package com.elongatedorange.ophone.core.games.dash;

final class DashChaserClimb {
    static final float DROP_RETURN = 0.15f;
    private static final int DROP_SAMPLES = 6;

    interface Drawn {
        float at(float k);
    }

    private float y, prevY, fall, drop, prevDrop;

    void reset(DashGame game, float lane, float gap) {
        drop = prevDrop = 0f;
        y = prevY = DashScene.supportUnder(game.visible(), 0f, lane, at(game, gap));
        fall = 0f;
    }

    void tick(DashGame game, float lane, float gap, float gapStep, float climb, Drawn runnerY, Drawn eyeY,
              Drawn eyeBack) {
        prevY = y;
        float target = DashScene.chaserNeed(game.visible(), lane, at(game, gap), game.speed(), gapStep, climb);
        if (target > y) {
            y = Math.min(target, y + climb);
            fall = 0f;
        } else {
            fall += DashGame.GRAVITY;
            y = Math.max(target, y - fall);
            if (y == target) fall = 0f;
        }
        Chaser who = game.loadout().chaser();
        float back = DashChasers.back(who), behind = DashScene.drawnChaserGap(game, gap) + back;
        float up = Math.max(y, DashScene.chaserNeed(game.visible(), lane, -gap - back, game.speed(), gapStep, climb));
        float to = Math.max(DashScene.dropNeeded(game, behind, up, runnerY.at(1f), eyeY.at(1f), eyeBack.at(1f)),
                drop - DROP_RETURN);
        for (int i = 1; i < DROP_SAMPLES; i++) {
            float k = i / (float) DROP_SAMPLES, chaserY = prevY + (y - prevY) * k;
            float need = DashScene.dropNeeded(game, behind, chaserY, runnerY.at(k), eyeY.at(k), eyeBack.at(k));
            if (need > drop + (to - drop) * k) to = drop + (need - drop) / k;
        }
        prevDrop = drop;
        drop = to;
    }

    void land(DashGame game, float lane, float gap) {
        prevY = y;
        float[] landed = DashEnding.land(y, fall, DashScene.supportUnder(game.visible(), 0f, lane, at(game, gap)));
        y = landed[0];
        fall = landed[1];
    }

    private float at(DashGame game, float gap) {
        return -gap - DashChasers.back(game.loadout().chaser()) - drop;
    }

    float y() { return y; }

    float prevY() { return prevY; }

    float drop() { return drop; }

    float prevDrop() { return prevDrop; }
}
