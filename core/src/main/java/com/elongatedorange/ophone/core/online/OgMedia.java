package com.elongatedorange.ophone.core.online;

import com.elongatedorange.ophone.core.data.FileStoreIO;
import com.elongatedorange.ophone.core.ui.ImageSize;
import com.elongatedorange.ophone.protocol.Limits;
import java.io.IOException;
import java.net.URI;
import java.net.URISyntaxException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.FileTime;
import java.time.Instant;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.Deque;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Consumer;
import java.util.function.LongSupplier;
import java.util.function.Supplier;
import java.util.regex.Pattern;
import java.util.stream.Stream;

public final class OgMedia {
    public interface Http {
        void get(String path, String token, Consumer<Answer> done);

        void put(String path, String token, byte[] body, Consumer<Integer> status);
    }

    public record Answer(int status, byte[] body) {
        public static final int OK = 200;

        public static Answer of(byte[] body) {
            return body == null ? unreachable() : new Answer(OK, body);
        }

        public static Answer unreachable() {
            return new Answer(0, null);
        }
    }

    public enum State { MISSING, LOADING, READY, FAILED }

    static final String FOLDER = "og-cache";
    static final long CAP_BYTES = 300L * 1024 * 1024;
    static final int MAX_DOWNLOADS = 2;
    static final long RETRY_MS = 10_000;
    static final long BUSY_MS = 2_000;
    static final long BUSY_MAX_MS = 10_000;
    static final int REEL_MAX_FRAMES = Limits.OG_REEL_MAX_MILLIS / 1000 * 20 + 20;
    static final long REEL_MAX_MILLIS = Limits.OG_REEL_MAX_MILLIS + 1000;
    static final long RECHECK_MS = 1_000;
    static final long TOUCH_MS = 60_000;

    private static final Pattern PLAIN_ID = Pattern.compile("[A-Za-z0-9_-]{1," + Limits.OG_ID_MAX + "}");
    private static final String TEMP_SUFFIX = ".tmp";
    private static final int HTTP_FORBIDDEN = 403, HTTP_NOT_FOUND = 404, HTTP_BUSY = 429, HTTP_UNAVAILABLE = 503;

    private enum Kind {
        THUMB(".t.jpg", "/og/thumb/", Limits.OG_THUMB_MAX_BYTES),
        PHOTO(".p.jpg", "/og/media/", Limits.OG_PHOTO_MAX_BYTES),
        REEL(".r.avi", "/og/media/", Limits.OG_REEL_MAX_BYTES);

        final String suffix;
        final String route;
        final int maxBytes;

        Kind(String suffix, String route, int maxBytes) {
            this.suffix = suffix;
            this.route = route;
            this.maxBytes = maxBytes;
        }

        boolean accepts(byte[] bytes) {
            if (bytes == null || bytes.length == 0 || bytes.length > maxBytes) {
                return false;
            }
            return this == REEL ? ClipShrink.poster(bytes, REEL_MAX_FRAMES, REEL_MAX_MILLIS).isPresent()
                    : ImageSize.acceptableReceivedPhoto(bytes);
        }
    }

    private static final class Entry {
        State state = State.MISSING;
        Path file;
        long size;
        long checkedAt;
        long touchedAt;
        long retryAt;
        long busyFor;
        boolean waiting;
        boolean rejected;
        String token;
    }

    private record Job(String name, Kind kind, String postId, Entry entry, Path folder) {}

    private final Http http;
    private final Supplier<Optional<String>> token;
    private final Path root;
    private final LongSupplier nowMillis;
    private final long capBytes;
    private final Map<String, Entry> entries = new LinkedHashMap<>(64, 0.75f, true);
    private final Deque<Job> queue = new ArrayDeque<>();
    private int running;
    private long total;
    private Path spare;
    private UUID account;
    private Path folder;

    public OgMedia(Http http, Supplier<Optional<String>> token, Path dataDir, LongSupplier nowMillis) {
        this(http, token, dataDir, nowMillis, CAP_BYTES);
    }

    OgMedia(Http http, Supplier<Optional<String>> token, Path dataDir, LongSupplier nowMillis, long capBytes) {
        this.http = http;
        this.token = token;
        this.root = dataDir.resolve(FOLDER);
        this.nowMillis = nowMillis;
        this.capBytes = capBytes;
        dropSharedFiles();
    }

    public static URI httpUri(URI socket, String path) {
        String scheme = switch (String.valueOf(socket.getScheme()).toLowerCase(java.util.Locale.ROOT)) {
            case "wss", "https" -> "https";
            default -> "http";
        };
        try {
            return new URI(scheme, null, socket.getHost(), socket.getPort(), path, null, null);
        } catch (URISyntaxException e) {
            throw new IllegalArgumentException(e);
        }
    }

    public State thumb(String postId) {
        return state(Kind.THUMB, postId);
    }

    public State photo(String postId) {
        return state(Kind.PHOTO, postId);
    }

