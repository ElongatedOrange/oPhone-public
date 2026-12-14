package com.elongatedorange.ophone.core.games.dash;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.elongatedorange.ophone.core.games.dash.DashGame.End;
import com.elongatedorange.ophone.core.games.dash.DashGame.Event;
import com.elongatedorange.ophone.core.games.dash.DashGame.GameEvent;
import com.elongatedorange.ophone.core.games.dash.DashGame.Kind;
import com.elongatedorange.ophone.core.games.dash.DashGame.Obstacle;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class DashSteerTest {
    private static final int TEN_MINUTES = 12_000;

    private static DashGame course(float startDistance, Obstacle... obstacles) {
        return new DashGame(List.of(obstacles), startDistance);
    }

    private static boolean onRoof(DashGame g) {
        return g.surface() == DashGame.ROOF_Y && g.y() >= DashGame.ROOF_Y - 1e-4f;
    }

    private static List<Event> drive(DashGame g, int ticks) {
        List<Event> events = new ArrayList<>();
        for (int i = 0; i < ticks && !g.over(); i++) {
            DashSteer.steer(g);
            g.tick();
            for (GameEvent e : g.drainEvents()) events.add(e.event());
        }
        return events;
    }

    @Test
    void botSurvivesEveryCourse() {
        for (DashLoadout loadout : List.of(DashLoadout.STARTER, DashLoadout.FULL)) {
            String name = loadout == DashLoadout.STARTER ? "starter" : "full";
            Map<PowerUp, Integer> taken = new EnumMap<>(PowerUp.class);
            int flying = 0, fastSeeds = 0;
            for (long seed = 0; seed < 100; seed++) {
                DashGame g = new DashGame(seed, loadout);
                int fast = 0;
                for (int tick = 1; tick <= TEN_MINUTES; tick++) {
                    DashSteer.steer(g);
                    g.tick();
                    if (g.flight() > 0f) flying++;
                    if (g.speed() > DashGame.MAX_SPEED) fast++;
                    for (GameEvent e : g.drainEvents()) {
                        assertTrue(e.event() != Event.STUMBLE && e.event() != Event.THROWN && e.event() != Event.OFFER,
                                name + ", seed " + seed + ": " + e.event() + " at " + g.distance());
                        if (e.event() == Event.POWER_START) taken.merge(e.power(), 1, Integer::sum);
                    }
                    assertEquals(End.NONE, g.end(),
                            name + ", seed " + seed + ": " + g.end() + " at " + g.distance() + ", tick " + tick);
                }
                if (fast >= 2_000) fastSeeds++;
            }
            assertTrue(fastSeeds >= 20, name + ": seeds with 2,000 ticks above MAX_SPEED: " + fastSeeds);
            assertEquals(EnumSet.allOf(PowerUp.class), taken.keySet(), name + ": it takes every kind: " + taken);
            for (int n : taken.values()) assertTrue(n > 100, name + ": power-ups taken: " + taken);
            assertTrue(flying > 0, name);
        }
    }

    @Test
    void botWithFullLoadoutRidesAndSurvives() {
        for (long seed = 0; seed < 20; seed++) {
            Mount mount = Mount.values()[(int) (seed % Mount.values().length)];
            DashLoadout full = DashLoadout.FULL;
            DashGame g = new DashGame(seed, new DashLoadout(full.levels(), full.saddles(), full.totems(), mount, full.chaser()));
            int rides = 0, ridden = 0;
            for (int tick = 1; tick <= TEN_MINUTES; tick++) {
                DashSteer.steer(g);
                if (g.riding()) ridden++;
                g.tick();
                for (GameEvent e : g.drainEvents()) {
                    if (e.event() == Event.MOUNT) rides++;
                    assertTrue(e.event() != Event.OFFER && e.event() != Event.THROWN && e.event() != Event.STUMBLE,
                            mount + ", seed " + seed + ": " + e);
                }
                assertFalse(g.over(), mount + ", seed " + seed + ": " + g.end() + " at " + g.distance());
            }
            assertEquals(full.saddles(), rides, mount + ", seed " + seed + ": every saddle used");
            assertEquals(0, g.saddlesLeft());
            assertTrue(ridden >= full.saddles() * DashGame.MOUNT_TICKS, mount + ", seed " + seed + ": " + ridden);
        }
    }

    @Test
    void itUsesASaddleAndAcceptsAnOffer() {
        DashGame g = new DashGame(List.of(Obstacle.of(Kind.MINECART, 1, 30f), Obstacle.of(Kind.MINECART, 0, 30f),
                Obstacle.of(Kind.MINECART, 2, 30f)), 0f, new DashLoadout(null, 1, 1, Mount.PIG, Chaser.ZOMBIE));
        List<Event> events = drive(g, 1);
        assertTrue(events.contains(Event.MOUNT), events.toString());
        events.addAll(drive(g, 200));
        assertFalse(g.over());
        assertTrue(g.distance() > 40f);
        assertTrue(events.contains(Event.THROWN), "nowhere to go: thrown " + events);

        DashGame offered = new DashGame(List.of(Obstacle.of(Kind.MINECART, 1, 30f), Obstacle.of(Kind.MINECART, 0, 30f),
                Obstacle.of(Kind.MINECART, 2, 30f)), 0f, new DashLoadout(null, 0, 1, Mount.PIG, Chaser.ZOMBIE));
        events = drive(offered, 200);
        assertFalse(offered.over());
        assertTrue(offered.distance() > 40f);
        assertTrue(events.containsAll(List.of(Event.OFFER, Event.TOTEM)), events.toString());
        assertEquals(0, offered.totemsLeft());
    }

    @Test
    void itTakesAPowerUpInTheNextLane() {
        DashGame g = course(0, Obstacle.powerUp(0, 20f, PowerUp.FORTUNE), Obstacle.diamond(2, 20f, 0f));
        drive(g, 80);
        assertFalse(g.over());
        assertTrue(g.powerTicks(PowerUp.FORTUNE) > 0, "taken");
    }

    @Test
    void inFlightItFollowsTheSkyTrail() {
        DashGame g = course(0, Obstacle.powerUp(1, 3f, PowerUp.ELYTRA), Obstacle.of(Kind.MINECART, 0, 3f),
                Obstacle.of(Kind.MINECART, 2, 3f));
        drive(g, 20);
        assertTrue(g.flight() > 0f, "taken");
        g.left();
        int trail = (int) g.visible().stream().filter(o -> o.y() == DashGame.FLIGHT_Y).count();
        assertTrue(trail > 10);
        List<Event> events = new ArrayList<>();
        while (g.flight() > 0f && !g.over()) events.addAll(drive(g, 1));
        assertFalse(g.over());
        assertTrue(g.diamonds() >= trail, "back on the trail for all of it: " + g.diamonds() + " of " + trail + " seen");
        assertTrue(g.visible().stream().noneMatch(o -> o.y() == DashGame.FLIGHT_Y), "the whole trail taken");
        assertTrue(events.contains(Event.LAND));
    }

    @Test
    void botRidesRampsAndRoofs() {
        int ticks = 0, onRoof = 0;
        for (long seed = 0; seed < 10; seed++) {
            DashGame g = new DashGame(seed);
            for (int tick = 0; tick < TEN_MINUTES; tick++) {
                DashSteer.steer(g);
                g.tick();
                ticks++;
                if (onRoof(g)) onRoof++;
            }
            assertFalse(g.over());
        }
        assertTrue(onRoof >= ticks * 0.05, "on a roof " + onRoof + " of " + ticks + " ticks");
    }

    @Test
    void itJumpsGapsAndSlidesUnderBeams() {
        DashGame g = course(0, Obstacle.of(Kind.GAP, 1, 10f), Obstacle.of(Kind.LOW_BEAM, 1, 30f),
                Obstacle.of(Kind.MINECART, 0, 10f), Obstacle.of(Kind.MINECART, 2, 10f),
                Obstacle.of(Kind.MINECART, 0, 30f), Obstacle.of(Kind.MINECART, 2, 30f));
        List<Event> events = drive(g, 200);
        assertFalse(g.over());
        assertTrue(g.distance() > 35f);
        assertEquals(1, g.lane());
        assertTrue(events.contains(Event.JUMP) && events.contains(Event.SLIDE), events.toString());
    }

    @Test
    void itWaitsBesideATrainRatherThanStumble() {
        DashGame g = course(0, Obstacle.train(0, 5f, 4, false, false),
                Obstacle.of(Kind.MINECART, 1, 40f), Obstacle.of(Kind.MINECART, 2, 40f));
        List<Event> events = drive(g, 200);
        assertFalse(g.over());
        assertTrue(g.distance() > 45f);
        assertEquals(0, g.lane());
        assertFalse(events.contains(Event.STUMBLE), events.toString());
    }

    @Test
    void itLeavesARollingTrainsLane() {
        DashGame g = course(0, Obstacle.train(1, 25f, 2, false, true));
        drive(g, 150);
        assertFalse(g.over());
        assertTrue(g.distance() > 30f);
        assertTrue(g.lane() != 1);
    }

    @Test
    void itRunsUpARampAndRidesTheRoof() {
        DashGame g = course(0, Obstacle.train(1, 10f, 3, true, false),
                Obstacle.of(Kind.MINECART, 0, 10f), Obstacle.of(Kind.MINECART, 2, 10f));
        int roof = 0;
        for (int i = 0; i < 100; i++) {
            DashSteer.steer(g);
            g.tick();
            if (onRoof(g)) roof++;
        }
        assertFalse(g.over());
        assertEquals(1, g.lane());
        assertTrue(roof * g.speed() > 3 * DashGame.CAR_LENGTH - 1, "rode the roof the whole way: " + roof + " ticks");
    }
}
