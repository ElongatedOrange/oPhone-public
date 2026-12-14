package com.elongatedorange.ophone.core.data;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.google.gson.JsonPrimitive;
import java.io.IOException;
import java.nio.charset.MalformedInputException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.time.Clock;
import java.util.ArrayList;
import java.util.Base64;
import java.util.HexFormat;
import java.util.List;
import java.util.Optional;
import java.util.function.Consumer;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;

public final class PhotoIndex {
    private static final String INDEX = "index.json";
    private static final String KEY_FILE = "install.key";
    private static final int KEY_BYTES = 32;
    private static final String HMAC = "HmacSHA256";

    private final Path dir;
    private final SecureRandom random = new SecureRandom();
    private final Clock clock = Clock.systemUTC();
    private final List<Photo> entries = new ArrayList<>();
    private boolean loaded;
    private LoadOutcome lastLoadOutcome = LoadOutcome.MISSING;
    private Consumer<String> deleteListener = id -> {};

    public PhotoIndex(Path dir) {
        this.dir = dir;
    }

    public synchronized LoadOutcome lastLoadOutcome() {
        return lastLoadOutcome;
    }

    public synchronized Photo add(byte[] png, boolean selfie) throws IOException {
        ensureLoaded();
        if (lastLoadOutcome == LoadOutcome.UNREADABLE) {
            throw new IOException("photo index is unreadable; not overwriting it");
        }
        Files.createDirectories(dir);
        byte[] key = loadOrCreateKey();

        String id = randomId();
        String fileName = id + ".png";
        Path file = dir.resolve(fileName);
        Files.write(file, png, StandardOpenOption.CREATE_NEW, StandardOpenOption.WRITE);

        Photo photo;
        try {
            photo = new Photo(id, fileName, clock.millis(), selfie, sign(key, png));
            entries.add(photo);
            if (!writeIndex()) {
                entries.remove(photo);
                throw new IOException("could not write photo index");
            }
        } catch (IOException | GeneralSecurityException | RuntimeException e) {
            FileStoreIO.deleteQuietly(file);
            if (e instanceof IOException io) {
                throw io;
            }
            throw new IOException("could not save photo", e);
        }
        return photo;
    }

    public synchronized List<Photo> list() {
        ensureLoaded();
        List<Photo> result = new ArrayList<>();
        for (int i = entries.size() - 1; i >= 0; i--) {
            Photo p = entries.get(i);
            if (Files.isRegularFile(dir.resolve(p.file()))) {
                result.add(p);
            }
        }
        result.sort((a, b) -> Long.compare(b.takenAtMillis(), a.takenAtMillis()));
        return result;
    }

    public synchronized Optional<Path> path(String id) {
        ensureLoaded();
        Photo p = find(id);
        if (p == null) {
            return Optional.empty();
        }
        Path file = dir.resolve(p.file());
        return Files.isRegularFile(file) ? Optional.of(file) : Optional.empty();
    }

    public synchronized void setDeleteListener(Consumer<String> listener) {
        this.deleteListener = listener;
    }

    public synchronized void delete(String id) {
        ensureLoaded();
        if (lastLoadOutcome == LoadOutcome.UNREADABLE) {
            return;
        }
        Photo p = find(id);
        if (p == null) {
            return;
        }
        int position = entries.indexOf(p);
        entries.remove(position);
        if (!writeIndex()) {
            entries.add(position, p);
            return;
        }
        FileStoreIO.deleteQuietly(dir.resolve(p.file()));
        try {
            deleteListener.accept(id);
        } catch (RuntimeException e) {
        }
    }

    public synchronized boolean isSendable(String id) {
        return verifiedBytes(id).isPresent();
    }

    public synchronized Optional<byte[]> verifiedBytes(String id) {
        try {
            ensureLoaded();
            Photo p = find(id);
            if (p == null) {
                return Optional.empty();
            }
            byte[] key = readKey();
            if (key == null) {
                return Optional.empty();
            }
            byte[] bytes = Files.readAllBytes(dir.resolve(p.file()));
            byte[] expected = sign(key, bytes).getBytes(StandardCharsets.UTF_8);
            byte[] actual = p.signature().getBytes(StandardCharsets.UTF_8);
            return MessageDigest.isEqual(expected, actual) ? Optional.of(bytes) : Optional.empty();
        } catch (IOException | GeneralSecurityException | RuntimeException e) {
            return Optional.empty();
        }
    }

