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
    record Send(UUID to, String clientMsgId, String text, String photoBase64, String card, UUID group, String video)
            implements C2S {
        public Send(UUID to, String clientMsgId, String text, String photoBase64, String card) {
            this(to, clientMsgId, text, photoBase64, card, null, null);
        }
    }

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
    record CallSignal(String callId, UUID to, SignalKind kind, String data) implements C2S {}
    record CallMedia(String callId, boolean micOn, boolean cameraOn) implements C2S {}
    record ReportCall(int id, UUID about, String reason, long startedAt, int durationSeconds, boolean video)
            implements C2S {}
    record LiveUpdate(int x, int y, int z, String dimension, String serverHash, String label) implements C2S {}
    record LiveStop(int id, UUID to) implements C2S {}
    record ScoreSubmit(int id, Game game, int score, int seconds) implements C2S {}
    record ScoresGet(int id, Game game, S2C.Board board) implements C2S {}
    record BoardVisibility(int id, boolean global) implements C2S {}
    record ReportScore(int id, UUID about, Game game, int score, String reason) implements C2S {}
    record ReportedMessage(UUID from, long at, String text, boolean hadPhoto) {}
}
