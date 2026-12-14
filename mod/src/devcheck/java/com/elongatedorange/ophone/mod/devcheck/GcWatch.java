package com.elongatedorange.ophone.mod.devcheck;

import com.sun.management.GarbageCollectionNotificationInfo;
import com.elongatedorange.ophone.mod.OPhoneClient;
import java.lang.management.GarbageCollectorMXBean;
import java.lang.management.ManagementFactory;
import java.util.Locale;
import java.util.Map;
import java.util.TreeMap;
import javax.management.Notification;
import javax.management.NotificationEmitter;
import javax.management.NotificationListener;
import javax.management.openmbean.CompositeData;

final class GcWatch implements NotificationListener {
    private record Pauses(int count, long totalMs, long longestMs) {
        Pauses plus(long ms) { return new Pauses(count + 1, totalMs + ms, Math.max(longestMs, ms)); }
    }

    private final Map<String, Pauses> pauses = new TreeMap<>();
    private final Map<String, long[]> before = new TreeMap<>(), after = new TreeMap<>();
    private boolean registered;
    private volatile boolean on;

    void start() {
        if (!registered) {
            for (GarbageCollectorMXBean bean : ManagementFactory.getGarbageCollectorMXBeans()) {
                if (bean instanceof NotificationEmitter emitter) emitter.addNotificationListener(this, null, null);
            }
            registered = true;
        }
        snapshot(before);
        on = true;
    }

    void stop() {
        on = false;
        snapshot(after);
    }

    private static void snapshot(Map<String, long[]> into) {
        for (GarbageCollectorMXBean bean : ManagementFactory.getGarbageCollectorMXBeans()) {
            into.put(bean.getName(), new long[] {bean.getCollectionCount(), bean.getCollectionTime()});
        }
    }

    @Override
    public void handleNotification(Notification n, Object handback) {
        if (!on || !GarbageCollectionNotificationInfo.GARBAGE_COLLECTION_NOTIFICATION.equals(n.getType())) return;
        GarbageCollectionNotificationInfo info = GarbageCollectionNotificationInfo.from((CompositeData) n.getUserData());
        String key = info.getGcName() + " (" + info.getGcAction() + ")";
        long ms = info.getGcInfo().getDuration();
        synchronized (pauses) {
            pauses.merge(key, new Pauses(1, ms, ms), (a, b) -> a.plus(ms));
        }
    }

    void log(int seconds) {
        synchronized (pauses) {
            OPhoneClient.LOGGER.info("oPhone dev dash check: GC over the steady {} s: {}", seconds,
                    pauses.isEmpty() ? "no collections" : pauses);
        }
        StringBuilder beans = new StringBuilder();
        for (Map.Entry<String, long[]> e : after.entrySet()) {
            long[] b = before.getOrDefault(e.getKey(), new long[2]);
            beans.append(String.format(Locale.ROOT, "%s%s: %d collections, %d ms", beans.isEmpty() ? "" : "; ",
                    e.getKey(), e.getValue()[0] - b[0], e.getValue()[1] - b[1]));
        }
        OPhoneClient.LOGGER.info("oPhone dev dash check: GC MXBean totals over the steady {} s: {}", seconds, beans);
    }
}
