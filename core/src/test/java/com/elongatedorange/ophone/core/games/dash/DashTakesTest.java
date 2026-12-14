package com.elongatedorange.ophone.core.games.dash;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.elongatedorange.ophone.core.games.GameShell;
import com.elongatedorange.ophone.core.games.GameShell.State;
import com.elongatedorange.ophone.core.games.dash.DashDirector.Shot;
import com.elongatedorange.ophone.core.testing.FakePhoneContext;
import com.elongatedorange.ophone.core.ui.SkinInfo;
import com.elongatedorange.ophone.core.ui.scene.Box;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class DashTakesTest {
    @TempDir
    Path dir;

    private record Photo(String name, Shot shot, int age, boolean holds, boolean offering, boolean offerShown,
                         DashGame.End cause, State state, float distance, float speed, float flight, Biome biome,
                         float fov, int lane) {}

    private Map<String, Photo> play(DashTakes.Take take) {
        DashApp app = take.app();
        app.onOpen(new FakePhoneContext(dir.resolve(take.name())));
        assertTrue(app.onTap(GameShell.START_X, GameShell.START_Y), take.name() + " starts");
        Map<String, Photo> photos = new LinkedHashMap<>();
        for (int tick = 0; tick < DashTakes.MAX_TICKS && !take.done(); tick++) {
            assertEquals(State.PLAYING, app.state(), take.name() + " still playing at tick " + tick + ": " + photos.keySet());
            take.beforeTick();
            DashSight.play(app);
            String shot = take.afterTick();
            if (shot == null) continue;
            DashSight.scene(app, 0f);
            DashGame g = app.current();
            DashDirector d = app.director();
            assertFalse(photos.containsKey(shot), shot + " twice");
            photos.put(shot, new Photo(shot, d.shot(), d.age(), d.holdsWorld(), g.offering(), DashSight.offerShown(app),
                    g.offering() ? g.offerCause() : g.end(), app.state(), (float) g.distance(), g.speed(), g.flight(),
                    g.biome(), app.lastShown().fov(), g.lane()));
        }
        assertTrue(take.done(), take.name() + " done within " + DashTakes.MAX_TICKS + " ticks, took " + photos.keySet());
        return photos;
    }

    private Map<String, Photo> play(String name) {
        for (DashTakes.Take t : DashTakes.takes()) if (t.name().equals(name)) return play(t);
        throw new AssertionError("no take " + name);
    }

    @Test
    void everyTakeIsPhotographedUnderNamesOfItsOwn() {
        Set<String> names = new HashSet<>();
        Set<String> takes = new HashSet<>();
        for (DashTakes.Take t : DashTakes.takes()) {
            assertTrue(takes.add(t.name()), "take " + t.name() + " twice");
            for (String shot : play(t).keySet()) {
                assertTrue(shot.startsWith("dash-") && shot.endsWith(".png"), shot);
                assertTrue(names.add(shot), shot + " in two takes");
            }
        }
        for (DashTour.Stop s : DashTour.stops()) assertFalse(names.contains(s.shot()), s.shot() + " is the tour's");
        for (String s : List.of(DashShots.RUN, DashShots.OFFER, DashShots.RIDE, DashShots.ELYTRA)) {
            assertFalse(names.contains(s), s + " is the scripted run's");
        }
        assertTrue(names.size() >= 30, "every shot is photographed: " + names);
    }

    @Test
    void theShotIsNamedForTheLogWithItsAgeAndHold(@TempDir Path here) {
        DashApp app = new DashApp(() -> new DashGame(DashTakes.SEED, DashLoadout.FULL), true);
        app.onOpen(new FakePhoneContext(here));
        app.onTap(GameShell.START_X, GameShell.START_Y);
        app.tick();
        assertEquals("INTRO@1, the world held", DashTakes.shot(app));
        for (int i = 1; i < DashTakes.INTRO_TICKS; i++) app.tick();
        assertEquals("CHASE@0", DashTakes.shot(app));
    }

    @Test
    void theIntroIsPhotographedAtItsTicksWhileTheWorldIsHeld() {
        Map<String, Photo> p = play("intro");
        assertEquals(List.of("dash-intro-5.png", "dash-intro-25.png", "dash-intro-40.png", "dash-intro-50.png"),
                new ArrayList<>(p.keySet()));
        for (int at : new int[] {5, 25, 40}) {
            Photo photo = p.get("dash-intro-" + at + ".png");
            assertEquals(Shot.INTRO, photo.shot(), photo.name());
            assertEquals(at, photo.age(), photo.name());
            assertEquals(0f, photo.distance(), 0f, photo.name() + ": the world is held");
        }
        Photo end = p.get("dash-intro-50.png");
        assertEquals(Shot.CHASE, end.shot(), "at its end the intro has handed to the chase");
        assertEquals(DashTakes.INTRO_TICKS, 50);
        assertEquals(0f, end.distance(), 0f, "on the run's first frame");
    }

    @Test
    void theSkipIsPhotographedAsItIsTappedAndEightTicksOn() {
        Map<String, Photo> p = play("skip");
        assertEquals(List.of("dash-skip-10.png", "dash-skip-18.png"), new ArrayList<>(p.keySet()));
        Photo at = p.get("dash-skip-10.png"), on = p.get("dash-skip-18.png");
        assertEquals(Shot.CHASE, at.shot(), "the tap skipped the intro");
        assertEquals(0, at.age(), "photographed at the skip");
        assertEquals(0f, at.distance(), 0f, "before the world's first tick");
        assertEquals(1, at.lane(), "the tap is used up by the skip, not a lane change");
        assertEquals(Shot.CHASE, on.shot());
        assertEquals(8, on.age(), "eight ticks into the skip's blend");
        assertTrue(on.distance() > 0f, "the world has started");
        assertEquals(1, on.lane());
    }

    @Test
    void theCatchOfferReviveAndMountArePhotographedInTheirShots() {
        Map<String, Photo> p = play("ending");
        assertEquals(List.of("dash-caught-5.png", "dash-caught-25.png", "dash-caught-offer.png", "dash-revive-4.png",
                "dash-revive-16.png", "dash-mount-4.png", "dash-mount-12.png"), new ArrayList<>(p.keySet()));
        shotAt(p, "dash-caught-5.png", Shot.CAUGHT, 5);
        shotAt(p, "dash-caught-25.png", Shot.CAUGHT, 25);
        assertEquals(DashGame.End.CAUGHT, p.get("dash-caught-5.png").cause(), "a catch");
        underTheOffer(p.get("dash-caught-offer.png"), DashGame.End.CAUGHT);
        shotAt(p, "dash-revive-4.png", Shot.REVIVE, 4);
        shotAt(p, "dash-revive-16.png", Shot.REVIVE, 16);
        shotAt(p, "dash-mount-4.png", Shot.MOUNT, 4);
        shotAt(p, "dash-mount-12.png", Shot.MOUNT, 12);
    }

    @Test
    void crashesArePhotographedInTheirShotAndUnderTheOffer() {
        Map<String, Photo> train = play("crash-train");
        assertEquals(List.of("dash-crash-3.png", "dash-crash-offer.png"), new ArrayList<>(train.keySet()));
        shotAt(train, "dash-crash-3.png", Shot.CRASH, 3);
        assertEquals(DashGame.End.CRASH, train.get("dash-crash-3.png").cause());
        underTheOffer(train.get("dash-crash-offer.png"), DashGame.End.CRASH);
        Map<String, Photo> beam = play("crash-beam");
        assertEquals(List.of("dash-crash-beam-offer.png"), new ArrayList<>(beam.keySet()));
        underTheOffer(beam.get("dash-crash-beam-offer.png"), DashGame.End.CRASH);
    }

    @Test
    void theFlightIsPhotographedAtTheCapWithTheWidestView() {
        Map<String, Photo> p = play("flight");
        Photo f = p.get("dash-flight-cap.png");
        assertNotNull(f, "photographed: " + p.keySet());
        assertEquals(Shot.CHASE, f.shot());
        assertEquals(1f, f.flight(), 0f, "in full flight");
        assertEquals(DashGame.MAX_SPEED_AFTER_NETHER, f.speed(), 0f, "at the highest cap");
        assertEquals(DashDirector.FOV_FAST + DashDirector.FOV_FLIGHT, f.fov(), 1e-4f, "the widest field of view");
        assertFalse(f.biome() == Biome.NETHER);
    }

    @Test
    void everyThemesBeamIsPhotographedAheadAndJustSlidUnder() {
        for (Biome b : Biome.values()) {
            String name = b.name().toLowerCase(java.util.Locale.ROOT);
            Map<String, Photo> p = play("beam-" + name);
            Photo ahead = p.get("dash-beam-" + name + "-ahead.png"), passed = p.get("dash-beam-" + name + "-passed.png");
            assertNotNull(ahead, name + ": " + p.keySet());
            assertNotNull(passed, name + ": " + p.keySet());
            assertEquals(b, ahead.biome(), name);
            assertEquals(b, passed.biome(), name);
            assertEquals(DashTakes.BEAM_AHEAD, DashTakes.beamAt(b) - ahead.distance(), 1.1f, name + ": the beam well ahead");
            float past = passed.distance() - DashTakes.beamAt(b);
            assertTrue(past >= DashTakes.BEAM_PASSED && past < DashTakes.BEAM_PASSED + 1.1f,
                    name + ": just slid under, between the eye and the runner: " + past);
            assertEquals(Shot.CHASE, passed.shot(), name);
            assertEquals(DashGame.End.NONE, passed.cause(), name + ": slid under, not into it");
            assertTrue(passed.distance() > ahead.distance());
        }
    }

    @Test
    void theSheetsCloseUpsHoldTheOreItsCracksAndTheItems() {
        assertEquals(1, DashTakes.ore(-1).size(), "the ore alone");
        List<Box> cracked = DashTakes.ore(DashCast.LAST_CRACK);
        assertEquals(2, cracked.size(), "the ore and its cracks");
        String cracks = DashSetPiecesTest.texture(cracked.get(1));
        assertTrue(cracks.contains("destroy_stage_9"), cracks);
        SkinInfo skin = new SkinInfo(false, Set.of());
        assertTrue(DashTakes.introRunner(2, skin).stream().anyMatch(b -> textured(b, "diamond_pickaxe.png")),
                "the pickaxe in hand while mining");
        assertTrue(DashTakes.reviveRunner(8f, skin).stream().anyMatch(b -> textured(b, "totem_of_undying.png")),
                "the totem held up");
    }

    private static boolean textured(Box b, String path) {
        return DashSetPiecesTest.texture(b).endsWith(path);
    }

    private static void shotAt(Map<String, Photo> p, String name, Shot shot, int age) {
        Photo photo = p.get(name);
        assertEquals(shot, photo.shot(), name);
        assertEquals(age, photo.age(), name);
    }

    private static void underTheOffer(Photo photo, DashGame.End cause) {
        assertTrue(photo.offering(), photo.name() + ": offering");
        assertFalse(photo.holds(), photo.name() + ": the ending's hold is over");
        assertTrue(photo.offerShown(), photo.name() + ": under the offer's card");
        assertEquals(cause, photo.cause(), photo.name());
    }
}
