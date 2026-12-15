package com.elongatedorange.ophone.core.apps.og;

import com.elongatedorange.ophone.core.data.Clip;
import com.elongatedorange.ophone.core.data.Photo;
import com.elongatedorange.ophone.core.ui.Align;
import com.elongatedorange.ophone.core.ui.Canvas;
import com.elongatedorange.ophone.core.ui.FontWeight;
import com.elongatedorange.ophone.core.ui.ImageRef;
import com.elongatedorange.ophone.core.ui.Theme;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

final class OgPickerScreen extends OgScreen {
    static final String TITLE = "New post", EMPTY = "No photos or videos yet";
    static final int COLUMNS = 3;
    static final float GRID_X = 8, GRID_Y = OgUi.BODY_Y, CELL_W = 112, CELL_H = 199, GAP = 4;
    static final float GRID_BOTTOM = Theme.SCREEN_H - Theme.HOME_BAR_H;

    private static final float CELL_RADIUS = 6;

    private record Item(String id, long takenAtMillis, Clip clip) {}

    private final OrangeGramApp app;
    private final OgScroll scroll = new OgScroll();
    private List<Item> items = List.of();

    OgPickerScreen(OrangeGramApp app) {
        this.app = app;
    }

    @Override
    boolean immersive() {
        return true;
    }

    @Override
    void shown() {
        List<Item> merged = new ArrayList<>();
        for (Photo photo : app.ctx().photos().list()) {
            merged.add(new Item(photo.id(), photo.takenAtMillis(), null));
        }
        for (Clip clip : app.ctx().clips().list()) {
            merged.add(new Item(clip.id(), clip.takenAtMillis(), clip));
        }
        merged.sort((a, b) -> Long.compare(b.takenAtMillis(), a.takenAtMillis()));
        items = merged;
    }

    private static float cellX(int index) {
        return GRID_X + index % COLUMNS * (CELL_W + GAP);
    }

    private static float cellY(int index, float offset) {
        return GRID_Y + index / COLUMNS * (CELL_H + GAP) - offset;
    }

    @Override
    void draw(Canvas c, float partialTick) {
        OgUi.back(c, TITLE);
        if (items.isEmpty()) {
            OgUi.state(c, EMPTY);
            return;
        }
        int rows = (items.size() + COLUMNS - 1) / COLUMNS;
        float content = rows * CELL_H + (rows - 1) * GAP, view = GRID_BOTTOM - GRID_Y;
        float offset = scroll.shown(content - view);
        c.pushClip(0, GRID_Y, Theme.SCREEN_W, view);
        for (int i = 0; i < items.size(); i++) {
            float x = cellX(i), y = cellY(i, offset);
            if (y + CELL_H <= GRID_Y || y >= GRID_BOTTOM) {
                continue;
            }
            Item item = items.get(i);
            c.image(new ImageRef.Photo(item.id()), x, y, CELL_W, CELL_H, CELL_RADIUS);
            if (item.clip() != null) {
                c.fillRoundRect(x + CELL_W - 46, y + CELL_H - 26, 40, 20, 10, OgUi.SCRIM);
                c.text(item.clip().length(), x + CELL_W - 26, y + CELL_H - 22, 12, FontWeight.SEMIBOLD, Theme.TEXT,
                        Align.CENTER);
            }
        }
        c.popClip();
        scroll.thumb(c, GRID_Y, view, content);
    }

    @Override
    boolean onTap(float x, float y) {
        if (OgUi.backAt(x, y)) {
            app.pop();
            return true;
        }
        if (y < GRID_Y || y >= GRID_BOTTOM) {
            return false;
        }
        for (int i = 0; i < items.size(); i++) {
            float cx = cellX(i), cy = cellY(i, scroll.offset());
            if (OgUi.inside(x, y, cx, cy, CELL_W, CELL_H)) {
                choose(items.get(i));
                return true;
            }
        }
        return false;
    }

    private void choose(Item item) {
        if (item.clip() != null) {
            Path file = app.ctx().clips().path(item.id()).orElse(null);
            if (file != null) {
                app.push(new OgEditorScreen(app, OgComposition.reel(item.clip(), file)));
            }
            return;
        }
        Path file = app.ctx().photos().path(item.id()).orElse(null);
        if (file != null) {
            app.push(new OgEditorScreen(app, OgComposition.photo(item.id(), file)));
        }
    }

    @Override
    boolean onScroll(float x, float y, float amount) {
        scroll.by(amount);
        return true;
    }
}
