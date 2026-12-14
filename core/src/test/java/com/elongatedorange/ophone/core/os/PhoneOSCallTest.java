package com.elongatedorange.ophone.core.os;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.elongatedorange.ophone.core.call.Calls.Phase;
import com.elongatedorange.ophone.core.testing.FakePhoneContext;
import com.elongatedorange.ophone.protocol.AppCategory;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class PhoneOSCallTest {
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
    }

    private void unlockAndOpenA() {
        os.tap(180, 400);
        os.openApp("a");
        app.events.clear();
    }

    @Test void callAppIdIsOcall() {
        assertEquals("ocall", PhoneOS.CALL_APP_ID);
    }

    @Test void presentCallWithoutCallAppDoesNothing() {
        PhoneOS bare = new PhoneOS(ctx, List.of(app));
        bare.setCallPhase(() -> phase);
        phase = Phase.INCOMING;
        bare.presentCall();
        assertTrue(bare.locked());
        assertEquals("", bare.foregroundAppId());
        phase = Phase.IDLE;
        bare.tick(true);
        assertTrue(bare.locked());
    }

    @Test void presentCallShowsCallAppEvenWhileLocked() {
        phase = Phase.INCOMING;
        os.presentCall();
        assertFalse(os.locked());
        assertEquals("ocall", os.foregroundAppId());
        assertEquals(List.of("open"), call.events);
    }

    @Test void afterTheCallALockedPhoneReturnsToTheLockScreen() {
        unlockAndOpenA();
        os.lock();
        phase = Phase.INCOMING;
        os.presentCall();
        phase = Phase.ACTIVE;
        os.tick(true);
        assertEquals("ocall", os.foregroundAppId());
        phase = Phase.ENDED;
        os.tick(true);
        assertEquals("ocall", os.foregroundAppId());
        phase = Phase.IDLE;
        os.tick(true);
        assertTrue(os.locked());
        assertEquals("a", os.foregroundAppId());
        assertEquals(List.of("open", "tick", "tick", "close"), call.events);
        assertEquals(List.of("pause"), app.events);
        os.tap(180, 400);
        assertEquals(List.of("pause", "resume"), app.events);
    }

    @Test void afterTheCallAnUnlockedPhoneReturnsToTheAppThatWasOpen() {
        unlockAndOpenA();
        phase = Phase.OUTGOING;
        os.presentCall();
        assertEquals("ocall", os.foregroundAppId());
        phase = Phase.IDLE;
        os.tick(true);
        assertFalse(os.locked());
        assertEquals("a", os.foregroundAppId());
    }

    @Test void afterTheCallFromHomeTheHomeScreenReturns() {
        os.tap(180, 400);
        phase = Phase.INCOMING;
        os.presentCall();
        phase = Phase.IDLE;
        os.tick(true);
        assertFalse(os.locked());
        assertEquals("", os.foregroundAppId());
        assertEquals(List.of("open", "close"), call.events);
    }

    @Test void lockedDuringTheCallStaysLockedAfterIt() {
        unlockAndOpenA();
        phase = Phase.INCOMING;
        os.presentCall();
        os.lock();
        phase = Phase.IDLE;
        os.tick(true);
        assertTrue(os.locked());
        assertEquals("a", os.foregroundAppId());
    }

    @Test void leavingTheCallAppDuringTheCallCancelsTheReturn() {
        unlockAndOpenA();
        phase = Phase.ACTIVE;
        os.presentCall();
        os.back();
        phase = Phase.IDLE;
        os.tick(true);
        assertEquals("", os.foregroundAppId());
        assertFalse(os.locked());
    }

    @Test void presentingTwiceKeepsTheFirstReturnPoint() {
        unlockAndOpenA();
        os.lock();
        phase = Phase.INCOMING;
        os.presentCall();
        os.presentCall();
        assertEquals(List.of("open"), call.events);
        phase = Phase.IDLE;
        os.tick(true);
        assertTrue(os.locked());
        assertEquals("a", os.foregroundAppId());
    }

    @Test void presentingWhileLockedOnTheCallAppUnlocksIt() {
        phase = Phase.INCOMING;
        os.presentCall();
        os.lock();
        os.presentCall();
        assertFalse(os.locked());
        assertEquals("ocall", os.foregroundAppId());
        phase = Phase.IDLE;
        os.tick(true);
        assertTrue(os.locked());
    }

    @Test void categoryIsCallWhileConnectingOrActiveWhateverIsInFront() {
        app.category = AppCategory.GAME;
        unlockAndOpenA();
        assertEquals(AppCategory.GAME, os.foregroundCategory());
        phase = Phase.CONNECTING;
        assertEquals(AppCategory.CALL, os.foregroundCategory());
        phase = Phase.ACTIVE;
        assertEquals(AppCategory.CALL, os.foregroundCategory());
        os.back();
        assertEquals(AppCategory.CALL, os.foregroundCategory());
        os.lock();
        assertEquals(AppCategory.CALL, os.foregroundCategory());
    }

    @Test void categoryIsNotCallWhileRingingOrEnded() {
        app.category = AppCategory.GAME;
        unlockAndOpenA();
        for (Phase p : List.of(Phase.IDLE, Phase.OUTGOING, Phase.INCOMING, Phase.ENDED)) {
            phase = p;
            assertEquals(AppCategory.GAME, os.foregroundCategory(), p.name());
        }
    }

    @Test void aThrowingPhaseHookCountsAsIdle() {
        os.setCallPhase(() -> { throw new IllegalStateException("boom"); });
        assertEquals(Phase.IDLE, os.callPhase());
        assertEquals(AppCategory.OTHER, os.foregroundCategory());
    }

    @Test void ringingNeedsIncomingAndNoDoNotDisturb() {
        assertFalse(os.ringing());
        phase = Phase.INCOMING;
        assertTrue(os.ringing());
        ctx.settings = ctx.settings.withDoNotDisturb(true);
        assertFalse(os.ringing());
    }

    @Test void theAppInFrontIsPausedAndKeptAndComesBackResumed() {
        unlockAndOpenA();
        os.pointer(100, 200, false);
        os.tap(100, 200);
        os.pointer(100, 200, true);
        app.events.clear();
        phase = Phase.INCOMING;
        os.presentCall();
        assertEquals("ocall", os.foregroundAppId());
        List<String> atPresent = List.copyOf(app.events);
        assertEquals(List.of("pointer 100.0 200.0 false", "pause"), atPresent, "let go of first, then paused");
        app.events.clear();

        phase = Phase.ACTIVE;
        os.tick(true);
        os.tap(180, 400);
        os.pointer(180, 400, true);
        os.scroll(180, 400, 1);
        os.gameInput(com.elongatedorange.ophone.core.input.GameInput.LEFT, true);
        os.draw(new com.elongatedorange.ophone.core.testing.RecordingCanvas(), 0f);
        assertEquals(List.of(), app.events);

        phase = Phase.IDLE;
        os.tick(true);
        assertEquals("a", os.foregroundAppId());
        assertFalse(os.locked());
        assertEquals("resume", app.events.get(0));
        assertFalse(app.events.contains("open"), app.events.toString());
        assertFalse(app.events.contains("close"), app.events.toString());
        assertTrue(call.events.contains("close"));
    }

    @Test void lockingDuringTheCallKeepsTheAppSuspendedUntilTheUnlock() {
        unlockAndOpenA();
        phase = Phase.INCOMING;
        os.presentCall();
        os.lock();
        phase = Phase.IDLE;
        os.tick(true);
        os.tick(true);
        assertTrue(os.locked());
        assertEquals(List.of("pause"), app.events);
        os.tap(180, 400);
        assertEquals(List.of("pause", "resume"), app.events);
    }

    @Test void leavingTheCallAppClosesTheSuspendedAppOnce() {
        unlockAndOpenA();
        phase = Phase.ACTIVE;
        os.presentCall();
        os.back();
        assertEquals(List.of("pause", "close"), app.events);
        phase = Phase.IDLE;
        os.tick(true);
        assertEquals(List.of("pause", "close"), app.events);
    }

    @Test void openingAnotherAppFromTheCallClosesTheSuspendedApp() {
        StubApp other = new StubApp("b");
        os = new PhoneOS(ctx, List.of(app, other, call));
        os.setCallPhase(() -> phase);
        unlockAndOpenA();
        phase = Phase.ACTIVE;
        os.presentCall();
        os.openApp("b");
        assertEquals(List.of("pause", "close"), app.events);
        assertEquals("b", os.foregroundAppId());
        phase = Phase.IDLE;
        os.tick(true);
        assertEquals("b", os.foregroundAppId());
        assertEquals(List.of("pause", "close"), app.events);
    }

    @Test void reopeningTheSuspendedAppFromTheCallOpensItFresh() {
        unlockAndOpenA();
        phase = Phase.ACTIVE;
        os.presentCall();
        os.openApp("a");
        assertEquals(List.of("pause", "close", "open"), app.events);
    }

    @Test void aCallAppThatFailsOverASuspendedAppClosesBoth() {
        StubApp broken = new StubApp(PhoneOS.CALL_APP_ID) {
            @Override public void tick() { throw new IllegalStateException("boom"); }
        };
        os = new PhoneOS(ctx, List.of(app, broken));
        os.setCallPhase(() -> phase);
        unlockAndOpenA();
        phase = Phase.ACTIVE;
        os.presentCall();
        os.tick(true);
        assertEquals("", os.foregroundAppId());
        assertEquals(List.of("pause", "close"), app.events);
        phase = Phase.IDLE;
        os.tick(true);
        assertEquals("", os.foregroundAppId());
    }

    @Test void anAppThatFailsWhileBeingPausedForTheCallIsClosedAndTheCallStillShows() {
        StubApp fragile = new StubApp("f") {
            @Override public void onPause() { throw new IllegalStateException("boom"); }
        };
        os = new PhoneOS(ctx, List.of(fragile, call));
        os.setCallPhase(() -> phase);
        os.tap(180, 400);
        os.openApp("f");
        phase = Phase.INCOMING;
        os.presentCall();
        assertEquals("ocall", os.foregroundAppId());
        phase = Phase.IDLE;
        os.tick(true);
        assertEquals("", os.foregroundAppId());
    }

    @Test void aCallPresentedOverTheCallAppItselfLeavesItInFront() {
        os.tap(180, 400);
        os.openApp("ocall");
        phase = Phase.OUTGOING;
        os.presentCall();
        phase = Phase.IDLE;
        os.tick(true);
        assertEquals("ocall", os.foregroundAppId());
        assertEquals(List.of("open"), call.events.stream().filter(e -> !e.equals("tick")).toList());
    }
}
