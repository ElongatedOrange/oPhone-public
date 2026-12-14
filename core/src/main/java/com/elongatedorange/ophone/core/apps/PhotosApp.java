package com.elongatedorange.ophone.core.apps;

import com.elongatedorange.ophone.core.data.Photo;
import com.elongatedorange.ophone.core.data.Settings;
import com.elongatedorange.ophone.core.online.Online;
import com.elongatedorange.ophone.core.online.OnlineStatus;
import com.elongatedorange.ophone.core.os.App;
import com.elongatedorange.ophone.core.os.PhoneContext;
import com.elongatedorange.ophone.core.ui.Align;
import com.elongatedorange.ophone.core.ui.Canvas;
import com.elongatedorange.ophone.core.ui.FontWeight;
import com.elongatedorange.ophone.core.ui.ImageRef;
import com.elongatedorange.ophone.core.ui.Theme;
import com.elongatedorange.ophone.protocol.S2C;
import java.time.Clock;
import java.util.List;
import java.util.UUID;
import java.util.function.Consumer;

public final class PhotosApp implements App {
    public static final String ID = "photos";

    static final int COLUMNS = 3;
    static final float GRID_X = 8, GRID_Y = 100, CELL_W = 112, CELL_H = 199, GAP = 4;
    static final float GRID_BOTTOM = Theme.SCREEN_H - Theme.HOME_BAR_H;
    private static final float CELL_RADIUS = 6;

    static final float VIEW_X = 30, VIEW_Y = 56, VIEW_W = 300, VIEW_H = 533;
    private static final float BUTTON_H = 40, BUTTON_RADIUS = 12;
    private static final float ROW1_Y = 604, ROW2_Y = 652;
    private static final float LEFT_X = 16, RIGHT_X = 188, HALF_W = 156, FULL_W = 328;
    static final float DELETE_X = LEFT_X + HALF_W / 2, DELETE_Y = ROW1_Y + BUTTON_H / 2;
    static final float WALLPAPER_X = RIGHT_X + HALF_W / 2, WALLPAPER_Y = ROW1_Y + BUTTON_H / 2;
    static final float SEND_X = LEFT_X + FULL_W / 2, SEND_Y = ROW2_Y + BUTTON_H / 2;
    static final float PICKER_Y = 100, PICKER_ROW_H = 52;
    private static final float PICKER_BACK_W = 160, PICKER_BACK_BOTTOM = 84;

    private final Clock clock;
    private final Consumer<UUID> openThread;
    private PhoneContext ctx;
    private List<Photo> photos = List.of();
    private float scroll;
    private Photo viewing;
    private boolean picking;
    private float pickerScroll;
    private List<S2C.Contact> pickerFriends = List.of();

    public PhotosApp() {
        this(Clock.systemUTC());
    }

    public PhotosApp(Clock clock) {
        this(clock, peer -> { });
    }

    public PhotosApp(Clock clock, Consumer<UUID> openThread) {
        this.clock = clock;
        this.openThread = openThread;
    }

    @Override public String id() { return ID; }

    @Override public String title() { return "Photos"; }

    @Override public ImageRef icon() { return new ImageRef.Builtin("app/photos"); }

    @Override
    public void onOpen(PhoneContext ctx) {
        this.ctx = ctx;
        viewing = null;
        picking = false;
        scroll = 0;
        refresh();
    }

    @Override
    public void onResume() {
        refresh();
    }

    private void refresh() {
        photos = ctx.photos().list();
        if (viewing != null && !photos.contains(viewing)) {
            viewing = null;
            picking = false;
        }
        clampScroll();
    }

    @Override
    public void draw(Canvas c, float partialTick) {
        c.fillRect(0, 0, Theme.SCREEN_W, Theme.SCREEN_H, Theme.BG);
        syncPicker();
        if (picking) {
            drawPicker(c);
        } else if (viewing != null) {
            drawViewer(c, viewing);
        } else {
            drawGrid(c);
        }
    }

