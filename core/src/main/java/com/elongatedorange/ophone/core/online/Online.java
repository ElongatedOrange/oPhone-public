package com.elongatedorange.ophone.core.online;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.google.gson.JsonPrimitive;
import com.elongatedorange.ophone.core.call.CallLog;
import com.elongatedorange.ophone.core.call.Calls;
import com.elongatedorange.ophone.core.call.MediaEngine;
import com.elongatedorange.ophone.core.data.FileStoreIO;
import com.elongatedorange.ophone.core.data.PhotoIndex;
import com.elongatedorange.ophone.core.data.ScoreStore;
import com.elongatedorange.ophone.core.data.Settings;
import com.elongatedorange.ophone.core.duel.Duels;
import com.elongatedorange.ophone.core.maps.WorldPos;
import com.elongatedorange.ophone.core.os.NotificationCenter;
import com.elongatedorange.ophone.protocol.C2S;
import com.elongatedorange.ophone.protocol.S2C;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.SecureRandom;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Consumer;
import java.util.function.LongSupplier;
import java.util.function.Supplier;
import java.util.function.UnaryOperator;
import java.util.stream.Stream;

public final class Online {
    @FunctionalInterface
    public interface Background {
        <T> void run(Supplier<T> work, Consumer<Optional<T>> then);
    }

    static final String ACCOUNT_FILE = "account.json";

    private final OnlineClient client;
    private final Supplier<OnlineGate> gate;
    private final Path accountsRoot;
    private final Consumer<UnaryOperator<Settings>> updateSettings;
    private final Contacts contacts;
    private final Groups groups;
    private final Messenger messenger;
    private final Calls calls;
    private final Boards boards;
    private final Og og;
    private final Supplier<Settings> settings;
    private final Locations locations;
    private final Duels duels;
    private final SecureKeys keys;
    private final SealedMessages sealed;

    private String username;
    private UUID account;
    private MessageStore store;
    private CallLog callLog;
    private int deleteRequestId;
    private Consumer<Boolean> deleteDone;
    private boolean deleteConnectionLost;
    private OgMedia ogMedia;
    private boolean consentSeen;

    public Online(OnlineClient client, Supplier<OnlineGate> gate, Path accountsRoot, PhotoIndex photos,
                  NotificationCenter notifications, Consumer<UnaryOperator<Settings>> updateSettings,
                  LongSupplier nowMillis, Background background, Supplier<Settings> settings,
                  Supplier<MediaEngine> engine, ScoreStore scores, Supplier<String> playerName,
                  Supplier<Optional<WorldPos>> position) {
        this.client = client;
        this.gate = gate;
        this.accountsRoot = accountsRoot;
        this.updateSettings = updateSettings;
        this.settings = settings;
        this.contacts = new Contacts(client, this::allowed);
        this.boards = new Boards(client, this::allowed, scores, playerName, nowMillis);
        this.og = new Og(client, this::allowed, nowMillis);
        this.groups = new Groups(client, this::allowed);
        SecureRandom random = new SecureRandom();
        this.keys = new SecureKeys(client, notifications, nowMillis, random);
        this.sealed = new SealedMessages(keys, contacts, groups, random, nowMillis);
        this.messenger = new Messenger(client, contacts, groups, () -> store, this::usableStore, () -> account, photos,
                notifications, nowMillis, background, keys, sealed);
        this.locations = new Locations(client, contacts, messenger, position, notifications, nowMillis,
                this::allowed, this::usableStore, keys, sealed);
        messenger.setPlaceSink(locations::cardReceived);
        contacts.onCut(locations::cut);
        this.duels = new Duels(messenger::sendCard, contacts::isFriend, contacts::nameOf, notifications, nowMillis,
                this::allowed);
        messenger.setDuelSink(duels);
        client.onStatus(this::statusChanged);
        client.onMessage(this::received);
        this.calls = new Calls(client, contacts, engine, notifications, settings, nowMillis, this::usableLog,
                new CallProofs(keys));
        username = client.username();
        bind(accountNamed(username));
    }

