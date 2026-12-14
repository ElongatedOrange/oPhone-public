package com.elongatedorange.ophone.core.data;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.SecureRandom;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HexFormat;
import java.util.List;
import java.util.regex.Pattern;
import java.util.stream.Stream;

public final class NoteStore {
    public static final int NOTE_MAX_CHARS = 4000, NOTES_MAX = 200;
    private static final String EXTENSION = ".txt";
    private static final Pattern FILE = Pattern.compile("[0-9a-f]{16}\\.txt");

    public record Note(String id, String text, long changedAtMillis) {
        public String title() {
            String first = text.strip().lines().findFirst().orElse("").strip();
            return first.isEmpty() ? "New note" : first;
        }

        public String preview() {
            return text.strip().lines().skip(1).map(String::strip).filter(line -> !line.isEmpty()).findFirst()
                    .orElse("No more text");
        }
    }

    private final Path dir;
    private final SecureRandom random = new SecureRandom();

    public NoteStore(Path dir) {
        this.dir = dir;
    }

    public synchronized List<Note> list() {
        List<Note> notes = new ArrayList<>();
        if (!Files.isDirectory(dir)) {
            return notes;
        }
        try (Stream<Path> files = Files.list(dir)) {
            for (Path file : files.toList()) {
                String name = file.getFileName().toString();
                if (!FILE.matcher(name).matches() || Files.size(file) > 4L * NOTE_MAX_CHARS) {
                    continue;
                }
                notes.add(new Note(name.substring(0, name.length() - EXTENSION.length()),
                        Files.readString(file, StandardCharsets.UTF_8), Files.getLastModifiedTime(file).toMillis()));
            }
        } catch (IOException | RuntimeException e) {
            return notes;
        }
        notes.sort(Comparator.comparingLong(Note::changedAtMillis).reversed().thenComparing(Note::id));
        return notes;
    }

    public synchronized boolean full() {
        return list().size() >= NOTES_MAX;
    }

    public String newId() {
        byte[] b = new byte[8];
        random.nextBytes(b);
        return HexFormat.of().formatHex(b);
    }

    public synchronized boolean save(String id, String text) {
        if (!FILE.matcher(id + EXTENSION).matches() || text.length() > NOTE_MAX_CHARS) {
            return false;
        }
        try {
            Files.createDirectories(dir);
            FileStoreIO.writeAtomically(dir.resolve(id + EXTENSION), text.getBytes(StandardCharsets.UTF_8));
            return true;
        } catch (IOException | RuntimeException e) {
            return false;
        }
    }

    public synchronized void delete(String id) {
        if (FILE.matcher(id + EXTENSION).matches()) {
            FileStoreIO.deleteQuietly(dir.resolve(id + EXTENSION));
        }
    }
}
