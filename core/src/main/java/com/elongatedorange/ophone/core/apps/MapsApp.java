package com.elongatedorange.ophone.core.apps;

import com.elongatedorange.ophone.core.apps.maps.CompassDial;
import com.elongatedorange.ophone.core.apps.maps.MapPainter;
import com.elongatedorange.ophone.core.apps.maps.MapText;
import com.elongatedorange.ophone.core.apps.maps.Shapes;
import com.elongatedorange.ophone.core.input.KeyCapture;
import com.elongatedorange.ophone.core.input.PhoneKey;
import com.elongatedorange.ophone.core.maps.Bearing;
import com.elongatedorange.ophone.core.maps.Death;
import com.elongatedorange.ophone.core.maps.MapsStore;
import com.elongatedorange.ophone.core.maps.Waypoint;
import com.elongatedorange.ophone.core.maps.WorldPos;
import com.elongatedorange.ophone.core.online.Locations;
import com.elongatedorange.ophone.core.os.App;
import com.elongatedorange.ophone.core.os.PhoneContext;
import com.elongatedorange.ophone.core.ui.Align;
import com.elongatedorange.ophone.core.ui.Canvas;
import com.elongatedorange.ophone.core.ui.FontWeight;
import com.elongatedorange.ophone.core.ui.ImageRef;
import com.elongatedorange.ophone.core.ui.Theme;
import com.elongatedorange.ophone.core.ui.Widget;
import com.elongatedorange.ophone.core.ui.widgets.ListView;
import com.elongatedorange.ophone.core.ui.widgets.TextField;
import java.time.Clock;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;

public final class MapsApp implements App {
    public static final String ID = "maps";

    static final String NO_WORLD = "Open a world to use Maps.";
    static final String NO_SURFACE = "No surface map in this dimension";
    static final String OTHER_DIMENSION = "In another dimension";
    static final String HERE = "You're here";
    static final String NO_TARGET = "No target";
    static final String NO_TARGET_HINT = "Choose a waypoint or a death as the compass target.";
    static final String LIMIT = "This world has " + MapsStore.WAYPOINTS_MAX
            + " waypoints, the most it can keep. Delete one to add another.";
    static final String BAD_NAME = "That name can't be used.";
    static final String NOT_SAVED = "Couldn't save the waypoint.";
    static final String NO_WAYPOINTS = "No waypoints yet";
    static final String NO_DEATHS = "No deaths recorded";
    static final String NO_SHARED = "Nothing is shared with you right now";
    public static final String LOCATION_UNAVAILABLE = "Location unavailable";
    static final String OTHER_SERVER = "On another server";
    static final String DEATH_NAME = "Death";
    static final String SHOW = "Show on map", SET_TARGET = "Set as compass target",
            CLEAR_TARGET = "Clear compass target", RENAME = "Rename", DELETE = "Delete",
            SAVE_DEATH = "Save as waypoint";

    enum Screen { MAP, WAYPOINTS, DEATHS, COMPASS, NAME, SHARED }

    private static final float PAD = 16;
    private static final float TITLE_Y = 54, TITLE_SIZE = 30, TEXT_SIZE = 17, SMALL_SIZE = 13, LINE_SIZE = 15;
    static final float ADD_X = Theme.SCREEN_W - PAD - 44, ADD_Y = 46, ADD_SIZE = 44;
    static final float MAP_X = 12, MAP_Y = 100, MAP_SIZE = 336;
    private static final float MAP_RADIUS = 20;
    private static final float CARD_X = 12, CARD_W = Theme.SCREEN_W - 2 * CARD_X, CARD_RADIUS = 14;
    private static final float POS_Y = MAP_Y + MAP_SIZE + 10, POS_H = 44;
    private static final float NAV_Y = POS_Y + POS_H + 10, NAV_ROW_H = 52;
    static final float BACK_X = 60, BACK_Y = 70;
    private static final float BACK_W = 160, BACK_TOP = Theme.STATUS_BAR_H, BACK_BOTTOM = 96;
    private static final float LIST_TITLE_Y = 94, LIST_TITLE_SIZE = 26, LIST_LINE_Y = 132, LIST_Y = 138,
            LIST_UNDER_LINE_Y = 178;
    private static final float SHARED_ROW_H = 78, SHARED_RIGHT = Theme.SCREEN_W - 20;
    private static final float CHIP_W = 184, CHIP_H = 28, CHIP_Y = 51, CHIP_MAP_X = 108;
    private static final int CHIP_BG = 0xFF12301C;
    private static final float ROW_H = 60, MARK_X = 30, NAME_X = 52, DOTS_X = Theme.SCREEN_W - 28,
            DISTANCE_RIGHT = DOTS_X - 22;
    private static final float SHEET_X = 12, SHEET_W = Theme.SCREEN_W - 2 * SHEET_X, SHEET_TITLE_H = 46,
            SHEET_ITEM_H = 52, SHEET_BOTTOM = Theme.SCREEN_H - Theme.HOME_BAR_H - 8;
    private static final float CONTROL_X = 32, CONTROL_W = Theme.SCREEN_W - 2 * CONTROL_X, CONTROL_H = 50;
    private static final float SUB_TITLE_Y = 128, PLACE_Y = 168, FIELD_Y = 204, FIELD_H = 48, SAVE_Y = 268,
            RESULT_Y = 340, LINE_H = 21;
    private static final float DIAL_X = Theme.SCREEN_W / 2f, DIAL_Y = 296, DIAL_R = 132;
    private static final float TARGET_Y = 456, TARGET_SIZE = 26, DISTANCE_Y = 498, HEIGHT_Y = 546;
    private static final int SEPARATOR = 0xFF2C2C2E, SCRIM = 0x99000000, SHEET_BG = 0xFF2C2C2E,
            SHEET_SEPARATOR = 0xFF3A3A3C;

