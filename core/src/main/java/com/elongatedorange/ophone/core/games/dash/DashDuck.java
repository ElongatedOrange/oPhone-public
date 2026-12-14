package com.elongatedorange.ophone.core.games.dash;

import com.elongatedorange.ophone.core.games.dash.DashGame.Obstacle;
import com.elongatedorange.ophone.core.ui.scene.Mat4;
import com.elongatedorange.ophone.core.ui.scene.PlayerModel;
import com.elongatedorange.ophone.core.ui.scene.PlayerModel.Limbs;
import com.elongatedorange.ophone.core.ui.scene.TextureRef;

final class DashDuck {
    static final int DUCK_TICKS = 4;
    static final float LEAST_TICKS = 2f / 3f;

    private static final float[] AHEAD = new float[Mount.values().length], BEHIND = new float[Mount.values().length];
    private static final float[][] EVEN = new float[Mount.values().length][], DOWN = new float[Mount.values().length][];
    private static final int EVEN_STEPS = 32;

    static {
        for (Mount m : Mount.values()) {
            float front = -Float.MAX_VALUE, back = Float.MAX_VALUE;
            for (int i = 0; i <= 16; i++) {
                float duck = i / 16f;
                Limbs limbs = DashCast.blend(Limbs.ride(), DashScene.LIE_FLAT, duck);
                Mat4 rider = Mat4.translation(0f, 0f, -DashScene.LIE_BACK * duck);
                float[] r = DashModels.bounds(PlayerModel.boxes(rider, limbs, new TextureRef.Skin(), false, false));
                front = Math.max(front, r[5]);
                back = Math.min(back, r[2]);
                for (int s = -2; s <= 2; s++) {
                    Mat4 root = Mat4.translation(0f, 0f, -DashMounts.seatZ(m) * (1f - duck));
                    r = DashModels.bounds(DashMounts.ducking(m, root, DashScene.SWING_SIZE * s / 2f, 0f, duck));
                    front = Math.max(front, r[5]);
                    back = Math.min(back, r[2]);
                }
            }
            AHEAD[m.ordinal()] = front;
            BEHIND[m.ordinal()] = -back;
            even(m);
        }
    }

    private float from, to, fromClock, toClock;
    private boolean byHeight;
    private Mount mount = Mount.PIG;
    private boolean wasMounted;

    void reset(DashGame game) {
        wasMounted = DashScene.mounted(game);
        mount = game.loadout().mount();
        hold(target(game), 0f);
    }

    void tick(DashGame game, float clock) {
        mount = game.loadout().mount();
        boolean mounted = DashScene.mounted(game);
        if (!mounted || !wasMounted) {
            wasMounted = mounted;
            hold(target(game), clock);
            return;
        }
        if (target(game) == 1f) {
            if (!byHeight) down(game, clock, clock);
        } else if (beamOver(game, AHEAD[mount(game)], BEHIND[mount(game)])) {
            hold(at(clock), clock);
        } else if (byHeight || to != 0f) {
            float now = at(clock);
            from = now;
            to = 0f;
            fromClock = clock;
            toClock = clock + DUCK_TICKS * now;
            byHeight = false;
        }
    }

    void slid(DashGame game, float pressed, float clock) {
        if (DashScene.mounted(game) && wasMounted && target(game) == 1f && !byHeight) down(game, pressed, clock);
    }

    private void down(DashGame game, float start, float clock) {
        float now = byHeight(mount, at(start)), end = start + DUCK_TICKS * (1f - now);
        float beam = clock + ticksToBeam(game);
        end = Math.min(end, Math.max(beam, start + LEAST_TICKS));
        from = now;
        to = 1f;
        fromClock = start;
        toClock = Math.max(end, start + 1e-3f);
        byHeight = true;
    }

    private void hold(float duck, float clock) {
        from = to = duck;
        fromClock = toClock = clock;
        byHeight = false;
    }

    private static int mount(DashGame game) {
        return game.loadout().mount().ordinal();
    }

    private static float ticksToBeam(DashGame game) {
        int m = mount(game);
        float ticks = Float.POSITIVE_INFINITY;
        for (Obstacle o : game.visible()) {
            if (o.kind() != DashGame.Kind.LOW_BEAM || o.lane() != game.lane()) continue;
            float face = o.z() - DashCamera.BEAM_HALF_Z;
            if (o.z() + DashCamera.BEAM_HALF_Z > -BEHIND[m]) ticks = Math.min(ticks, (face - AHEAD[m]) / game.speed());
        }
        return ticks;
    }

    private static boolean beamOver(DashGame game, float ahead, float behind) {
        for (Obstacle o : game.visible()) {
            if (o.kind() != DashGame.Kind.LOW_BEAM || o.lane() != game.lane()) continue;
            if (o.z() - DashCamera.BEAM_HALF_Z < ahead && o.z() + DashCamera.BEAM_HALF_Z > -behind) return true;
        }
        return false;
    }

    static float ahead(Mount mount) {
        return AHEAD[mount.ordinal()];
    }

    private static float target(DashGame game) {
        return DashScene.mounted(game) && game.sliding() ? 1f : 0f;
    }

    float at(float clock) {
        float t = clock >= toClock ? 1f : clock <= fromClock ? 0f : (clock - fromClock) / (toClock - fromClock);
        float k = from + (to - from) * t;
        return byHeight ? drawn(mount, k) : k;
    }

    static float drawn(Mount mount, float even) {
        float[] table = EVEN[mount.ordinal()];
        float i = Math.max(0f, Math.min(1f, even)) * EVEN_STEPS;
        int lo = Math.min(EVEN_STEPS - 1, (int) i);
        return table[lo] + (table[lo + 1] - table[lo]) * (i - lo);
    }

    static float byHeight(Mount mount, float duck) {
        float[] table = DOWN[mount.ordinal()];
        float i = Math.max(0f, Math.min(1f, duck)) * EVEN_STEPS;
        int lo = Math.min(EVEN_STEPS - 1, (int) i);
        return table[lo] + (table[lo + 1] - table[lo]) * (i - lo);
    }

    private static void even(Mount m) {
        int n = 256;
        float[] height = new float[n + 1];
        for (int i = 0; i <= n; i++) {
            float[] r = DashModels.bounds(DashMounts.ducking(m, Mat4.IDENTITY, 0f, 0f, i / (float) n));
            height[i] = r[4] - r[1];
        }
        float top = height[0], bottom = height[n];
        float[] down = new float[n + 1];
        for (int i = 0; i <= n; i++) {
            float d = top == bottom ? i / (float) n : (top - height[i]) / (top - bottom);
            down[i] = Math.max(i == 0 ? 0f : down[i - 1], Math.min(1f, d));
        }
        down[n] = 1f;
        float[] table = new float[EVEN_STEPS + 1];
        int j = 0;
        for (int k = 0; k <= EVEN_STEPS; k++) {
            float want = k / (float) EVEN_STEPS;
            while (j < n && down[j + 1] < want) j++;
            float span = j < n ? down[j + 1] - down[j] : 0f;
            float f = span <= 0f ? 0f : Math.max(0f, Math.min(1f, (want - down[j]) / span));
            table[k] = j < n ? (j + f) / n : 1f;
        }
        table[0] = 0f;
        table[EVEN_STEPS] = 1f;
        EVEN[m.ordinal()] = table;
        float[] back = new float[EVEN_STEPS + 1];
        for (int k = 0; k <= EVEN_STEPS; k++) back[k] = down[k * n / EVEN_STEPS];
        DOWN[m.ordinal()] = back;
    }
}
