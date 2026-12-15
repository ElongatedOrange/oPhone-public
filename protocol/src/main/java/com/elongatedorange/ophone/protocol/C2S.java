package com.elongatedorange.ophone.protocol;

import java.util.List;
import java.util.UUID;

public sealed interface C2S {
    record Hello(int protocol, String modVersion, String username, String token) implements C2S {}
    record Auth() implements C2S {}
    record ContactRequest(int id, String name) implements C2S {}
    record ContactAccept(int id, UUID uuid) implements C2S {}
    record ContactDecline(int id, UUID uuid) implements C2S {}
    record ContactRemove(int id, UUID uuid) implements C2S {}
    record Block(int id, UUID uuid) implements C2S {}
    record Unblock(int id, UUID uuid) implements C2S {}
    record Send(UUID to, String clientMsgId, String text, String photoBase64, String card, UUID group, String video,
            String sealed, MessageHint hint, Integer liveMinutes, List<WrappedKey> keys) implements C2S {
        public Send(UUID to, String clientMsgId, String text, String photoBase64, String card, UUID group,
                String video) {
            this(to, clientMsgId, text, photoBase64, card, group, video, null, null, null, null);
        }

        public Send(UUID to, String clientMsgId, String text, String photoBase64, String card) {
            this(to, clientMsgId, text, photoBase64, card, null, null);
        }

        public static Send sealed(UUID to, String clientMsgId, String sealed, MessageHint hint, Integer liveMinutes,
                String video) {
            return new Send(to, clientMsgId, null, null, null, null, video, sealed, hint, liveMinutes, null);
        }

        public static Send sealedToGroup(UUID group, String clientMsgId, String sealed, MessageHint hint,
                List<WrappedKey> keys, String video) {
            return new Send(group, clientMsgId, null, null, null, group, video, sealed, hint, null, keys);
        }
    }

    record WrappedKey(UUID to, String key) {}

    record KeyPublish(String sealKey, String signKey, String sealKeySignature) implements C2S {}

    record KeysGet(List<UUID> of) implements C2S {}

    record BlobPart(String blobId, int index, int total, String chunk) implements C2S {}

    record ContactCancel(int id, String name) implements C2S {}

    record GroupCreate(int id, String title, List<UUID> members) implements C2S {}

    record GroupAdd(int id, UUID group, UUID who) implements C2S {}

    record GroupLeave(int id, UUID group) implements C2S {}

    record GroupRename(int id, UUID group, String title) implements C2S {}
    record Ack(String serverMsgId) implements C2S {}
    record Report(int id, UUID about, String reason, List<ReportedMessage> messages) implements C2S {}
    record Presence(String serverHash, PhoneStateWire state, AppCategory category, int caseColor, boolean mainHand)
            implements C2S {
        public Presence(String serverHash, PhoneStateWire state, AppCategory category, int caseColor) {
            this(serverHash, state, category, caseColor, false);
        }
    }
    record DeleteAccount(int id) implements C2S {}
    record CallStart(int id, List<UUID> to, boolean video) implements C2S {}
    record CallInvite(int id, String callId, UUID who) implements C2S {}
    record CallAnswer(String callId, boolean accept) implements C2S {}
    record CallLeave(String callId) implements C2S {}
    record CallJoin(String callId) implements C2S {}
    record CallSignal(String callId, UUID to, SignalKind kind, String data, String proof) implements C2S {
        public CallSignal(String callId, UUID to, SignalKind kind, String data) {
            this(callId, to, kind, data, null);
        }
    }
    record CallMedia(String callId, boolean micOn, boolean cameraOn) implements C2S {}
    record ReportCall(int id, UUID about, String reason, long startedAt, int durationSeconds, boolean video)
            implements C2S {}
    record LiveUpdate(int x, int y, int z, String dimension, String serverHash, String label, UUID to,
            String sealed) implements C2S {
        public LiveUpdate(int x, int y, int z, String dimension, String serverHash, String label) {
            this(x, y, z, dimension, serverHash, label, null, null);
        }

        public static LiveUpdate sealed(UUID to, String sealed) {
            return new LiveUpdate(0, 0, 0, null, null, null, to, sealed);
        }
    }
    record LiveStop(int id, UUID to) implements C2S {}
    record ScoreSubmit(int id, Game game, int score, int seconds) implements C2S {}
    record ScoresGet(int id, Game game, S2C.Board board) implements C2S {}
    record BoardVisibility(int id, boolean global) implements C2S {}
    record ReportScore(int id, UUID about, Game game, int score, String reason) implements C2S {}
    record OgConsent(int id) implements C2S {}
    record OgUploadStart(int id, OgKind kind, int bytes, int thumbBytes) implements C2S {}
    record OgPublish(int id, String uploadId, String caption, String overlay, String music, int musicStartMillis,
            int musicVolume, int soundVolume, int durationMillis) implements C2S {}
    record OgDelete(int id, String postId) implements C2S {}
    record OgFeed(int id, OgKind kind, OgScope scope, String cursor) implements C2S {}
    record OgProfileGet(int id, UUID who, String cursor) implements C2S {}
    record OgPostGet(int id, String postId) implements C2S {}
    record OgLike(int id, String postId, boolean on) implements C2S {}
    record OgCommentsGet(int id, String postId, String cursor) implements C2S {}
    record OgCommentAdd(int id, String postId, String parent, String body) implements C2S {}
    record OgCommentDelete(int id, String commentId) implements C2S {}
    record OgCommentLike(int id, String commentId, boolean on) implements C2S {}
    record OgFollow(int id, UUID who, boolean on) implements C2S {}
    record OgBio(int id, String bio) implements C2S {}
    record OgActivityGet(int id, String cursor) implements C2S {}
    record OgActivitySeen(int id) implements C2S {}
    record OgSeen(int id, List<String> seen, List<String> finished) implements C2S {}
    record OgShared(int id, String postId) implements C2S {}
    record OgReport(int id, String postId, String commentId, String reason) implements C2S {}
    record ReportedMessage(UUID from, long at, String text, boolean hadPhoto) {}
}
