package com.elongatedorange.ophone.core.os;

import java.util.UUID;

public record Notification(String appId, String title, String body, long epochMillis, String target) {
    public static final String THREAD_PREFIX = "thread:";
    public static final String CALL_PREFIX = "call:";

    public Notification(String appId, String title, String body, long epochMillis) {
        this(appId, title, body, epochMillis, null);
    }

    public static String thread(UUID peer) {
        return peer == null ? null : THREAD_PREFIX + peer;
    }

    public static String call(String callId) {
        return callId == null ? null : CALL_PREFIX + callId;
    }

    public static UUID threadPeer(String target) {
        if (target == null || !target.startsWith(THREAD_PREFIX)) return null;
        try {
            return UUID.fromString(target.substring(THREAD_PREFIX.length()));
        } catch (IllegalArgumentException e) {
            return null;
        }
    }

    public static String callId(String target) {
        return target == null || !target.startsWith(CALL_PREFIX) || target.length() == CALL_PREFIX.length()
                ? null : target.substring(CALL_PREFIX.length());
    }
}
