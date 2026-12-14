package com.elongatedorange.ophone.core.data;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.google.gson.JsonPrimitive;
import com.elongatedorange.ophone.core.games.dash.Chaser;
import com.elongatedorange.ophone.core.games.dash.Mount;
import com.elongatedorange.ophone.core.games.dash.PowerUp;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class DashStoreTest {
    @TempDir Path dir;

    private static void assertStarter(DashStore s) {
        assertEquals(0, s.diamonds());
        assertTrue(s.owns(Chaser.ZOMBIE));
        assertTrue(s.owns(Mount.PIG));
        assertFalse(s.owns(Chaser.WARDEN));
        assertFalse(s.owns(Mount.HORSE));
        assertEquals(Chaser.ZOMBIE, s.chaser());
        assertEquals(Mount.PIG, s.mount());
        for (PowerUp p : PowerUp.values()) {
            assertEquals(1, s.level(p));
        }
        assertEquals(0, s.saddles());
        assertEquals(0, s.totems());
    }

    @Test void aNewStoreIsTheStarterState() {
        DashStore s = new DashStore(dir);
        assertStarter(s);
        assertEquals(LoadOutcome.MISSING, s.lastLoadOutcome());
        assertTrue(s.writable());
        assertStarter(DashStore.inMemory());
        assertFalse(Files.exists(dir.resolve("dash.json")), "nothing is written until something changes");
    }

    @Test void writesSurviveAReload() throws IOException {
        DashStore s = new DashStore(dir);
        s.credit(1000);
        assertTrue(s.spend(400));
        assertTrue(s.unlock(Chaser.CREEPER));
        assertTrue(s.unlock(Mount.CAMEL));
        assertTrue(s.select(Chaser.CREEPER));
        assertTrue(s.select(Mount.CAMEL));
        assertTrue(s.setLevel(PowerUp.ALLAY, 4));
        assertTrue(s.addSaddles(3));
        assertTrue(s.addTotems(2));
        DashStore r = new DashStore(dir);
        assertEquals(LoadOutcome.OK, r.lastLoadOutcome());
        assertEquals(600, r.diamonds());
        assertTrue(r.owns(Chaser.CREEPER));
        assertTrue(r.owns(Mount.CAMEL));
        assertEquals(Chaser.CREEPER, r.chaser());
        assertEquals(Mount.CAMEL, r.mount());
        assertEquals(4, r.level(PowerUp.ALLAY));
        assertEquals(1, r.level(PowerUp.ELYTRA));
        assertEquals(3, r.saddles());
        assertEquals(2, r.totems());
        assertTrue(Files.exists(dir.resolve("dash.json")));
        assertFalse(Files.exists(dir.resolve("dash.json.tmp")));
        assertTrue(Files.readString(dir.resolve("dash.json")).contains("\"version\":1"));
    }

    @Test void aCorruptFileIsSetAsideAndStartsFresh() throws IOException {
        Files.writeString(dir.resolve("dash.json"), "{not json");
        DashStore s = new DashStore(dir);
        assertStarter(s);
        assertEquals(LoadOutcome.RESET_CORRUPT, s.lastLoadOutcome());
        assertTrue(Files.exists(dir.resolve("dash.json.corrupt")));
        assertFalse(Files.exists(dir.resolve("dash.json")));
        assertTrue(s.writable());
        s.credit(5);
        assertEquals(5, new DashStore(dir).diamonds());
    }

    @Test void anUnreadableFileIsNeverOverwritten() throws IOException {
        Files.createDirectory(dir.resolve("dash.json"));
        DashStore s = new DashStore(dir);
        assertEquals(LoadOutcome.UNREADABLE, s.lastLoadOutcome());
        assertStarter(s);
        assertFalse(s.writable());
        assertFalse(s.spend(0));
        assertFalse(s.credit(10));
        assertFalse(s.unlock(Chaser.WARDEN));
        assertFalse(s.unlock(Mount.CAMEL));
        assertFalse(s.select(Mount.PIG));
        assertFalse(s.setLevel(PowerUp.ELYTRA, 3));
        assertFalse(s.addSaddles(1));
        assertFalse(s.addTotems(1));
        assertStarter(s);
        assertTrue(Files.isDirectory(dir.resolve("dash.json")));
        assertFalse(Files.exists(dir.resolve("dash.json.tmp")));
        assertFalse(Files.exists(dir.resolve("dash.json.corrupt")));
    }

    @Test void aFailedWriteIsSwallowed() throws IOException {
        Path blocker = dir.resolve("file");
        Files.writeString(blocker, "x");
        DashStore s = new DashStore(blocker.resolve("sub"));
        assertTrue(s.credit(50));
        assertEquals(50, s.diamonds(), "memory still updated");
        assertTrue(s.spend(20));
        assertEquals(30, s.diamonds());
    }

    @Test void selectingNeedsOwning() {
        DashStore s = new DashStore(dir);
        assertFalse(s.select(Chaser.WITHER));
        assertFalse(s.select(Mount.STRIDER));
        assertEquals(Chaser.ZOMBIE, s.chaser());
        assertEquals(Mount.PIG, s.mount());
        s.unlock(Chaser.WITHER);
        assertEquals(Chaser.ZOMBIE, s.chaser(), "unlocking does not select");
        assertTrue(s.select(Chaser.WITHER));
        assertEquals(Chaser.WITHER, s.chaser());
        assertFalse(s.spend(1), "no diamonds");
        s.credit(10);
        assertFalse(s.spend(11));
        assertEquals(10, s.diamonds());
        assertTrue(s.spend(10));
        assertEquals(0, s.diamonds());
        assertFalse(s.spend(-1));
        assertFalse(s.credit(-1));
        assertEquals(0, s.diamonds());
    }

    @Test void countsClamp() {
        DashStore s = new DashStore(dir);
        s.addSaddles(500);
        s.addTotems(98);
        s.addTotems(5);
        assertEquals(99, s.saddles());
        assertEquals(99, s.totems());
        s.addSaddles(-500);
        assertEquals(0, s.saddles());
        s.setLevel(PowerUp.FORTUNE, 99);
        assertEquals(DashStore.MAX_LEVEL, s.level(PowerUp.FORTUNE));
        s.setLevel(PowerUp.FORTUNE, -3);
        assertEquals(1, s.level(PowerUp.FORTUNE));
        s.credit(Integer.MAX_VALUE);
        s.credit(Integer.MAX_VALUE);
        assertEquals(Integer.MAX_VALUE, s.diamonds());
    }

    @Test void unknownNamesAreIgnored() throws IOException {
        Files.writeString(dir.resolve("dash.json"), """
                {"version":1,"diamonds":70,"chasers":["ZOMBIE","CREEPER","GHAST"],"mounts":["PIG","DRAGON"],
                 "chaser":"GHAST","mount":"DRAGON","levels":{"ELYTRA":3,"NOPE":4,"ALLAY":9},
                 "saddles":120,"totems":2,"future":true}""");
        DashStore s = new DashStore(dir);
        assertEquals(LoadOutcome.OK, s.lastLoadOutcome());
        assertEquals(70, s.diamonds());
        assertTrue(s.owns(Chaser.CREEPER));
        assertEquals(Chaser.ZOMBIE, s.chaser(), "an unknown selection falls back to the starter");
        assertEquals(Mount.PIG, s.mount());
        assertEquals(3, s.level(PowerUp.ELYTRA));
        assertEquals(5, s.level(PowerUp.ALLAY));
        assertEquals(99, s.saddles());
        assertEquals(2, s.totems());
    }

    private static void assertEveryWriteRefused(DashStore s) {
        assertFalse(s.credit(10));
        assertFalse(s.spend(0));
        assertFalse(s.unlock(Chaser.WARDEN));
        assertFalse(s.unlock(Mount.CAMEL));
        assertFalse(s.select(Chaser.ZOMBIE));
        assertFalse(s.select(Mount.PIG));
        assertFalse(s.setLevel(PowerUp.ELYTRA, 3));
        assertFalse(s.addSaddles(1));
        assertFalse(s.addTotems(1));
    }

    @Test void aNewerVersionsFileIsLeftAsItIs() throws IOException {
        String newer = """
                {"version":2,"diamonds":"lots","chasers":{"ZOMBIE":true},"levels":[1,2],"wallet":{"gems":5}}""";
        Path file = dir.resolve("dash.json");
        Files.writeString(file, newer);
        byte[] before = Files.readAllBytes(file);
        DashStore s = new DashStore(dir);
        assertEquals(LoadOutcome.UNREADABLE, s.lastLoadOutcome());
        assertTrue(s.fromNewerVersion());
        assertFalse(s.writable());
        assertStarter(s);
        assertEveryWriteRefused(s);
        assertStarter(s);
        assertArrayEquals(before, Files.readAllBytes(file), "byte for byte as it was");
        assertFalse(Files.exists(dir.resolve("dash.json.corrupt")));
        assertFalse(Files.exists(dir.resolve("dash.json.tmp")));

        Files.writeString(file, "{\"version\":1E400}");
        assertEquals(LoadOutcome.UNREADABLE, new DashStore(dir).lastLoadOutcome());
        assertFalse(new DashStore(dir).writable());
    }

    @Test void thisVersionsFileIsNotFromANewerOne() throws IOException {
        assertFalse(new DashStore(dir).fromNewerVersion());
        Files.createDirectory(dir.resolve("other"));
        Files.createDirectory(dir.resolve("other").resolve("dash.json"));
        DashStore unreadable = new DashStore(dir.resolve("other"));
        assertEquals(LoadOutcome.UNREADABLE, unreadable.lastLoadOutcome());
        assertFalse(unreadable.fromNewerVersion(), "unreadable for another reason");
        Files.writeString(dir.resolve("dash.json"), "{\"version\":1,\"diamonds\":4}");
        DashStore s = new DashStore(dir);
        assertEquals(LoadOutcome.OK, s.lastLoadOutcome());
        assertFalse(s.fromNewerVersion());
        Files.writeString(dir.resolve("dash.json"), "{\"diamonds\":4}");
        assertEquals(LoadOutcome.OK, new DashStore(dir).lastLoadOutcome(), "no version is the first");
    }

    @Test void aVersionThatIsNotANumberIsCorrupt() throws IOException {
        Files.writeString(dir.resolve("dash.json"), "{\"version\":\"2\",\"diamonds\":4}");
        DashStore s = new DashStore(dir);
        assertEquals(LoadOutcome.RESET_CORRUPT, s.lastLoadOutcome());
        assertTrue(Files.exists(dir.resolve("dash.json.corrupt")));
        assertStarter(s);
    }

    @Test void unknownNamesAndLevelsSurviveAWrite() throws IOException {
        Files.writeString(dir.resolve("dash.json"), """
                {"version":1,"diamonds":70,"chasers":["ZOMBIE","CREEPER","GHAST"],"mounts":["PIG","DRAGON"],
                 "chaser":"GHAST","mount":"DRAGON","levels":{"ELYTRA":3,"MAGNET":4,"SHIELD":{"tier":2,"on":true}},
                 "saddles":1,"totems":2,"hats":["TOP"]}""");
        DashStore s = new DashStore(dir);
        assertEquals(LoadOutcome.OK, s.lastLoadOutcome());
        assertEquals(Chaser.ZOMBIE, s.chaser(), "an unknown choice plays as the starter");
        assertEquals(Mount.PIG, s.mount());
        assertTrue(s.credit(5));

        JsonObject saved = JsonParser.parseString(Files.readString(dir.resolve("dash.json"))).getAsJsonObject();
        assertEquals(75, saved.get("diamonds").getAsInt());
        assertTrue(saved.getAsJsonArray("chasers").contains(new JsonPrimitive("GHAST")), saved.toString());
        assertTrue(saved.getAsJsonArray("chasers").contains(new JsonPrimitive("CREEPER")));
        assertTrue(saved.getAsJsonArray("mounts").contains(new JsonPrimitive("DRAGON")), saved.toString());
        assertEquals("GHAST", saved.get("chaser").getAsString(), "the newer choice is kept in the file");
        assertEquals("DRAGON", saved.get("mount").getAsString());
        JsonObject levels = saved.getAsJsonObject("levels");
        assertEquals(3, levels.get("ELYTRA").getAsInt());
        assertEquals(4, levels.get("MAGNET").getAsInt());
        assertEquals(JsonParser.parseString("{\"tier\":2,\"on\":true}"), levels.get("SHIELD"));
        assertEquals(JsonParser.parseString("[\"TOP\"]"), saved.get("hats"), "an unknown key is kept too");

        DashStore r = new DashStore(dir);
        assertEquals(LoadOutcome.OK, r.lastLoadOutcome());
        assertTrue(r.select(Chaser.CREEPER));
        saved = JsonParser.parseString(Files.readString(dir.resolve("dash.json"))).getAsJsonObject();
        assertEquals("CREEPER", saved.get("chaser").getAsString(), "choosing something else replaces it");
        assertEquals("DRAGON", saved.get("mount").getAsString());
        assertTrue(saved.getAsJsonArray("chasers").contains(new JsonPrimitive("GHAST")));
        assertEquals(JsonParser.parseString("{\"tier\":2,\"on\":true}"), saved.getAsJsonObject("levels").get("SHIELD"));
        assertTrue(r.select(Mount.PIG));
        saved = JsonParser.parseString(Files.readString(dir.resolve("dash.json"))).getAsJsonObject();
        assertEquals("PIG", saved.get("mount").getAsString(), "even choosing the starter it already plays as");
        assertTrue(saved.getAsJsonArray("mounts").contains(new JsonPrimitive("DRAGON")));
    }

    @Test void anUnknownLevelOfAnyShapeIsNotDamage() throws IOException {
        Files.writeString(dir.resolve("dash.json"), """
                {"version":1,"diamonds":900,"levels":{"SHIELD":{"tier":2},"MAGNET":"high","ALLAY":4}}""");
        DashStore s = new DashStore(dir);
        assertEquals(LoadOutcome.OK, s.lastLoadOutcome());
        assertEquals(900, s.diamonds(), "the wallet is kept");
        assertEquals(4, s.level(PowerUp.ALLAY));
        assertFalse(Files.exists(dir.resolve("dash.json.corrupt")));
    }

    @Test void aKnownFieldOfTheWrongTypeIsCorrupt() throws IOException {
        for (String bad : new String[] {
                "{\"diamonds\":\"lots\"}", "{\"saddles\":1.5}", "{\"chasers\":\"ZOMBIE\"}", "{\"chasers\":[3]}",
                "{\"mount\":7}", "{\"levels\":{\"ALLAY\":\"high\"}}", "{\"levels\":[2]}"}) {
            Files.deleteIfExists(dir.resolve("dash.json.corrupt"));
            Files.writeString(dir.resolve("dash.json"), bad);
            DashStore s = new DashStore(dir);
            assertEquals(LoadOutcome.RESET_CORRUPT, s.lastLoadOutcome(), bad);
            assertTrue(Files.exists(dir.resolve("dash.json.corrupt")), bad);
            assertStarter(s);
        }
    }

    @Test void aLoadProblemIsPutInWords() throws IOException {
        assertNull(new DashStore(dir).loadProblem(), "no file");
        assertNull(DashStore.inMemory().loadProblem());
        Files.writeString(dir.resolve("dash.json"), "{\"version\":1}");
        assertNull(new DashStore(dir).loadProblem(), "read");

        Files.writeString(dir.resolve("dash.json"), "{not json");
        String corrupt = new DashStore(dir).loadProblem();
        assertNotNull(corrupt);
        assertTrue(corrupt.contains("damaged"), corrupt);

        Files.writeString(dir.resolve("dash.json"), "{\"version\":2}");
        String newer = new DashStore(dir).loadProblem();
        assertNotNull(newer);
        assertTrue(newer.contains("newer"), newer);
        assertTrue(newer.contains("not be saved"), newer);

        Files.delete(dir.resolve("dash.json"));
        Files.createDirectory(dir.resolve("dash.json"));
        String unreadable = new DashStore(dir).loadProblem();
        assertNotNull(unreadable);
        assertTrue(unreadable.contains("could not be read"), unreadable);
        assertTrue(unreadable.contains("not be saved"), unreadable);
    }

    @Test void negativeCountsLoadAsNone() throws IOException {
        Files.writeString(dir.resolve("dash.json"), """
                {"version":1,"diamonds":-40,"chasers":["CREEPER"],"saddles":-2,"totems":-1}""");
        DashStore s = new DashStore(dir);
        assertEquals(LoadOutcome.OK, s.lastLoadOutcome());
        assertEquals(0, s.diamonds());
        assertEquals(0, s.saddles());
        assertEquals(0, s.totems());
        assertTrue(s.owns(Chaser.CREEPER), "the unlocks are kept");
        assertFalse(Files.exists(dir.resolve("dash.json.corrupt")));
    }
}
