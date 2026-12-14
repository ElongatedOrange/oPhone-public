package com.elongatedorange.ophone.core.os;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.elongatedorange.ophone.core.phone.PhoneController;
import com.elongatedorange.ophone.core.phone.PhoneState;
import com.elongatedorange.ophone.core.testing.FakePhoneContext;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class PhoneSessionTest {
    @TempDir Path dir;
    StubApp app;
    FakePhoneContext ctx;
    PhoneController controller;
    PhoneOS os;
    PhoneSession session;

    @BeforeEach
    void setUp() {
        app = new StubApp("a");
        controller = new PhoneController();
        ctx = new FakePhoneContext(dir);
        os = new PhoneOS(ctx, List.of(app));
        session = new PhoneSession(controller, os);
    }

    private void focusedWithAppOpen() {
        session.toggleFocus();
        os.tap(180, 400);
        os.openApp("a");
        app.events.clear();
    }

    @Test void leavingFocusPausesForegroundApp() {
        focusedWithAppOpen();
        session.toggleFocus();
        assertEquals(PhoneState.OUT, controller.state());
        assertEquals(List.of("pause"), app.events);
        assertFalse(os.locked());
    }

    @Test void reenteringFocusResumesForegroundApp() {
        focusedWithAppOpen();
        session.toggleFocus();
        session.toggleFocus();
        assertEquals(List.of("pause", "resume"), app.events);
    }

    @Test void suspendFocusPausesForegroundApp() {
        focusedWithAppOpen();
        session.suspendFocus();
        assertEquals(PhoneState.OUT, controller.state());
        assertEquals(List.of("pause"), app.events);
    }

    @Test void goingAwayLocksPhone() {
        focusedWithAppOpen();
        session.toggleFocus();
        session.toggleRaised();
        assertEquals(PhoneState.AWAY, controller.state());
        assertTrue(os.locked());
        assertEquals(List.of("pause"), app.events);
    }

    @Test void raiseKeyWhileFocusedPausesAndLocks() {
        focusedWithAppOpen();
        session.toggleRaised();
        assertEquals(PhoneState.AWAY, controller.state());
        assertTrue(os.locked());
        assertEquals(List.of("pause"), app.events);
    }

    @Test void forceAwayPausesAndLocks() {
        focusedWithAppOpen();
        session.forceAway();
        assertEquals(PhoneState.AWAY, controller.state());
        assertTrue(os.locked());
        assertEquals(List.of("pause"), app.events);
    }

    @Test void focusFromAwayStaysLockedUntilTapped() {
        session.toggleFocus();
        assertEquals(PhoneState.FOCUSED, controller.state());
        assertTrue(os.locked());
    }

    @Test void appDoesNotResumeWhileLockedAndResumesOnUnlock() {
        focusedWithAppOpen();
        session.forceAway();
        session.toggleFocus();
        assertEquals(List.of("pause"), app.events);
        os.tap(180, 400);
        assertEquals(List.of("pause", "resume"), app.events);
    }

    @Test void escapeGoesBackWhenTheAppHandlesIt() {
        focusedWithAppOpen();
        app.consumeBack = true;
        session.escape();
        assertEquals(PhoneState.FOCUSED, controller.state());
        assertEquals("a", os.foregroundAppId());
        assertEquals(List.of("back"), app.events);
    }

    @Test void escapeInAppReturnsHomeAndStaysFocused() {
        focusedWithAppOpen();
        session.escape();
        assertEquals(PhoneState.FOCUSED, controller.state());
        assertEquals("", os.foregroundAppId());
    }

    @Test void escapeAtHomeUnfocuses() {
        session.toggleFocus();
        os.tap(180, 400);
        session.escape();
        assertEquals(PhoneState.OUT, controller.state());
    }

    @Test void escapeOnLockScreenUnfocuses() {
        session.toggleFocus();
        session.escape();
        assertEquals(PhoneState.OUT, controller.state());
    }

    @Test void syncAppliesTransitionsMadeDirectlyOnTheController() {
        focusedWithAppOpen();
        controller.forceAway();
        session.sync();
        assertTrue(os.locked());
        assertEquals(List.of("pause"), app.events);
    }

    @Test void joiningAWorldChangesNothing() {
        session.levelSeen(null);
        session.levelSeen(new Object());
        assertEquals(PhoneState.AWAY, controller.state());
        assertTrue(os.locked());
    }

    @Test void sameLevelChangesNothing() {
        Object level = new Object();
        session.levelSeen(level);
        focusedWithAppOpen();
        session.levelSeen(level);
        assertEquals(PhoneState.FOCUSED, controller.state());
        assertEquals(List.of(), app.events);
    }

    @Test void dimensionChangeSuspendsFocusAndPausesWithoutLocking() {
        session.levelSeen(new Object());
        focusedWithAppOpen();
        session.levelSeen(new Object());
        assertEquals(PhoneState.OUT, controller.state());
        assertFalse(os.locked());
        assertEquals(List.of("pause"), app.events);
    }

    @Test void dimensionChangeWhileOutKeepsPhoneOut() {
        session.levelSeen(new Object());
        focusedWithAppOpen();
        session.toggleFocus();
        session.levelSeen(new Object());
        assertEquals(PhoneState.OUT, controller.state());
        assertFalse(os.locked());
        assertEquals(List.of("pause"), app.events);
    }

    @Test void leavingTheWorldPutsPhoneAwayAndLocks() {
        session.levelSeen(new Object());
        focusedWithAppOpen();
        session.levelSeen(null);
        assertEquals(PhoneState.AWAY, controller.state());
        assertTrue(os.locked());
        assertEquals(List.of("pause"), app.events);
    }

    @Test void tickAdvancesControllerAndOs() {
        session.toggleRaised();
        session.tick();
        assertTrue(controller.raiseProgress(1f) > 0f);
    }

    @Test void bannerPostedWhileAwayWaitsUntilThePhoneIsRaised() {
        ctx.notifications().post(new Notification("a", "Settings were reset", "B", 0));
        for (int i = 0; i < 200; i++) session.tick();
        assertTrue(ctx.notifications().banner().isPresent(), "not counted down while away");
        session.toggleRaised();
        for (int i = 0; i < NotificationCenter.BANNER_TICKS; i++) session.tick();
        assertTrue(ctx.notifications().banner().isEmpty(), "counted down once out");
    }
}
