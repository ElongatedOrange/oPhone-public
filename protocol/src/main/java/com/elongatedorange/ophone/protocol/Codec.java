package com.elongatedorange.ophone.protocol;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.google.gson.JsonPrimitive;
import com.google.gson.Strictness;
import com.google.gson.stream.JsonReader;
import com.google.gson.stream.JsonToken;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.ParameterizedType;
import java.lang.reflect.RecordComponent;
import java.math.BigDecimal;
import java.io.IOException;
import java.io.StringReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Base64;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

public final class Codec {
    private static final Set<String> NULLABLE = Set.of(
            "Hello.token", "Send.text", "Send.photoBase64", "Presence.serverHash",
            "Contact.uuid", "Message.text", "Message.photoBase64", "CallIncoming.ringing",
            "Send.card", "Message.card", "Location.serverHash", "LiveStart.serverHash",
            "LiveUpdate.serverHash", "LiveLocation.serverHash", "AuthFailed.until", "Closing.until",
            "Send.group", "Send.video", "Message.group", "Message.video",
            "OgPublish.music", "OgFeed.cursor", "OgProfileGet.cursor", "OgCommentsGet.cursor",
            "OgCommentAdd.parent", "OgActivityGet.cursor", "OgReport.postId", "OgReport.commentId",
            "OgPosts.next", "OgProfile.next", "OgCommentList.next", "OgActivity.next", "OgPost.music",
            "OgComment.parent", "OgComment.replyTo", "OgComment.replyToName", "OgEvent.postId",
            "OgEvent.commentId", "OgEvent.snippet",
            "Send.sealed", "Send.hint", "Send.liveMinutes", "Send.keys",
            "Message.sealed", "Message.hint", "Message.liveMinutes", "Message.key", "Message.sealId", "Sent.skipped",
            "AccountKey.sealKey", "AccountKey.signKey", "AccountKey.sealKeySignature",
            "CallSignal.proof", "LiveUpdate.to", "LiveUpdate.sealed", "LiveUpdate.dimension", "LiveUpdate.label",
            "LiveLocation.sealed", "LiveLocation.dimension", "LiveLocation.label");

    private static final Set<String> DEFAULT_FALSE = Set.of("Presence.mainHand", "Peer.mainHand");

    private static final Set<String> ZERO_WHEN_SEALED = Set.of("LiveUpdate.x", "LiveUpdate.y", "LiveUpdate.z",
            "LiveLocation.x", "LiveLocation.y", "LiveLocation.z");

    private static final Set<String> ROOM_HASH = Set.of("Peers.serverHash", "PeerUpdate.serverHash");
    private static final java.util.regex.Pattern HEX64 = java.util.regex.Pattern.compile("[0-9a-f]{64}");