    private record Centre(String dimension, int x, int z, boolean marked) {}

    private record SharedPlace(Locations.Shared share, String name) {}

    private record Naming(String id, String dimension, int x, int y, int z, Screen from, Screen then) {}

    private record Item(String label, int colour, Runnable action) {}

    private record Lists(Screen screen, List<Waypoint> waypoints, List<Death> deaths, List<SharedPlace> shared) {}

    record Compass(boolean target, String name, float north, float arrow, String centre, String distance,
                   String detail) {}

    private final Clock clock;
    private PhoneContext ctx;
    private boolean open;
    private Screen screen = Screen.MAP;
    private String world;
    private int blocksAcross = 64;
    private Centre centre;
    private Centre requested;
    private WorldPos before, latest;

    private final List<Widget> listRows = new ArrayList<>();
    private final List<Row> rows = new ArrayList<>();
    private final ListView list = new ListView(listRows);
    private Lists shown;
    private String line;

    private Object menuFor;
    private boolean deleteArmed;

    private Naming naming;
    private final TextField nameField = new TextField("Name", MapsStore.NAME_MAX);
    private final SaveButton save = new SaveButton();
    private float chipW = CHIP_W;

    public MapsApp(Clock clock) {
        this.clock = clock;
        list.x = 0;
        list.w = Theme.SCREEN_W;
        placeList();
        nameField.x = CONTROL_X;
        nameField.y = FIELD_Y;
        nameField.w = CONTROL_W;
        nameField.h = FIELD_H;
        save.x = CONTROL_X;
        save.y = SAVE_Y;
        save.w = CONTROL_W;
        save.h = CONTROL_H;
    }

    @Override
    public int screenDepth() {
        return screen == Screen.MAP ? 0 : screen == Screen.NAME ? 2 : 1;
    }

    @Override public String id() { return ID; }

    @Override public String title() { return "Maps"; }

    @Override public ImageRef icon() { return new ImageRef.Builtin("app/maps"); }

    public void showPoint(String dimension, int x, int z) {
        if (dimension == null || dimension.isEmpty()) return;
        Centre to = new Centre(dimension, x, z, true);
        if (open) {
            show(Screen.MAP);
            centre = to;
        } else {
            requested = to;
        }
    }

    @Override
    public void onOpen(PhoneContext ctx) {
        this.ctx = ctx;
        open = true;
        world = ctx.position().map(WorldPos::worldKey).orElse(null);
        before = null;
        latest = null;
        shown = null;
        show(Screen.MAP);
        centre = requested;
        requested = null;
    }

    @Override
    public void onClose() {
        show(Screen.MAP);
        centre = null;
        open = false;
    }

    @Override
    public void onPause() {
        nameField.blur();
        before = null;
        latest = null;
    }

    @Override
    public void tick() {
        before = latest;
        latest = ctx.position().orElse(null);
    }

    Screen screen() { return screen; }

    int blocksAcross() { return blocksAcross; }

    List<String> rowKeys() {
        return rows.stream().map(r -> r.key).toList();
    }

    Widget row(String key) {
        for (Row r : rows) {
            if (r.key.equals(key)) return r;
        }
        return null;
    }

    TextField nameField() { return nameField; }

    Widget saveButton() { return save; }

    List<String> menuLabels() {
        return menuItems().stream().map(Item::label).toList();
    }

    float[] menuItemCentre(int i) {
        return new float[] {SHEET_X + SHEET_W / 2,
                sheetTop(menuItems().size()) + SHEET_TITLE_H + (i + 0.5f) * SHEET_ITEM_H};
    }

    Widget chip() {
        if (ctx == null || sharingWith() == 0) return null;
        Widget w = new Widget() {
            @Override public void draw(Canvas c) { }
        };
        w.x = screen == Screen.MAP ? CHIP_MAP_X : Theme.SCREEN_W - 12 - chipW;
        w.y = CHIP_Y;
        w.w = chipW;
        w.h = CHIP_H;
        return w;
    }

    static float navY(int i) {
        return NAV_Y + (i + 0.5f) * NAV_ROW_H;
    }

    private MapsStore maps() {
        return ctx.maps();
    }

    private Locations locations() {
        if (!ctx.settings().onlineConsent()) return null;
        return ctx.online().gate().allowed() ? ctx.online().locations() : null;
    }

    private int sharingWith() {
        Locations l = locations();
        return l == null || !l.sharingLive() ? 0 : l.outgoing().size();
    }

    private List<SharedPlace> shared() {
        Locations l = locations();
        if (l == null) return List.of();
        List<SharedPlace> out = new ArrayList<>();
        for (Locations.Shared s : l.incoming()) out.add(new SharedPlace(s, nameOf(s.peer())));
        return out;
    }

    private String nameOf(UUID who) {
        String name = ctx.online().contacts().nameOf(who).map(n -> MessagesApp.clean(n).strip()).orElse("");
        return name.isEmpty() ? ContactsApp.UNKNOWN_PLAYER : name;
    }

    private static boolean sameServer(Locations.Shared s, WorldPos at) {
        return s.serverHash() != null && s.serverHash().equals(at.serverHash());
    }

    private static boolean here(Locations.Shared s, WorldPos at) {
        return sameServer(s, at) && s.dimension().equals(at.dimension());
    }