    private Photo find(String id) {
        for (Photo p : entries) {
            if (p.id().equals(id)) {
                return p;
            }
        }
        return null;
    }

    private String randomId() {
        byte[] b = new byte[8];
        random.nextBytes(b);
        return HexFormat.of().formatHex(b);
    }

    private Path keyPath() {
        Path parent = dir.toAbsolutePath().getParent();
        return parent == null ? Path.of(KEY_FILE) : parent.resolve(KEY_FILE);
    }

    private byte[] readKey() {
        try {
            byte[] key = Files.readAllBytes(keyPath());
            return key.length == KEY_BYTES ? key : null;
        } catch (IOException | RuntimeException e) {
            return null;
        }
    }

    private byte[] loadOrCreateKey() throws IOException {
        Path keyFile = keyPath();
        if (Files.exists(keyFile)) {
            byte[] key = readKey();
            if (key == null) {
                throw new IOException("install.key is unreadable or malformed");
            }
            return key;
        }
        byte[] key = new byte[KEY_BYTES];
        random.nextBytes(key);
        try {
            FileStoreIO.writeAtomically(keyFile, key);
        } catch (RuntimeException e) {
            throw new IOException("could not create install.key", e);
        }
        return key;
    }

    private static String sign(byte[] key, byte[] data) throws GeneralSecurityException {
        Mac mac = Mac.getInstance(HMAC);
        mac.init(new SecretKeySpec(key, HMAC));
        return Base64.getEncoder().encodeToString(mac.doFinal(data));
    }

    private void ensureLoaded() {
        if (loaded) {
            return;
        }
        loaded = true;
        Path file = dir.resolve(INDEX);
        if (!Files.exists(file)) {
            lastLoadOutcome = LoadOutcome.MISSING;
            return;
        }
        String text;
        try {
            text = Files.readString(file);
        } catch (MalformedInputException e) {
            resetCorrupt(file);
            return;
        } catch (IOException | RuntimeException e) {
            lastLoadOutcome = LoadOutcome.UNREADABLE;
            return;
        }
        List<Photo> parsed = parse(text);
        if (parsed == null) {
            resetCorrupt(file);
            return;
        }
        entries.addAll(parsed);
        lastLoadOutcome = LoadOutcome.OK;
    }

    private void resetCorrupt(Path file) {
        lastLoadOutcome = FileStoreIO.quarantine(file) ? LoadOutcome.RESET_CORRUPT : LoadOutcome.UNREADABLE;
    }

    private static List<Photo> parse(String text) {
        try {
            JsonElement root = JsonParser.parseString(text);
            if (!(root instanceof JsonObject obj) || !(obj.get("photos") instanceof JsonArray array)) {
                return null;
            }
            List<Photo> result = new ArrayList<>();
            for (JsonElement e : array) {
                if (!(e instanceof JsonObject o)) {
                    return null;
                }
                String id = string(o, "id");
                String file = string(o, "file");
                String signature = string(o, "signature");
                Long taken = o.get("takenAtMillis") instanceof JsonPrimitive p && p.isNumber() ? p.getAsLong() : null;
                Boolean selfie = o.get("selfie") instanceof JsonPrimitive p && p.isBoolean() ? p.getAsBoolean() : null;
                if (id == null || file == null || signature == null || taken == null || selfie == null
                        || !id.matches("[0-9a-f]{16}") || !file.equals(id + ".png")) {
                    return null;
                }
                result.add(new Photo(id, file, taken, selfie, signature));
            }
            return result;
        } catch (RuntimeException e) {
            return null;
        }
    }

    private static String string(JsonObject o, String key) {
        return o.get(key) instanceof JsonPrimitive p && p.isString() ? p.getAsString() : null;
    }

    private boolean writeIndex() {
        JsonArray array = new JsonArray();
        for (Photo p : entries) {
            JsonObject o = new JsonObject();
            o.addProperty("id", p.id());
            o.addProperty("file", p.file());
            o.addProperty("takenAtMillis", p.takenAtMillis());
            o.addProperty("selfie", p.selfie());
            o.addProperty("signature", p.signature());
            array.add(o);
        }
        JsonObject root = new JsonObject();
        root.add("photos", array);

        try {
            FileStoreIO.writeAtomically(dir.resolve(INDEX), root.toString().getBytes(StandardCharsets.UTF_8));
            return true;
        } catch (IOException | RuntimeException e) {
            return false;
        }
    }
}
