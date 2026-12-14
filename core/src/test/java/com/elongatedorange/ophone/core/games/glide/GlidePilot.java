package com.elongatedorange.ophone.core.games.glide;

import com.elongatedorange.ophone.core.games.glide.GlideGame.Spire;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Deque;
import java.util.List;

final class GlidePilot {
    static final int HORIZON = 56;
    private static final float Y_STEP = 3f;
    private static final int Y_CELLS = (int) (GlideGame.FIELD_H / Y_STEP) + 1;
    private static final int V_CELLS = (int) ((GlideGame.TERMINAL + GlideGame.KICK) / GlideGame.GRAVITY) + 3;
    private static final float CLEAR = GlideGame.SPIRE_W / 2 + GlideGame.HIT_HALF_W;
    private static final float REACH = GlideGame.STAR_HALF + GlideGame.HIT_HALF_W;

    private final GlideGame.Generator generator;
    private final List<Spire> course = new ArrayList<>();
    private final Deque<Boolean> plan = new ArrayDeque<>();
    private int plannedAt = -1;
    private boolean stuck;

    GlidePilot(long seed) {
        this.generator = new GlideGame.Generator(seed);
    }

    boolean stuck() { return stuck; }

    void fly(GlideGame game) {
        if (plan.isEmpty() || game.passed() != plannedAt) {
            plan(game);
            plannedAt = game.passed();
        }
        if (!plan.isEmpty() && plan.remove()) game.kick();
    }

    private Spire spire(int index) {
        while (course.size() <= index) course.add(generator.next());
        return course.get(index);
    }

    private static int cell(float y, float vy) {
        int v = Math.round((vy + GlideGame.KICK) / GlideGame.GRAVITY);
        if (vy >= GlideGame.TERMINAL) v = V_CELLS - 1;
        return v * Y_CELLS + (int) (y / Y_STEP);
    }

    private void plan(GlideGame game) {
        plan.clear();
        int cells = Y_CELLS * V_CELLS;
        float[][] ys = new float[HORIZON + 1][], vys = new float[HORIZON + 1][];
        int[][] stars = new int[HORIZON + 1][], from = new int[HORIZON + 1][];
        boolean[][] fired = new boolean[HORIZON + 1][];
        for (int t = 0; t <= HORIZON; t++) {
            ys[t] = new float[cells];
            vys[t] = new float[cells];
            stars[t] = new int[cells];
            from[t] = new int[cells];
            fired[t] = new boolean[cells];
            Arrays.fill(stars[t], -1);
        }
        int start = cell(game.y(), game.vy());
        ys[0][start] = game.y();
        vys[0][start] = game.vy();
        stars[0][start] = 0;

        double distance = game.distance();
        float speed = game.speed();
        int passed = game.passed();
        boolean nearestStarTaken = game.visible().stream().anyMatch(s -> s.index() == game.passed() && !s.star());
        int firstIndex = passed;
        for (int t = 0; t < HORIZON; t++) {
            distance += speed;
            for (int c = 0; c < cells; c++) {
                if (stars[t][c] < 0) continue;
                for (int fire = 0; fire < 2; fire++) {
                    float vy = fire == 1 ? -GlideGame.KICK : vys[t][c];
                    float y = ys[t][c] + vy;
                    vy = Math.min(GlideGame.TERMINAL, vy + GlideGame.GRAVITY);
                    if (y - GlideGame.HIT_HALF_H <= 0 || y + GlideGame.HIT_HALF_H >= GlideGame.FIELD_H) continue;
                    boolean hit = false;
                    int got = stars[t][c];
                    for (int i = passed; ; i++) {
                        Spire s = spire(i);
                        double dx = s.x() - distance;
                        if (dx >= CLEAR) break;
                        if (dx > -CLEAR && (y - GlideGame.HIT_HALF_H < s.gapTop() || y + GlideGame.HIT_HALF_H > s.gapBottom())) {
                            hit = true;
                            break;
                        }
                        int bit = 1 << (i - firstIndex);
                        boolean there = s.star() && !(i == firstIndex && nearestStarTaken) && (got & bit) == 0;
                        if (there && dx < REACH && dx > -REACH
                                && Math.abs(y - s.starY()) < GlideGame.STAR_HALF + GlideGame.HIT_HALF_H) {
                            got |= bit;
                        }
                    }
                    if (hit) continue;
                    int to = cell(y, vy);
                    if (Integer.bitCount(got) > Integer.bitCount(Math.max(0, stars[t + 1][to])) || stars[t + 1][to] < 0) {
                        ys[t + 1][to] = y;
                        vys[t + 1][to] = vy;
                        stars[t + 1][to] = got;
                        from[t + 1][to] = c;
                        fired[t + 1][to] = fire == 1;
                    }
                }
            }
            while (distance - spire(passed).x() > CLEAR) {
                passed++;
                if (passed % GlideGame.SPIRES_PER_STEP == 0) speed = Math.min(GlideGame.MAX_SPEED, speed * GlideGame.SPEED_FACTOR);
            }
        }
        float middle = spire(passed).gapCentre();
        int best = -1;
        for (int c = 0; c < cells; c++) {
            if (stars[HORIZON][c] < 0) continue;
            if (best < 0) {
                best = c;
                continue;
            }
            int more = Integer.bitCount(stars[HORIZON][c]) - Integer.bitCount(stars[HORIZON][best]);
            if (more > 0 || more == 0 && Math.abs(ys[HORIZON][c] - middle) < Math.abs(ys[HORIZON][best] - middle)) best = c;
        }
        stuck = best < 0;
        if (stuck) return;
        boolean[] moves = new boolean[HORIZON];
        for (int t = HORIZON, c = best; t > 0; t--) {
            moves[t - 1] = fired[t][c];
            c = from[t][c];
        }
        for (boolean move : moves) plan.add(move);
    }
}