    private static final Map<String, Integer> STRING_MAX = Map.ofEntries(
            Map.entry("username", Limits.NAME_MAX),
            Map.entry("name", Limits.NAME_MAX),
            Map.entry("modVersion", Limits.MOD_VERSION_MAX),
            Map.entry("minModVersion", Limits.MOD_VERSION_MAX),
            Map.entry("token", Limits.TOKEN_MAX),
            Map.entry("clientMsgId", Limits.CLIENT_MSG_ID_MAX),
            Map.entry("serverMsgId", Limits.SERVER_MSG_ID_MAX),
            Map.entry("serverId", Limits.SERVER_ID_MAX),
            Map.entry("serverHash", Limits.SERVER_HASH_MAX),
            Map.entry("text", Limits.TEXT_MAX),
            Map.entry("reason", Limits.REPORT_REASON_MAX),
            Map.entry("callId", Limits.CALL_ID_MAX),
            Map.entry("card", Limits.CARD_MAX),
            Map.entry("data", Limits.SDP_MAX),
            Map.entry("chunk", Limits.BLOB_CHUNK_CHARS_MAX),
            Map.entry("blobId", Limits.BLOB_ID_MAX),
            Map.entry("video", Limits.BLOB_ID_MAX),
            Map.entry("title", Limits.GROUP_TITLE_MAX),
            Map.entry("caption", Limits.OG_CAPTION_MAX),
            Map.entry("body", Limits.OG_COMMENT_MAX),
            Map.entry("bio", Limits.OG_BIO_MAX),
            Map.entry("overlay", Limits.OG_OVERLAY_MAX),
            Map.entry("music", Limits.OG_MUSIC_MAX),
            Map.entry("postId", Limits.OG_ID_MAX),
            Map.entry("commentId", Limits.OG_ID_MAX),
            Map.entry("uploadId", Limits.OG_ID_MAX),
            Map.entry("parent", Limits.OG_ID_MAX),
            Map.entry("seen", Limits.OG_ID_MAX),
            Map.entry("finished", Limits.OG_ID_MAX),
            Map.entry("cursor", Limits.OG_CURSOR_MAX),
            Map.entry("next", Limits.OG_CURSOR_MAX),
            Map.entry("snippet", Limits.OG_SNIPPET_MAX),
            Map.entry("authorName", Limits.NAME_MAX),
            Map.entry("replyToName", Limits.NAME_MAX),
            Map.entry("actorName", Limits.NAME_MAX),
            Map.entry("sealed", Limits.SEALED_MAX),
            Map.entry("key", Limits.WRAPPED_KEY_MAX),
            Map.entry("proof", Limits.PROOF_MAX),
            Map.entry("sealId", Limits.CLIENT_MSG_ID_MAX),
            Map.entry("sealKey", Limits.KEY_BASE64_MAX),
            Map.entry("signKey", Limits.KEY_BASE64_MAX),
            Map.entry("sealKeySignature", Limits.SIGNATURE_BASE64_MAX));

    private static final int RELAY_URLS_MAX = 4;
    private static final int RELAY_FIELD_MAX = 256;
    private static final java.util.regex.Pattern CALL_ID = java.util.regex.Pattern.compile("[A-Za-z0-9_-]+");
    private static final java.util.regex.Pattern DIMENSION =
            java.util.regex.Pattern.compile("[a-z0-9_.:/-]{1," + Limits.DIMENSION_MAX + "}");
    private static final java.util.regex.Pattern DUEL_ID =
            java.util.regex.Pattern.compile("[A-Za-z0-9_-]{1," + Limits.DUEL_ID_MAX + "}");

    private static final Map<String, Class<? extends C2S>> C2S_TYPES = types(C2S.class);
    private static final Map<String, Class<? extends S2C>> S2C_TYPES = types(S2C.class);

    private Codec() {}

    public static String encode(C2S m) {
        return encodeFrame((Record) m);
    }

    public static String encode(S2C m) {
        return encodeFrame((Record) m);
    }

    public static C2S decodeC2S(String json) throws ProtocolException {
        return decodeFrame(json, C2S_TYPES);
    }

    public static S2C decodeS2C(String json) throws ProtocolException {
        return decodeFrame(json, S2C_TYPES);
    }

    static String encodeFrame(Record m) {
        JsonObject o = new JsonObject();
        o.addProperty("t", tag(m.getClass()));
        writeComponents(m, o);
        return o.toString();
    }

    private static void writeComponents(Record r, JsonObject o) {
        try {
            boolean sealedPlace = r instanceof C2S.LiveUpdate u && u.sealed() != null
                    || r instanceof S2C.LiveLocation l && l.sealed() != null;
            for (RecordComponent c : r.getClass().getRecordComponents()) {
                Object v = c.getAccessor().invoke(r);
                if (sealedPlace && ZERO_WHEN_SEALED.contains(r.getClass().getSimpleName() + "." + c.getName())
                        && Integer.valueOf(0).equals(v)) {
                    continue;
                }
                if (v != null) {
                    o.add(c.getName(), toJson(v));
                }
            }
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException(e);
        }
    }

