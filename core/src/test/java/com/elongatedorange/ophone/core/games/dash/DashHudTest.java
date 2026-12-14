package com.elongatedorange.ophone.core.games.dash;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.elongatedorange.ophone.core.games.dash.DashGame.Kind;
import com.elongatedorange.ophone.core.games.dash.DashGame.Obstacle;
import com.elongatedorange.ophone.core.testing.RecordingCanvas;
import java.util.List;
import org.junit.jupiter.api.Test;

class DashHudTest {
    private static DashLoadout loadout(int saddles, int totems) {
        return new DashLoadout(null, saddles, totems, Mount.PIG, Chaser.ZOMBIE);
    }

    private static List<String> draw(DashGame game, boolean playing) {
        RecordingCanvas c = new RecordingCanvas();
        DashHud.draw(c, game, playing);
        return c.calls();
    }

    private static boolean drew(List<String> calls, String textPrefix) {
        return calls.stream().anyMatch(s -> s.startsWith("text(" + textPrefix));
    }

    @Test
    void theButtonsAreWhereTheBriefPutsThem() {
        assertEquals(new DashHud.Area(296, 690, 52, 52), DashHud.SADDLE);
        assertEquals(new DashHud.Area(100, 420, 160, 48), DashHud.TOTEM_BUTTON);
        assertTrue(DashHud.SADDLE.contains(296, 690));
        assertTrue(DashHud.SADDLE.contains(347.9f, 741.9f));
        assertFalse(DashHud.SADDLE.contains(348, 700));
        assertFalse(DashHud.SADDLE.contains(300, 689.9f));
    }

    @Test
    void theSaddleShowsOnlyWhileASaddleCanBeUsed() {
        assertFalse(DashHud.saddleShown(new DashGame(List.of(), 0f, loadout(0, 0))), "no saddles");
        DashGame game = new DashGame(List.of(), 0f, loadout(2, 0));
        assertTrue(DashHud.saddleShown(game));
        assertTrue(draw(game, true).stream().anyMatch(s -> s.startsWith("text(2,")), "with its count");
        assertFalse(draw(game, false).stream().anyMatch(s -> s.startsWith("text(2,")), "not under a card");
        assertTrue(game.useSaddle());
        assertFalse(DashHud.saddleShown(game), "riding");
        DashGame flying = new DashGame(List.of(), 0f, loadout(1, 0));
        flying.startPower(PowerUp.ELYTRA);
        assertFalse(DashHud.saddleShown(flying), "flying");
    }

    @Test
    void theSaddleIsHiddenDuringTheOfferAndOnceOver() {
        DashGame offering = new DashGame(List.of(Obstacle.of(Kind.MINECART, 1, 1f)), 0f, loadout(1, 1));
        for (int i = 0; i < 20 && !offering.offering(); i++) offering.tick();
        assertTrue(offering.offering());
        assertFalse(DashHud.saddleShown(offering));
        DashGame over = new DashGame(List.of(Obstacle.of(Kind.MINECART, 1, 1f)), 0f, loadout(1, 0));
        for (int i = 0; i < 20 && !over.over(); i++) over.tick();
        assertTrue(over.over());
        assertFalse(DashHud.saddleShown(over));
    }

    @Test
    void drawsTheScoreTheDiamondsAndEachActivePowerWithADrainingBar() {
        DashGame game = new DashGame(List.of(Obstacle.diamond(1, 1f, 0f)), 0f, loadout(0, 0));
        for (int i = 0; i < 6; i++) game.tick();
        assertEquals(1, game.diamonds());
        game.startPower(PowerUp.LEAPING);
        game.startPower(PowerUp.FORTUNE);
        List<String> calls = draw(game, true);
        assertTrue(drew(calls, "Score,"));
        assertTrue(drew(calls, game.score() + ","));
        assertTrue(drew(calls, "1,"), "the diamond count");
        assertTrue(drew(calls, "L,") && drew(calls, "F,"), "an icon for each running power-up");
        assertFalse(drew(calls, "E,") || drew(calls, "A,"), "none for the others");
        assertEquals(1f, DashHud.share(game, PowerUp.LEAPING), 1e-6f);
        for (int i = 0; i < 60; i++) game.tick();
        float share = DashHud.share(game, PowerUp.LEAPING);
        assertEquals(1f - 60f / game.loadout().duration(PowerUp.LEAPING), share, 1e-6f, "the bar drains");
        assertEquals(0f, DashHud.share(game, PowerUp.ELYTRA));
    }

