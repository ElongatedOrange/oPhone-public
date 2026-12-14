package com.elongatedorange.ophone.core.games.dash;

import static com.elongatedorange.ophone.core.games.dash.DashGame.CAR_LENGTH;
import static com.elongatedorange.ophone.core.games.dash.DashGame.LANES;
import static com.elongatedorange.ophone.core.games.dash.DashGame.MIN_ROW_GAP;
import static com.elongatedorange.ophone.core.games.dash.DashGame.RAMP_LENGTH;
import static com.elongatedorange.ophone.core.games.dash.DashGame.ROOF_Y;
import static com.elongatedorange.ophone.core.games.dash.DashGame.VIEW_DISTANCE;

import com.elongatedorange.ophone.core.games.dash.DashGame.Kind;
import com.elongatedorange.ophone.core.games.dash.DashGame.Obstacle;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Random;

final class DashGenerator {
    static final float FIRST_ROW = 30f;
    static final float ROW_GAP_SPREAD = 8f;
    static final int LINE_DIAMONDS = 5;
    static final float DIAMOND_SPACING = 2f;
    private static final int TRIES = 20;
    static final float POWER_FROM = 100f;
    static final int POWER_PERCENT = 4;
    private static final long POWER_SALT = 0x9E3779B97F4A7C15L;

    record Row(float z, List<Obstacle> obstacles) {}

    private record Piece(Kind kind, int cars, boolean ramp, boolean rolling) {
        static final Piece NOTHING = new Piece(null, 0, false, false);
        static final Piece LINE = new Piece(Kind.DIAMOND, 0, false, false);

        boolean open() { return kind != Kind.MINECART && !(kind == Kind.TRAIN && !ramp); }
    }

    private final Random rng;
    private final Random powerRng;
    private final DashWorld world;
    private boolean[] prevOpen = {false, true, false};
    private float nextZ = FIRST_ROW;

    DashGenerator(long seed) {
        this(seed, new DashWorld(seed));
    }

    DashGenerator(long seed, DashWorld world) {
        this(seed, true, world);
    }

    DashGenerator(long seed, boolean powerUps) {
        this(seed, powerUps, new DashWorld(seed));
    }

    private DashGenerator(long seed, boolean powerUps, DashWorld world) {
        this.rng = new Random(seed);
        this.powerRng = powerUps ? new Random(seed ^ POWER_SALT) : null;
        this.world = Objects.requireNonNull(world, "world");
    }

    float peekZ() { return nextZ; }

    Row next() {
        float z = nextZ;
        Piece[] lanes = draw();
        List<Obstacle> obstacles = new ArrayList<>();
        powerUp(z, lanes, obstacles);
        float farEnd = z;
        for (int l = 0; l < LANES; l++) {
            Piece p = lanes[l];
            if (p.kind() == null) continue;
            switch (p.kind()) {
                case DIAMOND -> {
                    for (int k = 0; k < LINE_DIAMONDS; k++) obstacles.add(Obstacle.diamond(l, z + k * DIAMOND_SPACING, 0f));
                }
                case TRAIN -> {
                    Obstacle train = Obstacle.train(l, z, p.cars(), p.ramp(), p.rolling());
                    obstacles.add(train);
                    farEnd = Math.max(farEnd, farEnd(train));
                    if (p.ramp() && rng.nextBoolean()) {
                        float cars = z + RAMP_LENGTH;
                        for (float d = DIAMOND_SPACING / 2; d < p.cars() * CAR_LENGTH; d += DIAMOND_SPACING) {
                            obstacles.add(Obstacle.diamond(l, cars + d, ROOF_Y));
                        }
                    }
                }
                default -> obstacles.add(Obstacle.of(p.kind(), l, z));
            }
        }
        nextZ = farEnd + MIN_ROW_GAP + rng.nextFloat() * ROW_GAP_SPREAD;
        return new Row(z, List.copyOf(obstacles));
    }

    private void powerUp(float z, Piece[] lanes, List<Obstacle> obstacles) {
        if (powerRng == null || z < POWER_FROM || powerRng.nextInt(100) >= POWER_PERCENT) return;
        List<Integer> empty = new ArrayList<>();
        for (int l = 0; l < LANES; l++) if (lanes[l].kind() == null) empty.add(l);
        if (empty.isEmpty()) return;
        int lane = empty.get(powerRng.nextInt(empty.size()));
        PowerUp kind = PowerUp.values()[powerRng.nextInt(PowerUp.values().length)];
        if (kind == PowerUp.ELYTRA && coverWithinReach(z)) return;
        obstacles.add(Obstacle.powerUp(lane, z, kind));
    }

    private boolean coverWithinReach(float z) {
        for (DashWorld.SetPiece p : world.setPieces(z, Math.nextUp(z + DashWorld.ELYTRA_REACH))) {
            if (p.cover() != Float.POSITIVE_INFINITY) return true;
        }
        return false;
    }

    private Piece[] draw() {
        for (int t = 0; t < TRIES; t++) {
            Piece[] lanes = new Piece[LANES];
            int rolling = 0;
            for (int l = 0; l < LANES; l++) {
                lanes[l] = pick();
                if (lanes[l].rolling()) rolling++;
            }
            boolean[] open = new boolean[LANES];
            for (int l = 0; l < LANES; l++) open[l] = lanes[l].open();
            if (rolling <= 1 && reachable(prevOpen, open)) {
                prevOpen = open;
                return lanes;
            }
        }
        prevOpen = new boolean[] {true, true, true};
        return new Piece[] {Piece.NOTHING, Piece.LINE, Piece.NOTHING};
    }

    private Piece pick() {
        int r = rng.nextInt(100);
        if (r < 30) return Piece.NOTHING;
        if (r < 52) return new Piece(Kind.MINECART, 0, false, false);
        if (r < 62) return new Piece(Kind.LOW_BEAM, 0, false, false);
        if (r < 72) return new Piece(Kind.GAP, 0, false, false);
        if (r < 85) return Piece.LINE;
        int cars = 1 + rng.nextInt(4);
        int kind = rng.nextInt(10);
        return new Piece(Kind.TRAIN, cars, kind < 6, kind == 9);
    }

    private static float farEnd(Obstacle train) {
        return train.z() + train.roll() * VIEW_DISTANCE / (1 + train.roll()) + train.length();
    }

    private static boolean reachable(boolean[] before, boolean[] now) {
        boolean any = false;
        for (boolean o : now) any |= o;
        if (!any) return false;
        for (int from = 0; from < LANES; from++) {
            if (!before[from]) continue;
            boolean ok = false;
            for (int to = Math.max(0, from - 1); to <= Math.min(LANES - 1, from + 1); to++) ok |= now[to];
            if (!ok) return false;
        }
        return true;
    }
}
