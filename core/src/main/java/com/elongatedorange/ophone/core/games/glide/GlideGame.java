package com.elongatedorange.ophone.core.games.glide;

import com.elongatedorange.ophone.core.games.SoloGame;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;

public final class GlideGame implements SoloGame {
    public static final float FIELD_H = 660f;
    public static final float START_Y = FIELD_H / 2;
    public static final float GRAVITY = 1.3f, TERMINAL = 15f, KICK = 11.5f;
    public static final float START_SPEED = 7f, SPEED_FACTOR = 1.02f, MAX_SPEED = 9f;
    public static final int SPIRES_PER_STEP = 10;
    public static final float FIRST_SPIRE = 380f, SPACING = 220f;
    public static final float SPIRE_W = 52f;
    public static final float GAP_START = 190f, GAP_SHRINK = 1.5f, GAP_MIN = 130f;
    public static final float MAX_SHIFT = 160f;
    public static final float SPIRE_MIN = 50f;
    public static final float HIT_HALF_W = 13f, HIT_HALF_H = 8f;
    public static final float STAR_HALF = 11f;
    public static final int STAR_POINTS = 3;
    public static final int STAR_EVERY = 4;
    public static final float STAR_INSET = 45f;
    public static final float VIEW_BEHIND = 160f, VIEW_AHEAD = 320f;

    public enum End { NONE, SPIRE, FLOOR, CEILING }

    public record Spire(int index, float x, float gapCentre, float gapHeight, boolean star, float starY) {
        public float gapTop() { return gapCentre - gapHeight / 2; }

        public float gapBottom() { return gapCentre + gapHeight / 2; }
    }

    private final Generator generator;
    private final List<Spire> ahead = new ArrayList<>();
    private final List<Spire> behind = new ArrayList<>();
    private double distance;
    private float y = START_Y;
    private float vy = -KICK;
    private float speed = START_SPEED;
    private int passed;
    private int stars;
    private int kicks;
    private End end = End.NONE;

    public GlideGame(long seed) {
        this.generator = new Generator(seed);
        fillAhead();
    }

    GlideGame(List<Spire> fixed) {
        this.generator = null;
        ahead.addAll(fixed);
    }

    public float y() { return y; }

    public float vy() { return vy; }

    public float distance() { return (float) distance; }

    public float speed() { return speed; }

    public int passed() { return passed; }

    public int stars() { return stars; }

    public int kicks() { return kicks; }

    public End end() { return end; }

    @Override public boolean over() { return end != End.NONE; }

    @Override public int score() { return passed + STAR_POINTS * stars; }

    public void kick() {
        if (over()) return;
        vy = -KICK;
        kicks++;
    }

    public List<Spire> visible() {
        List<Spire> out = new ArrayList<>(behind);
        for (Spire s : ahead) {
            if (s.x() - distance > VIEW_AHEAD) break;
            out.add(s);
        }
        return out;
    }

    @Override
    public void tick() {
        if (over()) return;
        y += vy;
        vy = Math.min(TERMINAL, vy + GRAVITY);
        distance += speed;
        end = collision();
        if (over()) return;
        takeStars();
        while (!ahead.isEmpty() && distance - ahead.get(0).x() > SPIRE_W / 2 + HIT_HALF_W) {
            behind.add(ahead.remove(0));
            passed++;
            if (passed % SPIRES_PER_STEP == 0) speed = Math.min(MAX_SPEED, speed * SPEED_FACTOR);
        }
        while (!behind.isEmpty() && distance - behind.get(0).x() > VIEW_BEHIND) behind.remove(0);
        fillAhead();
    }

    private End collision() {
        if (y - HIT_HALF_H <= 0) return End.CEILING;
        if (y + HIT_HALF_H >= FIELD_H) return End.FLOOR;
        for (Spire s : ahead) {
            double dx = s.x() - distance;
            if (dx >= SPIRE_W / 2 + HIT_HALF_W) break;
            if (dx > -(SPIRE_W / 2 + HIT_HALF_W) && (y - HIT_HALF_H < s.gapTop() || y + HIT_HALF_H > s.gapBottom())) {
                return End.SPIRE;
            }
        }
        return End.NONE;
    }

    private void takeStars() {
        for (int i = 0; i < ahead.size(); i++) {
            Spire s = ahead.get(i);
            double dx = s.x() - distance;
            if (dx >= STAR_HALF + HIT_HALF_W) break;
            if (s.star() && dx > -(STAR_HALF + HIT_HALF_W) && Math.abs(y - s.starY()) < STAR_HALF + HIT_HALF_H) {
                ahead.set(i, new Spire(s.index(), s.x(), s.gapCentre(), s.gapHeight(), false, s.starY()));
                stars++;
            }
        }
    }

    private void fillAhead() {
        if (generator == null) return;
        while (ahead.isEmpty() || ahead.get(ahead.size() - 1).x() - distance <= VIEW_AHEAD) ahead.add(generator.next());
    }

    static float gapHeight(int index) {
        return Math.max(GAP_MIN, GAP_START - GAP_SHRINK * index);
    }

    static final class Generator {
        private final Random random;
        private int index;
        private float last = START_Y;
        private int starSlot;

        Generator(long seed) {
            this.random = new Random(seed);
        }

        Spire next() {
            if (index % STAR_EVERY == 0) starSlot = random.nextInt(STAR_EVERY);
            float gap = gapHeight(index);
            float from = Math.max(gap / 2 + SPIRE_MIN, last - MAX_SHIFT);
            float to = Math.min(FIELD_H - gap / 2 - SPIRE_MIN, last + MAX_SHIFT);
            float centre = from + random.nextFloat() * (to - from);
            float starY = centre + (2 * random.nextFloat() - 1) * (gap / 2 - STAR_INSET);
            Spire spire = new Spire(index, FIRST_SPIRE + index * SPACING, centre, gap,
                    index % STAR_EVERY == starSlot, starY);
            last = centre;
            index++;
            return spire;
        }
    }
}
