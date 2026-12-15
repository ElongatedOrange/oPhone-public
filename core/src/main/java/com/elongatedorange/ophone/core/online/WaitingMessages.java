package com.elongatedorange.ophone.core.online;

import com.elongatedorange.ophone.core.data.FileStoreIO;
import com.elongatedorange.ophone.protocol.Codec;
import com.elongatedorange.ophone.protocol.ProtocolException;
import com.elongatedorange.ophone.protocol.S2C;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonParser;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

final class WaitingMessages {
    static final String FILE = "waiting-messages.json";
    static final int MOST = 50;
    static final String LINE_ID = "waiting-";

    private final List<S2C.Message> waiting = new ArrayList<>();
    private Path file;

    static String line(String name) {
        return "Message waiting: check " + name + "'s new security code";
    }

    void bind(Path accountDir) {
        file = accountDir == null ? null : accountDir.resolve(FILE);
        waiting.clear();
        if (file == null || !Files.exists(file)) {
            return;
        }
        try {
            for (JsonElement each : JsonParser.parseString(Files.readString(file)).getAsJsonArray()) {
                if (Codec.decodeS2C(each.getAsString()) instanceof S2C.Message message) {
                    waiting.add(message);
                }
            }
        } catch (IOException | ProtocolException | RuntimeException e) {
            waiting.clear();
        }
    }

    boolean has(String serverMsgId) {
        return waiting.stream().anyMatch(m -> m.serverMsgId().equals(serverMsgId));
    }

    boolean keep(S2C.Message message) {
        if (file == null || waiting.size() >= MOST) {
            return false;
        }
        waiting.add(message);
        if (save()) {
            return true;
        }
        waiting.removeLast();
        return false;
    }

    Set<UUID> senders() {
        Set<UUID> out = new LinkedHashSet<>();
        waiting.forEach(m -> out.add(m.from()));
        return out;
    }

    List<S2C.Message> take(UUID from) {
        List<S2C.Message> out = new ArrayList<>();
        for (S2C.Message each : waiting) {
            if (each.from().equals(from)) {
                out.add(each);
            }
        }
        if (!out.isEmpty()) {
            waiting.removeAll(out);
            save();
        }
        return out;
    }

    private boolean save() {
        JsonArray list = new JsonArray();
        waiting.forEach(m -> list.add(Codec.encode(m)));
        try {
            FileStoreIO.writeAtomically(file, list.toString().getBytes(StandardCharsets.UTF_8));
            return true;
        } catch (IOException | RuntimeException e) {
            return false;
        }
    }
}