    private void drawGrid(Canvas c) {
        c.text("Photos", 20, 54, 30, FontWeight.SEMIBOLD, Theme.TEXT, Align.LEFT);
        if (photos.isEmpty()) {
            c.text("No photos yet", Theme.SCREEN_W / 2f, 360, 17, FontWeight.REGULAR, Theme.TEXT_DIM, Align.CENTER);
            return;
        }
        c.pushClip(0, GRID_Y, Theme.SCREEN_W, GRID_BOTTOM - GRID_Y);
        for (int i = 0; i < photos.size(); i++) {
            float x = cellX(i), y = cellY(i);
            if (y + CELL_H > GRID_Y && y < GRID_BOTTOM) {
                c.image(new ImageRef.Photo(photos.get(i).id()), x, y, CELL_W, CELL_H, CELL_RADIUS);
            }
        }
        c.popClip();
    }

    private void drawViewer(Canvas c, Photo p) {
        c.image(new ImageRef.Photo(p.id()), VIEW_X, VIEW_Y, VIEW_W, VIEW_H, 0);
        button(c, LEFT_X, ROW1_Y, HALF_W, "Delete", Theme.DANGER);
        boolean current = ctx.settings().wallpaper().equals(wallpaperValue(p));
        button(c, RIGHT_X, ROW1_Y, HALF_W, current ? "Current wallpaper" : "Set as wallpaper",
                current ? Theme.TEXT_DIM : Theme.TEXT);
        if (canSend()) button(c, LEFT_X, ROW2_Y, FULL_W, "Send", Theme.TEXT);
    }

    private boolean canSend() {
        Online online = ctx.online();
        return online.gate().allowed() && online.status() == OnlineStatus.ONLINE
                && !online.contacts().friends().isEmpty();
    }

    private void syncPicker() {
        if (picking && (viewing == null || !canSend())) picking = false;
    }

    private void drawPicker(Canvas c) {
        c.text("‹ Back", 16, 54, 17, FontWeight.REGULAR, Theme.ACCENT, Align.LEFT);
        c.text("Send to", Theme.SCREEN_W / 2f, 54, 17, FontWeight.SEMIBOLD, Theme.TEXT, Align.CENTER);
        List<S2C.Contact> friends = pickerFriends;
        pickerScroll = Math.max(0, Math.min(pickerMaxScroll(friends.size()), pickerScroll));
        c.pushClip(0, PICKER_Y, Theme.SCREEN_W, GRID_BOTTOM - PICKER_Y);
        for (int i = 0; i < friends.size(); i++) {
            float y = PICKER_Y + i * PICKER_ROW_H - pickerScroll;
            if (y + PICKER_ROW_H <= PICKER_Y || y >= GRID_BOTTOM) continue;
            String name = friends.get(i).name() == null ? "" : MessagesApp.clean(friends.get(i).name()).strip();
            c.text(name.isEmpty() ? ContactsApp.UNKNOWN_PLAYER : name, 20, y + (PICKER_ROW_H - 17) / 2,
                    17, FontWeight.REGULAR, Theme.TEXT, Align.LEFT);
            c.fillRect(16, y + PICKER_ROW_H - 1, Theme.SCREEN_W - 16, 1, 0xFF2C2C2E);
        }
        c.popClip();
    }

    private static float pickerMaxScroll(int rows) {
        return Math.max(0, rows * PICKER_ROW_H - (GRID_BOTTOM - PICKER_Y));
    }

    private boolean tapPicker(float x, float y) {
        if (x < PICKER_BACK_W && y < PICKER_BACK_BOTTOM) {
            picking = false;
            return true;
        }
        if (y < PICKER_Y || y >= GRID_BOTTOM) return false;
        List<S2C.Contact> friends = pickerFriends;
        int i = (int) ((y - PICKER_Y + pickerScroll) / PICKER_ROW_H);
        if (i >= friends.size() || friends.get(i).uuid() == null) return false;
        UUID to = friends.get(i).uuid();
        ctx.online().messenger().sendPhoto(to, viewing.id());
        picking = false;
        openThread.accept(to);
        return true;
    }