    private WorldPos sync() {
        WorldPos at = ctx.position().orElse(null);
        String key = at == null ? null : at.worldKey();
        if (!Objects.equals(key, world)) {
            world = key;
            show(Screen.MAP);
            centre = null;
            before = null;
            latest = null;
            shown = null;
        }
        return at;
    }

    private void show(Screen next) {
        nameField.blur();
        closeMenu();
        line = null;
        if (next != Screen.NAME) {
            naming = null;
            nameField.clear();
        }
        screen = next;
    }

    private void closeMenu() {
        menuFor = null;
        deleteArmed = false;
    }

    private Optional<Waypoint> waypoint(String id) {
        for (Waypoint w : maps().waypoints(world)) {
            if (w.id().equals(id)) return Optional.of(w);
        }
        return Optional.empty();
    }

    private boolean isTarget(Waypoint w) {
        return maps().target(world).map(t -> t.id().equals(w.id())).orElse(false);
    }

    private boolean full() {
        return maps().waypoints(world).size() >= MapsStore.WAYPOINTS_MAX;
    }

    private static int block(double v) {
        return (int) Math.floor(v);
    }

    private float yaw(WorldPos at, float partialTick) {
        if (at != latest || before == null) return at.yaw();
        return turn(before.yaw(), at.yaw(), partialTick);
    }

    static float turn(float a, float b, float t) {
        if (!Float.isFinite(a) || !Float.isFinite(b) || !(t < 1f)) return b;
        float by = ((b - a) % 360f + 540f) % 360f - 180f;
        return a + by * Math.max(0f, t);
    }

    MapPainter.Scene scene(WorldPos at, float partialTick) {
        Centre to = centre;
        String dimension = to == null ? at.dimension() : to.dimension();
        boolean here = dimension.equals(at.dimension());
        double cx = to == null ? at.x() : to.x() + 0.5, cz = to == null ? at.z() : to.z() + 0.5;
        Optional<Waypoint> target = maps().target(world);
        List<MapPainter.Mark> marks = new ArrayList<>();
        boolean newest = true;
        for (Death d : maps().deaths(world)) {
            if (!d.dimension().equals(dimension)) continue;
            String label = newest ? died(d) : null;
            newest = false;
            marks.add(0, new MapPainter.Mark(MapPainter.Kind.DEATH, d.x() + 0.5, d.z() + 0.5, Theme.DANGER, label,
                    false));
        }
        for (Waypoint w : maps().waypoints(world)) {
            if (!w.dimension().equals(dimension)) continue;
            boolean ringed = target.isPresent() && target.get().id().equals(w.id());
            marks.add(new MapPainter.Mark(MapPainter.Kind.WAYPOINT, w.x() + 0.5, w.z() + 0.5, w.colour(), w.name(),
                    ringed));
        }
        if (to != null && to.marked()) {
            marks.add(new MapPainter.Mark(MapPainter.Kind.POINT, cx, cz, Theme.TEXT, null, false));
        }
        if (here) {
            for (SharedPlace p : shared()) {
                Locations.Shared s = p.share();
                if (!here(s, at)) continue;
                String label = s.live() ? p.name() : pinName(p.name()) + " · " + ago(s.at());
                marks.add(new MapPainter.Mark(s.live() ? MapPainter.Kind.CONTACT_LIVE : MapPainter.Kind.CONTACT,
                        s.x() + 0.5, s.z() + 0.5, Theme.ACCENT, label, false));
            }
        }
        String words = !here ? MapText.dimension(dimension) : at.surface() ? null : NO_SURFACE;
        return new MapPainter.Scene(cx, cz, blocksAcross, here && at.surface(), at.x(), at.z(), here, at.x(), at.z(),
                yaw(at, partialTick), marks, words, to == null);
    }

    private static String pinName(String name) {
        int most = 10;
        if (name.codePointCount(0, name.length()) <= most) return name;
        return name.substring(0, name.offsetByCodePoints(0, most)).strip() + "…";
    }

    private String ago(long at) {
        String age = MapText.age(clock.millis(), at);
        return Character.toLowerCase(age.charAt(0)) + age.substring(1);
    }

    private String died(Death d) {
        String age = MapText.age(clock.millis(), d.at());
        return "Died " + Character.toLowerCase(age.charAt(0)) + age.substring(1);
    }

    Compass compass(WorldPos at, float partialTick) {
        float north = CompassDial.northDegrees(yaw(at, partialTick));
        Waypoint t = maps().target(world).orElse(null);
        if (t == null) return new Compass(false, NO_TARGET, north, Float.NaN, null, null, null);
        if (!t.dimension().equals(at.dimension())) {
            return new Compass(true, t.name(), north, Float.NaN, OTHER_DIMENSION, null,
                    MapText.dimension(t.dimension()));
        }
        double tx = t.x() + 0.5, tz = t.z() + 0.5;
        int blocks = Bearing.blocks(at.x(), at.z(), tx, tz);
        String distance = MapText.blocks(blocks);
        String height = MapText.height((long) t.y() - block(at.y()));
        if (blocks == 0) return new Compass(true, t.name(), north, Float.NaN, HERE, distance, height);
        float arrow = Bearing.arrowDegrees(at.x(), at.z(), at.yaw(), tx, tz);
        if (at == latest && before != null) {
            arrow = turn(Bearing.arrowDegrees(before.x(), before.z(), before.yaw(), tx, tz), arrow, partialTick);
        }
        return new Compass(true, t.name(), north, arrow, null, distance, height);
    }

    private void placeList() {
        list.y = line == null ? LIST_Y : LIST_UNDER_LINE_Y;
        list.h = Theme.SCREEN_H - Theme.HOME_BAR_H - list.y;
    }

