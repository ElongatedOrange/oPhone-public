package com.elongatedorange.ophone.core.data;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.elongatedorange.ophone.core.data.ScoreStore.Unsent;
import com.elongatedorange.ophone.protocol.Game;
import com.elongatedorange.ophone.protocol.Limits;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class ScoreStoreTest {
    @TempDir Path dir;

    @Test void bestIsZeroWhenMissing() {
        ScoreStore s = new ScoreStore(dir);
        assertEquals(0, s.best("minecart-dash"));
        assertEquals(LoadOutcome.MISSING, s.lastLoadOutcome());
    }

    @Test void submitKeepsHigher() {
        ScoreStore s = new ScoreStore(dir);
        s.submit("ore-match", 50);
        s.submit("ore-match", 30);
        assertEquals(50, s.best("ore-match"));
        s.submit("ore-match", 70);
        assertEquals(70, new ScoreStore(dir).best("ore-match"), "persisted across instances");
        assertFalse(Files.exists(dir.resolve("scores.json.tmp")));
    }

    @Test void corruptFileResetsAndKeepsBackup() throws IOException {
        Files.writeString(dir.resolve("scores.json"), "{not json");
        ScoreStore s = new ScoreStore(dir);
        assertEquals(0, s.best("ore-match"));
        assertEquals(LoadOutcome.RESET_CORRUPT, s.lastLoadOutcome());
        assertTrue(Files.exists(dir.resolve("scores.json.corrupt")));
        assertFalse(Files.exists(dir.resolve("scores.json")));
    }

    @Test void submitNeverThrowsWhenWriteFailsAndStillUpdatesMemory() throws IOException {
        Path blocker = dir.resolve("file");
        Files.writeString(blocker, "x");
        ScoreStore s = new ScoreStore(blocker.resolve("sub"));
        s.submit("ore-match", 5);
        assertEquals(5, s.best("ore-match"));
    }

    @Test void recordKeepsTheDeviceBestAndQueuesTheRunForItsPlayer() {
        ScoreStore s = new ScoreStore(dir);
        s.record(Game.DASH, 40, 12, "Alice");
        assertEquals(40, s.best("dash"));
        assertEquals(List.of(new Unsent(Game.DASH, 40, 12, "Alice")), s.unsent("Alice"));
        assertEquals(List.of(), s.unsent("Bob"));
        assertEquals(0, s.best("forge"));
    }

    @Test void onlyTheHighestRunOfAGameAndPlayerWaits() {
        ScoreStore s = new ScoreStore(dir);
        s.record(Game.DASH, 40, 12, "Alice");
        s.record(Game.DASH, 30, 9, "Alice");
        assertEquals(List.of(new Unsent(Game.DASH, 40, 12, "Alice")), s.unsent("Alice"));
        s.record(Game.DASH, 55, 20, "Alice");
        s.record(Game.FORGE, 7, 30, "Alice");
        assertEquals(List.of(new Unsent(Game.DASH, 55, 20, "Alice"), new Unsent(Game.FORGE, 7, 30, "Alice")),
                s.unsent("Alice"));
        assertEquals(55, s.best("dash"));
    }

    @Test void playerNamesAreComparedWithoutCase() {
        ScoreStore s = new ScoreStore(dir);
        s.record(Game.DASH, 40, 12, "Alice");
        s.record(Game.DASH, 50, 14, "ALICE");
        assertEquals(List.of(new Unsent(Game.DASH, 50, 14, "ALICE")), s.unsent("alice"));
    }

    @Test void anotherPlayerOnTheSameDeviceQueuesTheirOwnBestBelowTheDeviceBest() {
        ScoreStore s = new ScoreStore(dir);
        s.record(Game.DASH, 900, 60, "Alice");
        s.record(Game.DASH, 300, 25, "Bob");
        assertEquals(900, s.best("dash"));
        assertEquals(List.of(new Unsent(Game.DASH, 300, 25, "Bob")), s.unsent("Bob"));
        assertEquals(List.of(new Unsent(Game.DASH, 900, 60, "Alice")), s.unsent("Alice"));
    }

    @Test void aSentRunIsNotQueuedAgainUntilThatPlayerBeatsIt() {
        ScoreStore s = new ScoreStore(dir);
        s.record(Game.DASH, 40, 12, "Alice");
        s.sent(s.unsent("Alice").get(0));
        assertEquals(List.of(), s.unsent("Alice"));
        s.record(Game.DASH, 40, 11, "Alice");
        s.record(Game.DASH, 25, 8, "Alice");
        assertEquals(List.of(), s.unsent("Alice"), "a run that does not beat the player's last is not sent again");
        assertEquals(List.of(), new ScoreStore(dir).unsent("Alice"), "nor after a restart");
        s.record(Game.DASH, 41, 13, "Alice");
        assertEquals(List.of(new Unsent(Game.DASH, 41, 13, "Alice")), s.unsent("Alice"));
        s.sent(new Unsent(Game.DASH, 41, 13, "Alice"));
        s.sent(new Unsent(Game.DASH, 41, 13, "Alice"));
        assertEquals(List.of(), s.unsent("Alice"));
    }

    @Test void sentForARunThatWasSinceBeatenKeepsTheBetterRunWaiting() {
        ScoreStore s = new ScoreStore(dir);
        s.record(Game.DASH, 40, 12, "Alice");
        Unsent first = s.unsent("Alice").get(0);
        s.record(Game.DASH, 60, 18, "Alice");
        s.sent(first);
        assertEquals(List.of(new Unsent(Game.DASH, 60, 18, "Alice")), s.unsent("Alice"));
        s.sent(new Unsent(Game.FORGE, 60, 18, "Alice"));
        s.sent(null);
        assertEquals(1, s.unsent("Alice").size());
    }

    @Test void aScoreOfZeroIsNotRecordedAndANamelessRunOnlyCountsForTheDevice() {
        ScoreStore s = new ScoreStore(dir);
        s.record(Game.DASH, 0, 5, "Alice");
        s.record(Game.DASH, -3, 5, "Alice");
        assertEquals(0, s.best("dash"));
        assertEquals(List.of(), s.unsent("Alice"));
        assertFalse(Files.exists(dir.resolve("scores.json")));
        s.record(Game.DASH, 9, 5, null);
        s.record(Game.DASH, 10, 5, "  ");
        s.record(null, 10, 5, "Alice");
        assertEquals(10, s.best("dash"));
        assertEquals(List.of(), s.unsent(""));
        assertEquals(List.of(), s.unsent(null));
        s.record(Game.DASH, 4, -7, "Alice");
        assertEquals(List.of(), s.unsent("Alice"), "a negative time is no run the server would take");
    }

    @Test void aRunTheServerWouldRefuseCountsForTheDeviceButIsNotQueuedAndShadowsNothing() {
        ScoreStore s = new ScoreStore(dir);
        s.record(Game.OREMATCH, 400, 10, "Alice");
        assertEquals(400, s.best("orematch"));
        assertEquals(List.of(), s.unsent("Alice"));
        s.record(Game.OREMATCH, 300, 120, "Alice");
        assertEquals(List.of(new Unsent(Game.OREMATCH, 300, 120, "Alice")), s.unsent("Alice"));
        s.record(Game.OREMATCH, 900, 5, "Alice");
        assertEquals(900, s.best("orematch"));
        assertEquals(List.of(new Unsent(Game.OREMATCH, 300, 120, "Alice")), s.unsent("Alice"));
        s.record(Game.OREMATCH, 99_999, 60, "Alice");
        assertEquals(List.of(new Unsent(Game.OREMATCH, 300, 120, "Alice")), s.unsent("Alice"));
    }

    @Test void theMinimumSecondsIsTheBoundary() {
        ScoreStore s = new ScoreStore(dir);
        s.record(Game.OREMATCH, 100, 14, "Alice");
        assertEquals(List.of(), s.unsent("Alice"));
        s.record(Game.OREMATCH, 100, 15, "Alice");
        assertEquals(List.of(new Unsent(Game.OREMATCH, 100, 15, "Alice")), s.unsent("Alice"));
    }

    @Test void aRefusedRunIsForgottenAndALowerRunCanBeQueued() {
        ScoreStore s = new ScoreStore(dir);
        s.record(Game.DASH, 40, 12, "Alice");
        Unsent u = s.unsent("Alice").getFirst();
        s.refused(u);
        assertEquals(List.of(), s.unsent("Alice"));
        s.record(Game.DASH, 20, 10, "Alice");
        assertEquals(List.of(new Unsent(Game.DASH, 20, 10, "Alice")), s.unsent("Alice"));
        assertEquals(List.of(new Unsent(Game.DASH, 20, 10, "Alice")), new ScoreStore(dir).unsent("Alice"));
    }

    @Test void aRunLongerThanAnyLeaderboardAcceptsCountsForTheDeviceButIsNotQueued() {
        ScoreStore s = new ScoreStore(dir);
        s.record(Game.DASH, 40, Limits.SCORE_SECONDS_MAX, "Alice");
        assertEquals(List.of(new Unsent(Game.DASH, 40, Limits.SCORE_SECONDS_MAX, "Alice")), s.unsent("Alice"));
        s.record(Game.DASH, 900, Limits.SCORE_SECONDS_MAX + 1, "Alice");
        assertEquals(900, s.best("dash"));
        assertEquals(List.of(new Unsent(Game.DASH, 40, Limits.SCORE_SECONDS_MAX, "Alice")), s.unsent("Alice"),
                "the long run is neither queued nor clamped, and the shorter one still waits");
        assertEquals(900, new ScoreStore(dir).best("dash"));
    }

    @Test void theFileHoldsBestAndUnsentAndSurvivesARestart() throws IOException {
        ScoreStore s = new ScoreStore(dir);
        s.record(Game.DASH, 40, 12, "Alice");
        s.record(Game.FORGE, 7, 30, "Bob");
        s.submit("orematch", 15);
        JsonObject root = JsonParser.parseString(Files.readString(dir.resolve("scores.json"))).getAsJsonObject();
        assertEquals(Set.of("best", "unsent", "dashScoring"), root.keySet());
        assertEquals(40, root.getAsJsonObject("best").get("dash").getAsInt());
        assertEquals(15, root.getAsJsonObject("best").get("orematch").getAsInt());
        assertEquals(2, root.getAsJsonArray("unsent").size());

        ScoreStore again = new ScoreStore(dir);
        assertEquals(LoadOutcome.OK, again.lastLoadOutcome());
        assertEquals(40, again.best("dash"));
        assertEquals(15, again.best("orematch"));
        assertEquals(List.of(new Unsent(Game.DASH, 40, 12, "Alice")), again.unsent("alice"));
        assertEquals(List.of(new Unsent(Game.FORGE, 7, 30, "Bob")), again.unsent("Bob"));
    }

    @Test void anOldFlatFileLoadsAsBestAndIsRewrittenInTheNewShape() throws IOException {
        Files.writeString(dir.resolve("scores.json"), "{\"dash\":321,\"orematch\":50}");
        ScoreStore s = new ScoreStore(dir);
        assertEquals(LoadOutcome.OK, s.lastLoadOutcome());
        assertEquals(0, s.best("dash"), "a flat file is from before the new Dash: its best goes");
        assertEquals(50, s.best("orematch"));
        assertEquals(List.of(), s.unsent("Alice"));
        s.record(Game.DASH, 100, 30, "Alice");
        ScoreStore again = new ScoreStore(dir);
        assertEquals(100, again.best("dash"));
        assertEquals(50, again.best("orematch"));
        assertEquals(List.of(new Unsent(Game.DASH, 100, 30, "Alice")), again.unsent("Alice"));
    }

    @Test void aDamagedNewFileResetsAndKeepsABackup() throws IOException {
        for (String bad : List.of(
                "{\"best\":{\"dash\":\"many\"},\"unsent\":[]}",
                "{\"best\":{\"dash\":5},\"unsent\":{}}",
                "{\"best\":{\"dash\":5},\"unsent\":[7]}",
                "{\"best\":{\"dash\":5},\"unsent\":[{\"game\":\"dash\",\"score\":\"x\",\"seconds\":1,\"player\":\"A\"}]}",
                "{\"best\":{\"dash\":5},\"unsent\":[{\"game\":\"dash\",\"score\":4,\"seconds\":1}]}")) {
            Files.deleteIfExists(dir.resolve("scores.json.corrupt"));
            Files.writeString(dir.resolve("scores.json"), bad);
            ScoreStore s = new ScoreStore(dir);
            assertEquals(LoadOutcome.RESET_CORRUPT, s.lastLoadOutcome(), bad);
            assertEquals(0, s.best("dash"), bad);
            assertTrue(Files.exists(dir.resolve("scores.json.corrupt")), bad);
        }
    }

    @Test void aFileWithoutUnsentOrWithAGameThisVersionDoesNotKnowStillLoads() throws IOException {
        Files.writeString(dir.resolve("scores.json"), "{\"best\":{\"dash\":5},\"dashScoring\":2}");
        assertEquals(5, new ScoreStore(dir).best("dash"));
        Files.writeString(dir.resolve("scores.json"), "{\"best\":{\"dash\":5},\"dashScoring\":2,\"unsent\":["
                + "{\"game\":\"future\",\"score\":4,\"seconds\":1,\"player\":\"Alice\"},"
                + "{\"game\":\"dash\",\"score\":4,\"seconds\":1,\"player\":\"Alice\"}]}");
        ScoreStore s = new ScoreStore(dir);
        assertEquals(LoadOutcome.OK, s.lastLoadOutcome());
        assertEquals(List.of(new Unsent(Game.DASH, 4, 1, "Alice")), s.unsent("Alice"));
    }

    @Test void recordNeverThrowsWhenTheWriteFailsAndStillUpdatesMemory() throws IOException {
        Path blocker = dir.resolve("file");
        Files.writeString(blocker, "x");
        ScoreStore s = new ScoreStore(blocker.resolve("sub"));
        s.record(Game.DASH, 5, 3, "Alice");
        assertEquals(5, s.best("dash"));
        assertEquals(1, s.unsent("Alice").size());
        s.sent(s.unsent("Alice").get(0));
        assertEquals(List.of(), s.unsent("Alice"));
    }

    @Test void theWaitingListIsBounded() {
        ScoreStore s = new ScoreStore(dir);
        for (int i = 0; i < 400; i++) s.record(Game.DASH, 5, 3, "Player" + i);
        int waiting = 0;
        for (int i = 0; i < 400; i++) waiting += s.unsent("Player" + i).size();
        assertEquals(ScoreStore.MAX_ENTRIES, waiting);
        assertEquals(1, s.unsent("Player399").size(), "the newest are the ones kept");
    }

    private static final String OLD_FILE = "{\"best\":{\"dash\":5000,\"orematch\":900},\"unsent\":["
            + "{\"game\":\"dash\",\"score\":5000,\"seconds\":200,\"player\":\"Alice\"},"
            + "{\"game\":\"dash\",\"score\":4000,\"seconds\":200,\"player\":\"Bob\",\"sent\":true},"
            + "{\"game\":\"orematch\",\"score\":900,\"seconds\":60,\"player\":\"Alice\"},"
            + "{\"game\":\"orematch\",\"score\":800,\"seconds\":60,\"player\":\"Bob\",\"sent\":true}]}";

    @Test void anOldFileLosesItsDashScoresOnce() throws IOException {
        Path file = dir.resolve("scores.json");
        for (String old : List.of(OLD_FILE, OLD_FILE.replace("{\"best\"", "{\"dashScoring\":1,\"best\""))) {
            Files.writeString(file, old);
            ScoreStore s = new ScoreStore(dir);
            assertEquals(LoadOutcome.OK, s.lastLoadOutcome(), old);
            assertEquals(0, s.best("dash"), old);
            assertEquals(900, s.best("orematch"), old);
            assertEquals(List.of(new Unsent(Game.OREMATCH, 900, 60, "Alice")), s.unsent("Alice"), old);
            assertEquals(List.of(), s.unsent("Bob"), old);

            JsonObject root = JsonParser.parseString(Files.readString(file)).getAsJsonObject();
            assertEquals(ScoreStore.DASH_SCORING, root.get("dashScoring").getAsInt(), "saved at once: " + old);
            assertFalse(root.getAsJsonObject("best").has("dash"), old);
            assertEquals(2, root.getAsJsonArray("unsent").size(), "Ore Match's runs, the handed-over one too: " + old);

            s.record(Game.DASH, 300, 20, "Bob");
            assertEquals(List.of(new Unsent(Game.DASH, 300, 20, "Bob")), s.unsent("Bob"), old);
            String saved = Files.readString(file);
            ScoreStore again = new ScoreStore(dir);
            assertEquals(300, again.best("dash"), "loading again changes nothing: " + old);
            assertEquals(900, again.best("orematch"), old);
            assertEquals(List.of(new Unsent(Game.DASH, 300, 20, "Bob")), again.unsent("Bob"), old);
            assertEquals(saved, Files.readString(file), "nothing to reset, nothing written: " + old);
        }
    }

    @Test void aLaterDashScoringIsKeptAndNotRewritten() throws IOException {
        Path file = dir.resolve("scores.json");
        String later = "{\"best\":{\"dash\":700},\"dashScoring\":3,\"unsent\":["
                + "{\"game\":\"dash\",\"score\":700,\"seconds\":30,\"player\":\"Alice\"}]}";
        Files.writeString(file, later);
        ScoreStore s = new ScoreStore(dir);
        assertEquals(LoadOutcome.OK, s.lastLoadOutcome());
        assertEquals(700, s.best("dash"));
        assertEquals(List.of(new Unsent(Game.DASH, 700, 30, "Alice")), s.unsent("Alice"));
        assertEquals(later, Files.readString(file), "nothing to reset, nothing written");
        s.record(Game.OREMATCH, 90, 10, "Alice");
        JsonObject root = JsonParser.parseString(Files.readString(file)).getAsJsonObject();
        assertEquals(3, root.get("dashScoring").getAsInt(), "a later save keeps the later version");
        assertEquals(700, root.getAsJsonObject("best").get("dash").getAsInt());
    }

    @Test void aNonIntegerDashScoringIsTreatedAsMissing() throws IOException {
        Path file = dir.resolve("scores.json");
        for (String odd : List.of("2.5", "\"2\"", "true")) {
            Files.writeString(file, OLD_FILE.replace("{\"best\"", "{\"dashScoring\":" + odd + ",\"best\""));
            ScoreStore s = new ScoreStore(dir);
            assertEquals(LoadOutcome.OK, s.lastLoadOutcome(), odd);
            assertEquals(0, s.best("dash"), "the Dash scores are purged: " + odd);
            assertEquals(900, s.best("orematch"), odd);
            assertEquals(List.of(), s.unsent("Bob"), odd);
            JsonObject root = JsonParser.parseString(Files.readString(file)).getAsJsonObject();
            assertEquals(ScoreStore.DASH_SCORING, root.get("dashScoring").getAsInt(), "saved at once: " + odd);
            String saved = Files.readString(file);
            new ScoreStore(dir);
            assertEquals(saved, Files.readString(file), "only once: " + odd);
        }
    }

    @Test void anUnreadableFileIsNotRewrittenForTheReset() throws IOException {
        Path file = dir.resolve("scores.json");
        byte[] old = (OLD_FILE + "é").getBytes(java.nio.charset.StandardCharsets.ISO_8859_1);
        Files.write(file, old);
        Files.createDirectories(dir.resolve("scores.json.corrupt").resolve("keep"));
        ScoreStore s = new ScoreStore(dir);
        assertEquals(LoadOutcome.UNREADABLE, s.lastLoadOutcome());
        s.record(Game.DASH, 300, 20, "Alice");
        assertTrue(java.util.Arrays.equals(old, Files.readAllBytes(file)), "the file is left as it was");
        assertFalse(Files.exists(dir.resolve("scores.json.tmp")));
    }

    @Test void aNewFileCarriesTheDashScoringVersion() throws IOException {
        ScoreStore s = new ScoreStore(dir);
        assertEquals(LoadOutcome.MISSING, s.lastLoadOutcome());
        s.record(Game.DASH, 300, 20, "Alice");
        JsonObject root = JsonParser.parseString(Files.readString(dir.resolve("scores.json"))).getAsJsonObject();
        assertEquals(ScoreStore.DASH_SCORING, root.get("dashScoring").getAsInt());
        ScoreStore again = new ScoreStore(dir);
        assertEquals(300, again.best("dash"), "a file at the version keeps its Dash scores");
        assertEquals(List.of(new Unsent(Game.DASH, 300, 20, "Alice")), again.unsent("Alice"));
        assertEquals(2, ScoreStore.DASH_SCORING);
    }
}
