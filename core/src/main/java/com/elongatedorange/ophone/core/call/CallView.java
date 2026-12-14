package com.elongatedorange.ophone.core.call;

import com.elongatedorange.ophone.protocol.EndReason;
import java.util.List;
import java.util.Map;
import java.util.UUID;

public record CallView(String callId, boolean incoming, boolean videoAllowed, List<Participant> others,
                       List<UUID> ringing, Map<UUID, String> ringingNames, long startedAtMillis,
                       int secondsLeftOrMinus1, EndReason endedOrNull) {
    public record Participant(UUID uuid, String name, boolean micOn, boolean cameraOn, boolean attached,
                              PeerLink.State link) {}

    public CallView {
        others = List.copyOf(others);
        ringing = List.copyOf(ringing);
        ringingNames = Map.copyOf(ringingNames);
    }
}
