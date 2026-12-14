package com.elongatedorange.ophone.core.games.dash;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.elongatedorange.ophone.core.games.dash.DashGame.Event;
import com.elongatedorange.ophone.core.games.dash.DashGame.GameEvent;
import com.elongatedorange.ophone.core.games.dash.DashGame.Obstacle;
import com.elongatedorange.ophone.core.games.dash.DashTour.Stop;
import com.elongatedorange.ophone.core.games.dash.DashWorld.SetPiece;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import org.junit.jupiter.api.Test;

class DashTourTest {
    private record Reached(DashGame game, int ticks, List<Event> events) {}

    private static Reached reach(Stop stop) {
        DashGame game = DashTour.game(stop);
        List<Event> events = new ArrayList<>();
        int ticks = 0;
        while (!DashTour.due(stop, game)) {
            assertTrue(ticks < DashTour.MAX_TICKS, stop.shot() + " not reached: d=" + game.distance());
            assertFalse(game.over() || game.offering(), stop.shot() + " ended on the way at " + game.distance());
            DashTour.beforeTick(stop, game);
            game.tick();
            ticks++;
            for (GameEvent e : game.drainEvents()) events.add(e.event());
        }
        return new Reached(game, ticks, events);
    }

    @Test
    void everyBiomeAndSetPieceHasAStop() {
        Set<String> shots = new HashSet<>();
        for (Stop s : DashTour.stops()) assertTrue(shots.add(s.shot()), s.shot() + " twice");
        for (Biome b : Biome.values()) {
            assertTrue(shots.contains("dash-biome-" + b.name().toLowerCase(Locale.ROOT) + ".png"), b.name());
        }
        for (SetPiece.Kind k : SetPiece.Kind.values()) {
            assertTrue(shots.contains("dash-piece-" + k.name().toLowerCase(Locale.ROOT) + ".png"), k.name());
        }
        assertTrue(shots.contains(DashTour.PORTAL_IN_SHOT) && shots.contains(DashTour.STRIDER_SHOT));
        assertEquals(3, DashTour.stops().stream().filter(Stop::timed).count());
    }

    @Test
    void everyStopIsReachedAndShowsWhatItIsFor() {
        DashWorld world = new DashWorld(DashTour.SEED);
        for (Stop stop : DashTour.stops()) {
            Reached r = reach(stop);
            DashGame g = r.game();
            String at = stop.shot() + " at " + g.distance();
            assertTrue(g.chaserGap() > DashScene.CHASER_SHOWN || stop.start() == 0f, "the chaser is out of shot: " + at);
            if (stop.shot().startsWith("dash-biome-")) {
                assertEquals(stop.shot(), "dash-biome-" + g.biome().name().toLowerCase(Locale.ROOT) + ".png", at);
                assertTrue(r.events().contains(Event.BIOME), "entered on the way: " + at);
                assertTrue(g.distance() - world.regionAt(g.distance()).from() < DashTour.LEAD, at);
            }
            if (stop.shot().equals(DashTour.PORTAL_IN_SHOT)) {
                assertTrue(r.events().contains(Event.PORTAL), at);
                SetPiece in = world.setPieces(g.distance(), g.distance() + 0.01f).getFirst();
                assertEquals(SetPiece.Kind.PORTAL_IN, in.kind(), at);
            }
            if (stop.shot().equals(DashTour.STRIDER_SHOT)) {
                assertTrue(g.riding() && g.loadout().mount() == Mount.STRIDER && g.biome() == Biome.NETHER, at);
                assertEquals(0f, g.y(), 1e-4f, "walking on the lava: " + at);
            }
        }
    }

