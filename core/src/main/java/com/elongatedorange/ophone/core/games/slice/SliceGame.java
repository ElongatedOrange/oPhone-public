package com.elongatedorange.ophone.core.games.slice;

import com.elongatedorange.ophone.core.games.SoloGame;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Deque;
import java.util.List;
import java.util.Random;

public final class SliceGame implements SoloGame {
    public enum Kind { BONE, STRING, GUNPOWDER, SLIME_BALL, ENDER_PEARL, FEATHER, TNT }

    public static final float W = 360, H = 780;
    public static final float GRAVITY = 0.9f;
    public static final float DROP_RADIUS = 28, TNT_RADIUS = 22;
    public static final float BLADE_SPEED = 12;
    public static final float SPAWN_Y = H + 30;

    public static final int HEARTS = 3, COMBO_MIN = 3, STROKE_SEGMENTS = 10;
    public static final int FIRST_LAUNCH = 15, STAGGER = 5, WAVE_MAX = 5, TNT_FROM_WAVE = 5;
    public static final int GAP_START = 38, GAP_MIN = 22;
    public static final int BLAST_PAUSE = 30;
    public static final int MAX_SCORE = 50_000;

    private static final float APEX_HIGH = 170, APEX_LOW = 400, LAUNCH_LEFT = 50, LAUNCH_RIGHT = 310, LAND_LEFT = 40,
            LAND_RIGHT = 320;
    private static final int DROP_KINDS = 6, EVENTS_KEPT = 64;

    public static final class Thing {
        private final int id;
        private final Kind kind;
        private float x, y, prevX, prevY, vx, vy;
        private int age;

        private Thing(int id, Kind kind, float x, float y, float vx, float vy) {
            this.id = id;
            this.kind = kind;
            this.x = prevX = x;
            this.y = prevY = y;
            this.vx = vx;
            this.vy = vy;
        }

        public int id() { return id; }

        public Kind kind() { return kind; }

        public float x() { return x; }

        public float y() { return y; }

        public float prevX() { return prevX; }

        public float prevY() { return prevY; }

        public float vx() { return vx; }

        public float vy() { return vy; }

        public int age() { return age; }

        float radius() { return kind == Kind.TNT ? TNT_RADIUS : DROP_RADIUS; }
    }

    public record Event(Type type, Kind kind, float x, float y, float dx, float dy, int count, int id, int age) {
        public enum Type { SLICED, MISSED, BLAST, COMBO }
    }

    private final Random random;
    private final boolean waves;
    private final List<Thing> things = new ArrayList<>();
    private final List<Thing> thingsView = Collections.unmodifiableList(things);
    private final Deque<Kind> pending = new ArrayDeque<>();
    private final List<Event> events = new ArrayList<>();

    private int ticks, points, hearts = HEARTS, wave, launched, combos;
    private int nextLaunch = FIRST_LAUNCH;
    private boolean over;

    private boolean wasHeld, slicing;
    private float lastX, lastY, cutX, cutY;
    private int strokeCount, strokeSegments;

    public SliceGame(long seed) {
        this(seed, true);
    }

    SliceGame(long seed, boolean waves) {
        this.random = new Random(seed);
        this.waves = waves;
    }

    Thing toss(Kind kind, float x, float y, float vx, float vy) {
        Thing t = new Thing(launched++, kind, x, y, vx, vy);
        things.add(t);
        return t;
    }

    @Override public boolean over() { return over; }

    @Override public int score() { return points; }

    public int hearts() { return hearts; }

    public int wave() { return wave; }

    public int ticks() { return ticks; }

    public int launched() { return launched; }

    public int combos() { return combos; }

    public int strokeCount() { return strokeCount; }

    public boolean slicing() { return slicing; }

    public List<Thing> things() { return thingsView; }

    public List<Event> takeEvents() {
        List<Event> out = List.copyOf(events);
        events.clear();
        return out;
    }

    public static int waveSize(int wave) {
        return Math.min(WAVE_MAX, 1 + (wave + 1) / 4);
    }

    public static int gapAfter(int wave) {
        return Math.max(GAP_MIN, GAP_START - wave);
    }

    private static float tntChance(int wave) {
        return Math.min(0.55f, 0.30f + 0.02f * (wave - TNT_FROM_WAVE));
    }

    public void pointer(float x, float y, boolean held) {
        if (over) return;
        boolean blade = false;
        if (held && wasHeld) {
            float dx = x - lastX, dy = y - lastY;
            blade = dx * dx + dy * dy > BLADE_SPEED * BLADE_SPEED;
        }
        if (blade) {
            cut(lastX, lastY, x, y);
        } else {
            endStroke();
        }
        slicing = blade && !over;
        lastX = x;
        lastY = y;
        wasHeld = held;
    }

