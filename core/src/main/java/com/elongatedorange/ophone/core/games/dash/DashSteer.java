package com.elongatedorange.ophone.core.games.dash;

import static com.elongatedorange.ophone.core.games.dash.DashGame.LANES;

import com.elongatedorange.ophone.core.games.dash.DashGame.Kind;
import com.elongatedorange.ophone.core.games.dash.DashGame.Obstacle;
import java.util.List;

final class DashSteer {
    static final int LEAD_TICKS = 3;
    static final float MOVE_COST = 1f, PICKUP_VALUE = 1f, POWER_VALUE = 5f, RAMP_VALUE = 2f;
    private static final float SEEN_WHOLE = DashGame.VIEW_DISTANCE / (1 + DashGame.ROLL);

    private DashSteer() {}

    static void steer(DashGame game) {
        if (game.over() || game.paused()) return;
        if (game.offering()) {
            game.useTotem();
            return;
        }
        if (game.saddlesLeft() > 0 && !game.riding()) game.useSaddle();
        dodge(game);
    }

    static void dodge(DashGame game) {
        if (game.over() || game.paused() || game.offering()) return;
        List<Obstacle> seen = game.visible();
        if (game.flight() > 0f) {
            followTheTrail(game, seen);
            return;
        }
        if (game.surface() == 0f) headForTheNextRow(game, seen);
        float reach = LEAD_TICKS * game.speed();
        for (Obstacle o : seen) {
            if (o.lane() != game.lane() || o.z() <= 0 || o.z() > reach) continue;
            if (o.kind() == Kind.GAP && game.grounded()) game.jump();
            if (o.kind() == Kind.LOW_BEAM && !game.sliding()) game.slide();
        }
    }

    private static void followTheTrail(DashGame game, List<Obstacle> seen) {
        Obstacle next = null;
        for (Obstacle o : seen) {
            if (o.kind() == Kind.DIAMOND && o.y() >= DashGame.FLIGHT_Y && o.z() > 0 && (next == null || o.z() < next.z())) {
                next = o;
            }
        }
        if (next == null || next.lane() == game.lane()) return;
        if (next.lane() < game.lane()) game.left();
        else game.right();
    }

    private static void headForTheNextRow(DashGame game, List<Obstacle> seen) {
        float rowZ = Float.MAX_VALUE;
        for (Obstacle o : seen) {
            if (piece(o) && rowZ(o) > 0) rowZ = Math.min(rowZ, rowZ(o));
        }
        if (rowZ > SEEN_WHOLE) return;
        Obstacle[] row = new Obstacle[LANES];
        for (Obstacle o : seen) {
            if (piece(o) && Math.abs(rowZ(o) - rowZ) < 0.01f) row[o.lane()] = o;
        }
        int lane = game.lane(), target = lane;
        boolean[] open = new boolean[LANES];
        boolean near = false;
        for (int l = 0; l < LANES; l++) {
            Obstacle piece = row[l];
            open[l] = piece == null || !(piece.kind() == Kind.MINECART || piece.kind() == Kind.TRAIN && !piece.ramp());
            if (open[l] && Math.abs(l - lane) <= 1) near = true;
        }
        float least = Float.MAX_VALUE;
        for (int l = 0; l < LANES; l++) {
            if (!open[l] || near && Math.abs(l - lane) > 1) continue;
            Obstacle piece = row[l];
            boolean ramp = piece != null && piece.kind() == Kind.TRAIN;
            float to = rowZ + (ramp ? piece.length() : (DashGenerator.LINE_DIAMONDS - 1) * DashGenerator.DIAMOND_SPACING);
            float cost = MOVE_COST * Math.abs(l - lane) - pickups(seen, l, to) - (ramp ? RAMP_VALUE : 0f);
            if (cost < least) {
                least = cost;
                target = l;
            }
        }
        if (target == lane) return;
        int step = target < lane ? lane - 1 : lane + 1;
        if (game.stumblesInto(step)) return;
        if (step < lane) game.left();
        else game.right();
    }

    private static boolean piece(Obstacle o) {
        return o.kind() != Kind.DIAMOND;
    }

    private static float rowZ(Obstacle o) {
        return o.z() / (1 + o.roll());
    }

    private static float pickups(List<Obstacle> seen, int lane, float to) {
        float worth = 0f;
        for (Obstacle o : seen) {
            if (o.lane() != lane || o.z() <= 0 || o.z() > to) continue;
            if (o.kind() == Kind.DIAMOND) worth += PICKUP_VALUE;
            if (o.kind() == Kind.POWER_UP) worth += POWER_VALUE;
        }
        return worth;
    }
}