    @Test
    void theSteadyWindowPlaysAMinuteThroughVariedBiomes() {
        Stop steady = DashTour.steady();
        assertTrue(steady.timed());
        assertFalse(DashTour.stops().contains(steady), "not one of the photographed stops");
        assertTrue(DashTour.STEADY_TICKS >= 60 * 20, "a minute of play: " + DashTour.STEADY_TICKS);
        DashTour.app(steady);
        DashGame g = DashTour.game(steady);
        assertEquals(DashLoadout.FULL.levels(), g.loadout().levels());
        Set<Biome> biomes = new java.util.LinkedHashSet<>(List.of(g.biome()));
        int portals = 0, powers = 0, mounts = 0;
        for (int tick = 0; tick < DashTour.STEADY_TICKS; tick++) {
            DashTour.beforeTick(steady, g);
            g.tick();
            biomes.add(g.biome());
            for (GameEvent e : g.drainEvents()) {
                assertTrue(e.event() != Event.OFFER && e.event() != Event.THROWN && e.event() != Event.STUMBLE,
                        e + " at " + g.distance());
                if (e.event() == Event.PORTAL) portals++;
                if (e.event() == Event.POWER_START) powers++;
                if (e.event() == Event.MOUNT) mounts++;
            }
            assertFalse(g.over(), "ended at " + g.distance());
        }
        assertTrue(biomes.size() >= 3 && biomes.contains(Biome.NETHER), "biomes on the way: " + biomes);
        assertEquals(2, portals, "in and out of the Nether");
        assertTrue(g.distance() > g.world().firstExitPortalEnd(), "out of the Nether, faster: " + g.distance());
        assertTrue(mounts > 0, "rides " + mounts + " (power-ups taken " + powers + ")");
        assertTrue(g.distance() < steady.at(), "the window's end is past anywhere the run reaches");
    }

    @Test
    void aRunPickedUpPartWayHasTheSeedsOwnCourseAhead() {
        float start = 5000f;
        DashGame picked = new DashGame(DashTour.SEED, DashLoadout.FULL, start);
        assertEquals(start, picked.distance());
        assertEquals(DashGame.CHASE_FAR, picked.chaserGap());
        DashGenerator generator = new DashGenerator(DashTour.SEED, new DashWorld(DashTour.SEED));
        List<Obstacle> expected = new ArrayList<>();
        while (generator.peekZ() <= start + DashGame.VIEW_DISTANCE) {
            DashGenerator.Row row = generator.next();
            if (row.z() >= start + 15f) expected.addAll(row.obstacles());
        }
        List<String> seen = new ArrayList<>(), inView = new ArrayList<>();
        for (Obstacle o : picked.visible()) if (o.roll() == 0f) seen.add(key(o, o.z() + start));
        for (Obstacle o : expected) if (o.roll() == 0f && o.z() - start <= DashGame.VIEW_DISTANCE) inView.add(key(o, o.z()));
        assertFalse(inView.isEmpty());
        seen.sort(null);
        inView.sort(null);
        assertEquals(inView, seen);
    }

    private static String key(Obstacle o, float z) {
        return String.format(Locale.ROOT, "%s %d %.2f %.2f %.2f", o.kind(), o.lane(), z, o.length(), o.y());
    }

    @Test
    void aRunPickedUpAtTheStartIsTheSeedsRun() {
        DashGame a = new DashGame(DashTour.SEED, DashLoadout.FULL), b = new DashGame(DashTour.SEED, DashLoadout.FULL, 0f);
        for (int i = 0; i < 2000 && !a.over(); i++) {
            DashSteer.dodge(a);
            DashSteer.dodge(b);
            a.tick();
            b.tick();
            assertEquals(a.distance(), b.distance());
            assertEquals(a.lane(), b.lane());
            assertEquals(a.chaserGap(), b.chaserGap());
        }
        assertEquals(a.over(), b.over());
    }

    @Test
    void theDensestStretchHasAPortalOutInView() {
        DashWorld world = new DashWorld(DashTour.SEED);
        assertTrue(world.setPieces(DashTour.DENSEST_AT, DashTour.DENSEST_AT + DashScene.FOG_END).stream()
                .anyMatch(p -> p.kind() == SetPiece.Kind.PORTAL_OUT), "a PORTAL_OUT ahead of " + DashTour.DENSEST_AT);
        Stop densest = DashTour.stops().getLast();
        assertTrue(densest.timed() && densest.start() <= DashTour.DENSEST_AT && DashTour.DENSEST_AT <= densest.at(),
                densest.toString());
    }

    @Test
    void onlyTheToursOwnStopsMakeAnApp() {
        DashTour.app(DashTour.stops().getFirst());
        org.junit.jupiter.api.Assertions.assertThrows(IllegalArgumentException.class,
                () -> DashTour.app(new Stop("x.png", DashTour.SEED, 100f, 120f, Mount.PIG, false)));
    }

    @Test
    void thePropsAreAllThere() {
        assertEquals(DashScenery.Kind.values().length, DashTour.props().size());
        DashTour.props().values().forEach(models -> assertFalse(models.get(0).isEmpty() || models.get(1).isEmpty()));
    }
}
