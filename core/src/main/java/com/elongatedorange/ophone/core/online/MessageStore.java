package com.elongatedorange.ophone.core.online;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.google.gson.JsonPrimitive;
import com.elongatedorange.ophone.core.data.FileStoreIO;
import com.elongatedorange.ophone.core.data.LoadOutcome;
import com.elongatedorange.ophone.protocol.Card;
import com.elongatedorange.ophone.protocol.Cards;
import com.elongatedorange.ophone.protocol.Limits;
import com.elongatedorange.ophone.protocol.ProtocolException;
import java.io.IOException;
import java.nio.charset.MalformedInputException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.HexFormat;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.regex.Pattern;
import java.util.stream.Stream;

public final class MessageStore {
    static final int MAX_PER_THREAD = 500;
    static final int NOTE_MAX = 400;
    private static final Pattern SAFE_ID = Pattern.compile("[A-Za-z0-9-]{1,64}");
    private static final Pattern PHOTO_FILE = Pattern.compile("[a-z0-9-]{1,64}\\.jpg");
    private static final Pattern PHOTO_ID = Pattern.compile("[0-9a-f]{16}");
    private static final Pattern VIDEO_FILE = Pattern.compile("[a-z0-9-]{1,64}\\.avi");
    private static final Pattern SENDER =
            Pattern.compile("[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}");
    private static final Pattern THREAD_FILE =
            Pattern.compile("[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}\\.json");

    private final Path threadsDir;
    private final Path mediaDir;
    private final Map<UUID, ThreadData> cache = new HashMap<>();
    private boolean listed;
    private long version;

    private static final class ThreadData {
        final List<ChatMessage> messages = new ArrayList<>();
        int unread;
        LoadOutcome outcome = LoadOutcome.MISSING;
        int skippedOnLoad;
    }

    public MessageStore(Path accountDir) {
        this.threadsDir = accountDir.resolve("threads");
        this.mediaDir = accountDir.resolve("media");
    }

    public long version() {
        return version;
    }

    public List<UUID> threads() {
        if (!listed) {
            listed = true;
            if (Files.isDirectory(threadsDir)) {
                try (Stream<Path> files = Files.list(threadsDir)) {
                    files.map(p -> p.getFileName().toString())
                            .filter(n -> THREAD_FILE.matcher(n).matches())
                            .map(n -> UUID.fromString(n.substring(0, n.length() - ".json".length())))
                            .toList()
                            .forEach(this::load);
                } catch (IOException | RuntimeException e) {
                }
            }
        }
        List<UUID> result = new ArrayList<>();
        for (UUID peer : List.copyOf(cache.keySet())) {
            if (!load(peer).messages.isEmpty()) {
                result.add(peer);
            }
        }
        result.sort(Comparator.comparingLong((UUID p) -> load(p).messages.getLast().at()).reversed());
        return result;
    }

    public List<ChatMessage> thread(UUID peer) {
        return List.copyOf(load(peer).messages);
    }

    public enum Appended {
        SAVED,
        DUPLICATE,
        NOT_SAVED
    }

    public boolean append(UUID peer, ChatMessage m, byte[] photoJpeg) {
        return add(peer, m, photoJpeg) == Appended.SAVED;
    }

    public Appended add(UUID peer, ChatMessage m, byte[] photoJpeg) {
        return add(peer, m, photoJpeg, null);
    }

    public Appended add(UUID peer, ChatMessage m, byte[] photoJpeg, byte[] video) {
        if (m.id() == null || m.id().isBlank() || (m.card() != null && !storableCard(m.card()))) {
            return Appended.NOT_SAVED;
        }
        ThreadData t = writable(peer);
        if (t == null) {
            return Appended.NOT_SAVED;
        }
        if (indexOf(t, m.id()) >= 0) {
            return Appended.DUPLICATE;
        }
        String photoFile = null;
        String videoFile = null;
        Path media = mediaDir.resolve(peer.toString());
        try {
            if (photoJpeg != null && isJpeg(photoJpeg)) {
                photoFile = writeMedia(peer, m.id(), photoJpeg, ".jpg");
            }
            if (video != null && isClip(video)) {
                videoFile = writeMedia(peer, m.id(), video, ".avi");
            }
        } catch (IOException | RuntimeException e) {
            if (photoFile != null) {
                FileStoreIO.deleteQuietly(media.resolve(photoFile));
            }
            return Appended.NOT_SAVED;
        }
        int unreadBefore = t.unread;
        t.messages.add(m.withPhotoFile(photoFile).withVideoFile(videoFile));
        if (m.status() == ChatMessage.Status.RECEIVED) {
            t.unread++;
        }
        List<ChatMessage> dropped = new ArrayList<>();
        while (t.messages.size() > MAX_PER_THREAD) {
            dropped.add(t.messages.removeFirst());
        }
        t.unread = Math.min(t.unread, receivedCount(t));
        if (!save(peer, t)) {
            t.messages.removeLast();
            t.messages.addAll(0, dropped);
            t.unread = unreadBefore;
            if (photoFile != null) {
                FileStoreIO.deleteQuietly(media.resolve(photoFile));
            }
            if (videoFile != null) {
                FileStoreIO.deleteQuietly(media.resolve(videoFile));
            }
            if (photoFile != null || videoFile != null) {
                FileStoreIO.deleteQuietly(media);
            }
            return Appended.NOT_SAVED;
        }
        for (ChatMessage d : dropped) {
            if (d.photoFile() != null) {
                FileStoreIO.deleteQuietly(media.resolve(d.photoFile()));
            }
            if (d.videoFile() != null) {
                FileStoreIO.deleteQuietly(media.resolve(d.videoFile()));
            }
        }
        version++;
        return Appended.SAVED;
    }