    private void rebuildRows() {
        placeList();
        Lists now = new Lists(screen, maps().waypoints(world), maps().deaths(world),
                screen == Screen.SHARED ? shared() : List.of());
        if (now.equals(shown)) return;
        shown = now;
        rows.clear();
        if (screen == Screen.SHARED) {
            for (SharedPlace p : now.shared()) rows.add(new Row("shared:" + p.share().peer(), p));
            if (rows.isEmpty()) rows.add(new Row("none", NO_SHARED));
        } else if (screen == Screen.WAYPOINTS) {
            for (Waypoint w : now.waypoints()) rows.add(new Row("waypoint:" + w.id(), w));
            if (rows.isEmpty()) rows.add(new Row("none", NO_WAYPOINTS));
        } else {
            for (int i = 0; i < now.deaths().size(); i++) rows.add(new Row("death:" + i, now.deaths().get(i)));
            if (rows.isEmpty()) rows.add(new Row("none", NO_DEATHS));
        }
        listRows.clear();
        listRows.addAll(rows);
    }

    private List<Item> menuItems() {
        if (menuFor instanceof Waypoint was) {
            Waypoint w = waypoint(was.id()).orElse(null);
            if (w == null) {
                closeMenu();
                return List.of();
            }
            boolean target = isTarget(w);
            return List.of(
                    new Item(SHOW, Theme.ACCENT, () -> showPoint(w.dimension(), w.x(), w.z())),
                    new Item(target ? CLEAR_TARGET : SET_TARGET, Theme.ACCENT, () -> {
                        if (target) {
                            maps().setTarget(world, null);
                            closeMenu();
                        } else {
                            maps().setTarget(world, w.id());
                            show(Screen.COMPASS);
                        }
                    }),
                    new Item(RENAME, Theme.ACCENT, () -> {
                        show(Screen.NAME);
                        naming = new Naming(w.id(), w.dimension(), w.x(), w.y(), w.z(), Screen.WAYPOINTS,
                                Screen.WAYPOINTS);
                        nameField.setValue(w.name());
                    }),
                    new Item(deleteArmed ? DELETE + "?" : DELETE, Theme.DANGER, () -> {
                        if (!deleteArmed) {
                            deleteArmed = true;
                            return;
                        }
                        maps().remove(world, w.id());
                        closeMenu();
                    }));
        }
        if (menuFor instanceof Death d) {
            if (!maps().deaths(world).contains(d)) {
                closeMenu();
                return List.of();
            }
            return List.of(
                    new Item(SHOW, Theme.ACCENT, () -> showPoint(d.dimension(), d.x(), d.z())),
                    new Item(SET_TARGET, Theme.ACCENT, () -> targetDeath(d)),
                    new Item(SAVE_DEATH, Theme.ACCENT, () -> {
                        show(Screen.NAME);
                        naming = new Naming(null, d.dimension(), d.x(), d.y(), d.z(), Screen.DEATHS,
                                Screen.WAYPOINTS);
                        nameField.setValue(DEATH_NAME);
                        if (full()) line = LIMIT;
                    }));
        }
        return List.of();
    }

    private void targetDeath(Death d) {
        Optional<Waypoint> saved = maps().waypoints(world).stream()
                .filter(w -> w.name().equals(DEATH_NAME) && w.dimension().equals(d.dimension()) && w.x() == d.x()
                        && w.y() == d.y() && w.z() == d.z())
                .findFirst();
        if (saved.isEmpty()) {
            boolean full = full();
            saved = maps().add(world, DEATH_NAME, d.dimension(), d.x(), d.y(), d.z());
            if (saved.isEmpty()) {
                closeMenu();
                line = full ? LIMIT : NOT_SAVED;
                return;
            }
        }
        maps().setTarget(world, saved.get().id());
        show(Screen.COMPASS);
    }

    private void openAdd(WorldPos at) {
        show(Screen.NAME);
        naming = new Naming(null, at.dimension(), block(at.x()), block(at.y()), block(at.z()), Screen.MAP,
                Screen.MAP);
        if (full()) line = LIMIT;
    }

    private boolean canSave() {
        return naming != null && !nameField.value().isBlank() && (naming.id() != null || !full());
    }

    private void saveName() {
        Naming n = naming;
        if (n == null || !canSave()) return;
        String name = nameField.value();
        if (n.id() == null) {
            boolean full = full();
            if (maps().add(world, name, n.dimension(), n.x(), n.y(), n.z()).isEmpty()) {
                line = full ? LIMIT : BAD_NAME;
                return;
            }
        } else {
            maps().rename(world, n.id(), name);
            Waypoint w = waypoint(n.id()).orElse(null);
            if (w != null && !w.name().equals(name.strip())) {
                line = BAD_NAME;
                return;
            }
        }
        show(n.then());
    }

    @Override
    public void draw(Canvas c, float partialTick) {
        WorldPos at = sync();
        c.fillRect(0, 0, Theme.SCREEN_W, Theme.SCREEN_H, Theme.BG);
        if (at == null) {
            c.text("Maps", 20, TITLE_Y, TITLE_SIZE, FontWeight.SEMIBOLD, Theme.TEXT, Align.LEFT);
            c.text(NO_WORLD, Theme.SCREEN_W / 2f, 380, TEXT_SIZE, FontWeight.REGULAR, Theme.TEXT_DIM, Align.CENTER);
            drawChip(c);
            return;
        }
        switch (screen) {
            case MAP -> drawMap(c, at, partialTick);
            case WAYPOINTS, DEATHS, SHARED -> drawList(c, at);
            case COMPASS -> drawCompass(c, at, partialTick);
            case NAME -> drawName(c);
        }
        drawChip(c);
        if (menuFor != null) drawMenu(c);
    }

