package com.elongatedorange.ophone.core.os;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.elongatedorange.ophone.core.apps.HomeScreen;
import com.elongatedorange.ophone.core.input.GameInput;
import com.elongatedorange.ophone.core.input.KeyCapture;
import com.elongatedorange.ophone.core.input.PhoneKey;
import com.elongatedorange.ophone.core.testing.FakePhoneContext;
import com.elongatedorange.ophone.core.testing.RecordingCanvas;
import com.elongatedorange.ophone.core.ui.Canvas;
import com.elongatedorange.ophone.core.ui.FontWeight;
import com.elongatedorange.ophone.core.ui.SkinInfo;
import com.elongatedorange.ophone.core.ui.scene.Box;
import com.elongatedorange.ophone.core.ui.scene.Camera;
import com.elongatedorange.ophone.core.ui.scene.Mat4;
import com.elongatedorange.ophone.core.ui.scene.Scene3D;
import com.elongatedorange.ophone.core.ui.scene.Vec3;
import java.util.EnumSet;
import com.elongatedorange.ophone.core.ui.widgets.TextField;
import com.elongatedorange.ophone.protocol.AppCategory;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class PhoneOSTest {
    @TempDir Path dir;
    FakePhoneContext ctx;
    StubApp a;
    StubApp b;
    PhoneOS os;

    @BeforeEach
    void setUp() {
        ctx = new FakePhoneContext(dir);
        a = new StubApp("a");
        b = new StubApp("b");
        Clock clock = Clock.fixed(Instant.parse("2026-12-04T09:41:00Z"), ZoneOffset.UTC);
        os = new PhoneOS(ctx, List.of(a, b), clock);
    }

    private void unlock() { os.tap(180, 400); }

    private boolean drewText(RecordingCanvas c, String s) {
        return c.calls().stream().anyMatch(call -> call.startsWith("text(" + s + ","));
    }

    @Test void startsLocked() {
        assertTrue(os.locked());
        assertEquals("", os.foregroundAppId());
    }

    @Test void tapUnlocksToHome() {
        unlock();
        assertFalse(os.locked());
        assertEquals("", os.foregroundAppId());
    }

    @Test void openAppMakesItForeground() {
        unlock();
        os.openApp("b");
        assertEquals("b", os.foregroundAppId());
        assertEquals(List.of("open"), b.events);
    }

    @Test void openUnknownAppDoesNothing() {
        unlock();
        os.openApp("nope");
        assertEquals("", os.foregroundAppId());
    }

    @Test void tappingHomeTileOpensApp() {
        unlock();
        os.tap(60, 100);
        assertEquals("a", os.foregroundAppId());
    }

    private static final List<String> FIVE = List.of("a", "b", "c", "d", "e");

    private PhoneOS fiveAppsWithThreeDocked() {
        List<App> five = FIVE.stream().<App>map(StubApp::new).toList();
        PhoneOS phone = new PhoneOS(ctx, five, Set.of("a", "b", "c"), Clock.systemUTC());
        phone.tap(180, 400);
        return phone;
    }

    @Test void aSceneIsPassedThroughTheOsCanvas() {
        Scene3D scene = new Scene3D(new Camera(new Vec3(0, 0, 5), new Vec3(0, 0, 0), 60f, 0.1f, 50f),
                List.of(new Box(new Vec3(0, 0, 0), new Vec3(1, 1, 1), Mat4.IDENTITY, Map.of())), 0xFF000000, 10f, 20f);
        SkinInfo[] seen = new SkinInfo[1];
        StubApp scenic = new StubApp("s") {
            @Override public void draw(Canvas c, float partialTick) {
                c.scene(10, 20, 100, 50, scene);
                seen[0] = c.playerSkin();
            }
        };
        PhoneOS phone = new PhoneOS(ctx, List.of(scenic), Clock.systemUTC());
        phone.tap(180, 400);
        phone.openApp("s");
        RecordingCanvas c = new RecordingCanvas();
        c.skin = new SkinInfo(true, EnumSet.of(com.elongatedorange.ophone.core.ui.FigureLayout.Overlay.HAT));
        phone.draw(c, 0f);
        assertTrue(c.calls().contains("scene(10.0, 20.0, 100.0, 50.0, 1)"), c.calls().toString());
        assertEquals(List.of(scene), c.scenes());
        assertEquals(c.skin, seen[0]);
    }

    @Test void theHomeBadgeIsTheLargerOfAnAppsOwnCountAndItsNotifications() {
        unlock();
        b.badge = 4;
        ctx.notifications().post(new Notification("b", "B", "one", 1L));
        ctx.notifications().post(new Notification("a", "A", "one", 1L));
        RecordingCanvas c = new RecordingCanvas();
        os.draw(c, 0f);
        assertTrue(drewText(c, "4"), c.calls().toString());
        assertTrue(drewText(c, "1"), c.calls().toString());
        b.badge = 0;
        ctx.notifications().post(new Notification("b", "B", "two", 2L));
        c = new RecordingCanvas();
        os.draw(c, 0f);
        assertTrue(drewText(c, "2"), c.calls().toString());
        assertFalse(drewText(c, "4"), c.calls().toString());
    }

    @Test void eachAppIsDrawnExactlyOnceWithDockedAppsLeftOutOfTheGrid() {
        PhoneOS phone = fiveAppsWithThreeDocked();
        RecordingCanvas c = new RecordingCanvas();
        phone.draw(c, 0f);
        for (String id : FIVE) {
            assertEquals(1, c.calls().stream().filter(s -> s.startsWith("image(Builtin[name=icon-" + id + "]")).count(), id);
        }
    }

    @Test void dockTilesAreCentredAndGridHoldsTheRestInOrder() {
        PhoneOS phone = fiveAppsWithThreeDocked();
        Map<String, HomeScreen.Point> expected = Map.of(
                "a", new HomeScreen.Point(100, 690), "b", new HomeScreen.Point(180, 690),
                "c", new HomeScreen.Point(260, 690), "d", new HomeScreen.Point(60, 106),
                "e", new HomeScreen.Point(140, 106));
        for (String id : FIVE) {
            HomeScreen.Point p = expected.get(id);
            assertEquals(Optional.of(p), phone.homeTileCentre(id), id);
            phone.tap(p.x(), p.y());
            assertEquals(id, phone.foregroundAppId());
            phone.back();
        }
        assertEquals(Optional.empty(), phone.homeTileCentre("nope"));
    }

    @Test void withoutDockedAppsEveryAppIsInTheGrid() {
        unlock();
        os.tap(140, 106);
        assertEquals("b", os.foregroundAppId());
    }

    @Test void shuttingDownClosesTheAppInFront() {
        unlock();
        os.openApp("a");
        os.shutdown();
        assertEquals(List.of("open", "close"), a.events);
        assertEquals("", os.foregroundAppId());
        os.shutdown();
        assertEquals(List.of("open", "close"), a.events);
    }

    @Test void shuttingDownClosesAnAppThatIsPausedBehindTheLockScreenToo() {
        unlock();
        os.openApp("a");
        os.lock();
        os.shutdown();
        assertEquals(List.of("open", "pause", "close"), a.events);
    }

    @Test void shuttingDownClosesTheAppKeptUnderACallAsWellAsTheCallApp() {
        StubApp callApp = new StubApp(PhoneOS.CALL_APP_ID);
        PhoneOS phone = new PhoneOS(ctx, List.of(a, callApp), Clock.systemUTC());
        com.elongatedorange.ophone.core.call.Calls.Phase[] phase = {com.elongatedorange.ophone.core.call.Calls.Phase.IDLE};
        phone.setCallPhase(() -> phase[0]);
        phone.tap(180, 400);
        phone.openApp("a");
        phase[0] = com.elongatedorange.ophone.core.call.Calls.Phase.INCOMING;
        phone.presentCall();
        assertEquals(List.of("open", "pause"), a.events);
        phone.shutdown();
        assertEquals(List.of("open", "close"), callApp.events);
        assertEquals(List.of("open", "pause", "close"), a.events);
    }

    @Test void anAppThatFailsWhileBeingClosedDoesNotStopTheShutdown() {
        StubApp bad = new StubApp("bad") {
            @Override public void onClose() { throw new IllegalStateException("boom"); }
        };
        PhoneOS phone = new PhoneOS(ctx, List.of(bad), Clock.systemUTC());
        phone.tap(180, 400);
        phone.openApp("bad");
        phone.shutdown();
        assertEquals("", phone.foregroundAppId());
    }

    @Test void theOsAsksTheAppWhichControlsItTakesAndGivesItNoOthers() {
        StubApp game = new StubApp("g") {
            @Override public Set<GameInput> gameInputs() { return java.util.EnumSet.of(GameInput.JUMP); }
        };
        game.capture = KeyCapture.GAME;
        game.consumeKeys = true;
        PhoneOS phone = new PhoneOS(ctx, List.of(game, a), Clock.systemUTC());
        assertEquals(Set.of(), phone.gameInputs(), "locked");
        phone.tap(180, 400);
        assertEquals(Set.of(), phone.gameInputs(), "at home");
        phone.openApp("g");
        assertEquals(Set.of(GameInput.JUMP), phone.gameInputs());
        assertTrue(phone.gameInput(GameInput.JUMP, true));
        assertFalse(phone.gameInput(GameInput.LEFT, true));
        assertEquals(List.of("open", "gameJUMP+"), game.events);
        phone.openApp("a");
        assertEquals(GameInput.ALL, phone.gameInputs(), "an app that says nothing takes them all, as before");
    }

    @Test void backFromAppReturnsHome() {
        unlock();
        os.openApp("a");
        assertTrue(os.back());
        assertEquals("", os.foregroundAppId());
        assertEquals(List.of("open", "back", "close"), a.events);
    }

    @Test void backLeavingAppCallsOnClose() {
        unlock();
        os.openApp("a");
        os.back();
        assertEquals("close", a.events.get(a.events.size() - 1));
    }

    @Test void backAtHomeIsNotHandled() {
        unlock();
        assertFalse(os.back());
    }

    @Test void backOnLockScreenIsNotHandled() {
        assertFalse(os.back());
    }

    @Test void appOnBackCanConsumeBack() {
        unlock();
        os.openApp("a");
        a.consumeBack = true;
        assertTrue(os.back());
        assertEquals("a", os.foregroundAppId());
        assertFalse(a.events.contains("close"));
    }

    @Test void lockReturnsToLockScreenAndClosesNothing() {
        unlock();
        os.openApp("a");
        os.lock();
        assertTrue(os.locked());
        unlock();
        assertFalse(os.locked());
        assertEquals("a", os.foregroundAppId());
        assertFalse(a.events.contains("close"));
    }

    @Test void lockPausesForegroundApp() {
        unlock();
        os.openApp("a");
        os.lock();
        assertEquals(List.of("open", "pause"), a.events);
    }

    @Test void pauseForegroundCallsOnPause() {
        unlock();
        os.openApp("a");
        os.pauseForeground();
        assertEquals(List.of("open", "pause"), a.events);
    }

    @Test void pauseForegroundAtHomeDoesNothing() {
        unlock();
        os.pauseForeground();
        assertTrue(a.events.isEmpty());
        assertTrue(b.events.isEmpty());
    }

    @Test void keyCaptureComesFromForegroundApp() {
        assertEquals(KeyCapture.NONE, os.keyCapture());
        unlock();
        assertEquals(KeyCapture.NONE, os.keyCapture());
        b.capture = KeyCapture.TEXT;
        os.openApp("b");
        assertEquals(KeyCapture.TEXT, os.keyCapture());
        b.capture = KeyCapture.GAME;
        assertEquals(KeyCapture.GAME, os.keyCapture());
    }

    @Test void foregroundCategoryIsTheOpenAppsWhileUnlocked() {
        b.category = AppCategory.GAME;
        assertEquals(AppCategory.OTHER, os.foregroundCategory());
        unlock();
        assertEquals(AppCategory.OTHER, os.foregroundCategory(), "home");
        os.openApp("b");
        assertEquals(AppCategory.GAME, os.foregroundCategory());
        os.lock();
        assertEquals(AppCategory.OTHER, os.foregroundCategory(), "lock screen");
    }

    @Test void keysAndCharsForwardToForegroundAppAndReturnConsumed() {
        unlock();
        assertFalse(os.key(PhoneKey.BACKSPACE, true));
        os.openApp("a");
        assertFalse(os.key(PhoneKey.BACKSPACE, true));
        a.consumeKeys = true;
        assertTrue(os.key(PhoneKey.ENTER, false));
        assertTrue(os.character('x'));
        assertTrue(a.events.containsAll(List.of("keyBACKSPACE+", "keyENTER-", "charx")));
    }

    @Test void gameInputForwardsToForegroundAppAndReturnsConsumed() {
        unlock();
        assertFalse(os.gameInput(GameInput.JUMP, true));
        os.openApp("a");
        assertFalse(os.gameInput(GameInput.LEFT, true));
        a.consumeKeys = true;
        assertTrue(os.gameInput(GameInput.LEFT, false));
        assertEquals(List.of("open", "gameLEFT+", "gameLEFT-"), a.events);
    }

    @Test void pointerReachesTheForegroundApp() {
        unlock();
        os.openApp("a");
        os.pointer(10, 20, false);
        os.tap(12.5f, 20);
        os.pointer(12.5f, 20, true);
        assertEquals(List.of("open", "pointer 10.0 20.0 false", "tap", "pointer 12.5 20.0 true"), a.events);
        assertTrue(b.events.isEmpty());
    }

    private static String last(StubApp app) { return app.events.get(app.events.size() - 1); }

    private void pressInA() {
        unlock();
        os.openApp("a");
        os.tap(5, 5);
        os.pointer(5, 5, true);
        assertEquals("pointer 5.0 5.0 true", last(a));
    }

    @Test void pointerIsClampedToTheScreen() {
        unlock();
        os.openApp("a");
        os.pointer(-3, 900, false);
        assertEquals("pointer 0.0 780.0 false", last(a));
        os.pointer(400, -1, false);
        assertEquals("pointer 360.0 0.0 false", last(a));
    }

    @Test void heldIsOnlyTrueForAPressThatBeganInTheApp() {
        unlock();
        os.openApp("a");
        os.pointer(5, 5, true);
        assertEquals("pointer 5.0 5.0 false", last(a));
        os.pointer(5, 5, false);
        os.tap(5, 5);
        os.pointer(6, 5, true);
        assertEquals("pointer 6.0 5.0 true", last(a));
        os.pointer(7, 5, false);
        os.pointer(8, 5, true);
        assertEquals("pointer 8.0 5.0 false", last(a));
    }

    @Test void thePressThatOpensAnAppFromItsTileIsNotHeldInIt() {
        unlock();
        HomeScreen.Point p = os.homeTileCentre("a").orElseThrow();
        os.tap(p.x(), p.y());
        assertEquals("a", os.foregroundAppId());
        os.pointer(p.x(), p.y(), true);
        os.pointer(p.x(), p.y(), true);
        assertEquals(List.of("open", "pointer 60.0 106.0 false", "pointer 60.0 106.0 false"), a.events);
    }

    @Test void thePressThatUnlocksIsNotHeldInTheAppUnderneath() {
        unlock();
        os.openApp("a");
        os.lock();
        os.tap(5, 5);
        os.pointer(5, 5, true);
        assertEquals("pointer 5.0 5.0 false", last(a));
    }

    @Test void aPressInOneAppThatOpensAnotherIsNotHeldInTheOther() {
        unlock();
        os.openApp("a");
        os.tap(5, 5);
        os.openApp("b");
        os.pointer(5, 5, true);
        assertEquals(List.of("open", "pointer 5.0 5.0 false"), b.events);
    }

    @Test void pausingAnAppMidPressSendsOneFinalReleaseBeforeOnPause() {
        pressInA();
        os.pauseForeground();
        assertEquals(List.of("open", "tap", "pointer 5.0 5.0 true", "pointer 5.0 5.0 false", "pause"), a.events);
        os.resumeForeground();
        os.pointer(9, 9, true);
        assertEquals("pointer 9.0 9.0 false", last(a));
        os.pointer(9, 9, false);
        os.tap(9, 9);
        os.pointer(9, 9, true);
        assertEquals("pointer 9.0 9.0 true", last(a));
    }

    @Test void lockingMidPressSendsTheFinalReleaseToo() {
        pressInA();
        os.lock();
        assertEquals(List.of("pointer 5.0 5.0 false", "pause"), a.events.subList(3, a.events.size()));
    }

    @Test void pausingAnAppThatIsNotHeldSendsNoPointer() {
        unlock();
        os.openApp("a");
        os.tap(5, 5);
        os.pointer(5, 5, true);
        os.pointer(5, 5, false);
        os.pauseForeground();
        assertEquals(List.of("open", "tap", "pointer 5.0 5.0 true", "pointer 5.0 5.0 false", "pause"), a.events);
    }

    @Test void releasePointerEndsThePressOnceWhileTheAppStaysActive() {
        pressInA();
        os.releasePointer();
        os.releasePointer();
        assertEquals(List.of("open", "tap", "pointer 5.0 5.0 true", "pointer 5.0 5.0 false"), a.events);
        os.pointer(6, 6, true);
        assertEquals("pointer 6.0 6.0 false", last(a));
    }

    @Test void leavingAnAppMidPressSendsTheReleaseBeforeOnClose() {
        pressInA();
        os.back();
        assertEquals(List.of("back", "pointer 5.0 5.0 false", "close"), a.events.subList(3, a.events.size()));
    }

    @Test void anAppThatKeepsBackForItselfKeepsItsPress() {
        pressInA();
        a.consumeBack = true;
        os.back();
        os.pointer(6, 6, true);
        assertEquals(List.of("back", "pointer 6.0 6.0 true"), a.events.subList(3, a.events.size()));
    }

    @Test void openingAnotherAppMidPressSendsTheReleaseBeforeOnClose() {
        pressInA();
        os.openApp("b");
        assertEquals(List.of("pointer 5.0 5.0 false", "close"), a.events.subList(3, a.events.size()));
    }

    @Test void thePointerOfATickArrivesBeforeThatTick() {
        unlock();
        os.openApp("a");
        os.pointer(1, 2, false);
        os.tick(true);
        assertEquals(List.of("open", "pointer 1.0 2.0 false", "tick"), a.events);
    }

    @Test void pointerIsNotDeliveredWhileLockedPausedOrAtHome() {
        os.pointer(1, 1, true);
        unlock();
        os.pointer(1, 1, true);
        os.openApp("a");
        os.pauseForeground();
        os.pointer(2, 2, true);
        os.resumeForeground();
        os.lock();
        os.pointer(3, 3, true);
        assertEquals(List.of("open", "pause", "resume", "pause"), a.events);
        unlock();
        os.pointer(4, 4, false);
        assertEquals("pointer 4.0 4.0 false", a.events.get(a.events.size() - 1));
    }

    @Test void anAppThatFailsInOnPointerIsClosed() {
        App failing = new StubApp("bad") {
            @Override public void onPointer(float x, float y, boolean held) { throw new IllegalStateException("boom"); }
        };
        PhoneOS phone = new PhoneOS(ctx, List.of(failing), Clock.systemUTC());
        phone.tap(180, 400);
        phone.openApp("bad");
        phone.pointer(1, 1, false);
        assertEquals("", phone.foregroundAppId());
    }

    private PhoneOS withTwoGamesInAFolder() {
        StubApp g1 = new StubApp("g1");
        StubApp g2 = new StubApp("g2");
        g1.folder = "Games";
        g2.folder = "Games";
        PhoneOS phone = new PhoneOS(ctx, List.of(a, g1, g2), Clock.systemUTC());
        phone.tap(180, 400);
        return phone;
    }

    private static void tapFolder(PhoneOS phone, String name) {
        HomeScreen.Point p = phone.homeFolderCentre(name).orElseThrow();
        phone.tap(p.x(), p.y());
    }

    @Test void aFolderTileOpensTheFolderAndItsAppsThenHaveTiles() {
        PhoneOS phone = withTwoGamesInAFolder();
        assertEquals(Optional.empty(), phone.homeTileCentre("g2"));
        assertEquals("", phone.openHomeFolder());
        tapFolder(phone, "Games");
        assertEquals("Games", phone.openHomeFolder());
        assertEquals("", phone.foregroundAppId());
        HomeScreen.Point p = phone.homeTileCentre("g2").orElseThrow();
        phone.tap(p.x(), p.y());
        assertEquals("g2", phone.foregroundAppId());
    }

    @Test void backAtHomeClosesAnOpenFolderFirst() {
        PhoneOS phone = withTwoGamesInAFolder();
        tapFolder(phone, "Games");
        assertTrue(phone.back(), "closing the folder handles back");
        assertEquals("", phone.openHomeFolder());
        assertFalse(phone.back(), "then back at home is not handled, so the phone unfocuses");
    }

    @Test void leavingAGameReturnsToItsOpenFolder() {
        PhoneOS phone = withTwoGamesInAFolder();
        tapFolder(phone, "Games");
        HomeScreen.Point p = phone.homeTileCentre("g1").orElseThrow();
        phone.tap(p.x(), p.y());
        assertEquals("g1", phone.foregroundAppId());
        assertTrue(phone.back());
        assertEquals("", phone.foregroundAppId());
        assertEquals("Games", phone.openHomeFolder(), "one back leaves the game, not the folder too");
        RecordingCanvas c = new RecordingCanvas();
        phone.draw(c, 0f);
        assertTrue(c.calls().stream().anyMatch(s -> s.startsWith("image(Builtin[name=icon-g2]")));
        assertTrue(phone.back());
        assertEquals("", phone.openHomeFolder());
    }

    @Test void lockingAtHomeClosesAnOpenFolder() {
        PhoneOS phone = withTwoGamesInAFolder();
        tapFolder(phone, "Games");
        phone.lock();
        assertEquals("", phone.openHomeFolder());
        assertFalse(phone.back(), "back on the lock screen is still not handled");
    }

    @Test void lockingWithAGameFromTheFolderInFrontKeepsTheFolderOpen() {
        PhoneOS phone = withTwoGamesInAFolder();
        tapFolder(phone, "Games");
        phone.openApp("g1");
        phone.lock();
        phone.tap(180, 400);
        assertEquals("g1", phone.foregroundAppId());
        phone.back();
        assertEquals("Games", phone.openHomeFolder());
    }

    @Test void openingAnAppOutsideTheFolderByAnyRouteClosesIt() {
        PhoneOS phone = withTwoGamesInAFolder();
        tapFolder(phone, "Games");
        phone.openApp("a");
        assertEquals("", phone.openHomeFolder());
        phone.back();
        assertEquals("", phone.openHomeFolder(), "home shows its grid again, not the folder");
        RecordingCanvas c = new RecordingCanvas();
        phone.draw(c, 0f);
        assertFalse(c.calls().stream().anyMatch(s -> s.startsWith("image(Builtin[name=icon-g1]")));
    }

    @Test void leavingAGameForAnAppOutsideTheFolderClosesTheFolder() {
        PhoneOS phone = withTwoGamesInAFolder();
        tapFolder(phone, "Games");
        phone.openApp("g1");
        assertEquals("Games", phone.openHomeFolder());
        phone.openApp("g2");
        assertEquals("Games", phone.openHomeFolder());
        phone.openApp("a");
        assertEquals("", phone.openHomeFolder());
    }

    @Test void tickTicksForegroundAppOnlyWhileUnlocked() {
        unlock();
        os.openApp("a");
        os.tick(true);
        os.lock();
        os.tick(true);
        assertEquals(1, a.events.stream().filter("tick"::equals).count());
    }

    @Test void tickAdvancesNotifications() {
        ctx.notifications().post(new Notification("a", "T", "B", 0));
        for (int i = 0; i < 80; i++) os.tick(true);
        assertTrue(ctx.notifications().banner().isEmpty());
    }

    @Test void statusBarShowsRealWorldClock() {
        unlock();
        RecordingCanvas c = new RecordingCanvas();
        os.draw(c, 0f);
        assertTrue(drewText(c, "09:41"));
    }

    @Test void lockScreenShowsClockAndHint() {
        RecordingCanvas c = new RecordingCanvas();
        os.draw(c, 0f);
        assertTrue(drewText(c, "09:41"));
        assertTrue(drewText(c, "Tap to unlock"));
        assertTrue(c.calls().stream().anyMatch(s -> s.startsWith("image(Builtin[name=dusk], 0.0, 0.0, 360.0, 780.0")));
    }

    @Test void photoWallpaperIsDrawnOnHome() {
        ctx.settings = ctx.settings.withWallpaper("photo:0123456789abcdef");
        unlock();
        RecordingCanvas c = new RecordingCanvas();
        os.draw(c, 0f);
        assertTrue(c.calls().stream().anyMatch(s -> s.startsWith("image(Photo[id=0123456789abcdef], 0.0, 0.0, 360.0, 780.0")));
    }

    @Test void homeDrawsAnUndockedAppOnlyInTheGrid() {
        unlock();
        RecordingCanvas c = new RecordingCanvas();
        os.draw(c, 0f);
        long a1 = c.calls().stream().filter(s -> s.startsWith("image(Builtin[name=icon-a]")).count();
        assertEquals(1, a1);
    }

    @Test void longNotificationBodyDoesNotOverflow() {
        unlock();
        os.openApp("a");
        ctx.notifications().post(new Notification("a", "A very long title ".repeat(10), "word ".repeat(100), 0));
        float[] widest = {0};
        RecordingCanvas c = new RecordingCanvas() {
            @Override
            public void text(String s, float x, float y, float size, FontWeight weight, int argb,
                             com.elongatedorange.ophone.core.ui.Align align) {
                widest[0] = Math.max(widest[0], textWidth(s, size, weight));
                super.text(s, x, y, size, weight, argb, align);
            }
        };
        os.draw(c, 0f);
        assertTrue(c.calls().stream().anyMatch(s -> s.startsWith("text(A very long")), "banner title drawn");
        assertTrue(c.calls().stream().anyMatch(s -> s.contains("…")), "text was ellipsised");
        assertTrue(widest[0] <= 328f, "widest text was " + widest[0]);
    }

    @Test void lockedPhoneBlocksAllInputToForegroundApp() {
        unlock();
        os.openApp("a");
        a.consumeKeys = true;
        a.consumeBack = true;
        a.capture = KeyCapture.GAME;
        os.lock();
        assertFalse(os.key(PhoneKey.LEFT, true));
        assertFalse(os.gameInput(GameInput.FORWARD, true));
        assertFalse(os.character('x'));
        assertFalse(os.back());
        assertEquals(KeyCapture.NONE, os.keyCapture());
        os.scroll(10, 10, 1);
        assertEquals(List.of("open", "pause"), a.events);
        os.tap(10, 10);
        assertFalse(os.locked());
        assertEquals(List.of("open", "pause", "resume"), a.events);
        assertEquals(KeyCapture.GAME, os.keyCapture());
    }

    @Test void unlockedTapAndScrollReachForegroundApp() {
        unlock();
        os.openApp("a");
        os.tap(10, 10);
        os.scroll(10, 10, 2);
        assertEquals(List.of("open", "tap", "scroll"), a.events);
    }

    @Test void pausedAppGetsNoTickOrInputUntilResumed() {
        unlock();
        os.openApp("a");
        a.consumeKeys = true;
        os.pauseForeground();
        os.tick(true);
        os.tap(10, 10);
        os.scroll(10, 10, 1);
        assertFalse(os.key(PhoneKey.LEFT, true));
        assertFalse(os.gameInput(GameInput.SNEAK, true));
        assertEquals(List.of("open", "pause"), a.events);
        os.resumeForeground();
        assertTrue(os.key(PhoneKey.LEFT, true));
        assertTrue(os.gameInput(GameInput.SNEAK, true));
    }

    @Test void pauseForegroundIsIdempotent() {
        unlock();
        os.openApp("a");
        os.pauseForeground();
        os.pauseForeground();
        os.lock();
        assertEquals(List.of("open", "pause"), a.events);
    }

    @Test void unlockResumesPausedApp() {
        unlock();
        os.openApp("a");
        os.lock();
        unlock();
        assertEquals(List.of("open", "pause", "resume"), a.events);
    }

    @Test void resumeForegroundCallsOnResumeOnce() {
        unlock();
        os.openApp("a");
        os.resumeForeground();
        assertEquals(List.of("open"), a.events, "not paused: no-op");
        os.pauseForeground();
        os.resumeForeground();
        os.resumeForeground();
        assertEquals(List.of("open", "pause", "resume"), a.events);
    }

    @Test void resumeForegroundDoesNothingWhileLocked() {
        unlock();
        os.openApp("a");
        os.lock();
        os.resumeForeground();
        assertEquals(List.of("open", "pause"), a.events);
    }

    @Test void openingForegroundAppAgainDoesNothing() {
        unlock();
        os.openApp("a");
        os.openApp("a");
        assertEquals(List.of("open"), a.events);
    }

    @Test void openingAnotherAppClosesTheFirst() {
        unlock();
        os.openApp("a");
        os.openApp("b");
        assertEquals(List.of("open", "close"), a.events);
        assertEquals("b", os.foregroundAppId());
    }

    @Test void closingPausedAppDoesNotResume() {
        unlock();
        os.openApp("a");
        os.pauseForeground();
        os.openApp("b");
        assertEquals(List.of("open", "pause", "close"), a.events);
        os.resumeForeground();
        assertEquals(List.of("open", "pause", "close"), a.events);
        assertEquals(List.of("open"), b.events);
    }

    @Test void tapOutsideAFocusedFieldBlursIt() {
        unlock();
        os.openApp("a");
        TextField field = new TextField("Name", 16);
        field.x = 20;
        field.y = 100;
        field.w = 200;
        field.h = 40;
        assertTrue(field.onTap(30, 110));

        os.tap(30, 110);
        assertTrue(field.focused(), "a tap on the field keeps it focused");
        os.tap(180, 600);
        assertFalse(field.focused());
        assertEquals(List.of("open", "tap", "tap"), a.events, "the app still gets both taps");
    }

    private static TextField focusedField() {
        TextField field = new TextField("Name", 16);
        field.x = 20;
        field.y = 100;
        field.w = 200;
        field.h = 40;
        assertTrue(field.onTap(30, 110));
        assertTrue(field.focused());
        return field;
    }

    @Test void backOutOfTheAppBlursTheFocusedField() {
        unlock();
        os.openApp("a");
        TextField field = focusedField();
        assertTrue(os.back());
        assertEquals("", os.foregroundAppId());
        assertFalse(field.focused());
    }

    @Test void backHandledByTheAppLeavesTheFieldToTheApp() {
        unlock();
        os.openApp("a");
        a.consumeBack = true;
        TextField field = focusedField();
        assertTrue(os.back());
        assertTrue(field.focused(), "the app stays open and decides itself");
        field.blur();
    }

    @Test void switchingAppsBlursTheFocusedField() {
        unlock();
        os.openApp("a");
        TextField field = focusedField();
        os.openApp("b");
        assertFalse(field.focused());
    }

    @Test void pausingForLoweringOrUnfocusingBlursTheFocusedField() {
        unlock();
        os.openApp("a");
        TextField field = focusedField();
        os.pauseForeground();
        assertFalse(field.focused());
    }

    @Test void lockingBlursTheFocusedField() {
        unlock();
        os.openApp("a");
        os.pauseForeground();
        TextField field = focusedField();
        os.lock();
        assertFalse(field.focused());
    }

    @Test void anAppStoppedByAFailureLeavesNoFocusedField() {
        unlock();
        StubApp failing = new StubApp("f") {
            @Override public void tick() { throw new IllegalStateException("boom"); }
        };
        PhoneOS withFailing = new PhoneOS(ctx, List.of(failing), Clock.systemUTC());
        withFailing.tap(180, 400);
        withFailing.openApp("f");
        TextField field = focusedField();
        withFailing.tick(true);
        assertEquals("", withFailing.foregroundAppId());
        assertFalse(field.focused());
    }

    @Test void blurAllBlursTheFocusedFieldIfAny() {
        TextField.blurAll();
        TextField field = focusedField();
        TextField.blurAll();
        assertFalse(field.focused());
    }

    private static final java.util.UUID BOB = java.util.UUID.fromString("00000000-0000-0000-0000-0000000000b0");

    private com.elongatedorange.ophone.core.online.OnlineHarness sharingLive() {
        com.elongatedorange.ophone.core.online.OnlineHarness h = new com.elongatedorange.ophone.core.online.OnlineHarness(dir.resolve("online"));
        ctx.online = h.online;
        ctx.settings = ctx.settings.withOnlineConsent(true);
        h.login();
        h.friends(BOB);
        h.position = Optional.of(new com.elongatedorange.ophone.core.maps.WorldPos("s-0123456789abcdef01234567", "ab".repeat(32),
                "play.example.test", "minecraft:overworld", 1, 64, 1, 0f, true));
        assertTrue(h.online.locations().startLive(BOB, 15));
        com.elongatedorange.ophone.protocol.C2S.Send send = h.sent(com.elongatedorange.ophone.protocol.C2S.Send.class).getLast();
        h.receive(new com.elongatedorange.ophone.protocol.S2C.Sent(send.clientMsgId(), "srv-1", h.nowMillis));
        assertTrue(h.online.locations().sharingLive());
        os = new PhoneOS(ctx, List.of(a, b, new StubApp(PhoneOS.MAPS_APP_ID)), Clock.systemUTC());
        return h;
    }

    private boolean drewMark() {
        RecordingCanvas c = new RecordingCanvas();
        os.draw(c, 0f);
        return drewText(c, PhoneOS.SHARING_MARK);
    }

    @Test void noMarkWhileNothingIsSharedAndOnlineIsNeverAskedWhenOff() {
        assertFalse(drewMark());
        unlock();
        assertFalse(drewMark());
        os.tap(PhoneOS.MARK_X + 10, PhoneOS.MARK_Y + 10);
        assertEquals("", os.foregroundAppId());
        assertEquals(null, ctx.online, "the status bar never touched the online side");
    }

    @Test void theMarkShowsOnEveryScreenWhileSharingLive() {
        com.elongatedorange.ophone.core.online.OnlineHarness h = sharingLive();
        assertTrue(drewMark(), "on the lock screen");
        unlock();
        assertTrue(drewMark(), "on the home screen");
        os.openApp("a");
        assertTrue(drewMark(), "over an app");
        ctx.notifications().post(new Notification("a", "Title", "Body", 0));
        assertTrue(drewMark(), "with a banner showing");
        h.online.locations().stopAll();
        assertFalse(drewMark());
    }

    @Test void tappingTheMarkOpensMaps() {
        sharingLive();
        unlock();
        os.openApp("a");
        os.tap(PhoneOS.MARK_X + 10, PhoneOS.MARK_Y + 10);
        assertEquals(PhoneOS.MAPS_APP_ID, os.foregroundAppId());
        assertEquals(List.of("open", "close"), a.events.stream().filter(e -> !e.startsWith("tap")).toList());
    }

    @Test void tappingTheMarkOnTheLockScreenUnlocksIntoMaps() {
        sharingLive();
        os.tap(PhoneOS.MARK_X + 10, PhoneOS.MARK_Y + 10);
        assertFalse(os.locked());
        assertEquals(PhoneOS.MAPS_APP_ID, os.foregroundAppId());
    }

    @Test void theMarkGoesWhenOnlineFeaturesAreTurnedOff() {
        sharingLive();
        ctx.settings = ctx.settings.withOnlineConsent(false);
        assertFalse(drewMark());
    }
}