    public Online(OnlineClient client, Supplier<OnlineGate> gate, Path accountsRoot, PhotoIndex photos,
                  NotificationCenter notifications, Consumer<UnaryOperator<Settings>> updateSettings,
                  LongSupplier nowMillis, Background background, Supplier<Settings> settings,
                  Supplier<MediaEngine> engine, ScoreStore scores, Supplier<String> playerName) {
        this(client, gate, accountsRoot, photos, notifications, updateSettings, nowMillis, background, settings,
                engine, scores, playerName, Optional::empty);
    }

    public OnlineStatus status() {
        return client.status();
    }

    public OnlineGate gate() {
        return gate.get();
    }

    public Contacts contacts() {
        return contacts;
    }

    public Messenger messenger() {
        return messenger;
    }

    public SecureKeys keys() {
        return keys;
    }

    SealedMessages sealed() {
        return sealed;
    }

    public Groups groups() {
        return groups;
    }

    public void setClips(com.elongatedorange.ophone.core.data.ClipIndex clips) {
        messenger.setClips(clips);
    }

    public Calls calls() {
        return calls;
    }

    public Boards boards() {
        return boards;
    }

    public Og og() {
        return og;
    }

    public void setOgMedia(OgMedia media) {
        ogMedia = media;
        og.cacheIn(media);
        if (media != null) {
            media.bind(account);
        }
    }

    public Locations locations() {
        return locations;
    }

    public Duels duels() {
        return duels;
    }

    public Optional<MessageStore> messages() {
        return Optional.ofNullable(usableStore());
    }

    public void acceptTerms() {
        updateSettings.accept(s -> s.withOnlineConsent(true));
    }

    public boolean deleteAccount(Consumer<Boolean> done) {
        if (deleteDone != null || account == null || !allowed()) {
            return false;
        }
        int id = client.nextId();
        if (!client.send(new C2S.DeleteAccount(id))) {
            return false;
        }
        deleteRequestId = id;
        deleteDone = done;
        deleteConnectionLost = false;
        return true;
    }

    public Long bannedUntil() {
        return client.bannedUntil();
    }

    public void reconnectNow() {
        client.reconnectNow();
    }

    public void tick() {
        String now = client.username();
        if (!sameName(now, username)) {
            username = now;
            bind(null);
        }
        if (deleteDone != null && deleteConnectionLost) {
            settleDelete(false);
        }
        boolean consent = settings.get().onlineConsent();
        if (consentSeen && !consent && ogMedia != null) {
            ogMedia.wipe();
        }
        consentSeen = consent;
        client.tick();
        messenger.tick();
        locations.tick();
        duels.tick();
        if (!allowed() && calls.phase() != Calls.Phase.IDLE) {
            calls.reset();
        }
        calls.tick();
        boards.tick();
        og.tick();
    }

    private boolean allowed() {
        return gate.get().allowed();
    }

    private MessageStore usableStore() {
        return allowed() ? store : null;
    }

    private CallLog usableLog() {
        return allowed() ? callLog : null;
    }

    private void bind(UUID uuid) {
        if (Objects.equals(uuid, account)) {
            return;
        }
        messenger.reset();
        locations.reset();
        calls.reset();
        contacts.clear();
        og.bind();
        groups.bind(uuid == null ? null : accountsRoot.resolve(uuid.toString()));
        boards.bind(uuid == null ? null : accountsRoot.resolve(uuid.toString()));
        keys.bind(uuid == null ? null : accountsRoot.resolve(uuid.toString()), uuid);
        sealed.bind(uuid == null ? null : accountsRoot.resolve(uuid.toString()));
        messenger.bind(uuid == null ? null : accountsRoot.resolve(uuid.toString()));
        locations.bind(uuid == null ? null : accountsRoot.resolve(uuid.toString()));
        account = uuid;
        if (ogMedia != null) {
            ogMedia.bind(uuid);
        }
        store = uuid == null ? null : new MessageStore(accountsRoot.resolve(uuid.toString()));
        callLog = uuid == null ? null : new CallLog(accountsRoot.resolve(uuid.toString()));
        duels.bind(uuid == null ? null : accountsRoot.resolve(uuid.toString()));
    }

