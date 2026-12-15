package com.elongatedorange.ophone.core.online;

import com.elongatedorange.ophone.core.data.FileStoreIO;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import java.util.function.LongSupplier;

final class SealedSeen {
    static final int KEPT = 2000;
    static final String FOLDER = "sealed-seen";

    private static final class Record {
        final Map<String, Long> ids = new HashMap<>();
        long floor = Long.MIN_VALUE;
    }

    private final Path folder;
    private final LongSupplier nowMillis;
    private final Map<UUID, Record> records = new HashMap<>();

    SealedSeen(Path folder, LongSupplier nowMillis) {
        this.folder = folder;
        this.nowMillis = nowMillis;
    }

    static Path fileOf(Path folder, UUID sender) {
        return folder.resolve(sender + ".json");
    }

    enum Verdict { FRESH, REPEATED, REFUSED }

    boolean known(UUID sender, String id, long stamp) {
        return check(sender, id, stamp) != Verdict.FRESH;
    }

    Verdict check(UUID sender, String id, long stamp) {
        Record record = of(sender);
        if (id != null && record.ids.containsKey(id)) {
            return Verdict.REPEATED;
        }
        return id == null || stamp <= record.floor ? Verdict.REFUSED : Verdict.FRESH;
    }

    void accept(UUID sender, String id, long stamp) {
        Record record = of(sender);
        if (id == null || record.ids.putIfAbsent(id, stamp) != null) {
            return;
        }
        while (record.ids.size() > KEPT) {
            Map.Entry<String, Long> oldest = null;
            for (Map.Entry<String, Long> each : record.ids.entrySet()) {
                if (oldest == null || each.getValue() < oldest.getValue()) {
                    oldest = each;
                }
            }
            record.floor = Math.max(record.floor, oldest.getValue());
            record.ids.remove(oldest.getKey());
        }
        save(sender, record);
    }

    private Record of(UUID sender) {
        return records.computeIfAbsent(sender, this::load);
    }

    private Record load(UUID sender) {
        Record record = new Record();
        Path file = folder == null ? null : fileOf(folder, sender);
        if (file == null || !Files.exists(file)) {
            return record;
        }
        try {
            JsonObject root = JsonParser.parseString(Files.readString(file)).getAsJsonObject();
            record.floor = root.get("floor").getAsLong();
            for (JsonElement each : root.getAsJsonArray("seen")) {
                JsonArray pair = each.getAsJsonArray();
                record.ids.put(pair.get(0).getAsString(), pair.get(1).getAsLong());
            }
        } catch (IOException | RuntimeException e) {
            record.ids.clear();
            record.floor = nowMillis.getAsLong();
        }
        return record;
    }

    private void save(UUID sender, Record record) {
        if (folder == null) {
            return;
        }
        JsonArray seen = new JsonArray();
        record.ids.forEach((id, stamp) -> {
            JsonArray pair = new JsonArray();
            pair.add(id);
            pair.add(stamp);
            seen.add(pair);
        });
        JsonObject root = new JsonObject();
        root.addProperty("floor", record.floor);
        root.add("seen", seen);
        try {
            Files.createDirectories(folder);
            FileStoreIO.writeAtomically(fileOf(folder, sender), root.toString().getBytes(StandardCharsets.UTF_8));
        } catch (IOException | RuntimeException e) {
            return;
        }
    }
}
