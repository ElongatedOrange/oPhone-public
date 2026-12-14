package com.elongatedorange.ophone.core.data;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonPrimitive;
import com.elongatedorange.ophone.core.games.dash.PowerUp;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;

final class DashUnknowns {
    private static final Set<String> KNOWN = Set.of("version", "diamonds", "chasers", "mounts", "chaser", "mount",
            "levels", "saddles", "totems");

    final Set<String> chasers = new LinkedHashSet<>();
    final Set<String> mounts = new LinkedHashSet<>();
    final Map<String, JsonElement> levels = new LinkedHashMap<>();
    String chaser, mount;
    private final Map<String, JsonElement> others = new LinkedHashMap<>();

    void keepOthers(JsonObject file) {
        file.entrySet().forEach(e -> {
            if (!KNOWN.contains(e.getKey())) others.put(e.getKey(), e.getValue());
        });
    }

    void writeInto(JsonObject json) {
        chasers.forEach(json.getAsJsonArray("chasers")::add);
        mounts.forEach(json.getAsJsonArray("mounts")::add);
        if (chaser != null) json.addProperty("chaser", chaser);
        if (mount != null) json.addProperty("mount", mount);
        levels.forEach(json.getAsJsonObject("levels")::add);
        others.forEach(json::add);
    }

    static boolean isString(JsonElement e) {
        return e instanceof JsonPrimitive p && p.isString();
    }

    static <E extends Enum<E>> E named(JsonElement e, Class<E> type) {
        if (!isString(e)) {
            return null;
        }
        try {
            return Enum.valueOf(type, e.getAsString());
        } catch (IllegalArgumentException ex) {
            return null;
        }
    }

    static <E extends Enum<E>> Set<E> names(JsonElement e, Class<E> type, Set<String> unknown) {
        Set<E> out = EnumSet.noneOf(type);
        if (e == null) {
            return out;
        }
        if (!e.isJsonArray()) {
            return null;
        }
        for (JsonElement item : e.getAsJsonArray()) {
            if (!isString(item)) {
                return null;
            }
            E v = named(item, type);
            if (v != null) {
                out.add(v);
            } else {
                unknown.add(item.getAsString());
            }
        }
        return out;
    }

    Map<PowerUp, Integer> readLevels(JsonElement e) {
        Map<PowerUp, Integer> out = new EnumMap<>(PowerUp.class);
        if (e == null) {
            return out;
        }
        if (!e.isJsonObject()) {
            return null;
        }
        for (Map.Entry<String, JsonElement> entry : e.getAsJsonObject().entrySet()) {
            PowerUp p = named(new JsonPrimitive(entry.getKey()), PowerUp.class);
            if (p == null) {
                levels.put(entry.getKey(), entry.getValue());
                continue;
            }
            Integer v = DashStore.integer(entry.getValue(), 1);
            if (v == null) {
                return null;
            }
            out.put(p, Math.max(1, Math.min(DashStore.MAX_LEVEL, v)));
        }
        return out;
    }
}