    private static JsonElement toJson(Object v) {
        if (v instanceof Integer || v instanceof Long) {
            return new JsonPrimitive((Number) v);
        } else if (v instanceof Boolean b) {
            return new JsonPrimitive(b);
        } else if (v instanceof String s) {
            return new JsonPrimitive(s);
        } else if (v instanceof UUID u) {
            return new JsonPrimitive(u.toString());
        } else if (v instanceof Enum<?> e) {
            return new JsonPrimitive(e.name());
        } else if (v instanceof List<?> list) {
            JsonArray a = new JsonArray();
            for (Object item : list) {
                a.add(toJson(item));
            }
            return a;
        } else if (v instanceof Record r) {
            JsonObject o = new JsonObject();
            writeComponents(r, o);
            return o;
        }
        throw new IllegalStateException("unsupported wire type " + v.getClass());
    }

    static <T> T decodeFrame(String json, Map<String, Class<? extends T>> types) throws ProtocolException {
        if (json == null) {
            throw new ProtocolException("null frame");
        }
        if (json.length() > Limits.FRAME_MAX_BYTES
                || json.getBytes(StandardCharsets.UTF_8).length > Limits.FRAME_MAX_BYTES) {
            throw new ProtocolException("frame too large");
        }
        JsonObject o;
        try {
            JsonReader reader = new JsonReader(new StringReader(json));
            reader.setStrictness(Strictness.STRICT);
            JsonElement e = JsonParser.parseReader(reader);
            if (reader.peek() != JsonToken.END_DOCUMENT) {
                throw new ProtocolException("trailing data");
            }
            if (!e.isJsonObject()) {
                throw new ProtocolException("frame is not an object");
            }
            o = e.getAsJsonObject();
        } catch (RuntimeException | IOException e) {
            throw new ProtocolException("not JSON", e);
        }
        JsonElement t = o.get("t");
        if (t == null || !t.isJsonPrimitive() || !t.getAsJsonPrimitive().isString()) {
            throw new ProtocolException("missing type tag");
        }
        Class<? extends T> type = types.get(t.getAsString());
        if (type == null) {
            throw new ProtocolException("unknown type " + abbreviate(t.getAsString()));
        }
        try {
            return type.cast(readRecord(type, o));
        } catch (RuntimeException e) {
            throw new ProtocolException("invalid " + abbreviate(t.getAsString()), e);
        }
    }

    private static Object readRecord(Class<?> type, JsonObject o) throws ProtocolException {
        RecordComponent[] comps = type.getRecordComponents();
        Class<?>[] paramTypes = new Class<?>[comps.length];
        Object[] args = new Object[comps.length];
        for (int i = 0; i < comps.length; i++) {
            RecordComponent c = comps[i];
            paramTypes[i] = c.getType();
            JsonElement e = o.get(c.getName());
            if (e == null && DEFAULT_FALSE.contains(type.getSimpleName() + "." + c.getName())) {
                args[i] = false;
            } else if (e == null && o.has("sealed")
                    && ZERO_WHEN_SEALED.contains(type.getSimpleName() + "." + c.getName())) {
                args[i] = 0;
            } else if (e == null || e.isJsonNull()) {
                if (!NULLABLE.contains(type.getSimpleName() + "." + c.getName())) {
                    throw new ProtocolException("missing field " + c.getName());
                }
                args[i] = null;
            } else {
                args[i] = readValue(c, e);
                if (ROOM_HASH.contains(type.getSimpleName() + "." + c.getName())
                        && !HEX64.matcher((String) args[i]).matches()) {
                    throw new ProtocolException("field " + c.getName() + " is not a room hash");
                }
            }
        }
        try {
            Object r = type.getDeclaredConstructor(paramTypes).newInstance(args);
            checkRecord(r);
            return r;
        } catch (InvocationTargetException e) {
            throw new ProtocolException("invalid " + type.getSimpleName(), e.getCause());
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException(e);
        }
    }

