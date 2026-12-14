package com.elongatedorange.ophone.core.games.dash;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.elongatedorange.ophone.core.games.dash.DashGame.Kind;
import com.elongatedorange.ophone.core.games.dash.DashGame.Obstacle;
import com.elongatedorange.ophone.core.games.dash.DashGenerator.Row;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import org.junit.jupiter.api.Test;

class DashGeneratorTest {
    private static final float EPS = 1e-3f;

    private static List<Row> rows(long seed, int count) {
        DashGenerator gen = new DashGenerator(seed);
        List<Row> rows = new ArrayList<>(count);
        for (int i = 0; i < count; i++) rows.add(gen.next());
        return rows;
    }

    private static boolean solid(Obstacle o) {
        return switch (o.kind()) {
            case MINECART, LOW_BEAM, GAP, TRAIN -> true;
            case DIAMOND, POWER_UP -> false;
        };
    }

    private static Obstacle[] pieces(Row row) {
        Obstacle[] pieces = new Obstacle[DashGame.LANES];
        for (Obstacle o : row.obstacles()) {
            if (solid(o)) {
                assertNull(pieces[o.lane()], "one piece a lane, row at " + row.z());
                pieces[o.lane()] = o;
            }
        }
        return pieces;
    }

    private static boolean[] open(Row row) {
        boolean[] open = new boolean[DashGame.LANES];
        Obstacle[] pieces = pieces(row);
        for (int l = 0; l < DashGame.LANES; l++) {
            Obstacle p = pieces[l];
            open[l] = p == null || !(p.kind() == Kind.MINECART || p.kind() == Kind.TRAIN && !p.ramp());
        }
        return open;
    }

    private static float farEnd(Obstacle train) {
        float roll = train.roll() * DashGame.VIEW_DISTANCE / (1 + train.roll());
        return train.z() + roll + train.length();
    }

    @Test
    void everyRowHasAnOpenLaneAndIsReachable() {
        for (long seed = 0; seed < 50; seed++) {
            boolean[] prev = {false, true, false};
            for (Row row : rows(seed, 10_000)) {
                boolean[] next = open(row);
                assertTrue(next[0] || next[1] || next[2], "seed " + seed + ": row at " + row.z() + " is closed");
                for (int from = 0; from < DashGame.LANES; from++) {
                    if (!prev[from]) continue;
                    boolean reachable = false;
                    for (int to = Math.max(0, from - 1); to <= Math.min(2, from + 1); to++) reachable |= next[to];
                    assertTrue(reachable, "seed " + seed + ": lane " + from + " cannot reach row at " + row.z());
                }
                prev = next;
            }
        }
    }

    @Test
    void nothingSolidStartsBesideATrain() {
        int trains = 0;
        for (long seed = 0; seed < 50; seed++) {
            List<Row> rows = rows(seed, 2_000);
            for (int i = 0; i < rows.size(); i++) {
                for (Obstacle t : rows.get(i).obstacles()) {
                    if (t.kind() != Kind.TRAIN) continue;
                    trains++;
                    for (int j = Math.max(0, i - 2); j < Math.min(rows.size(), i + 3); j++) {
                        for (Obstacle o : rows.get(j).obstacles()) {
                            if (o == t || !solid(o)) continue;
                            float start = o.kind() == Kind.MINECART ? o.z() - DashGame.MINECART_HALF_LENGTH : o.z();
                            assertFalse(start > t.z() && start <= t.z() + t.length(),
                                    "seed " + seed + ": " + o + " starts beside " + t);
                        }
                    }
                }
            }
        }
        assertTrue(trains > 10_000, "trains to check: " + trains);
    }

    @Test
    void rowsClearTheLongestTrainByMinRowGap() {
        for (long seed = 0; seed < 50; seed++) {
            List<Row> rows = rows(seed, 2_000);
            assertEquals(DashGenerator.FIRST_ROW, rows.get(0).z());
            assertTrue(rows.get(0).z() >= DashGame.MIN_ROW_GAP);
            for (int i = 0; i + 1 < rows.size(); i++) {
                Row row = rows.get(i);
                float clear = row.z();
                for (Obstacle o : row.obstacles()) {
                    if (solid(o)) assertEquals(row.z(), o.z(), "a row's pieces start at its z");
                    if (o.kind() == Kind.TRAIN) clear = Math.max(clear, farEnd(o));
                }
                float gap = rows.get(i + 1).z() - clear;
                assertTrue(gap >= DashGame.MIN_ROW_GAP - EPS, "seed " + seed + ": row " + i + " is " + gap + " after its trains");
                assertTrue(gap < DashGame.MIN_ROW_GAP + 8f + EPS, "spread as today: " + gap);
            }
        }
    }

    @Test
    void atMostOneRollingTrainARow() {
        for (long seed = 0; seed < 50; seed++) {
            for (Row row : rows(seed, 2_000)) {
                long rolling = row.obstacles().stream().filter(o -> o.kind() == Kind.TRAIN && o.roll() > 0).count();
                assertTrue(rolling <= 1, "seed " + seed + ": row at " + row.z());
            }
        }
    }

