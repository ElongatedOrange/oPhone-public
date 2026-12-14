package com.elongatedorange.ophone.core.games.dash;

import com.elongatedorange.ophone.core.data.DashStore;
import com.elongatedorange.ophone.core.games.GameScreen;
import com.elongatedorange.ophone.core.games.dash.DashHud.Area;
import com.elongatedorange.ophone.core.ui.Align;
import com.elongatedorange.ophone.core.ui.Canvas;
import com.elongatedorange.ophone.core.ui.FontWeight;
import com.elongatedorange.ophone.core.ui.Theme;
import com.elongatedorange.ophone.core.ui.scene.Box;
import com.elongatedorange.ophone.core.ui.scene.Camera;
import com.elongatedorange.ophone.core.ui.scene.Mat4;
import com.elongatedorange.ophone.core.ui.scene.Scene3D;
import com.elongatedorange.ophone.core.ui.scene.Vec3;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;

final class DashShopScreen implements GameScreen {
    enum Tab { CHASERS, MOUNTS, UPGRADES, ITEMS }

    static final String UNREADABLE = "Your Dash save can't be read";
    static final float SPIN = 0.03f;
    static final int CONFIRM_TICKS = 60;

    static final List<Chaser> CHASERS = List.of(Chaser.ZOMBIE, Chaser.SKELETON, Chaser.CREEPER, Chaser.ENDERMAN,
            Chaser.WITHER, Chaser.WARDEN);
    static final List<Mount> MOUNTS = List.of(Mount.PIG, Mount.HORSE, Mount.CAMEL, Mount.STRIDER);

    private static final String TOO_FEW = "Too few ◆", MAX = "Max", UNAVAILABLE = "Unavailable";
    private static final float TWO_PI = (float) (2 * Math.PI);

    private static final float PAD = 16, RIGHT = Theme.SCREEN_W - PAD, WIDE = Theme.SCREEN_W - 2 * PAD;
    private static final Area BACK = new Area(0, Theme.STATUS_BAR_H, 200, 44);
    static final float BACK_X = 40, BACK_Y = 66;
    private static final float BACK_TEXT_Y = 54, TITLE_Y = 92, TITLE_SIZE = 30, WALLET_Y = 100, WALLET_SIZE = 18;

    private static final float TABS_Y = 136, TABS_H = 36, TAB_W = WIDE / 4, TAB_SIZE = 15;
    static final float TAB_Y = TABS_Y + TABS_H / 2;
    private static final float BANNER_Y = 184, BANNER_SIZE = 15;

    private static final Area VIEW = new Area(PAD, 212, WIDE, 324);
    private static final float NAV_TOP = 548, NAV_H = 48, ARROW_W = 56;
    private static final Area PREV = new Area(PAD, NAV_TOP, ARROW_W, NAV_H);
    private static final Area NEXT = new Area(RIGHT - ARROW_W, NAV_TOP, ARROW_W, NAV_H);
    static final float PREV_X = PREV.x() + ARROW_W / 2, NEXT_X = NEXT.x() + ARROW_W / 2, NAV_Y = NAV_TOP + NAV_H / 2;
    private static final float NAME_Y = 552, NAME_SIZE = 22, COUNT_Y = 580, COUNT_SIZE = 13, ARROW_SIZE = 28;
    private static final float STATUS_Y = 608, STATUS_SIZE = 15;
    private static final Area ACTION = new Area(PAD, 636, WIDE, 52);
    static final float ACTION_X = ACTION.x() + ACTION.w() / 2, ACTION_Y = ACTION.y() + ACTION.h() / 2;
    private static final float ACTION_SIZE = 17;

    private static final float ROWS_TOP = 212, ROW_H = 76, ROW_STEP = 88, ICON = 40, ROW_TEXT_X = 68;
    private static final float ROW_NAME_SIZE = 17, ROW_LINE_SIZE = 13, ROW_LABEL_SIZE = 15;
    private static final float PIP_W = 18, PIP_H = 8, PIP_STEP = 24;
    private static final float ROW_BUTTON_W = 148, ROW_BUTTON_H = 44;
    static final float ROW_BUTTON_X = RIGHT - ROW_BUTTON_W / 2;

    private static final int RAISED = 0xFF48484A, QUIET = 0xFF2C2C2E, PIP_OFF = 0xFF3A3A3C, INK = 0xFF1C1C1E;
    private static final int SKY = 0xFF8FB4E8;

