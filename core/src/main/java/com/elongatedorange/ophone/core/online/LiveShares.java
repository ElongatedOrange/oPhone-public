package com.elongatedorange.ophone.core.online;

import com.elongatedorange.ophone.core.data.FileStoreIO;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

final class LiveShares {
    record Share(String id, long startedAt, long endsAt, long lastStamp) {}

    static final String FILE = "live-shares.json";

    private final Map<UUID, Share> shares = new HashMap<>();
    private Path file;

    void bind(Path accountDir) {
        file = accountDir == null ? null : accountDir.resolve(FILE);
        shares.clear();
        if (file == null || !Files.exists(file)) {
            return;
        }
        try {
            JsonObject root = JsonParser.parseString(Files.readString(file)).getAsJsonObject();
            for (String peer : root.keySet()) {
                JsonObject each = root.getAsJsonObject(peer);
                shares.put(UUID.fromString(peer), new Share(each.get("id").getAsString(),
                        each.get("from").getAsLong(), each.get("until").getAsLong(), each.get("last").getAsLong()));
            }
        } catch (IOException | RuntimeException e) {
            shares.clear();
        }
    }

    Optional<Share> of(UUID peer) {
        return Optional.ofNullable(shares.get(peer));
    }

    void start(UUID peer, String id, long startedAt, long endsAt) {
        shares.put(peer, new Share(id, startedAt, endsAt, Long.MIN_VALUE));
        save();
    }

    void used(UUID peer, long stamp) {
        Share share = shares.get(peer);
        if (share != null) {
            shares.put(peer, new Share(share.id(), share.startedAt(), share.endsAt(), stamp));
            save();
        }
    }

    void end(UUID peer) {
        if (shares.remove(peer) != null) {
            save();
        }
    }

    void endBy(long now) {
        if (shares.values().removeIf(share -> share.endsAt() <= now)) {
            save();
        }
    }

    private void save() {
        if (file == null) {
            return;
        }
        JsonObject root = new JsonObject();
        shares.forEach((peer, share) -> {
            JsonObject each = new JsonObject();
            each.addProperty("id", share.id());
            each.addProperty("from", share.startedAt());
            each.addProperty("until", share.endsAt());
            each.addProperty("last", share.lastStamp());
            root.add(peer.toString(), each);
        });
        try {
            FileStoreIO.writeAtomically(file, root.toString().getBytes(StandardCharsets.UTF_8));
        } catch (IOException | RuntimeException e) {
            return;
        }
    }
}
