package com.elongatedorange.ophone.core.apps.og;

import com.elongatedorange.ophone.core.ui.Align;
import com.elongatedorange.ophone.core.ui.Canvas;
import com.elongatedorange.ophone.core.ui.FontWeight;
import com.elongatedorange.ophone.core.ui.ImageRef;
import com.elongatedorange.ophone.core.ui.Theme;
import com.elongatedorange.ophone.core.ui.widgets.TextField;
import com.elongatedorange.ophone.protocol.Limits;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

final class OgEditorScreen extends OgScreen {
    static final String PHOTO_TITLE = "New photo", REEL_TITLE = "New reel", NEXT = "Next";
    static final String TEXT = "Text", TRIM = "Trim", SOUND = "Sound", SIZE = "Size", DELETE = "Delete";
    static final String PLACEHOLDER = "Text", HINT = "Tap Text to add words, then drag them into place";
    static final String DISCARD_TITLE = "Discard this post?", DISCARD = "Discard", KEEP = "Keep editing";

    static final float PREVIEW_X = 62, PREVIEW_Y = OgUi.BODY_Y + 4, PREVIEW_W = 236, PREVIEW_H = 420;
    static final float NEXT_X = 280, PANEL_Y = 528, PANEL_H = 48;
    static final float FIELD_X = 12, FIELD_W = 150, SIZE_X = 168, SIZE_W = 48, COLOUR_X = 222, COLOUR_W = 40;
    static final float DELETE_X = 268, DELETE_W = 80;
    static final float STRIP_X = 20, STRIP_Y = 584, CHIP_W = 64, THUMB_W = 42, THUMB_H = 56;
    static final float TOOLS_Y = 680, TOOL_X = 16, TOOL_W = 104, TOOL_H = 40, TOOL_GAP = 8;

    private static final float BUTTON_H = 44, LABEL_SIZE = 12, HINT_SIZE = 13, REACH = 22, FRAME = 1;
    private static final int TEXT_TOOL = 0, TRIM_TOOL = 1, SOUND_TOOL = 2;

    private final OrangeGramApp app;
    private final OgComposition draft;
    private final OgDraftPlayer player;
    private final TextField field = new TextField(PLACEHOLDER, Limits.OG_OVERLAY_TEXT_MAX);
    private OgTrimBar.Handle trimming;
    private List<float[]> boxes = List.of();
    private boolean dragging;
    private boolean showing;

    OgEditorScreen(OrangeGramApp app, OgComposition draft) {
        this.app = app;
        this.draft = draft;
        this.player = new OgDraftPlayer(app, draft);
        field.x = FIELD_X;
        field.y = PANEL_Y + (PANEL_H - BUTTON_H) / 2;
        field.w = FIELD_W;
        field.h = BUTTON_H;
    }

    static float chipX(OgFilter filter) {
        return STRIP_X + filter.ordinal() * CHIP_W + CHIP_W / 2;
    }

    static float toolX(int index) {
        return TOOL_X + index * (TOOL_W + TOOL_GAP) + TOOL_W / 2;
    }

    static String label(OgFilter filter) {
        String name = filter.name();
        return name.charAt(0) + name.substring(1).toLowerCase(Locale.ROOT);
    }

    @Override
    boolean immersive() {
        return true;
    }

    @Override
    void shown() {
        showing = true;
        if (draft.unmeasured()) {
            measure();
        }
        player.start();
    }

    @Override
    void hidden() {
        showing = false;
        dragging = false;
        trimming = null;
        syncText();
        field.blur();
        player.stop();
    }

    private void measure() {
        int start = draft.trimStart();
        Path file = draft.file();
        app.ctx().background(() -> OgPostPrep.longestPostableMillis(file, start), found -> {
            int end = draft.trimEnd();
            found.ifPresent(millis -> draft.measured(start, millis));
            if (showing && draft.trimEnd() != end) {
                player.restart();
            }
        });
    }

    private boolean editingText() {
        return draft.selected() >= 0;
    }

    private void syncText() {
        if (editingText()) {
            draft.text(field.value());
        }
    }

    private void select(int index) {
        syncText();
        draft.select(index);
        edit();
    }

    private void edit() {
        if (editingText()) {
            field.setValue(draft.items().get(draft.selected()).text());
            field.onTap(field.x + field.w / 2, field.y + field.h / 2);
        } else {
            field.blur();
        }
    }

    @Override
    TextField typing() {
        return editingText() ? field : null;
    }

    @Override
    void submit() {
        field.blur();
    }

