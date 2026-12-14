package com.elongatedorange.ophone.core.os;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.elongatedorange.ophone.core.call.Calls.Phase;
import com.elongatedorange.ophone.core.testing.FakePhoneContext;
import com.elongatedorange.ophone.core.testing.RecordingCanvas;
import com.elongatedorange.ophone.core.ui.Theme;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

class PhoneOSReturnToCallTest {
    @TempDir Path dir;
    FakePhoneContext ctx;
    StubApp app;
    StubApp call;
    PhoneOS os;
    Phase phase = Phase.IDLE;

    @BeforeEach
    void setUp() {
        ctx = new FakePhoneContext(dir);
        app = new StubApp("a");
        call = new StubApp(PhoneOS.CALL_APP_ID);
        os = new PhoneOS(ctx, List.of(app, call));
        os.setCallPhase(() -> phase);
        os.tap(180, 400);
    }

    private boolean barDrawn() {
        RecordingCanvas c = new RecordingCanvas();
        os.draw(c, 0f);
        return c.calls().stream().anyMatch(s -> s.startsWith("text(" + PhoneOS.RETURN_TO_CALL + ","));
    }

    @ParameterizedTest
    @EnumSource(value = Phase.class, names = {"OUTGOING", "CONNECTING", "ACTIVE"})
    void shownAtHomeAndOverOtherAppsWhileACallIsLive(Phase live) {
        phase = live;
        assertTrue(barDrawn(), "at home");
        os.openApp("a");
        assertTrue(barDrawn(), "over another app");
    }

    @ParameterizedTest
    @EnumSource(value = Phase.class, names = {"IDLE", "INCOMING", "ENDED"})
    void notShownWithoutALiveCall(Phase notLive) {
        phase = notLive;
        assertFalse(barDrawn());
        os.openApp("a");
        assertFalse(barDrawn());
    }

    @Test void notShownOverTheCallApp() {
        phase = Phase.ACTIVE;
        os.openApp(PhoneOS.CALL_APP_ID);
        assertFalse(barDrawn());
    }

    @Test void shownOverTheLockScreenEvenWithTheCallAppBehindIt() {
        phase = Phase.ACTIVE;
        os.openApp("a");
        os.lock();
        assertTrue(barDrawn(), "another app behind the lock");
        os.tap(180, 400);
        os.openApp(PhoneOS.CALL_APP_ID);
        os.lock();
        assertTrue(barDrawn(), "the call app behind the lock");
        phase = Phase.IDLE;
        assertFalse(barDrawn(), "no call");
    }

    @Test void tappingTheBarOnTheLockScreenOpensTheCallAppAndLocksAgainAfterTheCall() {
        phase = Phase.ACTIVE;
        os.openApp("a");
        os.lock();
        os.tap(180, 22);
        assertFalse(os.locked());
        assertEquals(PhoneOS.CALL_APP_ID, os.foregroundAppId());
        phase = Phase.IDLE;
        os.tick(true);
        assertTrue(os.locked(), "back behind the lock once the call is over");
        assertEquals("a", os.foregroundAppId());
    }

    @Test void elsewhereOnTheLockScreenATapOnlyUnlocks() {
        phase = Phase.ACTIVE;
        os.openApp("a");
        os.lock();
        os.tap(180, 400);
        assertFalse(os.locked());
        assertEquals("a", os.foregroundAppId());
    }

    @Test void onlyThePillAndASmallMarginTakeTheTap() {
        phase = Phase.ACTIVE;
        os.openApp("a");
        app.events.clear();
        os.tap(20, 22);
        os.tap(340, 22);
        assertEquals("a", os.foregroundAppId());
        assertEquals(List.of("tap", "tap"), app.events);
        os.tap(93, 40);
        assertEquals(PhoneOS.CALL_APP_ID, os.foregroundAppId());
    }

    @Test void aNotificationBannerOverTheBarTakesTheTapItself() {
        phase = Phase.ACTIVE;
        os.openApp("a");
        ctx.notifications().post(new Notification("x", "Hi", "There", 0L));
        app.events.clear();
        os.tap(180, 22);
        assertEquals("a", os.foregroundAppId(), "not the call: the banner, for an app that is not there");
        assertEquals(List.of(), app.events);
    }

    @Test void notShownWithoutACallApp() {
        PhoneOS bare = new PhoneOS(ctx, List.of(app));
        bare.setCallPhase(() -> Phase.ACTIVE);
        bare.tap(180, 400);
        RecordingCanvas c = new RecordingCanvas();
        bare.draw(c, 0f);
        assertFalse(c.calls().stream().anyMatch(s -> s.startsWith("text(" + PhoneOS.RETURN_TO_CALL + ",")));
    }

    @Test void tappingTheBarOpensTheCallAppAndTheAppBehindGetsNoTap() {
        phase = Phase.ACTIVE;
        os.openApp("a");
        app.events.clear();
        os.tap(180, Theme.STATUS_BAR_H / 2f);
        assertEquals(PhoneOS.CALL_APP_ID, os.foregroundAppId());
        assertFalse(app.events.contains("tap"), app.events.toString());
    }

    @Test void tappingTheBarAtHomeOpensTheCallApp() {
        phase = Phase.CONNECTING;
        os.tap(180, 10);
        assertEquals(PhoneOS.CALL_APP_ID, os.foregroundAppId());
    }

    @Test void withoutACallTheTopOfTheScreenGoesToTheApp() {
        os.openApp("a");
        app.events.clear();
        os.tap(180, 10);
        assertEquals("a", os.foregroundAppId());
        assertEquals(List.of("tap"), app.events);
    }
}
