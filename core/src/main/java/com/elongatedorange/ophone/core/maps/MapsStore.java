package com.elongatedorange.ophone.core.maps;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.google.gson.JsonPrimitive;
import com.elongatedorange.ophone.core.data.FileStoreIO;
import com.elongatedorange.ophone.core.data.LoadOutcome;
import java.io.IOException;
import java.nio.charset.MalformedInputException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.BiConsumer;
import java.util.regex.Pattern;

public final class MapsStore {
    public static final int WAYPOINTS_MAX = 100;
    public static final int DEATHS_MAX = 20;
    public static final int NAME_MAX = 32;
    public static final int FILE_MAX_BYTES = 256 * 1024;
    public static final List<Integer> COLOURS = List.of(0xFFE5484D, 0xFFF76B15, 0xFFFFC53D, 0xFF46A758, 0xFF12A594,
            0xFF3E63DD, 0xFF8E4EC6, 0xFFD6409F);

    private static final int DIMENSION_MAX = 256;
    private static final Pattern ID = Pattern.compile("[A-Za-z0-9_-]{1,40}");

    private static final class World {
        final List<Waypoint> waypoints = new ArrayList<>();
        final List<Death> deaths = new ArrayList<>();
        String target;
        LoadOutcome outcome = LoadOutcome.MISSING;
    }

    private final Path dir;
    private final Map<String, World> worlds = new HashMap<>();
    private BiConsumer<String, LoadOutcome> loadProblem = (worldKey, outcome) -> { };

    public MapsStore(Path mapsDir) {
        this.dir = mapsDir;
    }

    public void setLoadProblemListener(BiConsumer<String, LoadOutcome> listener) {
        this.loadProblem = listener == null ? (worldKey, outcome) -> { } : listener;
    }

    public List<Waypoint> waypoints(String worldKey) {
        World w = world(worldKey);
        return w == null ? List.of() : List.copyOf(w.waypoints);
    }

    public Optional<Waypoint> add(String worldKey, String name, String dimension, int x, int y, int z) {
        World w = world(worldKey);
        String clean = cleanName(name);
        if (w == null || clean == null || !isDimension(dimension) || w.waypoints.size() >= WAYPOINTS_MAX) {
            return Optional.empty();
        }
        Waypoint added = new Waypoint(newId(w), clean, dimension, x, y, z, nextColour(w));
        w.waypoints.add(added);
        save(worldKey, w);
        return Optional.of(added);
    }

    public void rename(String worldKey, String id, String name) {
        World w = world(worldKey);
        String clean = cleanName(name);
        if (w == null || clean == null) {
            return;
        }
        for (int i = 0; i < w.waypoints.size(); i++) {
            Waypoint p = w.waypoints.get(i);
            if (p.id().equals(id)) {
                if (!p.name().equals(clean)) {
                    w.waypoints.set(i, new Waypoint(p.id(), clean, p.dimension(), p.x(), p.y(), p.z(), p.colour()));
                    save(worldKey, w);
                }
                return;
            }
        }
    }

    public void remove(String worldKey, String id) {
        World w = world(worldKey);
        if (w == null || !w.waypoints.removeIf(p -> p.id().equals(id))) {
            return;
        }
        if (id.equals(w.target)) {
            w.target = null;
        }
        save(worldKey, w);
    }

    public List<Death> deaths(String worldKey) {
        World w = world(worldKey);
        return w == null ? List.of() : List.copyOf(w.deaths);
    }

    public void recordDeath(String worldKey, Death d) {
        World w = world(worldKey);
        if (w == null || d == null || !isDimension(d.dimension())) {
            return;
        }
        w.deaths.add(0, d);
        while (w.deaths.size() > DEATHS_MAX) {
            w.deaths.remove(w.deaths.size() - 1);
        }
        save(worldKey, w);
    }

    public Optional<Waypoint> target(String worldKey) {
        World w = world(worldKey);
        if (w == null || w.target == null) {
            return Optional.empty();
        }
        for (Waypoint p : w.waypoints) {
            if (p.id().equals(w.target)) {
                return Optional.of(p);
            }
        }
        return Optional.empty();
    }

