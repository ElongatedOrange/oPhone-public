package com.elongatedorange.ophone.core.games.crossing;

import com.elongatedorange.ophone.core.games.SoloGame;
import com.elongatedorange.ophone.protocol.Game;
import com.elongatedorange.ophone.protocol.ScoreRules;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Random;
import java.util.function.IntFunction;

public final class CrossingGame implements SoloGame {
    public static final int COLUMNS = 9;
    public static final int START_COLUMN = 4;
    public static final int HOP_TICKS = 4;
    public static final int FOX_TICKS = 160;
    public static final int BACK_ROWS = 3;
    public static final int MAX_SCORE = ScoreRules.maxScore(Game.CROSSING);
    public static final int MAX_HAZARDS = 4;
    public static final int START_ROWS = 3;
    public static final int RAMP_ROWS = 240;

    public static final double LOOP = 14, MARGIN = 4;
    public static final double HEN_HALF = 0.35;
    public static final double RAFT_EDGE = 0.2;
    public static final double CART_LENGTH = 1.3, MIN_CART_GAP = 3.0, MAX_CART_SPEED = 0.15;
    public static final double MAX_RAFT_SPEED = 0.11, MIN_RAFT_SPEED = 0.035, MIN_RAFT_LENGTH = 2.0, MAX_RAFT_GAP = 3.3;
    public static final int MIN_OPEN = 5, MIN_PADS = 3;

    public enum Dir { FORWARD, BACK, LEFT, RIGHT }

    public enum Kind { GRASS, TRACK, RAFTS, PADS }

    public enum End { NONE, CART, WATER, SWEPT, FOX, WON }

    public static final class Row {
        private static final int ALL = (1 << COLUMNS) - 1;
        private static final double[] NONE = {};

        private final Kind kind;
        private final int open;
        private final double velocity;
        private final double[] starts;
        private final double[] lengths;

        private Row(Kind kind, int open, double velocity, double[] starts, double[] lengths) {
            this.kind = kind;
            this.open = open & ALL;
            this.velocity = velocity;
            this.starts = starts;
            this.lengths = lengths;
        }

        public static Row grass(int open) { return new Row(Kind.GRASS, open, 0, NONE, NONE); }

        public static Row meadow() { return grass(ALL); }

        public static Row pads(int pads) { return new Row(Kind.PADS, pads, 0, NONE, NONE); }

        public static Row track(double velocity, double... lefts) {
            double[] lengths = new double[lefts.length];
            java.util.Arrays.fill(lengths, CART_LENGTH);
            return movers(Kind.TRACK, velocity, lefts, lengths);
        }

        public static Row rafts(double velocity, double[] lefts, double[] lengths) {
            return movers(Kind.RAFTS, velocity, lefts, lengths);
        }

        private static Row movers(Kind kind, double velocity, double[] lefts, double[] lengths) {
            if (lefts.length != lengths.length) throw new IllegalArgumentException("lefts and lengths differ");
            double[] starts = new double[lefts.length];
            for (int i = 0; i < lefts.length; i++) {
                if (lengths[i] <= 0 || lengths[i] > MARGIN) throw new IllegalArgumentException("length " + lengths[i]);
                starts[i] = lefts[i] + MARGIN;
            }
            return new Row(kind, ALL, velocity, starts, lengths.clone());
        }

        public Kind kind() { return kind; }

        public boolean open(int column) { return column >= 0 && column < COLUMNS && (open >> column & 1) == 1; }

        public int openMask() { return open; }

        public double velocity() { return velocity; }

        public int movers() { return starts.length; }

        public double length(int mover) { return lengths[mover]; }

        public double left(int mover, long tick) {
            double p = (starts[mover] + velocity * tick) % LOOP;
            if (p < 0) p += LOOP;
            return p - MARGIN;
        }

        public boolean hits(double x, long tick) {
            for (int i = 0; i < starts.length; i++) {
                double left = left(i, tick);
                if (left < x + HEN_HALF && left + lengths[i] > x - HEN_HALF) return true;
            }
            return false;
        }

        public boolean carries(double x, long tick) {
            for (int i = 0; i < starts.length; i++) {
                double left = left(i, tick);
                if (x >= left - RAFT_EDGE && x <= left + lengths[i] + RAFT_EDGE) return true;
            }
            return false;
        }
    }

