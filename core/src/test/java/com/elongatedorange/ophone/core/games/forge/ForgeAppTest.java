package com.elongatedorange.ophone.core.games.forge;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.elongatedorange.ophone.core.data.ScoreStore.Unsent;
import com.elongatedorange.ophone.core.games.GameShell;
import com.elongatedorange.ophone.core.games.GameShell.State;
import com.elongatedorange.ophone.core.games.SoloGames;
import com.elongatedorange.ophone.core.games.forge.ForgeGame.Phase;
import com.elongatedorange.ophone.core.input.KeyCapture;
import com.elongatedorange.ophone.core.testing.FakePhoneContext;
import com.elongatedorange.ophone.core.testing.RecordingCanvas;
import com.elongatedorange.ophone.core.ui.ImageRef;
import com.elongatedorange.ophone.protocol.AppCategory;
import com.elongatedorange.ophone.protocol.Game;
import com.elongatedorange.ophone.protocol.ScoreRules;
import java.nio.file.Path;
import java.util.List;
import java.util.Random;
import java.util.function.Supplier;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class ForgeAppTest {
    private static final int E = ForgeGame.EMPTY, COAL = ForgeGame.COAL, COPPER = ForgeGame.COPPER,
            IRON = ForgeGame.IRON, GOLD = ForgeGame.GOLD, REDSTONE = ForgeGame.REDSTONE;

    @TempDir Path dir;
    FakePhoneContext ctx;

    @BeforeEach
    void setUp() {
        ctx = new FakePhoneContext(dir);
    }

    private static ForgeGame scripted(int[] board, int... deal) {
        return new ForgeGame(1, board, deal);
    }

    private static ForgeGame fresh() {
        return scripted(new int[ForgeGame.CELLS], COAL, COPPER, IRON, COAL, COAL, COAL);
    }

    private static ForgeGame nearlyFull() {
        int[] b = new int[ForgeGame.CELLS];
        for (int i = 0; i < b.length; i++) b[i] = i % 2 == 0 ? GOLD : REDSTONE;
        b[0] = COAL;
        b[1] = COAL;
        b[2] = E;
        return scripted(b, COAL, COAL, COPPER, COAL, COAL, COAL);
    }

    private ForgeApp open(Supplier<ForgeGame> games) {
        ForgeApp app = new ForgeApp(games);
        app.onOpen(ctx);
        return app;
    }

    private ForgeApp running(Supplier<ForgeGame> games) {
        ForgeApp app = open(games);
        assertTrue(app.onTap(GameShell.START_X, GameShell.START_Y));
        assertEquals(State.PLAYING, app.state());
        return app;
    }

    private static boolean tapCell(ForgeApp app, int cell) {
        return app.onTap(ForgeApp.centreX(cell), ForgeApp.centreY(cell));
    }

    private static void settle(ForgeApp app) {
        for (int i = 0; i < 1000 && !app.current().idle() && app.state() == State.PLAYING; i++) app.tick();
    }

    private static List<String> draw(ForgeApp app, float partialTick) {
        RecordingCanvas c = new RecordingCanvas();
        app.draw(c, partialTick);
        return c.calls();
    }

    private static List<String> draw(ForgeApp app) {
        return draw(app, 0f);
    }

    private static boolean drew(List<String> calls, String textPrefix) {
        return calls.stream().anyMatch(s -> s.startsWith("text(" + textPrefix));
    }

    @Test
    void identity() {
        ForgeApp app = new ForgeApp();
        assertEquals("forge", app.id());
        assertEquals("Ore Forge", app.title());
        assertEquals(new ImageRef.Builtin("app/forge"), app.icon());
        assertEquals(SoloGames.FOLDER, app.folder());
        assertEquals(AppCategory.GAME, app.category());
        assertEquals(ForgeApp.ID, Game.FORGE.id());
    }

    @Test
    void isOneOfTheSoloGames() {
        assertEquals(1, SoloGames.all().stream().filter(a -> a instanceof ForgeApp).count());
    }

    @Test
    void theMenuSaysHowToPlayInThreeLines() {
        ForgeApp app = open(ForgeAppTest::fresh);
        List<String> calls = draw(app);
        assertTrue(drew(calls, "Ore Forge,"));
        assertTrue(drew(calls, "Best 0,"));
        assertEquals(3, calls.stream().filter(s -> s.startsWith("text(") && s.contains(", 14.0, REGULAR, -1,")).count(),
                "three lines of help, none shrunk");
        assertTrue(drew(calls, "Start,"));
        assertFalse(drew(calls, "Score,"), "no score is counted on the menu");
    }

    @Test
    void thePlayersKeysStayTheirOwn() {
        ForgeApp app = running(ForgeAppTest::fresh);
        assertEquals(KeyCapture.NONE, app.keyCapture());
    }

    @Test
    void aTapOnAnEmptyCellPlacesTheNextOre() {
        ForgeApp app = running(ForgeAppTest::fresh);
        assertTrue(tapCell(app, 12));
        assertEquals(COAL, app.current().at(12));
        settle(app);
        tapCell(app, 12);
        tapCell(app, 24);
        assertEquals(COPPER, app.current().at(24));
        assertEquals(2, app.current().placements());
    }

    @Test
    void aTapMadeWhileAnOreLandsShowsWhereItWillGo() {
        ForgeApp app = running(ForgeAppTest::fresh);
        tapCell(app, 12);
        app.tick();
        List<String> before = draw(app, 0.5f);
        tapCell(app, 3);
        assertEquals(3, app.current().queued());
        assertEquals(E, app.current().at(3));
        List<String> waiting = draw(app, 0.5f);
        assertTrue(waiting.size() > before.size(), "the next ore is drawn, faint, on the cell that was tapped");
        float x = ForgeApp.centreX(3);
        assertTrue(waiting.stream().anyMatch(c -> c.startsWith("fillRoundRect(") && !before.contains(c)
                && Float.parseFloat(c.substring(14, c.indexOf(','))) > x - 32
                && Float.parseFloat(c.substring(14, c.indexOf(','))) < x), waiting.toString());
        settle(app);
        assertEquals(COPPER, app.current().at(3));
        assertEquals(-1, app.current().queued());
    }

    @Test
    void everyCellIsUnderItsOwnPartOfTheBoardAndTapsOffItDoNothing() {
        for (int cell = 0; cell < ForgeGame.CELLS; cell++) {
            ForgeApp app = running(ForgeAppTest::fresh);
            tapCell(app, cell);
            assertEquals(COAL, app.current().at(cell), "cell " + cell);
        }
        ForgeApp app = running(ForgeAppTest::fresh);
        app.onTap(180, 80);
        app.onTap(180, 700);
        app.onTap(4, 300);
        app.onTap(356, 300);
        assertEquals(0, app.current().placements());
    }

    @Test
    void theScoreAndTheNextOresAreShownWhilePlaying() {
        int[] b = new int[ForgeGame.CELLS];
        b[0] = COAL;
        b[1] = COAL;
        ForgeApp app = running(() -> scripted(b, COAL, COPPER, IRON, COAL));
        List<String> calls = draw(app);
        assertTrue(drew(calls, "Score, 20.0, 54.0, 14.0,"));
        assertTrue(drew(calls, "0, 20.0, 72.0, 34.0,"));
        assertTrue(drew(calls, "Next,"));
        tapCell(app, 2);
        settle(app);
        assertTrue(drew(draw(app), "10, 20.0, 72.0, 34.0,"), "the score on the screen is what was earned");
    }

    @Test
    void aFuseShowsWhatItScoredAndAChainItsStep() {
        int[] b = new int[ForgeGame.CELLS];
        b[0] = COAL;
        b[1] = COAL;
        b[7] = COPPER;
        b[12] = COPPER;
        ForgeApp app = running(() -> scripted(b, COAL, COPPER, IRON, COAL));
        tapCell(app, 2);
        for (int i = 0; i < ForgeGame.DROP_TICKS; i++) app.tick();
        assertEquals(Phase.FUSE, app.current().phase());
        List<String> first = draw(app, 0.5f);
        assertTrue(drew(first, "+10,"));
        assertFalse(first.stream().anyMatch(s -> s.startsWith("text(Chain")));
        for (int i = 0; i < ForgeGame.FUSE_TICKS; i++) app.tick();
        List<String> second = draw(app, 0.5f);
        assertTrue(drew(second, "+60,"));
        assertTrue(drew(second, "Chain x2,"));
    }

    @Test
    void theFuseMovesBetweenFrames() {
        int[] b = new int[ForgeGame.CELLS];
        b[0] = COAL;
        b[1] = COAL;
        ForgeApp app = running(() -> scripted(b, COAL, COPPER, IRON, COAL));
        tapCell(app, 2);
        for (int i = 0; i < ForgeGame.DROP_TICKS + 1; i++) app.tick();
        assertNotEquals(draw(app, 0.1f), draw(app, 0.9f));
    }

    @Test
    void aPausedGameHoldsStill() {
        int[] b = new int[ForgeGame.CELLS];
        b[0] = COAL;
        b[1] = COAL;
        ForgeApp app = running(() -> scripted(b, COAL, COPPER, IRON, COAL));
        tapCell(app, 2);
        for (int i = 0; i < ForgeGame.DROP_TICKS + 2; i++) app.tick();
        app.onPause();
        assertEquals(State.PAUSED, app.state());
        assertEquals(draw(app, 0.1f), draw(app, 0.9f));
        int ticks = app.current().ticks();
        app.tick();
        assertEquals(ticks, app.current().ticks());
        assertTrue(drew(draw(app), "Paused,"));
    }

    @Test
    void aFullBoardIsSaidSoAndThenTheCardComes() {
        ForgeApp app = running(ForgeAppTest::nearlyFull);
        for (int i = 0; i < 200; i++) app.tick();
        tapCell(app, 2);
        settle(app);
        tapCell(app, 0);
        settle(app);
        tapCell(app, 1);
        for (int i = 0; i < ForgeGame.DROP_TICKS + 12; i++) app.tick();
        assertEquals(State.PLAYING, app.state());
        assertTrue(drew(draw(app), "Board full,"));
        for (int i = 0; i < ForgeGame.END_TICKS; i++) app.tick();
        assertEquals(State.OVER, app.state());
        List<String> calls = draw(app);
        assertFalse(drew(calls, "Board full,"), "the card has said it");
        assertTrue(drew(calls, "Board Full,"));
        assertTrue(drew(calls, "New best,"));
        assertTrue(drew(calls, "10, "));
        assertEquals(10, ctx.scores().best("forge"));
        List<Unsent> runs = ctx.scores().unsent("Player");
        assertEquals(1, runs.size());
        assertTrue(ScoreRules.plausible(Game.FORGE, runs.get(0).score(), runs.get(0).seconds()), runs.toString());
    }

    @Test
    void aGameGivenUpInItsFirstSecondsLeavesNothingTheServerWouldRefuse() {
        int[] b = new int[ForgeGame.CELLS];
        b[0] = COAL;
        b[1] = COAL;
        ForgeApp app = running(() -> scripted(b, COAL, COPPER, IRON, COAL));
        tapCell(app, 2);
        settle(app);
        assertEquals(10, app.current().points());
        app.onClose();
        assertTrue(ctx.scores().unsent("Player").isEmpty());
    }

    @Test
    void theDevScriptIsAliveForThePlayPictureAndThenLetsTheGameEnd() {
        int fusing = 0;
        for (long seed = 1; seed <= 40; seed++) {
            long s = seed;
            ForgeApp app = running(() -> new ForgeGame(s));
            int tick = 0;
            for (; tick < 6000 && app.state() == State.PLAYING; tick++) {
                app.devDrive(tick);
                app.tick();
                if (tick == 99) {
                    assertTrue(app.current().placements() >= 10, "seed " + seed + ": a board worth a picture");
                    assertTrue(app.current().fuses() >= 1, "seed " + seed + ": something has fused");
                    if (app.current().phase() == Phase.FUSE) fusing++;
                }
            }
            assertTrue(tick > 100, "seed " + seed + ": ended after " + tick + " ticks, before the picture");
            assertEquals(State.OVER, app.state(), "seed " + seed + ": the game never ended");
        }
        assertTrue(fusing >= 30, "the picture is of a fuse in " + fusing + " games of 40");
    }

    private interface Player { int cell(ForgeGame g, Random r); }

    private int[] play(String name, long seed, Player player) {
        FakePhoneContext own = new FakePhoneContext(dir.resolve(name + seed));
        ForgeApp app = new ForgeApp(() -> new ForgeGame(seed));
        app.onOpen(own);
        app.onTap(GameShell.START_X, GameShell.START_Y);
        Random r = new Random(seed);
        int tick = 0, held = 0;
        while (app.state() == State.PLAYING && tick < 400_000) {
            ForgeGame g = app.current();
            if (g.idle()) tapCell(app, player.cell(g, r));
            app.tick();
            tick++;
            int seconds = (tick + 19) / 20;
            assertEquals(tick, g.ticks());
            assertTrue(g.score() == 0 || ScoreRules.plausible(Game.FORGE, g.score(), seconds),
                    name + " seed " + seed + ": " + g.score() + " after " + seconds + " s");
            if (tick > 180 && g.score() < g.points()) held++;
        }
        ForgeGame g = app.current();
        assertEquals(State.OVER, app.state(), name + " seed " + seed + " never ended");
        assertEquals(g.points(), g.score(), "a finished game scores all it earned");
        List<Unsent> runs = own.scores().unsent("Player");
        if (g.score() > 0) {
            assertEquals(1, runs.size());
            assertEquals(g.score(), runs.get(0).score());
            assertTrue(ScoreRules.plausible(Game.FORGE, runs.get(0).score(), runs.get(0).seconds()), runs.toString());
        }
        return new int[] {g.score(), tick, g.placements(), g.highest(), held};
    }

    private static int anyEmpty(ForgeGame g, Random r) {
        for (;;) {
            int cell = r.nextInt(ForgeGame.CELLS);
            if (g.at(cell) == E) return cell;
        }
    }

    @Test
    void noRunOfAPlayerTappingAnywhereAsFastAsTheGameAllowsIsRefused() {
        for (long seed = 1; seed <= 300; seed++) {
            int[] run = play("random", seed, ForgeAppTest::anyEmpty);
            assertTrue(run[1] >= 181, "seed " + seed + ": over in " + run[1] + " ticks");
        }
    }

    @Test
    void noRunOfAStrongPlayerAtFullSpeedIsRefusedAndNoneOfItsScoreIsEverHeldBack() {
        long total = 0;
        int best = 0, top = 0;
        for (long seed = 1; seed <= 200; seed++) {
            int[] run = play("strong", seed, (g, r) -> ForgeApp.choose(g));
            assertEquals(0, run[4], "seed " + seed + ": score was held back for " + run[4] + " ticks");
            total += run[0];
            best = Math.max(best, run[0]);
            top = Math.max(top, run[3]);
        }
        assertTrue(total / 200 > 500, "a strong player, not a stroll: mean " + total / 200);
        assertTrue(top >= ForgeGame.GOLD);
    }
}
