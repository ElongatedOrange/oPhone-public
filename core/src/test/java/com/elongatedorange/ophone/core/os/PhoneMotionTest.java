package com.elongatedorange.ophone.core.os;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.elongatedorange.ophone.core.testing.FakePhoneContext;
import com.elongatedorange.ophone.core.testing.RecordingCanvas;
import com.elongatedorange.ophone.core.ui.Motion;
import com.elongatedorange.ophone.core.ui.Theme;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class PhoneMotionTest {
    @TempDir Path dir;
    FakePhoneContext ctx;
    StubApp a;
    PhoneOS os;
    long nanos = 1_000_000_000L;
    int depth;

    @BeforeEach
    void setUp() {
        ctx = new FakePhoneContext(dir);
        a = new StubApp("a") {
            @Override public int screenDepth() { return depth; }
        };
        os = new PhoneOS(ctx, List.of(a), Clock.fixed(Instant.parse("2026-12-04T09:41:00Z"), ZoneOffset.UTC));
        os.tap(180, 400);
    }

    @AfterEach
    void tearDown() {
        Motion.disable();
    }

    private List<String> frame(long afterMillis) {
        nanos += afterMillis * 1_000_000L;
        RecordingCanvas c = new RecordingCanvas();
        os.draw(c, 0f);
        return c.calls();
    }

    private static long layers(List<String> calls) {
        return calls.stream().filter(s -> s.startsWith("pushLayer(")).count();
    }

    private static final float BOTTOM = Theme.SCREEN_H - 10;

    @Test void draggingUpFromTheBottomEdgeGoesHomeAndClosesTheApp() {
        os.openApp("a");
        os.tap(180, BOTTOM);
        os.pointer(180, BOTTOM - 200, true);
        assertEquals("a", os.foregroundAppId());
        os.pointer(180, BOTTOM - 200, false);
        assertEquals("", os.foregroundAppId());
        assertTrue(a.events.contains("close"));
        assertFalse(a.events.contains("tap"));
    }

    @Test void aShortDragLeavesTheAppOpen() {
        os.openApp("a");
        os.tap(180, BOTTOM);
        os.pointer(180, BOTTOM - 40, true);
        os.pointer(180, BOTTOM - 40, false);
        assertEquals("a", os.foregroundAppId());
        assertFalse(a.events.contains("tap"));
    }

    @Test void aClickOnTheBottomEdgeReachesTheAppWhenLetGo() {
        os.openApp("a");
        os.tap(180, BOTTOM);
        assertFalse(a.events.contains("tap"));
        os.pointer(180, BOTTOM, false);
        assertTrue(a.events.contains("tap"));
    }

    @Test void withoutMotionNothingIsDrawnInALayer() {
        os.openApp("a");
        assertEquals(0, layers(frame(0)));
    }

    @Test void anAppGrowsOutOfTheHomeScreenAndThenStandsAlone() {
        Motion.enable(() -> nanos);
        frame(0);
        os.openApp("a");
        List<String> during = frame(50);
        assertEquals(1, layers(during));
        assertTrue(during.stream().anyMatch(s -> s.startsWith("image(")), "the home screen is underneath");
        assertEquals(0, layers(frame(1000)));
    }

    @Test void leavingAnAppShrinksItsLastFrameOverTheHomeScreen() {
        Motion.enable(() -> nanos);
        os.openApp("a");
        frame(0);
        frame(1000);
        os.back();
        List<String> during = frame(50);
        assertEquals(1, layers(during));
        assertTrue(during.contains("fillRect(0.0, 0.0, 1.0, 1.0, 0)"), "the app's last frame is replayed");
        assertEquals(0, layers(frame(1000)));
    }

    @Test void aDeeperScreenSlidesInAndAShallowerOneSlidesBack() {
        Motion.enable(() -> nanos);
        os.openApp("a");
        frame(0);
        frame(1000);
        depth = 1;
        assertEquals(2, layers(frame(50)));
        assertEquals(0, layers(frame(1000)));
        depth = 0;
        assertEquals(2, layers(frame(50)));
    }

    @Test void unlockingSlidesTheLockScreenAway() {
        os.lock();
        Motion.enable(() -> nanos);
        frame(0);
        os.tap(180, 400);
        assertEquals(2, layers(frame(50)));
        assertEquals(0, layers(frame(1000)));
    }

    @Test void aTweenEasesToItsTargetAndStopsThere() {
        Motion.enable(() -> nanos);
        Motion.Tween t = new Motion.Tween(100f);
        t.target(0f);
        t.target(1f);
        nanos += 50_000_000L;
        float mid = t.value();
        assertTrue(mid > 0.5f && mid < 1f, "eased past half way: " + mid);
        nanos += 60_000_000L;
        assertEquals(1f, t.value());
        assertFalse(t.moving());
    }
}