    private List<OgOverlay.Item> shownItems() {
        List<OgOverlay.Item> shown = new ArrayList<>(draft.items());
        int selected = draft.selected();
        if (selected >= 0 && shown.get(selected).text().isEmpty()) {
            OgOverlay.Item item = shown.get(selected);
            shown.set(selected, new OgOverlay.Item(PLACEHOLDER, item.x(), item.y(), item.size(), item.rgb()));
        }
        return shown;
    }

    private ImageRef picture() {
        return draft.reel() ? new ImageRef.FilteredClip(draft.sourceId(), player.frame(), draft.filter())
                : new ImageRef.FilteredPhoto(draft.sourceId(), draft.filter());
    }

    @Override
    void draw(Canvas c, float partialTick) {
        syncText();
        OgUi.back(c, draft.reel() ? REEL_TITLE : PHOTO_TITLE);
        c.text(NEXT, Theme.SCREEN_W - 16, OgUi.TOP + 17, OgUi.BACK_SIZE, FontWeight.SEMIBOLD, OgUi.ACCENT,
                Align.RIGHT);
        c.image(picture(), PREVIEW_X, PREVIEW_Y, PREVIEW_W, PREVIEW_H, 0);
        c.pushClip(PREVIEW_X, PREVIEW_Y, PREVIEW_W, PREVIEW_H);
        OgOverlay.draw(c, shownItems(), PREVIEW_X, PREVIEW_Y, PREVIEW_W, PREVIEW_H);
        drawSelection(c);
        c.popClip();
        drawPanel(c);
        drawStrip(c);
        drawTools(c);
    }

    private static float[] box(Canvas c, OgOverlay.Item item) {
        float size = OgOverlay.BASE_TEXT * item.size() * PREVIEW_W / OgOverlay.BASE_WIDTH;
        String text = item.text().isEmpty() ? PLACEHOLDER : item.text();
        float half = Math.max(REACH, c.textWidth(text, size, FontWeight.SEMIBOLD) / 2 + 6);
        float cx = PREVIEW_X + item.x() * PREVIEW_W, cy = PREVIEW_Y + item.y() * PREVIEW_H;
        float tall = Math.max(REACH, size);
        return new float[] {cx - half, cy - tall, 2 * half, 2 * tall};
    }

    private void drawSelection(Canvas c) {
        List<float[]> measured = new ArrayList<>();
        for (OgOverlay.Item item : draft.items()) {
            measured.add(box(c, item));
        }
        boxes = measured;
        if (!editingText()) {
            return;
        }
        float[] b = boxes.get(draft.selected());
        c.fillRect(b[0], b[1], b[2], FRAME, Theme.TEXT);
        c.fillRect(b[0], b[1] + b[3] - FRAME, b[2], FRAME, Theme.TEXT);
        c.fillRect(b[0], b[1], FRAME, b[3], Theme.TEXT);
        c.fillRect(b[0] + b[2] - FRAME, b[1], FRAME, b[3], Theme.TEXT);
    }

    private void drawPanel(Canvas c) {
        if (editingText()) {
            OgOverlay.Item item = draft.items().get(draft.selected());
            float y = field.y;
            field.draw(c);
            OgUi.button(c, SIZE, SIZE_X, y, SIZE_W, BUTTON_H, false);
            c.fillRoundRect(COLOUR_X, y, COLOUR_W, BUTTON_H, 10, Theme.SURFACE);
            c.fillRoundRect(COLOUR_X + COLOUR_W / 2 - 11, y + BUTTON_H / 2 - 11, 22, 22, 11, OgUi.CHIP);
            c.fillRoundRect(COLOUR_X + COLOUR_W / 2 - 9, y + BUTTON_H / 2 - 9, 18, 18, 9, 0xFF000000 | item.rgb());
            c.fillRoundRect(DELETE_X, y, DELETE_W, BUTTON_H, 10, Theme.SURFACE);
            c.text(DELETE, DELETE_X + DELETE_W / 2, y + (BUTTON_H - 15) / 2, 15, FontWeight.SEMIBOLD, Theme.DANGER,
                    Align.CENTER);
        } else if (draft.reel()) {
            OgTrimBar.draw(c, draft, PANEL_Y);
        } else {
            c.text(HINT, Theme.SCREEN_W / 2f, PANEL_Y + (PANEL_H - HINT_SIZE) / 2, HINT_SIZE, FontWeight.REGULAR,
                    Theme.TEXT_DIM, Align.CENTER);
        }
    }