    private static void checkRecord(Object r) throws ProtocolException {
        switch (r) {
            case C2S.CallStart m -> {
                if (m.to().isEmpty() || m.to().size() > Limits.CALL_MAX_MEMBERS - 1
                        || new java.util.HashSet<>(m.to()).size() != m.to().size()) {
                    throw new ProtocolException("call targets must be 1 to " + (Limits.CALL_MAX_MEMBERS - 1) + " distinct players");
                }
            }
            case C2S.CallSignal m -> checkSignal(m.kind(), m.data(), m.proof());
            case S2C.CallSignal m -> checkSignal(m.kind(), m.data(), m.proof());
            case C2S.ReportCall m -> {
                if (m.durationSeconds() < 0) {
                    throw new ProtocolException("negative call duration");
                }
            }
            case S2C.CallIncoming m -> {
                checkMax("members", m.members().size(), Limits.CALL_MAX_MEMBERS);
                if (m.ringing() != null) {
                    checkMax("ringing", m.ringing().size(), Limits.CALL_MAX_MEMBERS - 2);
                }
            }
            case S2C.CallLive m -> checkMax("members", m.members().size(), Limits.CALL_MAX_MEMBERS);
            case S2C.CallState m -> {
                checkMax("members", m.members().size(), Limits.CALL_MAX_MEMBERS);
                checkMax("ringing", m.ringing().size(), Limits.CALL_MAX_MEMBERS - 1);
            }
            case S2C.CallRelay m -> {
                checkMax("urls", m.urls().size(), RELAY_URLS_MAX);
                for (String u : m.urls()) {
                    checkMax("urls", u.length(), RELAY_FIELD_MAX);
                }
                checkMax("username", m.username().length(), RELAY_FIELD_MAX);
                checkMax("credential", m.credential().length(), RELAY_FIELD_MAX);
            }
            case C2S.Send m -> {
                checkCard(m.card());
                if (m.video() != null) checkBlobId(m.video());
                checkSealed(m.sealed(), m.hint(), m.liveMinutes(), m.text(), m.photoBase64(), m.card());
                checkWrappedKeys(m);
                if (m.sealed() != null && !sealIdAllowed(m.clientMsgId())) {
                    throw new ProtocolException("a sealed message needs an id its recipient can be told");
                }
            }
            case S2C.Message m -> {
                checkCard(m.card());
                checkSealed(m.sealed(), m.hint(), m.liveMinutes(), m.text(), m.photoBase64(), m.card());
                if ((m.key() != null) != (m.sealed() != null && m.group() != null)) {
                    throw new ProtocolException("a wrapped key comes with a sealed group message and only then");
                }
                if (m.key() != null && m.key().isEmpty()) {
                    throw new ProtocolException("field key is empty");
                }
                if (m.sealId() != null && (m.sealed() == null || !sealIdAllowed(m.sealId()))) {
                    throw new ProtocolException("a seal id comes with a sealed message and is well formed");
                }
            }
            case S2C.Sent m -> {
                if (m.skipped() != null) checkMax("skipped", m.skipped().size(), Limits.GROUP_MEMBERS_MAX);
            }
            case C2S.KeyPublish m -> checkKeys(m.sealKey(), m.signKey(), m.sealKeySignature());
            case C2S.KeysGet m -> {
                if (m.of().isEmpty() || m.of().size() > Limits.KEYS_PER_REQUEST_MAX
                        || new java.util.HashSet<>(m.of()).size() != m.of().size()) {
                    throw new ProtocolException("keys are asked for 1 to " + Limits.KEYS_PER_REQUEST_MAX
                            + " distinct players");
                }
            }
            case S2C.Keys m -> checkMax("list", m.list().size(), Limits.KEYS_PER_REQUEST_MAX);
            case S2C.AccountKey m -> {
                boolean any = m.sealKey() != null || m.signKey() != null || m.sealKeySignature() != null;
                if (any) {
                    if (m.sealKey() == null || m.signKey() == null || m.sealKeySignature() == null) {
                        throw new ProtocolException("an account's keys come together or not at all");
                    }
                    checkKeys(m.sealKey(), m.signKey(), m.sealKeySignature());
                }
            }
            case C2S.BlobPart m -> checkPart(m.blobId(), m.index(), m.total(), m.chunk());
            case S2C.BlobPart m -> checkPart(m.blobId(), m.index(), m.total(), m.chunk());
            case C2S.GroupCreate m -> {
                checkTitle(m.title());
                if (m.members().isEmpty() || m.members().size() > Limits.GROUP_MEMBERS_MAX - 1
                        || new java.util.HashSet<>(m.members()).size() != m.members().size()) {
                    throw new ProtocolException("a group has 2 to " + Limits.GROUP_MEMBERS_MAX + " distinct players");
                }
            }
            case C2S.GroupRename m -> checkTitle(m.title());
            case S2C.Groups m -> {
                checkMax("list", m.list().size(), Limits.GROUPS_MAX);
                for (S2C.Group g : m.list()) checkMax("members", g.members().size(), Limits.GROUP_MEMBERS_MAX);
            }
            case Card.Location c -> checkPlace(c.x(), c.y(), c.z(), c.dimension(), c.serverHash(), c.label());
            case Card.LiveStart c -> {
                if (c.minutes() != 15 && c.minutes() != 60) {
                    throw new ProtocolException("a live share lasts 15 or 60 minutes");
                }
                checkPlace(c.x(), c.y(), c.z(), c.dimension(), c.serverHash(), c.label());
            }
            case Card.Duel c -> {
                if (!DUEL_ID.matcher(c.duelId()).matches()) {
                    throw new ProtocolException("field duelId is malformed");
                }
                if (c.seq() < 0 || c.seq() > Limits.DUEL_SEQ_MAX) {
                    throw new ProtocolException("field seq out of range");
                }
                checkMax("data", c.data().length(), Limits.DUEL_DATA_MAX);
            }
            case C2S.LiveUpdate m -> {
                if ((m.to() != null) != (m.sealed() != null)) {
                    throw new ProtocolException("a sealed position names its one recipient and only then");
                }
                checkLive(m.sealed(), m.x(), m.y(), m.z(), m.dimension(), m.serverHash(), m.label());
            }
            case S2C.LiveLocation m ->
                checkLive(m.sealed(), m.x(), m.y(), m.z(), m.dimension(), m.serverHash(), m.label());
            case C2S.ScoreSubmit m -> {
                checkNotNegative("score", m.score());
                checkNotNegative("seconds", m.seconds());
            }
            case C2S.ReportScore m -> checkNotNegative("score", m.score());
            case S2C.ScoreRow m -> checkNotNegative("score", m.score());
            case S2C.Scores m -> {
                checkMax("rows", m.rows().size(), Limits.BOARD_ROWS_MAX);
                checkNotNegative("myRank", m.myRank());
                checkNotNegative("myBest", m.myBest());
            }
            case S2C.OgPost m -> checkMax("id", m.id().length(), Limits.OG_ID_MAX);
            case S2C.OgComment m -> checkMax("id", m.id().length(), Limits.OG_ID_MAX);
            case Card.OgPost c -> checkMax("caption", c.caption().length(), Limits.OG_CARD_CAPTION_MAX);
            default -> { }
        }
    }

