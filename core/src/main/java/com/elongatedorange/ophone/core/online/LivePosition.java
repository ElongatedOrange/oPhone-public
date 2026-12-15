package com.elongatedorange.ophone.core.online;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.google.gson.JsonPrimitive;
import java.util.Optional;

record LivePosition(int x, int y, int z, String dimension, String serverHash, String label, long stamp,
                    String share) {
    @Override
    public String toString() {
        return "LivePosition[hidden]";
    }

    String encode() {
        JsonObject json = new JsonObject();
        json.addProperty("x", x);
        json.addProperty("y", y);
        json.addProperty("z", z);
        json.addProperty("d", dimension);
        if (serverHash != null) {
            json.addProperty("s", serverHash);
        }
        json.addProperty("l", label);
        json.addProperty("n", stamp);
        json.addProperty("i", share);
        return json.toString();
    }

    static Optional<LivePosition> decode(String text) {
        try {
            JsonObject json = JsonParser.parseString(text).getAsJsonObject();
            return Optional.of(new LivePosition(whole(json.get("x")), whole(json.get("y")), whole(json.get("z")),
                    string(json.get("d")), json.has("s") ? string(json.get("s")) : null, string(json.get("l")),
                    number(json.get("n")).longValue(), string(json.get("i"))));
        } catch (RuntimeException e) {
            return Optional.empty();
        }
    }

    private static Number number(JsonElement e) {
        if (e instanceof JsonPrimitive p && p.isNumber()) {
            return p.getAsNumber();
        }
        throw new IllegalArgumentException("not a number");
    }

    private static int whole(JsonElement e) {
        double value = number(e).doubleValue();
        if (value != Math.rint(value) || Math.abs(value) > Integer.MAX_VALUE) {
            throw new IllegalArgumentException("not whole");
        }
        return (int) value;
    }

    private static String string(JsonElement e) {
        if (e instanceof JsonPrimitive p && p.isString()) {
            return p.getAsString();
        }
        throw new IllegalArgumentException("not text");
    }
}