    private static DashGame caughtOffer(int totems) {
        DashGame game = new DashGame(List.of(Obstacle.of(Kind.MINECART, 0, 0.3f)), 0f, loadout(0, totems));
        game.left();
        game.left();
        return game;
    }

    @Test
    void theOfferCardAsksWithThePriceTheButtonAndADrainingBar() {
        DashGame caught = caughtOffer(3);
        assertTrue(caught.offering());
        assertEquals(DashGame.End.CAUGHT, caught.offerCause());
        List<String> calls = draw(caught, true);
        assertTrue(drew(calls, "Caught!,"));
        assertTrue(drew(calls, "Use a totem?,"));
        assertTrue(drew(calls, "Costs 1 of your 3 totems,"));
        assertTrue(drew(calls, "Use totem,"));
        assertTrue(calls.contains("fillRoundRect(100.0, 420.0, 160.0, 48.0, 12.0, " + DashHud.TOTEM_GOLD + ")"),
                "the button fills its box: " + calls);
        assertEquals(1f, DashHud.offerShare(caught), 1e-6f);
        for (int i = 0; i < 15; i++) caught.tick();
        assertEquals(1f - 15f / DashGame.OFFER_TICKS, DashHud.offerShare(caught), 1e-6f);

        DashGame crashed = new DashGame(List.of(Obstacle.of(Kind.MINECART, 1, 1f)), 0f, loadout(0, 1));
        for (int i = 0; i < 20 && !crashed.offering(); i++) crashed.tick();
        List<String> crash = draw(crashed, true);
        assertTrue(drew(crash, "Use a totem?,"));
        assertFalse(drew(crash, "Caught!,"));
        assertTrue(drew(crash, "Costs 1 of your 1 totem,"));
        assertFalse(drew(draw(new DashGame(List.of(), 0f), true), "Use a totem?,"), "no card without an offer");
    }

    @Test
    void eachBiomeHasItsName() {
        assertEquals("Plains", DashHud.biomeName(Biome.PLAINS));
        assertEquals("Village", DashHud.biomeName(Biome.VILLAGE));
        assertEquals("Desert", DashHud.biomeName(Biome.DESERT));
        assertEquals("Snowy Taiga", DashHud.biomeName(Biome.SNOWY_TAIGA));
        assertEquals("Jungle", DashHud.biomeName(Biome.JUNGLE));
        assertEquals("Badlands", DashHud.biomeName(Biome.BADLANDS));
        assertEquals("The Nether", DashHud.biomeName(Biome.NETHER));
    }

    @Test
    void theNameIsFullThenFadesOverTheLast20Ticks() {
        assertEquals(1f, DashHud.nameAlpha(0f), 1e-6f);
        assertEquals(1f, DashHud.nameAlpha(40f), 1e-6f);
        assertEquals(0.5f, DashHud.nameAlpha(50f), 1e-6f);
        assertEquals(0.25f, DashHud.nameAlpha(55f), 1e-6f);
        assertEquals(0f, DashHud.nameAlpha(60f), 1e-6f);
        assertEquals(0f, DashHud.nameAlpha(90f), 1e-6f);
        RecordingCanvas shown = new RecordingCanvas();
        DashHud.draw(shown, new DashGame(List.of(), 0f), true, Biome.JUNGLE, 10f);
        assertTrue(drew(shown.calls(), "Jungle,"));
        RecordingCanvas gone = new RecordingCanvas();
        DashHud.draw(gone, new DashGame(List.of(), 0f), true, Biome.JUNGLE, 60f);
        assertFalse(drew(gone.calls(), "Jungle,"));
        RecordingCanvas none = new RecordingCanvas();
        DashHud.draw(none, new DashGame(List.of(), 0f), true, null, 0f);
        assertFalse(drew(none.calls(), "Jungle,"));
    }

