package com.elongatedorange.ophone.core.data;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.google.gson.JsonPrimitive;
import com.elongatedorange.ophone.protocol.Game;
import com.elongatedorange.ophone.protocol.Limits;
import com.elongatedorange.ophone.protocol.ScoreRules;
import java.io.IOException;
import java.nio.charset.MalformedInputException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;

public final class ScoreStore {
    private static final String FILE = "scores.json";
    static final int MAX_ENTRIES = 256;
    private static final int NAME_MAX = 64;
    public static final int DASH_SCORING = 2;

    public record Unsent(Game game, int score, int seconds, String playerName) {}

    private static final class Entry {
        final Game game;
        final int score;
        final int seconds;
        final String player;
        boolean sent;

        Entry(Game game, int score, int seconds, String player, boolean sent) {
            this.game = game;
            this.score = score;
            this.seconds = seconds;
            this.player = player;
            this.sent = sent;
        }
    }

    private record Loaded(Map<String, Integer> best, List<Entry> entries, Integer dashScoring) {}

    private final Path dir;
    private final Map<String, Integer> best = new HashMap<>();
    private final Map<String, Entry> entries = new LinkedHashMap<>();
    private LoadOutcome lastLoadOutcome = LoadOutcome.MISSING;
    private int dashScoring = DASH_SCORING;

    public ScoreStore(Path dir) {
        this.dir = dir;
        load();
    }

    public LoadOutcome lastLoadOutcome() {
        return lastLoadOutcome;
    }

    public int best(String gameId) {
        return best.getOrDefault(gameId, 0);
    }

    public void submit(String gameId, int score) {
        if (score <= best(gameId)) {
            return;
        }
        best.put(gameId, score);
        save();
    }

    public void record(Game game, int score, int seconds, String playerName) {
        if (game == null || score <= 0) {
            return;
        }
        boolean changed = false;
        if (score > best(game.id())) {
            best.put(game.id(), score);
            changed = true;
        }
        String name = playerName == null ? "" : playerName.strip();
        if (!name.isEmpty() && name.length() <= NAME_MAX && ScoreRules.plausible(game, score, seconds)) {
            String key = key(game, name);
            Entry last = entries.get(key);
            if (last == null || score > last.score) {
                entries.remove(key);
                entries.put(key, new Entry(game, score, Math.max(0, seconds), name, false));
                trim();
                changed = true;
            }
        }
        if (changed) {
            save();
        }
    }

    public List<Unsent> unsent(String playerName) {
        List<Unsent> out = new ArrayList<>();
        if (playerName == null) {
            return out;
        }
        String name = playerName.strip();
        for (Entry e : entries.values()) {
            if (!e.sent && e.player.equalsIgnoreCase(name)) {
                out.add(new Unsent(e.game, e.score, e.seconds, e.player));
            }
        }
        return List.copyOf(out);
    }

    public void sent(Unsent u) {
        if (u == null || u.game() == null || u.playerName() == null) {
            return;
        }
        Entry e = entries.get(key(u.game(), u.playerName().strip()));
        if (e == null || e.sent || e.score != u.score() || e.seconds != u.seconds()) {
            return;
        }
        e.sent = true;
        save();
    }

    public void refused(Unsent u) {
        if (u == null || u.game() == null || u.playerName() == null) {
            return;
        }
        String k = key(u.game(), u.playerName().strip());
        Entry e = entries.get(k);
        if (e == null || e.sent || e.score != u.score() || e.seconds != u.seconds()) {
            return;
        }
        entries.remove(k);
        save();
    }

    private static String key(Game game, String name) {
        return game.id() + '\n' + name.toLowerCase(Locale.ROOT);
    }

    private void trim() {
        for (Iterator<Entry> it = entries.values().iterator(); entries.size() > MAX_ENTRIES && it.hasNext(); ) {
            if (it.next().sent) {
                it.remove();
            }
        }
        for (Iterator<Entry> it = entries.values().iterator(); entries.size() > MAX_ENTRIES && it.hasNext(); ) {
            it.next();
            it.remove();
        }
    }