    private ThreadData writable(UUID peer) {
        ThreadData t = load(peer);
        if (t.outcome != LoadOutcome.UNREADABLE) {
            return t;
        }
        cache.remove(peer);
        t = load(peer);
        if (t.outcome != LoadOutcome.UNREADABLE) {
            return t;
        }
        if (FileStoreIO.quarantine(threadFile(peer))) {
            t.outcome = LoadOutcome.RESET_CORRUPT;
            return t;
        }
        return null;
    }

    public void setStatus(UUID peer, String id, ChatMessage.Status s, String newId) {
        ThreadData t = load(peer);
        int i = indexOf(t, id);
        if (i < 0) {
            return;
        }
        String replacement = newId == null || newId.isBlank() || indexOf(t, newId) >= 0 ? null : newId;
        t.messages.set(i, t.messages.get(i).withStatus(s, replacement));
        save(peer, t);
        version++;
    }

    public void annotate(UUID peer, String id, String note) {
        ThreadData t = load(peer);
        int i = indexOf(t, id);
        String kept = note == null || note.length() > NOTE_MAX || !showable(note) ? null : note;
        if (i < 0 || Objects.equals(t.messages.get(i).note(), kept)) {
            return;
        }
        t.messages.set(i, t.messages.get(i).withNote(kept));
        save(peer, t);
        version++;
    }

    public void setPlain(UUID peer, String id, boolean plain) {
        ThreadData t = load(peer);
        int i = indexOf(t, id);
        if (i < 0 || t.messages.get(i).plain() == plain) {
            return;
        }
        t.messages.set(i, t.messages.get(i).withPlain(plain));
        save(peer, t);
        version++;
    }

    public boolean remove(UUID peer, String id) {
        ThreadData t = load(peer);
        int i = indexOf(t, id);
        if (i < 0) {
            return false;
        }
        ChatMessage gone = t.messages.remove(i);
        int unreadBefore = t.unread;
        t.unread = Math.min(t.unread, receivedCount(t));
        if (!save(peer, t)) {
            t.messages.add(i, gone);
            t.unread = unreadBefore;
            return false;
        }
        version++;
        return true;
    }

    public int unread(UUID peer) {
        return load(peer).unread;
    }

    public void markRead(UUID peer) {
        ThreadData t = load(peer);
        if (t.unread != 0) {
            t.unread = 0;
            save(peer, t);
            version++;
        }
    }

    public Optional<Path> photoPath(UUID peer, String photoFile) {
        if (photoFile == null || !PHOTO_FILE.matcher(photoFile).matches()) {
            return Optional.empty();
        }
        Path p = mediaDir.resolve(peer.toString()).resolve(photoFile);
        return Files.isRegularFile(p) ? Optional.of(p) : Optional.empty();
    }

    public Optional<Path> videoPath(UUID peer, String videoFile) {
        if (videoFile == null || !VIDEO_FILE.matcher(videoFile).matches()) {
            return Optional.empty();
        }
        Path p = mediaDir.resolve(peer.toString()).resolve(videoFile);
        return Files.isRegularFile(p) ? Optional.of(p) : Optional.empty();
    }

    static boolean isClip(byte[] b) {
        return b.length > 12 && b.length <= Limits.VIDEO_MAX_BYTES && b[0] == 'R' && b[1] == 'I' && b[2] == 'F'
                && b[3] == 'F' && b[8] == 'A' && b[9] == 'V' && b[10] == 'I' && b[11] == ' ';
    }

    public void deleteThread(UUID peer) {
        cache.remove(peer);
        version++;
        FileStoreIO.deleteQuietly(threadFile(peer));
        deleteTree(mediaDir.resolve(peer.toString()));
    }

    public LoadOutcome lastLoadOutcome(UUID peer) {
        return load(peer).outcome;
    }

    public int skippedOnLoad(UUID peer) {
        return load(peer).skippedOnLoad;
    }

