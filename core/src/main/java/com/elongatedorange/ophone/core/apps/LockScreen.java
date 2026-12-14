package com.elongatedorange.ophone.core.apps;

import com.elongatedorange.ophone.core.data.Settings;
import com.elongatedorange.ophone.core.os.Notification;
import com.elongatedorange.ophone.core.ui.Align;
import com.elongatedorange.ophone.core.ui.Canvas;
import com.elongatedorange.ophone.core.ui.FontWeight;
import com.elongatedorange.ophone.core.ui.ImageRef;
import com.elongatedorange.ophone.core.ui.Theme;
import com.elongatedorange.ophone.core.ui.widgets.Label;
import java.time.Clock;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.util.List;

public final class LockScreen {
    public static final int MAX_LISTED = 4;
    private static final float LIST_X = 16, LIST_Y = 246, ROW_W = 328, ROW_H = 60, ROW_GAP = 8, ROW_PAD = 12;
    private static final int CARD_BG = 0xB3000000;
    private static final int BODY_COLOUR = 0xFFD1D1D6;

    private static final DateTimeFormatter HH_MM = DateTimeFormatter.ofPattern("HH:mm");
    public static final String PHOTO_PREFIX = "photo:";
    private static final String BUILTIN_PREFIX = "builtin:";

    private final Clock clock;

    public LockScreen(Clock clock) {
        this.clock = clock;
    }

    public static String clockText(Clock clock) {
        return HH_MM.format(ZonedDateTime.now(clock));
    }

    public static ImageRef wallpaperRef(String wallpaper) {
        if (wallpaper.startsWith(PHOTO_PREFIX)) {
            String id = wallpaper.substring(PHOTO_PREFIX.length());
            if (id.matches("[0-9a-f]{16}")) {
                return new ImageRef.Photo(id);
            }
        } else if (wallpaper.startsWith(BUILTIN_PREFIX) && wallpaper.length() > BUILTIN_PREFIX.length()) {
            return new ImageRef.Builtin(wallpaper.substring(BUILTIN_PREFIX.length()));
        }
        return new ImageRef.Builtin(Settings.defaults().wallpaper().substring(BUILTIN_PREFIX.length()));
    }

    public static void drawWallpaper(Canvas c, Settings settings) {
        c.image(wallpaperRef(settings.wallpaper()), 0, 0, Theme.SCREEN_W, Theme.SCREEN_H, 0);
    }

    public static int rowAt(float x, float y) {
        if (x < LIST_X || x >= LIST_X + ROW_W || y < LIST_Y) return -1;
        int i = (int) ((y - LIST_Y) / (ROW_H + ROW_GAP));
        float top = LIST_Y + i * (ROW_H + ROW_GAP);
        return i < MAX_LISTED && y < top + ROW_H ? i : -1;
    }

    public void draw(Canvas c, Settings settings, List<Notification> notifications) {
        drawWallpaper(c, settings);
        c.text(clockText(clock), Theme.SCREEN_W / 2f, 150, 72, FontWeight.SEMIBOLD, Theme.TEXT, Align.CENTER);
        for (int i = 0; i < Math.min(MAX_LISTED, notifications.size()); i++) {
            drawRow(c, notifications.get(i), LIST_Y + i * (ROW_H + ROW_GAP));
        }
        c.text("Tap to unlock", Theme.SCREEN_W / 2f, Theme.SCREEN_H - Theme.HOME_BAR_H - 60, 16,
                FontWeight.REGULAR, Theme.TEXT, Align.CENTER);
    }

    private static void drawRow(Canvas c, Notification n, float y) {
        c.fillRoundRect(LIST_X, y, ROW_W, ROW_H, 16, CARD_BG);
        float innerW = ROW_W - 2 * ROW_PAD;
        Label title = new Label(n.title(), 15, FontWeight.SEMIBOLD, Theme.TEXT, Align.LEFT);
        title.x = LIST_X + ROW_PAD;
        title.y = y + 8;
        title.w = innerW;
        title.h = 20;
        title.draw(c);
        Label body = new Label(n.body(), 14, FontWeight.REGULAR, BODY_COLOUR, Align.LEFT);
        body.x = title.x;
        body.y = y + 32;
        body.w = innerW;
        body.h = 20;
        body.draw(c);
    }
}