    public void setTarget(String worldKey, String waypointIdOrNull) {
        World w = world(worldKey);
        if (w == null) {
            return;
        }
        String id = waypointIdOrNull;
        if (id != null && w.waypoints.stream().noneMatch(p -> p.id().equals(id))) {
            return;
        }
        if (id == null ? w.target == null : id.equals(w.target)) {
            return;
        }
        w.target = id;
        save(worldKey, w);
    }

    private static String cleanName(String name) {
        if (name == null) {
            return null;
        }
        String clean = name.strip();
        if (clean.isEmpty() || clean.length() > NAME_MAX) {
            return null;
        }
        for (int i = 0; i < clean.length(); i++) {
            char c = clean.charAt(i);
            switch (Character.getType(c)) {
                case Character.CONTROL, Character.FORMAT, Character.LINE_SEPARATOR, Character.PARAGRAPH_SEPARATOR -> {
                    return null;
                }
                case Character.SURROGATE -> {
                    boolean paired = Character.isHighSurrogate(c)
                            ? i + 1 < clean.length() && Character.isLowSurrogate(clean.charAt(i + 1))
                            : i > 0 && Character.isHighSurrogate(clean.charAt(i - 1));
                    if (!paired) {
                        return null;
                    }
                }
                default -> { }
            }
        }
        return clean;
    }

    private static boolean isDimension(String dimension) {
        if (dimension == null || dimension.isEmpty() || dimension.length() > DIMENSION_MAX) {
            return false;
        }
        for (int i = 0; i < dimension.length(); i++) {
            if (Character.isISOControl(dimension.charAt(i))) {
                return false;
            }
        }
        return true;
    }

    private static String newId(World w) {
        while (true) {
            String id = UUID.randomUUID().toString().replace("-", "").substring(0, 16);
            if (w.waypoints.stream().noneMatch(p -> p.id().equals(id))) {
                return id;
            }
        }
    }

    private static int nextColour(World w) {
        int best = COLOURS.get(0);
        long fewest = Long.MAX_VALUE;
        for (int colour : COLOURS) {
            long used = w.waypoints.stream().filter(p -> p.colour() == colour).count();
            if (used < fewest) {
                fewest = used;
                best = colour;
            }
        }
        return best;
    }

    private World world(String worldKey) {
        if (!WorldKeys.isKey(worldKey)) {
            return null;
        }
        World w = worlds.get(worldKey);
        if (w == null) {
            try {
                w = load(dir.resolve(worldKey + ".json"));
            } catch (RuntimeException e) {
                w = new World();
                w.outcome = LoadOutcome.UNREADABLE;
            }
            worlds.put(worldKey, w);
            if (w.outcome == LoadOutcome.RESET_CORRUPT || w.outcome == LoadOutcome.UNREADABLE) {
                try {
                    loadProblem.accept(worldKey, w.outcome);
                } catch (RuntimeException ignored) {
                }
            }
        }
        return w;
    }

    private static World load(Path file) {
        World w = new World();
        if (!Files.exists(file)) {
            return w;
        }
        String text;
        try {
            if (Files.size(file) > FILE_MAX_BYTES) {
                return resetCorrupt(file);
            }
            text = Files.readString(file);
        } catch (MalformedInputException e) {
            return resetCorrupt(file);
        } catch (IOException | RuntimeException e) {
            w.outcome = LoadOutcome.UNREADABLE;
            return w;
        }
        if (!parse(text, w)) {
            return resetCorrupt(file);
        }
        w.outcome = LoadOutcome.OK;
        return w;
    }

    private static World resetCorrupt(Path file) {
        World w = new World();
        w.outcome = FileStoreIO.quarantine(file) ? LoadOutcome.RESET_CORRUPT : LoadOutcome.UNREADABLE;
        return w;
    }