    public State reel(String postId) {
        return state(Kind.REEL, postId);
    }

    public Optional<Path> thumbFile(String postId) {
        return file(Kind.THUMB, postId);
    }

    public Optional<Path> photoFile(String postId) {
        return file(Kind.PHOTO, postId);
    }

    public Optional<Path> reelFile(String postId) {
        return file(Kind.REEL, postId);
    }

    public synchronized void forget(String postId) {
        if (!plain(postId)) {
            return;
        }
        for (Kind kind : Kind.values()) {
            Entry e = entries.remove(postId + kind.suffix);
            if (e != null && e.state == State.READY) {
                total -= e.size;
                FileStoreIO.deleteQuietly(e.file);
            }
        }
    }

    public synchronized void bind(UUID account) {
        if (Objects.equals(account, this.account)) {
            return;
        }
        this.account = account;
        empty(false);
        folder = account == null ? null : root.resolve(account.toString());
        if (folder != null) {
            adoptFolder();
            evict(null);
        }
    }

    public synchronized void wipe(UUID account) {
        if (account == null) {
            return;
        }
        if (account.equals(this.account)) {
            empty(true);
        }
        MessageStore.deleteTree(root.resolve(account.toString()));
    }

    public synchronized void wipe() {
        empty(true);
        try {
            if (!Files.isDirectory(root)) {
                return;
            }
            try (Stream<Path> inside = Files.list(root)) {
                for (Path each : inside.toList()) {
                    if (accountFolder(each)) {
                        MessageStore.deleteTree(each);
                    }
                }
            }
        } catch (IOException | RuntimeException e) {
            return;
        }
    }

    private void empty(boolean deleting) {
        if (deleting) {
            for (Entry e : entries.values()) {
                if (e.state == State.READY) {
                    FileStoreIO.deleteQuietly(e.file);
                }
            }
        }
        entries.clear();
        queue.clear();
        total = 0;
    }

    private static boolean accountFolder(Path path) {
        try {
            String name = path.getFileName().toString();
            return Files.isDirectory(path) && UUID.fromString(name).toString().equals(name);
        } catch (IllegalArgumentException e) {
            return false;
        }
    }

    private synchronized State state(Kind kind, String postId) {
        if (!plain(postId)) {
            return State.FAILED;
        }
        if (folder == null) {
            return State.MISSING;
        }
        String name = postId + kind.suffix;
        long now = nowMillis.getAsLong();
        Entry e = entries.get(name);
        if (e != null && e.state == State.READY) {
            if (stillThere(name, e, now)) {
                return State.READY;
            }
            e = null;
        }
        if (e != null && e.state == State.LOADING) {
            askAgain(new Job(name, kind, postId, e, folder), now);
            return State.LOADING;
        }
        if (e != null && (e.rejected || now < e.retryAt)) {
            return e.state;
        }
        Optional<String> session = session();
        if (session.isEmpty()) {
            return e == null ? State.MISSING : e.state;
        }
        if (e == null) {
            e = new Entry();
            entries.put(name, e);
        }
        e.state = State.LOADING;
        e.token = session.get();
        queue.add(new Job(name, kind, postId, e, folder));
        pump();
        return State.LOADING;
    }

    private void askAgain(Job job, long now) {
        Entry e = job.entry();
        if (!e.waiting || now < e.retryAt) {
            return;
        }
        Optional<String> session = session();
        if (session.isEmpty()) {
            return;
        }
        e.waiting = false;
        e.token = session.get();
        queue.add(job);
        pump();
    }

    private synchronized Optional<Path> file(Kind kind, String postId) {
        if (!plain(postId)) {
            return Optional.empty();
        }
        Entry e = entries.get(postId + kind.suffix);
        return e != null && e.state == State.READY ? Optional.of(e.file) : Optional.empty();
    }

    private boolean stillThere(String name, Entry e, long now) {
        if (now - e.checkedAt >= RECHECK_MS) {
            e.checkedAt = now;
            if (!Files.isRegularFile(e.file)) {
                entries.remove(name);
                total -= e.size;
                return false;
            }
        }
        if (now - e.touchedAt >= TOUCH_MS) {
            e.touchedAt = now;
            try {
                Files.setLastModifiedTime(e.file, FileTime.from(Instant.now()));
            } catch (IOException | RuntimeException ignored) {
            }
        }
        return true;
    }

    private Optional<String> session() {
        try {
            Optional<String> s = token.get();
            return s == null ? Optional.empty() : s;
        } catch (RuntimeException e) {
            return Optional.empty();
        }
    }

    private void pump() {
        while (running < MAX_DOWNLOADS && !queue.isEmpty()) {
            Job job = queue.poll();
            if (!current(job)) {
                continue;
            }
            running++;
            try {
                http.get(job.kind().route + job.postId(), job.entry().token, answer -> landed(job, answer));
            } catch (RuntimeException e) {
                landed(job, Answer.unreachable());
            }
        }
    }

