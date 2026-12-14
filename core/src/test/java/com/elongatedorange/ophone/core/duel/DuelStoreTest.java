package com.elongatedorange.ophone.core.duel;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.elongatedorange.ophone.core.duel.DuelStore.Op;
import com.elongatedorange.ophone.core.duel.DuelStore.Saved;
import com.elongatedorange.ophone.protocol.DuelKind;
import com.elongatedorange.ophone.protocol.DuelOp;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.api.io.TempDir;

@Timeout(60)
class DuelStoreTest {
    static final UUID BOB = UUID.fromString("00000000-0000-0000-0000-0000000000b0");

    @TempDir Path dir;

    private Path file() {
        return dir.resolve(DuelStore.FILE);
    }

    private static Saved game(String id) {
        return new Saved(id, DuelKind.TICTACTOE, BOB, 0, null, false, List.of(
                new Op(0, DuelOp.INVITE, "", 10, true),
                new Op(1, DuelOp.ACCEPT, "", 20, true),
                new Op(0, DuelOp.MOVE, "4", 30, false)));
    }

    @Test void nothingOnDiskIsAnEmptyStore() {
        DuelStore.Loaded l = new DuelStore(dir).load();
        assertEquals(List.of(), l.games());
        assertFalse(l.damaged());
        assertEquals(0, l.skipped());
    }

    @Test void gamesComeBackAsTheyWereSaved() {
        Saved hidden = new Saved("g2", DuelKind.BOATS, BOB, 1, "salt:fleet \"quoted\" \\ é", true,
                List.of(new Op(0, DuelOp.INVITE, "abc", 5, true)));
        assertTrue(new DuelStore(dir).save(List.of(game("g1"), hidden)));
        DuelStore.Loaded l = new DuelStore(dir).load();
        assertEquals(List.of(game("g1"), hidden), l.games());
        assertFalse(l.damaged());
    }

    @Test void theFileIsReplacedWholeAndNoTempFileStays() throws IOException {
        DuelStore s = new DuelStore(dir);
        assertTrue(s.save(List.of(game("g1"), game("g2"))));
        assertTrue(s.save(List.of(game("g3"))));
        assertEquals(List.of(game("g3")), s.load().games());
        try (var files = Files.list(dir)) {
            assertEquals(List.of(DuelStore.FILE), files.map(p -> p.getFileName().toString()).toList());
        }
    }

    @Test void aSaveThatCannotBeWrittenSaysSoAndKeepsTheOldFile() throws IOException {
        DuelStore s = new DuelStore(dir);
        assertTrue(s.save(List.of(game("g1"))));
        Files.createDirectory(dir.resolve(DuelStore.FILE + ".tmp"));
        assertFalse(s.save(List.of(game("g2"))));
        assertEquals(List.of(game("g1")), s.load().games());
    }

    @Test void aDamagedFileIsMovedAsideAndTheStoreStartsEmpty() throws IOException {
        for (String bad : new String[] {"", "{", "[]", "null", "{\"games\":7}", "{\"v\":1}", "\u0000\u0001garbage",
                "[".repeat(5000)}) {
            Files.deleteIfExists(dir.resolve(DuelStore.FILE + ".corrupt"));
            Files.writeString(file(), bad);
            DuelStore.Loaded l = new DuelStore(dir).load();
            assertTrue(l.damaged(), bad.length() > 40 ? "deep" : bad);
            assertEquals(List.of(), l.games());
            assertFalse(Files.exists(file()));
            assertTrue(Files.exists(dir.resolve(DuelStore.FILE + ".corrupt")));
            assertFalse(new DuelStore(dir).load().damaged(), "told once");
        }
    }

    @Test void oneBadGameIsLeftOutAndTheOthersAreKept() throws IOException {
        assertTrue(new DuelStore(dir).save(List.of(game("g1"))));
        String good = Files.readString(file());
        String one = good.substring(good.indexOf('[') + 1, good.lastIndexOf(']'));
        String[] bad = {
                "7", "null", "{}",
                one.replace("\"g1\"", "\"bad id!\""),
                one.replace("\"g1\"", "\"" + "x".repeat(33) + "\""),
                one.replace("TICTACTOE", "LUDO"),
                one.replace(BOB.toString(), "nobody"),
                one.replace("\"mySide\":0", "\"mySide\":2"),
                one.replace("\"ops\":[", "\"ops\":[7,"),
                one.replace("\"op\":\"MOVE\"", "\"op\":\"JUMP\""),
                one.replace("\"side\":1", "\"side\":5"),
                one.replace("\"data\":\"4\"", "\"data\":\"" + "4".repeat(257) + "\""),
                one.replace("\"data\":\"4\"", "\"data\":4"),
                one.replace("\"at\":30", "\"at\":\"soon\""),
                one.replaceAll("\"ops\":\\[.*]", "\"ops\":[]"),
                one.replace("\"mySide\":0", "\"mySide\":0,\"secret\":\"" + "s".repeat(1025) + "\""),
        };
        Files.writeString(file(), "{\"v\":1,\"games\":[" + String.join(",", bad) + "," + one + "]}");
        DuelStore.Loaded l = new DuelStore(dir).load();
        assertFalse(l.damaged());
        assertEquals(List.of(game("g1")), l.games());
        assertEquals(bad.length, l.skipped());
    }

    @Test void theOtherPlayersStepsAreAlwaysSent() throws IOException {
        assertTrue(new DuelStore(dir).save(List.of(game("g1"))));
        Files.writeString(file(), Files.readString(file()).replace("\"op\":\"ACCEPT\"", "\"op\":\"ACCEPT\",\"sent\":false"));
        assertTrue(new DuelStore(dir).load().games().getFirst().ops().get(1).sent());
        assertFalse(new DuelStore(dir).load().games().getFirst().ops().get(2).sent());
    }

    @Test void aFileWithFarTooManyGamesIsCutShort() {
        List<Saved> many = new java.util.ArrayList<>();
        for (int i = 0; i < DuelStore.GAMES_MAX + 5; i++) many.add(game("g" + i));
        assertTrue(new DuelStore(dir).save(many));
        DuelStore.Loaded l = new DuelStore(dir).load();
        assertEquals(DuelStore.GAMES_MAX, l.games().size());
        assertEquals(5, l.skipped());
    }
}
