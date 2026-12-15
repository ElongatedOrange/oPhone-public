package com.elongatedorange.ophone.core.online;

import com.elongatedorange.ophone.core.data.LoadOutcome;
import com.elongatedorange.ophone.core.os.Notification;
import com.elongatedorange.ophone.core.os.NotificationCenter;
import com.elongatedorange.ophone.core.secure.Identity;
import com.elongatedorange.ophone.core.secure.IdentityFile;
import com.elongatedorange.ophone.core.secure.Pins;
import com.elongatedorange.ophone.core.secure.PublicIdentity;
import com.elongatedorange.ophone.core.secure.SecurityCode;
import com.elongatedorange.ophone.protocol.C2S;
import com.elongatedorange.ophone.protocol.Limits;
import com.elongatedorange.ophone.protocol.S2C;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.ArrayList;
import java.util.Base64;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.Consumer;
import java.util.function.LongSupplier;

public final class SecureKeys {
    public enum State {
        UNKNOWN, NONE, PINNED, DOWNGRADED, UNPINNED;

        public boolean keyed() {
            return this == PINNED || this == DOWNGRADED || this == UNPINNED;
        }

        public boolean sealable() {
            return this == PINNED || this == UNPINNED;
        }
    }

    public enum Change { FIRST, CHANGED }

    public interface Listener {
        void changed(UUID who, Change change);
    }

    static final String IDENTITY_FILE = "identity.json";
    static final String PINS_FILE = "pins.json";
    static final String TITLE = "Security";
    static final String CODE_CHANGED = "Your oPhone security code changed.";
    static final String PINS_LOST = "Saved security codes were lost. Compare codes with your contacts again.";
    static final long ASK_AGAIN_MILLIS = 10_000;

    private final OnlineClient client;
    private final NotificationCenter notifications;
    private final LongSupplier nowMillis;
    private final SecureRandom random;
    private final List<Listener> listeners = new ArrayList<>();
    private final Map<UUID, Boolean> told = new HashMap<>();
    private final Map<UUID, Long> asked = new HashMap<>();
    private final Map<UUID, String> codes = new HashMap<>();
    private final Map<UUID, PublicIdentity> seen = new HashMap<>();
    private final Set<UUID> owed = new HashSet<>();
    private final Set<UUID> changedUnsaved = new HashSet<>();
    private Consumer<String> problems = what -> System.getLogger("oPhone").log(System.Logger.Level.WARNING, what);

    private Path dir;
    private UUID account;
    private Pins pins;
    private Identity identity;
    private boolean published;
    private final boolean takesPart;
    private boolean blind;
    private long version;

    SecureKeys(OnlineClient client, NotificationCenter notifications, LongSupplier nowMillis, SecureRandom random) {
        this.client = client;
        this.notifications = notifications;
        this.nowMillis = nowMillis;
        this.random = random;
        this.takesPart = ModVersion.atLeast(client.modVersion(), Limits.E2E_SINCE);
    }

    public void onChange(Listener listener) {
        listeners.add(listener);
    }

    void onProblem(Consumer<String> sink) {
        problems = sink;
    }

    Set<UUID> noticesDue() {
        if (pins == null) {
            return Set.of();
        }
        return blind ? Set.copyOf(owed) : pins.noticesDue();
    }

    void noticed(UUID who) {
        owed.remove(who);
        if (pins != null && !blind) {
            pins.noticed(who);
        }
    }

    public boolean pinsUnavailable() {
        return blind;
    }

    public long version() {
        return version;
    }

    public Optional<UUID> account() {
        return Optional.ofNullable(account);
    }

    public Optional<Identity> identity() {
        return Optional.ofNullable(identity);
    }

    public Optional<PublicIdentity> keyOf(UUID who) {
        if (pins == null || who == null) {
            return Optional.empty();
        }
        return blind ? Optional.ofNullable(seen.get(who)) : pins.pinned(who);
    }