    private synchronized boolean current(Job job) {
        return entries.get(job.name()) == job.entry() && job.entry().state == State.LOADING;
    }

    private void landed(Job job, Answer answer) {
        int status = answer == null ? 0 : answer.status();
        byte[] bytes = status == Answer.OK ? answer.body() : null;
        boolean accepted = bytes != null && job.kind().accepts(bytes);
        Path written = accepted && current(job) ? write(job.folder(), job.name(), bytes) : null;
        synchronized (this) {
            running--;
            Entry e = job.entry();
            long now = nowMillis.getAsLong();
            if (!current(job)) {
                if (written != null && (!job.folder().equals(folder) || !entries.containsKey(job.name()))) {
                    FileStoreIO.deleteQuietly(written);
                }
            } else if (written != null) {
                e.state = State.READY;
                e.file = written;
                e.size = bytes.length;
                e.checkedAt = now;
                e.touchedAt = now;
                e.busyFor = 0;
                total += e.size;
                evict(e);
            } else if (status == HTTP_BUSY || status == HTTP_UNAVAILABLE) {
                e.busyFor = e.busyFor == 0 ? BUSY_MS : Math.min(BUSY_MAX_MS, e.busyFor * 2);
                e.waiting = true;
                e.retryAt = now + e.busyFor;
            } else {
                e.state = State.FAILED;
                e.busyFor = 0;
                e.rejected = status == HTTP_FORBIDDEN || status == HTTP_NOT_FOUND || bytes != null && !accepted;
                e.retryAt = now + RETRY_MS;
            }
            pump();
        }
    }

    private Path write(Path folder, String name, byte[] bytes) {
        try {
            Path file = folder.resolve(name);
            FileStoreIO.writeAtomically(file, bytes);
            return file;
        } catch (IOException | RuntimeException e) {
            return writeSpare(name, bytes);
        }
    }

    private Path writeSpare(String name, byte[] bytes) {
        try {
            Path dir;
            synchronized (this) {
                if (spare == null || !Files.isDirectory(spare)) {
                    spare = Files.createTempDirectory("ophone-og");
                    spare.toFile().deleteOnExit();
                }
                dir = spare;
            }
            Path file = dir.resolve(name);
            FileStoreIO.writeAtomically(file, bytes);
            file.toFile().deleteOnExit();
            return file;
        } catch (IOException | RuntimeException e) {
            return null;
        }
    }

    private void evict(Entry keep) {
        Iterator<Map.Entry<String, Entry>> eldest = entries.entrySet().iterator();
        while (total > capBytes && eldest.hasNext()) {
            Entry e = eldest.next().getValue();
            if (e == keep || e.state != State.READY) {
                continue;
            }
            eldest.remove();
            total -= e.size;
            FileStoreIO.deleteQuietly(e.file);
        }
    }

    private void dropSharedFiles() {
        try {
            if (!Files.isDirectory(root)) {
                return;
            }
            try (Stream<Path> files = Files.list(root)) {
                for (Path file : files.toList()) {
                    String name = file.getFileName().toString();
                    String whole = name.endsWith(TEMP_SUFFIX) ? name.substring(0, name.length() - TEMP_SUFFIX.length())
                            : name;
                    if (cacheName(whole) && Files.isRegularFile(file)) {
                        FileStoreIO.deleteQuietly(file);
                    }
                }
            }
        } catch (IOException | RuntimeException e) {
            return;
        }
    }

    private void adoptFolder() {
        record Found(String name, Path file, long size, long modified) {}
        List<Found> found = new ArrayList<>();
        try {
            if (!Files.isDirectory(folder)) {
                return;
            }
            try (Stream<Path> files = Files.list(folder)) {
                for (Path file : files.toList()) {
                    String name = file.getFileName().toString();
                    if (name.endsWith(TEMP_SUFFIX)) {
                        if (cacheName(name.substring(0, name.length() - TEMP_SUFFIX.length()))) {
                            FileStoreIO.deleteQuietly(file);
                        }
                    } else if (cacheName(name) && Files.isRegularFile(file)) {
                        long modified = Files.getLastModifiedTime(file).toMillis();
                        found.add(new Found(name, file, Files.size(file), modified));
                    }
                }
            }
        } catch (IOException | RuntimeException e) {
            return;
        }
        found.sort(Comparator.comparingLong(Found::modified));
        long now = nowMillis.getAsLong();
        for (Found f : found) {
            Entry e = new Entry();
            e.state = State.READY;
            e.file = f.file();
            e.size = f.size();
            e.checkedAt = now;
            e.touchedAt = now;
            entries.put(f.name(), e);
            total += f.size();
        }
    }

    private static boolean cacheName(String name) {
        for (Kind kind : Kind.values()) {
            if (name.endsWith(kind.suffix) && plain(name.substring(0, name.length() - kind.suffix.length()))) {
                return true;
            }
        }
        return false;
    }

    private static boolean plain(String postId) {
        return postId != null && PLAIN_ID.matcher(postId).matches();
    }
}