    private UUID accountNamed(String name) {
        if (name == null || name.isBlank() || !Files.isDirectory(accountsRoot)) {
            return null;
        }
        List<UUID> matches = new ArrayList<>();
        try (Stream<Path> dirs = Files.list(accountsRoot)) {
            for (Path dir : dirs.toList()) {
                UUID uuid = parseUuid(dir.getFileName().toString());
                if (uuid != null && sameName(name, recordedName(dir))) {
                    matches.add(uuid);
                }
            }
        } catch (IOException | RuntimeException e) {
            return null;
        }
        return matches.size() == 1 ? matches.getFirst() : null;
    }

    private static String recordedName(Path accountDir) {
        try {
            JsonObject o = JsonParser.parseString(Files.readString(accountDir.resolve(ACCOUNT_FILE)))
                    .getAsJsonObject();
            return o.get("name") instanceof JsonPrimitive p && p.isString() ? p.getAsString() : null;
        } catch (IOException | RuntimeException e) {
            return null;
        }
    }

    private void recordName(UUID uuid, String name) {
        if (name == null || name.isBlank()) {
            return;
        }
        JsonObject o = new JsonObject();
        o.addProperty("name", name);
        try {
            FileStoreIO.writeAtomically(accountsRoot.resolve(uuid.toString()).resolve(ACCOUNT_FILE),
                    o.toString().getBytes(StandardCharsets.UTF_8));
        } catch (IOException | RuntimeException e) {
        }
    }

    private static UUID parseUuid(String s) {
        try {
            UUID u = UUID.fromString(s);
            return u.toString().equals(s) ? u : null;
        } catch (IllegalArgumentException e) {
            return null;
        }
    }

    private static boolean sameName(String a, String b) {
        return a == null ? b == null : b != null && a.toLowerCase(Locale.ROOT).equals(b.toLowerCase(Locale.ROOT));
    }

    private void statusChanged(OnlineStatus s) {
        if (s == OnlineStatus.ONLINE) {
            if (deleteDone != null) {
                settleDelete(false);
            }
            client.self().ifPresent(uuid -> {
                recordName(uuid, client.selfName().orElse(null));
                bind(uuid);
            });
        } else {
            contacts.connectionLost();
            groups.connectionLost();
            if (deleteDone != null) {
                deleteConnectionLost = true;
            }
        }
        keys.connectionChanged(s);
        messenger.connectionChanged(s);
        locations.connectionChanged(s);
        boards.connectionChanged(s);
        og.connectionChanged(s);
    }

    private void received(S2C m) {
        switch (m) {
            case S2C.Closing c when c.reason() == S2C.Closing.Reason.DELETED -> {
                accountDeleted();
                if (deleteDone != null) {
                    settleDelete(true);
                }
            }
            case S2C.Ok ok when deleteDone != null && ok.re() == deleteRequestId -> {
                accountDeleted();
                settleDelete(true);
            }
            case S2C.Error e when deleteDone != null && e.re() == deleteRequestId -> settleDelete(false);
            default -> {
                contacts.handle(m);
                groups.handle(m);
                keys.handle(m);
                messenger.handle(m);
                locations.handle(m);
                boards.handle(m);
                og.handle(m);
                if (m instanceof S2C.Contacts) {
                    duels.friendsChanged();
                }
            }
        }
    }

    private void accountDeleted() {
        UUID gone = account;
        bind(null);
        if (gone != null) {
            MessageStore.deleteTree(accountsRoot.resolve(gone.toString()));
            if (ogMedia != null) {
                ogMedia.wipe(gone);
            }
        }
        updateSettings.accept(s -> s.withOnlineConsent(false));
    }

    private void settleDelete(boolean deleted) {
        Consumer<Boolean> done = deleteDone;
        deleteDone = null;
        deleteConnectionLost = false;
        done.accept(deleted);
    }
}