    private static boolean parse(String text, World into) {
        JsonElement root;
        try {
            root = JsonParser.parseString(text);
        } catch (RuntimeException e) {
            return false;
        }
        if (!root.isJsonObject()) {
            return false;
        }
        JsonObject object = root.getAsJsonObject();
        Set<String> ids = new HashSet<>();
        JsonElement waypoints = object.get("waypoints");
        if (waypoints != null) {
            if (!waypoints.isJsonArray()) {
                return false;
            }
            for (JsonElement item : waypoints.getAsJsonArray()) {
                if (!item.isJsonObject() || !readWaypoint(item.getAsJsonObject(), into, ids)) {
                    return false;
                }
            }
        }
        JsonElement deaths = object.get("deaths");
        if (deaths != null) {
            if (!deaths.isJsonArray()) {
                return false;
            }
            for (JsonElement item : deaths.getAsJsonArray()) {
                if (!item.isJsonObject() || !readDeath(item.getAsJsonObject(), into)) {
                    return false;
                }
            }
        }
        JsonElement target = object.get("target");
        if (target != null && !target.isJsonNull()) {
            String id = string(target);
            if (id == null) {
                return false;
            }
            into.target = ids.contains(id) ? id : null;
        }
        return true;
    }

    private static boolean readWaypoint(JsonObject o, World into, Set<String> ids) {
        String id = string(o.get("id"));
        String name = string(o.get("name"));
        String dimension = string(o.get("dimension"));
        Long x = whole(o.get("x"));
        Long y = whole(o.get("y"));
        Long z = whole(o.get("z"));
        Long colour = whole(o.get("colour"));
        if (id == null || name == null || dimension == null || !isInt(x) || !isInt(y) || !isInt(z) || !isInt(colour)) {
            return false;
        }
        String clean = cleanName(name);
        if (clean != null && ID.matcher(id).matches() && isDimension(dimension)
                && into.waypoints.size() < WAYPOINTS_MAX && ids.add(id)) {
            into.waypoints.add(new Waypoint(id, clean, dimension, x.intValue(), y.intValue(), z.intValue(),
                    colour.intValue()));
        }
        return true;
    }

    private static boolean readDeath(JsonObject o, World into) {
        String dimension = string(o.get("dimension"));
        Long x = whole(o.get("x"));
        Long y = whole(o.get("y"));
        Long z = whole(o.get("z"));
        Long at = whole(o.get("at"));
        if (dimension == null || !isInt(x) || !isInt(y) || !isInt(z) || at == null) {
            return false;
        }
        if (isDimension(dimension) && into.deaths.size() < DEATHS_MAX) {
            into.deaths.add(new Death(dimension, x.intValue(), y.intValue(), z.intValue(), at));
        }
        return true;
    }

    private static String string(JsonElement e) {
        return e instanceof JsonPrimitive p && p.isString() ? p.getAsString() : null;
    }

    private static Long whole(JsonElement e) {
        if (!(e instanceof JsonPrimitive p) || !p.isNumber()) {
            return null;
        }
        try {
            return p.getAsBigDecimal().longValueExact();
        } catch (RuntimeException ex) {
            return null;
        }
    }

    private static boolean isInt(Long value) {
        return value != null && value >= Integer.MIN_VALUE && value <= Integer.MAX_VALUE;
    }

    private void save(String worldKey, World w) {
        if (w.outcome == LoadOutcome.UNREADABLE) {
            return;
        }
        JsonArray waypoints = new JsonArray();
        for (Waypoint p : w.waypoints) {
            JsonObject o = new JsonObject();
            o.addProperty("id", p.id());
            o.addProperty("name", p.name());
            o.addProperty("dimension", p.dimension());
            o.addProperty("x", p.x());
            o.addProperty("y", p.y());
            o.addProperty("z", p.z());
            o.addProperty("colour", p.colour());
            waypoints.add(o);
        }
        JsonArray deaths = new JsonArray();
        for (Death d : w.deaths) {
            JsonObject o = new JsonObject();
            o.addProperty("dimension", d.dimension());
            o.addProperty("x", d.x());
            o.addProperty("y", d.y());
            o.addProperty("z", d.z());
            o.addProperty("at", d.at());
            deaths.add(o);
        }
        JsonObject json = new JsonObject();
        json.add("waypoints", waypoints);
        json.add("deaths", deaths);
        if (w.target != null) {
            json.addProperty("target", w.target);
        }
        try {
            FileStoreIO.writeAtomically(dir.resolve(worldKey + ".json"), json.toString().getBytes(StandardCharsets.UTF_8));
        } catch (IOException | RuntimeException ignored) {
        }
    }
}
