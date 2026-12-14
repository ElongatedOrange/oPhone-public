package com.elongatedorange.ophone.core.apps;

import com.elongatedorange.ophone.core.os.App;
import com.elongatedorange.ophone.core.data.Settings;
import com.elongatedorange.ophone.core.ui.Align;
import com.elongatedorange.ophone.core.ui.Canvas;
import com.elongatedorange.ophone.core.ui.FontWeight;
import com.elongatedorange.ophone.core.ui.ImageRef;
import com.elongatedorange.ophone.core.ui.Motion;
import com.elongatedorange.ophone.core.ui.Theme;
import com.elongatedorange.ophone.core.ui.widgets.IconTile;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.Consumer;
import java.util.function.ToIntFunction;

public final class HomeScreen {
    private static final int COLUMNS = 4;
    private static final float GRID_X = 20, GRID_Y = 70, CELL_W = 80, ROW_H = 104;
    private static final float TILE_W = 72, TILE_H = 88, ICON = 72;
    private static final float DOCK_X = 12, DOCK_Y = 648, DOCK_W = 336, DOCK_H = 92, DOCK_RADIUS = 28;
    private static final float DOCK_TILE_Y = 654;
    private static final int DOCK_BG = 0x66000000;

    private static final ImageRef FOLDER_ICON = new ImageRef.Builtin("app/games");
    private static final float CARD_X = DOCK_X, CARD_W = DOCK_W, CARD_RADIUS = DOCK_RADIUS, CARD_PAD = 12;
    private static final float FOLDER_TITLE_SIZE = 24, FOLDER_TITLE_GAP = 16;
    private static final float FOLDER_MID_Y = (Theme.STATUS_BAR_H + DOCK_Y) / 2;
    private static final int SCRIM = 0xB3000000;
    private static final int CARD_BG = 0xF21C1C1E;

    public record Point(float x, float y) {}

    private record Folder(String name, IconTile tile, List<IconTile> apps, float cardY, float cardH) {
        boolean onCard(float x, float y) {
            return x >= CARD_X && x < CARD_X + CARD_W && y >= cardY && y < cardY + cardH;
        }
    }

    private final List<IconTile> grid = new ArrayList<>();
    private final List<IconTile> dock = new ArrayList<>();
    private final Map<String, Folder> folders = new LinkedHashMap<>();
    private Folder open;
    private Folder fading;
    private final Motion.Tween folderShown = new Motion.Tween(240f);

    public HomeScreen(List<App> apps, Set<String> dockIds, Consumer<String> open) {
        List<App> docked = new ArrayList<>();
        List<Object> cells = new ArrayList<>();
        Map<String, List<App>> members = new LinkedHashMap<>();
        for (App app : apps) {
            String folder = app.folder();
            if (dockIds.contains(app.id()) && docked.size() < COLUMNS) {
                docked.add(app);
            } else if (folder == null) {
                cells.add(app);
            } else {
                if (!members.containsKey(folder)) cells.add(folder);
                members.computeIfAbsent(folder, name -> new ArrayList<>()).add(app);
            }
        }
        float dockLeft = DOCK_X + DOCK_W / 2 - docked.size() * CELL_W / 2 + (CELL_W - TILE_W) / 2;
        for (int i = 0; i < docked.size(); i++) {
            dock.add(tile(docked.get(i), open, dockLeft + i * CELL_W, DOCK_TILE_Y));
        }
        for (int i = 0; i < cells.size(); i++) {
            float x = column(i), y = GRID_Y + (i / COLUMNS) * ROW_H;
            if (cells.get(i) instanceof App app) {
                grid.add(tile(app, open, x, y));
            } else {
                String name = (String) cells.get(i);
                folders.put(name, folder(name, members.get(name), open, x, y));
            }
        }
    }

    private static float column(int index) {
        return GRID_X + (index % COLUMNS) * CELL_W + (CELL_W - TILE_W) / 2;
    }

