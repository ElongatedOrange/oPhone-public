package com.elongatedorange.ophone.core.data;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.google.gson.JsonPrimitive;
import com.elongatedorange.ophone.core.games.dash.Chaser;
import com.elongatedorange.ophone.core.games.dash.DashLoadout;
import com.elongatedorange.ophone.core.games.dash.Mount;
import com.elongatedorange.ophone.core.games.dash.PowerUp;
import java.io.IOException;
import java.math.BigDecimal;
import java.nio.charset.MalformedInputException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.Map;
import java.util.Set;

public final class DashStore {
    private static final String FILE = "dash.json";
    private static final int VERSION = 1;
    public static final int MAX_LEVEL = DashLoadout.MAX_LEVEL;
    public static final int MAX_HELD = 99;

    private final Path dir;
    private final Set<Chaser> chasers = EnumSet.of(Chaser.ZOMBIE);
    private final Set<Mount> mounts = EnumSet.of(Mount.PIG);
    private final Map<PowerUp, Integer> levels = new EnumMap<>(PowerUp.class);
    private Chaser chaser = Chaser.ZOMBIE;
    private Mount mount = Mount.PIG;
    private int diamonds;
    private int saddles;
    private int totems;
    private LoadOutcome lastLoadOutcome = LoadOutcome.MISSING;
    private boolean fromNewerVersion;
    private DashUnknowns unknowns = new DashUnknowns();

    public DashStore(Path dir) {
        this.dir = dir;
        load();
    }

    public static DashStore inMemory() {
        return new DashStore(null);
    }

    public LoadOutcome lastLoadOutcome() {
        return lastLoadOutcome;
    }

    public boolean fromNewerVersion() {
        return fromNewerVersion;
    }

    public String loadProblem() {
        return switch (lastLoadOutcome) {
            case RESET_CORRUPT -> "Your Minecart Dash save was damaged, so diamonds and unlocks were reset.";
            case UNREADABLE -> fromNewerVersion
                    ? "Your Minecart Dash save is from a newer oPhone, so it is left as it is. Changes will not be saved."
                    : "Your Minecart Dash save could not be read. Changes will not be saved.";
            default -> null;
        };
    }

    public boolean writable() {
        return lastLoadOutcome != LoadOutcome.UNREADABLE;
    }

    public int diamonds() {
        return diamonds;
    }

    public boolean owns(Chaser c) {
        return chasers.contains(c);
    }

    public boolean owns(Mount m) {
        return mounts.contains(m);
    }

    public Chaser chaser() {
        return chaser;
    }

    public Mount mount() {
        return mount;
    }

    public int level(PowerUp p) {
        return levels.getOrDefault(p, 1);
    }

    public int saddles() {
        return saddles;
    }

    public int totems() {
        return totems;
    }

    public boolean credit(int amount) {
        if (!writable() || amount < 0) {
            return false;
        }
        diamonds = (int) Math.min(Integer.MAX_VALUE, (long) diamonds + amount);
        save();
        return true;
    }

    public boolean spend(int amount) {
        if (!writable() || amount < 0 || amount > diamonds) {
            return false;
        }
        diamonds -= amount;
        save();
        return true;
    }

    public boolean unlock(Chaser c) {
        if (!writable() || c == null) {
            return false;
        }
        chasers.add(c);
        save();
        return true;
    }

    public boolean unlock(Mount m) {
        if (!writable() || m == null) {
            return false;
        }
        mounts.add(m);
        save();
        return true;
    }

    public boolean select(Chaser c) {
        if (!writable() || c == null || !chasers.contains(c)) {
            return false;
        }
        chaser = c;
        unknowns.chaser = null;
        save();
        return true;
    }

    public boolean select(Mount m) {
        if (!writable() || m == null || !mounts.contains(m)) {
            return false;
        }
        mount = m;
        unknowns.mount = null;
        save();
        return true;
    }

    public boolean setLevel(PowerUp p, int level) {
        if (!writable() || p == null) {
            return false;
        }
        levels.put(p, Math.max(1, Math.min(MAX_LEVEL, level)));
        save();
        return true;
    }

    public boolean addSaddles(int n) {
        if (!writable()) {
            return false;
        }
        saddles = clampHeld(saddles, n);
        save();
        return true;
    }

    public boolean addTotems(int n) {
        if (!writable()) {
            return false;
        }
        totems = clampHeld(totems, n);
        save();
        return true;
    }

    private static int clampHeld(int now, int delta) {
        return (int) Math.max(0, Math.min(MAX_HELD, (long) now + delta));
    }