    private static void checkSealed(String sealed, MessageHint hint, Integer liveMinutes, String text, String photo,
            String card) throws ProtocolException {
        if (sealed == null) {
            if (hint != null || liveMinutes != null) {
                throw new ProtocolException("a hint belongs to a sealed message");
            }
            return;
        }
        if (sealed.isEmpty()) {
            throw new ProtocolException("field sealed is empty");
        }
        if (text != null || photo != null || card != null) {
            throw new ProtocolException("a sealed message carries no readable content");
        }
        if (hint == null) {
            throw new ProtocolException("a sealed message needs a hint");
        }
        if ((hint == MessageHint.LIVE) != (liveMinutes != null)) {
            throw new ProtocolException("minutes come with a live hint and only then");
        }
        if (liveMinutes != null && liveMinutes != 15 && liveMinutes != 60) {
            throw new ProtocolException("a live share lasts 15 or 60 minutes");
        }
    }

    private static void checkWrappedKeys(C2S.Send m) throws ProtocolException {
        if ((m.keys() != null) != (m.sealed() != null && m.group() != null)) {
            throw new ProtocolException("wrapped keys come with a sealed group message and only then");
        }
        if (m.keys() == null) {
            return;
        }
        checkMax("keys", m.keys().size(), Limits.KEYS_PER_MESSAGE_MAX);
        java.util.Set<UUID> seen = new java.util.HashSet<>();
        for (C2S.WrappedKey k : m.keys()) {
            if (k.key().isEmpty() || !seen.add(k.to())) {
                throw new ProtocolException("wrapped keys are one per player and not empty");
            }
        }
    }

