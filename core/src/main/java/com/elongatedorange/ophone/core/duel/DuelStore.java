package com.elongatedorange.ophone.core.duel;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.google.gson.JsonPrimitive;
import com.elongatedorange.ophone.core.data.FileStoreIO;
import com.elongatedorange.ophone.protocol.DuelKind;
import com.elongatedorange.ophone.protocol.DuelOp;
import com.elongatedorange.ophone.protocol.Limits;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.UUID;
import java.util.regex.Pattern;

public final class DuelStore {
    public static final String FILE = "duels.json";
    static final int GAMES_MAX = 200;
    static final int SECRET_MAX = 1024;
    private static final Pattern ID = Pattern.compile("[A-Za-z0-9_-]{1," + Limits.DUEL_ID_MAX + "}");

    public record Op(int side, DuelOp op, String data, long at, boolean sent) {
        Op asSent() {
            return new Op(side, op, data, at, true);
        }
    }

    public record Saved(String id, DuelKind kind, UUID peer, int mySide, String secret, boolean expired,
                        List<Op> ops, long resentAt) {
        public Saved(String id, DuelKind kind, UUID peer, int mySide, String secret, boolean expired, List<Op> ops) {
            this(id, kind, peer, mySide, secret, expired, ops, 0);
        }
    }

    public record Loaded(List<Saved> games, boolean damaged, int skipped) {}

    private final Path file;

    public DuelStore(Path accountDir) {
        this.file = accountDir.resolve(FILE);
    }

    public Loaded load() {
        if (!Files.exists(file)) return new Loaded(List.of(), false, 0);
        JsonArray list;
        try {
            JsonObject root = JsonParser.parseString(Files.readString(file)).getAsJsonObject();
            list = root.getAsJsonArray("games");
            if (list == null) throw new IllegalStateException("no games");
        } catch (IOException | RuntimeException | StackOverflowError e) {
            FileStoreIO.quarantine(file);
            return new Loaded(List.of(), true, 0);
        }
        List<Saved> games = new ArrayList<>();
        int skipped = 0;
        for (JsonElement e : list) {
            Saved g = games.size() < GAMES_MAX ? game(e) : null;
            if (g == null) {
                skipped++;
            } else {
                games.add(g);
            }
        }
        return new Loaded(games, false, skipped);
    }

    public boolean save(Collection<Saved> games) {
        JsonArray list = new JsonArray();
        for (Saved g : games) {
            JsonObject o = new JsonObject();
            o.addProperty("id", g.id());
            o.addProperty("kind", g.kind().name());
            o.addProperty("peer", g.peer().toString());
            o.addProperty("mySide", g.mySide());
            if (g.secret() != null) o.addProperty("secret", g.secret());
            if (g.expired()) o.addProperty("expired", true);
            if (g.resentAt() != 0) o.addProperty("resent", g.resentAt());
            JsonArray ops = new JsonArray();
            for (Op op : g.ops()) {
                JsonObject s = new JsonObject();
                s.addProperty("side", op.side());
                s.addProperty("op", op.op().name());
                s.addProperty("data", op.data());
                s.addProperty("at", op.at());
                if (!op.sent()) s.addProperty("sent", false);
                ops.add(s);
            }
            o.add("ops", ops);
            list.add(o);
        }
        JsonObject root = new JsonObject();
        root.addProperty("v", 1);
        root.add("games", list);
        try {
            FileStoreIO.writeAtomically(file, root.toString().getBytes(StandardCharsets.UTF_8));
            return true;
        } catch (IOException | RuntimeException e) {
            return false;
        }
    }

    private static Saved game(JsonElement e) {
        try {
            JsonObject o = e.getAsJsonObject();
            String id = string(o, "id");
            UUID peer = UUID.fromString(string(o, "peer"));
            DuelKind kind = DuelKind.valueOf(string(o, "kind"));
            int mySide = o.get("mySide").getAsInt();
            String secret = o.has("secret") ? string(o, "secret") : null;
            boolean expired = o.has("expired") && o.get("expired").getAsBoolean();
            long resentAt = o.has("resent") ? o.get("resent").getAsLong() : 0;
            JsonArray list = o.getAsJsonArray("ops");
            if (!ID.matcher(id).matches() || (mySide != 0 && mySide != 1) || list.isEmpty()
                    || list.size() > Limits.DUEL_SEQ_MAX + 3 || (secret != null && secret.length() > SECRET_MAX)) {
                return null;
            }
            List<Op> ops = new ArrayList<>();
            for (JsonElement step : list) {
                JsonObject s = step.getAsJsonObject();
                int side = s.get("side").getAsInt();
                String data = string(s, "data");
                if ((side != 0 && side != 1) || data.length() > Limits.DUEL_DATA_MAX) return null;
                boolean sent = !s.has("sent") || s.get("sent").getAsBoolean();
                ops.add(new Op(side, DuelOp.valueOf(string(s, "op")), data, s.get("at").getAsLong(),
                        sent || side != mySide));
            }
            return new Saved(id, kind, peer, mySide, secret, expired, List.copyOf(ops), resentAt);
        } catch (RuntimeException | StackOverflowError bad) {
            return null;
        }
    }

    private static String string(JsonObject o, String key) {
        if (o.get(key) instanceof JsonPrimitive p && p.isString()) return p.getAsString();
        throw new IllegalStateException(key);
    }
}
