package com.elongatedorange.ophone.core.os;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.concurrent.atomic.AtomicBoolean;
import org.junit.jupiter.api.Test;

class NotificationCenterTest {
    private static Notification n(int i) { return new Notification("app", "t" + i, "b" + i, i); }

    @Test void bannerExpiresAfter80Ticks() {
        NotificationCenter nc = new NotificationCenter(() -> false);
        nc.post(n(1));
        assertEquals("t1", nc.banner().orElseThrow().title());
        for (int i = 0; i < 79; i++) nc.tick(true);
        assertTrue(nc.banner().isPresent());
        nc.tick(true);
        assertTrue(nc.banner().isEmpty());
        assertEquals(1, nc.all().size());
    }

    @Test void bannerDoesNotCountDownWhileThePhoneIsAway() {
        NotificationCenter nc = new NotificationCenter(() -> false);
        nc.post(n(1));
        for (int i = 0; i < 1000; i++) nc.tick(false);
        assertEquals("t1", nc.banner().orElseThrow().title(), "still waiting to be seen");
        for (int i = 0; i < 79; i++) nc.tick(true);
        assertTrue(nc.banner().isPresent());
        nc.tick(true);
        assertTrue(nc.banner().isEmpty());
    }

    @Test void bannerIsTheNewest() {
        NotificationCenter nc = new NotificationCenter(() -> false);
        nc.post(n(1));
        nc.post(n(2));
        assertEquals("t2", nc.banner().orElseThrow().title());
    }

    @Test void doNotDisturbSuppressesBannerButKeepsItem() {
        AtomicBoolean dnd = new AtomicBoolean(true);
        NotificationCenter nc = new NotificationCenter(dnd::get);
        nc.post(n(1));
        assertTrue(nc.banner().isEmpty());
        assertEquals(1, nc.all().size());
        dnd.set(false);
        assertTrue(nc.banner().isEmpty(), "a notification posted under DND never pops up later");
    }

    @Test void listCapsAt50() {
        NotificationCenter nc = new NotificationCenter(() -> false);
        for (int i = 0; i < 60; i++) nc.post(n(i));
        assertEquals(50, nc.all().size());
        assertEquals("t59", nc.all().get(0).title());
        assertEquals("t10", nc.all().get(49).title());
    }

    @Test void clearEmptiesListAndBanner() {
        NotificationCenter nc = new NotificationCenter(() -> false);
        nc.post(n(1));
        nc.clear();
        assertTrue(nc.all().isEmpty());
        assertTrue(nc.banner().isEmpty());
    }

    @Test void countsPerAppAndDismissesAnAppsOwn() {
        NotificationCenter center = new NotificationCenter(() -> false);
        center.post(new Notification("messages", "A", "", 1));
        center.post(new Notification("ocall", "B", "", 2));
        center.post(new Notification("messages", "C", "", 3));
        assertEquals(2, center.count("messages"));
        assertEquals(1, center.count("ocall"));
        assertEquals(0, center.count("maps"));

        center.dismissApp("messages");
        assertEquals(0, center.count("messages"));
        assertEquals(1, center.all().size());
        assertTrue(center.banner().isEmpty(), "the banner was the dismissed app's");
    }

    @Test void dismissingAnotherAppKeepsTheBanner() {
        NotificationCenter center = new NotificationCenter(() -> false);
        center.post(new Notification("ocall", "B", "", 1));
        center.post(new Notification("messages", "C", "", 2));
        center.dismissApp("ocall");
        assertEquals("C", center.banner().orElseThrow().title());
    }
}