    private static void checkKeys(String sealKey, String signKey, String signature) throws ProtocolException {
        checkBytes("sealKey", sealKey, Limits.KEY_BYTES);
        checkBytes("signKey", signKey, Limits.KEY_BYTES);
        checkBytes("sealKeySignature", signature, Limits.SIGNATURE_BYTES);
    }

    private static void checkBytes(String name, String base64, int length) throws ProtocolException {
        byte[] bytes;
        try {
            bytes = Base64.getDecoder().decode(base64);
        } catch (IllegalArgumentException e) {
            throw new ProtocolException("field " + name + " is not base64");
        }
        if (bytes.length != length) {
            throw new ProtocolException("field " + name + " has the wrong length");
        }
    }

    private static void checkLive(String sealed, int x, int y, int z, String dimension, String serverHash,
            String label) throws ProtocolException {
        if (sealed == null) {
            if (dimension == null || label == null) {
                throw new ProtocolException("a readable place needs a dimension and a label");
            }
            checkPlace(x, y, z, dimension, serverHash, label);
            return;
        }
        if (sealed.isEmpty() || sealed.length() > Limits.LIVE_SEALED_MAX) {
            throw new ProtocolException("field sealed is empty or too long");
        }
        if (x != 0 || y != 0 || z != 0 || dimension != null || serverHash != null || label != null) {
            throw new ProtocolException("a sealed position carries no readable place");
        }
    }

    public static boolean sealIdAllowed(String id) {
        return id != null && id.length() <= Limits.CLIENT_MSG_ID_MAX && CALL_ID.matcher(id).matches();
    }

    private static void checkBlobId(String id) throws ProtocolException {
        if (!CALL_ID.matcher(id).matches()) {
            throw new ProtocolException("field blobId is malformed");
        }
    }

    private static void checkPart(String blobId, int index, int total, String chunk) throws ProtocolException {
        checkBlobId(blobId);
        if (total < 1 || total > Limits.BLOB_PARTS_MAX || index < 0 || index >= total || chunk.isEmpty()) {
            throw new ProtocolException("blob part out of range");
        }
    }

    private static void checkTitle(String title) throws ProtocolException {
        if (title.isBlank() || !title.equals(title.strip())) {
            throw new ProtocolException("field title is blank or padded");
        }
        for (int i = 0; i < title.length(); i++) {
            switch (Character.getType(title.charAt(i))) {
                case Character.CONTROL, Character.FORMAT, Character.LINE_SEPARATOR, Character.PARAGRAPH_SEPARATOR,
                        Character.SURROGATE, Character.PRIVATE_USE ->
                    throw new ProtocolException("field title has a character that cannot be shown");
                default -> { }
            }
        }
    }

    private static void checkCard(String card) throws ProtocolException {
        if (card != null) {
            Cards.decode(card);
        }
    }

