package com.elongatedorange.ophone.core.data;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class PhotoIndexTest {
    private static final byte[] PNG_A = {1, 2, 3, 4};
    private static final byte[] PNG_B = {9, 8, 7};

    @TempDir Path root;

    private Path photos() {
        return root.resolve("photos");
    }

    @Test
    void addThenListNewestFirst() throws IOException {
        PhotoIndex index = new PhotoIndex(photos());
        Photo first = index.add(PNG_A, false);
        Photo second = index.add(PNG_B, true);

        assertTrue(first.id().matches("[0-9a-f]{16}"));
        assertEquals(first.id() + ".png", first.file());
        assertFalse(first.selfie());
        assertTrue(second.selfie());
        assertFalse(first.id().equals(second.id()));
        assertEquals(List.of(second, first), index.list());
        assertTrue(index.isSendable(first.id()));
        assertTrue(index.isSendable(second.id()));
        assertEquals(Optional.of(photos().resolve(first.file())), index.path(first.id()));
        assertEquals(LoadOutcome.MISSING, index.lastLoadOutcome());
    }

    @Test
    void handDroppedFileIsNotListed() throws IOException {
        Files.createDirectories(photos());
        Files.write(photos().resolve("x.png"), PNG_A);
        PhotoIndex index = new PhotoIndex(photos());

        assertTrue(index.list().isEmpty());
        assertFalse(index.isSendable("x"));
        assertTrue(index.path("x").isEmpty());
    }

    @Test
    void tamperedFileIsNotSendable() throws IOException {
        PhotoIndex index = new PhotoIndex(photos());
        Photo p = index.add(PNG_A, false);
        assertTrue(index.isSendable(p.id()));

        Files.write(photos().resolve(p.file()), PNG_B);

        assertFalse(index.isSendable(p.id()));
        assertEquals(1, index.list().size());
    }

    @Test
    void verifiedBytesReturnsBytesForAGenuineCapture() throws IOException {
        PhotoIndex index = new PhotoIndex(photos());
        Photo p = index.add(PNG_A, false);
        Optional<byte[]> bytes = index.verifiedBytes(p.id());
        assertTrue(bytes.isPresent());
        assertArrayEquals(PNG_A, bytes.get());
    }

    @Test
    void verifiedBytesIsEmptyWhenFileWasReplacedAfterCapture() throws IOException {
        PhotoIndex index = new PhotoIndex(photos());
        Photo p = index.add(PNG_A, false);
        Files.write(photos().resolve(p.file()), PNG_B);
        assertTrue(index.verifiedBytes(p.id()).isEmpty());
    }

    @Test
    void verifiedBytesIsEmptyForUnknownId() throws IOException {
        PhotoIndex index = new PhotoIndex(photos());
        index.add(PNG_A, false);
        assertTrue(index.verifiedBytes("0123456789abcdef").isEmpty());
        assertTrue(index.verifiedBytes("../index.json").isEmpty());
    }

    @Test
    void deletedFileIsSkippedInList() throws IOException {
        PhotoIndex index = new PhotoIndex(photos());
        Photo keep = index.add(PNG_A, false);
        Photo gone = index.add(PNG_B, false);

        Files.delete(photos().resolve(gone.file()));

        assertEquals(List.of(keep), index.list());
        assertFalse(index.isSendable(gone.id()));
        assertTrue(index.path(gone.id()).isEmpty());
    }

    @Test
    void corruptIndexGivesEmptyGalleryAndKeepsBackup() throws IOException {
        Files.createDirectories(photos());
        Files.writeString(photos().resolve("index.json"), "{not json");
        PhotoIndex index = new PhotoIndex(photos());

        assertTrue(index.list().isEmpty());
        assertEquals(LoadOutcome.RESET_CORRUPT, index.lastLoadOutcome());
        assertTrue(Files.exists(photos().resolve("index.json.corrupt")));
        assertFalse(Files.exists(photos().resolve("index.json")));
        Photo p = index.add(PNG_A, false);
        assertEquals(List.of(p), index.list());
    }

    @Test
    void indexEntryWithPathTraversalIsTreatedAsCorrupt() throws IOException {
        Files.createDirectories(photos());
        Files.writeString(photos().resolve("index.json"),
                "{\"photos\":[{\"id\":\"../evil\",\"file\":\"../evil.png\",\"takenAtMillis\":1,"
                        + "\"selfie\":false,\"signature\":\"x\"}]}");
        PhotoIndex index = new PhotoIndex(photos());

        assertTrue(index.list().isEmpty());
        assertEquals(LoadOutcome.RESET_CORRUPT, index.lastLoadOutcome());
    }

    @Test
    void addFailsWithIOExceptionWhenDirIsAFile() throws IOException {
        Files.writeString(photos(), "i am a file");
        PhotoIndex index = new PhotoIndex(photos());

        assertThrows(IOException.class, () -> index.add(PNG_A, false));
        assertTrue(index.list().isEmpty());
    }

    @Test
    void addRefusesToOverwriteUnreadableIndex() throws IOException {
        Files.createDirectories(photos().resolve("index.json"));
        PhotoIndex index = new PhotoIndex(photos());

        assertTrue(index.list().isEmpty());
        assertEquals(LoadOutcome.UNREADABLE, index.lastLoadOutcome());
        assertThrows(IOException.class, () -> index.add(PNG_A, false));
        assertTrue(Files.isDirectory(photos().resolve("index.json")));
    }

    @Test
    void failedIndexWriteRemovesTheImageAndThrows() throws IOException {
        PhotoIndex index = new PhotoIndex(photos());
        Photo first = index.add(PNG_A, false);
        Path temp = photos().resolve("index.json.tmp");
        Files.createDirectories(temp);
        Files.writeString(temp.resolve("block"), "x");

        assertThrows(IOException.class, () -> index.add(PNG_B, false));

        assertEquals(List.of(first), index.list());
        try (var files = Files.list(photos())) {
            assertEquals(List.of("index.json", "index.json.tmp", first.file()).stream().sorted().toList(),
                    files.map(f -> f.getFileName().toString()).sorted().toList());
        }
    }

    @Test
    void deleteRemovesFileAndEntry() throws IOException {
        PhotoIndex index = new PhotoIndex(photos());
        Photo keep = index.add(PNG_A, false);
        Photo gone = index.add(PNG_B, false);

        index.delete(gone.id());

        assertEquals(List.of(keep), index.list());
        assertFalse(Files.exists(photos().resolve(gone.file())));
        assertFalse(index.isSendable(gone.id()));
        assertEquals(List.of(keep), new PhotoIndex(photos()).list());
    }

    @Test
    void deleteOfUnknownIdDoesNothing() throws IOException {
        PhotoIndex index = new PhotoIndex(photos());
        Photo p = index.add(PNG_A, false);

        index.delete("0000000000000000");
        index.delete("../x");

        assertEquals(List.of(p), index.list());
    }

    @Test
    void addCreatesDirectoryIfMissing() throws IOException {
        Path nested = root.resolve("a").resolve("ophone").resolve("photos");
        PhotoIndex index = new PhotoIndex(nested);

        Photo p = index.add(PNG_A, false);

        assertTrue(Files.isRegularFile(nested.resolve(p.file())));
        assertTrue(Files.isRegularFile(nested.resolve("index.json")));
        assertEquals(32, Files.size(root.resolve("a").resolve("ophone").resolve("install.key")));
    }

    @Test
    void signatureSurvivesReopen() throws IOException {
        Photo p = new PhotoIndex(photos()).add(PNG_A, true);

        PhotoIndex reopened = new PhotoIndex(photos());

        assertEquals(List.of(p), reopened.list());
        assertTrue(reopened.isSendable(p.id()));
        assertEquals(LoadOutcome.OK, reopened.lastLoadOutcome());
    }

    @Test
    void missingInstallKeyMeansNotSendable() throws IOException {
        PhotoIndex index = new PhotoIndex(photos());
        Photo p = index.add(PNG_A, false);

        Files.delete(root.resolve("install.key"));

        assertFalse(index.isSendable(p.id()));
        assertEquals(1, index.list().size());
    }

    @Test
    void photoFromAnotherInstallIsNotSendable() throws IOException {
        Photo p = new PhotoIndex(photos()).add(PNG_A, false);

        Files.write(root.resolve("install.key"), new byte[32]);

        assertFalse(new PhotoIndex(photos()).isSendable(p.id()));
    }

    @Test
    void concurrentAddsAreAllRecorded() throws Exception {
        PhotoIndex index = new PhotoIndex(photos());
        int threads = 8;
        int perThread = 5;
        ExecutorService pool = Executors.newFixedThreadPool(threads);
        try {
            List<Future<?>> futures = new ArrayList<>();
            for (int t = 0; t < threads; t++) {
                futures.add(pool.submit(() -> {
                    for (int i = 0; i < perThread; i++) {
                        index.add(PNG_A, false);
                        index.list();
                    }
                    return null;
                }));
            }
            for (Future<?> f : futures) {
                f.get();
            }
        } finally {
            pool.shutdownNow();
        }

        assertEquals(threads * perThread, index.list().size());
        assertEquals(threads * perThread, new PhotoIndex(photos()).list().size());
    }

    @Test
    void deleteTellsTheListener() throws IOException {
        PhotoIndex index = new PhotoIndex(photos());
        Photo p = index.add(PNG_A, false);
        List<String> deleted = new ArrayList<>();
        index.setDeleteListener(deleted::add);

        index.delete("0000000000000000");
        index.delete(p.id());

        assertEquals(List.of(p.id()), deleted);
    }
}
