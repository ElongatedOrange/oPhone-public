package com.elongatedorange.ophone.core.os;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.elongatedorange.ophone.core.apps.LockScreen;
import com.elongatedorange.ophone.core.testing.FakePhoneContext;
import java.nio.file.Path;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class PhoneOSNotificationTapTest {
    private static final UUID BOB = new UUID(0, 0xb0);

    @TempDir Path dir;
    FakePhoneContext ctx;
    StubApp messages;
    StubApp other;
    PhoneOS os;

    @BeforeEach
    void setUp() {
        ctx = new FakePhoneContext(dir);
        messages = new StubApp("messages");
        other = new StubApp("a");
        os = new PhoneOS(ctx, List.of(messages, other));
    }

    private static float[] firstLockRow() {
        for (int y = 0; y < 800; y++) {
            if (LockScreen.rowAt(180, y) == 0) return new float[] {180, y + 2};
        }
        throw new AssertionError("no lock-screen row");
    }

    @Test void tappingTheBannerOpensTheThread() {
        os.tap(180, 400);
        os.openApp("a");
        Notification n = new Notification("messages", "Bob", "hi", 1L, Notification.thread(BOB));
        ctx.notifications().post(n);
        other.events.clear();
        os.tap(180, 40);
        assertEquals("messages", os.foregroundAppId());
        assertTrue(messages.events.contains("target " + Notification.thread(BOB)), messages.events.toString());
        assertFalse(other.events.contains("tap"), "the app under the banner is not tapped");
        assertFalse(ctx.notifications().all().contains(n), "dismissed");
    }

    @Test void tappingALockScreenRowUnlocksAndOpensIt() {
        Notification n = new Notification("messages", "Bob", "hi", 1L, Notification.thread(BOB));
        ctx.notifications().post(n);
        for (int i = 0; i <= NotificationCenter.BANNER_TICKS; i++) ctx.notifications().tick(true);
        assertTrue(os.locked());
        float[] at = firstLockRow();
        os.tap(at[0], at[1]);
        assertFalse(os.locked());
        assertEquals("messages", os.foregroundAppId());
        assertTrue(messages.events.contains("target " + Notification.thread(BOB)), messages.events.toString());
    }

    @Test void aNotificationWithoutATargetStillOpensItsApp() {
        os.tap(180, 400);
        ctx.notifications().post(new Notification("messages", "Bob", "hi", 1L));
        os.tap(180, 40);
        assertEquals("messages", os.foregroundAppId());
        assertFalse(messages.events.stream().anyMatch(e -> e.startsWith("target")));
    }

    @Test void targetsSayWhatTheyPointAt() {
        assertEquals(BOB, Notification.threadPeer(Notification.thread(BOB)));
        assertEquals("c1", Notification.callId(Notification.call("c1")));
        assertEquals(null, Notification.callId(Notification.thread(BOB)));
        assertEquals(null, Notification.threadPeer(Notification.call("c1")));
        assertEquals(null, Notification.threadPeer(null));
    }
}
