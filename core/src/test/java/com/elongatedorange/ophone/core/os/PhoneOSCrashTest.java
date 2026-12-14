package com.elongatedorange.ophone.core.os;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.elongatedorange.ophone.core.input.GameInput;
import com.elongatedorange.ophone.core.input.KeyCapture;
import com.elongatedorange.ophone.core.input.PhoneKey;
import com.elongatedorange.ophone.core.testing.FakePhoneContext;
import com.elongatedorange.ophone.core.testing.RecordingCanvas;
import com.elongatedorange.ophone.core.ui.Canvas;
import java.nio.file.Path;
import java.time.Clock;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class PhoneOSCrashTest {
    @TempDir Path dir;
    FakePhoneContext ctx;
    ThrowingApp bad;
    StubApp good;
    PhoneOS os;
    final List<String> reported = new ArrayList<>();

    static final class ThrowingApp extends StubApp {
        String throwIn = "";
        boolean linkageError;

        ThrowingApp() { super("bad"); }

        private void maybeThrow(String where) {
            if (!throwIn.equals(where)) return;
            if (linkageError) throw new NoClassDefFoundError("gone");
            throw new IllegalStateException("boom in " + where);
        }

        @Override public String title() { return "Bad App"; }
        @Override public void onOpen(PhoneContext ctx) { super.onOpen(ctx); maybeThrow("open"); }
        @Override public void onClose() { super.onClose(); maybeThrow("close"); }
        @Override public void onPause() { super.onPause(); maybeThrow("pause"); }
        @Override public void onResume() { super.onResume(); maybeThrow("resume"); }
        @Override public void tick() { super.tick(); maybeThrow("tick"); }
        @Override public void draw(Canvas c, float partialTick) {
            c.pushClip(0, 0, 10, 10);
            maybeThrow("draw");
            c.popClip();
        }
        @Override public boolean onTap(float x, float y) { super.onTap(x, y); maybeThrow("tap"); return true; }
        @Override public boolean onScroll(float x, float y, float amount) { super.onScroll(x, y, amount); maybeThrow("scroll"); return true; }
        @Override public boolean onKey(PhoneKey key, boolean down) { super.onKey(key, down); maybeThrow("key"); return true; }
        @Override public boolean onGameInput(GameInput input, boolean down) { super.onGameInput(input, down); maybeThrow("game"); return true; }
        @Override public boolean onChar(char ch) { super.onChar(ch); maybeThrow("char"); return true; }
        @Override public KeyCapture keyCapture() { maybeThrow("capture"); return capture; }
        @Override public boolean onBack() { super.onBack(); maybeThrow("back"); return consumeBack; }
    }

    @BeforeEach
    void setUp() {
        ctx = new FakePhoneContext(dir);
        bad = new ThrowingApp();
        good = new StubApp("good");
        os = new PhoneOS(ctx, List.of(bad, good), Clock.systemUTC());
        os.setFailureReporter((what, e) -> reported.add(what + " -> " + e.getClass().getSimpleName()));
        os.tap(180, 400);
    }

    private void openBad(String throwIn) {
        os.openApp("bad");
        bad.throwIn = throwIn;
    }

    private void assertStopped() {
        assertEquals("", os.foregroundAppId(), "back at home");
        assertEquals(1, reported.size(), reported.toString());
        Notification n = ctx.notifications().all().get(0);
        assertEquals("Bad App stopped", n.title());
        assertEquals("bad", n.appId());
        assertTrue(bad.events.contains("close"), "the failed app was closed: " + bad.events);
        os.openApp("good");
        assertEquals("good", os.foregroundAppId());
    }

    private void runCase(String where, Consumer<PhoneOS> action) {
        openBad(where);
        action.accept(os);
        assertStopped();
    }

    @Test void tick() { runCase("tick", o -> o.tick(true)); }

    @Test void draw() {
        openBad("draw");
        RecordingCanvas c = new RecordingCanvas();
        os.draw(c, 0f);
        List<String> calls = c.calls();
        long pushes = calls.stream().filter(s -> s.startsWith("pushClip")).count();
        long pops = calls.stream().filter(s -> s.startsWith("popClip")).count();
        assertEquals(pushes, pops, "clips the app left pushed are popped: " + calls);
        assertTrue(calls.stream().anyMatch(s -> s.startsWith("image(Builtin[name=icon-good]")),
                "home is drawn in the same frame");
        assertStopped();
    }

    @Test void tap() { runCase("tap", o -> o.tap(10, 10)); }

    @Test void scroll() { runCase("scroll", o -> o.scroll(10, 10, 1)); }

    @Test void key() {
        openBad("key");
        assertFalse(os.key(PhoneKey.LEFT, true));
        assertStopped();
    }

    @Test void character() {
        openBad("char");
        assertFalse(os.character('x'));
        assertStopped();
    }

    @Test void gameInput() {
        openBad("game");
        assertFalse(os.gameInput(GameInput.JUMP, true));
        assertStopped();
    }

    @Test void keyCapture() {
        openBad("capture");
        assertEquals(KeyCapture.NONE, os.keyCapture());
        assertStopped();
    }

    @Test void back() {
        openBad("back");
        assertTrue(os.back(), "handled: the app was closed");
        assertStopped();
    }

    @Test void pause() { runCase("pause", PhoneOS::pauseForeground); }

    @Test void resume() {
        os.openApp("bad");
        os.pauseForeground();
        bad.throwIn = "resume";
        os.resumeForeground();
        assertStopped();
    }

    @Test void open() {
        bad.throwIn = "open";
        os.openApp("bad");
        assertStopped();
    }

    @Test void closeWhenLeavingWithBack() {
        openBad("close");
        assertTrue(os.back());
        assertEquals("", os.foregroundAppId());
        assertEquals(1, reported.size(), reported.toString());
        assertEquals("Bad App stopped", ctx.notifications().all().get(0).title());
    }

    @Test void closeWhenAnotherAppOpens() {
        openBad("close");
        os.openApp("good");
        assertEquals("good", os.foregroundAppId(), "the new app still opens");
        assertEquals(1, reported.size(), reported.toString());
    }

    @Test void linkageErrorIsCaughtToo() {
        bad.linkageError = true;
        runCase("tick", o -> o.tick(true));
        assertTrue(reported.get(0).endsWith("NoClassDefFoundError"), reported.toString());
    }

    @Test void aClosedAppGetsNoMoreCalls() {
        openBad("tick");
        os.tick(true);
        os.tick(true);
        assertEquals(1, bad.events.stream().filter("tick"::equals).count());
        assertEquals(1, reported.size());
    }

    @Test void lockScreenFailureIsSwallowedAndReported() {
        os.lock();
        RecordingCanvas broken = new RecordingCanvas() {
            @Override
            public void text(String s, float x, float y, float size, com.elongatedorange.ophone.core.ui.FontWeight weight, int argb,
                             com.elongatedorange.ophone.core.ui.Align align) {
                throw new IllegalStateException("font missing");
            }
        };
        os.draw(broken, 0f);
        assertEquals(1, reported.size(), reported.toString());
        assertTrue(ctx.notifications().all().isEmpty(), "no 'stopped' notification for the lock screen");
        assertTrue(os.locked());
    }

    @Test void homeScreenFailureIsSwallowedAndReported() {
        RecordingCanvas broken = new RecordingCanvas() {
            @Override
            public void image(com.elongatedorange.ophone.core.ui.ImageRef ref, float x, float y, float w, float h, float r) {
                throw new IllegalStateException("texture missing");
            }
        };
        os.draw(broken, 0f);
        assertEquals(1, reported.size(), reported.toString());
        assertTrue(ctx.notifications().all().isEmpty());
        assertFalse(os.locked());
    }
}
