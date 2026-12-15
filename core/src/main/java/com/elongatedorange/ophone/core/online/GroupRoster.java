package com.elongatedorange.ophone.core.online;

import com.elongatedorange.ophone.core.data.FileStoreIO;
import com.elongatedorange.ophone.protocol.S2C;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

final class GroupRoster {
    static final String FILE = "group-members.json";
    static final String ADDED = " was added to this group";
    static final String LEFT = " left this group";

    private final Map<UUID, Map<UUID, String>> shown = new HashMap<>();
    private Path file;

    static String firstSeen(List<String> names) {
        return "This group has " + names.size() + " members: " + String.join(", ", names);
    }

    void bind(Path accountDir) {
        file = accountDir == null ? null : accountDir.resolve(FILE);
        shown.clear();
        if (file == null || !Files.exists(file)) {
            return;
        }
        try {
            JsonObject root = JsonParser.parseString(Files.readString(file)).getAsJsonObject();
            for (Map.Entry<String, JsonElement> group : root.entrySet()) {
                Map<UUID, String> members = new LinkedHashMap<>();
                for (Map.Entry<String, JsonElement> member : group.getValue().getAsJsonObject().entrySet()) {
                    members.put(UUID.fromString(member.getKey()), member.getValue().getAsString());
                }
                shown.put(UUID.fromString(group.getKey()), members);
            }
        } catch (IOException | RuntimeException e) {
            shown.clear();
        }
    }

    boolean known(UUID group) {
        return shown.containsKey(group);
    }

    boolean acknowledged(UUID group, UUID member) {
        Map<UUID, String> members = shown.get(group);
        return members != null && members.containsKey(member);
    }

    void reconcile(List<S2C.Group> groups, UUID me, MessageStore store, long now) {
        if (store == null) {
            return;
        }
        Set<UUID> present = new HashSet<>();
        boolean changed = false;
        for (S2C.Group group : groups) {
            present.add(group.id());
            changed |= reconcile(group, me, store, now);
        }
        changed |= shown.keySet().retainAll(present);
        if (changed) {
            save();
        }
    }

    private boolean reconcile(S2C.Group group, UUID me, MessageStore store, long now) {
        Map<UUID, String> told = new LinkedHashMap<>();
        for (S2C.GroupMember member : group.members()) {
            if (member != null && member.uuid() != null) {
                told.put(member.uuid(), named(member.name()));
            }
        }
        Map<UUID, String> known = shown.get(group.id());
        if (known == null) {
            if (!write(store, group.id(), now, firstSeen(new ArrayList<>(told.values())))) {
                return false;
            }
            shown.put(group.id(), told);
            return true;
        }
        boolean changed = false;
        for (Map.Entry<UUID, String> member : told.entrySet()) {
            if (known.containsKey(member.getKey())) {
                continue;
            }
            if (member.getKey().equals(me) || write(store, group.id(), now, member.getValue() + ADDED)) {
                known.put(member.getKey(), member.getValue());
                changed = true;
            }
        }
        for (Map.Entry<UUID, String> member : List.copyOf(known.entrySet())) {
            if (told.containsKey(member.getKey())) {
                continue;
            }
            if (member.getKey().equals(me) || write(store, group.id(), now, member.getValue() + LEFT)) {
                known.remove(member.getKey());
                changed = true;
            }
        }
        return changed;
    }

    private static String named(String name) {
        return name == null || name.isBlank() || !MessageStore.showable(name) ? Messenger.UNKNOWN : name;
    }

    private static boolean write(MessageStore store, UUID group, long now, String line) {
        return store.add(group, ChatMessage.system("members-" + UUID.randomUUID(), now, line), null)
                == MessageStore.Appended.SAVED;
    }

    private void save() {
        if (file == null) {
            return;
        }
        JsonObject root = new JsonObject();
        shown.forEach((group, members) -> {
            JsonObject each = new JsonObject();
            members.forEach((member, name) -> each.addProperty(member.toString(), name));
            root.add(group.toString(), each);
        });
        try {
            FileStoreIO.writeAtomically(file, root.toString().getBytes(StandardCharsets.UTF_8));
        } catch (IOException | RuntimeException e) {
            return;
        }
    }
}