    static boolean isJpeg(byte[] b) {
        return b.length >= 3 && b.length <= Limits.PHOTO_MAX_BYTES
                && (b[0] & 0xFF) == 0xFF && (b[1] & 0xFF) == 0xD8 && (b[2] & 0xFF) == 0xFF;
    }

    private String writeMedia(UUID peer, String id, byte[] bytes, String extension) throws IOException {
        Path dir = mediaDir.resolve(peer.toString());
        String base = SAFE_ID.matcher(id).matches() ? id.toLowerCase(Locale.ROOT) : hash(id);
        if (Files.exists(dir.resolve(base + extension))) {
            base = hash(id);
        }
        String name = base + extension;
        if (Files.exists(dir.resolve(name))) {
            return null;
        }
        FileStoreIO.writeAtomically(dir.resolve(name), bytes);
        return name;
    }

    private static String hash(String id) {
        try {
            byte[] d = MessageDigest.getInstance("SHA-256").digest(id.getBytes(StandardCharsets.UTF_8));
            return "h" + HexFormat.of().formatHex(d, 0, 16);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    static void deleteTree(Path root) {
        if (!Files.exists(root)) {
            return;
        }
        try (Stream<Path> all = Files.walk(root)) {
            all.sorted(Comparator.reverseOrder()).forEach(FileStoreIO::deleteQuietly);
        } catch (IOException | RuntimeException e) {
        }
    }

    private Path threadFile(UUID peer) {
        return threadsDir.resolve(peer + ".json");
    }

    private static int indexOf(ThreadData t, String id) {
        for (int i = 0; i < t.messages.size(); i++) {
            if (t.messages.get(i).id().equals(id)) {
                return i;
            }
        }
        return -1;
    }

    private static int receivedCount(ThreadData t) {
        int n = 0;
        for (ChatMessage m : t.messages) {
            if (m.status() == ChatMessage.Status.RECEIVED) {
                n++;
            }
        }
        return n;
    }

    private ThreadData load(UUID peer) {
        ThreadData cached = cache.get(peer);
        if (cached != null) {
            return cached;
        }
        ThreadData t = new ThreadData();
        cache.put(peer, t);
        version++;
        Path file = threadFile(peer);
        if (!Files.exists(file)) {
            return t;
        }
        String text;
        try {
            text = Files.readString(file);
        } catch (MalformedInputException e) {
            t.outcome = quarantine(file);
            return t;
        } catch (IOException | RuntimeException e) {
            t.outcome = LoadOutcome.UNREADABLE;
            return t;
        }
        if (!parse(text, t)) {
            t.messages.clear();
            t.unread = 0;
            t.skippedOnLoad = 0;
            t.outcome = quarantine(file);
            return t;
        }
        t.outcome = t.skippedOnLoad > 0 ? LoadOutcome.PARTIALLY_RECOVERED : LoadOutcome.OK;
        return t;
    }

    private static LoadOutcome quarantine(Path file) {
        return FileStoreIO.quarantine(file) ? LoadOutcome.RESET_CORRUPT : LoadOutcome.UNREADABLE;
    }

    private static boolean parse(String text, ThreadData t) {
        try {
            JsonElement root = JsonParser.parseString(text);
            if (!(root instanceof JsonObject o) || !(o.get("messages") instanceof JsonArray array)) {
                return false;
            }
            Set<String> ids = new HashSet<>();
            for (JsonElement e : array) {
                ChatMessage m = message(e);
                if (m == null || !ids.add(m.id())) {
                    t.skippedOnLoad++;
                    continue;
                }
                t.messages.add(m);
            }
            while (t.messages.size() > MAX_PER_THREAD) {
                t.messages.removeFirst();
            }
            int unread = 0;
            if (o.get("unread") instanceof JsonPrimitive u && u.isNumber()) {
                unread = u.getAsInt();
            } else {
                t.skippedOnLoad++;
            }
            t.unread = Math.max(0, Math.min(unread, receivedCount(t)));
            return true;
        } catch (RuntimeException e) {
            return false;
        }
    }

    private static ChatMessage message(JsonElement e) {
        if (!(e instanceof JsonObject o)) {
            return null;
        }
        String id = string(o, "id");
        String text = string(o, "text");
        String status = string(o, "status");
        Boolean mine = o.get("mine") instanceof JsonPrimitive p && p.isBoolean() ? p.getAsBoolean() : null;
        Long at = o.get("at") instanceof JsonPrimitive p && p.isNumber() ? p.getAsLong() : null;
        String photoFile = optional(o, "photo", PHOTO_FILE);
        String photoId = optional(o, "photoId", PHOTO_ID);
        String videoFile = optional(o, "video", VIDEO_FILE);
        String sender = optional(o, "sender", SENDER);
        JsonElement rejected = o.get("photoRejected");
        JsonElement system = o.get("system");
        JsonElement plain = o.get("plain");
        if (id == null || id.isBlank() || text == null || status == null || mine == null || at == null
                || INVALID.equals(photoFile) || INVALID.equals(photoId) || INVALID.equals(videoFile)
                || INVALID.equals(sender)
                || (rejected != null && !(rejected instanceof JsonPrimitive r && r.isBoolean()))
                || (system != null && !(system instanceof JsonPrimitive y && y.isBoolean()))
                || (plain != null && !(plain instanceof JsonPrimitive q && q.isBoolean()))) {
            return null;
        }
        boolean systemLine = system != null && system.getAsBoolean();
        ChatMessage.Status s;
        try {
            s = ChatMessage.Status.valueOf(status);
        } catch (IllegalArgumentException ex) {
            return null;
        }
        if (mine == (s == ChatMessage.Status.RECEIVED) || (photoId != null && !mine)
                || systemLine && (mine || photoFile != null || videoFile != null || o.has("card"))) {
            return null;
        }
        String card = null;
        JsonElement c = o.get("card");
        if (c != null && !c.isJsonNull()) {
            card = string(o, "card");
            if (!storableCard(card) || !text.isEmpty() || photoFile != null || photoId != null
                    || videoFile != null) {
                return null;
            }
        }
        if (s == ChatMessage.Status.SENDING) {
            s = ChatMessage.Status.FAILED;
        }
        return new ChatMessage(id, mine, at, text, photoFile, s, photoId, rejected != null && rejected.getAsBoolean(),
                card, mine ? null : sender, videoFile, systemLine, note(o),
                plain != null && plain.getAsBoolean() && !systemLine);
    }

    private static String note(JsonObject o) {
        String note = string(o, "note");
        return note != null && note.length() <= NOTE_MAX && showable(note) ? note : null;
    }

    static boolean storableCard(String card) {
        try {
            return switch (Cards.decode(card)) {
                case Card.Location c -> showable(c.label());
                case Card.LiveStart c -> showable(c.label());
                case Card.Duel c -> false;
                case Card.OgPost c -> !c.postId().isBlank();
            };
        } catch (ProtocolException | RuntimeException e) {
            return false;
        }
    }

    static boolean showable(String label) {
        if (label == null || label.isBlank()) {
            return false;
        }
        for (int i = 0; i < label.length(); i++) {
            switch (Character.getType(label.charAt(i))) {
                case Character.CONTROL, Character.FORMAT, Character.LINE_SEPARATOR, Character.PARAGRAPH_SEPARATOR,
                     Character.SURROGATE, Character.UNASSIGNED, Character.PRIVATE_USE -> {
                    return false;
                }
                default -> { }
            }
        }
        return true;
    }

    private static final String INVALID = "<invalid>";

    private static String optional(JsonObject o, String key, Pattern valid) {
        JsonElement e = o.get(key);
        if (e == null || e.isJsonNull()) {
            return null;
        }
        String v = string(o, key);
        return v != null && valid.matcher(v).matches() ? v : INVALID;
    }

    private static String string(JsonObject o, String key) {
        return o.get(key) instanceof JsonPrimitive p && p.isString() ? p.getAsString() : null;
    }

    private boolean save(UUID peer, ThreadData t) {
        if (t.outcome == LoadOutcome.UNREADABLE) {
            return false;
        }
        JsonArray array = new JsonArray();
        for (ChatMessage m : t.messages) {
            JsonObject o = new JsonObject();
            o.addProperty("id", m.id());
            o.addProperty("mine", m.mine());
            o.addProperty("at", m.at());
            o.addProperty("text", m.text());
            if (m.photoFile() != null) {
                o.addProperty("photo", m.photoFile());
            }
            if (m.photoId() != null) {
                o.addProperty("photoId", m.photoId());
            }
            if (m.photoRejected()) {
                o.addProperty("photoRejected", true);
            }
            if (m.card() != null) {
                o.addProperty("card", m.card());
            }
            if (m.videoFile() != null) {
                o.addProperty("video", m.videoFile());
            }
            if (m.sender() != null) {
                o.addProperty("sender", m.sender());
            }
            if (m.system()) {
                o.addProperty("system", true);
            }
            if (m.note() != null) {
                o.addProperty("note", m.note());
            }
            if (m.plain()) {
                o.addProperty("plain", true);
            }
            o.addProperty("status", m.status().name());
            array.add(o);
        }
        JsonObject root = new JsonObject();
        root.addProperty("unread", t.unread);
        root.add("messages", array);
        try {
            FileStoreIO.writeAtomically(threadFile(peer), root.toString().getBytes(StandardCharsets.UTF_8));
            return true;
        } catch (IOException | RuntimeException e) {
            return false;
        }
    }
}
