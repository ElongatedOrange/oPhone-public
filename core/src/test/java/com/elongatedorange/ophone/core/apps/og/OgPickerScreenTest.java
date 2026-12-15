package com.elongatedorange.ophone.core.apps.og;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class OgPickerScreenTest {
    @TempDir Path dir;
    OgFixture f;

    @BeforeEach
    void setUp() {
        f = new OgFixture(dir);
        f.openReady();
    }

    @AfterEach
    void tearDown() {
        f.app.onClose();
    }

    private void open() {
        f.tapTab(OgTabBar.Tab.PLUS);
    }

    private static String cell(String id, int index) {
        float x = OgPickerScreen.GRID_X + index % 3 * (OgPickerScreen.CELL_W + OgPickerScreen.GAP);
        float y = OgPickerScreen.GRID_Y + index / 3 * (OgPickerScreen.CELL_H + OgPickerScreen.GAP);
        return "image(Photo[id=" + id + "], " + x + ", " + y + ", 112.0, 199.0, 6.0)";
    }

    private static float cellX(int index) {
        return OgPickerScreen.GRID_X + index % 3 * (OgPickerScreen.CELL_W + OgPickerScreen.GAP) + 50;
    }

    @Test
    void withNothingTakenItSaysSo() {
        open();
        assertTrue(f.shows(OgPickerScreen.EMPTY));
    }

    @Test
    void photosAndVideosAreListedNewestFirst() throws IOException {
        String old = f.addClip(40, 1_000L);
        String photo = f.addPhoto();
        String fresh = f.addClip(100, Long.MAX_VALUE);
        open();
        List<String> calls = f.draw();
        assertTrue(calls.contains(cell(fresh, 0)));
        assertTrue(calls.contains(cell(photo, 1)));
        assertTrue(calls.contains(cell(old, 2)));
        assertTrue(f.texts().contains("0:05"));
        assertTrue(f.texts().contains("0:02"));
    }

    @Test
    void choosingAPhotoOpensTheEditor() throws IOException {
        f.addPhoto();
        open();
        assertTrue(f.tap(cellX(0), OgPickerScreen.GRID_Y + 40));
        assertTrue(f.shows(OgEditorScreen.PHOTO_TITLE));
        assertEquals(2, f.app.screenDepth());
    }

    @Test
    void choosingAVideoOpensTheReelEditor() throws IOException {
        f.addPhoto();
        f.addClip(40, Long.MAX_VALUE);
        open();
        assertTrue(f.tap(cellX(0), OgPickerScreen.GRID_Y + 40));
        assertTrue(f.shows(OgEditorScreen.REEL_TITLE));
    }

    @Test
    void theGridScrolls() throws IOException {
        for (int i = 0; i < 13; i++) {
            f.addPhoto();
        }
        open();
        long shown = f.draw().stream().filter(call -> call.startsWith("image(Photo[")).count();
        assertTrue(shown < 13);
        f.scroll(-5000);
        float lastRow = OgPickerScreen.GRID_BOTTOM - OgPickerScreen.CELL_H;
        assertTrue(f.draw().stream().anyMatch(call -> call.startsWith("image(Photo[")
                && call.contains(", " + lastRow + ", ")));
    }

    @Test
    void backReturnsToTheFeed() {
        open();
        assertTrue(f.tap(30, OgUi.TOP + 20));
        assertEquals(0, f.app.screenDepth());
        assertFalse(f.shows(OgPickerScreen.TITLE));
    }
}
