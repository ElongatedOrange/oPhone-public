package com.elongatedorange.ophone.core.apps;

import com.elongatedorange.ophone.core.data.Clip;
import com.elongatedorange.ophone.core.data.Photo;
import com.elongatedorange.ophone.core.data.PhotoIndex;
import com.elongatedorange.ophone.core.os.App;
import com.elongatedorange.ophone.core.os.Notification;
import com.elongatedorange.ophone.core.os.PhoneContext;
import com.elongatedorange.ophone.core.phone.ClipRecorder;
import com.elongatedorange.ophone.core.phone.VoiceMixer;
import com.elongatedorange.ophone.core.ui.Align;
import com.elongatedorange.ophone.core.ui.Canvas;
import com.elongatedorange.ophone.core.ui.FontWeight;
import com.elongatedorange.ophone.core.ui.ImageRef;
import com.elongatedorange.ophone.core.ui.Motion;
import com.elongatedorange.ophone.core.ui.Theme;
import com.elongatedorange.ophone.protocol.AppCategory;
import java.io.IOException;
import java.time.Clock;
import java.util.List;
import java.util.Optional;

public final class CameraApp implements App {
    public static final String ID = "camera";
    static final String SAVE_FAILED_TITLE = "Couldn't save photo";
    private static final String SAVE_FAILED_BODY = "Your photo was not saved.";
    static final String VIDEO_FAILED_TITLE = "Couldn't save video";
    private static final String VIDEO_FAILED_BODY = "Your video was not saved.";
    static final String VIDEO_BUSY_TITLE = "Can't record right now";
    private static final String VIDEO_BUSY_BODY = "The camera is being used by a call.";

    enum Mode { PHOTO, VIDEO }

    static final float VIEW_Y = Theme.STATUS_BAR_H;
    static final float VIEW_H = Theme.SCREEN_W * 16f / 9f;
    private static final float VIEW_BOTTOM = VIEW_Y + VIEW_H;
    private static final float CONTROLS_Y = (VIEW_BOTTOM + Theme.SCREEN_H - Theme.HOME_BAR_H) / 2f;
    static final float SHUTTER_X = Theme.SCREEN_W / 2f, SHUTTER_Y = CONTROLS_Y;
    private static final float SHUTTER_R = 30;
    static final float FLIP_X = 304, FLIP_Y = CONTROLS_Y;
    private static final float FLIP_R = 22;
    static final float THUMB_X = 56, THUMB_Y = CONTROLS_Y;
    private static final float THUMB_SIZE = 44;
    static final float ZOOM_X = Theme.SCREEN_W / 2f, ZOOM_Y = VIEW_BOTTOM - 76;
    static final float ZOOM_STEP = 42;
    static final float[] ZOOM_STOPS = {0.5f, 1f, 2f};
    private static final String[] ZOOM_NAMES = {".5", "1", "2"};
    private static final float ZOOM_R = 15, ZOOM_ACTIVE_R = 19;
    static final float MODE_Y = VIEW_BOTTOM - 28, VIDEO_X = 138, PHOTO_X = 222;
    private static final float MODE_W = 70, MODE_H = 26;
    static final float TIMER_X = 34, GRID_X = 326, TOP_Y = VIEW_Y + 30;
    private static final float TOP_R = 17;
    static final float MIC_X = GRID_X - 44;
    private static final float NOTICE_X = 30, NOTICE_W = Theme.SCREEN_W - 2 * NOTICE_X, NOTICE_H = 232;
    private static final float NOTICE_Y = VIEW_Y + (VIEW_H - NOTICE_H) / 2;
    private static final float NOTICE_BUTTON_W = 260, NOTICE_BUTTON_H = 38;
    static final float NOTICE_WITH_X = Theme.SCREEN_W / 2f, NOTICE_WITH_Y = NOTICE_Y + 138;
    static final float NOTICE_WITHOUT_X = Theme.SCREEN_W / 2f, NOTICE_WITHOUT_Y = NOTICE_Y + 194;
    static final String VOICE_NOTICE_TITLE = "Videos now record your voice";
    static final String[] VOICE_NOTICE_BODY = {
        "Your microphone is recorded along with",
        "game sound. Anyone you send a video",
        "to will hear you."
    };
    static final String WITH_VOICE = "Record with voice", WITHOUT_VOICE = "Record without voice";
    static final float CLOCK_X = Theme.SCREEN_W / 2f, CLOCK_Y = TOP_Y;
    private static final float CLOCK_W = 72, CLOCK_H = 26;
    private static final float TAP_SLOP = 8;
    static final int[] TIMERS = {0, 3, 10};
    private static final int TICKS_PER_SECOND = 20;

