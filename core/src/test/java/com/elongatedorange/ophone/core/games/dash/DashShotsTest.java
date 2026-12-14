package com.elongatedorange.ophone.core.games.dash;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.elongatedorange.ophone.core.games.dash.DashGame.Event;
import com.elongatedorange.ophone.core.games.dash.DashGame.GameEvent;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import com.elongatedorange.ophone.core.games.GameShell;
import com.elongatedorange.ophone.core.testing.FakePhoneContext;
import java.nio.file.Path;
import org.junit.jupiter.api.Disabled;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class DashShotsTest {
    private static final int SHOTS_BY = 3000;
    private static final int ENDS_BY = 3000;

    private record Run(Map<String, Integer> shots, Map<String, String> states, List<Event> events, DashShots script,
                       DashGame game, int doneAt, int endedAt) {}

    private static Run run(long seed) {
        DashGame game = new DashGame(seed, DashLoadout.FULL);
        DashShots script = new DashShots();
        Map<String, Integer> shots = new LinkedHashMap<>();
        Map<String, String> states = new LinkedHashMap<>();
        List<Event> events = new ArrayList<>();
        int doneAt = -1, tick = 0;
        while (!game.over() && tick < SHOTS_BY + ENDS_BY) {
            script.beforeTick(game);
            game.tick();
            tick++;
            for (GameEvent e : game.drainEvents()) events.add(e.event());
            String shot = script.afterTick(game);
            if (shot != null) {
                assertFalse(shots.containsKey(shot), shot + " twice");
                shots.put(shot, tick);
                states.put(shot, state(game));
            }
            if (doneAt < 0 && script.done()) doneAt = tick;
            if (doneAt < 0 && tick >= SHOTS_BY) break;
        }
        return new Run(shots, states, events, script, game, doneAt, game.over() ? tick : -1);
    }

    private static String state(DashGame g) {
        StringBuilder powers = new StringBuilder();
        for (PowerUp p : PowerUp.values()) if (g.powerTicks(p) > 0) powers.append(p.name().charAt(0));
        return String.format(java.util.Locale.ROOT,
                "d=%.1f lane=%d y=%.2f surface=%.2f flight=%.2f riding=%b offering=%b gap=%.2f powers=%s",
                g.distance(), g.lane(), g.y(), g.surface(), g.flight(), g.riding(), g.offering(), g.chaserGap(), powers);
    }

    @Test
    void theSeedTakesEveryPhotograph() {
        Run r = run(DashShots.SEED);
        for (String shot : List.of(DashShots.RUN, DashShots.JUMP, DashShots.SLIDE, DashShots.ROOF, DashShots.ELYTRA,
                DashShots.CHASER, DashShots.OFFER, DashShots.RIDE)) {
            assertTrue(r.shots().containsKey(shot), shot + " in " + r.shots());
        }
        assertTrue(r.doneAt() > 0, "the script lets go: " + r.shots());
        assertTrue(r.endedAt() > 0, "then the run ends");
        Map<String, String> s = r.states();
        assertTrue(s.get(DashShots.ROOF).contains("surface=2.00"), s.get(DashShots.ROOF));
        assertTrue(s.get(DashShots.ELYTRA).contains("flight=1.00"), s.get(DashShots.ELYTRA));
        assertTrue(s.get(DashShots.OFFER).contains("offering=true"), s.get(DashShots.OFFER));
        assertTrue(s.get(DashShots.RIDE).contains("riding=true"), s.get(DashShots.RIDE));
        assertTrue(s.get(DashShots.RUN).contains("riding=false"), "the saddle button shows: " + s.get(DashShots.RUN));
        assertFalse(s.get(DashShots.ELYTRA).endsWith("powers=E"), "another bar beside the Elytra's: " + s.get(DashShots.ELYTRA));
        assertTrue(r.shots().containsKey(DashShots.CHASER_ON_TRAIN), r.shots().toString());
        assertTrue(r.shots().containsKey(DashShots.ALLAY), r.shots().toString());
        assertTrue(r.events().contains(Event.STUMBLE));
        assertTrue(r.events().contains(Event.OFFER) && r.events().contains(Event.TOTEM) && r.events().contains(Event.MOUNT));
    }

    @Test
    void throughTheAppTheOfferIsPhotographedUnderItsCard(@TempDir Path dir) {
        DashApp app = DashShots.app();
        app.onOpen(new FakePhoneContext(dir));
        assertTrue(app.onTap(GameShell.START_X, GameShell.START_Y));
        DashShots script = new DashShots();
        List<String> shots = new ArrayList<>();
        for (int tick = 0; tick < SHOTS_BY + DashDirector.END_TICKS && !script.done(); tick++) {
            script.beforeTick(app);
            app.tick();
            String shot = script.afterTick(app);
            if (shot == null) continue;
            shots.add(shot);
            if (!shot.equals(DashShots.OFFER)) continue;
            assertFalse(app.director().holdsWorld(), "the catch's hold is over");
            assertTrue(DashSight.offerShown(app), "under the offer's card");
        }
        assertTrue(script.done(), "every photograph: " + shots);
        assertTrue(shots.containsAll(List.of(DashShots.OFFER, DashShots.RIDE)), shots.toString());
    }

    @Test
    void theBusyStretchStaysBusy() {
        DashGame g = DashShots.busyGame();
        boolean rode = false, flew = false;
        for (int tick = 0; tick < DashShots.BUSY_TICKS; tick++) {
            String at = "tick " + tick + ": " + state(g);
            assertFalse(g.over() || g.offering(), at);
            assertTrue(g.powerTicks(PowerUp.ALLAY) > 0, "the allay, " + at);
            assertTrue(g.riding() || g.flight() > 0f, "a ride or a flight, " + at);
            rode |= g.riding() && g.powerTicks(PowerUp.ELYTRA) == 0;
            flew |= g.flight() > 0f;
            assertTrue(g.chaserGap() < 3f, "the chaser close behind, " + at);
            long trains = g.visible().stream().filter(o -> o.kind() == DashGame.Kind.TRAIN && o.z() < DashScene.FOG_END)
                    .count();
            assertTrue(trains >= 4, "trains in view, " + at);
            g.tick();
        }
        assertTrue(rode && flew, "it rides, then flies");
    }

    @Disabled("a search, run by hand")
    @Test
    void searchSeeds() {
        for (long seed = 0; seed < 6000; seed++) {
            Run r = run(seed);
            boolean all = r.shots().keySet().containsAll(List.of(DashShots.ROOF, DashShots.ELYTRA, DashShots.CHASER,
                    DashShots.OFFER, DashShots.RIDE));
            if (!all || r.endedAt() < 0) continue;
            String elytra = r.states().get(DashShots.ELYTRA);
            if (elytra.endsWith("powers=E") || !r.script().chaserOnTrainShot() || !r.script().allayShot()
                    || r.doneAt() > 2500) continue;
            System.out.println("seed " + seed + " done at " + r.doneAt() + " ended " + r.endedAt() + " train="
                    + r.script().chaserOnTrainShot() + " " + r.shots() + " elytra: " + elytra);
        }
    }
}
