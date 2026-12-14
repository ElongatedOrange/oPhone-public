package com.elongatedorange.ophone.core.os;

import java.util.HashSet;
import java.util.Set;

public final class DistinctFailures {
    public static final int LIMIT = 32;

    private final Set<String> seen = new HashSet<>();

    public boolean firstTime(Throwable failure) {
        if (seen.size() >= LIMIT) return false;
        return seen.add(key(failure));
    }

    public boolean full() {
        return seen.size() >= LIMIT;
    }

    static String key(Throwable failure) {
        StringBuilder key = new StringBuilder();
        Set<Throwable> visited = new HashSet<>();
        for (Throwable t = failure; t != null && visited.add(t); t = t.getCause()) {
            key.append(t.getClass().getName());
            StackTraceElement[] trace = t.getStackTrace();
            if (trace.length > 0) key.append('@').append(trace[0]);
            key.append(';');
        }
        return key.toString();
    }
}