    private void cut(float ax, float ay, float bx, float by) {
        for (Thing t : things) {
            if (t.kind == Kind.TNT && crosses(ax, ay, bx, by, t.x, t.y, TNT_RADIUS)) {
                blast(t);
                return;
            }
        }
        float len = (float) Math.hypot(bx - ax, by - ay);
        float ux = (bx - ax) / len, uy = (by - ay) / len;
        for (int i = 0; i < things.size(); ) {
            Thing t = things.get(i);
            if (!crosses(ax, ay, bx, by, t.x, t.y, DROP_RADIUS)) {
                i++;
                continue;
            }
            things.remove(i);
            award(1);
            strokeCount++;
            cutX = t.x;
            cutY = t.y;
            event(new Event(Event.Type.SLICED, t.kind, t.x, t.y, ux, uy, strokeCount, t.id, t.age));
        }
        if (++strokeSegments >= STROKE_SEGMENTS) endStroke();
    }

    private void blast(Thing tnt) {
        things.clear();
        pending.clear();
        strokeCount = 0;
        strokeSegments = 0;
        nextLaunch = Math.max(nextLaunch, ticks + BLAST_PAUSE);
        event(new Event(Event.Type.BLAST, Kind.TNT, tnt.x, tnt.y, 0, 0, 0, tnt.id, tnt.age));
        loseHeart();
    }

    private void endStroke() {
        if (strokeCount >= COMBO_MIN) {
            award(strokeCount);
            combos++;
            event(new Event(Event.Type.COMBO, null, cutX, cutY, 0, 0, strokeCount, 0, 0));
        }
        strokeCount = 0;
        strokeSegments = 0;
    }

    void award(int n) {
        points = (int) Math.min(MAX_SCORE, (long) points + Math.max(0, n));
    }

    private void loseHeart() {
        if (hearts > 0) hearts--;
        if (hearts == 0 && !over) {
            endStroke();
            over = true;
            slicing = false;
        }
    }

    private void event(Event e) {
        if (events.size() >= EVENTS_KEPT) events.remove(0);
        events.add(e);
    }

    static boolean crosses(float ax, float ay, float bx, float by, float cx, float cy, float r) {
        float dx = bx - ax, dy = by - ay;
        float len2 = dx * dx + dy * dy;
        float t = len2 <= 0 ? 0 : Math.clamp(((cx - ax) * dx + (cy - ay) * dy) / len2, 0f, 1f);
        float px = ax + t * dx - cx, py = ay + t * dy - cy;
        return px * px + py * py <= r * r;
    }

    @Override
    public void tick() {
        if (over) return;
        ticks++;
        for (int i = 0; i < things.size() && !over; ) {
            Thing t = things.get(i);
            t.prevX = t.x;
            t.prevY = t.y;
            t.vy += GRAVITY;
            t.x += t.vx;
            t.y += t.vy;
            t.age++;
            if (t.vy > 0 && t.y - t.radius() > H) {
                things.remove(i);
                if (t.kind != Kind.TNT) {
                    event(new Event(Event.Type.MISSED, t.kind, t.x, H, 0, 0, 0, t.id, t.age));
                    loseHeart();
                }
            } else {
                i++;
            }
        }
        if (over || !waves || ticks < nextLaunch) return;
        if (pending.isEmpty()) nextWave();
        launch(pending.removeFirst());
        nextLaunch = ticks + (pending.isEmpty() ? gapAfter(wave) : STAGGER);
    }

    private void nextWave() {
        wave++;
        int size = waveSize(wave);
        if (size >= 2 && random.nextInt(4) == 0) size--;
        boolean tnt = wave >= TNT_FROM_WAVE && random.nextFloat() < tntChance(wave);
        int total = Math.min(WAVE_MAX, size + (tnt ? 1 : 0));
        int tntAt = tnt ? random.nextInt(total) : -1;
        for (int i = 0; i < total; i++) {
            pending.add(i == tntAt ? Kind.TNT : Kind.values()[random.nextInt(DROP_KINDS)]);
        }
    }

    private void launch(Kind kind) {
        float x0 = LAUNCH_LEFT + random.nextFloat() * (LAUNCH_RIGHT - LAUNCH_LEFT);
        float x1 = LAND_LEFT + random.nextFloat() * (LAND_RIGHT - LAND_LEFT);
        float apex = APEX_HIGH + random.nextFloat() * (APEX_LOW - APEX_HIGH);
        float up = (float) Math.sqrt(2 * GRAVITY * (SPAWN_Y - apex));
        float flight = 2 * up / GRAVITY;
        things.add(new Thing(launched++, kind, x0, SPAWN_Y, (x1 - x0) / flight, -up));
    }
}
