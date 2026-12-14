package com.elongatedorange.ophone.core.apps;

import com.elongatedorange.ophone.core.data.Clip;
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
import java.util.ArrayList;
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
    record Item(Photo photo, Clip clip) {
        String id() { return clip != null ? clip.id() : photo.id(); }

        long takenAtMillis() { return clip != null ? clip.takenAtMillis() : photo.takenAtMillis(); }
    }

    static final float BAR_Y = VIEW_Y + VIEW_H + 5, BAR_H = 3;
    private static final int MILLIS_PER_TICK = 50;

    private List<Photo> photos = List.of();
    private List<Item> items = List.of();
    private Clip viewingClip;
    private boolean playing;
    private int playTicks;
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

    @Override
    public int screenDepth() {
        return viewing == null && viewingClip == null ? 0 : 1;
    }

    @Override public String id() { return ID; }

    @Override public String title() { return "Photos"; }

    @Override public ImageRef icon() { return new ImageRef.Builtin("app/photos"); }

    @Override
    public void onOpen(PhoneContext ctx) {
        this.ctx = ctx;
        viewing = null;
        viewingClip = null;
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
        List<Clip> clips = ctx.clips().list();
        List<Item> merged = new ArrayList<>();
        for (Photo p : photos) merged.add(new Item(p, null));
        for (Clip clip : clips) merged.add(new Item(null, clip));
        merged.sort((a, b) -> Long.compare(b.takenAtMillis(), a.takenAtMillis()));
        items = merged;
        if (viewing != null && !photos.contains(viewing)) {
            viewing = null;
            picking = false;
        }
        if (viewingClip != null && !clips.contains(viewingClip)) viewingClip = null;
        clampScroll();
    }

    @Override
    public void draw(Canvas c, float partialTick) {
        c.fillRect(0, 0, Theme.SCREEN_W, Theme.SCREEN_H, Theme.BG);
        syncPicker();
        if (picking) {
            drawPicker(c);
        } else if (viewingClip != null) {
            drawClip(c, viewingClip, partialTick);
        } else if (viewing != null) {
            drawViewer(c, viewing);
        } else {
            drawGrid(c);
        }
    }

    private void drawGrid(Canvas c) {
        c.text("Photos", 20, 54, 30, FontWeight.SEMIBOLD, Theme.TEXT, Align.LEFT);
        if (items.isEmpty()) {
            c.text("No photos yet", Theme.SCREEN_W / 2f, 360, 17, FontWeight.REGULAR, Theme.TEXT_DIM, Align.CENTER);
            return;
        }
        c.pushClip(0, GRID_Y, Theme.SCREEN_W, GRID_BOTTOM - GRID_Y);
        for (int i = 0; i < items.size(); i++) {
            float x = cellX(i), y = cellY(i);
            if (y + CELL_H > GRID_Y && y < GRID_BOTTOM) {
                Item item = items.get(i);
                c.image(new ImageRef.Photo(item.id()), x, y, CELL_W, CELL_H, CELL_RADIUS);
                if (item.clip() != null) {
                    c.fillRoundRect(x + CELL_W - 46, y + CELL_H - 26, 40, 20, 10, 0x99000000);
                    c.text(item.clip().length(), x + CELL_W - 26, y + CELL_H - 22, 12, FontWeight.SEMIBOLD,
                            Theme.TEXT, Align.CENTER);
                }
            }
        }
        c.popClip();
    }

    private long playedMillis(float partialTick) {
        return (long) ((playTicks + (playing ? partialTick : 0f)) * MILLIS_PER_TICK);
    }

    private void drawClip(Canvas c, Clip clip, float partialTick) {
        long at = playedMillis(partialTick);
        c.image(new ImageRef.Clip(clip.id(), clip.frameAt(at)), VIEW_X, VIEW_Y, VIEW_W, VIEW_H, 0);
        float done = clip.durationMillis() <= 0 ? 0f
                : Math.floorMod(at, clip.durationMillis()) / (float) clip.durationMillis();
        c.fillRoundRect(VIEW_X, BAR_Y, VIEW_W, BAR_H, BAR_H / 2, Theme.SURFACE);
        c.fillRoundRect(VIEW_X, BAR_Y, Math.max(BAR_H, VIEW_W * done), BAR_H, BAR_H / 2, Theme.TEXT);
        if (!playing) {
            float cx = VIEW_X + VIEW_W / 2, cy = VIEW_Y + VIEW_H / 2;
            c.fillRoundRect(cx - 34, cy - 34, 68, 68, 34, 0x99000000);
            for (int i = 0; i < 12; i++) {
                float h = 28f * (12 - i) / 12f;
                c.fillRect(cx - 9 + i * 2, cy - h / 2, 2, h, Theme.TEXT);
            }
        }
        button(c, LEFT_X, ROW1_Y, HALF_W, "Delete", Theme.DANGER);
        button(c, RIGHT_X, ROW1_Y, HALF_W, clip.length() + " video", Theme.TEXT_DIM);
    }

    @Override
    public void tick() {
        if (viewingClip != null && playing) playTicks++;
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
        int rows = (items.size() + COLUMNS - 1) / COLUMNS;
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
        if (viewing != null || viewingClip != null) return false;
        scroll -= amount;
        clampScroll();
        return true;
    }

    @Override
    public boolean onTap(float x, float y) {
        syncPicker();
        if (picking) return tapPicker(x, y);
        if (viewingClip != null) return tapClip(x, y);
        return viewing != null ? tapViewer(x, y) : tapGrid(x, y);
    }

    private boolean tapGrid(float x, float y) {
        if (y < GRID_Y || y >= GRID_BOTTOM) return false;
        for (int i = 0; i < items.size(); i++) {
            float cx = cellX(i), cy = cellY(i);
            if (x >= cx && x < cx + CELL_W && y >= cy && y < cy + CELL_H) {
                Item item = items.get(i);
                if (item.clip() != null) {
                    viewingClip = item.clip();
                    playing = true;
                    playTicks = 0;
                } else {
                    viewing = item.photo();
                }
                return true;
            }
        }
        return false;
    }

    private boolean tapClip(float x, float y) {
        if (inside(x, y, LEFT_X, ROW1_Y, HALF_W)) {
            Clip gone = viewingClip;
            viewingClip = null;
            ctx.clips().delete(gone.id());
            refresh();
            return true;
        }
        if (x >= VIEW_X && x < VIEW_X + VIEW_W && y >= VIEW_Y && y < VIEW_Y + VIEW_H) {
            playing = !playing;
            return true;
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
        if (viewingClip != null) {
            viewingClip = null;
            return true;
        }
        if (viewing != null) {
            viewing = null;
            return true;
        }
        return false;
    }
}
