package com.elongatedorange.ophone.protocol;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTimeout;

import java.time.Duration;
import java.util.Base64;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class CodecTest {
    private static final UUID U1 = UUID.fromString("11111111-2222-3333-4444-555555555555");
    private static final UUID U2 = UUID.fromString("aaaaaaaa-bbbb-cccc-dddd-eeeeeeeeeeee");

    private static final String ROOM = "0123456789abcdef".repeat(4);
    private static final S2C.Peer PEER = new S2C.Peer(U1, PhoneStateWire.FOCUSED, AppCategory.GAME, 5);
    private static final S2C.Contact CONTACT = new S2C.Contact(U2, "Alex", ContactState.FRIEND);
    private static final S2C.OgPost OG_POST = new S2C.OgPost("post-1", U1, "Steve", OgKind.REEL, 5L, "a caption", "[]",
            null, 0, 0, 100, 12_000, 9_000_000, 1, 2, true, false);
    private static final S2C.OgComment OG_COMMENT = new S2C.OgComment("comment-1", "post-1", U2, "Alex", null, null,
            null, 6L, "nice", 0, false);
    private static final S2C.OgEvent OG_EVENT = new S2C.OgEvent(5L, OgEventKind.LIKE, U2, "Alex", "post-1", null,
            null, 7L);

    private static final Map<Class<?>, Object> SAMPLES = Map.ofEntries(
            Map.entry(C2S.Hello.class, new C2S.Hello(4, "0.5.0", "Steve", "tok")),
            Map.entry(C2S.Auth.class, new C2S.Auth()),
            Map.entry(C2S.ContactRequest.class, new C2S.ContactRequest(1, "Alex")),
            Map.entry(C2S.ContactAccept.class, new C2S.ContactAccept(2, U1)),
            Map.entry(C2S.ContactDecline.class, new C2S.ContactDecline(3, U1)),
            Map.entry(C2S.ContactRemove.class, new C2S.ContactRemove(4, U1)),
            Map.entry(C2S.Block.class, new C2S.Block(5, U1)),
            Map.entry(C2S.Unblock.class, new C2S.Unblock(6, U1)),
            Map.entry(C2S.Send.class, new C2S.Send(U1, "c1", "hi \u00e9\u4e2d \"q\"", "AAEC", null)),
            Map.entry(C2S.Ack.class, new C2S.Ack("s1")),
            Map.entry(C2S.BlobPart.class, new C2S.BlobPart("b-1", 0, 2, "AAEC")),
            Map.entry(C2S.ContactCancel.class, new C2S.ContactCancel(7, "Alex")),
            Map.entry(C2S.GroupCreate.class, new C2S.GroupCreate(8, "Miners", List.of(U1))),
            Map.entry(C2S.GroupAdd.class, new C2S.GroupAdd(9, U1, U1)),
            Map.entry(C2S.GroupLeave.class, new C2S.GroupLeave(10, U1)),
            Map.entry(C2S.GroupRename.class, new C2S.GroupRename(11, U1, "Builders")),
            Map.entry(C2S.Report.class, new C2S.Report(7, U1, "spam",
                    List.of(new C2S.ReportedMessage(U1, 1234567890123L, "bad", true),
                            new C2S.ReportedMessage(U1, 5L, "worse", false)))),
            Map.entry(C2S.Presence.class,
                    new C2S.Presence("abc123", PhoneStateWire.OUT, AppCategory.CAMERA, -16711936)),
            Map.entry(C2S.DeleteAccount.class, new C2S.DeleteAccount(8)),
            Map.entry(S2C.Challenge.class, new S2C.Challenge("sid")),
            Map.entry(S2C.UpdateRequired.class, new S2C.UpdateRequired("0.4.0")),
            Map.entry(S2C.AuthFailed.class, new S2C.AuthFailed(S2C.AuthFailed.Reason.BANNED)),
            Map.entry(S2C.Welcome.class, new S2C.Welcome(U1, "Steve", "tok")),
            Map.entry(S2C.Ok.class, new S2C.Ok(9)),
            Map.entry(S2C.Error.class, new S2C.Error(0, ErrorCode.RATE_LIMITED)),
            Map.entry(S2C.Contacts.class, new S2C.Contacts(List.of(CONTACT,
                    new S2C.Contact(null, "Typed", ContactState.OUTGOING)))),
            Map.entry(S2C.Blocked.class, new S2C.Blocked(List.of(CONTACT))),
            Map.entry(S2C.Sent.class, new S2C.Sent("c1", "s1", 99L)),
            Map.entry(S2C.SendFailed.class, new S2C.SendFailed("c1", ErrorCode.NOT_CONTACT)),
            Map.entry(S2C.Message.class, new S2C.Message("s1", U1, 100L, "hello", "AAEC", null)),
            Map.entry(S2C.BlobPart.class, new S2C.BlobPart("s1", 1, 2, "AAEC")),
            Map.entry(S2C.Groups.class, new S2C.Groups(List.of(new S2C.Group(U1, "Miners", U1,
                    List.of(new S2C.GroupMember(U1, "Steve")))))),
            Map.entry(S2C.GroupMade.class, new S2C.GroupMade(8, U1)),
            Map.entry(S2C.Peers.class, new S2C.Peers(ROOM, List.of(PEER))),
            Map.entry(S2C.PeerUpdate.class, new S2C.PeerUpdate(ROOM, PEER)),
            Map.entry(S2C.Closing.class, new S2C.Closing(S2C.Closing.Reason.REPLACED)),
            Map.entry(C2S.CallStart.class, new C2S.CallStart(10, List.of(U1, U2), true)),
            Map.entry(C2S.CallInvite.class, new C2S.CallInvite(11, "call-1", U1)),
            Map.entry(C2S.CallAnswer.class, new C2S.CallAnswer("call-1", true)),
            Map.entry(C2S.CallLeave.class, new C2S.CallLeave("call-1")),
            Map.entry(C2S.CallSignal.class, new C2S.CallSignal("call-1", U1, SignalKind.OFFER, "v=0")),
            Map.entry(C2S.CallMedia.class, new C2S.CallMedia("call-1", true, false)),
            Map.entry(C2S.ReportCall.class, new C2S.ReportCall(12, U1, "abuse", 5L, 60, false)),
            Map.entry(S2C.CallStarted.class, new S2C.CallStarted(10, "call-1")),
            Map.entry(S2C.CallIncoming.class, new S2C.CallIncoming("call-1", U1, true,
                    List.of(new S2C.CallMember(U1, "Steve", true, false, true)))),
            Map.entry(S2C.CallState.class, new S2C.CallState("call-1", true,
                    List.of(new S2C.CallMember(U1, "Steve", true, false, true)), List.of(U2), 1L, 600)),
            Map.entry(S2C.CallRelay.class, new S2C.CallRelay("call-1", List.of("turn:t.example"), "u", "c", 60)),
            Map.entry(S2C.CallSignal.class, new S2C.CallSignal("call-1", U1, SignalKind.CANDIDATE, "candidate:1")),
            Map.entry(S2C.CallEnding.class, new S2C.CallEnding("call-1", 30)),
            Map.entry(S2C.CallEnded.class, new S2C.CallEnded("call-1", EndReason.HUNG_UP)),
            Map.entry(C2S.CallJoin.class, new C2S.CallJoin("call-1")),
            Map.entry(S2C.CallLive.class, new S2C.CallLive("call-1", true,
                    List.of(new S2C.CallMember(U1, "Steve", true, false, true)))),
            Map.entry(S2C.ContactStatus.class, new S2C.ContactStatus(U2, Availability.IN_CALL)),
            Map.entry(C2S.LiveUpdate.class, new C2S.LiveUpdate(1, 64, -3, "minecraft:overworld", ROOM, "play.test")),
            Map.entry(C2S.LiveStop.class, new C2S.LiveStop(13, U1)),
            Map.entry(C2S.ScoreSubmit.class, new C2S.ScoreSubmit(14, Game.DASH, 1200, 80)),
            Map.entry(C2S.ScoresGet.class, new C2S.ScoresGet(15, Game.OREMATCH, S2C.Board.CONTACTS)),
            Map.entry(C2S.BoardVisibility.class, new C2S.BoardVisibility(16, true)),
            Map.entry(C2S.ReportScore.class, new C2S.ReportScore(17, U1, Game.SWEEP, 3880, "too fast")),
            Map.entry(S2C.LiveLocation.class,
                    new S2C.LiveLocation(U1, 1, 64, -3, "minecraft:overworld", null, "Private server", 7L)),
            Map.entry(S2C.LiveEnded.class, new S2C.LiveEnded(U1, true)),
            Map.entry(S2C.Scores.class, new S2C.Scores(15, Game.OREMATCH, S2C.Board.GLOBAL,
                    List.of(new S2C.ScoreRow(1, U2, "Alex", 900), new S2C.ScoreRow(2, U1, "Steve", 850)), 2, 850,
                    true)),
            Map.entry(C2S.OgConsent.class, new C2S.OgConsent(18)),
            Map.entry(C2S.OgUploadStart.class, new C2S.OgUploadStart(19, OgKind.REEL, 9_000_000, 30_000)),
            Map.entry(C2S.OgPublish.class,
                    new C2S.OgPublish(20, "up-1", "a caption", "[]", "minecraft:music.game", 500, 80, 20, 12_000)),
            Map.entry(C2S.OgDelete.class, new C2S.OgDelete(21, "post-1")),
            Map.entry(C2S.OgFeed.class, new C2S.OgFeed(22, OgKind.PHOTO, OgScope.FOLLOWING, "5:post-1")),
            Map.entry(C2S.OgProfileGet.class, new C2S.OgProfileGet(23, U1, null)),
            Map.entry(C2S.OgPostGet.class, new C2S.OgPostGet(24, "post-1")),
            Map.entry(C2S.OgLike.class, new C2S.OgLike(25, "post-1", true)),
            Map.entry(C2S.OgCommentsGet.class, new C2S.OgCommentsGet(26, "post-1", "30")),
            Map.entry(C2S.OgCommentAdd.class, new C2S.OgCommentAdd(27, "post-1", "comment-1", "nice")),
            Map.entry(C2S.OgCommentDelete.class, new C2S.OgCommentDelete(28, "comment-1")),
            Map.entry(C2S.OgCommentLike.class, new C2S.OgCommentLike(29, "comment-1", false)),
            Map.entry(C2S.OgFollow.class, new C2S.OgFollow(30, U2, true)),
            Map.entry(C2S.OgBio.class, new C2S.OgBio(31, "a bio")),
            Map.entry(C2S.OgActivityGet.class, new C2S.OgActivityGet(32, null)),
            Map.entry(C2S.OgActivitySeen.class, new C2S.OgActivitySeen(33)),
            Map.entry(C2S.OgSeen.class, new C2S.OgSeen(34, List.of("post-1", "post-2"), List.of("post-1"))),
            Map.entry(C2S.OgShared.class, new C2S.OgShared(35, "post-1")),
            Map.entry(C2S.OgReport.class, new C2S.OgReport(36, "post-1", null, "spam")),
            Map.entry(S2C.OgUpload.class, new S2C.OgUpload(19, "up-1")),
            Map.entry(S2C.OgPublished.class, new S2C.OgPublished(20, "post-1")),
            Map.entry(S2C.OgPosts.class, new S2C.OgPosts(22, List.of(OG_POST), "12")),
            Map.entry(S2C.OgProfile.class, new S2C.OgProfile(23,
                    new S2C.OgUser(U1, "Steve", "a bio", 1, 2, 3, false), List.of(OG_POST), null)),
            Map.entry(S2C.OgCommentList.class, new S2C.OgCommentList(26, "post-1", List.of(OG_COMMENT), null)),
            Map.entry(S2C.OgCommented.class, new S2C.OgCommented(27, OG_COMMENT)),
            Map.entry(S2C.OgActivity.class, new S2C.OgActivity(32, List.of(OG_EVENT), "4", 1)),
            Map.entry(S2C.OgNotice.class, new S2C.OgNotice(OG_EVENT, 2)),
            Map.entry(S2C.OgState.class, new S2C.OgState(true, 2)),
            Map.entry(C2S.KeyPublish.class, new C2S.KeyPublish("A".repeat(43) + "=", "B".repeat(43) + "=",
                    "C".repeat(86) + "==")),
            Map.entry(C2S.KeysGet.class, new C2S.KeysGet(List.of(U1, U2))),
            Map.entry(S2C.Keys.class, new S2C.Keys(List.of(
                    new S2C.AccountKey(U1, "A".repeat(43) + "=", "B".repeat(43) + "=", "C".repeat(86) + "=="),
                    S2C.AccountKey.none(U2)))));

    @Test
    void aBansEndIsOptionalSoOlderAndNewerPeersUnderstandEachOther() throws Exception {
        S2C.AuthFailed timed = new S2C.AuthFailed(S2C.AuthFailed.Reason.BANNED, 1_797_000_000_000L);
        assertEquals(timed, Codec.decodeS2C(Codec.encode(timed)));
        assertEquals("{\"t\":\"auth_failed\",\"reason\":\"BANNED\"}",
                Codec.encode(new S2C.AuthFailed(S2C.AuthFailed.Reason.BANNED)), "no end: the frame is as it was");
        assertEquals(new S2C.AuthFailed(S2C.AuthFailed.Reason.BANNED),
                Codec.decodeS2C("{\"t\":\"auth_failed\",\"reason\":\"BANNED\"}"));
        S2C.Closing closing = new S2C.Closing(S2C.Closing.Reason.BANNED, 5L);
        assertEquals(closing, Codec.decodeS2C(Codec.encode(closing)));
        assertEquals(new S2C.Closing(S2C.Closing.Reason.REPLACED),
                Codec.decodeS2C("{\"t\":\"closing\",\"reason\":\"REPLACED\"}"));
    }

    @Test
    void everyMessageRoundTrips() throws Exception {
        for (Class<?> c : C2S.class.getPermittedSubclasses()) {
            C2S m = (C2S) SAMPLES.get(c);
            assertNotNull(m, "no sample for " + c);
            assertEquals(m, Codec.decodeC2S(Codec.encode(m)));
        }
        for (Class<?> c : S2C.class.getPermittedSubclasses()) {
            S2C m = (S2C) SAMPLES.get(c);
            assertNotNull(m, "no sample for " + c);
            assertEquals(m, Codec.decodeS2C(Codec.encode(m)));
        }
    }

    @Test
    void peersRoomMustBe64LowercaseHex() throws Exception {
        assertEquals(new S2C.Peers(ROOM, List.of()), Codec.decodeS2C(Codec.encode(new S2C.Peers(ROOM, List.of()))));
        for (String bad : new String[] {ROOM.toUpperCase(java.util.Locale.ROOT), "a".repeat(63), "g".repeat(64), "",
                "a".repeat(63) + " "}) {
            assertThrows(ProtocolException.class,
                    () -> Codec.decodeS2C(Codec.encode(new S2C.Peers(bad, List.of(PEER)))), bad);
        }
        assertThrows(ProtocolException.class, () -> Codec.decodeS2C("{\"t\":\"peers\",\"list\":[]}"),
                "the room is required");
    }

    @Test
    void peerUpdateNamesItsRoomTooAs64LowercaseHex() throws Exception {
        assertEquals(new S2C.PeerUpdate(ROOM, PEER), Codec.decodeS2C(Codec.encode(new S2C.PeerUpdate(ROOM, PEER))));
        for (String bad : new String[] {ROOM.toUpperCase(java.util.Locale.ROOT), "a".repeat(65), "x".repeat(64), ""}) {
            assertThrows(ProtocolException.class,
                    () -> Codec.decodeS2C(Codec.encode(new S2C.PeerUpdate(bad, PEER))), bad);
        }
        assertThrows(ProtocolException.class, () -> Codec.decodeS2C(
                "{\"t\":\"peer_update\",\"peer\":{\"uuid\":\"" + U1 + "\",\"state\":\"OUT\",\"category\":\"GAME\","
                        + "\"caseColor\":0}}"), "the room is required");
    }

    @Test
    void unknownAppCategoryOfAPeerIsOtherButEverythingElseStaysStrict() throws Exception {
        String peer = "{\"uuid\":\"" + U1 + "\",\"state\":\"OUT\",\"category\":\"VIDEO_CALL\",\"caseColor\":3}";
        S2C.Peer other = new S2C.Peer(U1, PhoneStateWire.OUT, AppCategory.OTHER, 3);
        assertEquals(new S2C.PeerUpdate(ROOM, other),
                Codec.decodeS2C("{\"t\":\"peer_update\",\"serverHash\":\"" + ROOM + "\",\"peer\":" + peer + "}"));
        assertEquals(new S2C.Peers(ROOM, List.of(other)),
                Codec.decodeS2C("{\"t\":\"peers\",\"serverHash\":\"" + ROOM + "\",\"list\":[" + peer + "]}"));

        assertThrows(ProtocolException.class, () -> Codec.decodeS2C("{\"t\":\"peer_update\",\"serverHash\":\"" + ROOM
                + "\",\"peer\":" + peer.replace("\"OUT\"", "\"FLYING\"") + "}"));
        assertThrows(ProtocolException.class, () -> Codec.decodeC2S(
                "{\"t\":\"presence\",\"state\":\"OUT\",\"category\":\"VIDEO_CALL\",\"caseColor\":0}"));
        assertThrows(ProtocolException.class, () -> Codec.decodeS2C("{\"t\":\"peer_update\",\"serverHash\":\"" + ROOM
                + "\",\"peer\":" + peer.replace("\"VIDEO_CALL\"", "5") + "}"));
    }

    @Test
    void typeTagIsSnakeCase() {
        assertEquals("{\"t\":\"contact_request\",\"id\":7,\"name\":\"Steve\"}",
                Codec.encode(new C2S.ContactRequest(7, "Steve")));
        assertEquals("{\"t\":\"auth\"}", Codec.encode(new C2S.Auth()));
    }

    @Test
    void unknownTypeThrows() {
        assertThrows(ProtocolException.class, () -> Codec.decodeC2S("{\"t\":\"nope\"}"));
        assertThrows(ProtocolException.class, () -> Codec.decodeC2S("{\"id\":1}"));
        assertThrows(ProtocolException.class, () -> Codec.decodeC2S("{\"t\":\"ok\",\"re\":1}"));
    }

    @Test
    void notJsonThrows() {
        assertThrows(ProtocolException.class, () -> Codec.decodeC2S("not json"));
        assertThrows(ProtocolException.class, () -> Codec.decodeC2S("[1,2]"));
        assertThrows(ProtocolException.class, () -> Codec.decodeS2C("{\"t\":\"ok\""));
    }

    @Test
    void missingFieldThrows() {
        assertThrows(ProtocolException.class, () -> Codec.decodeC2S("{\"t\":\"contact_request\",\"id\":7}"));
        assertThrows(ProtocolException.class,
                () -> Codec.decodeC2S("{\"t\":\"contact_request\",\"id\":7,\"name\":null}"));
    }

    @Test
    void wrongFieldTypeThrows() {
        assertThrows(ProtocolException.class, () -> Codec.decodeC2S("{\"t\":\"ack\",\"serverMsgId\":5}"));
        assertThrows(ProtocolException.class,
                () -> Codec.decodeC2S("{\"t\":\"contact_request\",\"id\":\"7\",\"name\":\"a\"}"));
        assertThrows(ProtocolException.class,
                () -> Codec.decodeC2S("{\"t\":\"contact_request\",\"id\":7.5,\"name\":\"a\"}"));
        assertThrows(ProtocolException.class,
                () -> Codec.decodeC2S("{\"t\":\"block\",\"id\":1,\"uuid\":\"zzz\"}"));
        assertThrows(ProtocolException.class,
                () -> Codec.decodeS2C("{\"t\":\"error\",\"re\":1,\"code\":\"NOPE\"}"));
    }

    @Test
    void overLimitTextThrows() {
        String ok = "x".repeat(Limits.TEXT_MAX);
        String bad = "x".repeat(Limits.TEXT_MAX + 1);
        assertDecodes(new C2S.Send(U1, "c", ok, null, null));
        assertThrows(ProtocolException.class, () -> Codec.decodeC2S(Codec.encode(new C2S.Send(U1, "c", bad, null, null))));
    }

    @Test
    void overLimitPhotoThrows() throws Exception {
        String ok = Base64.getEncoder().encodeToString(new byte[Limits.PHOTO_MAX_BYTES]);
        String bad = Base64.getEncoder().encodeToString(new byte[Limits.PHOTO_MAX_BYTES + 1]);
        assertDecodes(new C2S.Send(U1, "c", null, ok, null));
        assertThrows(ProtocolException.class, () -> Codec.decodeC2S(Codec.encode(new C2S.Send(U1, "c", null, bad, null))));
        assertThrows(ProtocolException.class,
                () -> Codec.decodeS2C(Codec.encode(new S2C.Message("s", U1, 1L, null, bad, null))));
        assertThrows(ProtocolException.class,
                () -> Codec.decodeC2S(Codec.encode(new C2S.Send(U1, "c", null, "not base64!!", null))));
    }

    @Test
    void overLimitFramesAndFieldsThrow() {
        assertThrows(ProtocolException.class, () -> Codec.decodeC2S(
                "{\"t\":\"ack\",\"serverMsgId\":\"" + "x".repeat(Limits.FRAME_MAX_BYTES) + "\"}"));
        assertThrows(ProtocolException.class,
                () -> Codec.decodeC2S(Codec.encode(new C2S.ContactRequest(1, "x".repeat(17)))));
        assertThrows(ProtocolException.class,
                () -> Codec.decodeC2S(Codec.encode(new C2S.Hello(1, "x".repeat(33), "Steve", null))));
        assertThrows(ProtocolException.class,
                () -> Codec.decodeC2S(Codec.encode(new C2S.Ack("x".repeat(129)))));
        assertThrows(ProtocolException.class, () -> Codec.decodeC2S(Codec.encode(
                new C2S.Presence("x".repeat(65), PhoneStateWire.OUT, AppCategory.OTHER, 0))));
        assertDecodes(new C2S.Presence("x".repeat(64), PhoneStateWire.OUT, AppCategory.OTHER, 0));
        assertThrows(ProtocolException.class, () -> Codec.decodeC2S(Codec.encode(
                new C2S.Report(1, U1, "r".repeat(501), List.of()))));
    }

    @Test
    void reportOver20MessagesThrows() {
        C2S.ReportedMessage rm = new C2S.ReportedMessage(U1, 1L, "t", false);
        assertDecodes(new C2S.Report(1, U1, "r", java.util.Collections.nCopies(20, rm)));
        assertThrows(ProtocolException.class, () -> Codec.decodeC2S(
                Codec.encode(new C2S.Report(1, U1, "r", java.util.Collections.nCopies(21, rm)))));
        assertThrows(ProtocolException.class, () -> Codec.decodeC2S(Codec.encode(
                new C2S.Report(1, U1, "r", List.of(new C2S.ReportedMessage(U1, 1L, "x".repeat(1001), false))))));
    }

    @Test
    void nullablesSurvive() throws Exception {
        assertDecodes(new C2S.Send(U1, "c", null, null, null));
        assertDecodes(new C2S.Hello(4, "0.5.0", "Steve", null));
        assertDecodes(new C2S.Presence(null, PhoneStateWire.AWAY, AppCategory.OTHER, 0));
        assertDecodes2(new S2C.Contacts(List.of(new S2C.Contact(null, "x", ContactState.OUTGOING))));
    }

    @Test
    void numericEdgeCasesThrowProtocolException() {
        for (String id : new String[] {"3000000000", "-3000000000", "1e99999999999", "1E400", "99999999999999999999999"}) {
            assertThrows(ProtocolException.class,
                    () -> Codec.decodeC2S("{\"t\":\"contact_request\",\"id\":" + id + ",\"name\":\"a\"}"), id);
        }
        assertThrows(ProtocolException.class, () -> Codec.decodeC2S(
                "{\"t\":\"presence\",\"state\":\"OUT\",\"category\":\"GAME\",\"caseColor\":4294967296}"));
        assertThrows(ProtocolException.class, () -> Codec.decodeS2C(
                "{\"t\":\"sent\",\"clientMsgId\":\"c\",\"serverMsgId\":\"s\",\"at\":9223372036854775808}"));
        assertThrows(ProtocolException.class, () -> Codec.decodeC2S(
                "{\"t\":\"report\",\"id\":1,\"about\":\"" + U1 + "\",\"reason\":\"r\",\"messages\":"
                        + "[{\"from\":\"" + U1 + "\",\"at\":1e99999999999,\"text\":\"t\",\"hadPhoto\":false}]}"));
    }

    @Test
    void fiveHundredThousandDigitNumberIsRejectedQuickly() {
        String frame = "{\"t\":\"contact_request\",\"id\":" + "9".repeat(500_000) + ",\"name\":\"a\"}";
        assertTimeout(Duration.ofSeconds(1),
                () -> assertThrows(ProtocolException.class, () -> Codec.decodeC2S(frame)));
    }

    @Test
    void lenientJsonIsRejected() {
        assertThrows(ProtocolException.class, () -> Codec.decodeC2S("{'t':'auth'}"));
        assertThrows(ProtocolException.class, () -> Codec.decodeC2S("{t:\"auth\"}"));
        assertThrows(ProtocolException.class, () -> Codec.decodeC2S("{\"t\":\"auth\"} // c"));
        assertThrows(ProtocolException.class, () -> Codec.decodeC2S("/* c */ {\"t\":\"auth\"}"));
        assertThrows(ProtocolException.class, () -> Codec.decodeC2S("{\"t\":\"auth\"}{\"t\":\"auth\"}"));
    }

    private static void assertDecodes(C2S m) {
        try {
            assertEquals(m, Codec.decodeC2S(Codec.encode(m)));
        } catch (ProtocolException e) {
            throw new AssertionError(e);
        }
    }

    private static void assertDecodes2(S2C m) throws ProtocolException {
        assertEquals(m, Codec.decodeS2C(Codec.encode(m)));
    }

    @Test
    void theHandHoldingThePhoneIsOptionalOnTheWireSoOlderClientsAndServersStillDecode() throws Exception {
        String room = "a".repeat(64);
        C2S.Presence old = (C2S.Presence) Codec.decodeC2S(
                "{\"t\":\"presence\",\"serverHash\":null,\"state\":\"OUT\",\"category\":\"OTHER\",\"caseColor\":1}");
        assertFalse(old.mainHand());
        C2S.Presence main = new C2S.Presence(room, PhoneStateWire.OUT, AppCategory.OTHER, 1, true);
        assertEquals(main, Codec.decodeC2S(Codec.encode(main)));
        S2C.Peer peer = new S2C.Peer(U1, PhoneStateWire.OUT, AppCategory.OTHER, 3, true);
        S2C.PeerUpdate update = new S2C.PeerUpdate(room, peer);
        assertEquals(update, Codec.decodeS2C(Codec.encode(update)));
        String withoutHand = Codec.encode(new S2C.PeerUpdate(room, new S2C.Peer(U1, PhoneStateWire.OUT,
                AppCategory.OTHER, 3))).replace(",\"mainHand\":false", "");
        assertFalse(withoutHand.contains("mainHand"), withoutHand);
        assertFalse(((S2C.PeerUpdate) Codec.decodeS2C(withoutHand)).peer().mainHand());
    }

    @Test
    void groupAndVideoFieldsAreOptionalBothWays() throws Exception {
        C2S.Send grouped = new C2S.Send(U1, "c", "hi", null, null, U1, null);
        assertEquals(grouped, Codec.decodeC2S(Codec.encode(grouped)));
        C2S.Send video = new C2S.Send(U1, "c", null, null, null, null, "blob-1");
        assertEquals(video, Codec.decodeC2S(Codec.encode(video)));
        assertEquals(new C2S.Send(U1, "c", "hi", null, null),
                Codec.decodeC2S("{\"t\":\"send\",\"to\":\"" + U1 + "\",\"clientMsgId\":\"c\",\"text\":\"hi\"}"));
        S2C.Message message = new S2C.Message("s", U1, 1L, null, null, null, U1, "1");
        assertEquals(message, Codec.decodeS2C(Codec.encode(message)));
        assertThrows(ProtocolException.class, () -> Codec.decodeC2S(Codec.encode(new C2S.BlobPart("b", 2, 2, "AA"))));
        assertThrows(ProtocolException.class, () -> Codec.decodeC2S(Codec.encode(new C2S.BlobPart("b b", 0, 1, "AA"))));
        assertThrows(ProtocolException.class,
                () -> Codec.decodeC2S(Codec.encode(new C2S.GroupCreate(1, " padded", List.of(U1)))));
        assertThrows(ProtocolException.class,
                () -> Codec.decodeC2S(Codec.encode(new C2S.GroupCreate(1, "x".repeat(33), List.of(U1)))));
        assertThrows(ProtocolException.class,
                () -> Codec.decodeC2S(Codec.encode(new C2S.GroupCreate(1, "Twice", List.of(U1, U1)))));
    }
}
