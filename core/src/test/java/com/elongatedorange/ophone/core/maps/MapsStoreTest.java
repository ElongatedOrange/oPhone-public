package com.elongatedorange.ophone.core.maps;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.elongatedorange.ophone.core.data.LoadOutcome;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class MapsStoreTest {
    private static final String WORLD = "w-New_World-0a1b2c3d";
    private static final String OTHER = "s-0123456789abcdef01234567";
    private static final String OVERWORLD = "minecraft:overworld";
    private static final String NETHER = "minecraft:the_nether";

    @TempDir Path dir;

    private Path file(String worldKey) {
        return dir.resolve(worldKey + ".json");
    }

    @Test void aNewWorldIsEmptyAndNothingIsWrittenUntilSomethingChanges() {
        MapsStore s = new MapsStore(dir.resolve("maps"));
        assertEquals(List.of(), s.waypoints(WORLD));
        assertEquals(List.of(), s.deaths(WORLD));
        assertEquals(Optional.empty(), s.target(WORLD));
        assertFalse(Files.exists(dir.resolve("maps")));
    }

    @Test void addedWaypointsAreListedInTheOrderTheyWereAddedAndSurviveARestart() {
        MapsStore s = new MapsStore(dir);
        Waypoint home = s.add(WORLD, "Home", OVERWORLD, 10, 64, -20).orElseThrow();
        Waypoint portal = s.add(WORLD, "Portal", NETHER, -3, 70, 8).orElseThrow();
        assertEquals("Home", home.name());
        assertEquals(OVERWORLD, home.dimension());
        assertEquals(10, home.x());
        assertEquals(64, home.y());
        assertEquals(-20, home.z());
        assertNotEquals(home.id(), portal.id());
        assertEquals(List.of(home, portal), s.waypoints(WORLD));
        assertTrue(Files.exists(file(WORLD)));
        assertFalse(Files.exists(dir.resolve(WORLD + ".json.tmp")), "written through a temp file that is gone");
        assertEquals(List.of(home, portal), new MapsStore(dir).waypoints(WORLD));
    }

    @Test void eachWorldHasItsOwnFile() {
        MapsStore s = new MapsStore(dir);
        Waypoint a = s.add(WORLD, "Home", OVERWORLD, 1, 2, 3).orElseThrow();
        Waypoint b = s.add(OTHER, "Spawn", OVERWORLD, 4, 5, 6).orElseThrow();
        assertEquals(List.of(a), s.waypoints(WORLD));
        assertEquals(List.of(b), s.waypoints(OTHER));
        assertTrue(Files.exists(file(WORLD)));
        assertTrue(Files.exists(file(OTHER)));
    }

    @Test void theListsHandedOutCannotBeChanged() {
        MapsStore s = new MapsStore(dir);
        s.add(WORLD, "Home", OVERWORLD, 1, 2, 3);
        s.recordDeath(WORLD, new Death(OVERWORLD, 1, 2, 3, 5L));
        assertThrows(UnsupportedOperationException.class, () -> s.waypoints(WORLD).clear());
        assertThrows(UnsupportedOperationException.class, () -> s.deaths(WORLD).clear());
    }

    @Test void aNameIsOneToThirtyTwoCharactersWithoutControlCharacters() {
        MapsStore s = new MapsStore(dir);
        assertTrue(s.add(WORLD, "x", OVERWORLD, 0, 0, 0).isPresent());
        assertTrue(s.add(WORLD, "x".repeat(MapsStore.NAME_MAX), OVERWORLD, 0, 0, 0).isPresent());
        assertEquals(32, MapsStore.NAME_MAX);
        assertEquals("Mine shaft", s.add(WORLD, "  Mine shaft ", OVERWORLD, 0, 0, 0).orElseThrow().name());
        for (String bad : new String[] {null, "", "   ", "x".repeat(33), "a\nb", "a\tb", "a\u0000b", "a\u007fb",
                "a\u202eb", "a\u2028b", "\ud83d"}) {
            assertEquals(Optional.empty(), s.add(WORLD, bad, OVERWORLD, 0, 0, 0), String.valueOf(bad));
        }
        assertEquals(3, s.waypoints(WORLD).size());
    }

    @Test void aWaypointNeedsAWellFormedWorldKeyAndADimension() {
        MapsStore s = new MapsStore(dir);
        for (String badKey : new String[] {null, "", "../x", "a/b", "a\\b", "a.b", "C:x", "x".repeat(200)}) {
            assertEquals(Optional.empty(), s.add(badKey, "Home", OVERWORLD, 0, 0, 0), String.valueOf(badKey));
            assertEquals(List.of(), s.waypoints(badKey));
            assertEquals(List.of(), s.deaths(badKey));
            assertEquals(Optional.empty(), s.target(badKey));
            s.recordDeath(badKey, new Death(OVERWORLD, 0, 0, 0, 1L));
            s.setTarget(badKey, "x");
            s.rename(badKey, "x", "y");
            s.remove(badKey, "x");
        }
        for (String badDimension : new String[] {null, "", "a\nb", "a\u0000b", "x".repeat(257)}) {
            assertEquals(Optional.empty(), s.add(WORLD, "Home", badDimension, 0, 0, 0), String.valueOf(badDimension));
        }
        try (Stream<Path> files = Files.walk(dir)) {
            assertEquals(List.of(), files.filter(Files::isRegularFile).toList(), "nothing was written anywhere");
        } catch (IOException e) {
            throw new AssertionError(e);
        }
    }

    @Test void noMoreThanAHundredWaypointsAreKeptPerWorld() {
        MapsStore s = new MapsStore(dir);
        assertEquals(100, MapsStore.WAYPOINTS_MAX);
        Set<String> ids = new HashSet<>();
        for (int i = 0; i < 100; i++) {
            ids.add(s.add(WORLD, "Point " + i, OVERWORLD, i, 64, -i).orElseThrow().id());
        }
        assertEquals(100, ids.size());
        assertEquals(Optional.empty(), s.add(WORLD, "One too many", OVERWORLD, 0, 0, 0));
        assertEquals(100, s.waypoints(WORLD).size());
        assertTrue(s.add(OTHER, "Elsewhere", OVERWORLD, 0, 0, 0).isPresent(), "the limit is per world");
        s.remove(WORLD, s.waypoints(WORLD).get(0).id());
        assertTrue(s.add(WORLD, "Room again", OVERWORLD, 0, 0, 0).isPresent());
        assertEquals(100, new MapsStore(dir).waypoints(WORLD).size());
    }

    @Test void waypointsGetColoursFromThePaletteInTurn() {
        MapsStore s = new MapsStore(dir);
        List<Integer> seen = new ArrayList<>();
        for (int i = 0; i < MapsStore.COLOURS.size(); i++) {
            seen.add(s.add(WORLD, "P" + i, OVERWORLD, 0, 0, 0).orElseThrow().colour());
        }
        assertEquals(MapsStore.COLOURS, seen);
        for (int colour : seen) {
            assertEquals(0xFF, colour >>> 24, "opaque");
        }
        Waypoint third = s.waypoints(WORLD).get(2);
        s.remove(WORLD, third.id());
        assertEquals(third.colour(), s.add(WORLD, "Again", OVERWORLD, 0, 0, 0).orElseThrow().colour());
    }

    @Test void renameChangesOnlyTheNameAndIgnoresABadNameOrAnUnknownId() {
        MapsStore s = new MapsStore(dir);
        Waypoint home = s.add(WORLD, "Home", OVERWORLD, 10, 64, -20).orElseThrow();
        Waypoint farm = s.add(WORLD, "Farm", OVERWORLD, 1, 2, 3).orElseThrow();
        s.rename(WORLD, home.id(), " Base ");
        Waypoint base = new Waypoint(home.id(), "Base", OVERWORLD, 10, 64, -20, home.colour());
        assertEquals(List.of(base, farm), s.waypoints(WORLD));
        s.rename(WORLD, home.id(), "");
        s.rename(WORLD, home.id(), "x".repeat(33));
        s.rename(WORLD, home.id(), null);
        s.rename(WORLD, "no-such-id", "Other");
        s.rename(WORLD, null, "Other");
        assertEquals(List.of(base, farm), s.waypoints(WORLD));
        assertEquals(List.of(base, farm), new MapsStore(dir).waypoints(WORLD));
    }

    @Test void removeTakesTheWaypointAwayAndIgnoresAnUnknownId() {
        MapsStore s = new MapsStore(dir);
        Waypoint home = s.add(WORLD, "Home", OVERWORLD, 10, 64, -20).orElseThrow();
        Waypoint farm = s.add(WORLD, "Farm", OVERWORLD, 1, 2, 3).orElseThrow();
        s.remove(WORLD, "no-such-id");
        s.remove(WORLD, null);
        s.remove(WORLD, home.id());
        s.remove(WORLD, home.id());
        assertEquals(List.of(farm), s.waypoints(WORLD));
        assertEquals(List.of(farm), new MapsStore(dir).waypoints(WORLD));
    }

    @Test void theTargetIsAWaypointOfTheWorldAndSurvivesARestart() {
        MapsStore s = new MapsStore(dir);
        Waypoint home = s.add(WORLD, "Home", OVERWORLD, 10, 64, -20).orElseThrow();
        Waypoint farm = s.add(WORLD, "Farm", OVERWORLD, 1, 2, 3).orElseThrow();
        assertEquals(Optional.empty(), s.target(WORLD));
        s.setTarget(WORLD, farm.id());
        assertEquals(Optional.of(farm), s.target(WORLD));
        assertEquals(Optional.of(farm), new MapsStore(dir).target(WORLD));
        s.setTarget(WORLD, home.id());
        assertEquals(Optional.of(home), s.target(WORLD));
        s.setTarget(WORLD, "no-such-id");
        assertEquals(Optional.of(home), s.target(WORLD), "an unknown id changes nothing");
        s.setTarget(WORLD, null);
        assertEquals(Optional.empty(), s.target(WORLD));
        assertEquals(Optional.empty(), new MapsStore(dir).target(WORLD));
    }

    @Test void theTargetFollowsARenameAndIsClearedWhenItsWaypointIsRemoved() {
        MapsStore s = new MapsStore(dir);
        Waypoint home = s.add(WORLD, "Home", OVERWORLD, 10, 64, -20).orElseThrow();
        Waypoint farm = s.add(WORLD, "Farm", OVERWORLD, 1, 2, 3).orElseThrow();
        s.setTarget(WORLD, home.id());
        s.rename(WORLD, home.id(), "Base");
        assertEquals("Base", s.target(WORLD).orElseThrow().name());
        s.remove(WORLD, farm.id());
        assertEquals(home.id(), s.target(WORLD).orElseThrow().id(), "removing another waypoint keeps the target");
        s.remove(WORLD, home.id());
        assertEquals(Optional.empty(), s.target(WORLD));
        assertEquals(Optional.empty(), new MapsStore(dir).target(WORLD));
        Waypoint again = s.add(WORLD, "Home", OVERWORLD, 10, 64, -20).orElseThrow();
        assertNotEquals(home.id(), again.id());
        assertEquals(Optional.empty(), s.target(WORLD), "a new waypoint never inherits the old target");
    }

    @Test void theTargetOfOneWorldIsNotTheTargetOfAnother() {
        MapsStore s = new MapsStore(dir);
        Waypoint home = s.add(WORLD, "Home", OVERWORLD, 10, 64, -20).orElseThrow();
        s.setTarget(OTHER, home.id());
        assertEquals(Optional.empty(), s.target(OTHER));
        s.setTarget(WORLD, home.id());
        assertEquals(Optional.empty(), s.target(OTHER));
    }

    @Test void deathsAreListedNewestFirstAndOnlyTwentyAreKept() {
        MapsStore s = new MapsStore(dir);
        assertEquals(20, MapsStore.DEATHS_MAX);
        for (int i = 0; i < 25; i++) {
            s.recordDeath(WORLD, new Death(OVERWORLD, i, 64, -i, 1000L + i));
        }
        List<Death> deaths = s.deaths(WORLD);
        assertEquals(20, deaths.size());
        assertEquals(new Death(OVERWORLD, 24, 64, -24, 1024L), deaths.get(0));
        assertEquals(new Death(OVERWORLD, 5, 64, -5, 1005L), deaths.get(19));
        assertEquals(deaths, new MapsStore(dir).deaths(WORLD));
        assertEquals(List.of(), s.deaths(OTHER));
    }

    @Test void everyDeathIsKeptEvenASecondOneAtTheSameBlock() {
        MapsStore s = new MapsStore(dir);
        s.recordDeath(WORLD, new Death(NETHER, 9, 9, 9, 20L));
        s.recordDeath(WORLD, new Death(NETHER, 9, 9, 9, 30L));
        s.recordDeath(WORLD, new Death(NETHER, 9, 9, 9, 30L));
        assertEquals(List.of(new Death(NETHER, 9, 9, 9, 30L), new Death(NETHER, 9, 9, 9, 30L),
                new Death(NETHER, 9, 9, 9, 20L)), s.deaths(WORLD));
        assertEquals(s.deaths(WORLD), new MapsStore(dir).deaths(WORLD));
    }

    @Test void aPlaceInADimensionTheWireWouldRefuseIsStillKeptHereButCannotBeShared() {
        MapsStore s = new MapsStore(dir);
        String odd = "SomeMod:Deep Dark/" + "x".repeat(80);
        Waypoint w = s.add(WORLD, "Far", odd, 40_000_000, 5000, 0).orElseThrow();
        s.recordDeath(WORLD, new Death(odd, 1, 2, 3, 5L));
        assertFalse(Places.shareable(w));
        assertFalse(Places.shareable(s.deaths(WORLD).get(0)));
        MapsStore again = new MapsStore(dir);
        assertEquals(List.of(w), again.waypoints(WORLD));
        assertEquals(List.of(new Death(odd, 1, 2, 3, 5L)), again.deaths(WORLD));
        assertTrue(Places.shareable(s.add(WORLD, "Near", OVERWORLD, 1, 2, 3).orElseThrow()));
    }

    @Test void aDeathWithoutADimensionIsIgnored() {
        MapsStore s = new MapsStore(dir);
        s.recordDeath(WORLD, null);
        s.recordDeath(WORLD, new Death(null, 1, 2, 3, 10L));
        s.recordDeath(WORLD, new Death("", 1, 2, 3, 10L));
        s.recordDeath(WORLD, new Death("a\nb", 1, 2, 3, 10L));
        s.recordDeath(WORLD, new Death("x".repeat(257), 1, 2, 3, 10L));
        assertEquals(List.of(), s.deaths(WORLD));
        assertFalse(Files.exists(file(WORLD)));
    }

    @Test void theFileHoldsWaypointsDeathsAndTheTarget() throws IOException {
        MapsStore s = new MapsStore(dir);
        Waypoint home = s.add(WORLD, "Home", OVERWORLD, 10, 64, -20).orElseThrow();
        s.recordDeath(WORLD, new Death(NETHER, 1, 2, 3, 99L));
        s.setTarget(WORLD, home.id());
        JsonObject root = JsonParser.parseString(Files.readString(file(WORLD))).getAsJsonObject();
        assertEquals(Set.of("waypoints", "deaths", "target"), root.keySet());
        JsonObject w = root.getAsJsonArray("waypoints").get(0).getAsJsonObject();
        assertEquals(Set.of("id", "name", "dimension", "x", "y", "z", "colour"), w.keySet());
        assertEquals("Home", w.get("name").getAsString());
        JsonObject d = root.getAsJsonArray("deaths").get(0).getAsJsonObject();
        assertEquals(Set.of("dimension", "x", "y", "z", "at"), d.keySet());
        assertEquals(99L, d.get("at").getAsLong());
        assertEquals(home.id(), root.get("target").getAsString());
        s.setTarget(WORLD, null);
        root = JsonParser.parseString(Files.readString(file(WORLD))).getAsJsonObject();
        assertEquals(Set.of("waypoints", "deaths"), root.keySet());
    }

    @Test void aDamagedFileIsMovedAsideTheWorldStartsEmptyAndItIsReportedOnce() throws IOException {
        for (String bad : List.of(
                "{not json",
                "[]",
                "{\"waypoints\":{}}",
                "{\"waypoints\":[7]}",
                "{\"waypoints\":[{\"id\":\"a\",\"name\":5,\"dimension\":\"minecraft:overworld\",\"x\":1,\"y\":2,\"z\":3,\"colour\":0}]}",
                "{\"waypoints\":[{\"id\":\"a\",\"name\":\"n\",\"dimension\":\"minecraft:overworld\",\"x\":1.5,\"y\":2,\"z\":3,\"colour\":0}]}",
                "{\"waypoints\":[{\"id\":\"a\",\"name\":\"n\",\"dimension\":\"minecraft:overworld\",\"x\":1,\"y\":2,\"colour\":0}]}",
                "{\"waypoints\":[],\"deaths\":7}",
                "{\"waypoints\":[],\"deaths\":[{\"dimension\":\"minecraft:overworld\",\"x\":1,\"y\":2,\"z\":3,\"at\":\"now\"}]}",
                "{\"waypoints\":[],\"deaths\":[],\"target\":7}")) {
            Files.deleteIfExists(dir.resolve(WORLD + ".json.corrupt"));
            Files.writeString(file(WORLD), bad);
            MapsStore s = new MapsStore(dir);
            List<String> problems = new ArrayList<>();
            s.setLoadProblemListener((key, outcome) -> problems.add(key + " " + outcome));
            assertEquals(List.of(), s.waypoints(WORLD), bad);
            assertEquals(List.of(), s.deaths(WORLD), bad);
            assertEquals(Optional.empty(), s.target(WORLD), bad);
            assertEquals(List.of(WORLD + " " + LoadOutcome.RESET_CORRUPT), problems, bad);
            assertTrue(Files.exists(dir.resolve(WORLD + ".json.corrupt")), bad);
            assertFalse(Files.exists(file(WORLD)), bad);
            assertTrue(s.add(WORLD, "Home", OVERWORLD, 1, 2, 3).isPresent(), "the world works again: " + bad);
            assertEquals(1, new MapsStore(dir).waypoints(WORLD).size(), bad);
            assertEquals(1, problems.size(), "reported once: " + bad);
        }
    }

    @Test void aFileThatIsNotTextOrIsFarTooLargeIsDamaged() throws IOException {
        Files.write(file(WORLD), new byte[] {(byte) 0xff, (byte) 0xfe, 0x00, (byte) 0xc3});
        MapsStore s = new MapsStore(dir);
        assertEquals(List.of(), s.waypoints(WORLD));
        assertTrue(Files.exists(dir.resolve(WORLD + ".json.corrupt")));

        Files.writeString(file(OTHER), "{\"waypoints\":[]," + " ".repeat(MapsStore.FILE_MAX_BYTES) + "\"deaths\":[]}");
        assertEquals(List.of(), s.waypoints(OTHER));
        assertTrue(Files.exists(dir.resolve(OTHER + ".json.corrupt")));
        assertFalse(Files.exists(file(OTHER)));
    }

    @Test void aDamagedWorldDoesNotTouchAnotherWorld() throws IOException {
        MapsStore first = new MapsStore(dir);
        Waypoint spawn = first.add(OTHER, "Spawn", OVERWORLD, 4, 5, 6).orElseThrow();
        Files.writeString(file(WORLD), "{not json");
        MapsStore s = new MapsStore(dir);
        List<String> problems = new ArrayList<>();
        s.setLoadProblemListener((key, outcome) -> problems.add(key));
        assertEquals(List.of(spawn), s.waypoints(OTHER));
        assertEquals(List.of(), problems);
        assertEquals(List.of(), s.waypoints(WORLD));
        assertEquals(List.of(WORLD), problems);
    }

    @Test void entriesThatAreWellFormedButOfNoUseAreLeftOut() throws IOException {
        String w = "{\"id\":\"%s\",\"name\":\"%s\",\"dimension\":\"%s\",\"x\":1,\"y\":2,\"z\":3,\"colour\":-16711936}";
        Files.writeString(file(WORLD), "{\"waypoints\":["
                + String.format(w, "a", "Home", OVERWORLD) + ","
                + String.format(w, "a", "Same id", OVERWORLD) + ","
                + String.format(w, "b", "x".repeat(33), OVERWORLD) + ","
                + String.format(w, "../c", "Bad id", OVERWORLD) + ","
                + String.format(w, "d", "Bad dimension", "a\\nb") + ","
                + String.format(w, "e", "Farm", NETHER)
                + "],\"deaths\":["
                + "{\"dimension\":\"a\\nb\",\"x\":1,\"y\":2,\"z\":3,\"at\":5},"
                + "{\"dimension\":\"minecraft:overworld\",\"x\":1,\"y\":2,\"z\":3,\"at\":4}"
                + "],\"target\":\"gone\",\"somethingNewer\":true}");
        MapsStore s = new MapsStore(dir);
        List<String> problems = new ArrayList<>();
        s.setLoadProblemListener((key, outcome) -> problems.add(key));
        assertEquals(List.of(new Waypoint("a", "Home", OVERWORLD, 1, 2, 3, 0xFF00FF00),
                new Waypoint("e", "Farm", NETHER, 1, 2, 3, 0xFF00FF00)), s.waypoints(WORLD));
        assertEquals(List.of(new Death(OVERWORLD, 1, 2, 3, 4L)), s.deaths(WORLD));
        assertEquals(Optional.empty(), s.target(WORLD), "a target that names no waypoint is no target");
        assertEquals(List.of(), problems);
        assertFalse(Files.exists(dir.resolve(WORLD + ".json.corrupt")));
    }

    @Test void aFileWithMoreThanTheLimitsLoadsOnlyUpToThem() throws IOException {
        StringBuilder json = new StringBuilder("{\"waypoints\":[");
        for (int i = 0; i < 150; i++) {
            json.append(i == 0 ? "" : ",").append("{\"id\":\"p").append(i).append("\",\"name\":\"P").append(i)
                    .append("\",\"dimension\":\"minecraft:overworld\",\"x\":1,\"y\":2,\"z\":3,\"colour\":-1}");
        }
        json.append("],\"deaths\":[");
        for (int i = 0; i < 30; i++) {
            json.append(i == 0 ? "" : ",").append("{\"dimension\":\"minecraft:overworld\",\"x\":").append(i)
                    .append(",\"y\":2,\"z\":3,\"at\":").append(1000 - i).append('}');
        }
        json.append("]}");
        Files.writeString(file(WORLD), json.toString());
        MapsStore s = new MapsStore(dir);
        assertEquals(100, s.waypoints(WORLD).size());
        assertEquals("P0", s.waypoints(WORLD).get(0).name());
        assertEquals(20, s.deaths(WORLD).size());
        assertEquals(0, s.deaths(WORLD).get(0).x(), "the newest are the ones kept");
    }

    @Test void nothingThrowsWhenTheWriteFailsAndMemoryIsStillUpdated() throws IOException {
        Path blocker = dir.resolve("file");
        Files.writeString(blocker, "x");
        MapsStore s = new MapsStore(blocker.resolve("maps"));
        Waypoint home = s.add(WORLD, "Home", OVERWORLD, 1, 2, 3).orElseThrow();
        s.recordDeath(WORLD, new Death(OVERWORLD, 1, 2, 3, 5L));
        s.setTarget(WORLD, home.id());
        s.rename(WORLD, home.id(), "Base");
        assertEquals("Base", s.target(WORLD).orElseThrow().name());
        assertEquals(1, s.deaths(WORLD).size());
        s.remove(WORLD, home.id());
        assertEquals(List.of(), s.waypoints(WORLD));
    }

    @Test void aListenerThatThrowsDoesNotBreakTheStore() throws IOException {
        Files.writeString(file(WORLD), "{not json");
        MapsStore s = new MapsStore(dir);
        s.setLoadProblemListener((key, outcome) -> { throw new IllegalStateException("listener"); });
        assertEquals(List.of(), s.waypoints(WORLD));
        assertTrue(s.add(WORLD, "Home", OVERWORLD, 1, 2, 3).isPresent());
    }

    @Test void manyWorldsInOneSessionAllKeepTheirData() {
        MapsStore s = new MapsStore(dir);
        for (int i = 0; i < 40; i++) {
            assertTrue(s.add("w-world" + i + "-00000000", "Home " + i, OVERWORLD, i, 0, 0).isPresent());
        }
        for (int i = 0; i < 40; i++) {
            assertEquals("Home " + i, s.waypoints("w-world" + i + "-00000000").get(0).name());
        }
    }
}
