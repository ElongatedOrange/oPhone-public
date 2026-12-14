package com.elongatedorange.ophone.mod.devcheck;

import com.elongatedorange.ophone.core.call.MediaEngine;
import com.elongatedorange.ophone.mod.OPhoneClient;
import com.elongatedorange.ophone.mod.call.CallMedia;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;

final class EngineProbe {
    private EngineProbe() {}

    static MediaEngine engine() {
        try {
            Field f = OPhoneClient.class.getDeclaredField("callMedia");
            f.setAccessible(true);
            return ((CallMedia) f.get(null)).engine();
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException(e);
        }
    }

    static List<Object> links(MediaEngine engine) throws Exception {
        Field linksField = engine.getClass().getDeclaredField("links");
        linksField.setAccessible(true);
        Method post = engine.getClass().getDeclaredMethod("post", Runnable.class);
        post.setAccessible(true);
        CompletableFuture<List<Object>> f = new CompletableFuture<>();
        boolean posted = (boolean) post.invoke(engine, (Runnable) () -> {
            try {
                f.complete(new ArrayList<>((java.util.Collection<?>) linksField.get(engine)));
            } catch (ReflectiveOperationException e) {
                f.completeExceptionally(e);
            }
        });
        if (!posted) return List.of();
        return f.get(3, TimeUnit.SECONDS);
    }

    static boolean mediaOpen(MediaEngine engine) throws Exception {
        Method m = engine.getClass().getDeclaredMethod("mediaOpen");
        m.setAccessible(true);
        return (boolean) m.invoke(engine);
    }

    static long framesSent(MediaEngine engine) throws Exception {
        Method m = engine.getClass().getDeclaredMethod("framesSent");
        m.setAccessible(true);
        return (long) m.invoke(engine);
    }

    static Map<String, Stat> stats(Object link) throws Exception {
        Method m = link.getClass().getDeclaredMethod("stats");
        m.setAccessible(true);
        Object report = ((CompletableFuture<?>) m.invoke(link)).get(3, TimeUnit.SECONDS);
        if (report == null) return null;
        Map<?, ?> all = (Map<?, ?>) report.getClass().getMethod("getStats").invoke(report);
        Map<String, Stat> out = new LinkedHashMap<>();
        for (Map.Entry<?, ?> e : all.entrySet()) {
            Object s = e.getValue();
            Object type = s.getClass().getMethod("getType").invoke(s);
            Map<?, ?> attrs = (Map<?, ?>) s.getClass().getMethod("getAttributes").invoke(s);
            Map<String, Object> a = new LinkedHashMap<>();
            attrs.forEach((k, v) -> a.put(String.valueOf(k), v));
            out.put(String.valueOf(e.getKey()), new Stat(((Enum<?>) type).name(), a));
        }
        return out;
    }

    record Stat(String type, Map<String, Object> attrs) {
        Object get(String key) {
            return attrs.get(key);
        }

        long num(String key) {
            return attrs.get(key) instanceof Number n ? n.longValue() : -1;
        }
    }

    static Pair selectedPair(Map<String, Stat> all) {
        if (all == null) return null;
        for (Stat s : all.values()) {
            if (!s.type().equals("TRANSPORT")) continue;
            Object pairId = s.get("selectedCandidatePairId");
            Stat pair = pairId == null ? null : all.get(pairId.toString());
            if (pair == null) continue;
            Stat local = all.get(String.valueOf(pair.get("localCandidateId")));
            Stat remote = all.get(String.valueOf(pair.get("remoteCandidateId")));
            return new Pair(local == null ? "?" : String.valueOf(local.get("candidateType")),
                    remote == null ? "?" : String.valueOf(remote.get("candidateType")),
                    local == null ? "?" : String.valueOf(local.get("protocol")),
                    local == null ? null : (String) local.get("relayProtocol"),
                    String.valueOf(pair.get("state")));
        }
        return null;
    }

    record Pair(String localType, String remoteType, String protocol, String relayProtocol, String state) {
        boolean relayed() {
            return "relay".equals(localType) && "relay".equals(remoteType);
        }

        @Override
        public String toString() {
            return "local " + localType + "/" + protocol + (relayProtocol != null ? " (to relay over " + relayProtocol
                    + ")" : "") + " <-> remote " + remoteType + ", pair state " + state;
        }
    }

    static Stat inbound(Map<String, Stat> all, String kind) {
        return first(all, "INBOUND_RTP", kind);
    }

    static Stat outbound(Map<String, Stat> all, String kind) {
        return first(all, "OUTBOUND_RTP", kind);
    }

    private static Stat first(Map<String, Stat> all, String type, String kind) {
        if (all == null) return null;
        for (Stat s : all.values()) {
            if (s.type().equals(type) && kind.equals(s.get("kind"))) return s;
        }
        return null;
    }
}