    private void drawStrip(Canvas c) {
        for (OgFilter filter : OgFilter.values()) {
            float cx = chipX(filter);
            boolean on = filter == draft.filter();
            if (on) {
                c.fillRoundRect(cx - THUMB_W / 2 - 3, STRIP_Y - 3, THUMB_W + 6, THUMB_H + 6, 8, OgUi.ACCENT);
            }
            c.image(new ImageRef.FilteredPhoto(draft.sourceId(), filter), cx - THUMB_W / 2, STRIP_Y, THUMB_W, THUMB_H,
                    6);
            c.text(label(filter), cx, STRIP_Y + THUMB_H + 7, LABEL_SIZE, on ? FontWeight.SEMIBOLD : FontWeight.REGULAR,
                    on ? OgUi.ACCENT : Theme.TEXT_DIM, Align.CENTER);
        }
    }

    private int tools() {
        return draft.reel() ? 3 : 1;
    }

    private void drawTools(Canvas c) {
        String[] labels = {TEXT, TRIM, SOUND};
        for (int i = 0; i < tools(); i++) {
            OgUi.button(c, labels[i], toolX(i) - TOOL_W / 2, TOOLS_Y, TOOL_W, TOOL_H, false);
        }
    }

    private void leave() {
        syncText();
        if (draft.dirty()) {
            app.push(new OgConfirmSheet(app, DISCARD_TITLE, DISCARD, KEEP, app::pop));
        } else {
            app.pop();
        }
    }

    @Override
    boolean onTap(float x, float y) {
        syncText();
        if (OgUi.backAt(x, y)) {
            leave();
            return true;
        }
        if (x >= NEXT_X && y >= OgUi.TOP && y < OgUi.BODY_Y) {
            select(-1);
            app.push(new OgCaptionScreen(app, draft));
            return true;
        }
        if (OgUi.inside(x, y, PREVIEW_X, PREVIEW_Y, PREVIEW_W, PREVIEW_H)) {
            tapPreview(x, y);
            return true;
        }
        if (y >= PANEL_Y && y < PANEL_Y + PANEL_H) {
            return tapPanel(x, y);
        }
        if (y >= STRIP_Y && y < STRIP_Y + THUMB_H + 24) {
            int index = (int) ((x - STRIP_X) / CHIP_W);
            if (x >= STRIP_X && index < OgFilter.values().length) {
                draft.filter(OgFilter.values()[index]);
                return true;
            }
            return false;
        }
        if (y >= TOOLS_Y && y < TOOLS_Y + TOOL_H) {
            return tapTool(x);
        }
        return false;
    }

    private void tapPreview(float x, float y) {
        for (int i = Math.min(boxes.size(), draft.items().size()) - 1; i >= 0; i--) {
            float[] b = boxes.get(i);
            if (OgUi.inside(x, y, b[0], b[1], b[2], b[3])) {
                if (i != draft.selected()) {
                    select(i);
                }
                dragging = true;
                return;
            }
        }
        select(-1);
    }

    private boolean tapPanel(float x, float y) {
        if (editingText()) {
            if (field.contains(x, y)) {
                return field.onTap(x, y);
            }
            if (x >= SIZE_X && x < SIZE_X + SIZE_W) {
                draft.cycleSize();
            } else if (x >= COLOUR_X && x < COLOUR_X + COLOUR_W) {
                draft.cycleColour();
            } else if (x >= DELETE_X && x < DELETE_X + DELETE_W) {
                draft.delete();
                field.blur();
            } else {
                return false;
            }
            return true;
        }
        if (draft.reel()) {
            trimming = OgTrimBar.grab(draft, x);
            return trimming != null;
        }
        return false;
    }

    private boolean tapTool(float x) {
        int index = (int) ((x - TOOL_X) / (TOOL_W + TOOL_GAP));
        if (x < TOOL_X || index >= tools()) {
            return false;
        }
        if (index == TEXT_TOOL) {
            syncText();
            if (draft.addText()) {
                edit();
            }
        } else if (index == TRIM_TOOL) {
            select(-1);
        } else if (index == SOUND_TOOL) {
            select(-1);
            app.push(new OgMusicSheet(app, draft, player));
        }
        return true;
    }

    @Override
    void pointer(float x, float y, boolean held) {
        if (!held) {
            if (trimming != null) {
                trimming = null;
                if (draft.unmeasured()) {
                    measure();
                }
                player.restart();
            }
            dragging = false;
            return;
        }
        if (trimming != null) {
            OgTrimBar.move(draft, trimming, x);
        } else if (dragging && editingText()) {
            draft.move((x - PREVIEW_X) / PREVIEW_W, (y - PREVIEW_Y) / PREVIEW_H);
        }
    }

    @Override
    boolean onBack() {
        if (field.focused()) {
            field.blur();
            return true;
        }
        if (draft.dirty()) {
            leave();
            return true;
        }
        return false;
    }
}
