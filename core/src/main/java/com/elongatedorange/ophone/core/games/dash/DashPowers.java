package com.elongatedorange.ophone.core.games.dash;

import static com.elongatedorange.ophone.core.games.dash.DashGame.BEAM_TOP;
import static com.elongatedorange.ophone.core.games.dash.DashGame.FLIGHT_Y;
import static com.elongatedorange.ophone.core.games.dash.DashGame.GLIDE_TICKS;
import static com.elongatedorange.ophone.core.games.dash.DashGame.JUMP_PEAK;
import static com.elongatedorange.ophone.core.games.dash.DashGame.LANDING_AHEAD;
import static com.elongatedorange.ophone.core.games.dash.DashGame.LANDING_BEHIND;
import static com.elongatedorange.ophone.core.games.dash.DashGame.LANES;
import static com.elongatedorange.ophone.core.games.dash.DashGame.LEAP_PEAK;
import static com.elongatedorange.ophone.core.games.dash.DashGame.MINECART_HALF_LENGTH;
import static com.elongatedorange.ophone.core.games.dash.DashGame.RISE_TICKS;
import static com.elongatedorange.ophone.core.games.dash.DashGame.ROOF_Y;
import static com.elongatedorange.ophone.core.games.dash.DashGame.TRAIL_AHEAD;
import static com.elongatedorange.ophone.core.games.dash.DashGame.TRAIL_SPACING;

import com.elongatedorange.ophone.core.games.dash.DashGame.Kind;
import com.elongatedorange.ophone.core.games.dash.DashGame.Obstacle;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

final class DashPowers {
    private static final PowerUp[] KINDS = PowerUp.values();
    static final int LOW_GLIDE_TICKS = (int) Math.ceil(GLIDE_TICKS * (1 - Math.sqrt(1 - ROOF_Y / FLIGHT_Y)));
    static final int HIGH_GLIDE_TICKS = (int) Math.ceil(GLIDE_TICKS * (1 - Math.sqrt(1 - BEAM_TOP / FLIGHT_Y)));

    private final DashLoadout loadout;
    private final int[] ticks = new int[KINDS.length];
    private final boolean[] fresh = new boolean[KINDS.length];
    private int flightTicks;
    private double takeoffY;
    private double landY;
    private int trailLane = -1;
    private double trailEnd;

    DashPowers(DashLoadout loadout) {
        this.loadout = loadout;
    }

    DashLoadout loadout() { return loadout; }

    int ticks(PowerUp p) { return ticks[p.ordinal()]; }

    boolean active(PowerUp p) { return ticks[p.ordinal()] > 0; }

    boolean flying() { return active(PowerUp.ELYTRA); }

    boolean gliding() { return flying() && ticks(PowerUp.ELYTRA) <= GLIDE_TICKS; }

    float jumpPeak() { return active(PowerUp.LEAPING) ? LEAP_PEAK : JUMP_PEAK; }

    int diamondWorth() { return active(PowerUp.FORTUNE) ? 2 : 1; }

    void start(PowerUp p, double y, boolean duringTick) {
        ticks[p.ordinal()] = loadout.duration(p);
        fresh[p.ordinal()] = duringTick;
        if (p == PowerUp.ELYTRA) {
            flightTicks = 0;
            takeoffY = y;
        }
    }

    void landOn(double y) { landY = y; }

    List<PowerUp> tick() {
        if (flying()) flightTicks++;
        List<PowerUp> ended = List.of();
        for (PowerUp p : KINDS) {
            int i = p.ordinal();
            if (ticks[i] == 0 || fresh[i]) continue;
            if (--ticks[i] == 0) {
                if (ended.isEmpty()) ended = new ArrayList<>(1);
                ended.add(p);
            }
        }
        Arrays.fill(fresh, false);
        return ended;
    }

    double flightHeight(double t) {
        double up = (flightTicks + t) / RISE_TICKS;
        double left = ticks(PowerUp.ELYTRA) - (fresh[PowerUp.ELYTRA.ordinal()] ? 0 : t);
        double rise = takeoffY + (FLIGHT_Y - takeoffY) * ease(up);
        double glide = left >= GLIDE_TICKS ? FLIGHT_Y : landY + (FLIGHT_Y - landY) * ease(left / GLIDE_TICKS);
        return Math.min(rise, glide);
    }

    float flight() {
        if (!flying()) return 0f;
        return (float) Math.min(ease((double) flightTicks / RISE_TICKS), ease((double) ticks(PowerUp.ELYTRA) / GLIDE_TICKS));
    }

    List<Obstacle> trail(int lane, double distance, double glide) {
        double first = distance + TRAIL_AHEAD;
        if (lane == trailLane && trailEnd + TRAIL_SPACING > first) first = trailEnd + TRAIL_SPACING;
        List<Obstacle> out = new ArrayList<>();
        for (int k = 0; first + k * TRAIL_SPACING <= glide + 1e-4; k++) {
            trailEnd = first + k * TRAIL_SPACING;
            out.add(Obstacle.diamond(lane, (float) trailEnd, FLIGHT_Y));
        }
        trailLane = lane;
        return out;
    }

    static int landingLane(List<Obstacle> course, int lane, double high, double low, double at) {
        for (boolean rideable : new boolean[] {false, true}) {
            for (int step : new int[] {0, -1, 1, -2, 2}) {
                int l = lane + step;
                if (l >= 0 && l < LANES && landingClear(course, l, high, low, at, rideable)) return l;
            }
        }
        return lane;
    }

    static boolean landingClear(List<Obstacle> course, int l, double high, double low, double at, boolean rideable) {
        double from = Math.min(low, at - LANDING_BEHIND), to = at + LANDING_AHEAD;
        double beamFrom = Math.min(high, from);
        for (Obstacle o : course) {
            if (o.lane() != l) continue;
            if (o.kind() == Kind.MINECART && o.z() + MINECART_HALF_LENGTH >= from && o.z() - MINECART_HALF_LENGTH <= to) {
                return false;
            }
            if (o.kind() == Kind.LOW_BEAM && o.z() >= beamFrom && o.z() <= to) return false;
            if (o.kind() == Kind.TRAIN && o.front(at) <= to && o.back(at) >= from) {
                if (!rideable || !landsOnOrBefore(o, at)) return false;
            }
        }
        return true;
    }

    private static boolean landsOnOrBefore(Obstacle train, double at) {
        double front = train.front(at);
        return front <= at && at <= train.back(at) || train.ramp() && front >= at;
    }

    private static double ease(double x) {
        double c = Math.clamp(x, 0.0, 1.0);
        return c * (2 - c);
    }
}
