package com.elongatedorange.ophone.core.data;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class FileStoreIOTest {
    @TempDir Path dir;

    @Test
    void writeCreatesFileAndParentWithContent() throws IOException {
        Path file = dir.resolve("a").resolve("f.json");

        FileStoreIO.writeAtomically(file, new byte[] {1, 2, 3});

        assertArrayEquals(new byte[] {1, 2, 3}, Files.readAllBytes(file));
        assertFalse(Files.exists(dir.resolve("a").resolve("f.json.tmp")));
    }

    @Test
    void writeReplacesExistingFile() throws IOException {
        Path file = dir.resolve("f.json");
        Files.writeString(file, "old");

        FileStoreIO.writeAtomically(file, "new".getBytes());

        assertEquals("new", Files.readString(file));
        assertFalse(Files.exists(dir.resolve("f.json.tmp")));
    }

    @Test
    void failedWriteLeavesNoTempAndKeepsOriginal() throws IOException {
        Path file = dir.resolve("f.json");
        Files.writeString(file, "old");
        Path blocked = dir.resolve("g.json");
        Files.writeString(blocked, "keep");
        Path target = blocked.resolve("child.json");

        assertThrows(IOException.class, () -> FileStoreIO.writeAtomically(target, new byte[] {1}));
        Path dest = dir.resolve("d.json");
        Files.createDirectories(dest);
        Files.writeString(dest.resolve("x"), "x");
        assertThrows(IOException.class, () -> FileStoreIO.writeAtomically(dest, new byte[] {1}));

        assertEquals("old", Files.readString(file));
        assertEquals("keep", Files.readString(blocked));
        assertFalse(Files.exists(dir.resolve("d.json.tmp")));
        assertTrue(Files.isDirectory(dest));
    }

    @Test
    void quarantineMovesAndReplacesExistingCorrupt() throws IOException {
        Path file = dir.resolve("f.json");
        Files.writeString(file, "bad");
        Files.writeString(dir.resolve("f.json.corrupt"), "older");

        assertTrue(FileStoreIO.quarantine(file));

        assertFalse(Files.exists(file));
        assertEquals("bad", Files.readString(dir.resolve("f.json.corrupt")));
    }

    @Test
    void quarantineReturnsFalseWhenItCannotMove() throws IOException {
        Path file = dir.resolve("f.json");
        Files.writeString(file, "bad");
        Path corrupt = dir.resolve("f.json.corrupt");
        Files.createDirectories(corrupt);
        Files.writeString(corrupt.resolve("x"), "x");

        assertFalse(FileStoreIO.quarantine(file));
        assertTrue(Files.exists(file));

        assertFalse(FileStoreIO.quarantine(dir.resolve("missing.json")));
    }
}