    @Test
    void generatorUsesEveryKindAndBothTrainKinds() {
        Set<Kind> kinds = EnumSet.noneOf(Kind.class);
        Set<Integer> cars = new TreeSet<>();
        int ramped = 0, standing = 0, rolling = 0, roofDiamonds = 0;
        for (Row r : rows(7, 2_000)) {
            for (Obstacle o : r.obstacles()) {
                kinds.add(o.kind());
                if (o.kind() == Kind.TRAIN) {
                    if (o.ramp()) ramped++;
                    else if (o.roll() > 0) rolling++;
                    else standing++;
                    cars.add(Math.round((o.length() - (o.ramp() ? DashGame.RAMP_LENGTH : 0f)) / DashGame.CAR_LENGTH));
                }
                if (o.kind() == Kind.DIAMOND && o.y() == DashGame.ROOF_Y) roofDiamonds++;
            }
        }
        assertEquals(EnumSet.allOf(Kind.class), kinds, "every kind, power-ups included");
        assertEquals(Set.of(1, 2, 3, 4), cars);
        assertTrue(ramped > 0 && standing > 0 && rolling > 0, ramped + " ramped, " + standing + " standing, " + rolling + " rolling");
        assertTrue(ramped > standing && standing > rolling, "60% ramped, 30% standing, 10% rolling");
        assertTrue(roofDiamonds > 0);
    }

    @Test
    void diamondLinesRunAlongALaneAndOverRampedRoofs() {
        int ramped = 0, withRoofLine = 0, groundLines = 0;
        for (long seed = 0; seed < 20; seed++) {
            for (Row row : rows(seed, 1_000)) {
                Obstacle[] pieces = pieces(row);
                List<Obstacle> ground = new ArrayList<>(), roof = new ArrayList<>();
                for (Obstacle o : row.obstacles()) {
                    if (o.kind() != Kind.DIAMOND) continue;
                    (o.y() == 0f ? ground : roof).add(o);
                }
                for (int l = 0; l < DashGame.LANES; l++) {
                    int lane = l;
                    List<Obstacle> line = ground.stream().filter(o -> o.lane() == lane).toList();
                    if (!line.isEmpty()) {
                        groundLines++;
                        assertNull(pieces[l], "a diamond line is the lane's piece");
                        assertEquals(5, line.size());
                        for (int k = 0; k < 5; k++) assertEquals(row.z() + 2 * k, line.get(k).z(), EPS);
                    }
                    List<Obstacle> up = roof.stream().filter(o -> o.lane() == lane).toList();
                    Obstacle t = pieces[l];
                    if (t != null && t.kind() == Kind.TRAIN && t.ramp()) {
                        ramped++;
                        if (!up.isEmpty()) withRoofLine++;
                    }
                    if (up.isEmpty()) continue;
                    assertTrue(t != null && t.kind() == Kind.TRAIN && t.ramp(), "roof diamonds only over a ramped train");
                    float cars = t.z() + DashGame.RAMP_LENGTH, back = t.z() + t.length();
                    assertEquals(Math.round((back - cars) / 2), up.size(), "every 2 units along the cars");
                    for (int k = 0; k < up.size(); k++) {
                        assertEquals(cars + 1 + 2 * k, up.get(k).z(), EPS);
                        assertEquals(DashGame.ROOF_Y, up.get(k).y());
                    }
                }
            }
        }
        assertTrue(groundLines > 1_000);
        float half = (float) withRoofLine / ramped;
        assertTrue(half > 0.4f && half < 0.6f, "half the ramped trains have a roof line: " + half);
    }

    @Test
    void sameSeedSameCourse() {
        assertEquals(rows(42, 300), rows(42, 300));
        assertNotEquals(rows(42, 300), rows(43, 300));
        DashGame a = new DashGame(42), b = new DashGame(42);
        for (int i = 0; i < 2_000; i++) {
            a.tick();
            b.tick();
            assertEquals(a.visible(), b.visible());
            assertEquals(a.over(), b.over());
        }
    }

    @Test
    void gameShowsTheGeneratorsCourse() {
        DashGame g = new DashGame(5);
        Row first = new DashGenerator(5).next();
        List<Obstacle> seen = g.visible();
        for (Obstacle o : first.obstacles()) {
            assertTrue(seen.contains(o.at((float) o.front(0))), "the first row is visible at the start: " + o);
        }
    }