    static float rowButtonY(int row) {
        return rowTop(row) + ROW_H / 2;
    }

    static float tabX(Tab tab) {
        return PAD + TAB_W * tab.ordinal() + TAB_W / 2;
    }

    private static float rowTop(int row) {
        return ROWS_TOP + ROW_STEP * row;
    }

    private static Area tabArea(Tab tab) {
        return new Area(PAD + TAB_W * tab.ordinal(), TABS_Y, TAB_W, TABS_H);
    }

    private static Area rowButton(int row) {
        return new Area(RIGHT - ROW_BUTTON_W, rowTop(row) + (ROW_H - ROW_BUTTON_H) / 2, ROW_BUTTON_W, ROW_BUTTON_H);
    }

    private final DashStore store;
    private final DashShop shop;
    private final Runnable leave;
    private final Map<Object, Turntable> turntables = new HashMap<>();
    private Tab tab = Tab.CHASERS;
    private int chaser, mount;
    private float angle;
    private String asking;
    private int askingTicks;

    DashShopScreen(DashStore store, DashShop shop, Runnable leave) {
        this.store = Objects.requireNonNull(store, "store");
        this.shop = Objects.requireNonNull(shop, "shop");
        this.leave = Objects.requireNonNull(leave, "leave");
        chaser = Math.max(0, CHASERS.indexOf(store.chaser()));
        mount = Math.max(0, MOUNTS.indexOf(store.mount()));
    }

    Tab tab() { return tab; }

    Chaser chaser() { return CHASERS.get(chaser); }

    Mount mount() { return MOUNTS.get(mount); }

    String confirming() { return asking; }

    float spin(float partialTick) {
        return angle + SPIN * partialTick;
    }

    List<Area> controls() {
        List<Area> out = new ArrayList<>(List.of(BACK));
        for (Tab t : Tab.values()) out.add(tabArea(t));
        if (modelTab()) out.addAll(List.of(VIEW, PREV, NEXT));
        for (Slot s : slots()) out.add(s.area());
        return out;
    }

    private record Slot(Area area, String label, boolean enabled, String key, int price, Runnable act) { }

    private boolean modelTab() {
        return tab == Tab.CHASERS || tab == Tab.MOUNTS;
    }

    private List<Slot> slots() {
        List<Slot> slots = offers();
        if (store.writable()) return slots;
        return slots.stream().map(s -> new Slot(s.area(), UNAVAILABLE, false, "unavailable", 0, () -> { })).toList();
    }

    private List<Slot> offers() {
        return switch (tab) {
            case CHASERS -> List.of(chaserSlot(chaser()));
            case MOUNTS -> List.of(mountSlot(mount()));
            case UPGRADES -> {
                List<Slot> out = new ArrayList<>();
                PowerUp[] all = PowerUp.values();
                for (int i = 0; i < all.length; i++) out.add(upgradeSlot(i, all[i]));
                yield out;
            }
            case ITEMS -> List.of(
                    itemSlot(0, "saddle", store.saddles(), shop.priceOfSaddle(), shop::buySaddle),
                    itemSlot(1, "totem", store.totems(), shop.priceOfTotem(), shop::buyTotem));
        };
    }

    private Slot chaserSlot(Chaser c) {
        if (store.owns(c)) return choice(store.chaser() == c, () -> store.select(c));
        return buy(ACTION, "chaser " + c, shop.price(c), "Buy ", () -> shop.buy(c));
    }

    private Slot mountSlot(Mount m) {
        if (store.owns(m)) return choice(store.mount() == m, () -> store.select(m));
        return buy(ACTION, "mount " + m, shop.price(m), "Buy ", () -> shop.buy(m));
    }

    private Slot upgradeSlot(int row, PowerUp p) {
        int price = shop.price(p);
        if (price == 0) return new Slot(rowButton(row), MAX, false, "max " + p, 0, () -> { });
        return buy(rowButton(row), "upgrade " + p, price, "Upgrade ", () -> shop.upgrade(p));
    }

    private Slot itemSlot(int row, String key, int held, int price, Runnable buy) {
        if (held >= DashShop.MAX_HELD) return new Slot(rowButton(row), MAX, false, "max " + key, 0, () -> { });
        return buy(rowButton(row), key, price, "Buy ", buy);
    }

    private Slot choice(boolean chosen, Runnable select) {
        return new Slot(ACTION, chosen ? "Selected" : "Select", !chosen, "select", 0, select);
    }