    static final int YELLOW = 0xFFFFD60A, RED = 0xFFFF3B30;
    private static final int GLASS = 0x80000000, GLASS_ON = 0xB3000000, BUTTON = 0xFF2C2C2E;
    private static final int GRID_LINE = 0x59FFFFFF, SCRIM = 0x99000000;

    private final Clock clock;
    private PhoneContext ctx;
    private ImageRef.Feed feed = ImageRef.Feed.REAR;
    private Mode mode = Mode.PHOTO;
    private String lastId;
    private boolean saving;
    private boolean paused;
    private boolean grid;
    private int timer;
    private int countdownTicks;
    private ClipRecorder recorder;
    private boolean voiceNotice;
    private final Motion.Tween flash = new Motion.Tween(260);
    private final Motion.Tween squared = new Motion.Tween(180);
    private final Motion.Tween thumbPop = new Motion.Tween(320);

    public CameraApp() {
        this(Clock.systemUTC());
    }

    public CameraApp(Clock clock) {
        this.clock = clock;
    }

    @Override public String id() { return ID; }

    @Override public AppCategory category() { return AppCategory.CAMERA; }

    @Override public String title() { return "Camera"; }

    @Override public ImageRef icon() { return new ImageRef.Builtin("app/camera"); }

    Mode mode() { return mode; }

    boolean recording() { return recorder != null; }

    int countdownTicks() { return countdownTicks; }

    boolean voiceNoticeShowing() { return voiceNotice; }

    @Override
    public void onOpen(PhoneContext ctx) {
        this.ctx = ctx;
        paused = false;
        countdownTicks = 0;
        lastId = newest(ctx);
        ctx.cameraZoom().reset();
    }

    private static String newest(PhoneContext ctx) {
        List<Photo> photos = ctx.photos().list();
        List<Clip> clips = ctx.clips().list();
        Photo photo = photos.isEmpty() ? null : photos.get(0);
        Clip clip = clips.isEmpty() ? null : clips.get(0);
        if (photo == null) return clip == null ? null : clip.id();
        if (clip == null) return photo.id();
        return clip.takenAtMillis() > photo.takenAtMillis() ? clip.id() : photo.id();
    }

    @Override
    public void onClose() {
        countdownTicks = 0;
        voiceNotice = false;
        if (recorder != null) stopRecording();
    }

    @Override
    public boolean onScroll(float x, float y, float amount) {
        if (paused || ctx == null) return false;
        ctx.cameraZoom().scroll(feed, amount);
        return true;
    }

    @Override
    public boolean onBack() {
        if (!voiceNotice) return false;
        voiceNotice = false;
        return true;
    }

    @Override
    public void onPause() {
        paused = true;
        if (recorder != null) ctx.voice().stop();
    }

    @Override
    public void onResume() {
        paused = false;
        if (recorder != null) startVoice(ctx, recorder);
    }

    private static void startVoice(PhoneContext context, ClipRecorder into) {
        if (context.settings().recordVoice()) {
            context.voice().start(context.settings().microphone(), new VoiceMixer(into));
        }
    }

    @Override
    public void tick() {
        watchRecording();
        if (countdownTicks <= 0) return;
        countdownTicks--;
        if (countdownTicks == 0) {
            fire();
        } else if (countdownTicks % TICKS_PER_SECOND == 0) {
            ctx.play("noteblock");
        }
    }

    private void watchRecording() {
        if (recorder != null && (recorder.full() || recorder.stalled())) stopRecording();
    }