    private void drawChip(Canvas c) {
        int n = sharingWith();
        if (n == 0) return;
        float stopW = c.textWidth("Stop", SMALL_SIZE, FontWeight.SEMIBOLD);
        String words = MapText.ellipsize(c, "Sharing with " + n + " ·", SMALL_SIZE, FontWeight.SEMIBOLD,
                CHIP_W - 26 - 6 - stopW - 14);
        chipW = Math.min(CHIP_W, 26 + c.textWidth(words, SMALL_SIZE, FontWeight.SEMIBOLD) + 6 + stopW + 14);
        Widget chip = chip();
        if (chip == null) return;
        c.fillRoundRect(chip.x, chip.y, chip.w, chip.h, chip.h / 2, CHIP_BG);
        float mid = chip.y + chip.h / 2;
        c.fillRoundRect(chip.x + 11, mid - 4, 8, 8, 4, Theme.OK);
        c.text(words, chip.x + 26, mid - SMALL_SIZE / 2, SMALL_SIZE, FontWeight.SEMIBOLD, Theme.TEXT, Align.LEFT);
        c.text("Stop", chip.x + chip.w - 14, mid - SMALL_SIZE / 2, SMALL_SIZE, FontWeight.SEMIBOLD, Theme.DANGER,
                Align.RIGHT);
    }

    private boolean tapChip(float x, float y) {
        Widget chip = chip();
        if (chip == null || x < chip.x || x >= chip.x + chip.w || y < chip.y - 4 || y >= chip.y + chip.h + 4) {
            return false;
        }
        Locations l = locations();
        if (l != null) l.stopAll();
        return true;
    }

    private boolean sharedRow() {
        return locations() != null;
    }

    private void drawMap(Canvas c, WorldPos at, float partialTick) {
        c.text("Maps", 20, TITLE_Y, TITLE_SIZE, FontWeight.SEMIBOLD, Theme.TEXT, Align.LEFT);
        c.text("+", ADD_X + ADD_SIZE / 2, ADD_Y + (ADD_SIZE - 32) / 2, 32, FontWeight.REGULAR, Theme.ACCENT,
                Align.CENTER);
        MapPainter.draw(c, MAP_X, MAP_Y, MAP_SIZE, MAP_RADIUS, Theme.BG, scene(at, partialTick));

        c.fillRoundRect(CARD_X, POS_Y, CARD_W, POS_H, CARD_RADIUS, Theme.SURFACE);
        float textY = POS_Y + (POS_H - LINE_SIZE) / 2;
        String xyz = "X " + block(at.x()) + "   Y " + block(at.y()) + "   Z " + block(at.z());
        c.text(xyz, CARD_X + PAD, textY, LINE_SIZE, FontWeight.SEMIBOLD, Theme.TEXT, Align.LEFT);
        float room = CARD_W - 2 * PAD - c.textWidth(xyz, LINE_SIZE, FontWeight.SEMIBOLD) - 14;
        if (room > 20) {
            c.text(MapText.ellipsize(c, MapText.dimension(at.dimension()), LINE_SIZE, FontWeight.REGULAR, room),
                    CARD_X + CARD_W - PAD, textY, LINE_SIZE, FontWeight.REGULAR, Theme.TEXT_DIM, Align.RIGHT);
        }

        boolean sharedRow = sharedRow();
        c.fillRoundRect(CARD_X, NAV_Y, CARD_W, (sharedRow ? 4 : 3) * NAV_ROW_H, CARD_RADIUS, Theme.SURFACE);
        int deaths = maps().deaths(world).size();
        nav(c, 0, "Waypoints", String.valueOf(maps().waypoints(world).size()));
        nav(c, 1, "Deaths", deaths == 0 ? "None" : String.valueOf(deaths));
        nav(c, 2, "Compass", maps().target(world).map(Waypoint::name).orElse(NO_TARGET));
        if (sharedRow) {
            int shared = shared().size();
            nav(c, 3, "Shared", shared == 0 ? "None" : String.valueOf(shared));
        }
    }

    private static void nav(Canvas c, int i, String label, String value) {
        float y = NAV_Y + i * NAV_ROW_H, textY = y + (NAV_ROW_H - TEXT_SIZE) / 2;
        if (i > 0) c.fillRect(CARD_X + PAD, y, CARD_W - PAD, 1, SHEET_SEPARATOR);
        c.text(label, CARD_X + PAD, textY, TEXT_SIZE, FontWeight.REGULAR, Theme.TEXT, Align.LEFT);
        float right = CARD_X + CARD_W - PAD;
        c.text("›", right, textY, TEXT_SIZE, FontWeight.REGULAR, Theme.TEXT_DIM, Align.RIGHT);
        float room = right - 16 - (CARD_X + PAD + c.textWidth(label, TEXT_SIZE, FontWeight.REGULAR) + 16);
        c.text(MapText.ellipsize(c, value, TEXT_SIZE, FontWeight.REGULAR, room), right - 16, textY, TEXT_SIZE,
                FontWeight.REGULAR, Theme.TEXT_DIM, Align.RIGHT);
    }

    private static void drawBack(Canvas c, Screen to) {
        String where = to == Screen.WAYPOINTS ? "Waypoints" : to == Screen.DEATHS ? "Deaths" : "Maps";
        c.text("‹ " + where, PAD, TITLE_Y, TEXT_SIZE, FontWeight.REGULAR, Theme.ACCENT, Align.LEFT);
    }

