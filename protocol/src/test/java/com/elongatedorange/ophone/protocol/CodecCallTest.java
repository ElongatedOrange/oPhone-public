package com.elongatedorange.ophone.protocol;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class CodecCallTest {
    private static final UUID U1 = UUID.fromString("11111111-2222-3333-4444-555555555555");
    private static final UUID U2 = UUID.fromString("aaaaaaaa-bbbb-cccc-dddd-eeeeeeeeeeee");
    private static final UUID U3 = UUID.fromString("bbbbbbbb-bbbb-cccc-dddd-eeeeeeeeeeee");
    private static final UUID U4 = UUID.fromString("cccccccc-bbbb-cccc-dddd-eeeeeeeeeeee");
    private static final UUID U5 = UUID.fromString("dddddddd-bbbb-cccc-dddd-eeeeeeeeeeee");
    private static final S2C.CallMember M1 = new S2C.CallMember(U1, "Steve", true, false, true);
    private static final S2C.CallMember M2 = new S2C.CallMember(U2, "Alex", false, true, false);

    private static List<UUID> uuids(int n) {
        List<UUID> out = new ArrayList<>();
        for (int i = 0; i < n; i++) {
            out.add(new UUID(0x1234L, i + 1));
        }
        return out;
    }

    private static void roundTrip(C2S m) throws Exception {
        assertEquals(m, Codec.decodeC2S(Codec.encode(m)));
    }

    private static void roundTrip(S2C m) throws Exception {
        assertEquals(m, Codec.decodeS2C(Codec.encode(m)));
    }

    @Test
    void c2sCallMessagesRoundTrip() throws Exception {
        roundTrip(new C2S.CallStart(1, List.of(U1, U2, U3), true));
        roundTrip(new C2S.CallInvite(2, "call_1-A", U1));
        roundTrip(new C2S.CallAnswer("c1", true));
        roundTrip(new C2S.CallLeave("c1"));
        for (SignalKind k : SignalKind.values()) {
            roundTrip(new C2S.CallSignal("c1", U1, k, "v=0\r\n\"x\""));
        }
        roundTrip(new C2S.CallMedia("c1", true, false));
        roundTrip(new C2S.ReportCall(3, U1, "abuse", 1234567890123L, 61, true));
    }

    @Test
    void s2cCallMessagesRoundTrip() throws Exception {
        roundTrip(new S2C.CallStarted(1, "c1"));
        roundTrip(new S2C.CallIncoming("c1", U1, true, List.of(M1, M2)));
        roundTrip(new S2C.CallState("c1", false, List.of(M1, M2), List.of(U3, U4, U5), 99L, 600));
        roundTrip(new S2C.CallState("c1", true, List.of(), List.of(), 0L, 0));
        roundTrip(new S2C.CallRelay("c1", List.of("turn:t.example:3478?transport=udp", "turns:t.example:5349"),
                "user", "cred", 3600));
        for (SignalKind k : SignalKind.values()) {
            roundTrip(new S2C.CallSignal("c1", U1, k, "data"));
        }
        roundTrip(new S2C.CallEnding("c1", 30));
        for (EndReason r : EndReason.values()) {
            roundTrip(new S2C.CallEnded("c1", r));
        }
    }

    @Test
    void callStartTargets() throws Exception {
        assertThrows(ProtocolException.class, () -> Codec.decodeC2S(Codec.encode(new C2S.CallStart(1, List.of(), false))));
        roundTrip(new C2S.CallStart(1, uuids(Limits.CALL_MAX_MEMBERS - 1), false));
        assertThrows(ProtocolException.class,
                () -> Codec.decodeC2S(Codec.encode(new C2S.CallStart(1, uuids(Limits.CALL_MAX_MEMBERS), false))));
        assertThrows(ProtocolException.class,
                () -> Codec.decodeC2S(Codec.encode(new C2S.CallStart(1, List.of(U1, U2, U1), false))));
    }

    @Test
    void callIdShape() throws Exception {
        for (String bad : new String[] {"", "x".repeat(65), "a b", "a.b", "a/b", "café", "a\n", "a:b"}) {
            assertThrows(ProtocolException.class, () -> Codec.decodeC2S(Codec.encode(new C2S.CallLeave(bad))), bad);
            assertThrows(ProtocolException.class, () -> Codec.decodeS2C(Codec.encode(new S2C.CallEnding(bad, 1))), bad);
        }
        roundTrip(new C2S.CallLeave("x".repeat(64)));
    }

    @Test
    void signalDataLimitsDependOnKind() throws Exception {
        roundTrip(new C2S.CallSignal("c", U1, SignalKind.OFFER, "x".repeat(Limits.SDP_MAX)));
        roundTrip(new C2S.CallSignal("c", U1, SignalKind.ANSWER, "x".repeat(Limits.SDP_MAX)));
        roundTrip(new C2S.CallSignal("c", U1, SignalKind.CANDIDATE, "x".repeat(Limits.CANDIDATE_MAX)));
        assertThrows(ProtocolException.class, () -> Codec.decodeC2S(
                Codec.encode(new C2S.CallSignal("c", U1, SignalKind.OFFER, "x".repeat(Limits.SDP_MAX + 1)))));
        assertThrows(ProtocolException.class, () -> Codec.decodeC2S(
                Codec.encode(new C2S.CallSignal("c", U1, SignalKind.ANSWER, "x".repeat(Limits.SDP_MAX + 1)))));
        assertThrows(ProtocolException.class, () -> Codec.decodeC2S(
                Codec.encode(new C2S.CallSignal("c", U1, SignalKind.CANDIDATE, "x".repeat(Limits.CANDIDATE_MAX + 1)))));
        assertThrows(ProtocolException.class, () -> Codec.decodeS2C(
                Codec.encode(new S2C.CallSignal("c", U1, SignalKind.CANDIDATE, "x".repeat(Limits.CANDIDATE_MAX + 1)))));
    }

    @Test
    void unknownEnumsAreRefusedExceptEndReason() throws Exception {
        assertThrows(ProtocolException.class, () -> Codec.decodeC2S(
                "{\"t\":\"call_signal\",\"callId\":\"c\",\"to\":\"" + U1 + "\",\"kind\":\"PRANSWER\",\"data\":\"x\"}"));
        assertThrows(ProtocolException.class, () -> Codec.decodeS2C(
                "{\"t\":\"call_signal\",\"callId\":\"c\",\"from\":\"" + U1 + "\",\"kind\":\"NOPE\",\"data\":\"x\"}"));
        assertEquals(new S2C.CallEnded("c", EndReason.HUNG_UP),
                Codec.decodeS2C("{\"t\":\"call_ended\",\"callId\":\"c\",\"reason\":\"SOMETHING_NEW\"}"));
    }

    @Test
    void reportCallLimits() throws Exception {
        roundTrip(new C2S.ReportCall(1, U1, "x".repeat(Limits.REPORT_REASON_MAX), 0L, 0, false));
        assertThrows(ProtocolException.class, () -> Codec.decodeC2S(Codec.encode(
                new C2S.ReportCall(1, U1, "x".repeat(Limits.REPORT_REASON_MAX + 1), 0L, 0, false))));
        assertThrows(ProtocolException.class,
                () -> Codec.decodeC2S(Codec.encode(new C2S.ReportCall(1, U1, "r", 0L, -1, false))));
    }

    @Test
    void stateAndRelayLimits() throws Exception {
        int max = Limits.CALL_MAX_MEMBERS;
        List<S2C.CallMember> over = new ArrayList<>();
        for (int i = 0; i <= max; i++) {
            over.add(new S2C.CallMember(UUID.randomUUID(), "P" + i, false, false, true));
        }
        List<S2C.CallMember> full = over.subList(0, max);
        roundTrip(new S2C.CallState("c", true, full, uuids(max - 1), 1L, 1));
        assertThrows(ProtocolException.class,
                () -> Codec.decodeS2C(Codec.encode(new S2C.CallState("c", true, over, List.of(), 1L, 1))));
        assertThrows(ProtocolException.class, () -> Codec.decodeS2C(
                Codec.encode(new S2C.CallState("c", true, List.of(M1), uuids(max), 1L, 1))));
        assertThrows(ProtocolException.class, () -> Codec.decodeS2C(Codec.encode(new S2C.CallIncoming("c", U1, false, over))));
        roundTrip(new S2C.CallLive("c", false, full));
        assertThrows(ProtocolException.class, () -> Codec.decodeS2C(Codec.encode(new S2C.CallLive("c", false, over))));
        assertThrows(ProtocolException.class, () -> Codec.decodeS2C(Codec.encode(new S2C.CallIncoming("c", U1, false,
                List.of(new S2C.CallMember(U1, "x".repeat(Limits.NAME_MAX + 1), false, false, false))))));
        String u = "turn:t.example";
        assertThrows(ProtocolException.class, () -> Codec.decodeS2C(
                Codec.encode(new S2C.CallRelay("c", List.of(u, u, u, u, u), "a", "b", 1))));
        assertThrows(ProtocolException.class, () -> Codec.decodeS2C(
                Codec.encode(new S2C.CallRelay("c", List.of("x".repeat(257)), "a", "b", 1))));
        assertThrows(ProtocolException.class, () -> Codec.decodeS2C(
                Codec.encode(new S2C.CallRelay("c", List.of(u), "a".repeat(257), "b", 1))));
        assertThrows(ProtocolException.class, () -> Codec.decodeS2C(
                Codec.encode(new S2C.CallRelay("c", List.of(u), "a", "b".repeat(257), 1))));
        roundTrip(new S2C.CallRelay("c", List.of(u, u, u, u), "a".repeat(256), "b".repeat(256), 1));
    }

    @Test
    void incomingCarriesTheOthersBeingRung() throws Exception {
        S2C.CallInvitee carol = new S2C.CallInvitee(U3, "Carol");
        S2C.CallInvitee dave = new S2C.CallInvitee(U4, "Dave");
        roundTrip(new S2C.CallIncoming("c1", U1, true, List.of(M1), List.of(carol, dave)));
        roundTrip(new S2C.CallIncoming("c1", U1, false, List.of(M1), List.of()));
        S2C.CallIncoming old = (S2C.CallIncoming) Codec.decodeS2C("{\"t\":\"call_incoming\",\"callId\":\"c1\",\"from\":\""
                + U1 + "\",\"video\":false,\"members\":[]}");
        assertEquals(new S2C.CallIncoming("c1", U1, false, List.of(), null), old);
        assertEquals(old, new S2C.CallIncoming("c1", U1, false, List.of()));
        assertEquals(false, Codec.encode(old).contains("ringing"));
        List<S2C.CallInvitee> others = new ArrayList<>();
        for (UUID u : uuids(Limits.CALL_MAX_MEMBERS - 1)) {
            others.add(new S2C.CallInvitee(u, "P"));
        }
        roundTrip(new S2C.CallIncoming("c", U1, false, List.of(M1), others.subList(0, Limits.CALL_MAX_MEMBERS - 2)));
        assertThrows(ProtocolException.class, () -> Codec.decodeS2C(Codec.encode(new S2C.CallIncoming("c", U1, false,
                List.of(M1), others))));
        assertThrows(ProtocolException.class, () -> Codec.decodeS2C(Codec.encode(new S2C.CallIncoming("c", U1, false,
                List.of(M1), List.of(new S2C.CallInvitee(U3, "x".repeat(Limits.NAME_MAX + 1)))))));
        String head = "{\"t\":\"call_incoming\",\"callId\":\"c\",\"from\":\"" + U1 + "\",\"video\":false,\"members\":[],";
        assertThrows(ProtocolException.class, () -> Codec.decodeS2C(head + "\"ringing\":[{\"uuid\":\"" + U3 + "\"}]}"));
        assertThrows(ProtocolException.class, () -> Codec.decodeS2C(head + "\"ringing\":[{\"uuid\":\"nope\",\"name\":\"C\"}]}"));
        assertThrows(ProtocolException.class, () -> Codec.decodeS2C(head + "\"ringing\":[\"" + U3 + "\"]}"));
        assertThrows(ProtocolException.class, () -> Codec.decodeS2C(head + "\"ringing\":\"x\"}"));
    }

    @Test
    void newErrorCodesAndVersion() throws Exception {
        roundTrip(new S2C.Error(1, ErrorCode.BUSY));
        roundTrip(new S2C.Error(1, ErrorCode.UNAVAILABLE));
    }
}