    @Override
    public void draw(Canvas c, float partialTick) {
        watchRecording();
        c.fillRect(0, 0, Theme.SCREEN_W, Theme.SCREEN_H, 0xFF000000);
        c.image(new ImageRef.Live(feed), 0, VIEW_Y, Theme.SCREEN_W, VIEW_H, 0);
        if (grid) drawGrid(c);
        float flashed = flash.value();
        if (flashed > 0.01f) c.fillRect(0, VIEW_Y, Theme.SCREEN_W, VIEW_H, Motion.fade(0xFF000000, flashed));
        c.gradient(0, VIEW_BOTTOM - 130, Theme.SCREEN_W, 130, 0x00000000, SCRIM);
        drawTop(c);
        drawZoom(c);
        drawModes(c);
        if (countdownTicks > 0) {
            String left = String.valueOf((countdownTicks + TICKS_PER_SECOND - 1) / TICKS_PER_SECOND);
            c.text(left, Theme.SCREEN_W / 2f, VIEW_Y + VIEW_H / 2f - 70, 120, FontWeight.SEMIBOLD, 0xE6FFFFFF,
                    Align.CENTER);
        }
        drawShutter(c);
        drawFlip(c);
        drawThumb(c);
        if (voiceNotice) drawVoiceNotice(c);
    }

    private void drawVoiceNotice(Canvas c) {
        c.fillRect(0, 0, Theme.SCREEN_W, Theme.SCREEN_H, SCRIM);
        c.fillRoundRect(NOTICE_X, NOTICE_Y, NOTICE_W, NOTICE_H, 18, Theme.SURFACE);
        float middle = Theme.SCREEN_W / 2f;
        c.text(VOICE_NOTICE_TITLE, middle, NOTICE_Y + 22, 17, FontWeight.SEMIBOLD, Theme.TEXT, Align.CENTER);
        for (int i = 0; i < VOICE_NOTICE_BODY.length; i++) {
            c.text(VOICE_NOTICE_BODY[i], middle, NOTICE_Y + 54 + i * 18, 13, FontWeight.REGULAR, Theme.TEXT_DIM,
                    Align.CENTER);
        }
        noticeButton(c, NOTICE_WITH_X, NOTICE_WITH_Y, WITH_VOICE, YELLOW, 0xFF000000);
        noticeButton(c, NOTICE_WITHOUT_X, NOTICE_WITHOUT_Y, WITHOUT_VOICE, BUTTON, Theme.TEXT);
    }

    private static void noticeButton(Canvas c, float cx, float cy, String label, int fill, int ink) {
        c.fillRoundRect(cx - NOTICE_BUTTON_W / 2, cy - NOTICE_BUTTON_H / 2, NOTICE_BUTTON_W, NOTICE_BUTTON_H,
                NOTICE_BUTTON_H / 2, fill);
        c.text(label, cx, cy - 9, 15, FontWeight.SEMIBOLD, ink, Align.CENTER);
    }

    private void drawMic(Canvas c) {
        boolean on = ctx != null && ctx.settings().recordVoice();
        circle(c, MIC_X, TOP_Y, TOP_R, on ? GLASS_ON : GLASS);
        int ink = on ? YELLOW : Theme.TEXT;
        c.fillRoundRect(MIC_X - 3, TOP_Y - 9, 6, 11, 3, ink);
        c.fillRect(MIC_X - 0.75f, TOP_Y + 3, 1.5f, 4, ink);
        c.fillRect(MIC_X - 4, TOP_Y + 7, 8, 1.5f, ink);
        if (on) return;
        for (float along = -8; along <= 8; along += 1.5f) {
            c.fillRect(MIC_X + along - 0.9f, TOP_Y + along - 0.9f, 1.8f, 1.8f, RED);
        }
    }

    private void drawGrid(Canvas c) {
        for (int i = 1; i <= 2; i++) {
            c.fillRect(Theme.SCREEN_W * i / 3f - 0.5f, VIEW_Y, 1, VIEW_H, GRID_LINE);
            c.fillRect(0, VIEW_Y + VIEW_H * i / 3f - 0.5f, Theme.SCREEN_W, 1, GRID_LINE);
        }
    }

