package com.elongatedorange.ophone.core.online;

import com.elongatedorange.ophone.protocol.Limits;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.google.gson.JsonPrimitive;
import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.Optional;

record SealedEnvelope(String text, byte[] photo, String card, String videoId, byte[] videoKey, long at) {
    private static final int KEY_LENGTH = 32;

    static SealedEnvelope words(String text, byte[] photo) {
        return new SealedEnvelope(text, photo, null, null, null, 0);
    }

    static SealedEnvelope card(String card) {
        return new SealedEnvelope(null, null, card, null, null, 0);
    }

    static SealedEnvelope video(String id, byte[] key) {
        return new SealedEnvelope(null, null, null, id, key, 0);
    }

    SealedEnvelope writtenAt(long millis) {
        return new SealedEnvelope(text, photo, card, videoId, videoKey, millis);
    }

    boolean hasText() {
        return text != null && !text.isBlank();
    }

    boolean wellFormed() {
        boolean words = hasText() || photo != null;
        if (text != null && (text.length() > Limits.TEXT_MAX || text.indexOf('\u0000') >= 0)) {
            return false;
        }
        if (card != null) {
            return !words && videoKey == null && card.length() <= Limits.CARD_MAX;
        }
        if (videoKey != null) {
            return !words && videoKey.length == KEY_LENGTH;
        }
        return words && (photo == null || photo.length <= Limits.PHOTO_MAX_BYTES);
    }

    byte[] encode() {
        Base64.Encoder b64 = Base64.getEncoder();
        JsonObject json = new JsonObject();
        json.addProperty("at", at);
        if (text != null) {
            json.addProperty("t", text);
        }
        if (photo != null) {
            json.addProperty("p", b64.encodeToString(photo));
        }
        if (card != null) {
            json.addProperty("c", card);
        }
        if (videoKey != null) {
            JsonObject video = new JsonObject();
            video.addProperty("id", videoId == null ? "" : videoId);
            video.addProperty("key", b64.encodeToString(videoKey));
            json.add("v", video);
        }
        return json.toString().getBytes(StandardCharsets.UTF_8);
    }

    static Optional<SealedEnvelope> decode(byte[] plain) {
        try {
            JsonObject json = JsonParser.parseString(new String(plain, StandardCharsets.UTF_8)).getAsJsonObject();
            Base64.Decoder b64 = Base64.getDecoder();
            String photo = string(json.get("p"));
            String videoId = null;
            byte[] videoKey = null;
            if (json.get("v") instanceof JsonObject video) {
                videoId = string(video.get("id"));
                videoKey = b64.decode(string(video.get("key")));
            } else if (json.has("v")) {
                return Optional.empty();
            }
            SealedEnvelope made = new SealedEnvelope(string(json.get("t")), photo == null ? null : b64.decode(photo),
                    string(json.get("c")), videoId, videoKey, json.getAsJsonPrimitive("at").getAsLong());
            return made.wellFormed() && made.at() > 0 ? Optional.of(made) : Optional.empty();
        } catch (RuntimeException e) {
            return Optional.empty();
        }
    }

    private static String string(JsonElement e) {
        if (e == null) {
            return null;
        }
        if (e instanceof JsonPrimitive p && p.isString()) {
            return p.getAsString();
        }
        throw new IllegalArgumentException("not text");
    }
}
