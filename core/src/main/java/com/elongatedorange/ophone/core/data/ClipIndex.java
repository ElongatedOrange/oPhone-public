package com.elongatedorange.ophone.core.data;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.google.gson.JsonPrimitive;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.SecureRandom;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;
import java.util.Optional;
import java.util.function.Consumer;

public final class ClipIndex {
    private static final String INDEX = "index.json";

    private final Path dir;
    private final SecureRandom random = new SecureRandom();
    private final List<Clip> entries = new ArrayList<>();
    private boolean loaded;
    private boolean unreadable;
    private Consumer<String> deleteListener = id -> {};

    public ClipIndex(Path dir) {
        this.dir = dir;
    }

    public static ClipIndex none() {
        return new ClipIndex(null);
    }

    public boolean available() {
        return dir != null;
    }

    public synchronized String newId() {
        byte[] b = new byte[8];
        random.nextBytes(b);
        return HexFormat.of().formatHex(b);
    }

    public Path directory() throws IOException {
        if (dir == null) throw new IOException("no clip storage");
        Files.createDirectories(dir);
        return dir;
    }

    public Path fileFor(String id) throws IOException {
        return directory().resolve(id + ClipFile.EXTENSION);
    }

    public Path posterFor(String id) throws IOException {
        return directory().resolve(id + Clip.POSTER_SUFFIX);
    }

    public synchronized void add(Clip clip) throws IOException {
        ensureLoaded();
        if (dir == null || unreadable) throw new IOException("clip index is unavailable");
        entries.add(clip);
        if (!writeIndex()) {
            entries.remove(clip);
            throw new IOException("could not write clip index");
        }
    }

    public synchronized List<Clip> list() {
        ensureLoaded();
        List<Clip> result = new ArrayList<>();
        if (dir == null) return result;
        for (Clip c : entries) {
            if (Files.isRegularFile(dir.resolve(c.file()))) result.add(c);
        }
        result.sort((a, b) -> Long.compare(b.takenAtMillis(), a.takenAtMillis()));
        return result;
    }

    public synchronized Optional<Clip> find(String id) {
        ensureLoaded();
        for (Clip c : entries) {
            if (c.id().equals(id)) return Optional.of(c);
        }
        return Optional.empty();
    }

    public synchronized Optional<Path> path(String id) {
        return find(id).map(c -> dir.resolve(c.file())).filter(Files::isRegularFile);
    }

    public synchronized Optional<Path> poster(String id) {
        return find(id).map(c -> dir.resolve(c.poster())).filter(Files::isRegularFile);
    }

    public synchronized void setDeleteListener(Consumer<String> listener) {
        this.deleteListener = listener;
    }

    public synchronized void delete(String id) {
        ensureLoaded();
        if (dir == null || unreadable) return;
        Clip clip = find(id).orElse(null);
        if (clip == null) return;
        int position = entries.indexOf(clip);
        entries.remove(position);
        if (!writeIndex()) {
            entries.add(position, clip);
            return;
        }
        try {
            deleteListener.accept(id);
        } catch (RuntimeException e) {
        }
        FileStoreIO.deleteQuietly(dir.resolve(clip.file()));
        FileStoreIO.deleteQuietly(dir.resolve(clip.poster()));
    }

    private void ensureLoaded() {
        if (loaded) return;
        loaded = true;
        if (dir == null) return;
        Path file = dir.resolve(INDEX);
        if (!Files.exists(file)) return;
        List<Clip> parsed;
        try {
            parsed = parse(Files.readString(file));
        } catch (IOException | RuntimeException e) {
            unreadable = true;
            return;
        }
        if (parsed == null) {
            unreadable = !FileStoreIO.quarantine(file);
            return;
        }
        entries.addAll(parsed);
    }

    private static List<Clip> parse(String text) {
        try {
            JsonElement root = JsonParser.parseString(text);
            if (!(root instanceof JsonObject obj) || !(obj.get("clips") instanceof JsonArray array)) return null;
            List<Clip> result = new ArrayList<>();
            for (JsonElement e : array) {
                if (!(e instanceof JsonObject o)) return null;
                String id = o.get("id") instanceof JsonPrimitive p && p.isString() ? p.getAsString() : null;
                if (id == null || !id.matches("[0-9a-f]{16}")) return null;
                long taken = number(o, "takenAtMillis"), duration = number(o, "durationMillis");
                long frames = number(o, "frames"), width = number(o, "width"), height = number(o, "height");
                boolean selfie = o.get("selfie") instanceof JsonPrimitive p && p.isBoolean() && p.getAsBoolean();
                if (duration <= 0 || frames <= 0 || frames > ClipFile.MAX_FRAMES || width <= 0 || height <= 0
                        || width > 4096 || height > 4096) {
                    return null;
                }
                result.add(new Clip(id, id + ClipFile.EXTENSION, taken, selfie, duration, (int) frames, (int) width,
                        (int) height));
            }
            return result;
        } catch (RuntimeException e) {
            return null;
        }
    }

    private static long number(JsonObject o, String key) {
        return o.get(key) instanceof JsonPrimitive p && p.isNumber() ? p.getAsLong() : -1;
    }

    private boolean writeIndex() {
        JsonArray array = new JsonArray();
        for (Clip c : entries) {
            JsonObject o = new JsonObject();
            o.addProperty("id", c.id());
            o.addProperty("takenAtMillis", c.takenAtMillis());
            o.addProperty("selfie", c.selfie());
            o.addProperty("durationMillis", c.durationMillis());
            o.addProperty("frames", c.frames());
            o.addProperty("width", c.width());
            o.addProperty("height", c.height());
            array.add(o);
        }
        JsonObject root = new JsonObject();
        root.add("clips", array);
        try {
            Files.createDirectories(dir);
            FileStoreIO.writeAtomically(dir.resolve(INDEX), root.toString().getBytes(StandardCharsets.UTF_8));
            return true;
        } catch (IOException | RuntimeException e) {
            return false;
        }
    }
}