    private void drawTop(Canvas c) {
        boolean timed = timer > 0;
        circle(c, TIMER_X, TOP_Y, TOP_R, timed ? GLASS_ON : GLASS);
        if (timed) {
            c.text(timer + "s", TIMER_X, TOP_Y - 7, 13, FontWeight.SEMIBOLD, YELLOW, Align.CENTER);
        } else {
            circle(c, TIMER_X, TOP_Y, 9, Theme.TEXT);
            circle(c, TIMER_X, TOP_Y, 7.4f, 0xFF1C1C1E);
            c.fillRect(TIMER_X - 0.8f, TOP_Y - 5.5f, 1.6f, 6, Theme.TEXT);
            c.fillRect(TIMER_X - 0.8f, TOP_Y - 0.8f, 5, 1.6f, Theme.TEXT);
        }
        circle(c, GRID_X, TOP_Y, TOP_R, grid ? GLASS_ON : GLASS);
        int lines = grid ? YELLOW : Theme.TEXT;
        for (int i = -1; i <= 1; i += 2) {
            c.fillRect(GRID_X + i * 3.5f - 0.75f, TOP_Y - 9, 1.5f, 18, lines);
            c.fillRect(GRID_X - 9, TOP_Y + i * 3.5f - 0.75f, 18, 1.5f, lines);
        }
        if (mode == Mode.VIDEO) {
            drawMic(c);
            boolean live = recorder != null;
            c.fillRoundRect(CLOCK_X - CLOCK_W / 2, CLOCK_Y - CLOCK_H / 2, CLOCK_W, CLOCK_H, 7, live ? RED : GLASS);
            c.text(stamp(live ? recorder.millis() : 0), CLOCK_X, CLOCK_Y - 8, 15, FontWeight.SEMIBOLD, Theme.TEXT,
                    Align.CENTER);
        }
    }

    static String stamp(long millis) {
        long seconds = millis / 1000;
        return String.format(java.util.Locale.ROOT, "%02d:%02d", seconds / 60, seconds % 60);
    }

    private int activeStop() {
        float zoom = ctx == null ? 1f : ctx.cameraZoom().zoom(feed);
        int active = 0;
        for (int i = 0; i < ZOOM_STOPS.length; i++) {
            if (zoom >= ZOOM_STOPS[i]) active = i;
        }
        return active;
    }

    private static float stopX(int i) {
        return ZOOM_X + (i - 1) * ZOOM_STEP;
    }

    private void drawZoom(Canvas c) {
        int active = activeStop();
        for (int i = 0; i < ZOOM_STOPS.length; i++) {
            boolean on = i == active;
            circle(c, stopX(i), ZOOM_Y, on ? ZOOM_ACTIVE_R : ZOOM_R, on ? GLASS_ON : GLASS);
            String label = on ? (ctx == null ? "1x" : ctx.cameraZoom().label(feed)) : ZOOM_NAMES[i];
            float size = on ? 12 : 11;
            c.text(label, stopX(i), ZOOM_Y - size / 2 - 1, size, FontWeight.SEMIBOLD, on ? YELLOW : Theme.TEXT,
                    Align.CENTER);
        }
    }

    private void drawModes(Canvas c) {
        float x = mode == Mode.VIDEO ? VIDEO_X : PHOTO_X;
        c.fillRoundRect(x - MODE_W / 2, MODE_Y - MODE_H / 2, MODE_W, MODE_H, MODE_H / 2, GLASS);
        c.text("VIDEO", VIDEO_X, MODE_Y - 7.5f, 13, FontWeight.SEMIBOLD, mode == Mode.VIDEO ? YELLOW : Theme.TEXT,
                Align.CENTER);
        c.text("PHOTO", PHOTO_X, MODE_Y - 7.5f, 13, FontWeight.SEMIBOLD, mode == Mode.PHOTO ? YELLOW : Theme.TEXT,
                Align.CENTER);
    }

    private void drawShutter(Canvas c) {
        circle(c, SHUTTER_X, SHUTTER_Y, SHUTTER_R, Theme.TEXT);
        circle(c, SHUTTER_X, SHUTTER_Y, SHUTTER_R - 3.5f, 0xFF000000);
        if (mode == Mode.PHOTO) {
            circle(c, SHUTTER_X, SHUTTER_Y, SHUTTER_R - 6, saving ? Theme.TEXT_DIM : Theme.TEXT);
            return;
        }
        squared.target(recorder != null ? 1f : 0f);
        float t = Motion.easeInOut(squared.value());
        float half = Motion.lerp(SHUTTER_R - 6, 11, t), radius = Motion.lerp(SHUTTER_R - 6, 5, t);
        c.fillRoundRect(SHUTTER_X - half, SHUTTER_Y - half, 2 * half, 2 * half, radius,
                saving ? Motion.mix(RED, 0xFF000000, 0.45f) : RED);
    }

