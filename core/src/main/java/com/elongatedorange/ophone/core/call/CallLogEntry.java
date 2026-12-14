package com.elongatedorange.ophone.core.call;

import java.util.List;
import java.util.UUID;

public record CallLogEntry(List<UUID> peers, List<String> names, boolean incoming, Outcome outcome,
                           long at, int durationSeconds, boolean video) {
    public enum Outcome { ANSWERED, MISSED, NO_ANSWER, DECLINED }

    public CallLogEntry {
        peers = List.copyOf(peers);
        names = List.copyOf(names);
        durationSeconds = Math.max(0, durationSeconds);
    }
}
