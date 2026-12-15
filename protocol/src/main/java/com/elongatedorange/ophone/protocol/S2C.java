package com.elongatedorange.ophone.protocol;

import java.util.List;
import java.util.UUID;

public sealed interface S2C {
    record Challenge(String serverId) implements S2C {}
    record UpdateRequired(String minModVersion) implements S2C {}
    record AuthFailed(Reason reason, Long until) implements S2C {
        public AuthFailed(Reason reason) {
            this(reason, null);
        }

        public enum Reason { NOT_VERIFIED, BANNED }
    }
    record Welcome(UUID uuid, String name, String token) implements S2C {}
    record Ok(int re) implements S2C {}
    record Error(int re, ErrorCode code) implements S2C {}
    record Contacts(List<Contact> list) implements S2C {}
    record Blocked(List<Contact> list) implements S2C {}
    record Sent(String clientMsgId, String serverMsgId, long at, List<UUID> skipped) implements S2C {
        public Sent(String clientMsgId, String serverMsgId, long at) {
            this(clientMsgId, serverMsgId, at, null);
        }
    }
    record SendFailed(String clientMsgId, ErrorCode code) implements S2C {}
    record Message(String serverMsgId, UUID from, long at, String text, String photoBase64, String card, UUID group,
            String video, String sealed, MessageHint hint, Integer liveMinutes, String key, String sealId)
            implements S2C {
        public Message(String serverMsgId, UUID from, long at, String text, String photoBase64, String card,
                UUID group, String video, String sealed, MessageHint hint, Integer liveMinutes, String key) {
            this(serverMsgId, from, at, text, photoBase64, card, group, video, sealed, hint, liveMinutes, key,
                    null);
        }

        public Message(String serverMsgId, UUID from, long at, String text, String photoBase64, String card,
                UUID group, String video) {
            this(serverMsgId, from, at, text, photoBase64, card, group, video, null, null, null, null);
        }

        public Message withSealId(String id) {
            return new Message(serverMsgId, from, at, text, photoBase64, card, group, video, sealed, hint,
                    liveMinutes, key, id);
        }

        public Message(String serverMsgId, UUID from, long at, String text, String photoBase64, String card) {
            this(serverMsgId, from, at, text, photoBase64, card, null, null);
        }

        public static Message sealed(String serverMsgId, UUID from, long at, UUID group, String video, String sealed,
                MessageHint hint, Integer liveMinutes, String key) {
            return new Message(serverMsgId, from, at, null, null, null, group, video, sealed, hint, liveMinutes,
                    key);
        }
    }

    record Keys(List<AccountKey> list) implements S2C {}

    record AccountKey(UUID uuid, String sealKey, String signKey, String sealKeySignature) {
        public static AccountKey none(UUID uuid) {
            return new AccountKey(uuid, null, null, null);
        }

        public boolean present() {
            return sealKey != null;
        }
    }

    record BlobPart(String blobId, int index, int total, String chunk) implements S2C {}

    record Groups(List<Group> list) implements S2C {}

    record GroupMade(int re, UUID group) implements S2C {}

    record Group(UUID id, String title, UUID owner, List<GroupMember> members) {}

    record GroupMember(UUID uuid, String name) {}
    record Peers(String serverHash, List<Peer> list) implements S2C {}
    record PeerUpdate(String serverHash, Peer peer) implements S2C {}
    record Closing(Reason reason, Long until) implements S2C {
        public Closing(Reason reason) {
            this(reason, null);
        }

        public enum Reason { REPLACED, DELETED, BANNED }
    }
    record CallStarted(int re, String callId) implements S2C {}
    record CallIncoming(String callId, UUID from, boolean video, List<CallMember> members, List<CallInvitee> ringing)
            implements S2C {
        public CallIncoming(String callId, UUID from, boolean video, List<CallMember> members) {
            this(callId, from, video, members, null);
        }
    }
    record CallState(String callId, boolean videoAllowed, List<CallMember> members, List<UUID> ringing,
            long startedAt, int maxSeconds) implements S2C {}
    record CallRelay(String callId, List<String> urls, String username, String credential, int ttlSeconds)
            implements S2C {}
    record CallSignal(String callId, UUID from, SignalKind kind, String data, String proof) implements S2C {
        public CallSignal(String callId, UUID from, SignalKind kind, String data) {
            this(callId, from, kind, data, null);
        }
    }
    record CallEnding(String callId, int secondsLeft) implements S2C {}
    record CallEnded(String callId, EndReason reason) implements S2C {}
    record CallLive(String callId, boolean video, List<CallMember> members) implements S2C {}
    record ContactStatus(UUID uuid, Availability status) implements S2C {}
    record LiveLocation(UUID from, int x, int y, int z, String dimension, String serverHash, String label, long at,
            String sealed) implements S2C {
        public LiveLocation(UUID from, int x, int y, int z, String dimension, String serverHash, String label,
                long at) {
            this(from, x, y, z, dimension, serverHash, label, at, null);
        }

        public static LiveLocation sealed(UUID from, long at, String sealed) {
            return new LiveLocation(from, 0, 0, 0, null, null, null, at, sealed);
        }
    }
    record LiveEnded(UUID peer, boolean outgoing) implements S2C {}
    record Scores(int re, Game game, Board board, List<ScoreRow> rows, int myRank, int myBest, boolean listed)
            implements S2C {}
    record ScoreRow(int rank, UUID uuid, String name, int score) {}
    record OgUpload(int re, String uploadId) implements S2C {}
    record OgPublished(int re, String postId) implements S2C {}
    record OgPosts(int re, List<OgPost> posts, String next) implements S2C {}
    record OgProfile(int re, OgUser user, List<OgPost> posts, String next) implements S2C {}
    record OgCommentList(int re, String postId, List<OgComment> comments, String next) implements S2C {}
    record OgCommented(int re, OgComment comment) implements S2C {}
    record OgActivity(int re, List<OgEvent> events, String next, int unread) implements S2C {}
    record OgNotice(OgEvent event, int unread) implements S2C {}
    record OgState(boolean consented, int unread) implements S2C {}
    record OgPost(String id, UUID author, String authorName, OgKind kind, long at, String caption, String overlay,
            String music, int musicStartMillis, int musicVolume, int soundVolume, int durationMillis, int bytes,
            int likes, int comments, boolean liked, boolean hidden) {}
    record OgUser(UUID uuid, String name, String bio, int posts, int followers, int following, boolean followed) {}
    record OgComment(String id, String postId, UUID author, String authorName, String parent, UUID replyTo,
            String replyToName, long at, String body, int likes, boolean liked) {}
    record OgEvent(long seq, OgEventKind kind, UUID actor, String actorName, String postId, String commentId,
            String snippet, long at) {}
    enum Board { GLOBAL, CONTACTS }
    record CallMember(UUID uuid, String name, boolean micOn, boolean cameraOn, boolean attached) {}
    record CallInvitee(UUID uuid, String name) {}
    record Contact(UUID uuid, String name, ContactState state) {}
    record Peer(UUID uuid, PhoneStateWire state, AppCategory category, int caseColor, boolean mainHand) {
        public Peer(UUID uuid, PhoneStateWire state, AppCategory category, int caseColor) {
            this(uuid, state, category, caseColor, false);
        }
    }
}