    private void drawFlip(Canvas c) {
        int ink = recorder != null ? Theme.TEXT_DIM : Theme.TEXT;
        circle(c, FLIP_X, FLIP_Y, FLIP_R, BUTTON);
        circle(c, FLIP_X, FLIP_Y, 11, ink);
        circle(c, FLIP_X, FLIP_Y, 9.2f, BUTTON);
        c.fillRect(FLIP_X + 5, FLIP_Y - 13, 8, 8, BUTTON);
        c.fillRect(FLIP_X - 13, FLIP_Y + 5, 8, 8, BUTTON);
        arrow(c, FLIP_X + 8.5f, FLIP_Y - 5.5f, 1, ink);
        arrow(c, FLIP_X - 8.5f, FLIP_Y + 5.5f, -1, ink);
    }

    private static void arrow(Canvas c, float x, float y, int down, int argb) {
        for (int i = 0; i < 4; i++) {
            float w = 8 - 2 * i;
            c.fillRect(x - w / 2, y + down * i * 1.5f - 0.75f, w, 1.5f, argb);
        }
    }

    private void drawThumb(Canvas c) {
        float pop = thumbPop.value();
        float size = THUMB_SIZE * (1f - 0.22f * pop * (1f - pop) * 4f);
        float tx = THUMB_X - size / 2, ty = THUMB_Y - size / 2;
        if (lastId != null) {
            c.image(new ImageRef.Photo(lastId), tx, ty, size, size, 9);
        } else {
            c.fillRoundRect(tx, ty, size, size, 9, BUTTON);
        }
    }

    private static void circle(Canvas c, float cx, float cy, float r, int argb) {
        c.fillRoundRect(cx - r, cy - r, 2 * r, 2 * r, r, argb);
    }

    @Override
    public boolean onTap(float x, float y) {
        if (voiceNotice) {
            if (near(x, y, NOTICE_WITH_X, NOTICE_WITH_Y, NOTICE_BUTTON_W / 2, NOTICE_BUTTON_H / 2)) {
                answerVoiceNotice(true);
            } else if (near(x, y, NOTICE_WITHOUT_X, NOTICE_WITHOUT_Y, NOTICE_BUTTON_W / 2, NOTICE_BUTTON_H / 2)) {
                answerVoiceNotice(false);
            }
            return true;
        }
        if (near(x, y, SHUTTER_X, SHUTTER_Y, SHUTTER_R, SHUTTER_R)) {
            shutter();
            return true;
        }
        if (near(x, y, FLIP_X, FLIP_Y, FLIP_R, FLIP_R)) {
            if (recorder == null && countdownTicks == 0) {
                feed = feed == ImageRef.Feed.REAR ? ImageRef.Feed.SELFIE : ImageRef.Feed.REAR;
            }
            return true;
        }
        if (lastId != null && near(x, y, THUMB_X, THUMB_Y, THUMB_SIZE / 2, THUMB_SIZE / 2)) {
            ctx.openApp(PhotosApp.ID);
            return true;
        }
        if (near(x, y, TIMER_X, TOP_Y, TOP_R, TOP_R)) {
            int at = 0;
            for (int i = 0; i < TIMERS.length; i++) {
                if (TIMERS[i] == timer) at = i;
            }
            timer = TIMERS[(at + 1) % TIMERS.length];
            return true;
        }
        if (near(x, y, GRID_X, TOP_Y, TOP_R, TOP_R)) {
            grid = !grid;
            return true;
        }
        if (mode == Mode.VIDEO && near(x, y, MIC_X, TOP_Y, TOP_R, TOP_R)) {
            if (recorder == null && !saving && countdownTicks == 0) {
                ctx.updateSettings(s -> s.withRecordVoice(!s.recordVoice()));
            }
            return true;
        }
        if (Math.abs(y - MODE_Y) <= MODE_H / 2 + TAP_SLOP) {
            if (Math.abs(x - VIDEO_X) <= MODE_W / 2) return choose(Mode.VIDEO);
            if (Math.abs(x - PHOTO_X) <= MODE_W / 2) return choose(Mode.PHOTO);
        }
        if (!paused && Math.abs(y - ZOOM_Y) <= ZOOM_ACTIVE_R + TAP_SLOP) {
            for (int i = 0; i < ZOOM_STOPS.length; i++) {
                if (Math.abs(x - stopX(i)) <= ZOOM_STEP / 2) {
                    ctx.cameraZoom().set(feed, ZOOM_STOPS[i]);
                    return true;
                }
            }
        }
        return false;
    }