    private static void checkPlace(int x, int y, int z, String dimension, String serverHash, String label)
            throws ProtocolException {
        if (x < -Limits.COORD_MAX || x > Limits.COORD_MAX || z < -Limits.COORD_MAX || z > Limits.COORD_MAX
                || y < Limits.Y_MIN || y > Limits.Y_MAX) {
            throw new ProtocolException("coordinates out of range");
        }
        if (!DIMENSION.matcher(dimension).matches()) {
            throw new ProtocolException("field dimension is malformed");
        }
        if (serverHash != null && !HEX64.matcher(serverHash).matches()) {
            throw new ProtocolException("field serverHash is not a room hash");
        }
        if (label.isEmpty() || label.length() > Limits.LABEL_MAX) {
            throw new ProtocolException("field label is empty or too long");
        }
        for (int i = 0; i < label.length(); i++) {
            switch (Character.getType(label.charAt(i))) {
                case Character.CONTROL, Character.FORMAT, Character.LINE_SEPARATOR, Character.PARAGRAPH_SEPARATOR ->
                    throw new ProtocolException("field label has a control character");
                default -> { }
            }
        }
    }

    private static void checkNotNegative(String name, int value) throws ProtocolException {
        if (value < 0) {
            throw new ProtocolException("field " + name + " is negative");
        }
    }

    private static void checkSignal(SignalKind kind, String data, String proof) throws ProtocolException {
        checkMax("data", data.length(), kind == SignalKind.CANDIDATE ? Limits.CANDIDATE_MAX : Limits.SDP_MAX);
        if (proof != null && (kind == SignalKind.CANDIDATE || proof.isEmpty())) {
            throw new ProtocolException("a proof comes with an offer or an answer and is not empty");
        }
    }

    private static void checkMax(String name, int size, int max) throws ProtocolException {
        if (size > max) {
            throw new ProtocolException("field " + name + " too long");
        }
    }

    @SuppressWarnings({"unchecked", "rawtypes"})
    private static Object readValue(RecordComponent c, JsonElement e) throws ProtocolException {
        String name = c.getName();
        Class<?> type = c.getType();
        if (type == int.class || type == Integer.class) {
            return (int) integerOf(name, e, Integer.MIN_VALUE, Integer.MAX_VALUE);
        } else if (type == long.class || type == Long.class) {
            return integerOf(name, e, Long.MIN_VALUE, Long.MAX_VALUE);
        } else if (type == boolean.class) {
            if (!e.isJsonPrimitive() || !e.getAsJsonPrimitive().isBoolean()) {
                throw wrongType(name);
            }
            return e.getAsBoolean();
        } else if (type == String.class) {
            boolean relayField = c.getDeclaringRecord() == S2C.CallRelay.class && !name.equals("callId");
            return stringOf(relayField ? "relay." + name : name, e);
        } else if (type == UUID.class) {
            try {
                return UUID.fromString(stringOf(name, e));
            } catch (IllegalArgumentException ex) {
                throw new ProtocolException("field " + name + " is not a UUID");
            }
        } else if (type.isEnum()) {
            String value = stringOf(name, e);
            try {
                return Enum.valueOf((Class<? extends Enum>) type, value);
            } catch (IllegalArgumentException ex) {
                if (type == AppCategory.class && c.getDeclaringRecord() == S2C.Peer.class) {
                    return AppCategory.OTHER;
                }
                if (type == EndReason.class) {
                    return EndReason.HUNG_UP;
                }
                throw new ProtocolException("field " + name + " has an unknown value");
            }
        } else if (type == List.class) {
            if (!e.isJsonArray()) {
                throw wrongType(name);
            }
            Class<?> item = (Class<?>) ((ParameterizedType) c.getGenericType()).getActualTypeArguments()[0];
            if (name.equals("messages") && e.getAsJsonArray().size() > Limits.REPORT_MAX_MESSAGES) {
                throw new ProtocolException("too many reported messages");
            }
            if (name.equals("rows") && e.getAsJsonArray().size() > Limits.BOARD_ROWS_MAX) {
                throw new ProtocolException("too many score rows");
            }
            if (name.equals("keys") && e.getAsJsonArray().size() > Limits.KEYS_PER_MESSAGE_MAX) {
                throw new ProtocolException("too many wrapped keys");
            }
            if ((name.equals("of") || c.getDeclaringRecord() == S2C.Keys.class)
                    && e.getAsJsonArray().size() > Limits.KEYS_PER_REQUEST_MAX) {
                throw new ProtocolException("too many keys");
            }
            if (name.equals("skipped") && e.getAsJsonArray().size() > Limits.GROUP_MEMBERS_MAX) {
                throw new ProtocolException("too many skipped players");
            }
            if ((name.equals("seen") || name.equals("finished")) && e.getAsJsonArray().size() > Limits.OG_SEEN_MAX) {
                throw new ProtocolException("too many seen posts");
            }
            List<Object> out = new ArrayList<>();
            for (JsonElement el : e.getAsJsonArray()) {
                if (item == String.class) {
                    out.add(stringOf(name, el));
                    continue;
                }
                if (item == UUID.class) {
                    try {
                        out.add(UUID.fromString(stringOf(name, el)));
                    } catch (IllegalArgumentException ex) {
                        throw new ProtocolException("field " + name + " is not a UUID");
                    }
                    continue;
                }
                if (!el.isJsonObject()) {
                    throw wrongType(name);
                }
                out.add(readRecord(item, el.getAsJsonObject()));
            }
            return List.copyOf(out);
        } else if (type.isRecord()) {
            if (!e.isJsonObject()) {
                throw wrongType(name);
            }
            return readRecord(type, e.getAsJsonObject());
        }
        throw new IllegalStateException("unsupported wire type " + type);
    }

