package com.elongatedorange.ophone.protocol;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.google.gson.JsonElement;
import com.google.gson.JsonNull;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.google.gson.JsonPrimitive;
import java.lang.reflect.RecordComponent;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class CodecOgTest {
    private static final UUID U1 = UUID.fromString("11111111-2222-3333-4444-555555555555");
    private static final UUID U2 = UUID.fromString("aaaaaaaa-bbbb-cccc-dddd-eeeeeeeeeeee");
    private static final String POST = "AAAAAAAAAAAAAAAAAAAAAA";
    private static final String COMMENT = "BBBBBBBBBBBBBBBBBBBBBB";
    private static final String UPLOAD = "CCCCCCCCCCCCCCCCCCCCCC";
    private static final String OVERLAY = "[{\"t\":\"hi\",\"x\":0.5,\"y\":0.5,\"s\":1,\"c\":\"ffffff\"}]";

    private static final Set<String> NULLABLE = Set.of(
            "OgPublish.music", "OgFeed.cursor", "OgProfileGet.cursor", "OgCommentsGet.cursor", "OgCommentAdd.parent",
            "OgActivityGet.cursor", "OgReport.postId", "OgReport.commentId", "OgPosts.next", "OgProfile.next",
            "OgCommentList.next", "OgActivity.next", "OgPost.music", "OgComment.parent", "OgComment.replyTo",
            "OgComment.replyToName", "OgEvent.postId", "OgEvent.commentId", "OgEvent.snippet");

    private static final Map<String, Integer> STRING_MAX = Map.ofEntries(
            Map.entry("caption", 300),
            Map.entry("body", 200),
            Map.entry("bio", 150),
            Map.entry("overlay", 2000),
            Map.entry("music", 128),
            Map.entry("postId", 40),
            Map.entry("commentId", 40),
            Map.entry("uploadId", 40),
            Map.entry("parent", 40),
            Map.entry("id", 40),
            Map.entry("cursor", 64),
            Map.entry("next", 64),
            Map.entry("snippet", 60),
            Map.entry("reason", 500),
            Map.entry("name", 16),
            Map.entry("authorName", 16),
            Map.entry("replyToName", 16),
            Map.entry("actorName", 16));

    private static final S2C.OgPost PHOTO = new S2C.OgPost(POST, U1, "Steve", OgKind.PHOTO, 1_700_000_000_000L,
            "a caption", "[]", "minecraft:music.game", 0, 0, 0, 0, 200_000, 3, 4, true, false);
    private static final S2C.OgPost REEL = new S2C.OgPost(POST, U2, "Alex", OgKind.REEL, 5L, "", OVERLAY,
            "minecraft:music_disc.cat", 1500, 80, 20, 30_000, 12_000_000, 0, 0, false, true);
    private static final S2C.OgUser USER = new S2C.OgUser(U1, "Steve", "a bio", 7, 8, 9, true);
    private static final S2C.OgComment REPLY = new S2C.OgComment(COMMENT, POST, U1, "Steve", "DDDD", U2, "Alex", 9L,
            "nice", 2, true);
    private static final S2C.OgEvent EVENT = new S2C.OgEvent(12L, OgEventKind.REPLY, U2, "Alex", POST, COMMENT,
            "nice", 10L);

    private static List<C2S> requests() {
        return List.of(
                new C2S.OgConsent(1),
                new C2S.OgUploadStart(2, OgKind.REEL, 12_000_000, 40_000),
                new C2S.OgPublish(3, UPLOAD, "a caption", OVERLAY, "minecraft:music.game", 1500, 80, 20, 30_000),
                new C2S.OgDelete(4, POST),
                new C2S.OgFeed(5, OgKind.PHOTO, OgScope.FOLLOWING, "1700000000000:" + POST),
                new C2S.OgProfileGet(6, U1, "12"),
                new C2S.OgPostGet(7, POST),
                new C2S.OgLike(8, POST, true),
                new C2S.OgCommentsGet(9, POST, "30"),
                new C2S.OgCommentAdd(10, POST, COMMENT, "nice"),
                new C2S.OgCommentDelete(11, COMMENT),
                new C2S.OgCommentLike(12, COMMENT, true),
                new C2S.OgFollow(13, U2, true),
                new C2S.OgBio(14, "a bio"),
                new C2S.OgActivityGet(15, "99"),
                new C2S.OgActivitySeen(16),
                new C2S.OgSeen(17, List.of(POST, COMMENT), List.of(POST)),
                new C2S.OgShared(18, POST),
                new C2S.OgReport(19, POST, COMMENT, "spam"));
    }

    private static List<S2C> replies() {
        return List.of(
                new S2C.OgUpload(1, UPLOAD),
                new S2C.OgPublished(2, POST),
                new S2C.OgPosts(3, List.of(PHOTO, REEL), "12"),
                new S2C.OgProfile(4, USER, List.of(REEL), "24"),
                new S2C.OgCommentList(5, POST, List.of(REPLY), "30"),
                new S2C.OgCommented(6, REPLY),
                new S2C.OgActivity(7, List.of(EVENT), "11", 3),
                new S2C.OgNotice(EVENT, 4),
                new S2C.OgState(true, 5));
    }

    private static List<String> ids(int n) {
        List<String> ids = new ArrayList<>();
        for (int i = 0; i < n; i++) {
            ids.add("post" + i);
        }
        return ids;
    }

    private static void roundTrip(C2S m) throws Exception {
        assertEquals(m, Codec.decodeC2S(Codec.encode(m)));
    }

    private static void roundTrip(S2C m) throws Exception {
        assertEquals(m, Codec.decodeS2C(Codec.encode(m)));
    }

    private static void refused(C2S m) {
        assertThrows(ProtocolException.class, () -> Codec.decodeC2S(Codec.encode(m)), String.valueOf(m));
    }

    private static void refused(S2C m) {
        assertThrows(ProtocolException.class, () -> Codec.decodeS2C(Codec.encode(m)), String.valueOf(m));
    }

    private interface Decoder {
        Object decode(String json) throws ProtocolException;
    }

    private interface Visit {
        void field(Record owner, RecordComponent component, JsonObject json) throws Exception;
    }

    private static void walk(Record r, JsonObject o, Visit visit) throws Exception {
        for (RecordComponent c : r.getClass().getRecordComponents()) {
            Object value = c.getAccessor().invoke(r);
            assertNotNull(value, r.getClass().getSimpleName() + "." + c.getName() + " needs a sample value");
            visit.field(r, c, o);
            JsonElement e = o.get(c.getName());
            if (value instanceof Record nested) {
                walk(nested, e.getAsJsonObject(), visit);
            } else if (value instanceof List<?> list && !list.isEmpty() && list.get(0) instanceof Record first) {
                walk(first, e.getAsJsonArray().get(0).getAsJsonObject(), visit);
            }
        }
    }

    private static void eachField(Record frame, String encoded, Decoder decoder, Set<String> visited,
            FieldCheck check) throws Exception {
        JsonObject root = JsonParser.parseString(encoded).getAsJsonObject();
        walk(frame, root, (owner, c, o) -> {
            String key = owner.getClass().getSimpleName() + "." + c.getName();
            visited.add(key);
            JsonElement saved = o.get(c.getName());
            check.check(key, c, o, () -> decoder.decode(root.toString()));
            o.add(c.getName(), saved);
        });
        assertEquals(frame, decoder.decode(root.toString()));
    }

    private interface FieldCheck {
        void check(String key, RecordComponent c, JsonObject o, Attempt attempt) throws Exception;
    }

    private interface Attempt {
        Object run() throws ProtocolException;
    }

    private static void nullability(String key, RecordComponent c, JsonObject o, Attempt attempt) {
        for (boolean explicit : new boolean[] {false, true}) {
            if (explicit) {
                o.add(c.getName(), JsonNull.INSTANCE);
            } else {
                o.remove(c.getName());
            }
            if (NULLABLE.contains(key)) {
                assertDoesNotThrow(() -> { attempt.run(); }, key);
            } else {
                assertThrows(ProtocolException.class, attempt::run, key);
            }
        }
    }

    private static void length(String key, RecordComponent c, JsonObject o, Attempt attempt) {
        if (c.getType() != String.class) {
            return;
        }
        Integer max = STRING_MAX.get(c.getName());
        assertNotNull(max, key + " has no maximum");
        o.add(c.getName(), new JsonPrimitive("x".repeat(max)));
        assertDoesNotThrow(() -> { attempt.run(); }, key);
        o.add(c.getName(), new JsonPrimitive("x".repeat(max + 1)));
        assertThrows(ProtocolException.class, attempt::run, key);
    }

    @Test
    void everyRequestRoundTrips() throws Exception {
        for (C2S m : requests()) {
            roundTrip(m);
        }
        roundTrip(new C2S.OgUploadStart(2, OgKind.PHOTO, 200_000, 30_000));
        roundTrip(new C2S.OgPublish(3, UPLOAD, "", "[]", null, 0, 0, 100, 0));
        roundTrip(new C2S.OgFeed(5, OgKind.REEL, OgScope.EVERYONE, null));
        roundTrip(new C2S.OgProfileGet(6, U1, null));
        roundTrip(new C2S.OgLike(8, POST, false));
        roundTrip(new C2S.OgCommentsGet(9, POST, null));
        roundTrip(new C2S.OgCommentAdd(10, POST, null, "nice"));
        roundTrip(new C2S.OgCommentLike(12, COMMENT, false));
        roundTrip(new C2S.OgFollow(13, U2, false));
        roundTrip(new C2S.OgBio(14, ""));
        roundTrip(new C2S.OgActivityGet(15, null));
        roundTrip(new C2S.OgSeen(17, List.of(), List.of()));
        roundTrip(new C2S.OgReport(19, POST, null, "spam"));
        roundTrip(new C2S.OgReport(19, null, COMMENT, "spam"));
    }

    @Test
    void everyReplyRoundTrips() throws Exception {
        for (S2C m : replies()) {
            roundTrip(m);
        }
        S2C.OgPost silent = new S2C.OgPost(POST, U1, "Steve", OgKind.PHOTO, 1L, "", "[]", null, 0, 0, 0, 0, 1, 0, 0,
                false, false);
        S2C.OgComment top = new S2C.OgComment(COMMENT, POST, U1, "Steve", null, null, null, 9L, "nice", 0, false);
        S2C.OgEvent follow = new S2C.OgEvent(1L, OgEventKind.FOLLOW, U2, "Alex", null, null, null, 10L);
        roundTrip(new S2C.OgPosts(3, List.of(), null));
        roundTrip(new S2C.OgPosts(3, List.of(silent), null));
        roundTrip(new S2C.OgProfile(4, USER, List.of(), null));
        roundTrip(new S2C.OgCommentList(5, POST, List.of(top, REPLY), null));
        roundTrip(new S2C.OgCommented(6, top));
        roundTrip(new S2C.OgActivity(7, List.of(), null, 0));
        roundTrip(new S2C.OgNotice(follow, 1));
        roundTrip(new S2C.OgState(false, 0));
        for (OgEventKind kind : OgEventKind.values()) {
            roundTrip(new S2C.OgNotice(new S2C.OgEvent(2L, kind, U2, "Alex", POST, COMMENT, "nice", 10L), 1));
        }
    }

    @Test
    void messagesUseTheCodecTypeTags() {
        assertTrue(Codec.encode(new C2S.OgUploadStart(2, OgKind.PHOTO, 1, 1)).contains("\"t\":\"og_upload_start\""));
        assertTrue(Codec.encode(new S2C.OgCommentList(5, POST, List.of(), null)).contains("\"t\":\"og_comment_list\""));
        assertEquals("{\"t\":\"og_feed\",\"id\":5,\"kind\":\"REEL\",\"scope\":\"EVERYONE\"}",
                Codec.encode(new C2S.OgFeed(5, OgKind.REEL, OgScope.EVERYONE, null)));
    }

    @Test
    void onlyTheListedFieldsMayBeAbsent() throws Exception {
        Set<String> visited = new HashSet<>();
        for (C2S m : requests()) {
            eachField((Record) m, Codec.encode(m), Codec::decodeC2S, visited, CodecOgTest::nullability);
        }
        for (S2C m : replies()) {
            eachField((Record) m, Codec.encode(m), Codec::decodeS2C, visited, CodecOgTest::nullability);
        }
        assertTrue(visited.containsAll(NULLABLE), String.valueOf(visited));
    }

    @Test
    void absentOptionalFieldsDecodeAsNull() throws Exception {
        assertNull(((C2S.OgPublish) Codec.decodeC2S(Codec.encode(
                new C2S.OgPublish(3, UPLOAD, "", "[]", null, 0, 0, 100, 0)))).music());
        assertNull(((C2S.OgCommentAdd) Codec.decodeC2S(
                "{\"t\":\"og_comment_add\",\"id\":1,\"postId\":\"p\",\"parent\":null,\"body\":\"b\"}")).parent());
        assertNull(((S2C.OgPosts) Codec.decodeS2C("{\"t\":\"og_posts\",\"re\":1,\"posts\":[]}")).next());
    }

    @Test
    void everyStringHasAMaximum() throws Exception {
        Set<String> visited = new HashSet<>();
        for (C2S m : requests()) {
            eachField((Record) m, Codec.encode(m), Codec::decodeC2S, visited, CodecOgTest::length);
        }
        for (S2C m : replies()) {
            eachField((Record) m, Codec.encode(m), Codec::decodeS2C, visited, CodecOgTest::length);
        }
    }

    @Test
    void theLongestTextsAreNamedInLimits() throws Exception {
        roundTrip(new C2S.OgPublish(3, "u".repeat(Limits.OG_ID_MAX), "c".repeat(Limits.OG_CAPTION_MAX),
                "o".repeat(Limits.OG_OVERLAY_MAX), "m".repeat(Limits.OG_MUSIC_MAX), 0, 0, 0, 0));
        refused(new C2S.OgPublish(3, UPLOAD, "c".repeat(Limits.OG_CAPTION_MAX + 1), "[]", null, 0, 0, 0, 0));
        refused(new C2S.OgPublish(3, UPLOAD, "", "o".repeat(Limits.OG_OVERLAY_MAX + 1), null, 0, 0, 0, 0));
        refused(new C2S.OgPublish(3, UPLOAD, "", "[]", "m".repeat(Limits.OG_MUSIC_MAX + 1), 0, 0, 0, 0));
        refused(new C2S.OgPublish(3, "u".repeat(Limits.OG_ID_MAX + 1), "", "[]", null, 0, 0, 0, 0));
        roundTrip(new C2S.OgCommentAdd(10, POST, null, "b".repeat(Limits.OG_COMMENT_MAX)));
        refused(new C2S.OgCommentAdd(10, POST, null, "b".repeat(Limits.OG_COMMENT_MAX + 1)));
        roundTrip(new C2S.OgBio(14, "b".repeat(Limits.OG_BIO_MAX)));
        refused(new C2S.OgBio(14, "b".repeat(Limits.OG_BIO_MAX + 1)));
        roundTrip(new C2S.OgFeed(5, OgKind.PHOTO, OgScope.EVERYONE, "c".repeat(Limits.OG_CURSOR_MAX)));
        refused(new C2S.OgFeed(5, OgKind.PHOTO, OgScope.EVERYONE, "c".repeat(Limits.OG_CURSOR_MAX + 1)));
    }

    @Test
    void aSeenListHoldsAtMostFiftyShortIds() throws Exception {
        roundTrip(new C2S.OgSeen(17, ids(Limits.OG_SEEN_MAX), ids(Limits.OG_SEEN_MAX)));
        refused(new C2S.OgSeen(17, ids(Limits.OG_SEEN_MAX + 1), List.of()));
        refused(new C2S.OgSeen(17, List.of(), ids(Limits.OG_SEEN_MAX + 1)));
        roundTrip(new C2S.OgSeen(17, List.of("p".repeat(Limits.OG_ID_MAX)), List.of("p".repeat(Limits.OG_ID_MAX))));
        refused(new C2S.OgSeen(17, List.of("p".repeat(Limits.OG_ID_MAX + 1)), List.of()));
        refused(new C2S.OgSeen(17, List.of(), List.of("p".repeat(Limits.OG_ID_MAX + 1))));
        assertThrows(ProtocolException.class,
                () -> Codec.decodeC2S("{\"t\":\"og_seen\",\"id\":1,\"seen\":[1],\"finished\":[]}"));
    }

    @Test
    void anUnknownKindScopeOrEventIsRefused() {
        String start = Codec.encode(new C2S.OgUploadStart(2, OgKind.REEL, 1, 1));
        String feed = Codec.encode(new C2S.OgFeed(5, OgKind.REEL, OgScope.FOLLOWING, null));
        String posts = Codec.encode(new S2C.OgPosts(3, List.of(REEL), null));
        String notice = Codec.encode(new S2C.OgNotice(EVENT, 1));
        for (String kind : new String[] {"STORY", "reel", ""}) {
            assertThrows(ProtocolException.class, () -> Codec.decodeC2S(start.replace("REEL", kind)), kind);
            assertThrows(ProtocolException.class, () -> Codec.decodeC2S(feed.replace("REEL", kind)), kind);
            assertThrows(ProtocolException.class, () -> Codec.decodeS2C(posts.replace("REEL", kind)), kind);
        }
        for (String scope : new String[] {"FRIENDS", "following", ""}) {
            assertThrows(ProtocolException.class, () -> Codec.decodeC2S(feed.replace("FOLLOWING", scope)), scope);
        }
        for (String event : new String[] {"SHARE", "reply", ""}) {
            assertThrows(ProtocolException.class, () -> Codec.decodeS2C(notice.replace("REPLY", event)), event);
        }
    }

    @Test
    void thePostCardRoundTripsThroughCards() throws Exception {
        Card.OgPost card = new Card.OgPost(POST, U1, "Steve", OgKind.REEL, "c".repeat(Limits.OG_CARD_CAPTION_MAX));
        String json = Cards.encode(card);
        assertTrue(json.contains("\"t\":\"og_post\""), json);
        assertTrue(json.length() <= Limits.CARD_MAX, json);
        assertEquals(card, Cards.decode(json));
        assertEquals(new Card.OgPost(POST, U1, "Steve", OgKind.PHOTO, ""),
                Cards.decode(Cards.encode(new Card.OgPost(POST, U1, "Steve", OgKind.PHOTO, ""))));
        roundTrip(new C2S.Send(U2, "c1", null, null, json));
        roundTrip(new S2C.Message("s1", U1, 99L, null, null, json));

        Card.OgPost quoted = new Card.OgPost("p".repeat(Limits.OG_ID_MAX), U1, "n".repeat(Limits.NAME_MAX),
                OgKind.PHOTO, "\"".repeat(Limits.OG_CARD_CAPTION_MAX));
        assertEquals(quoted, Cards.decode(Cards.encode(quoted)));
    }

    @Test
    void aMalformedPostCardIsRefused() {
        String good = Cards.encode(new Card.OgPost(POST, U1, "Steve", OgKind.REEL, "hello"));
        List<String> bad = List.of(
                Cards.encode(new Card.OgPost(POST, U1, "Steve", OgKind.REEL,
                        "c".repeat(Limits.OG_CARD_CAPTION_MAX + 1))),
                Cards.encode(new Card.OgPost("p".repeat(Limits.OG_ID_MAX + 1), U1, "Steve", OgKind.REEL, "")),
                Cards.encode(new Card.OgPost(POST, U1, "n".repeat(Limits.NAME_MAX + 1), OgKind.REEL, "")),
                good.replace("REEL", "STORY"),
                good.replace(U1.toString(), "nobody"),
                good.replace(",\"caption\":\"hello\"", ""),
                good.replace("\"postId\":\"" + POST + "\",", ""));
        for (String card : bad) {
            assertThrows(ProtocolException.class, () -> Cards.decode(card), card);
            refused(new C2S.Send(U2, "c1", null, null, card));
        }
    }

    @Test
    void newErrorCodesFollowTheExistingOnes() throws Exception {
        assertEquals(List.of("BAD_REQUEST", "NOT_AUTHED", "RATE_LIMITED", "NOT_CONTACT", "TOO_LARGE",
                "LIMIT_REACHED", "BUSY", "UNAVAILABLE", "REJECTED_TEXT", "FULL", "CONSENT_NEEDED", "GONE"),
                java.util.Arrays.stream(ErrorCode.values()).map(Enum::name).toList());
        for (ErrorCode code : ErrorCode.values()) {
            roundTrip(new S2C.Error(1, code));
        }
    }

    @Test
    void theProtocolVersionDoesNotMove() {
        assertEquals(4, ProtocolVersion.CURRENT);
    }

    @Test
    void limitsAreThePlannedValues() {
        assertEquals(300, Limits.OG_CAPTION_MAX);
        assertEquals(200, Limits.OG_COMMENT_MAX);
        assertEquals(150, Limits.OG_BIO_MAX);
        assertEquals(2000, Limits.OG_OVERLAY_MAX);
        assertEquals(6, Limits.OG_OVERLAY_ITEMS_MAX);
        assertEquals(60, Limits.OG_OVERLAY_TEXT_MAX);
        assertEquals(128, Limits.OG_MUSIC_MAX);
        assertEquals(40, Limits.OG_ID_MAX);
        assertEquals(64, Limits.OG_CURSOR_MAX);
        assertEquals(12, Limits.OG_PAGE);
        assertEquals(30, Limits.OG_COMMENTS_PAGE);
        assertEquals(30, Limits.OG_ACTIVITY_PAGE);
        assertEquals(50, Limits.OG_SEEN_MAX);
        assertEquals(262_144, Limits.OG_PHOTO_MAX_BYTES);
        assertEquals(18_874_368, Limits.OG_REEL_MAX_BYTES);
        assertEquals(49_152, Limits.OG_THUMB_MAX_BYTES);
        assertEquals(20_000, Limits.OG_REEL_MAX_MILLIS);
        assertEquals("0.9.0", Limits.OG_SINCE);
        assertEquals(60, Limits.OG_SNIPPET_MAX);
        assertEquals(80, Limits.OG_CARD_CAPTION_MAX);
    }
}