    private boolean choose(Mode wanted) {
        if (recorder == null && !saving && countdownTicks == 0) mode = wanted;
        return true;
    }

    private static boolean near(float x, float y, float cx, float cy, float halfW, float halfH) {
        return Math.abs(x - cx) <= halfW + TAP_SLOP && Math.abs(y - cy) <= halfH + TAP_SLOP;
    }

    private void shutter() {
        if (countdownTicks > 0) {
            countdownTicks = 0;
            return;
        }
        if (recorder != null) {
            stopRecording();
            return;
        }
        if (saving) return;
        if (timer > 0) {
            countdownTicks = timer * TICKS_PER_SECOND;
            ctx.play("noteblock");
            return;
        }
        fire();
    }

    private void fire() {
        if (mode == Mode.VIDEO) {
            if (ctx.settings().voiceNoticeSeen()) {
                startRecording();
            } else {
                voiceNotice = true;
            }
        } else {
            takePhoto();
        }
    }

    private void takePhoto() {
        if (saving) return;
        saving = true;
        ctx.play("shutter");
        flash.snap(1f);
        flash.target(0f);
        boolean selfie = feed == ImageRef.Feed.SELFIE;
        PhoneContext context = ctx;
        context.capture(feed, png -> {
            if (png.isEmpty()) {
                finish(context, Optional.empty());
                return;
            }
            PhotoIndex photos = context.photos();
            context.background(() -> save(photos, png.get(), selfie), saved -> finish(context, saved));
        });
    }

    private static Photo save(PhotoIndex photos, byte[] png, boolean selfie) {
        try {
            return photos.add(png, selfie);
        } catch (IOException e) {
            return null;
        }
    }

    private void finish(PhoneContext context, Optional<Photo> saved) {
        saving = false;
        if (saved.isPresent()) {
            show(saved.get().id());
        } else {
            context.notifications().post(new Notification(ID, SAVE_FAILED_TITLE, SAVE_FAILED_BODY, clock.millis()));
        }
    }

    private void show(String id) {
        lastId = id;
        thumbPop.snap(0f);
        thumbPop.target(1f);
    }

    private void answerVoiceNotice(boolean withVoice) {
        voiceNotice = false;
        ctx.updateSettings(s -> s.withVoiceNoticeSeen(true).withRecordVoice(withVoice));
        startRecording();
    }

    private void startRecording() {
        if (recorder != null || saving) return;
        PhoneContext context = ctx;
        context.play("record_start");
        ClipRecorder started;
        try {
            started = ClipRecorder.start(context.clips(), feed == ImageRef.Feed.SELFIE, clock.millis(),
                    context::nanoTime);
        } catch (IOException | RuntimeException e) {
            context.notifications().post(new Notification(ID, VIDEO_FAILED_TITLE, VIDEO_FAILED_BODY, clock.millis()));
            return;
        }
        if (!context.startFrames(feed, ClipRecorder.WIDTH, ClipRecorder.HEIGHT, ClipRecorder.FPS, started)) {
            context.background(started::finish, discarded -> { });
            context.notifications().post(new Notification(ID, VIDEO_BUSY_TITLE, VIDEO_BUSY_BODY, clock.millis()));
            return;
        }
        recorder = started;
        if (!paused) startVoice(context, started);
    }

    private void stopRecording() {
        ClipRecorder stopping = recorder;
        if (stopping == null) return;
        recorder = null;
        saving = true;
        PhoneContext context = ctx;
        context.voice().stop();
        context.stopFrames();
        context.play("record_stop");
        context.background(stopping::finish, saved -> {
            saving = false;
            if (saved.isPresent()) {
                show(saved.get().id());
            } else {
                context.notifications().post(
                        new Notification(ID, VIDEO_FAILED_TITLE, VIDEO_FAILED_BODY, clock.millis()));
            }
        });
    }
}