    private void load() {
        if (dir == null) {
            return;
        }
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
        lastLoadOutcome = parse(text);
        if (lastLoadOutcome == LoadOutcome.RESET_CORRUPT) {
            resetCorrupt(file);
        }
    }

    private LoadOutcome parse(String text) {
        JsonElement root;
        try {
            root = JsonParser.parseString(text);
        } catch (RuntimeException e) {
            return LoadOutcome.RESET_CORRUPT;
        }
        if (!root.isJsonObject()) {
            return LoadOutcome.RESET_CORRUPT;
        }
        JsonObject o = root.getAsJsonObject();
        JsonElement version = o.get("version");
        if (version != null) {
            if (!(version instanceof JsonPrimitive p) || !p.isNumber()) {
                return LoadOutcome.RESET_CORRUPT;
            }
            try {
                fromNewerVersion = p.getAsBigDecimal().compareTo(BigDecimal.valueOf(VERSION)) > 0;
            } catch (RuntimeException e) {
                fromNewerVersion = true;
            }
            if (fromNewerVersion) {
                return LoadOutcome.UNREADABLE;
            }
        }
        DashUnknowns kept = new DashUnknowns();
        Integer d = integer(o.get("diamonds"), 0);
        Integer s = integer(o.get("saddles"), 0);
        Integer t = integer(o.get("totems"), 0);
        Set<Chaser> ownedChasers = DashUnknowns.names(o.get("chasers"), Chaser.class, kept.chasers);
        Set<Mount> ownedMounts = DashUnknowns.names(o.get("mounts"), Mount.class, kept.mounts);
        Map<PowerUp, Integer> lv = kept.readLevels(o.get("levels"));
        if (d == null || s == null || t == null || ownedChasers == null || ownedMounts == null || lv == null
                || !(o.get("chaser") == null || DashUnknowns.isString(o.get("chaser")))
                || !(o.get("mount") == null || DashUnknowns.isString(o.get("mount")))) {
            return LoadOutcome.RESET_CORRUPT;
        }
        kept.keepOthers(o);
        diamonds = Math.max(0, d);
        saddles = Math.max(0, Math.min(MAX_HELD, s));
        totems = Math.max(0, Math.min(MAX_HELD, t));
        chasers.addAll(ownedChasers);
        mounts.addAll(ownedMounts);
        levels.putAll(lv);
        Chaser c = DashUnknowns.named(o.get("chaser"), Chaser.class);
        if (c != null && chasers.contains(c)) {
            chaser = c;
        } else if (c == null && o.get("chaser") != null) {
            kept.chaser = o.get("chaser").getAsString();
        }
        Mount m = DashUnknowns.named(o.get("mount"), Mount.class);
        if (m != null && mounts.contains(m)) {
            mount = m;
        } else if (m == null && o.get("mount") != null) {
            kept.mount = o.get("mount").getAsString();
        }
        unknowns = kept;
        return LoadOutcome.OK;
    }

    static Integer integer(JsonElement e, int fallback) {
        if (e == null) {
            return fallback;
        }
        if (!(e instanceof JsonPrimitive p) || !p.isNumber()) {
            return null;
        }
        try {
            return p.getAsBigDecimal().intValueExact();
        } catch (RuntimeException ex) {
            return null;
        }
    }

    private void resetCorrupt(Path file) {
        lastLoadOutcome = FileStoreIO.quarantine(file) ? LoadOutcome.RESET_CORRUPT : LoadOutcome.UNREADABLE;
    }

    private void save() {
        if (dir == null || !writable()) {
            return;
        }
        JsonObject json = new JsonObject();
        json.addProperty("version", VERSION);
        json.addProperty("diamonds", diamonds);
        json.add("chasers", array(chasers));
        json.add("mounts", array(mounts));
        json.addProperty("chaser", chaser.name());
        json.addProperty("mount", mount.name());
        JsonObject lv = new JsonObject();
        for (PowerUp p : PowerUp.values()) {
            lv.addProperty(p.name(), level(p));
        }
        json.add("levels", lv);
        json.addProperty("saddles", saddles);
        json.addProperty("totems", totems);
        unknowns.writeInto(json);
        try {
            FileStoreIO.writeAtomically(dir.resolve(FILE), json.toString().getBytes(StandardCharsets.UTF_8));
        } catch (IOException | RuntimeException ignored) {
        }
    }

    private static JsonArray array(Set<? extends Enum<?>> set) {
        JsonArray a = new JsonArray();
        set.forEach(v -> a.add(v.name()));
        return a;
    }
}