    private void drawList(Canvas c, WorldPos at) {
        rebuildRows();
        drawBack(c, Screen.MAP);
        boolean waypoints = screen == Screen.WAYPOINTS;
        c.text(waypoints ? "Waypoints" : screen == Screen.SHARED ? "Shared with you" : "Deaths", 20, LIST_TITLE_Y,
                LIST_TITLE_SIZE, FontWeight.SEMIBOLD,
                Theme.TEXT, Align.LEFT);
        if (waypoints) {
            c.text(maps().waypoints(world).size() + " of " + MapsStore.WAYPOINTS_MAX, Theme.SCREEN_W - 20,
                    LIST_TITLE_Y + 9, LINE_SIZE, FontWeight.REGULAR, Theme.TEXT_DIM, Align.RIGHT);
        }
        if (line != null) lines(c, line, 20, LIST_LINE_Y, Theme.SCREEN_W - 40, SMALL_SIZE, 17);
        for (Row r : rows) r.at = at;
        list.draw(c);
    }

    private void drawCompass(Canvas c, WorldPos at, float partialTick) {
        drawBack(c, Screen.MAP);
        Compass v = compass(at, partialTick);
        CompassDial.draw(c, DIAL_X, DIAL_Y, DIAL_R, v.north(), v.arrow(), v.centre());
        float wide = Theme.SCREEN_W - 2 * CONTROL_X;
        c.text(MapText.ellipsize(c, v.name(), TARGET_SIZE, FontWeight.SEMIBOLD, wide), DIAL_X, TARGET_Y,
                TARGET_SIZE, FontWeight.SEMIBOLD, v.target() ? Theme.TEXT : Theme.TEXT_DIM, Align.CENTER);
        if (!v.target()) {
            float y = DISTANCE_Y;
            for (String part : OnboardingPanel.wrap(c, NO_TARGET_HINT, LINE_SIZE, FontWeight.REGULAR, wide)) {
                c.text(part, DIAL_X, y, LINE_SIZE, FontWeight.REGULAR, Theme.TEXT_DIM, Align.CENTER);
                y += LINE_H;
            }
            return;
        }
        if (v.distance() != null) {
            c.text(v.distance(), DIAL_X, DISTANCE_Y, 34, FontWeight.SEMIBOLD, Theme.TEXT, Align.CENTER);
        }
        if (v.detail() != null) {
            c.text(MapText.ellipsize(c, v.detail(), TEXT_SIZE, FontWeight.REGULAR, wide), DIAL_X,
                    v.distance() != null ? HEIGHT_Y : DISTANCE_Y, TEXT_SIZE, FontWeight.REGULAR, Theme.TEXT_DIM,
                    Align.CENTER);
        }
    }

    private void drawName(Canvas c) {
        Naming n = naming;
        if (n == null) return;
        drawBack(c, n.from());
        c.text(n.id() == null ? "New waypoint" : "Rename waypoint", CONTROL_X, SUB_TITLE_Y, LIST_TITLE_SIZE,
                FontWeight.SEMIBOLD, Theme.TEXT, Align.LEFT);
        place(c, CONTROL_X, PLACE_Y, CONTROL_W, LINE_SIZE, n.dimension(), n.x(), n.y(), n.z());
        nameField.draw(c);
        save.draw(c);
        if (line != null) lines(c, line, CONTROL_X, RESULT_Y, CONTROL_W, LINE_SIZE, LINE_H);
    }

    private static void place(Canvas c, float x, float y, float width, float size, String dimension, int bx, int by,
                              int bz) {
        String numbers = MapText.ellipsize(c, MapText.coordinates(bx, by, bz) + "  ·", size, FontWeight.REGULAR, width);
        c.text(numbers, x, y, size, FontWeight.REGULAR, Theme.TEXT_DIM, Align.LEFT);
        float used = c.textWidth(numbers, size, FontWeight.REGULAR) + size * 0.45f;
        if (width - used > 20) {
            c.text(MapText.ellipsize(c, MapText.dimension(dimension), size, FontWeight.REGULAR, width - used),
                    x + used, y, size, FontWeight.REGULAR, Theme.TEXT_DIM, Align.LEFT);
        }
    }

    private static void lines(Canvas c, String text, float x, float y, float width, float size, float step) {
        for (String part : OnboardingPanel.wrap(c, text, size, FontWeight.REGULAR, width)) {
            c.text(part, x, y, size, FontWeight.REGULAR, Theme.TEXT_DIM, Align.LEFT);
            y += step;
        }
    }

    private static float sheetTop(int items) {
        return SHEET_BOTTOM - SHEET_TITLE_H - items * SHEET_ITEM_H;
    }

    private void drawMenu(Canvas c) {
        List<Item> items = menuItems();
        if (items.isEmpty()) return;
        c.fillRect(0, 0, Theme.SCREEN_W, Theme.SCREEN_H, SCRIM);
        float top = sheetTop(items.size());
        c.fillRoundRect(SHEET_X, top, SHEET_W, SHEET_BOTTOM - top, 16, SHEET_BG);
        String title = menuFor instanceof Waypoint w ? waypoint(w.id()).map(Waypoint::name).orElse("")
                : died((Death) menuFor);
        c.text(MapText.ellipsize(c, title, LINE_SIZE, FontWeight.SEMIBOLD, SHEET_W - 2 * PAD), Theme.SCREEN_W / 2f,
                top + (SHEET_TITLE_H - LINE_SIZE) / 2 + 1, LINE_SIZE, FontWeight.SEMIBOLD, Theme.TEXT_DIM,
                Align.CENTER);
        for (int i = 0; i < items.size(); i++) {
            float y = top + SHEET_TITLE_H + i * SHEET_ITEM_H;
            c.fillRect(SHEET_X, y, SHEET_W, 1, SHEET_SEPARATOR);
            c.text(items.get(i).label(), Theme.SCREEN_W / 2f, y + (SHEET_ITEM_H - TEXT_SIZE) / 2, TEXT_SIZE,
                    FontWeight.REGULAR, items.get(i).colour(), Align.CENTER);
        }
    }