    private Slot buy(Area area, String key, int price, String verb, Runnable buy) {
        boolean afford = store.diamonds() >= price;
        String label = afford ? verb + "◆" + number(price) : TOO_FEW;
        return new Slot(area, label, afford, key, price, buy);
    }

    private static String number(int n) {
        return String.format(Locale.ROOT, "%,d", n);
    }

    @Override
    public boolean onTap(float x, float y) {
        Slot hit = null;
        for (Slot s : slots()) if (s.area().contains(x, y)) hit = s;
        String asked = asking;
        asking = null;
        if (hit != null) {
            if (!hit.enabled()) return true;
            if (hit.price() == 0 || hit.key().equals(asked)) {
                hit.act().run();
            } else {
                asking = hit.key();
                askingTicks = CONFIRM_TICKS;
            }
            return true;
        }
        if (BACK.contains(x, y)) {
            leave.run();
            return true;
        }
        for (Tab t : Tab.values()) {
            if (tabArea(t).contains(x, y)) {
                tab = t;
                return true;
            }
        }
        if (modelTab() && (PREV.contains(x, y) || NEXT.contains(x, y))) page(PREV.contains(x, y) ? -1 : 1);
        return true;
    }

    private void page(int by) {
        if (tab == Tab.CHASERS) {
            chaser = Math.floorMod(chaser + by, CHASERS.size());
        } else {
            mount = Math.floorMod(mount + by, MOUNTS.size());
        }
    }

    @Override
    public boolean onBack() {
        return false;
    }

    @Override
    public void tick() {
        angle = (angle + SPIN) % TWO_PI;
        if (asking != null && --askingTicks <= 0) asking = null;
    }

    @Override
    public void draw(Canvas c, float partialTick) {
        c.fillRect(0, 0, Theme.SCREEN_W, Theme.SCREEN_H, Theme.BG);
        c.text("‹ " + DashApp.INFO.title(), PAD, BACK_TEXT_Y, 17, FontWeight.REGULAR, Theme.ACCENT, Align.LEFT);
        c.text("Shop", PAD, TITLE_Y, TITLE_SIZE, FontWeight.SEMIBOLD, Theme.TEXT, Align.LEFT);
        String wallet = store.writable() ? number(store.diamonds()) : "?";
        float walletW = c.textWidth(wallet, WALLET_SIZE, FontWeight.SEMIBOLD);
        DashHud.drawGem(c, RIGHT - walletW - 8 - DashHud.GEM, WALLET_Y + 3);
        c.text(wallet, RIGHT, WALLET_Y, WALLET_SIZE, FontWeight.SEMIBOLD, Theme.TEXT, Align.RIGHT);
        drawTabs(c);
        if (!store.writable()) {
            c.text(UNREADABLE, Theme.SCREEN_W / 2f, BANNER_Y, BANNER_SIZE, FontWeight.REGULAR, Theme.DANGER,
                    Align.CENTER);
        }
        switch (tab) {
            case CHASERS -> drawModel(c, chaser(), names(chaser()), chaser, CHASERS.size(), status(store.owns(chaser()),
                    store.chaser() == chaser(), "Chasing you", shop.price(chaser())), partialTick);
            case MOUNTS -> drawModel(c, mount(), names(mount()), mount, MOUNTS.size(), status(store.owns(mount()),
                    store.mount() == mount(), "Your mount", shop.price(mount())), partialTick);
            case UPGRADES -> drawUpgrades(c);
            case ITEMS -> drawItems(c);
        }
        for (Slot s : slots()) drawButton(c, s);
    }

    private void drawTabs(Canvas c) {
        c.fillRoundRect(PAD, TABS_Y, WIDE, TABS_H, 10, QUIET);
        Area on = tabArea(tab);
        c.fillRoundRect(on.x() + 2, on.y() + 2, on.w() - 4, on.h() - 4, 8, RAISED);
        for (Tab t : Tab.values()) {
            String label = switch (t) {
                case CHASERS -> "Chasers";
                case MOUNTS -> "Mounts";
                case UPGRADES -> "Upgrades";
                case ITEMS -> "Items";
            };
            c.text(label, tabX(t), TABS_Y + (TABS_H - TAB_SIZE) / 2, TAB_SIZE, FontWeight.SEMIBOLD,
                    t == tab ? Theme.TEXT : Theme.TEXT_DIM, Align.CENTER);
        }
    }

