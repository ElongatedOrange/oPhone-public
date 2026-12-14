package com.elongatedorange.ophone.core.apps;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.elongatedorange.ophone.core.data.Photo;
import com.elongatedorange.ophone.core.os.Notification;
import com.elongatedorange.ophone.core.testing.FakePhoneContext;
import com.elongatedorange.ophone.core.testing.RecordingCanvas;
import com.elongatedorange.ophone.core.ui.ImageRef;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class CameraAppTest {
    private static final byte[] PNG = {(byte) 0x89, 'P', 'N', 'G', 1, 2, 3};
    private static final Instant NOW = Instant.parse("2026-12-04T09:41:00Z");

    @TempDir Path dir;
    FakePhoneContext ctx;
    CameraApp app;

    @BeforeEach
    void setUp() {
        ctx = new FakePhoneContext(dir);
        app = new CameraApp(Clock.fixed(NOW, ZoneOffset.UTC));
        app.onOpen(ctx);
    }

    private void shutter() { assertTrue(app.onTap(CameraApp.SHUTTER_X, CameraApp.SHUTTER_Y)); }

    private void flip() { assertTrue(app.onTap(CameraApp.FLIP_X, CameraApp.FLIP_Y)); }

    private List<String> draw() {
        RecordingCanvas c = new RecordingCanvas();
        app.draw(c, 0f);
        return c.calls();
    }

    private void assertSaveFailedNotification() {
        List<Notification> all = ctx.notifications().all();
        assertEquals(1, all.size());
        Notification n = all.get(0);
        assertEquals("Couldn't save photo", n.title());
        assertEquals("camera", n.appId());
        assertEquals(NOW.toEpochMilli(), n.epochMillis());
        assertTrue(ctx.notifications().banner().isPresent());
    }

    @Test void idAndTitle() {
        assertEquals("camera", app.id());
        assertEquals("Camera", app.title());
    }

    @Test void viewfinderShowsTheRearFeed() {
        assertTrue(draw().contains("image(Live[feed=REAR], 0.0, 44.0, 360.0, 640.0, 0.0)"));
    }

    @Test void shutterSavesPhotoAndPlaysSound() {
        ctx.captureResult = Optional.of(PNG);

        shutter();

        List<Photo> photos = ctx.photos().list();
        assertEquals(1, photos.size());
        assertFalse(photos.get(0).selfie());
        assertEquals(List.of("shutter"), ctx.played);
        assertEquals(List.of(ImageRef.Feed.REAR), ctx.capturedFeeds);
        assertTrue(ctx.notifications().all().isEmpty());
    }

    @Test void savedPhotoBytesAreTheCapturedBytes() throws IOException {
        ctx.captureResult = Optional.of(PNG);

        shutter();

        Path file = ctx.photos().path(ctx.photos().list().get(0).id()).orElseThrow();
        assertArrayEquals(PNG, Files.readAllBytes(file));
    }

    @Test void flipSwitchesFeedAndSelfieFlag() {
        ctx.captureResult = Optional.of(PNG);

        flip();
        assertTrue(draw().contains("image(Live[feed=SELFIE], 0.0, 44.0, 360.0, 640.0, 0.0)"));
        shutter();

        assertEquals(List.of(ImageRef.Feed.SELFIE), ctx.capturedFeeds);
        assertTrue(ctx.photos().list().get(0).selfie());

        flip();
        assertTrue(draw().contains("image(Live[feed=REAR], 0.0, 44.0, 360.0, 640.0, 0.0)"));
    }

    @Test void captureFailurePostsNotification() {
        ctx.captureResult = Optional.empty();

        shutter();

        assertSaveFailedNotification();
        assertTrue(ctx.photos().list().isEmpty());
    }

    @Test void saveFailurePostsNotification() throws IOException {
        Files.writeString(dir.resolve("photos"), "not a directory");
        ctx.captureResult = Optional.of(PNG);

        shutter();

        assertSaveFailedNotification();
        assertTrue(ctx.photos().list().isEmpty());
    }

    @Test void asyncCaptureFailureStillPostsNotification() {
        ctx.deferred = true;
        ctx.captureResult = Optional.empty();

        shutter();
        assertTrue(ctx.notifications().all().isEmpty());
        ctx.runPending();

        assertSaveFailedNotification();
    }

    @Test void asyncSaveFailureStillPostsNotification() throws IOException {
        Files.writeString(dir.resolve("photos"), "not a directory");
        ctx.deferred = true;
        ctx.captureResult = Optional.of(PNG);

        shutter();
        ctx.runPending();

        assertSaveFailedNotification();
    }

    @Test void backgroundErrorPostsNotificationAndFreesTheShutter() {
        ctx.deferred = true;
        ctx.captureResult = Optional.of(PNG);
        ctx.backgroundError = new OutOfMemoryError("test");

        shutter();
        ctx.runPending();

        assertSaveFailedNotification();
        assertTrue(ctx.photos().list().isEmpty());

        ctx.backgroundError = null;
        shutter();
        ctx.runPending();
        assertEquals(2, ctx.capturedFeeds.size());
        assertEquals(1, ctx.photos().list().size());
    }

    @Test void shutterIsIgnoredWhileAPhotoIsBeingSaved() {
        ctx.deferred = true;
        ctx.captureResult = Optional.of(PNG);

        shutter();
        shutter();
        ctx.runPending();

        assertEquals(1, ctx.capturedFeeds.size());
        assertEquals(1, ctx.photos().list().size());

        shutter();
        ctx.runPending();
        assertEquals(2, ctx.photos().list().size());
    }

    @Test void thumbnailShowsLastPhotoAndOpensPhotos() {
        assertFalse(app.onTap(CameraApp.THUMB_X, CameraApp.THUMB_Y));
        assertTrue(ctx.openedApps.isEmpty());

        ctx.captureResult = Optional.of(PNG);
        shutter();
        String id = ctx.photos().list().get(0).id();

        assertTrue(draw().stream().anyMatch(call -> call.startsWith("image(Photo[id=" + id + "]")));
        assertTrue(app.onTap(CameraApp.THUMB_X, CameraApp.THUMB_Y));
        assertEquals(List.of("photos"), ctx.openedApps);
    }

    @Test void thumbnailShowsNewestExistingPhotoOnOpen() throws IOException {
        Photo older = ctx.photos().add(PNG, false);
        CameraApp reopened = new CameraApp(Clock.fixed(NOW, ZoneOffset.UTC));
        reopened.onOpen(ctx);

        RecordingCanvas c = new RecordingCanvas();
        reopened.draw(c, 0f);
        assertTrue(c.calls().stream().anyMatch(call -> call.startsWith("image(Photo[id=" + older.id() + "]")));
    }

    @Test void noLiveFeedIsRequestedWhilePausedAndItComesBackOnResume() {
        assertTrue(draw().stream().anyMatch(s -> s.startsWith("image(Live[")), "live while open");
        app.onPause();
        List<String> paused = draw();
        assertFalse(paused.stream().anyMatch(s -> s.startsWith("image(Live[")), paused.toString());
        assertTrue(paused.stream().anyMatch(s -> s.startsWith("text(Camera paused,")), "a static placeholder");
        app.onResume();
        assertTrue(draw().stream().anyMatch(s -> s.startsWith("image(Live[")), "live again after resume");
    }

    @Test void reopeningAfterAPausedCloseShowsTheLiveFeed() {
        app.onPause();
        app.onClose();
        app.onOpen(ctx);
        assertTrue(draw().stream().anyMatch(s -> s.startsWith("image(Live[")));
    }

    @Test
    void theWheelZoomsTheCameraShownAndThePillSaysHowFar() {
        assertTrue(draw().stream().anyMatch(c -> c.startsWith("text(1x, ")));
        assertTrue(app.onScroll(180, 300, 3 * com.elongatedorange.ophone.core.phone.CameraZoom.UNITS_PER_NOTCH));
        float z = ctx.zoom.zoom(ImageRef.Feed.REAR);
        assertTrue(z > 1.4f, String.valueOf(z));
        assertTrue(draw().stream().anyMatch(c -> c.startsWith("text(" + ctx.zoom.label(ImageRef.Feed.REAR) + ", ")));
        flip();
        assertEquals(1f, ctx.zoom.zoom(ImageRef.Feed.SELFIE), "the selfie camera has its own zoom");
        app.onScroll(180, 300, -com.elongatedorange.ophone.core.phone.CameraZoom.UNITS_PER_NOTCH);
        assertTrue(ctx.zoom.zoom(ImageRef.Feed.SELFIE) < 1f);
        assertEquals(z, ctx.zoom.zoom(ImageRef.Feed.REAR));
    }

    @Test
    void tappingThePillGoesBackTo1xAndReopeningResetsBoth() {
        app.onScroll(180, 300, 4 * com.elongatedorange.ophone.core.phone.CameraZoom.UNITS_PER_NOTCH);
        assertTrue(app.onTap(CameraApp.ZOOM_X, CameraApp.ZOOM_Y));
        assertEquals(1f, ctx.zoom.zoom(ImageRef.Feed.REAR));
        app.onScroll(180, 300, 4 * com.elongatedorange.ophone.core.phone.CameraZoom.UNITS_PER_NOTCH);
        app.onClose();
        app.onOpen(ctx);
        assertEquals(1f, ctx.zoom.zoom(ImageRef.Feed.REAR));
    }

    @Test
    void noZoomWhilePaused() {
        app.onPause();
        assertFalse(app.onScroll(180, 300, com.elongatedorange.ophone.core.phone.CameraZoom.UNITS_PER_NOTCH));
        assertEquals(1f, ctx.zoom.zoom(ImageRef.Feed.REAR));
    }
}