    private boolean tapMenu(float x, float y) {
        List<Item> items = menuItems();
        float top = sheetTop(items.size()), first = top + SHEET_TITLE_H;
        if (x < SHEET_X || x >= SHEET_X + SHEET_W || y < top || y >= SHEET_BOTTOM) {
            closeMenu();
            return true;
        }
        int i = (int) Math.floor((y - first) / SHEET_ITEM_H);
        if (y < first || i >= items.size()) {
            deleteArmed = false;
            return true;
        }
        if (!items.get(i).label().startsWith(DELETE)) deleteArmed = false;
        items.get(i).action().run();
        return true;
    }

    @Override
    public boolean onTap(float x, float y) {
        WorldPos at = sync();
        if (at == null) return tapChip(x, y);
        if (menuFor != null) return tapMenu(x, y);
        if (tapChip(x, y)) return true;
        if (screen == Screen.MAP) return tapMap(at, x, y);
        if (x < BACK_W && y >= BACK_TOP && y < BACK_BOTTOM) {
            goBack();
            return true;
        }
        return switch (screen) {
            case WAYPOINTS, DEATHS, SHARED -> {
                rebuildRows();
                for (Row r : rows) r.at = at;
                boolean taken = list.onTap(x, y);
                line = null;
                yield taken;
            }
            case NAME -> nameField.onTap(x, y) || save.onTap(x, y);
            default -> false;
        };
    }

    private boolean tapMap(WorldPos at, float x, float y) {
        if (x >= ADD_X && x < ADD_X + ADD_SIZE && y >= ADD_Y && y < ADD_Y + ADD_SIZE) {
            openAdd(at);
            return true;
        }
        if (centre != null) {
            float[] box = MapPainter.recentreBox(MAP_X, MAP_Y, MAP_SIZE);
            if (x >= box[0] - 6 && x < box[0] + box[2] + 6 && y >= box[1] - 6 && y < box[1] + box[3] + 6) {
                centre = null;
                return true;
            }
        }
        if (x >= CARD_X && x < CARD_X + CARD_W && y >= NAV_Y && y < NAV_Y + (sharedRow() ? 4 : 3) * NAV_ROW_H) {
            int i = (int) ((y - NAV_Y) / NAV_ROW_H);
            show(i == 0 ? Screen.WAYPOINTS : i == 1 ? Screen.DEATHS : i == 2 ? Screen.COMPASS : Screen.SHARED);
            list.onScroll(list.x, list.y, Float.MAX_VALUE);
            return true;
        }
        return false;
    }

    @Override
    public boolean onScroll(float x, float y, float amount) {
        if (sync() == null || menuFor != null) return false;
        if (screen == Screen.MAP) {
            if (x < MAP_X || x >= MAP_X + MAP_SIZE || y < MAP_Y || y >= MAP_Y + MAP_SIZE || !(amount != 0)) {
                return false;
            }
            blocksAcross = amount > 0 ? 64 : 128;
            return true;
        }
        if (screen == Screen.WAYPOINTS || screen == Screen.DEATHS || screen == Screen.SHARED) {
            rebuildRows();
            return list.onScroll(x, y, amount);
        }
        return false;
    }

    private boolean typing() {
        return screen == Screen.NAME && nameField.focused();
    }

    @Override
    public KeyCapture keyCapture() {
        return typing() ? KeyCapture.TEXT : KeyCapture.NONE;
    }

    @Override
    public boolean onChar(char ch) {
        if (!typing()) return false;
        nameField.type(ch);
        if (line != null && !LIMIT.equals(line)) line = null;
        return true;
    }

    @Override
    public boolean onKey(PhoneKey key, boolean down) {
        if (!typing()) return false;
        if (down && key == PhoneKey.BACKSPACE) {
            nameField.backspace();
            if (line != null && !LIMIT.equals(line)) line = null;
        }
        if (down && key == PhoneKey.ENTER && sync() != null) saveName();
        return true;
    }

    @Override
    public boolean onBack() {
        if (ctx == null || sync() == null) return false;
        if (typing()) {
            nameField.blur();
            return true;
        }
        if (menuFor != null) {
            closeMenu();
            return true;
        }
        if (screen == Screen.MAP) return false;
        goBack();
        return true;
    }

    private void goBack() {
        show(screen == Screen.NAME && naming != null ? naming.from() : Screen.MAP);
    }

    private final class SaveButton extends Widget {
        @Override
        public void draw(Canvas c) {
            boolean on = canSave();
            c.fillRoundRect(x, y, w, h, 12, on ? Theme.ACCENT : Theme.SURFACE);
            c.text(naming != null && naming.id() != null ? "Save" : "Add waypoint", x + w / 2,
                    y + (h - TEXT_SIZE) / 2, TEXT_SIZE, FontWeight.SEMIBOLD, on ? Theme.TEXT : Theme.TEXT_DIM,
                    Align.CENTER);
        }

        @Override
        public boolean onTap(float px, float py) {
            if (!contains(px, py)) return false;
            saveName();
            return true;
        }
    }

