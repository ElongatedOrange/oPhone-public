package com.elongatedorange.ophone.core.games.bounce;

import com.elongatedorange.ophone.core.games.SoloGame;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Random;

public final class BounceGame implements SoloGame {
    public static final double WIDTH = 8;
    public static final double GRAVITY = 0.04;
    public static final double SLIME_SPEED = 0.56;
    public static final double HONEY_SPEED = 0.396;
    public static final double LAUNCH_SPEED = 0.97;
    public static final double STEER_SPEED = 0.3;
    public static final double FIGURE_H = 1.6, FOOT = 0.2;
    public static final double CAMERA_LEAD = 7;
    public static final double START_ABOVE_BOTTOM = 2;
    public static final double VIEW_H = 17.4;
    public static final int MAX_SCORE = 500_000;

    public static final double SLIME_REACH = 3.2, HONEY_REACH = 1.3;
    public static final double HONEY_SPAN = 2.5;
    public static final double EASY_START = 12;
    public static final double RAMP_HEIGHT = 600;

    public enum Kind { SLIME, HONEY, ICE, MOVING, LAUNCH }

    public record Bounce(Kind kind, double x, double top, int tick) {}

    public static final class Block {
        private final Kind kind;
        private final double top, halfWidth, lo, hi;
        private double x, vx;
        private int bouncedAt = Integer.MIN_VALUE;

        private Block(Kind kind, double x, double top, double halfWidth, double lo, double hi, double vx) {
            this.kind = kind;
            this.x = x;
            this.top = top;
            this.halfWidth = halfWidth;
            this.lo = lo;
            this.hi = hi;
            this.vx = vx;
        }

        static Block fixed(Kind kind, double x, double top) {
            return new Block(kind, x, top, 0.8, x, x, 0);
        }

        static Block moving(double x, double top, double lo, double hi, double vx) {
            return new Block(Kind.MOVING, x, top, 0.8, lo, hi, vx);
        }

        public Kind kind() { return kind; }

        public double x() { return x; }

        public double top() { return top; }

        public double halfWidth() { return halfWidth; }

        public double vx() { return vx; }

        public double lo() { return lo; }

        public double hi() { return hi; }

        public int bouncedAt() { return bouncedAt; }

        private void move() {
            if (vx == 0) return;
            x += vx;
            if (x >= hi) {
                x = hi;
                vx = -Math.abs(vx);
            } else if (x <= lo) {
                x = lo;
                vx = Math.abs(vx);
            }
        }

        @Override
        public String toString() {
            return kind + "@" + x + "," + top + "/" + halfWidth + (vx == 0 ? "" : " " + lo + ".." + hi + " by " + vx);
        }
    }

    private final Generator generator;
    private final List<Block> blocks = new ArrayList<>();
    private double x = WIDTH / 2, y, vy = SLIME_SPEED;
    private double highest;
    private double cameraBottom = -START_ABOVE_BOTTOM;
    private int steerDir;
    private boolean steerToPlace;
    private double steerPlace;
    private int ticks, bounces;
    private Bounce lastBounce;
    private boolean over;

    public BounceGame(long seed) {
        this.generator = new Generator(seed);
        blocks.add(new Block(Kind.SLIME, WIDTH / 2, 0, WIDTH / 2, WIDTH / 2, WIDTH / 2, 0));
        build();
    }

    BounceGame(List<Block> fixed) {
        this.generator = null;
        blocks.addAll(fixed);
        blocks.sort((a, b) -> Double.compare(a.top, b.top));
    }

    public void steer(int dir) {
        steerToPlace = false;
        steerDir = Integer.signum(dir);
    }

    public void steerTo(double x) {
        steerToPlace = true;
        steerPlace = Math.max(0, Math.min(WIDTH, x));
    }

    public double x() { return x; }

    public double y() { return y; }

    public double vy() { return vy; }

    public double height() { return highest; }

    public double cameraBottom() { return cameraBottom; }

    public int ticks() { return ticks; }

    public int bounces() { return bounces; }

    public Bounce lastBounce() { return lastBounce; }

    public List<Block> blocks() { return Collections.unmodifiableList(blocks); }

    @Override public boolean over() { return over; }

    @Override
    public int score() {
        return (int) Math.min(MAX_SCORE, Math.floor(highest + 1e-9));
    }

    @Override
    public void tick() {
        if (over) return;
        ticks++;
        for (Block b : blocks) b.move();

        if (steerToPlace) {
            double d = steerPlace - x;
            x += Math.max(-STEER_SPEED, Math.min(STEER_SPEED, d));
        } else {
            x += steerDir * STEER_SPEED;
        }
        x = wrap(x);

        vy -= GRAVITY;
        double from = y;
        y += vy;
        if (vy < 0) land(from);

        if (y > highest) highest = y;
        cameraBottom = Math.max(cameraBottom, highest - CAMERA_LEAD);
        while (!blocks.isEmpty() && blocks.get(0).top < cameraBottom - 1) blocks.remove(0);
        build();
        if (y + FIGURE_H < cameraBottom) over = true;
    }

    private void land(double from) {
        Block hit = null;
        for (Block b : blocks) {
            if (b.top > from) break;
            if (b.top >= y && Math.abs(wrappedDelta(x, b.x)) <= b.halfWidth + FOOT) hit = b;
        }
        if (hit == null) return;
        y = hit.top;
        vy = switch (hit.kind) {
            case HONEY -> HONEY_SPEED;
            case LAUNCH -> LAUNCH_SPEED;
            default -> SLIME_SPEED;
        };
        hit.bouncedAt = ticks;
        bounces++;
        lastBounce = new Bounce(hit.kind, hit.x, hit.top, ticks);
        if (hit.kind == Kind.ICE) blocks.remove(hit);
    }

