package com.elongatedorange.ophone.core.games.dash;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.elongatedorange.ophone.core.data.DashStore;
import com.elongatedorange.ophone.core.data.LoadOutcome;
import com.elongatedorange.ophone.core.games.GameShell;
import com.elongatedorange.ophone.core.games.GameShell.State;
import com.elongatedorange.ophone.core.games.dash.DashDirector.Shot;
import com.elongatedorange.ophone.core.testing.FakePhoneContext;
import com.elongatedorange.ophone.core.ui.scene.Box;
import com.elongatedorange.ophone.core.ui.scene.Scene3D;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class DashProgressTakesTest {
    @TempDir
    Path dir;

    private record Photo(Shot shot, int age, boolean offering, boolean offerShown, State state, DashLoadout loadout,
                         float chaserGap, boolean riding, boolean sliding, float toBeam, boolean creeperWhite) {}

    private Map<String, Photo> play(DashTakes.Take take) {
        Path here = dir.resolve(take.name());
        DashStore store = new DashStore(here);
        DashApp app = take.app();
        app.onOpen(new FakePhoneContext(here) {
            @Override public DashStore dashStore() { return store; }
        });
        assertTrue(app.onTap(GameShell.START_X, GameShell.START_Y), take.name() + " starts");
        Map<String, Photo> photos = new LinkedHashMap<>();
        for (int tick = 0; tick < DashTakes.MAX_TICKS && !take.done(); tick++) {
            assertEquals(State.PLAYING, app.state(), take.name() + " playing at tick " + tick + ": " + photos.keySet());
            take.beforeTick();
            DashSight.play(app);
            String shot = take.afterTick();
            if (shot == null) continue;
            Scene3D s = DashSight.scene(app, 0f);
            DashGame g = app.current();
            boolean white = false;
            for (Box b : s.boxes()) white |= DashSetPiecesTest.texture(b).contains("white_concrete");
            float toBeam = DashTakes.ENDINGS_FROM + DashProgressTakes.SLIDE_BEAM_Z - (float) g.distance();
            assertFalse(photos.containsKey(shot), shot + " twice");
            photos.put(shot, new Photo(app.director().shot(), app.director().age(), g.offering(),
                    DashSight.offerShown(app), app.state(), g.loadout(), g.chaserGap(), g.riding(), g.sliding(), toBeam,
                    white));
        }
        assertTrue(take.done(), take.name() + " done within " + DashTakes.MAX_TICKS + " ticks, took " + photos.keySet());
        app.onClose();
        assertEquals(LoadOutcome.MISSING, new DashStore(here).lastLoadOutcome(), take.name() + " wrote dash.json");
        assertFalse(Files.exists(here.resolve("dash.json")), take.name());
        return photos;
    }

    private Map<String, Photo> play(String name) {
        for (DashTakes.Take t : DashTakes.takes()) if (t.name().equals(name)) return play(t);
        throw new AssertionError("no take " + name);
    }

    private static String lower(Enum<?> e) {
        return e.name().toLowerCase(Locale.ROOT);
    }

    @Test
    void everyChaserIsPhotographedCloseBehindTheRunner() {
        for (Chaser c : Chaser.values()) {
            Map<String, Photo> p = play("close-" + lower(c));
            String name = "dash-close-" + lower(c) + ".png";
            assertEquals(List.of(name), new ArrayList<>(p.keySet()));
            Photo photo = p.get(name);
            assertEquals(c, photo.loadout().chaser(), name);
            assertEquals(Shot.CHASE, photo.shot(), name);
            assertEquals(DashGame.CHASE_CLOSE, photo.chaserGap(), 1e-4f, name + ": close behind");
        }
        assertTrue(DashProgressTakes.CLOSE_SHOT < DashProgressTakes.CLOSE_TICKS);
    }

    @Test
    void everyNewChasersCatchIsPhotographedInItsShotAndUnderTheCard() {
        for (Chaser c : Chaser.values()) {
            if (c == Chaser.ZOMBIE) continue;
            Map<String, Photo> p = play("catch-" + lower(c));
            String prefix = "dash-caught-" + lower(c) + "-";
            List<String> names = new ArrayList<>();
            for (int at : DashTakes.Ending.CATCH_AT) names.add(prefix + at + ".png");
            names.add(prefix + "offer.png");
            assertEquals(names, new ArrayList<>(p.keySet()));
            for (int at : DashTakes.Ending.CATCH_AT) {
                Photo photo = p.get(prefix + at + ".png");
                assertEquals(Shot.CAUGHT, photo.shot(), prefix + at);
                assertEquals(at, photo.age(), prefix + at);
                assertEquals(c, photo.loadout().chaser());
            }
            Photo offer = p.get(prefix + "offer.png");
            assertTrue(offer.offering() && offer.offerShown(), prefix + "offer under the card");
            assertEquals(c == Chaser.CREEPER, p.get(prefix + DashTakes.Ending.CATCH_AT[0] + ".png").creeperWhite(),
                    prefix + ": the creeper is photographed white as it swells, and only the creeper");
            assertFalse(p.get(prefix + "offer.png").creeperWhite(), "swollen at the end, not white");
        }
    }

    @Test
    void everyMountIsPhotographedInItsShotThenRidden() {
        for (Mount m : Mount.values()) {
            Map<String, Photo> p = play("ride-" + lower(m));
            String name = lower(m);
            assertEquals(List.of("dash-mount-" + name + "-4.png", "dash-mount-" + name + "-12.png",
                    "dash-ride-" + name + ".png"), new ArrayList<>(p.keySet()));
            for (int at : new int[] {4, 12}) {
                Photo photo = p.get("dash-mount-" + name + "-" + at + ".png");
                assertEquals(Shot.MOUNT, photo.shot(), name);
                assertEquals(at, photo.age(), name);
                assertEquals(m, photo.loadout().mount());
            }
            Photo ride = p.get("dash-ride-" + name + ".png");
            assertEquals(Shot.CHASE, ride.shot(), name);
            assertTrue(ride.riding(), name + " ridden");
        }
    }

    @Test
    void theCamelSlidesUnderItsBarrier() {
        Map<String, Photo> p = play("camel-slide");
        assertEquals(List.of("dash-camel-slide-ahead.png", "dash-camel-slide-under.png", "dash-camel-slide-passed.png"),
                new ArrayList<>(p.keySet()));
        Photo ahead = p.get("dash-camel-slide-ahead.png"), under = p.get("dash-camel-slide-under.png");
        Photo passed = p.get("dash-camel-slide-passed.png");
        assertEquals(Mount.CAMEL, under.loadout().mount());
        assertTrue(ahead.riding() && ahead.toBeam() > 0f && ahead.toBeam() <= DashProgressTakes.SLIDE_AHEAD);
        assertTrue(under.riding() && under.sliding(), "riding, ducked under the barrier");
        assertTrue(under.toBeam() <= 0f && under.toBeam() > -1f, "at the barrier: " + under.toBeam());
        assertTrue(passed.riding(), "still riding past it");
        assertTrue(-passed.toBeam() >= DashTakes.BEAM_PASSED);
        assertEquals(State.PLAYING, passed.state());
    }
}
