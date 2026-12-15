package com.elongatedorange.ophone.core.call;

import com.elongatedorange.ophone.protocol.EndReason;
import java.util.List;
import java.util.Map;
import java.util.UUID;

public record CallView(String callId, boolean incoming, boolean videoAllowed, List<Participant> others,
                       List<UUID> ringing, Map<UUID, String> ringingNames, long startedAtMillis,
                       int secondsLeftOrMinus1, EndReason endedOrNull, boolean verified, boolean notVerifiable,
                       boolean unencrypted, boolean codeChanged) {
    public record Participant(UUID uuid, String name, boolean micOn, boolean cameraOn, boolean attached,
                              PeerLink.State link) {}

    public CallView(String callId, boolean incoming, boolean videoAllowed, List<Participant> others,
                    List<UUID> ringing, Map<UUID, String> ringingNames, long startedAtMillis,
                    int secondsLeftOrMinus1, EndReason endedOrNull) {
        this(callId, incoming, videoAllowed, others, ringing, ringingNames, startedAtMillis, secondsLeftOrMinus1,
                endedOrNull, false, false);
    }

    public CallView(String callId, boolean incoming, boolean videoAllowed, List<Participant> others,
                    List<UUID> ringing, Map<UUID, String> ringingNames, long startedAtMillis,
                    int secondsLeftOrMinus1, EndReason endedOrNull, boolean verified, boolean notVerifiable) {
        this(callId, incoming, videoAllowed, others, ringing, ringingNames, startedAtMillis,
                secondsLeftOrMinus1, endedOrNull, verified, notVerifiable, false, false);
    }

    public CallView {
        others = List.copyOf(others);
        ringing = List.copyOf(ringing);
        ringingNames = Map.copyOf(ringingNames);
    }
}
