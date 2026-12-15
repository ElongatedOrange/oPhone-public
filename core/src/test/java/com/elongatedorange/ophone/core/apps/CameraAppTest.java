package com.elongatedorange.ophone.core.apps;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.elongatedorange.ophone.core.data.Clip;
import com.elongatedorange.ophone.core.data.ClipFile;
import com.elongatedorange.ophone.core.data.Photo;
import com.elongatedorange.ophone.core.os.Notification;
import com.elongatedorange.ophone.core.phone.ClipRecorder;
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
        ctx.updateSettings(s -> s.withVoiceNoticeSeen(true));
        app = new CameraApp(Clock.fixed(NOW, ZoneOffset.UTC));
        app.onOpen(ctx);
    }

    @org.junit.jupiter.api.AfterEach
    void tearDown() {
        app.onClose();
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

    @Test void theViewfinderStaysLiveWhileThePhoneIsLowered() {
        assertTrue(draw().stream().anyMatch(s -> s.startsWith("image(Live[")), "live while open");
        app.onPause();
        List<String> lowered = draw();
        assertTrue(lowered.stream().anyMatch(s -> s.startsWith("image(Live[")), lowered.toString());
        assertFalse(lowered.stream().anyMatch(s -> s.startsWith("text(Camera paused,")));
        app.onResume();
        assertTrue(draw().stream().anyMatch(s -> s.startsWith("image(Live[")), "live after resume");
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

    private static java.nio.ByteBuffer frame(int shade) {
        byte[] rgba = new byte[ClipRecorder.WIDTH * ClipRecorder.HEIGHT * 4];
        java.util.Arrays.fill(rgba, (byte) shade);
        return java.nio.ByteBuffer.wrap(rgba);
    }

    private void record(int frames) {
        assertTrue(app.onTap(CameraApp.VIDEO_X, CameraApp.MODE_Y));
        shutter();
        assertTrue(app.recording());
        for (int i = 0; i < frames; i++) {
            ctx.nanos += 50_000_000L;
            ctx.frameSink.frame(frame(40 + i));
        }
    }

    @Test void photoIsTheModeItOpensInAndTheLabelsSwitchIt() {
        assertEquals(CameraApp.Mode.PHOTO, app.mode());
        assertTrue(app.onTap(CameraApp.VIDEO_X, CameraApp.MODE_Y));
        assertEquals(CameraApp.Mode.VIDEO, app.mode());
        assertTrue(draw().stream().anyMatch(s -> s.startsWith("text(00:00, ")), "the clock shows in video mode");
        assertTrue(app.onTap(CameraApp.PHOTO_X, CameraApp.MODE_Y));
        assertEquals(CameraApp.Mode.PHOTO, app.mode());
        assertFalse(draw().stream().anyMatch(s -> s.startsWith("text(00:00, ")));
    }

    @Test void recordingSavesAPlayableClipAndShowsItAsTheThumbnail() throws IOException {
        record(8);
        assertEquals(List.of("record_start"), ctx.played);
        short[] beep = new short[1200];
        java.util.Arrays.fill(beep, (short) 2000);
        ctx.frameSink.mixSound(2400, beep, 0.5f, 1f);
        assertEquals(8 * ClipFile.SOUND_RATE / 20 - ClipFile.SOUND_RATE / 20, ctx.frameSink.soundPosition());
        assertTrue(draw().stream().anyMatch(s -> s.endsWith(", " + CameraApp.RED + ")")), "the clock turns red");

        shutter();

        assertFalse(app.recording());
        assertEquals(null, ctx.frameSink, "the frames stop");
        List<Clip> clips = ctx.clips().list();
        assertEquals(1, clips.size());
        Clip clip = clips.get(0);
        assertTrue(clip.frames() >= 1 && clip.frames() <= 8, String.valueOf(clip.frames()));
        assertTrue(clip.durationMillis() > 0);
        assertFalse(clip.selfie());
        try (ClipFile.Reader reader = ClipFile.Reader.open(ctx.clips().path(clip.id()).orElseThrow())) {
            assertEquals(clip.frames(), reader.frames());
            assertEquals(ClipRecorder.WIDTH,
                    javax.imageio.ImageIO.read(new java.io.ByteArrayInputStream(reader.frame(0))).getWidth());
        }
        assertTrue(ctx.clips().poster(clip.id()).isPresent());
        try (ClipFile.Reader reader = ClipFile.Reader.open(ctx.clips().path(clip.id()).orElseThrow())) {
            short[] sound = reader.sound();
            assertEquals(clip.durationMillis() * ClipFile.SOUND_RATE / 1000, sound.length);
            assertEquals(1000, sound[2400], "the sound mixed in at a tenth of a second");
            assertEquals(0, sound[0]);
        }
        assertTrue(draw().stream().anyMatch(call -> call.startsWith("image(Photo[id=" + clip.id() + "]")));
        assertTrue(ctx.notifications().all().isEmpty());
    }

    @Test void recordingKeepsGoingWhileThePhoneIsLoweredAndStopsWhenTheAppCloses() {
        record(3);
        app.onPause();
        ctx.nanos += 50_000_000L;
        ctx.frameSink.frame(frame(90));
        assertTrue(app.recording());
        app.onClose();
        assertFalse(app.recording());
        assertEquals(1, ctx.clips().list().size());
    }

    @Test void aRecordingThatGetsNoFramesIsDroppedWithANotice() {
        record(0);
        shutter();
        assertTrue(ctx.clips().list().isEmpty());
        assertEquals("Couldn't save video", ctx.notifications().all().get(0).title());
    }

    @Test void aRecordingWhoseFramesStopEndsByItself() {
        record(3);
        ctx.nanos += ClipRecorder.STALLED_NANOS + 1;
        app.tick();
        assertFalse(app.recording());
        assertEquals(1, ctx.clips().list().size());
    }

    @Test void recordingIsRefusedWhileACallHasTheCamera() {
        ctx.framesAvailable = false;
        assertTrue(app.onTap(CameraApp.VIDEO_X, CameraApp.MODE_Y));
        shutter();
        assertFalse(app.recording());
        assertEquals("Can't record right now", ctx.notifications().all().get(0).title());
        assertTrue(ctx.clips().list().isEmpty());
    }

    @Test void theCameraCannotBeFlippedOrSwitchedWhileRecording() {
        record(2);
        flip();
        assertTrue(app.onTap(CameraApp.PHOTO_X, CameraApp.MODE_Y));
        assertEquals(CameraApp.Mode.VIDEO, app.mode());
        assertTrue(draw().contains("image(Live[feed=REAR], 0.0, 44.0, 360.0, 640.0, 0.0)"));
    }

    @Test void theTimerCountsDownBeforeThePhotoAndASecondPressCancelsIt() {
        ctx.captureResult = Optional.of(PNG);
        assertTrue(app.onTap(CameraApp.TIMER_X, CameraApp.TOP_Y));
        assertTrue(draw().stream().anyMatch(s -> s.startsWith("text(3s, ")));
        shutter();
        assertTrue(ctx.capturedFeeds.isEmpty(), "nothing is taken yet");
        assertTrue(draw().stream().anyMatch(s -> s.startsWith("text(3, ")));
        for (int i = 0; i < 59; i++) app.tick();
        assertTrue(ctx.capturedFeeds.isEmpty());
        app.tick();
        assertEquals(1, ctx.photos().list().size());

        shutter();
        assertEquals(60, app.countdownTicks());
        shutter();
        assertEquals(0, app.countdownTicks());
        for (int i = 0; i < 80; i++) app.tick();
        assertEquals(1, ctx.photos().list().size());
    }

    @Test void theGridButtonDrawsThirds() {
        long before = draw().stream().filter(s -> s.startsWith("fillRect(")).count();
        assertTrue(app.onTap(CameraApp.GRID_X, CameraApp.TOP_Y));
        assertEquals(before + 4, draw().stream().filter(s -> s.startsWith("fillRect(")).count());
    }

    @Test void theZoomStopsJumpStraightToTheirZoom() {
        assertTrue(app.onTap(CameraApp.ZOOM_X + CameraApp.ZOOM_STEP, CameraApp.ZOOM_Y));
        assertEquals(2f, ctx.zoom.zoom(ImageRef.Feed.REAR));
        assertTrue(app.onTap(CameraApp.ZOOM_X - CameraApp.ZOOM_STEP, CameraApp.ZOOM_Y));
        assertEquals(0.5f, ctx.zoom.zoom(ImageRef.Feed.REAR));
        assertTrue(draw().stream().anyMatch(c -> c.startsWith("text(0.5x, ")));
    }

    @Test void recordingStartsTheMicrophoneAndStoppingStopsIt() {
        ctx.updateSettings(s -> s.withMicrophone("USB Audio"));
        record(3);
        assertEquals(1, ctx.voice.starts);
        assertEquals("USB Audio", ctx.voice.device);
        shutter();
        assertEquals(1, ctx.voice.stops);
    }

    @Test void voiceFromTheMicrophoneEndsUpInTheClip() throws IOException {
        record(8);
        short[] said = new short[480];
        java.util.Arrays.fill(said, (short) 3000);
        ctx.voice.mixer.accept(said, 480);
        shutter();
        Clip clip = ctx.clips().list().get(0);
        try (ClipFile.Reader reader = ClipFile.Reader.open(ctx.clips().path(clip.id()).orElseThrow())) {
            short[] sound = reader.sound();
            int end = 7 * ClipFile.SOUND_RATE / 20;
            assertEquals(3000, sound[end - 1]);
            assertEquals(3000, sound[end - 480]);
            assertEquals(0, sound[end - 481]);
        }
    }

    @Test void withVoiceOffTheMicrophoneIsNeverOpened() {
        ctx.updateSettings(s -> s.withRecordVoice(false));
        record(3);
        assertEquals(0, ctx.voice.starts);
    }

    @Test void aMissingMicrophoneDoesNotStopTheRecording() {
        ctx.voice.available = false;
        record(3);
        shutter();
        assertEquals(1, ctx.clips().list().size());
        assertTrue(ctx.notifications().all().isEmpty());
    }

    @Test void closingTheAppStopsTheMicrophone() {
        record(3);
        app.onClose();
        assertEquals(1, ctx.voice.stops);
    }

    @Test void aStalledRecordingStopsTheMicrophone() {
        record(3);
        ctx.nanos += ClipRecorder.STALLED_NANOS + 1;
        app.tick();
        assertEquals(1, ctx.voice.stops);
    }

    @Test void theMicrophoneButtonTogglesVoiceInVideoModeOnly() {
        app.onTap(CameraApp.MIC_X, CameraApp.TOP_Y);
        assertTrue(ctx.settings().recordVoice());
        assertTrue(app.onTap(CameraApp.VIDEO_X, CameraApp.MODE_Y));
        assertTrue(app.onTap(CameraApp.MIC_X, CameraApp.TOP_Y));
        assertFalse(ctx.settings().recordVoice());
        assertTrue(app.onTap(CameraApp.MIC_X, CameraApp.TOP_Y));
        assertTrue(ctx.settings().recordVoice());
    }

    @Test void theMicrophoneButtonDoesNothingWhileRecording() {
        record(1);
        app.onTap(CameraApp.MIC_X, CameraApp.TOP_Y);
        assertTrue(ctx.settings().recordVoice());
    }

    private void reachTheVoiceNotice() {
        ctx.updateSettings(s -> s.withVoiceNoticeSeen(false));
        assertTrue(app.onTap(CameraApp.VIDEO_X, CameraApp.MODE_Y));
        shutter();
    }

    @Test void theFirstRecordingShowsTheVoiceNoticeInstead() {
        reachTheVoiceNotice();
        assertFalse(app.recording());
        assertTrue(app.voiceNoticeShowing());
        assertTrue(draw().stream().anyMatch(s -> s.startsWith("text(Videos now record your voice, ")));
        assertTrue(draw().stream().anyMatch(s -> s.startsWith("text(Record with voice, ")));
        assertTrue(draw().stream().anyMatch(s -> s.startsWith("text(Record without voice, ")));
    }

    @Test void choosingWithVoiceRecordsWithIt() {
        reachTheVoiceNotice();
        assertTrue(app.onTap(CameraApp.NOTICE_WITH_X, CameraApp.NOTICE_WITH_Y));
        assertFalse(app.voiceNoticeShowing());
        assertTrue(app.recording());
        assertTrue(ctx.settings().voiceNoticeSeen());
        assertTrue(ctx.settings().recordVoice());
        assertEquals(1, ctx.voice.starts);
    }

    @Test void choosingWithoutVoiceRecordsWithoutIt() {
        reachTheVoiceNotice();
        assertTrue(app.onTap(CameraApp.NOTICE_WITHOUT_X, CameraApp.NOTICE_WITHOUT_Y));
        assertTrue(app.recording());
        assertTrue(ctx.settings().voiceNoticeSeen());
        assertFalse(ctx.settings().recordVoice());
        assertEquals(0, ctx.voice.starts);
    }

    @Test void tapsElsewhereAreSwallowedWhileTheNoticeShows() {
        reachTheVoiceNotice();
        assertTrue(app.onTap(CameraApp.PHOTO_X, CameraApp.MODE_Y));
        assertEquals(CameraApp.Mode.VIDEO, app.mode());
        assertTrue(app.onTap(CameraApp.SHUTTER_X, CameraApp.SHUTTER_Y));
        assertFalse(app.recording());
        assertTrue(app.voiceNoticeShowing());
    }

    @Test void backDismissesTheNoticeWithoutRecordingOrDeciding() {
        reachTheVoiceNotice();
        assertTrue(app.onBack());
        assertFalse(app.voiceNoticeShowing());
        assertFalse(app.recording());
        assertFalse(ctx.settings().voiceNoticeSeen());
    }

    @Test void closingTheAppDismissesTheNotice() {
        reachTheVoiceNotice();
        app.onClose();
        assertFalse(app.voiceNoticeShowing());
    }

    @Test void theNoticeDoesNotShowForPhotos() {
        ctx.updateSettings(s -> s.withVoiceNoticeSeen(false));
        shutter();
        assertFalse(app.voiceNoticeShowing());
    }

    @Test void loweringThePhoneClosesTheMicrophoneAndRaisingItOpensItAgain() {
        record(3);
        app.onPause();
        assertEquals(1, ctx.voice.stops);
        assertEquals(null, ctx.voice.mixer);
        assertTrue(app.recording());
        app.onResume();
        assertEquals(2, ctx.voice.starts);
        assertTrue(ctx.voice.mixer != null);
    }

    @Test void raisingThePhoneDoesNotOpenTheMicrophoneWhenVoiceIsOff() {
        ctx.updateSettings(s -> s.withRecordVoice(false));
        record(3);
        app.onPause();
        app.onResume();
        assertEquals(0, ctx.voice.starts);
    }

    @Test void raisingThePhoneWithNothingRecordingLeavesTheMicrophoneAlone() {
        app.onPause();
        app.onResume();
        assertEquals(0, ctx.voice.starts);
    }
}