    @Test
    void powerUpsReplaceAnEmptyLaneFromOneHundredUnitsOn() {
        int eligible = 0, placed = 0;
        Map<PowerUp, Integer> kinds = new EnumMap<>(PowerUp.class);
        for (long seed = 0; seed < 50; seed++) {
            DashGenerator gen = new DashGenerator(seed, DashWorld.flat());
            for (int i = 0; i < 2_000; i++) {
                Row row = gen.next();
                List<Obstacle> powers = row.obstacles().stream().filter(o -> o.kind() == Kind.POWER_UP).toList();
                assertTrue(powers.size() <= 1, "at most one a row");
                boolean[] taken = new boolean[DashGame.LANES];
                for (Obstacle o : row.obstacles()) if (o.kind() != Kind.POWER_UP) taken[o.lane()] = true;
                boolean empty = !taken[0] || !taken[1] || !taken[2];
                if (row.z() >= DashGenerator.POWER_FROM && empty) eligible++;
                for (Obstacle p : powers) {
                    placed++;
                    kinds.merge(p.power(), 1, Integer::sum);
                    assertTrue(row.z() >= DashGenerator.POWER_FROM, "seed " + seed + ": not before 100 units: " + row.z());
                    assertTrue(p.power() != null);
                    assertEquals(row.z(), p.z(), "at the row's z");
                    assertEquals(0f, p.y(), "on the ground");
                    assertFalse(taken[p.lane()], "seed " + seed + ": in an empty lane: " + row);
                }
            }
        }
        float rate = (float) placed / eligible;
        assertTrue(rate > 0.035f && rate < 0.045f, "4% of the rows that have an empty lane: " + rate);
        assertEquals(EnumSet.allOf(PowerUp.class), kinds.keySet());
        for (int n : kinds.values()) assertTrue(n > placed * 0.2f && n < placed * 0.3f, "uniform: " + kinds);
    }

    @Test
    void powerUpsChangeNothingElseInTheCourse() {
        for (long seed = 0; seed < 50; seed++) {
            DashGenerator with = new DashGenerator(seed), without = new DashGenerator(seed, false);
            int powers = 0;
            for (int i = 0; i < 2_000; i++) {
                Row a = with.next(), b = without.next();
                List<Obstacle> rest = a.obstacles().stream().filter(o -> o.kind() != Kind.POWER_UP).toList();
                powers += a.obstacles().size() - rest.size();
                assertEquals(b, new Row(a.z(), rest), "seed " + seed + ", row " + i);
                assertTrue(b.obstacles().stream().noneMatch(o -> o.kind() == Kind.POWER_UP));
            }
            assertTrue(powers > 0, "seed " + seed);
        }
    }

    @Test
    void theElytraReachIsALandingAndTheLongestFlightAtTheHigherCap() {
        assertEquals(DashGame.LANDING_AHEAD + DashGame.MAX_SPEED_AFTER_NETHER * DashLoadout.FULL.duration(PowerUp.ELYTRA),
                DashWorld.ELYTRA_REACH, 0f);
        assertEquals(DashLoadout.MAX_LEVEL, DashLoadout.FULL.level(PowerUp.ELYTRA));
    }

    private static final float COVER_STEP = 0.05f;

    private static boolean coveredWithinReach(DashWorld world, float z) {
        float end = z + DashWorld.ELYTRA_REACH;
        for (int k = 0; z + k * COVER_STEP < end; k++) {
            if (world.coverAt(z + k * COVER_STEP) != Float.POSITIVE_INFINITY) return true;
        }
        return world.coverAt(end) != Float.POSITIVE_INFINITY;
    }

    @Test
    void noElytraBeforeACover() {
        int elytras = 0;
        for (long seed = 0; seed < 50; seed++) {
            DashWorld world = new DashWorld(seed);
            DashGenerator gen = new DashGenerator(seed, world);
            while (gen.peekZ() < 20_000f) {
                for (Obstacle o : gen.next().obstacles()) {
                    if (o.kind() != Kind.POWER_UP || o.power() != PowerUp.ELYTRA) continue;
                    elytras++;
                    assertFalse(coveredWithinReach(world, o.z()), "seed " + seed + ": an Elytra at " + o.z());
                }
            }
        }
        assertTrue(elytras > 100, "Elytras still come: " + elytras);
    }

    @Test
    void theCourseSolidsAreTheSameWithOrWithoutTheElytraRule() {
        int refused = 0;
        for (long seed = 0; seed < 50; seed++) {
            DashWorld world = new DashWorld(seed);
            DashGenerator ruled = new DashGenerator(seed, world), free = new DashGenerator(seed, DashWorld.flat());
            while (ruled.peekZ() < 20_000f) {
                Row a = ruled.next(), b = free.next();
                List<Obstacle> dropped = new ArrayList<>(b.obstacles());
                for (Obstacle o : a.obstacles()) assertTrue(dropped.remove(o), "seed " + seed + ": " + o + " in " + b);
                for (Obstacle o : dropped) {
                    assertEquals(PowerUp.ELYTRA, o.power(), "seed " + seed + ": only an Elytra is dropped: " + o);
                    assertTrue(coveredWithinReach(world, o.z()), "seed " + seed + ": dropped with no cover near " + o.z());
                    refused++;
                }
                assertEquals(b.z(), a.z());
            }
        }
        assertTrue(refused > 10, "the rule refuses some: " + refused);
    }
}