    public State stateOf(UUID who) {
        boolean pinned = keyOf(who).isPresent();
        boolean none = Boolean.FALSE.equals(told.get(who));
        if (blind) {
            return pinned && !none ? State.UNPINNED : State.DOWNGRADED;
        }
        if (pinned) {
            return none ? State.DOWNGRADED : State.PINNED;
        }
        return none || !takesPart ? State.NONE : State.UNKNOWN;
    }

    public Optional<String> securityCode(UUID who) {
        Optional<PublicIdentity> theirs = keyOf(who);
        if (identity == null || account == null || theirs.isEmpty()) {
            return Optional.empty();
        }
        return Optional.of(codes.computeIfAbsent(who,
                w -> SecurityCode.of(account, identity.signKey(), w, theirs.get().signKey())));
    }

    public boolean verified(UUID who) {
        return pins != null && !blind && who != null && pins.pin(who).map(Pins.Pin::verified).orElse(false);
    }

    public boolean held(UUID who) {
        return pins != null && !blind && who != null && pins.pin(who).map(Pins.Pin::held).orElse(false);
    }

    public boolean codeChanged(UUID who) {
        if (pins == null || who == null) {
            return false;
        }
        return blind ? changedUnsaved.contains(who) : pins.pin(who).map(Pins.Pin::codeChanged).orElse(false);
    }

    public void release(UUID who) {
        if (pins == null || who == null) {
            return;
        }
        if (changedUnsaved.remove(who) | (!blind && pins.release(who))) {
            version++;
        }
    }

    public void codeOpened(UUID who) {
        if (pins == null || who == null) {
            return;
        }
        if (changedUnsaved.remove(who) | (!blind && pins.codeSeen(who))) {
            version++;
        }
    }

    public void setVerified(UUID who, boolean verified) {
        if (pins != null && !blind && who != null && verified(who) != verified
                && pins.setVerified(who, verified)) {
            version++;
        }
    }

    public boolean setVerified(UUID who, byte[] comparedSignKey, boolean verified) {
        Optional<PublicIdentity> current = keyOf(who);
        if (comparedSignKey == null || current.isEmpty()
                || !MessageDigest.isEqual(current.get().signKey(), comparedSignKey)) {
            return false;
        }
        setVerified(who, verified);
        return verified(who) == verified;
    }

    public void ask(Collection<UUID> who) {
        long now = nowMillis.getAsLong();
        List<UUID> wanted = new ArrayList<>();
        for (UUID each : who) {
            Long before = asked.get(each);
            boolean waiting = before != null && now - before < ASK_AGAIN_MILLIS;
            if (each != null && !each.equals(account) && !told.containsKey(each) && !waiting
                    && !wanted.contains(each) && wanted.size() < Limits.KEYS_PER_REQUEST_MAX) {
                wanted.add(each);
            }
        }
        if (!wanted.isEmpty() && client.send(new C2S.KeysGet(wanted))) {
            wanted.forEach(each -> asked.put(each, now));
        }
    }

    void bind(Path accountDir, UUID uuid) {
        dir = accountDir;
        account = uuid;
        identity = null;
        pins = accountDir == null ? null : Pins.load(accountDir.resolve(PINS_FILE));
        LoadOutcome outcome = pins == null ? LoadOutcome.MISSING : pins.loadOutcome();
        blind = outcome == LoadOutcome.UNREADABLE;
        forgetSession();
        seen.clear();
        owed.clear();
        changedUnsaved.clear();
        codes.clear();
        version++;
        boolean known = accountDir != null && Files.isRegularFile(accountDir.resolve(IDENTITY_FILE));
        boolean kept = known && loadIdentity();
        boolean deleted = kept && outcome == LoadOutcome.MISSING;
        if (blind || outcome == LoadOutcome.RESET_CORRUPT || deleted) {
            notifications.post(new Notification(Messenger.APP_ID, TITLE, PINS_LOST, nowMillis.getAsLong()));
        }
    }