    private String status(boolean owned, boolean chosen, String chosenLine, int price) {
        if (!store.writable()) return "";
        if (chosen) return chosenLine;
        return owned ? "Owned" : "Costs ◆" + number(price);
    }

    private void drawModel(Canvas c, Object model, String name, int index, int count, String status,
                           float partialTick) {
        c.fillRect(VIEW.x(), VIEW.y(), VIEW.w(), VIEW.h(), SKY);
        Turntable table = turntables.computeIfAbsent(model, m -> Turntable.of(boxes(m, Mat4.IDENTITY)));
        float a = spin(partialTick);
        Mat4 root = Mat4.translation(table.cx, 0, table.cz).times(Mat4.rotationY(a))
                .times(Mat4.translation(-table.cx, 0, -table.cz));
        List<Box> boxes = new ArrayList<>(table.ground);
        boxes.addAll(boxes(model, root));
        c.scene(VIEW.x(), VIEW.y(), VIEW.w(), VIEW.h(), new Scene3D(table.camera, boxes, SKY, 190f, 199f));
        for (Area arrow : List.of(PREV, NEXT)) {
            c.fillRoundRect(arrow.x(), arrow.y(), arrow.w(), arrow.h(), 12, QUIET);
            c.text(arrow == PREV ? "‹" : "›", arrow.x() + arrow.w() / 2, arrow.y() + (arrow.h() - ARROW_SIZE) / 2,
                    ARROW_SIZE, FontWeight.SEMIBOLD, Theme.ACCENT, Align.CENTER);
        }
        float mid = Theme.SCREEN_W / 2f;
        c.text(name, mid, NAME_Y, NAME_SIZE, FontWeight.SEMIBOLD, Theme.TEXT, Align.CENTER);
        c.text((index + 1) + " of " + count, mid, COUNT_Y, COUNT_SIZE, FontWeight.REGULAR, Theme.TEXT_DIM,
                Align.CENTER);
        if (!status.isEmpty()) {
            c.text(status, mid, STATUS_Y, STATUS_SIZE, FontWeight.REGULAR, Theme.TEXT_DIM, Align.CENTER);
        }
    }

    private static List<Box> boxes(Object model, Mat4 root) {
        return model instanceof Chaser ch ? DashChasers.boxes(ch, root, 0f) : DashMounts.boxes((Mount) model, root, 0f);
    }

    private void drawUpgrades(Canvas c) {
        PowerUp[] all = PowerUp.values();
        for (int i = 0; i < all.length; i++) {
            PowerUp p = all[i];
            float top = rowTop(i);
            drawRowText(c, top, DashHud.colour(p), DashHud.letter(p), names(p));
            int level = store.writable() ? store.level(p) : 0;
            for (int k = 0; k < DashStore.MAX_LEVEL; k++) {
                int pip = k < level ? DashHud.colour(p) : PIP_OFF;
                c.fillRoundRect(ROW_TEXT_X + PIP_STEP * k, top + 34, PIP_W, PIP_H, PIP_H / 2, pip);
            }
            c.text(level > 0 ? "Lasts " + seconds(p, level) : "Level ?", ROW_TEXT_X, top + 50, ROW_LINE_SIZE,
                    FontWeight.REGULAR, Theme.TEXT_DIM, Align.LEFT);
        }
    }

    private static String seconds(PowerUp p, int level) {
        int ticks = new DashLoadout(Map.of(p, level), 0, 0, Mount.PIG, Chaser.ZOMBIE).duration(p);
        return ticks % 20 == 0 ? ticks / 20 + " s" : String.format(Locale.ROOT, "%.1f s", ticks / 20f);
    }

    private void drawItems(Canvas c) {
        drawRowText(c, rowTop(0), DashHud.SADDLE_LEATHER, "S", "Saddle");
        c.text("You have " + held(store.saddles()), ROW_TEXT_X, rowTop(0) + 34, ROW_LINE_SIZE, FontWeight.REGULAR,
                Theme.TEXT_DIM, Align.LEFT);
        drawRowText(c, rowTop(1), DashHud.TOTEM_GOLD, "T", "Totem");
        c.text("You have " + held(store.totems()), ROW_TEXT_X, rowTop(1) + 34, ROW_LINE_SIZE, FontWeight.REGULAR,
                Theme.TEXT_DIM, Align.LEFT);
    }

    private String held(int count) {
        return store.writable() ? Integer.toString(count) : "?";
    }

