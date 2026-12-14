package com.elongatedorange.ophone.core.games.dash;

import com.elongatedorange.ophone.core.ui.scene.PlayerModel.Limbs;

final class DashSlideLimit {
    static final float SLIDE_EASE = 0.65f, BACK_EASE = 0.5f;
    private static final float SLIDE_LOOK = 2f;
    private static final int SLIDE_LOOK_STEPS = 24;

    private float slidePitch = Float.NaN, slideBack, slideClock;

    void reset() {
        slidePitch = Float.NaN;
        slideBack = slideClock = 0f;
    }

    Limbs limit(DashGame game, Limbs limbs, float ahead, float z, float height, float now) {
        float dt = Math.max(0f, now - slideClock), back = 0f;
        if (game.sliding() && !game.riding() && !game.isProtected() && game.powerTicks(PowerUp.ELYTRA) == 0) {
            float natural = limbs.bodyPitch(), pitch = natural;
            float room = DashScene.faceAhead(game.visible(), ahead, game.lane(), z, height) - DashEnding.CRASH_CLEAR - z;
            if (room < Float.POSITIVE_INFINITY) back = Math.min(0f, room - DashCast.uprightReach());
            for (int i = 0; i <= SLIDE_LOOK_STEPS; i++) {
                float later = SLIDE_LOOK * i / SLIDE_LOOK_STEPS;
                float r = i == 0 ? room
                        : DashScene.faceAhead(game.visible(), ahead + game.speed() * later, game.lane(), z, height)
                                - DashEnding.CRASH_CLEAR - z;
                if (r < Float.POSITIVE_INFINITY) pitch = Math.min(pitch, DashCast.slideWithin(r).bodyPitch() + SLIDE_EASE * later);
            }
            if (!Float.isNaN(slidePitch)) pitch = Math.min(pitch, slidePitch + SLIDE_EASE * dt);
            if (pitch < natural) limbs = DashCast.pitched(Limbs.slide(), pitch / Limbs.slide().bodyPitch());
            slidePitch = pitch;
        } else {
            slidePitch = Float.NaN;
        }
        slideBack = Math.min(back, slideBack + BACK_EASE * dt);
        slideClock = now;
        return limbs;
    }

    float back() { return slideBack; }
}