    public record Hen(int row, double x, int rest, End end) {
        public int column() { return (int) Math.floor(x); }
    }

    public static Hen advance(Hen hen, Dir hop, long tick, IntFunction<Row> rows, int lowestRow) {
        int rest = Math.max(0, hen.rest - 1);
        int row = hen.row;
        double x = hen.x;
        Row on = rows.apply(row);
        if (on.kind == Kind.RAFTS) {
            x += on.velocity;
            if (x <= 0 || x >= COLUMNS) return new Hen(row, x, rest, End.SWEPT);
        }
        if (rest == 0 && hop != null) {
            int toRow = row + (hop == Dir.FORWARD ? 1 : hop == Dir.BACK ? -1 : 0);
            double toX = x + (hop == Dir.LEFT ? -1 : hop == Dir.RIGHT ? 1 : 0);
            if (toRow >= lowestRow && toX > 0 && toX < COLUMNS) {
                Row to = rows.apply(toRow);
                if (to.kind != Kind.RAFTS) toX = Math.floor(toX) + 0.5;
                if (to.kind != Kind.GRASS || to.open((int) toX)) {
                    row = toRow;
                    x = toX;
                    rest = HOP_TICKS;
                    on = to;
                }
            }
        }
        End end = switch (on.kind) {
            case TRACK -> on.hits(x, tick) ? End.CART : End.NONE;
            case RAFTS -> on.carries(x, tick) ? End.NONE : End.WATER;
            case PADS -> on.open((int) x) ? End.NONE : End.WATER;
            case GRASS -> End.NONE;
        };
        return new Hen(row, x, rest, end);
    }

    public static final class Generator {
        private final Random random;
        private int index;
        private int hazardsLeft;
        private int grassLeft = START_ROWS;
        private int stillBelow = Row.ALL;
        private Kind last = Kind.GRASS;
        private double lastVelocity;

        public Generator(long seed) {
            this.random = new Random(seed);
        }

        public Row next() {
            int i = index++;
            double hard = Math.min(1.0, (double) i / RAMP_ROWS);
            Row row;
            if (i < START_ROWS) {
                grassLeft--;
                row = Row.meadow();
            } else {
                if (grassLeft == 0 && hazardsLeft == 0) {
                    hazardsLeft = 1 + random.nextInt(2 + (int) Math.round(2 * hard));
                    grassLeft = random.nextDouble() < 0.6 - 0.4 * hard ? 2 : 1;
                }
                if (hazardsLeft > 0) {
                    hazardsLeft--;
                    row = hazard(hard);
                } else {
                    grassLeft--;
                    row = grass(hard);
                }
            }
            last = row.kind;
            lastVelocity = row.velocity;
            if (row.kind == Kind.GRASS || row.kind == Kind.PADS) stillBelow = row.open;
            return row;
        }

        private Row grass(double hard) {
            int rocks = random.nextInt(2 + (int) Math.round(3 * hard));
            int open = Row.ALL;
            for (int n = 0; n < rocks; n++) open &= ~(1 << random.nextInt(COLUMNS));
            return Row.grass(reachable(open));
        }

        private Row hazard(double hard) {
            double pick = random.nextDouble();
            if (pick < 0.45) return track(hard);
            if (pick < 0.8 || last == Kind.PADS) return rafts(hard);
            int count = 5 - (int) Math.round(2 * hard) + random.nextInt(2);
            int pads = 0;
            while (Integer.bitCount(pads) < count) pads |= 1 << random.nextInt(COLUMNS);
            return Row.pads(reachable(pads));
        }

        private int reachable(int open) {
            for (int from = 0; from < COLUMNS; from++) {
                if ((stillBelow >> from & 1) == 0) continue;
                int to = from;
                while (to + 1 < COLUMNS && (stillBelow >> (to + 1) & 1) == 1) to++;
                int stretch = ((1 << (to - from + 1)) - 1) << from;
                int choice = from + random.nextInt(to - from + 1);
                if ((open & stretch) == 0) open |= 1 << choice;
                from = to;
            }
            return open;
        }

        private double way(Kind kind) {
            double any = random.nextBoolean() ? 1 : -1;
            return last == kind ? -Math.signum(lastVelocity) : any;
        }

