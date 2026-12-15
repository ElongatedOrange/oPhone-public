package com.elongatedorange.ophone.core.online;

import com.elongatedorange.ophone.protocol.C2S;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

final class OgSeenBatch {
    static final long FLUSH_MS = 5_000;
    static final int FLUSH_AT = 20;

    private final Set<String> seen = new LinkedHashSet<>();
    private final Set<String> finished = new LinkedHashSet<>();
    private final Set<String> toldSeen = new HashSet<>();
    private final Set<String> toldFinished = new HashSet<>();
    private long since;

    void add(String postId, boolean wasFinished, long now) {
        boolean fresh = wasFinished ? toldFinished.add(postId) : toldSeen.add(postId);
        if (!fresh) {
            return;
        }
        if (waiting() == 0) {
            since = now;
        }
        (wasFinished ? finished : seen).add(postId);
    }

    boolean due(long now) {
        return waiting() >= FLUSH_AT || waiting() > 0 && now - since >= FLUSH_MS;
    }

    C2S.OgSeen take(int id) {
        C2S.OgSeen message = new C2S.OgSeen(id, List.copyOf(seen), List.copyOf(finished));
        seen.clear();
        finished.clear();
        return message;
    }

    void clear() {
        seen.clear();
        finished.clear();
        toldSeen.clear();
        toldFinished.clear();
    }

    private int waiting() {
        return seen.size() + finished.size();
    }
}