    private static long integerOf(String name, JsonElement e, long min, long max) throws ProtocolException {
        if (!e.isJsonPrimitive() || !e.getAsJsonPrimitive().isNumber()) {
            throw wrongType(name);
        }
        if (e.getAsString().length() > 20) {
            throw new ProtocolException("field " + name + " out of range");
        }
        try {
            long v = new BigDecimal(e.getAsString()).longValueExact();
            if (v < min || v > max) {
                throw new ProtocolException("field " + name + " out of range");
            }
            return v;
        } catch (ArithmeticException | NumberFormatException ex) {
            throw wrongType(name);
        }
    }

    private static String stringOf(String name, JsonElement e) throws ProtocolException {
        if (!e.isJsonPrimitive() || !e.getAsJsonPrimitive().isString()) {
            throw wrongType(name);
        }
        String s = e.getAsString();
        if (name.equals("photoBase64")) {
            checkPhoto(s);
        } else {
            if (name.equals("callId") && !CALL_ID.matcher(s).matches()) {
                throw new ProtocolException("field callId is malformed");
            }
            Integer max = STRING_MAX.get(name);
            if (max != null && s.length() > max) {
                throw new ProtocolException("field " + name + " too long");
            }
        }
        return s;
    }

    private static void checkPhoto(String b64) throws ProtocolException {
        if (b64.length() > (Limits.PHOTO_MAX_BYTES / 3 + 1) * 4) {
            throw new ProtocolException("photo too large");
        }
        byte[] bytes;
        try {
            bytes = Base64.getDecoder().decode(b64);
        } catch (IllegalArgumentException ex) {
            throw new ProtocolException("photo is not base64");
        }
        if (bytes.length > Limits.PHOTO_MAX_BYTES) {
            throw new ProtocolException("photo too large");
        }
    }

    private static ProtocolException wrongType(String name) {
        return new ProtocolException("field " + name + " has the wrong type");
    }

    static <T> Map<String, Class<? extends T>> types(Class<T> sealed) {
        Map<String, Class<? extends T>> m = new HashMap<>();
        for (Class<?> c : sealed.getPermittedSubclasses()) {
            m.put(tag(c), c.asSubclass(sealed));
        }
        return Map.copyOf(m);
    }

    private static String tag(Class<?> record) {
        return record.getSimpleName().replaceAll("([a-z0-9])([A-Z])", "$1_$2").toLowerCase(Locale.ROOT);
    }

    private static String abbreviate(String s) {
        return s.length() <= 32 ? s : s.substring(0, 32) + "...";
    }
}
