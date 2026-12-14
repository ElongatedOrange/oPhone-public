package com.elongatedorange.ophone.core.call;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.google.gson.JsonPrimitive;
import com.elongatedorange.ophone.core.call.CallLogEntry.Outcome;
import com.elongatedorange.ophone.core.data.FileStoreIO;
import com.elongatedorange.ophone.core.data.LoadOutcome;
import com.elongatedorange.ophone.protocol.Limits;
import java.io.IOException;
import java.nio.charset.MalformedInputException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

public final class CallLog {
    public static final int MAX_ENTRIES = 100;
    static final String FILE = "calls.json";

    private final Path file;
    private final List<CallLogEntry> entries = new ArrayList<>();
    private LoadOutcome outcome = LoadOutcome.MISSING;
    private boolean loaded;

    public CallLog(Path accountDir) {
        this.file = accountDir.resolve(FILE);
    }

    public List<CallLogEntry> entries() {
        load();
        return List.copyOf(entries);
    }

    public LoadOutcome lastLoadOutcome() {
        load();
        return outcome;
    }

    public boolean add(CallLogEntry e) {
        load();
        if (outcome == LoadOutcome.UNREADABLE) {
            loaded = false;
            load();
            if (outcome == LoadOutcome.UNREADABLE) {
                if (!FileStoreIO.quarantine(file)) {
                    return false;
                }
                outcome = LoadOutcome.RESET_CORRUPT;
            }
        }
        List<CallLogEntry> next = new ArrayList<>(entries);
        next.addFirst(e);
        while (next.size() > MAX_ENTRIES) {
            next.removeLast();
        }
        if (!save(next)) {
            return false;
        }
        entries.clear();
        entries.addAll(next);
        return true;
    }

    private void load() {
        if (loaded) {
            return;
        }
        loaded = true;
        entries.clear();
        if (!Files.exists(file)) {
            outcome = LoadOutcome.MISSING;
            return;
        }
        String text;
        try {
            text = Files.readString(file);
        } catch (MalformedInputException e) {
            outcome = quarantine();
            return;
        } catch (IOException | RuntimeException e) {
            outcome = LoadOutcome.UNREADABLE;
            return;
        }
        int skipped = parse(text);
        if (skipped < 0) {
            entries.clear();
            outcome = quarantine();
            return;
        }
        outcome = skipped > 0 ? LoadOutcome.PARTIALLY_RECOVERED : LoadOutcome.OK;
    }

    private LoadOutcome quarantine() {
        return FileStoreIO.quarantine(file) ? LoadOutcome.RESET_CORRUPT : LoadOutcome.UNREADABLE;
    }

    private int parse(String text) {
        try {
            JsonElement root = JsonParser.parseString(text);
            if (!(root instanceof JsonObject o) || !(o.get("calls") instanceof JsonArray array)) {
                return -1;
            }
            int skipped = 0;
            for (JsonElement e : array) {
                CallLogEntry entry = entry(e);
                if (entry == null || entries.size() >= MAX_ENTRIES) {
                    skipped++;
                    continue;
                }
                entries.add(entry);
            }
            return skipped;
        } catch (RuntimeException e) {
            return -1;
        }
    }

    private static CallLogEntry entry(JsonElement e) {
        if (!(e instanceof JsonObject o)
                || !(o.get("peers") instanceof JsonArray peersJson)
                || !(o.get("names") instanceof JsonArray namesJson)
                || peersJson.isEmpty() || peersJson.size() > Limits.CALL_MAX_MEMBERS - 1
                || peersJson.size() != namesJson.size()) {
            return null;
        }
        List<UUID> peers = new ArrayList<>();
        List<String> names = new ArrayList<>();
        for (int i = 0; i < peersJson.size(); i++) {
            UUID peer = uuid(peersJson.get(i));
            if (peer == null || !(namesJson.get(i) instanceof JsonPrimitive n) || !n.isString()
                    || n.getAsString().length() > Limits.NAME_MAX) {
                return null;
            }
            peers.add(peer);
            names.add(n.getAsString());
        }
        Boolean incoming = bool(o, "incoming");
        Boolean video = bool(o, "video");
        Long at = number(o, "at");
        Long duration = number(o, "duration");
        Outcome outcome = o.get("outcome") instanceof JsonPrimitive p && p.isString() ? outcome(p.getAsString()) : null;
        if (incoming == null || video == null || at == null || duration == null || outcome == null
                || duration < 0 || duration > Integer.MAX_VALUE) {
            return null;
        }
        return new CallLogEntry(peers, names, incoming, outcome, at, (int) (long) duration, video);
    }

    private static UUID uuid(JsonElement e) {
        if (!(e instanceof JsonPrimitive p) || !p.isString()) {
            return null;
        }
        try {
            UUID u = UUID.fromString(p.getAsString());
            return u.toString().equals(p.getAsString()) ? u : null;
        } catch (IllegalArgumentException ex) {
            return null;
        }
    }

    private static Outcome outcome(String s) {
        try {
            return Outcome.valueOf(s);
        } catch (IllegalArgumentException e) {
            return null;
        }
    }

    private static Boolean bool(JsonObject o, String key) {
        return o.get(key) instanceof JsonPrimitive p && p.isBoolean() ? p.getAsBoolean() : null;
    }

    private static Long number(JsonObject o, String key) {
        if (!(o.get(key) instanceof JsonPrimitive p) || !p.isNumber()) {
            return null;
        }
        try {
            return p.getAsBigDecimal().longValueExact();
        } catch (ArithmeticException | NumberFormatException e) {
            return null;
        }
    }

    private boolean save(List<CallLogEntry> list) {
        JsonArray array = new JsonArray();
        for (CallLogEntry e : list) {
            JsonObject o = new JsonObject();
            JsonArray peers = new JsonArray();
            e.peers().forEach(p -> peers.add(p.toString()));
            JsonArray names = new JsonArray();
            e.names().forEach(names::add);
            o.add("peers", peers);
            o.add("names", names);
            o.addProperty("incoming", e.incoming());
            o.addProperty("outcome", e.outcome().name());
            o.addProperty("at", e.at());
            o.addProperty("duration", e.durationSeconds());
            o.addProperty("video", e.video());
            array.add(o);
        }
        JsonObject root = new JsonObject();
        root.add("calls", array);
        try {
            FileStoreIO.writeAtomically(file, root.toString().getBytes(StandardCharsets.UTF_8));
            return true;
        } catch (IOException | RuntimeException e) {
            return false;
        }
    }
}