    private static void drawRowText(Canvas c, float top, int colour, String letter, String name) {
        float iconY = top + (ROW_H - ICON) / 2;
        c.fillRoundRect(PAD, iconY, ICON, ICON, 9, colour);
        c.text(letter, PAD + ICON / 2, iconY + (ICON - 20) / 2, 20, FontWeight.SEMIBOLD, INK, Align.CENTER);
        c.text(name, ROW_TEXT_X, top + 8, ROW_NAME_SIZE, FontWeight.SEMIBOLD, Theme.TEXT, Align.LEFT);
    }

    private void drawButton(Canvas c, Slot s) {
        boolean asks = s.key().equals(asking);
        Area a = s.area();
        int fill = !s.enabled() ? QUIET : asks ? Theme.OK : Theme.ACCENT;
        c.fillRoundRect(a.x(), a.y(), a.w(), a.h(), 12, fill);
        String label = asks ? "Buy for " + number(s.price()) + "?" : s.label();
        float size = a == ACTION ? ACTION_SIZE : ROW_LABEL_SIZE;
        float w = c.textWidth(label, size, FontWeight.SEMIBOLD), room = a.w() - 16;
        float drawn = w > room ? size * room / w : size;
        c.text(label, a.x() + a.w() / 2, a.y() + (a.h() - drawn) / 2, drawn, FontWeight.SEMIBOLD,
                s.enabled() ? Theme.TEXT : Theme.TEXT_DIM, Align.CENTER);
    }

    private static String names(Chaser c) {
        return switch (c) {
            case ZOMBIE -> "Zombie";
            case SKELETON -> "Skeleton";
            case CREEPER -> "Creeper";
            case ENDERMAN -> "Enderman";
            case WITHER -> "Wither";
            case WARDEN -> "Warden";
        };
    }

    private static String names(Mount m) {
        return switch (m) {
            case PIG -> "Pig";
            case HORSE -> "Horse";
            case CAMEL -> "Camel";
            case STRIDER -> "Strider";
        };
    }

    private static String names(PowerUp p) {
        return switch (p) {
            case ELYTRA -> "Elytra";
            case LEAPING -> "Leaping";
            case ALLAY -> "Allay";
            case FORTUNE -> "Fortune";
        };
    }

    private record Turntable(Camera camera, float cx, float cz, List<Box> ground) {
        private static final float FOV = 40f;

        static Turntable of(List<Box> model) {
            float big = Float.MAX_VALUE;
            float[] b = {big, big, big, -big, -big, -big};
            List<Vec3> corners = new ArrayList<>();
            for (Box box : model) {
                for (int i = 0; i < 8; i++) {
                    Vec3 p = box.transform().transformPoint(new Vec3(
                            (i & 1) == 0 ? box.from().x() : box.to().x(),
                            (i & 2) == 0 ? box.from().y() : box.to().y(),
                            (i & 4) == 0 ? box.from().z() : box.to().z()));
                    corners.add(p);
                    b[0] = Math.min(b[0], p.x());
                    b[1] = Math.min(b[1], p.y());
                    b[2] = Math.min(b[2], p.z());
                    b[3] = Math.max(b[3], p.x());
                    b[4] = Math.max(b[4], p.y());
                    b[5] = Math.max(b[5], p.z());
                }
            }
            float cx = (b[0] + b[3]) / 2, cz = (b[2] + b[5]) / 2, bottom = Math.min(0f, b[1]), height = b[4] - bottom;
            float r = 0;
            for (Vec3 p : corners) r = Math.max(r, (float) Math.hypot(p.x() - cx, p.z() - cz));
            float half = (float) Math.tan(Math.toRadians(FOV / 2));
            float distance = 1.2f * Math.max(height / 2, r) / half + r;
            Vec3 target = new Vec3(cx, bottom + height / 2, cz);
            Vec3 eye = target.plus(new Vec3(0.35f, 0.3f, 1f).normalized().times(distance));
            List<Box> ground = new ArrayList<>();
            int reach = (int) Math.ceil(r) + 1;
            for (int x = -reach; x < reach; x++) {
                for (int z = -reach; z <= reach; z++) ground.addAll(DashModels.groundStrip(cx + x, cx + x + 1, cz + z));
            }
            return new Turntable(new Camera(eye, target, FOV, 0.05f, 100f), cx, cz, List.copyOf(ground));
        }
    }
}