    private Folder folder(String name, List<App> apps, Consumer<String> open, float x, float y) {
        int rows = (apps.size() + COLUMNS - 1) / COLUMNS;
        float cardH = 2 * CARD_PAD + (rows - 1) * ROW_H + TILE_H;
        float cardY = FOLDER_MID_Y - (FOLDER_TITLE_SIZE + FOLDER_TITLE_GAP + cardH) / 2 + FOLDER_TITLE_SIZE
                + FOLDER_TITLE_GAP;
        List<IconTile> tiles = new ArrayList<>();
        for (int i = 0; i < apps.size(); i++) {
            tiles.add(tile(apps.get(i), open, column(i), cardY + CARD_PAD + (i / COLUMNS) * ROW_H));
        }
        IconTile tile = new IconTile("", name, FOLDER_ICON, () -> this.open = folders.get(name));
        place(tile, x, y);
        return new Folder(name, tile, tiles, cardY, cardH);
    }

    private static IconTile tile(App app, Consumer<String> open, float x, float y) {
        IconTile t = new IconTile(app.id(), app.title(), app.icon(), () -> open.accept(app.id()));
        place(t, x, y);
        return t;
    }

    private static void place(IconTile t, float x, float y) {
        t.x = x;
        t.y = y;
        t.w = TILE_W;
        t.h = TILE_H;
    }

    private static Point iconCentre(IconTile t) {
        return new Point(t.x + t.w / 2, t.y + ICON / 2);
    }

    public Optional<Point> tileCentre(String appId) {
        for (List<IconTile> tiles : open == null ? List.of(dock, grid) : List.of(open.apps())) {
            for (IconTile t : tiles) {
                if (t.appId.equals(appId)) return Optional.of(iconCentre(t));
            }
        }
        return Optional.empty();
    }

    public Optional<Point> folderCentre(String folder) {
        return Optional.ofNullable(folders.get(folder)).map(f -> iconCentre(f.tile()));
    }

    public Optional<String> openFolder() {
        return Optional.ofNullable(open).map(Folder::name);
    }

    public boolean onBack() {
        boolean wasOpen = open != null;
        open = null;
        return wasOpen;
    }

    public void closeFolder() {
        open = null;
    }

    public void appOpened(String appId) {
        Folder f = open;
        if (f != null && f.apps().stream().noneMatch(t -> t.appId.equals(appId))) open = null;
    }

    public void draw(Canvas c, Settings settings) {
        draw(c, settings, appId -> 0);
    }

    public void draw(Canvas c, Settings settings, ToIntFunction<String> badges) {
        LockScreen.drawWallpaper(c, settings);
        for (IconTile t : grid) t.draw(c, badges.applyAsInt(t.appId));
        for (Folder each : folders.values()) {
            int sum = 0;
            for (IconTile t : each.apps()) sum += Math.max(0, badges.applyAsInt(t.appId));
            each.tile().draw(c, sum);
        }
        c.fillRoundRect(DOCK_X, DOCK_Y, DOCK_W, DOCK_H, DOCK_RADIUS, DOCK_BG);
        for (IconTile t : dock) t.draw(c, badges.applyAsInt(t.appId));
        if (open != null) fading = open;
        folderShown.target(open == null ? 0f : 1f);
        float v = folderShown.value();
        Folder f = v > 0.01f ? fading : null;
        if (f == null) {
            fading = null;
            return;
        }
        c.fillRect(0, 0, Theme.SCREEN_W, Theme.SCREEN_H, Motion.fade(SCRIM, v));
        float sc = Motion.lerp(0.82f, 1f, v);
        float px = f.tile().x + f.tile().w / 2, py = f.tile().y + ICON / 2;
        c.pushLayer(px * (1 - sc), py * (1 - sc), sc, v);
        c.text(f.name(), Theme.SCREEN_W / 2f, f.cardY() - FOLDER_TITLE_GAP - FOLDER_TITLE_SIZE, FOLDER_TITLE_SIZE,
                FontWeight.SEMIBOLD, Theme.TEXT, Align.CENTER);
        c.fillRoundRect(CARD_X, f.cardY(), CARD_W, f.cardH(), CARD_RADIUS, CARD_BG);
        for (IconTile t : f.apps()) t.draw(c, badges.applyAsInt(t.appId));
        c.popLayer();
    }

    public boolean onTap(float x, float y) {
        Folder f = open;
        if (f != null) {
            for (IconTile t : f.apps()) if (t.onTap(x, y)) return true;
            if (!f.onCard(x, y)) open = null;
            return true;
        }
        for (IconTile t : grid) if (t.onTap(x, y)) return true;
        for (Folder folder : folders.values()) if (folder.tile().onTap(x, y)) return true;
        for (IconTile t : dock) if (t.onTap(x, y)) return true;
        return false;
    }
}