    private void build() {
        if (generator == null) return;
        while (generator.top() < cameraBottom + VIEW_H + 4) blocks.addAll(generator.next());
    }

    void launchNow() { vy = LAUNCH_SPEED; }

    void liftTo(double height) {
        y = height;
        vy = 0;
        highest = Math.max(highest, y);
        cameraBottom = Math.max(cameraBottom, highest - CAMERA_LEAD);
    }

    static double wrap(double x) {
        double w = x % WIDTH;
        return w < 0 ? w + WIDTH : w;
    }

    public static double wrappedDelta(double a, double b) {
        double d = wrap(a - b);
        return d > WIDTH / 2 ? d - WIDTH : d;
    }

    public static double apex(double speed) {
        double v = speed, h = 0;
        while (v - GRAVITY > 0) {
            v -= GRAVITY;
            h += v;
        }
        return h;
    }

    public static int airTicks(double speed, double rise) {
        double v = speed, h = 0;
        int last = 0;
        for (int n = 1; n < 1000 && h > -1; n++) {
            v -= GRAVITY;
            h += v;
            if (h >= rise) last = n;
        }
        return last;
    }

    static final class Generator {
        private final Random random;
        private Block last = null;
        private double lastTop = 0, lastX = WIDTH / 2;

        Generator(long seed) {
            this.random = new Random(seed);
        }

        double top() { return lastTop; }

        List<Block> next() {
            double t = Math.min(1, lastTop / RAMP_HEIGHT);
            boolean fromHoney = last != null && last.kind == Kind.HONEY;
            double least = lerp(1.2, 2.2, t), most = lerp(2.0, SLIME_REACH, t), span = WIDTH / 2;
            if (fromHoney) {
                least = 1.0;
                most = HONEY_REACH;
                span = HONEY_SPAN;
            }
            double gap = least + random.nextDouble() * (most - least);
            double top = lastTop + gap;
            double halfWidth = lerp(0.85, 0.65, t);
            double x = wrap(lastX + (random.nextDouble() * 2 - 1) * span);
            Kind kind = kind(top, t, fromHoney);

            List<Block> made = new ArrayList<>(2);
            Block block;
            if (kind == Kind.MOVING) {
                double range = 1.0 + random.nextDouble();
                double mid = Math.max(halfWidth + range, Math.min(WIDTH - halfWidth - range, x));
                double speed = lerp(0.04, 0.09, t) * (random.nextBoolean() ? 1 : -1);
                double start = mid + (random.nextDouble() * 2 - 1) * range;
                block = new Block(kind, start, top, halfWidth, mid - range, mid + range, speed);
                lastX = mid;
            } else {
                block = new Block(kind, x, top, halfWidth, x, x, 0);
                lastX = x;
                if (gap >= 1.5 && random.nextDouble() < lerp(0.55, 0.15, t)) {
                    double spareTop = lastTop + gap * (0.45 + 0.4 * random.nextDouble());
                    Kind spare = spareTop > EASY_START && random.nextDouble() < lerp(0.25, 0.6, t) ? Kind.ICE : Kind.SLIME;
                    double spareX = wrap(x + WIDTH / 2 + (random.nextDouble() * 2 - 1) * 1.2);
                    made.add(new Block(spare, spareX, spareTop, halfWidth, spareX, spareX, 0));
                }
            }
            made.add(block);
            last = block;
            lastTop = top;
            return made;
        }

        private Kind kind(double top, double t, boolean fromHoney) {
            if (top <= EASY_START) return Kind.SLIME;
            double r = random.nextDouble();
            if (top > 25 && (last == null || last.kind != Kind.LAUNCH) && (r -= 0.035) < 0) return Kind.LAUNCH;
            if ((r -= lerp(0.05, 0.26, t)) < 0) return Kind.ICE;
            if (!fromHoney && (r -= lerp(0.06, 0.26, t)) < 0) return Kind.MOVING;
            if (!fromHoney && (r -= lerp(0.10, 0.14, t)) < 0) return Kind.HONEY;
            return Kind.SLIME;
        }

        private static double lerp(double a, double b, double t) {
            return a + (b - a) * t;
        }
    }

    public static int pilot(BounceGame g) {
        Block best = null;
        for (Block b : g.blocks) {
            int n = g.ticksUntilDownTo(b.top);
            if (n < 0) continue;
            double away = Math.abs(wrappedDelta(b.x, g.x)) - b.halfWidth * 0.5;
            if (away <= STEER_SPEED * (n - 1) && (best == null || b.top > best.top)) best = b;
        }
        if (best == null) return 0;
        double d = wrappedDelta(best.x, g.x);
        return Math.abs(d) < STEER_SPEED / 2 ? 0 : d > 0 ? 1 : -1;
    }

    public static int dodge(BounceGame g) {
        Block next = null;
        int soonest = Integer.MAX_VALUE;
        for (Block b : g.blocks) {
            int n = g.ticksUntilDownTo(b.top);
            if (n < 0 || n >= soonest) continue;
            if (Math.abs(wrappedDelta(b.x, g.x)) > b.halfWidth + FOOT + STEER_SPEED * n + 0.5) continue;
            if (b.halfWidth >= WIDTH / 2) continue;
            next = b;
            soonest = n;
        }
        if (next == null) return 0;
        return wrappedDelta(g.x, next.x) >= 0 ? 1 : -1;
    }

    private int ticksUntilDownTo(double top) {
        double v = vy, h = y;
        for (int n = 1; n < 400; n++) {
            v -= GRAVITY;
            double from = h;
            h += v;
            if (v < 0) {
                if (from < top) return -1;
                if (h <= top) return n;
            }
        }
        return -1;
    }
}
