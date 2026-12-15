package com.elongatedorange.ophone.protocol;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class CodecSecureTest {
    private static final UUID U1 = UUID.fromString("11111111-2222-3333-4444-555555555555");
    private static final UUID U2 = UUID.fromString("aaaaaaaa-bbbb-cccc-dddd-eeeeeeeeeeee");
    private static final UUID GROUP = UUID.fromString("99999999-8888-7777-6666-555555555555");
    private static final String HASH = "0123456789abcdef".repeat(4);
    private static final String DIM = "minecraft:overworld";
    private static final String SEALED = b64(300);
    private static final String KEY = b64(Limits.KEY_BYTES);
    private static final String SIGNATURE = b64(Limits.SIGNATURE_BYTES);
    private static final String WRAPPED = b64(Limits.WRAPPED_KEY_BYTES);
    private static final String CARD = Cards.encode(new Card.Location(1, 2, 3, DIM, HASH, "a"));

    private static String b64(int bytes) {
        byte[] raw = new byte[bytes];
        for (int i = 0; i < bytes; i++) {
            raw[i] = (byte) (i * 31 + 7);
        }
        return Base64.getEncoder().encodeToString(raw);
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

    private static C2S.Send send(String text, String photo, String card, UUID group, String video, String sealed,
            MessageHint hint, Integer minutes, List<C2S.WrappedKey> keys) {
        return new C2S.Send(group == null ? U1 : group, "c1", text, photo, card, group, video, sealed, hint, minutes,
                keys);
    }

    private static S2C.Message message(String text, String photo, String card, UUID group, String video,
            String sealed, MessageHint hint, Integer minutes, String key) {
        return new S2C.Message("s1", U1, 5L, text, photo, card, group, video, sealed, hint, minutes, key);
    }

    private static List<C2S.WrappedKey> keys(int n) {
        List<C2S.WrappedKey> out = new ArrayList<>();
        for (int i = 0; i < n; i++) {
            out.add(new C2S.WrappedKey(new UUID(3, i), WRAPPED));
        }
        return out;
    }

    @Test
    void theNumbersAreTheOnesTheDesignCountsOn() {
        assertEquals("0.10.0", Limits.E2E_SINCE);
        assertEquals(32, Limits.KEY_BYTES);
        assertEquals(64, Limits.SIGNATURE_BYTES);
        assertEquals(44, Limits.KEY_BASE64_MAX);
        assertEquals(88, Limits.SIGNATURE_BASE64_MAX);
        assertEquals(88, Limits.PROOF_MAX);
        assertEquals(61, Limits.SEAL_OVERHEAD_BYTES);
        assertEquals(93, Limits.WRAPPED_KEY_BYTES);
        assertEquals(124, Limits.WRAPPED_KEY_MAX);
        assertEquals(8_253, Limits.SEALED_SMALL_MAX_BYTES);
        assertEquals(524_349, Limits.SEALED_MAX_BYTES);
        assertEquals(699_132, Limits.SEALED_MAX);
        assertEquals(1_085, Limits.LIVE_SEALED_MAX_BYTES);
        assertEquals(1_448, Limits.LIVE_SEALED_MAX);
        assertEquals(3_146_497, Limits.SEALED_VIDEO_MAX_BYTES);
        assertEquals(Limits.VIDEO_MAX_BYTES + 1 + 16 * ((Limits.VIDEO_MAX_BYTES + 65_535) / 65_536),
                Limits.SEALED_VIDEO_MAX_BYTES);
        assertEquals(Limits.GROUP_MEMBERS_MAX, Limits.KEYS_PER_MESSAGE_MAX);
        assertEquals(100, Limits.KEYS_PER_REQUEST_MAX);
        assertEquals(786_432, Limits.FRAME_MAX_BYTES);
    }

    @Test
    void theLargestPhotoMessageFitsTheSealedCap() {
        int photoChars = (Limits.PHOTO_MAX_BYTES + 2) / 3 * 4;
        int plain = "{\"t\":\"\",\"p\":\"\"}".length() + photoChars + Limits.TEXT_MAX * 6;
        int padded = 524_288;
        assertTrue(plain + 4 <= padded, "a full photo with a full caption pads to " + padded);
        assertTrue(plain + 4 > padded / 2, "and not to the size below");
        assertEquals(padded + Limits.SEAL_OVERHEAD_BYTES, Limits.SEALED_MAX_BYTES);
        assertEquals((Limits.SEALED_MAX_BYTES + 2) / 3 * 4, Limits.SEALED_MAX);
        assertTrue(Limits.TEXT_MAX * 6 + 256 + 4 <= Limits.SEALED_SMALL_MAX_BYTES - Limits.SEAL_OVERHEAD_BYTES);
        assertTrue(Limits.CARD_MAX * 6 + 64 + 4 <= Limits.SEALED_SMALL_MAX_BYTES - Limits.SEAL_OVERHEAD_BYTES);
    }

    @Test
    void aSealedPhotoForAFullGroupFitsOneFrame() throws Exception {
        String sealed = b64(Limits.SEALED_MAX_BYTES);
        assertEquals(Limits.SEALED_MAX, sealed.length());
        C2S.Send send = new C2S.Send(GROUP, "c".repeat(Limits.CLIENT_MSG_ID_MAX), null, null, null, GROUP, null,
                sealed, MessageHint.PHOTO, null, keys(Limits.KEYS_PER_MESSAGE_MAX));
        String frame = Codec.encode(send);
        assertTrue(frame.length() <= Limits.FRAME_MAX_BYTES, "frame is " + frame.length());
        assertEquals(send, Codec.decodeC2S(frame));
        S2C.Message message = new S2C.Message("s".repeat(Limits.SERVER_MSG_ID_MAX), U1, Long.MAX_VALUE, null, null,
                null, GROUP, null, sealed, MessageHint.PHOTO, null, WRAPPED);
        assertTrue(Codec.encode(message).length() <= Limits.FRAME_MAX_BYTES);
        roundTrip(message);
        refused(send(null, null, null, null, null, sealed + "AAAA", MessageHint.PHOTO, null, null));
        refused(message(null, null, null, null, null, sealed + "AAAA", MessageHint.PHOTO, null, null));
    }

    @Test
    void keysArePublishedAsExactlySizedBase64() throws Exception {
        roundTrip(new C2S.KeyPublish(KEY, KEY, SIGNATURE));
        refused(new C2S.KeyPublish(b64(31), KEY, SIGNATURE));
        refused(new C2S.KeyPublish(KEY, b64(33), SIGNATURE));
        refused(new C2S.KeyPublish(KEY, KEY, b64(63)));
        refused(new C2S.KeyPublish(KEY, KEY, b64(65)));
        refused(new C2S.KeyPublish(KEY, "*".repeat(44), SIGNATURE));
        assertThrows(ProtocolException.class, () -> Codec.decodeC2S(
                "{\"t\":\"key_publish\",\"sealKey\":\"" + KEY + "\",\"signKey\":\"" + KEY + "\"}"));
    }

    @Test
    void keysAreAskedForInBoundedDistinctLists() throws Exception {
        roundTrip(new C2S.KeysGet(List.of(U1)));
        List<UUID> many = new ArrayList<>();
        for (int i = 0; i < Limits.KEYS_PER_REQUEST_MAX; i++) {
            many.add(new UUID(1, i));
        }
        roundTrip(new C2S.KeysGet(many));
        many.add(U1);
        refused(new C2S.KeysGet(many));
        refused(new C2S.KeysGet(List.of()));
        refused(new C2S.KeysGet(List.of(U1, U1)));
    }

    @Test
    void anAccountWithNoKeyIsListedWithoutAny() throws Exception {
        S2C.AccountKey has = new S2C.AccountKey(U1, KEY, KEY, SIGNATURE);
        S2C.AccountKey none = S2C.AccountKey.none(U2);
        assertTrue(has.present());
        assertFalse(none.present());
        roundTrip(new S2C.Keys(List.of(has, none)));
        roundTrip(new S2C.Keys(List.of()));
        assertEquals("{\"t\":\"keys\",\"list\":[{\"uuid\":\"" + U2 + "\"}]}", Codec.encode(new S2C.Keys(List.of(none))));
        refused(new S2C.Keys(List.of(new S2C.AccountKey(U1, KEY, null, null))));
        refused(new S2C.Keys(List.of(new S2C.AccountKey(U1, null, KEY, SIGNATURE))));
        refused(new S2C.Keys(List.of(new S2C.AccountKey(U1, KEY, KEY, null))));
        refused(new S2C.Keys(List.of(new S2C.AccountKey(U1, b64(31), KEY, SIGNATURE))));
        refused(new S2C.Keys(List.of(new S2C.AccountKey(U1, KEY, KEY, b64(65)))));
        List<S2C.AccountKey> many = new ArrayList<>();
        for (int i = 0; i < Limits.KEYS_PER_REQUEST_MAX; i++) {
            many.add(new S2C.AccountKey(new UUID(1, i), KEY, KEY, SIGNATURE));
        }
        roundTrip(new S2C.Keys(many));
        many.add(none);
        refused(new S2C.Keys(many));
    }

    @Test
    void aSealedSendCarriesAHintAndNoReadableContent() throws Exception {
        for (MessageHint hint : MessageHint.values()) {
            Integer minutes = hint == MessageHint.LIVE ? 15 : null;
            String video = hint == MessageHint.VIDEO ? "blob-1" : null;
            roundTrip(send(null, null, null, null, video, SEALED, hint, minutes, null));
            roundTrip(message(null, null, null, null, video, SEALED, hint, minutes, null));
        }
        roundTrip(C2S.Send.sealed(U1, "c1", SEALED, MessageHint.LIVE, 60, null));
        refused(send("hi", null, null, null, null, SEALED, MessageHint.TEXT, null, null));
        refused(send(null, "AAEC", null, null, null, SEALED, MessageHint.PHOTO, null, null));
        refused(send(null, null, CARD, null, null, SEALED, MessageHint.LOCATION, null, null));
        refused(send(null, null, null, null, null, SEALED, null, null, null));
        refused(send(null, null, null, null, null, "", MessageHint.TEXT, null, null));
        refused(message("hi", null, null, null, null, SEALED, MessageHint.TEXT, null, null));
        refused(message(null, "AAEC", null, null, null, SEALED, MessageHint.PHOTO, null, null));
        refused(message(null, null, CARD, null, null, SEALED, MessageHint.LOCATION, null, null));
        refused(message(null, null, null, null, null, SEALED, null, null, null));
        assertThrows(ProtocolException.class, () -> Codec.decodeC2S("{\"t\":\"send\",\"to\":\"" + U1
                + "\",\"clientMsgId\":\"c1\",\"sealed\":\"" + SEALED + "\",\"hint\":\"STICKER\"}"));
    }

    @Test
    void hintsAndKeysBelongOnlyToSealedMessages() {
        refused(send("hi", null, null, null, null, null, MessageHint.TEXT, null, null));
        refused(send("hi", null, null, null, null, null, null, 15, null));
        refused(send("hi", null, null, GROUP, null, null, null, null, keys(1)));
        refused(message("hi", null, null, null, null, null, MessageHint.TEXT, null, null));
        refused(message("hi", null, null, null, null, null, null, 15, null));
        refused(message("hi", null, null, GROUP, null, null, null, null, WRAPPED));
    }

    @Test
    void liveMinutesComeOnlyWithALiveHint() throws Exception {
        roundTrip(send(null, null, null, null, null, SEALED, MessageHint.LIVE, 15, null));
        roundTrip(send(null, null, null, null, null, SEALED, MessageHint.LIVE, 60, null));
        refused(send(null, null, null, null, null, SEALED, MessageHint.LIVE, null, null));
        refused(send(null, null, null, null, null, SEALED, MessageHint.LIVE, 30, null));
        refused(send(null, null, null, null, null, SEALED, MessageHint.LOCATION, 15, null));
        refused(message(null, null, null, null, null, SEALED, MessageHint.LIVE, null, null));
        refused(message(null, null, null, null, null, SEALED, MessageHint.LIVE, 61, null));
        refused(message(null, null, null, null, null, SEALED, MessageHint.TEXT, 15, null));
        assertThrows(ProtocolException.class, () -> Codec.decodeC2S("{\"t\":\"send\",\"to\":\"" + U1
                + "\",\"clientMsgId\":\"c1\",\"sealed\":\"" + SEALED + "\",\"hint\":\"LIVE\",\"liveMinutes\":\"15\"}"));
    }

    @Test
    void wrappedKeysTravelOnlyWithASealedGroupMessage() throws Exception {
        roundTrip(send(null, null, null, GROUP, null, SEALED, MessageHint.TEXT, null, keys(3)));
        roundTrip(send(null, null, null, GROUP, null, SEALED, MessageHint.TEXT, null, List.of()));
        roundTrip(send(null, null, null, GROUP, "blob-1", SEALED, MessageHint.VIDEO, null,
                keys(Limits.KEYS_PER_MESSAGE_MAX)));
        roundTrip(C2S.Send.sealedToGroup(GROUP, "c1", SEALED, MessageHint.PHOTO, keys(2), null));
        refused(send(null, null, null, GROUP, null, SEALED, MessageHint.TEXT, null,
                keys(Limits.KEYS_PER_MESSAGE_MAX + 1)));
        refused(send(null, null, null, null, null, SEALED, MessageHint.TEXT, null, keys(1)));
        refused(send(null, null, null, GROUP, null, SEALED, MessageHint.TEXT, null, null));
        refused(send(null, null, null, GROUP, null, SEALED, MessageHint.TEXT, null,
                List.of(new C2S.WrappedKey(U2, WRAPPED), new C2S.WrappedKey(U2, WRAPPED))));
        refused(send(null, null, null, GROUP, null, SEALED, MessageHint.TEXT, null,
                List.of(new C2S.WrappedKey(U2, WRAPPED + "AAAA"))));
        refused(send(null, null, null, GROUP, null, SEALED, MessageHint.TEXT, null,
                List.of(new C2S.WrappedKey(U2, ""))));

        roundTrip(message(null, null, null, GROUP, null, SEALED, MessageHint.TEXT, null, WRAPPED));
        refused(message(null, null, null, GROUP, null, SEALED, MessageHint.TEXT, null, null));
        refused(message(null, null, null, null, null, SEALED, MessageHint.TEXT, null, WRAPPED));
        refused(message(null, null, null, GROUP, null, SEALED, MessageHint.TEXT, null, WRAPPED + "AAAA"));
    }

    @Test
    void whoWasLeftOutOfAGroupMessageIsNamedInSent() throws Exception {
        roundTrip(new S2C.Sent("c1", "s1", 9L, List.of(U1, U2)));
        assertEquals("{\"t\":\"sent\",\"clientMsgId\":\"c1\",\"serverMsgId\":\"s1\",\"at\":9}",
                Codec.encode(new S2C.Sent("c1", "s1", 9L)));
        assertNull(((S2C.Sent) Codec.decodeS2C(
                "{\"t\":\"sent\",\"clientMsgId\":\"c1\",\"serverMsgId\":\"s1\",\"at\":9}")).skipped());
        List<UUID> many = new ArrayList<>();
        for (int i = 0; i <= Limits.GROUP_MEMBERS_MAX; i++) {
            many.add(new UUID(1, i));
        }
        refused(new S2C.Sent("c1", "s1", 9L, many));
    }

    @Test
    void messagesFromBeforeSealingStillParseAndEncodeAsTheyDid() throws Exception {
        assertEquals("{\"t\":\"send\",\"to\":\"" + U1 + "\",\"clientMsgId\":\"c1\",\"text\":\"hi\"}",
                Codec.encode(new C2S.Send(U1, "c1", "hi", null, null)));
        assertEquals(new C2S.Send(U1, "c1", "hi", null, null), Codec.decodeC2S(
                "{\"t\":\"send\",\"to\":\"" + U1 + "\",\"clientMsgId\":\"c1\",\"text\":\"hi\"}"));
        assertEquals(new S2C.Message("s1", U1, 5L, "hi", null, null, GROUP, null), Codec.decodeS2C(
                "{\"t\":\"message\",\"serverMsgId\":\"s1\",\"from\":\"" + U1 + "\",\"at\":5,\"text\":\"hi\",\"group\":\""
                        + GROUP + "\"}"));
        assertEquals("{\"t\":\"live_update\",\"x\":1,\"y\":2,\"z\":3,\"dimension\":\"" + DIM + "\",\"label\":\"a\"}",
                Codec.encode(new C2S.LiveUpdate(1, 2, 3, DIM, null, "a")));
        assertEquals(new C2S.LiveUpdate(1, 2, 3, DIM, null, "a"), Codec.decodeC2S(
                "{\"t\":\"live_update\",\"x\":1,\"y\":2,\"z\":3,\"dimension\":\"" + DIM + "\",\"label\":\"a\"}"));
        assertEquals("{\"t\":\"call_signal\",\"callId\":\"c\",\"to\":\"" + U1 + "\",\"kind\":\"OFFER\",\"data\":\"v=0\"}",
                Codec.encode(new C2S.CallSignal("c", U1, SignalKind.OFFER, "v=0")));
        assertEquals(new S2C.CallSignal("c", U1, SignalKind.ANSWER, "v=0"), Codec.decodeS2C(
                "{\"t\":\"call_signal\",\"callId\":\"c\",\"from\":\"" + U1 + "\",\"kind\":\"ANSWER\",\"data\":\"v=0\"}"));
    }

    @Test
    void aSealedLivePositionReplacesThePlace() throws Exception {
        C2S.LiveUpdate update = C2S.LiveUpdate.sealed(U2, SEALED);
        assertEquals("{\"t\":\"live_update\",\"to\":\"" + U2 + "\",\"sealed\":\"" + SEALED + "\"}",
                Codec.encode(update));
        roundTrip(update);
        S2C.LiveLocation location = S2C.LiveLocation.sealed(U1, 77L, SEALED);
        assertEquals("{\"t\":\"live_location\",\"from\":\"" + U1 + "\",\"at\":77,\"sealed\":\"" + SEALED + "\"}",
                Codec.encode(location));
        roundTrip(location);
        roundTrip(C2S.LiveUpdate.sealed(U2, b64(Limits.LIVE_SEALED_MAX_BYTES)));
        roundTrip(S2C.LiveLocation.sealed(U1, 1L, b64(Limits.LIVE_SEALED_MAX_BYTES)));

        refused(C2S.LiveUpdate.sealed(U2, b64(Limits.LIVE_SEALED_MAX_BYTES + 3)));
        refused(S2C.LiveLocation.sealed(U1, 1L, b64(Limits.LIVE_SEALED_MAX_BYTES + 3)));
        refused(C2S.LiveUpdate.sealed(null, SEALED));
        refused(C2S.LiveUpdate.sealed(U2, ""));
        refused(new C2S.LiveUpdate(1, 2, 3, DIM, HASH, "a", U2, SEALED));
        refused(new C2S.LiveUpdate(0, 0, 0, DIM, null, null, U2, SEALED));
        refused(new C2S.LiveUpdate(0, 0, 0, null, null, "a", U2, SEALED));
        refused(new C2S.LiveUpdate(0, 0, 0, null, HASH, null, U2, SEALED));
        refused(new C2S.LiveUpdate(1, 2, 3, DIM, HASH, "a", U2, null));
        refused(new C2S.LiveUpdate(1, 2, 3, null, HASH, "a", null, null));
        refused(new C2S.LiveUpdate(1, 2, 3, DIM, HASH, null, null, null));
        refused(new S2C.LiveLocation(U1, 0, 5, 0, null, null, null, 1L, SEALED));
        refused(new S2C.LiveLocation(U1, 0, 0, 0, DIM, null, "a", 1L, SEALED));
        refused(new S2C.LiveLocation(U1, 1, 2, 3, null, null, "a", 1L, null));
        assertThrows(ProtocolException.class, () -> Codec.decodeC2S("{\"t\":\"live_update\",\"dimension\":\"" + DIM
                + "\",\"label\":\"a\"}"), "coordinates are still required of a readable place");
    }

    @Test
    void aProofRidesOnOffersAndAnswersOnly() throws Exception {
        roundTrip(new C2S.CallSignal("c", U1, SignalKind.OFFER, "v=0", SIGNATURE));
        roundTrip(new C2S.CallSignal("c", U1, SignalKind.ANSWER, "v=0", SIGNATURE));
        roundTrip(new S2C.CallSignal("c", U1, SignalKind.OFFER, "v=0", SIGNATURE));
        roundTrip(new S2C.CallSignal("c", U1, SignalKind.ANSWER, "v=0", SIGNATURE));
        refused(new C2S.CallSignal("c", U1, SignalKind.CANDIDATE, "candidate:1", SIGNATURE));
        refused(new S2C.CallSignal("c", U1, SignalKind.CANDIDATE, "candidate:1", SIGNATURE));
        refused(new C2S.CallSignal("c", U1, SignalKind.OFFER, "v=0", SIGNATURE + "AAAA"));
        refused(new S2C.CallSignal("c", U1, SignalKind.ANSWER, "v=0", "x".repeat(Limits.PROOF_MAX + 1)));
        refused(new C2S.CallSignal("c", U1, SignalKind.OFFER, "v=0", ""));
    }

    @Test
    void theSendersMessageIdRidesOnASealedMessageAsItsSealId() throws Exception {
        S2C.Message sealed = message(null, null, null, null, null, SEALED, MessageHint.TEXT, null, null);
        roundTrip(sealed.withSealId("c1"));
        roundTrip(sealed.withSealId("x".repeat(Limits.CLIENT_MSG_ID_MAX)));
        roundTrip(message(null, null, null, GROUP, null, SEALED, MessageHint.TEXT, null, WRAPPED).withSealId("c1"));
        assertEquals("c1", ((S2C.Message) Codec.decodeS2C(Codec.encode(sealed.withSealId("c1")))).sealId());
        assertNull(((S2C.Message) Codec.decodeS2C(Codec.encode(sealed))).sealId());
        assertFalse(Codec.encode(sealed).contains("sealId"));
        refused(sealed.withSealId(""));
        refused(sealed.withSealId("x".repeat(Limits.CLIENT_MSG_ID_MAX + 1)));
        refused(message("hi", null, null, null, null, null, null, null, null).withSealId("c1"));
    }

    @Test
    void aSealedSendNeedsAnIdTheRecipientCanBeTold() throws Exception {
        for (String id : List.of("", " ", "a b", "tab\tbed", "caf\u00e9", "new\nline")) {
            refused(new C2S.Send(U1, id, null, null, null, null, null, SEALED, MessageHint.TEXT, null, null));
            refused(new C2S.Send(GROUP, id, null, null, null, GROUP, null, SEALED, MessageHint.TEXT, null, keys(1)));
            if (!id.isEmpty()) {
                refused(message(null, null, null, null, null, SEALED, MessageHint.TEXT, null, null).withSealId(id));
            }
            assertFalse(Codec.sealIdAllowed(id), id);
        }
        refused(new C2S.Send(U1, "x".repeat(Limits.CLIENT_MSG_ID_MAX + 1), null, null, null, null, null, SEALED,
                MessageHint.TEXT, null, null));
        assertFalse(Codec.sealIdAllowed(null));
        assertFalse(Codec.sealIdAllowed("x".repeat(Limits.CLIENT_MSG_ID_MAX + 1)));
        for (String id : List.of("c1", UUID.randomUUID().toString(), "A_b-9", "x".repeat(Limits.CLIENT_MSG_ID_MAX))) {
            assertTrue(Codec.sealIdAllowed(id), id);
            roundTrip(new C2S.Send(U1, id, null, null, null, null, null, SEALED, MessageHint.TEXT, null, null));
            roundTrip(message(null, null, null, null, null, SEALED, MessageHint.TEXT, null, null).withSealId(id));
        }
        roundTrip(new C2S.Send(U1, "a b", "hi", null, null));
    }
}
