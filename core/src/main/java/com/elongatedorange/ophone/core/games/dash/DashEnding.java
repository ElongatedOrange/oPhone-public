package com.elongatedorange.ophone.core.games.dash;

import com.elongatedorange.ophone.core.games.dash.DashDirector.Shot;
import com.elongatedorange.ophone.core.games.dash.DashGame.Event;
import com.elongatedorange.ophone.core.games.dash.DashScene.Shown;
import com.elongatedorange.ophone.core.ui.scene.PlayerModel.Limbs;

final class DashEnding {
    static final float CRASH_CLEAR = 0.05f;

    private float lungeFromX, lungeFromZ, lungeSwing;
    private Limbs impact;
    private float face = Float.POSITIVE_INFINITY;
    private float[] reach;
    private Limbs reviveFrom;
    private float reviveFromY = Float.NaN;
    private int trotSide;

    void reset() {
        impact = null;
        reach = null;
        face = Float.POSITIVE_INFINITY;
        reviveFrom = null;
        reviveFromY = Float.NaN;
    }

    void started(DashGame game, Event e, Shot was, Shot now, Shown at, DashCast.Frame drawn) {
        Limbs pose = drawn != null && drawn.runner() != null && drawn.runner().limbs() != null ? drawn.runner().limbs()
                : at != null ? at.limbs() : Limbs.stand();
        if (now == Shot.CAUGHT && was != Shot.CAUGHT) lunge(game, at);
        if (now == Shot.CRASH && was != Shot.CRASH) {
            impact = pose;
            face = DashScene.crashFace(game.visible(), game.lane(), game.speed());
            reach = DashCast.knockReach(impact);
        }
        if (e == Event.TOTEM) {
            boolean ended = was == Shot.CAUGHT || was == Shot.CRASH;
            reviveFrom = ended ? pose : null;
            reviveFromY = ended && at != null ? at.y() : Float.NaN;
            impact = null;
        }
        if (e == Event.MOUNT) trotSide = trotSide(game);
    }

    private void lunge(DashGame game, Shown at) {
        if (at == null) {
            lungeFromX = DashScene.laneX(1);
            lungeFromZ = -DashScene.CHASER_SHOWN;
            return;
        }
        lungeFromX = DashScene.laneX(at.chaserLane());
        lungeFromZ = at.runnerZ() + at.chaserKnock() - Math.min(at.chaserGap(), DashScene.CHASER_SHOWN)
                - DashScene.chaserDrop(game, at);
        lungeSwing = DashScene.stride(at.spin());
    }

    static int trotSide(DashGame game) {
        int lane = game.lane(), away = DashScene.laneX(lane) > 0.1f ? 1 : -1;
        for (int side : new int[] {away, -away}) {
            if (DashCast.trotClear(side, lane, game.visible(), game.speed(), game.loadout().mount())) return side;
        }
        return 0;
    }

    DashCast.Frame cast(Shot shot, float clock, DashGame game, Shown shown, Limbs run, float side) {
        Limbs live = shown.limbs();
        return switch (shot) {
            case CAUGHT -> DashCast.caught(clock, live, lungeSwing, DashScene.laneX(shown.lane()) + side * DashCast.GRAB_ASIDE,
                    lungeFromX, lungeFromZ);
            case CRASH -> DashCast.crash(clock, impact != null ? impact : live);
            case REVIVE -> DashCast.revive(clock, live, reviveFrom);
            case MOUNT -> {
                if (!DashScene.mounted(game)) yield null;
                DashCast.Frame m = DashCast.mount(clock, trotSide, run, game.loadout().mount());
                yield game.sliding() ? new DashCast.Frame(null, null, m.steed(), Float.NaN) : m;
            }
            case CHASE, INTRO -> null;
        };
    }

    float crashZ(DashGame game, float z, float clock) {
        if (!crashed(game) || impact == null || Float.isInfinite(face)) return z;
        return Math.min(z, face - CRASH_CLEAR - DashCast.reachAt(reach, DashCast.knock(clock)));
    }

    float reviveY(Shot shot, float y, float clock) {
        if (shot != Shot.REVIVE || Float.isNaN(reviveFromY) || reviveFromY <= y) return y;
        return Math.max(y, reviveFromY - 0.5f * DashGame.GRAVITY * clock * clock);
    }

    static boolean crashed(DashGame game) {
        return game.end() == DashGame.End.CRASH || game.offerCause() == DashGame.End.CRASH;
    }

    static float drawnHeight(DashGame game, float t) {
        return crashed(game) ? game.y() : game.heightAhead(t);
    }

    static float[] land(float y, float fall, float under) {
        if (y <= under) return new float[] {y, fall};
        fall += DashGame.GRAVITY;
        float to = Math.max(under, y - fall);
        return new float[] {to, to == under ? 0f : fall};
    }
}