    private void load() {
        Path file = dir.resolve(FILE);
        if (!Files.exists(file)) {
            return;
        }
        String text;
        try {
            text = Files.readString(file);
        } catch (MalformedInputException e) {
            resetCorrupt(file);
            return;
        } catch (IOException | RuntimeException e) {
            lastLoadOutcome = LoadOutcome.UNREADABLE;
            return;
        }
        Loaded loaded = parse(text);
        if (loaded == null) {
            resetCorrupt(file);
            return;
        }
        best.putAll(loaded.best());
        for (Entry e : loaded.entries()) {
            Entry other = entries.get(key(e.game, e.player));
            if (other == null || e.score > other.score) {
                entries.put(key(e.game, e.player), e);
            }
        }
        trim();
        lastLoadOutcome = LoadOutcome.OK;
        if (loaded.dashScoring() == null || loaded.dashScoring() < DASH_SCORING) {
            best.remove(Game.DASH.id());
            entries.values().removeIf(e -> e.game == Game.DASH);
            save();
        } else {
            dashScoring = loaded.dashScoring();
        }
    }

    private static Loaded parse(String text) {
        JsonElement root;
        try {
            root = JsonParser.parseString(text);
        } catch (RuntimeException e) {
            return null;
        }
        if (!root.isJsonObject()) {
            return null;
        }
        JsonObject object = root.getAsJsonObject();
        if (!(object.get("best") instanceof JsonObject bestObject)) {
            Map<String, Integer> flat = scores(object);
            return flat == null ? null : new Loaded(flat, List.of(), null);
        }
        Map<String, Integer> scores = scores(bestObject);
        if (scores == null) {
            return null;
        }
        List<Entry> runs = new ArrayList<>();
        JsonElement unsent = object.get("unsent");
        if (unsent != null) {
            if (!unsent.isJsonArray()) {
                return null;
            }
            for (JsonElement item : unsent.getAsJsonArray()) {
                if (!item.isJsonObject() || !readEntry(item.getAsJsonObject(), runs)) {
                    return null;
                }
            }
        }
        return new Loaded(scores, runs, wholeNumber(object.get("dashScoring")));
    }

    private static boolean readEntry(JsonObject o, List<Entry> into) {
        Integer score = integer(o.get("score"));
        Integer seconds = integer(o.get("seconds"));
        String game = string(o.get("game"));
        String player = string(o.get("player"));
        JsonElement sent = o.get("sent");
        if (score == null || seconds == null || game == null || player == null
                || (sent != null && !(sent instanceof JsonPrimitive p && p.isBoolean()))) {
            return false;
        }
        Optional<Game> known = Game.byId(game);
        String name = player.strip();
        if (known.isPresent() && score > 0 && !name.isEmpty() && name.length() <= NAME_MAX) {
            into.add(new Entry(known.get(), score, Math.max(0, seconds), name, sent != null && sent.getAsBoolean()));
        }
        return true;
    }

    private static String string(JsonElement e) {
        return e instanceof JsonPrimitive p && p.isString() ? p.getAsString() : null;
    }

    private static Map<String, Integer> scores(JsonObject object) {
        Map<String, Integer> out = new HashMap<>();
        for (Map.Entry<String, JsonElement> e : object.entrySet()) {
            Integer v = integer(e.getValue());
            if (v == null) {
                return null;
            }
            out.put(e.getKey(), v);
        }
        return out;
    }

    private static Integer wholeNumber(JsonElement e) {
        if (!(e instanceof JsonPrimitive p) || !p.isNumber()) {
            return null;
        }
        try {
            return p.getAsBigDecimal().intValueExact();
        } catch (RuntimeException ex) {
            return null;
        }
    }

    private static Integer integer(JsonElement e) {
        if (!(e instanceof JsonPrimitive p) || !p.isNumber()) {
            return null;
        }
        try {
            return Math.toIntExact(p.getAsLong());
        } catch (RuntimeException ex) {
            return null;
        }
    }

    private void resetCorrupt(Path file) {
        lastLoadOutcome = FileStoreIO.quarantine(file) ? LoadOutcome.RESET_CORRUPT : LoadOutcome.UNREADABLE;
    }

    private void save() {
        if (lastLoadOutcome == LoadOutcome.UNREADABLE) {
            return;
        }
        JsonObject bestJson = new JsonObject();
        best.forEach(bestJson::addProperty);
        JsonArray unsent = new JsonArray();
        for (Entry e : entries.values()) {
            JsonObject o = new JsonObject();
            o.addProperty("game", e.game.id());
            o.addProperty("score", e.score);
            o.addProperty("seconds", e.seconds);
            o.addProperty("player", e.player);
            if (e.sent) {
                o.addProperty("sent", true);
            }
            unsent.add(o);
        }
        JsonObject json = new JsonObject();
        json.add("best", bestJson);
        json.add("unsent", unsent);
        json.addProperty("dashScoring", dashScoring);
        try {
            FileStoreIO.writeAtomically(dir.resolve(FILE), json.toString().getBytes(StandardCharsets.UTF_8));
        } catch (IOException | RuntimeException ignored) {
        }
    }
}
