package com.elongatedorange.ophone.core.call;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.elongatedorange.ophone.core.call.CallLogEntry.Outcome;
import com.elongatedorange.ophone.core.data.LoadOutcome;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class CallLogTest {
    private static final UUID BOB = UUID.fromString("00000000-0000-0000-0000-0000000000b0");
    private static final UUID AMY = UUID.fromString("00000000-0000-0000-0000-000000000001");

    @TempDir Path dir;

    private static CallLogEntry entry(long at) {
        return new CallLogEntry(List.of(BOB), List.of("Bob"), false, Outcome.ANSWERED, at, 42, true);
    }

    @Test
    void missingFileIsEmpty() {
        CallLog log = new CallLog(dir);
        assertEquals(List.of(), log.entries());
        assertEquals(LoadOutcome.MISSING, log.lastLoadOutcome());
        assertFalse(Files.exists(dir.resolve("calls.json")), "nothing is created until the first write");
    }

    @Test
    void entriesAreNewestFirstAndSurviveReload() {
        CallLog log = new CallLog(dir);
        CallLogEntry first = entry(1000);
        CallLogEntry second = new CallLogEntry(List.of(BOB, AMY), List.of("Bob", "Amy"), true, Outcome.MISSED,
                2000, 0, false);
        assertTrue(log.add(first));
        assertTrue(log.add(second));
        assertEquals(List.of(second, first), log.entries());

        CallLog again = new CallLog(dir);
        assertEquals(List.of(second, first), again.entries());
        assertEquals(LoadOutcome.OK, again.lastLoadOutcome());
    }

    @Test
    void keepsAtMostOneHundred() {
        CallLog log = new CallLog(dir);
        for (int i = 0; i < 105; i++) {
            assertTrue(log.add(entry(i)));
        }
        assertEquals(CallLog.MAX_ENTRIES, log.entries().size());
        assertEquals(104, log.entries().getFirst().at());
        assertEquals(5, log.entries().getLast().at());
        assertEquals(100, new CallLog(dir).entries().size());
    }

    @Test
    void storesOnlyPeersNamesDirectionOutcomeTimeDurationAndVideo() throws IOException {
        new CallLog(dir).add(entry(1000));
        JsonObject root = JsonParser.parseString(Files.readString(dir.resolve("calls.json"))).getAsJsonObject();
        JsonObject e = root.getAsJsonArray("calls").get(0).getAsJsonObject();
        assertEquals(Set.of("peers", "names", "incoming", "outcome", "at", "duration", "video"), e.keySet());
    }

    @Test
    void damagedFileIsSetAsideAndTheLogStartsEmpty() throws IOException {
        Files.writeString(dir.resolve("calls.json"), "not json {");
        CallLog log = new CallLog(dir);
        assertEquals(List.of(), log.entries());
        assertEquals(LoadOutcome.RESET_CORRUPT, log.lastLoadOutcome());
        assertEquals("not json {", Files.readString(dir.resolve("calls.json.corrupt")));
        assertTrue(log.add(entry(5)));
        assertEquals(1, new CallLog(dir).entries().size());
    }

    @Test
    void wrongShapeCountsAsDamaged() throws IOException {
        Files.writeString(dir.resolve("calls.json"), "[1,2,3]");
        CallLog log = new CallLog(dir);
        assertEquals(List.of(), log.entries());
        assertEquals(LoadOutcome.RESET_CORRUPT, log.lastLoadOutcome());
    }

    @Test
    void invalidEntriesAreSkipped() throws IOException {
        new CallLog(dir).add(entry(1000));
        String good = Files.readString(dir.resolve("calls.json"));
        String bad = good.replace("\"calls\":[", "\"calls\":[{\"peers\":[\"nope\"],\"names\":[\"x\"]},"
                + "{\"peers\":[],\"names\":[],\"incoming\":true,\"outcome\":\"MISSED\",\"at\":1,\"duration\":0,"
                + "\"video\":false},"
                + "{\"peers\":[\"" + BOB + "\"],\"names\":[\"a\",\"b\"],\"incoming\":true,\"outcome\":\"MISSED\","
                + "\"at\":1,\"duration\":0,\"video\":false},"
                + "{\"peers\":[\"" + BOB + "\"],\"names\":[\"a\"],\"incoming\":true,\"outcome\":\"LOUD\","
                + "\"at\":1,\"duration\":0,\"video\":false},");
        Files.writeString(dir.resolve("calls.json"), bad);
        CallLog log = new CallLog(dir);
        assertEquals(List.of(entry(1000)), log.entries());
        assertEquals(LoadOutcome.PARTIALLY_RECOVERED, log.lastLoadOutcome());
    }

    @Test
    void anUnreadableFileIsNeverOverwrittenWhileItCanStillBeMovedAside() throws IOException {
        Files.createDirectories(dir.resolve("calls.json"));
        CallLog log = new CallLog(dir);
        assertEquals(List.of(), log.entries());
        assertEquals(LoadOutcome.UNREADABLE, log.lastLoadOutcome());
        assertTrue(log.add(entry(7)));
        assertTrue(Files.isDirectory(dir.resolve("calls.json.corrupt")));
        assertEquals(List.of(entry(7)), new CallLog(dir).entries());
    }
}
