package com.elongatedorange.ophone.core.apps;

import com.elongatedorange.ophone.core.data.Photo;
import com.elongatedorange.ophone.core.data.PhotoIndex;
import com.elongatedorange.ophone.core.os.App;
import com.elongatedorange.ophone.core.os.Notification;
import com.elongatedorange.ophone.core.os.PhoneContext;
import com.elongatedorange.ophone.core.phone.CameraZoom;
import com.elongatedorange.ophone.core.ui.Align;
import com.elongatedorange.ophone.core.ui.Canvas;
import com.elongatedorange.ophone.core.ui.FontWeight;
import com.elongatedorange.ophone.core.ui.ImageRef;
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

    static final float VIEW_Y = Theme.STATUS_BAR_H;
    static final float VIEW_H = Theme.SCREEN_W * 16f / 9f;
    private static final float CONTROLS_Y = (VIEW_Y + VIEW_H + Theme.SCREEN_H - Theme.HOME_BAR_H) / 2f;
    static final float SHUTTER_X = Theme.SCREEN_W / 2f, SHUTTER_Y = CONTROLS_Y;
    private static final float SHUTTER_R = 30;
    static final float FLIP_X = 296, FLIP_Y = CONTROLS_Y;
    private static final float FLIP_R = 24;
    static final float THUMB_X = 64, THUMB_Y = CONTROLS_Y;
    private static final float THUMB_W = 32, THUMB_H = 57;
    static final float ZOOM_X = Theme.SCREEN_W / 2f, ZOOM_Y = VIEW_Y + VIEW_H - 36;
    private static final float ZOOM_W = 52, ZOOM_H = 26;
    private static final float TAP_SLOP = 8;

    private final Clock clock;
    private PhoneContext ctx;
    private ImageRef.Feed feed = ImageRef.Feed.REAR;
    private Photo lastPhoto;
    private boolean saving;
    private boolean paused;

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

    @Override
    public void onOpen(PhoneContext ctx) {
        this.ctx = ctx;
        paused = false;
        List<Photo> photos = ctx.photos().list();
        lastPhoto = photos.isEmpty() ? null : photos.get(0);
        ctx.cameraZoom().reset();
    }

    @Override
    public boolean onScroll(float x, float y, float amount) {
        if (paused || ctx == null) return false;
        ctx.cameraZoom().scroll(feed, amount);
        return true;
    }

    @Override public void onPause() { paused = true; }

    @Override public void onResume() { paused = false; }

    @Override
    public void draw(Canvas c, float partialTick) {
        c.fillRect(0, 0, Theme.SCREEN_W, Theme.SCREEN_H, Theme.BG);
        if (paused) {
            c.fillRect(0, VIEW_Y, Theme.SCREEN_W, VIEW_H, Theme.SURFACE);
            c.text("Camera paused", Theme.SCREEN_W / 2f, VIEW_Y + VIEW_H / 2f - 9, 18, FontWeight.SEMIBOLD,
                    Theme.TEXT_DIM, Align.CENTER);
        } else {
            c.image(new ImageRef.Live(feed), 0, VIEW_Y, Theme.SCREEN_W, VIEW_H, 0);
            String zoom = ctx == null ? "1x" : ctx.cameraZoom().label(feed);
            c.fillRoundRect(ZOOM_X - ZOOM_W / 2, ZOOM_Y - ZOOM_H / 2, ZOOM_W, ZOOM_H, ZOOM_H / 2, 0xA0000000);
            c.text(zoom, ZOOM_X, ZOOM_Y - 7, 13, FontWeight.SEMIBOLD, Theme.TEXT, Align.CENTER);
        }

        int shutter = saving ? Theme.TEXT_DIM : Theme.TEXT;
        circle(c, SHUTTER_X, SHUTTER_Y, SHUTTER_R, shutter);
        circle(c, SHUTTER_X, SHUTTER_Y, SHUTTER_R - 4, Theme.BG);
        circle(c, SHUTTER_X, SHUTTER_Y, SHUTTER_R - 7, shutter);

        circle(c, FLIP_X, FLIP_Y, FLIP_R, Theme.SURFACE);
        c.text("Flip", FLIP_X, FLIP_Y - 8, 14, FontWeight.SEMIBOLD, Theme.TEXT, Align.CENTER);

        float tx = THUMB_X - THUMB_W / 2, ty = THUMB_Y - THUMB_H / 2;
        if (lastPhoto != null) {
            c.image(new ImageRef.Photo(lastPhoto.id()), tx, ty, THUMB_W, THUMB_H, 4);
        } else {
            c.fillRoundRect(tx, ty, THUMB_W, THUMB_H, 4, Theme.SURFACE);
        }
    }

    private static void circle(Canvas c, float cx, float cy, float r, int argb) {
        c.fillRoundRect(cx - r, cy - r, 2 * r, 2 * r, r, argb);
    }

    @Override
    public boolean onTap(float x, float y) {
        if (near(x, y, SHUTTER_X, SHUTTER_Y, SHUTTER_R, SHUTTER_R)) {
            shutter();
            return true;
        }
        if (near(x, y, FLIP_X, FLIP_Y, FLIP_R, FLIP_R)) {
            feed = feed == ImageRef.Feed.REAR ? ImageRef.Feed.SELFIE : ImageRef.Feed.REAR;
            return true;
        }
        if (!paused && near(x, y, ZOOM_X, ZOOM_Y, ZOOM_W / 2, ZOOM_H / 2)) {
            ctx.cameraZoom().set(feed, 1f);
            return true;
        }
        if (lastPhoto != null && near(x, y, THUMB_X, THUMB_Y, THUMB_W / 2, THUMB_H / 2)) {
            ctx.openApp(PhotosApp.ID);
            return true;
        }
        return false;
    }

    private static boolean near(float x, float y, float cx, float cy, float halfW, float halfH) {
        return Math.abs(x - cx) <= halfW + TAP_SLOP && Math.abs(y - cy) <= halfH + TAP_SLOP;
    }

    private void shutter() {
        if (saving) return;
        saving = true;
        ctx.play("shutter");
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
            lastPhoto = saved.get();
        } else {
            context.notifications().post(new Notification(ID, SAVE_FAILED_TITLE, SAVE_FAILED_BODY, clock.millis()));
        }
    }
}