    private static void button(Canvas c, float x, float y, float w, String label, int textArgb) {
        c.fillRoundRect(x, y, w, BUTTON_H, BUTTON_RADIUS, Theme.SURFACE);
        c.text(label, x + w / 2, y + (BUTTON_H - 16) / 2, 16, FontWeight.SEMIBOLD, textArgb, Align.CENTER);
    }

    private static float cellX(int i) {
        return GRID_X + (i % COLUMNS) * (CELL_W + GAP);
    }

    private float cellY(int i) {
        return GRID_Y + (i / COLUMNS) * (CELL_H + GAP) - scroll;
    }

    private float maxScroll() {
        int rows = (photos.size() + COLUMNS - 1) / COLUMNS;
        float content = rows == 0 ? 0 : rows * CELL_H + (rows - 1) * GAP;
        return Math.max(0, content - (GRID_BOTTOM - GRID_Y));
    }

    private void clampScroll() {
        scroll = Math.max(0, Math.min(maxScroll(), scroll));
    }

    @Override
    public boolean onScroll(float x, float y, float amount) {
        syncPicker();
        if (picking) {
            int rows = pickerFriends.size();
            pickerScroll = Math.max(0, Math.min(pickerMaxScroll(rows), pickerScroll - amount));
            return true;
        }
        if (viewing != null) return false;
        scroll -= amount;
        clampScroll();
        return true;
    }

    @Override
    public boolean onTap(float x, float y) {
        syncPicker();
        if (picking) return tapPicker(x, y);
        return viewing != null ? tapViewer(x, y) : tapGrid(x, y);
    }

    private boolean tapGrid(float x, float y) {
        if (y < GRID_Y || y >= GRID_BOTTOM) return false;
        for (int i = 0; i < photos.size(); i++) {
            float cx = cellX(i), cy = cellY(i);
            if (x >= cx && x < cx + CELL_W && y >= cy && y < cy + CELL_H) {
                viewing = photos.get(i);
                return true;
            }
        }
        return false;
    }

    private boolean tapViewer(float x, float y) {
        if (inside(x, y, LEFT_X, ROW1_Y, HALF_W)) {
            delete(viewing);
            return true;
        }
        if (inside(x, y, RIGHT_X, ROW1_Y, HALF_W)) {
            String value = wallpaperValue(viewing);
            SettingsApp.applyAndReport(ctx, s -> s.withWallpaper(value), ID, clock);
            return true;
        }
        if (canSend() && inside(x, y, LEFT_X, ROW2_Y, FULL_W)) {
            picking = true;
            pickerScroll = 0;
            pickerFriends = ctx.online().contacts().friends();
            return true;
        }
        return false;
    }

    private static boolean inside(float x, float y, float bx, float by, float bw) {
        return x >= bx && x < bx + bw && y >= by && y < by + BUTTON_H;
    }

    private void delete(Photo p) {
        ctx.photos().delete(p.id());
        refresh();
        if (photos.contains(p)) return;
        viewing = null;
        if (ctx.settings().wallpaper().equals(wallpaperValue(p))) {
            String fallback = Settings.defaults().wallpaper();
            SettingsApp.applyAndReport(ctx, s -> s.withWallpaper(fallback), ID, clock);
        }
    }

    private static String wallpaperValue(Photo p) {
        return LockScreen.PHOTO_PREFIX + p.id();
    }

    @Override
    public boolean onBack() {
        if (picking) {
            picking = false;
            return true;
        }
        if (viewing != null) {
            viewing = null;
            return true;
        }
        return false;
    }
}
