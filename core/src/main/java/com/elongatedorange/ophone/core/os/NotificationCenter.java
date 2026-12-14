package com.elongatedorange.ophone.core.os;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.function.BooleanSupplier;

public final class NotificationCenter {
    public static final int MAX_NOTIFICATIONS = 50;
    public static final int BANNER_TICKS = 80;

    private final BooleanSupplier doNotDisturb;
    private final List<Notification> list = new ArrayList<>();
    private int bannerTicksLeft;

    public NotificationCenter(BooleanSupplier doNotDisturb) {
        this.doNotDisturb = doNotDisturb;
    }

    public void post(Notification n) {
        list.add(0, n);
        if (list.size() > MAX_NOTIFICATIONS) {
            list.remove(list.size() - 1);
        }
        bannerTicksLeft = doNotDisturb.getAsBoolean() ? 0 : BANNER_TICKS;
    }

    public Optional<Notification> banner() {
        if (bannerTicksLeft <= 0 || list.isEmpty()) {
            return Optional.empty();
        }
        return Optional.of(list.get(0));
    }

    public List<Notification> all() {
        return List.copyOf(list);
    }

    public void dismiss(Notification n) {
        if (!list.isEmpty() && list.get(0) == n) {
            bannerTicksLeft = 0;
        }
        list.remove(n);
    }

    public int count(String appId) {
        int n = 0;
        for (Notification each : list) {
            if (each.appId().equals(appId)) n++;
        }
        return n;
    }

    public void dismissApp(String appId) {
        if (!list.isEmpty() && list.get(0).appId().equals(appId)) {
            bannerTicksLeft = 0;
        }
        list.removeIf(n -> n.appId().equals(appId));
    }

    public void clear() {
        list.clear();
        bannerTicksLeft = 0;
    }

    public void tick(boolean phoneOut) {
        if (phoneOut && bannerTicksLeft > 0) {
            bannerTicksLeft--;
        }
    }
}