    private final class Row extends Widget {
        final String key;
        private final Object what;
        WorldPos at;

        Row(String key, Object what) {
            this.key = key;
            this.what = what;
            this.h = what instanceof SharedPlace ? SHARED_ROW_H : ROW_H;
        }

        private void drawShared(Canvas c, SharedPlace p) {
            Locations.Shared s = p.share();
            float cy = y + 22;
            int colour = s.live() ? Theme.OK : Theme.ACCENT;
            Shapes.polygon(c, new float[] {MARK_X - 5.6f, cy + 3.2f, MARK_X + 5.6f, cy + 3.2f, MARK_X, cy + 11.5f},
                    colour);
            Shapes.disc(c, MARK_X, cy, 6.5f, colour);
            Shapes.disc(c, MARK_X, cy, 2.6f, Theme.BG);
            String where = at == null ? null : !sameServer(s, at) ? OTHER_SERVER
                    : !s.dimension().equals(at.dimension()) ? OTHER_DIMENSION
                    : MapText.blocks(Bearing.blocks(at.x(), at.z(), s.x() + 0.5, s.z() + 0.5));
            float wide = SHARED_RIGHT - NAME_X, room = wide;
            if (where != null) {
                c.text(where, SHARED_RIGHT, y + 11, LINE_SIZE, FontWeight.REGULAR, Theme.TEXT_DIM, Align.RIGHT);
                room = Math.max(0, wide - c.textWidth(where, LINE_SIZE, FontWeight.REGULAR) - 12);
            }
            c.text(MapText.ellipsize(c, p.name(), TEXT_SIZE, FontWeight.REGULAR, room), NAME_X, y + 10, TEXT_SIZE,
                    FontWeight.REGULAR, Theme.TEXT, Align.LEFT);
            place(c, NAME_X, y + 34, wide, SMALL_SIZE, s.dimension(), s.x(), s.y(), s.z());
            long now = clock.millis();
            Locations known = locations();
            String status = s.live() && known != null && known.unavailable(s.peer()) ? LOCATION_UNAVAILABLE
                    : s.live() ? "Live · " + Math.max(1, (s.endsAt() - now + 59_999) / 60_000) + " min left"
                    : MapText.age(now, s.at());
            c.text(status, NAME_X, y + 53, SMALL_SIZE, s.live() ? FontWeight.SEMIBOLD : FontWeight.REGULAR,
                    s.live() ? Theme.OK : Theme.TEXT_DIM, Align.LEFT);
            c.fillRect(NAME_X, y + h - 1, w - NAME_X, 1, SEPARATOR);
        }

        @Override
        public void draw(Canvas c) {
            if (what instanceof String none) {
                c.text(none, 20, y + (h - TEXT_SIZE) / 2, TEXT_SIZE, FontWeight.REGULAR, Theme.TEXT_DIM, Align.LEFT);
                return;
            }
            if (what instanceof SharedPlace p) {
                drawShared(c, p);
                return;
            }
            float cy = y + h / 2;
            String name, dimension;
            int bx, by, bz;
            if (what instanceof Waypoint p) {
                if (isTarget(p)) Shapes.ring(c, MARK_X, cy, 12.5f, 10.5f, Theme.TEXT);
                Shapes.disc(c, MARK_X, cy, 7, p.colour() | 0xFF000000);
                name = p.name();
                dimension = p.dimension();
                bx = p.x();
                by = p.y();
                bz = p.z();
            } else {
                Death d = (Death) what;
                Shapes.disc(c, MARK_X, cy, 8, Theme.DANGER);
                Shapes.line(c, MARK_X - 3.5f, cy - 3.5f, MARK_X + 3.5f, cy + 3.5f, 2, Theme.TEXT);
                Shapes.line(c, MARK_X - 3.5f, cy + 3.5f, MARK_X + 3.5f, cy - 3.5f, 2, Theme.TEXT);
                name = MapText.age(clock.millis(), d.at());
                dimension = d.dimension();
                bx = d.x();
                by = d.y();
                bz = d.z();
            }
            float wide = DISTANCE_RIGHT - NAME_X, room = wide;
            if (at != null && dimension.equals(at.dimension())) {
                String distance = MapText.blocks(Bearing.blocks(at.x(), at.z(), bx + 0.5, bz + 0.5));
                c.text(distance, DISTANCE_RIGHT, y + 11, LINE_SIZE, FontWeight.REGULAR, Theme.TEXT_DIM, Align.RIGHT);
                room = Math.max(0, wide - c.textWidth(distance, LINE_SIZE, FontWeight.REGULAR) - 12);
            }
            c.text(MapText.ellipsize(c, name, TEXT_SIZE, FontWeight.REGULAR, room), NAME_X, y + 10, TEXT_SIZE,
                    FontWeight.REGULAR, Theme.TEXT, Align.LEFT);
            place(c, NAME_X, y + 34, wide, SMALL_SIZE, dimension, bx, by, bz);
            MenuDots.draw(c, DOTS_X, cy, Theme.TEXT_DIM);
            c.fillRect(NAME_X, y + h - 1, w - NAME_X, 1, SEPARATOR);
        }

        @Override
        public boolean onTap(float px, float py) {
            if (!contains(px, py) || what instanceof String) return false;
            if (what instanceof SharedPlace p) {
                Locations.Shared s = p.share();
                if (at != null && here(s, at)) {
                    show(Screen.MAP);
                    centre = new Centre(s.dimension(), s.x(), s.z(), false);
                }
                return true;
            }
            menuFor = what;
            deleteArmed = false;
            return true;
        }
    }
}
