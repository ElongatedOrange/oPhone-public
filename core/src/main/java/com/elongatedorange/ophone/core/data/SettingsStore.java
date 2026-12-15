package com.elongatedorange.ophone.core.data;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.google.gson.JsonPrimitive;
import java.io.IOException;
import java.nio.charset.MalformedInputException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Optional;

public final class SettingsStore {
    private static final String FILE = "settings.json";

    private final Path dir;
    private LoadOutcome lastLoadOutcome = LoadOutcome.MISSING;

    public SettingsStore(Path dir) {
        this.dir = dir;
    }

    public LoadOutcome lastLoadOutcome() {
        return lastLoadOutcome;
    }

    public Settings load() {
        Path file = dir.resolve(FILE);
        if (!Files.exists(file)) {
            lastLoadOutcome = LoadOutcome.MISSING;
            return Settings.defaults();
        }
        String text;
        try {
            text = Files.readString(file);
        } catch (MalformedInputException e) {
            return resetCorrupt(file);
        } catch (IOException | RuntimeException e) {
            lastLoadOutcome = LoadOutcome.UNREADABLE;
            return Settings.defaults();
        }
        Settings parsed = parse(text);
        if (parsed == null) {
            return resetCorrupt(file);
        }
        lastLoadOutcome = LoadOutcome.OK;
        return parsed;
    }

    public boolean save(Settings s) {
        if (lastLoadOutcome == LoadOutcome.UNREADABLE) {
            return false;
        }
        JsonObject json = new JsonObject();
        json.addProperty("wallpaper", s.wallpaper());
        json.addProperty("caseColor", s.caseColor());
        json.addProperty("ringtone", s.ringtone());
        json.addProperty("doNotDisturb", s.doNotDisturb());
        json.addProperty("hidePhone", s.hidePhone());
        json.addProperty("videoQuality", s.videoQuality().name());
        json.addProperty("lowerOnDamage", s.lowerOnDamage());
        json.addProperty("onlineConsent", s.onlineConsent());
        json.addProperty("microphone", s.microphone());
        json.addProperty("speaker", s.speaker());
        json.addProperty("callVolume", s.callVolume());
        json.addProperty("phoneInMainHand", s.phoneInMainHand());
        json.addProperty("recordVoice", s.recordVoice());
        json.addProperty("voiceNoticeSeen", s.voiceNoticeSeen());

        try {
            FileStoreIO.writeAtomically(dir.resolve(FILE), json.toString().getBytes(StandardCharsets.UTF_8));
            return true;
        } catch (IOException | RuntimeException e) {
            return false;
        }
    }

    private static Settings parse(String text) {
        JsonElement root;
        try {
            root = JsonParser.parseString(text);
        } catch (RuntimeException e) {
            return null;
        }
        if (!root.isJsonObject()) {
            return null;
        }
        JsonObject o = root.getAsJsonObject();
        Settings d = Settings.defaults();

        String wallpaper = string(o, "wallpaper", d.wallpaper());
        Integer caseColor = integer(o, "caseColor", d.caseColor());
        String ringtone = string(o, "ringtone", d.ringtone());
        Boolean doNotDisturb = bool(o, "doNotDisturb", d.doNotDisturb());
        Boolean hidePhone = bool(o, "hidePhone", d.hidePhone());
        VideoQuality videoQuality = quality(o, d.videoQuality());
        Boolean lowerOnDamage = bool(o, "lowerOnDamage", d.lowerOnDamage());
        Boolean onlineConsent = bool(o, "onlineConsent", d.onlineConsent());
        Optional<String> microphone = nullableString(o, "microphone");
        Optional<String> speaker = nullableString(o, "speaker");
        Float callVolume = number(o, "callVolume", d.callVolume());
        Boolean phoneInMainHand = bool(o, "phoneInMainHand", d.phoneInMainHand());
        Boolean recordVoice = bool(o, "recordVoice", d.recordVoice());
        Boolean voiceNoticeSeen = bool(o, "voiceNoticeSeen", d.voiceNoticeSeen());

        if (wallpaper == null || caseColor == null || ringtone == null || doNotDisturb == null
                || hidePhone == null || videoQuality == null || lowerOnDamage == null || onlineConsent == null
                || microphone == null || speaker == null || callVolume == null || phoneInMainHand == null
                || recordVoice == null || voiceNoticeSeen == null) {
            return null;
        }
        return new Settings(wallpaper, caseColor, ringtone, doNotDisturb, hidePhone, videoQuality, lowerOnDamage,
                onlineConsent, microphone.orElse(null), speaker.orElse(null), callVolume, phoneInMainHand, recordVoice,
                voiceNoticeSeen);
    }

    private static String string(JsonObject o, String key, String fallback) {
        JsonElement e = o.get(key);
        if (e == null) {
            return fallback;
        }
        return isPrimitive(e) && e.getAsJsonPrimitive().isString() ? e.getAsString() : null;
    }

    private static Optional<String> nullableString(JsonObject o, String key) {
        JsonElement e = o.get(key);
        if (e == null || e.isJsonNull()) {
            return Optional.empty();
        }
        return isPrimitive(e) && e.getAsJsonPrimitive().isString() ? Optional.of(e.getAsString()) : null;
    }

    private static Float number(JsonObject o, String key, float fallback) {
        JsonElement e = o.get(key);
        if (e == null) {
            return fallback;
        }
        return isPrimitive(e) && e.getAsJsonPrimitive().isNumber() ? e.getAsFloat() : null;
    }

    private static Integer integer(JsonObject o, String key, int fallback) {
        JsonElement e = o.get(key);
        if (e == null) {
            return fallback;
        }
        if (!isPrimitive(e) || !e.getAsJsonPrimitive().isNumber()) {
            return null;
        }
        try {
            return Math.toIntExact(e.getAsLong());
        } catch (RuntimeException ex) {
            return null;
        }
    }

    private static Boolean bool(JsonObject o, String key, boolean fallback) {
        JsonElement e = o.get(key);
        if (e == null) {
            return fallback;
        }
        return isPrimitive(e) && e.getAsJsonPrimitive().isBoolean() ? e.getAsBoolean() : null;
    }

    private static VideoQuality quality(JsonObject o, VideoQuality fallback) {
        JsonElement e = o.get("videoQuality");
        if (e == null) {
            return fallback;
        }
        if (!isPrimitive(e) || !e.getAsJsonPrimitive().isString()) {
            return null;
        }
        for (VideoQuality q : VideoQuality.values()) {
            if (q.name().equals(e.getAsString())) {
                return q;
            }
        }
        return fallback;
    }

    private static boolean isPrimitive(JsonElement e) {
        return e instanceof JsonPrimitive;
    }

    private Settings resetCorrupt(Path file) {
        lastLoadOutcome = FileStoreIO.quarantine(file) ? LoadOutcome.RESET_CORRUPT : LoadOutcome.UNREADABLE;
        return Settings.defaults();
    }
}