    private static String[] fields(String call) {
        return call.substring("text(".length(), call.length() - 1).split(", ");
    }

    @Test
    void theScoreBlockTextHasASoftDarkShadow() {
        DashGame game = new DashGame(List.of(Obstacle.diamond(1, 1f, 0f)), 1234f);
        for (int i = 0; i < 5; i++) game.tick();
        assertTrue(game.diamonds() > 0);
        List<String> calls = draw(game, true);
        for (String s : new String[] {"Score", Integer.toString(game.score()), Integer.toString(game.diamonds())}) {
            List<String> mine = calls.stream().filter(c -> c.startsWith("text(" + s + ",")).toList();
            String main = mine.stream().filter(c -> Integer.parseInt(fields(c)[5]) >>> 24 == 0xFF
                    && (Integer.parseInt(fields(c)[5]) & 0xFFFFFF) != 0).reduce((a, b) -> b).orElseThrow();
            String[] m = fields(main);
            float mx = Float.parseFloat(m[1]), my = Float.parseFloat(m[2]), size = Float.parseFloat(m[3]);
            List<String> shadows = mine.subList(0, mine.indexOf(main)).stream().filter(c -> {
                String[] f = fields(c);
                int argb = Integer.parseInt(f[5]), a = argb >>> 24;
                float dx = Float.parseFloat(f[1]) - mx, dy = Float.parseFloat(f[2]) - my;
                return (argb & 0xFFFFFF) == 0 && a > 0 && a < 0xFF && dx >= 0 && dx <= 2 && dy > 0 && dy <= 2
                        && f[3].equals(m[3]) && f[4].equals(m[4]) && f[6].equals(m[6]);
            }).toList();
            assertFalse(shadows.isEmpty(), "'" + s + "' has a soft dark shadow before it: " + mine);
            for (String c : shadows) {
                String[] f = fields(c);
                float x = Float.parseFloat(f[1]), y = Float.parseFloat(f[2]);
                DashHud.Area b = DashHud.SCORE_BLOCK;
                assertTrue(x >= b.x() && y >= b.y() && y + size <= b.y() + b.h(), "inside the score block: " + c);
            }
        }
    }

    private static boolean overlap(DashHud.Area a, DashHud.Area b) {
        return a.x() < b.x() + b.w() && b.x() < a.x() + a.w() && a.y() < b.y() + b.h() && b.y() < a.y() + a.h();
    }

    @Test
    void theNameOverlapsNothingElseOnTheHud() {
        DashHud.Area name = DashHud.NAME;
        assertFalse(overlap(name, DashHud.SCORE_BLOCK), "the score and diamonds");
        assertFalse(overlap(name, DashHud.POWER_BLOCK), "the power-up rows, all four");
        assertFalse(overlap(name, DashHud.SADDLE), "the saddle button with its badge");
        assertFalse(overlap(name, new DashHud.Area(DashHud.SADDLE.x() - 4, DashHud.SADDLE.y() - 6, 56, 58)));
        assertFalse(overlap(name, DashHud.OFFER_CARD), "the offer card");
        assertTrue(name.x() >= 0 && name.x() + name.w() <= 360 && name.y() >= 0, "on the screen");
        RecordingCanvas c = new RecordingCanvas();
        DashHud.draw(c, new DashGame(List.of(), 0f), true, Biome.SNOWY_TAIGA, 0f);
        String line = c.calls().stream().filter(s -> s.startsWith("text(Snowy Taiga,")).findFirst().orElseThrow();
        String[] p = line.substring(0, line.length() - 1).split(", ");
        float y = Float.parseFloat(p[2]), size = Float.parseFloat(p[3]);
        assertTrue(y >= name.y() && y + size <= name.y() + name.h(), line);
    }
}