    void connectionChanged(OnlineStatus status) {
        forgetSession();
        version++;
        if (status == OnlineStatus.ONLINE && dir != null && identity == null) {
            loadIdentity();
        }
    }

    void handle(S2C m) {
        if (!(m instanceof S2C.Keys keys) || keys.list() == null || pins == null) {
            return;
        }
        for (S2C.AccountKey entry : keys.list()) {
            if (entry == null || entry.uuid() == null) {
                continue;
            }
            if (entry.uuid().equals(account)) {
                publishUnlessKnown(entry);
            } else {
                observe(entry);
            }
        }
    }

    private void observe(S2C.AccountKey entry) {
        UUID who = entry.uuid();
        if (!entry.present()) {
            told.put(who, false);
            version++;
            return;
        }
        Pins.Outcome outcome = decoded(entry).map(key -> blind ? glimpse(who, key) : pins.observe(who, key))
                .orElse(Pins.Outcome.REJECTED);
        if (outcome == Pins.Outcome.REJECTED) {
            return;
        }
        told.put(who, true);
        version++;
        if (outcome == Pins.Outcome.SAME) {
            return;
        }
        codes.remove(who);
        Change change = outcome == Pins.Outcome.FIRST ? Change.FIRST : Change.CHANGED;
        for (Listener listener : List.copyOf(listeners)) {
            try {
                listener.changed(who, change);
            } catch (RuntimeException e) {
                problems.accept("a key change listener failed: " + e.getClass().getName());
            }
        }
    }

    private Pins.Outcome glimpse(UUID who, PublicIdentity key) {
        if (!key.valid()) {
            return Pins.Outcome.REJECTED;
        }
        PublicIdentity before = seen.put(who, key);
        if (before == null) {
            return Pins.Outcome.FIRST;
        }
        if (before.equals(key)) {
            return Pins.Outcome.SAME;
        }
        owed.add(who);
        changedUnsaved.add(who);
        return Pins.Outcome.CHANGED;
    }

    private void publishUnlessKnown(S2C.AccountKey entry) {
        if (identity == null || published || !takesPart) {
            return;
        }
        PublicIdentity mine = identity.publicBundle();
        if (entry.present() && decoded(entry).filter(mine::equals).isPresent()) {
            return;
        }
        Base64.Encoder b64 = Base64.getEncoder();
        published = client.send(new C2S.KeyPublish(b64.encodeToString(mine.sealKey()),
                b64.encodeToString(mine.signKey()), b64.encodeToString(mine.sealKeySignature())));
    }

    private static Optional<PublicIdentity> decoded(S2C.AccountKey entry) {
        try {
            Base64.Decoder b64 = Base64.getDecoder();
            return Optional.of(new PublicIdentity(b64.decode(entry.sealKey()), b64.decode(entry.signKey()),
                    b64.decode(entry.sealKeySignature())));
        } catch (RuntimeException e) {
            return Optional.empty();
        }
    }

    private void forgetSession() {
        told.clear();
        asked.clear();
        published = false;
    }

    private boolean loadIdentity() {
        try {
            IdentityFile.Loaded loaded = IdentityFile.loadOrCreate(dir.resolve(IDENTITY_FILE), random);
            identity = loaded.identity();
            codes.clear();
            if (pins != null && pins.loadOutcome() == LoadOutcome.MISSING && !Files.exists(dir.resolve(PINS_FILE))) {
                pins.persist();
            }
            if (loaded.status() == IdentityFile.Status.REPLACED_CORRUPT) {
                notifications.post(new Notification(Messenger.APP_ID, TITLE, CODE_CHANGED, nowMillis.getAsLong()));
                return false;
            }
            return true;
        } catch (IOException | RuntimeException e) {
            identity = null;
            return false;
        }
    }
}
