package com.elongatedorange.ophone.core.secure;

import com.elongatedorange.ophone.core.data.FileStoreIO;
import com.elongatedorange.ophone.core.data.LoadOutcome;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Base64;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.LongSupplier;

public final class Pins {
    private static final int VERSION = 1;

    public enum Outcome {
        FIRST,
        SAME,
        CHANGED,
        REJECTED
    }

    public record Pin(PublicIdentity identity, boolean verified, long firstSeen, boolean noticeDue, boolean held,
                      boolean codeChanged) {
        public Pin(PublicIdentity identity, boolean verified, long firstSeen) {
            this(identity, verified, firstSeen, false);
        }

        public Pin(PublicIdentity identity, boolean verified, long firstSeen, boolean noticeDue) {
            this(identity, verified, firstSeen, noticeDue, false, false);
        }

        Pin checked(boolean nowVerified) {
            return new Pin(identity, nowVerified, firstSeen, noticeDue, held && !nowVerified,
                    codeChanged && !nowVerified);
        }
    }

    private final Path file;
    private final LongSupplier clock;
    private final Map<UUID, Pin> pins = new HashMap<>();
    private LoadOutcome loadOutcome = LoadOutcome.MISSING;
    private boolean persisted = true;

    private Pins(Path file, LongSupplier clock) {
        this.file = file;
        this.clock = clock;
    }

    public static Pins load(Path file) {
        return load(file, System::currentTimeMillis);
    }

    public static Pins load(Path file, LongSupplier clock) {
        Pins pins = new Pins(file, clock);
        pins.read();
        return pins;
    }

    public synchronized LoadOutcome loadOutcome() {
        return loadOutcome;
    }

    public synchronized boolean persisted() {
        return persisted;
    }

    public synchronized Outcome observe(UUID id, PublicIdentity seen) {
        if (id == null || seen == null || !seen.valid()) {
            return Outcome.REJECTED;
        }
        Pin known = pins.get(id);
        if (known != null && known.identity().equals(seen)) {
            return Outcome.SAME;
        }
        boolean held = known != null && (known.verified() || known.held());
        pins.put(id, new Pin(seen, false, clock.getAsLong(), known != null, held, known != null));
        write();
        return known == null ? Outcome.FIRST : Outcome.CHANGED;
    }

    public synchronized Optional<PublicIdentity> pinned(UUID id) {
        return pin(id).map(Pin::identity);
    }

    public synchronized Optional<Pin> pin(UUID id) {
        return Optional.ofNullable(pins.get(id));
    }

    public synchronized boolean setVerified(UUID id, boolean verified) {
        Pin known = pins.get(id);
        if (known == null) {
            return false;
        }
        if (known.verified() != verified) {
            pins.put(id, known.checked(verified));
            write();
        }
        return true;
    }

    public synchronized boolean release(UUID id) {
        Pin known = pins.get(id);
        if (known == null || !(known.held() || known.codeChanged())) {
            return false;
        }
        pins.put(id, new Pin(known.identity(), known.verified(), known.firstSeen(), known.noticeDue(), false,
                false));
        write();
        return true;
    }

    public synchronized boolean codeSeen(UUID id) {
        Pin known = pins.get(id);
        if (known == null || !known.codeChanged()) {
            return false;
        }
        pins.put(id, new Pin(known.identity(), known.verified(), known.firstSeen(), known.noticeDue(),
                known.held(), false));
        write();
        return true;
    }

    public synchronized void persist() {
        write();
    }

    public synchronized Set<UUID> noticesDue() {
        Set<UUID> due = new HashSet<>();
        pins.forEach((id, pin) -> {
            if (pin.noticeDue()) {
                due.add(id);
            }
        });
        return due;
    }

    public synchronized void noticed(UUID id) {
        Pin known = pins.get(id);
        if (known != null && known.noticeDue()) {
            pins.put(id, new Pin(known.identity(), known.verified(), known.firstSeen(), false, known.held(),
                    known.codeChanged()));
            write();
        }
    }

    public synchronized boolean forget(UUID id) {
        if (pins.remove(id) == null) {
            return false;
        }
        write();
        return true;
    }

    private void read() {
        if (!Files.exists(file)) {
            return;
        }
        String text;
        try {
            text = Files.readString(file, StandardCharsets.ISO_8859_1);
        } catch (IOException | RuntimeException e) {
            loadOutcome = LoadOutcome.UNREADABLE;
            return;
        }
        try {
            pins.putAll(parse(text));
            loadOutcome = LoadOutcome.OK;
        } catch (RuntimeException e) {
            pins.clear();
            loadOutcome = FileStoreIO.quarantine(file) ? LoadOutcome.RESET_CORRUPT : LoadOutcome.UNREADABLE;
        }
    }

    private static Map<UUID, Pin> parse(String text) {
        JsonObject root = JsonParser.parseString(text).getAsJsonObject();
        if (root.get("version").getAsInt() != VERSION) {
            throw new IllegalArgumentException("version");
        }
        Base64.Decoder base64 = Base64.getDecoder();
        Map<UUID, Pin> out = new HashMap<>();
        for (Map.Entry<String, JsonElement> entry : root.getAsJsonObject("pins").entrySet()) {
            JsonObject json = entry.getValue().getAsJsonObject();
            PublicIdentity identity = new PublicIdentity(
                    base64.decode(json.get("sealKey").getAsString()),
                    base64.decode(json.get("signKey").getAsString()),
                    base64.decode(json.get("signature").getAsString()));
            if (!identity.valid()) {
                throw new IllegalArgumentException("pin");
            }
            out.put(UUID.fromString(entry.getKey()),
                    new Pin(identity, json.get("verified").getAsBoolean(), json.get("firstSeen").getAsLong(),
                            flag(json, "noticeDue"), flag(json, "held"), flag(json, "codeChanged")));
        }
        return out;
    }

    private static boolean flag(JsonObject json, String name) {
        return json.has(name) && json.get(name).getAsBoolean();
    }

    private void write() {
        if (loadOutcome == LoadOutcome.UNREADABLE) {
            persisted = false;
            return;
        }
        Base64.Encoder base64 = Base64.getEncoder();
        JsonObject entries = new JsonObject();
        pins.forEach((id, pin) -> {
            JsonObject json = new JsonObject();
            json.addProperty("sealKey", base64.encodeToString(pin.identity().sealKey()));
            json.addProperty("signKey", base64.encodeToString(pin.identity().signKey()));
            json.addProperty("signature", base64.encodeToString(pin.identity().sealKeySignature()));
            json.addProperty("verified", pin.verified());
            json.addProperty("firstSeen", pin.firstSeen());
            if (pin.noticeDue()) {
                json.addProperty("noticeDue", true);
            }
            if (pin.held()) {
                json.addProperty("held", true);
            }
            if (pin.codeChanged()) {
                json.addProperty("codeChanged", true);
            }
            entries.add(id.toString(), json);
        });
        JsonObject root = new JsonObject();
        root.addProperty("version", VERSION);
        root.add("pins", entries);
        try {
            FileStoreIO.writeAtomically(file, root.toString().getBytes(StandardCharsets.UTF_8));
            persisted = true;
        } catch (IOException | RuntimeException e) {
            persisted = false;
        }
    }
}