        private Row track(double hard) {
            int carts = 2 + (random.nextDouble() < 0.25 + 0.4 * hard ? 1 : 0);
            double speed = Math.min(MAX_CART_SPEED, (0.07 + 0.06 * hard) * (0.8 + 0.45 * random.nextDouble()));
            double slot = LOOP / carts;
            double[] lefts = new double[carts], lengths = new double[carts];
            double play = Math.min(1.5, slot - CART_LENGTH - MIN_CART_GAP);
            for (int n = 0; n < carts; n++) {
                lefts[n] = n * slot + play * random.nextDouble();
                lengths[n] = CART_LENGTH;
            }
            double turn = random.nextDouble() * LOOP;
            for (int n = 0; n < carts; n++) lefts[n] += turn;
            return Row.movers(Kind.TRACK, way(Kind.TRACK) * speed, lefts, lengths);
        }

        private Row rafts(double hard) {
            int rafts = 3;
            double speed = Math.min(MAX_RAFT_SPEED,
                    Math.max(MIN_RAFT_SPEED, (0.045 + 0.045 * hard) * (0.85 + 0.35 * random.nextDouble())));
            double slot = LOOP / rafts;
            double[] lefts = new double[rafts], lengths = new double[rafts];
            for (int n = 0; n < rafts; n++) {
                lengths[n] = MIN_RAFT_LENGTH + 1.2 * (1 - hard) + 0.6 * random.nextDouble();
                double play = Math.min(0.5, slot - lengths[n] - 0.8);
                lefts[n] = n * slot + play * random.nextDouble();
            }
            double turn = random.nextDouble() * LOOP;
            for (int n = 0; n < rafts; n++) lefts[n] += turn;
            return Row.movers(Kind.RAFTS, way(Kind.RAFTS) * speed, lefts, lengths);
        }
    }

    private final IntFunction<Row> rows;
    private Hen hen = new Hen(0, START_COLUMN + 0.5, 0, End.NONE);
    private Dir asked;
    private Dir facing = Dir.FORWARD;
    private long ticks;
    private int furthest;
    private int idle;
    private End end = End.NONE;
    private double hopDx, drift;
    private int hopRows;

    public CrossingGame(long seed) {
        Generator generator = new Generator(seed);
        List<Row> dealt = new ArrayList<>();
        this.rows = i -> {
            while (dealt.size() <= i) dealt.add(generator.next());
            return dealt.get(i);
        };
    }

    CrossingGame(IntFunction<Row> course) {
        this.rows = Objects.requireNonNull(course, "course");
    }

    public void hop(Dir dir) {
        if (end == End.NONE) asked = Objects.requireNonNull(dir, "dir");
    }

    @Override
    public void tick() {
        if (end != End.NONE) return;
        ticks++;
        Hen before = hen;
        boolean free = before.rest <= 1;
        drift = rows.apply(before.row).kind == Kind.RAFTS ? rows.apply(before.row).velocity : 0;
        hen = advance(before, asked, ticks, rows, lowestRow());
        if (free) {
            if (asked != null && hen.rest == HOP_TICKS && hen.end != End.SWEPT) {
                facing = asked;
                hopDx = hen.x - (before.x + drift);
                hopRows = hen.row - before.row;
            }
            asked = null;
        }
        end = hen.end;
        if (hen.row > furthest) {
            furthest = hen.row;
            idle = 0;
        } else {
            idle++;
        }
        if (end == End.NONE && furthest >= MAX_SCORE) end = End.WON;
        if (end == End.NONE && idle >= FOX_TICKS) end = End.FOX;
    }

    @Override public boolean over() { return end != End.NONE; }

    @Override public int score() { return Math.min(furthest, MAX_SCORE); }

    public End end() { return end; }

    public Hen hen() { return hen; }

    public Row row(int index) { return rows.apply(index); }

    public long ticks() { return ticks; }

    public int furthest() { return furthest; }

    public int lowestRow() { return Math.max(0, furthest - BACK_ROWS); }

    public int idleTicks() { return idle; }

    public Dir facing() { return facing; }

    public int hopAge() { return HOP_TICKS - hen.rest; }

    public double hopDx() { return hopDx; }

    public int hopRows() { return hopRows; }

    public double drift() { return drift; }
}
