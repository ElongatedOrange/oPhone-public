package com.elongatedorange.ophone.core.online;

import com.elongatedorange.ophone.protocol.ErrorCode;
import com.elongatedorange.ophone.protocol.S2C;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;
import java.util.function.LongSupplier;

final class OgRequests {
    static final long ANSWER_TIMEOUT_MS = 30_000;

    private record Waiting(long sentAt, Consumer<S2C> answered, Consumer<ErrorCode> failed) {}

    private final LongSupplier nowMillis;
    private final Map<Integer, Waiting> waiting = new LinkedHashMap<>();

    OgRequests(LongSupplier nowMillis) {
        this.nowMillis = nowMillis;
    }

    void await(int id, Consumer<S2C> answered, Consumer<ErrorCode> failed) {
        waiting.put(id, new Waiting(nowMillis.getAsLong(), answered, failed));
    }

    boolean waitsFor(int id) {
        return waiting.containsKey(id);
    }

    void answered(int re, S2C answer) {
        Waiting w = waiting.remove(re);
        if (w != null) {
            w.answered().accept(answer);
        }
    }

    void failed(int re, ErrorCode code) {
        Waiting w = waiting.remove(re);
        if (w != null) {
            w.failed().accept(code);
        }
    }

    void expire(ErrorCode code) {
        long now = nowMillis.getAsLong();
        List<Integer> late = new ArrayList<>();
        for (Map.Entry<Integer, Waiting> e : waiting.entrySet()) {
            if (now - e.getValue().sentAt() >= ANSWER_TIMEOUT_MS) {
                late.add(e.getKey());
            }
        }
        for (int id : late) {
            failed(id, code);
        }
    }

    void failAll(ErrorCode code) {
        for (int id : List.copyOf(waiting.keySet())) {
            failed(id, code);
        }
    }
}
