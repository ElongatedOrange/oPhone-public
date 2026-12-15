package com.elongatedorange.ophone.core.apps.og;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.elongatedorange.ophone.core.input.KeyCapture;
import com.elongatedorange.ophone.core.phone.ReelPlayer;
import com.elongatedorange.ophone.protocol.Limits;
import java.io.IOException;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class OgEditorScreenTest {
    static final float PANEL_MID = OgEditorScreen.PANEL_Y + OgEditorScreen.PANEL_H / 2;
    static final float TOOLS_MID = OgEditorScreen.TOOLS_Y + OgEditorScreen.TOOL_H / 2;
    static final float MID_X = OgEditorScreen.PREVIEW_X + OgEditorScreen.PREVIEW_W / 2;
    static final float MID_Y = OgEditorScreen.PREVIEW_Y + OgEditorScreen.PREVIEW_H / 2;

    @TempDir Path dir;
    OgFixture f;
    String id;

    @BeforeEach
    void setUp() {
        f = new OgFixture(dir);
        f.openReady();
    }

    @AfterEach
    void tearDown() {
        f.app.onClose();
    }

    private void pick() {
        f.tapTab(OgTabBar.Tab.PLUS);
        f.tap(OgPickerScreen.GRID_X + 50, OgPickerScreen.GRID_Y + 40);
    }

    private void photo() throws IOException {
        id = f.addPhoto();
        pick();
    }

    private void reel(int frames) throws IOException {
        id = f.addClip(frames, Long.MAX_VALUE);
        pick();
    }

    private String preview(String ref) {
        return "image(" + ref + ", " + OgEditorScreen.PREVIEW_X + ", " + OgEditorScreen.PREVIEW_Y + ", "
                + OgEditorScreen.PREVIEW_W + ", " + OgEditorScreen.PREVIEW_H + ", 0.0)";
    }

    private boolean tool(int index) {
        return f.tap(OgEditorScreen.toolX(index), TOOLS_MID);
    }

    private boolean filter(OgFilter filter) {
        return f.tap(OgEditorScreen.chipX(filter), OgEditorScreen.STRIP_Y + 30);
    }

    @Test
    void aPhotoIsPreviewedWithTheFilterStripAndOnlyTheTextTool() throws IOException {
        photo();
        assertTrue(f.draw().contains(preview("FilteredPhoto[id=" + id + ", filter=NONE]")));
        List<String> texts = f.texts();
        assertTrue(texts.containsAll(List.of("None", "Vivid", "Mono", "Sepia", "Nether", OgEditorScreen.TEXT,
                OgEditorScreen.NEXT)));
        assertFalse(texts.contains(OgEditorScreen.TRIM));
        assertFalse(texts.contains(OgEditorScreen.SOUND));
        assertFalse(texts.contains("Activity"));
        assertTrue(f.draw().stream().anyMatch(call -> call.startsWith("image(FilteredPhoto[id=" + id
                + ", filter=SEPIA], ")));
        assertEquals(0, f.ctx.reelPlayer.plays);
    }

    @Test
    void choosingAFilterChangesThePreview() throws IOException {
        photo();
        assertTrue(filter(OgFilter.NETHER));
        assertTrue(f.draw().contains(preview("FilteredPhoto[id=" + id + ", filter=NETHER]")));
    }

    @Test
    void textIsAddedTypedAndDrawnOverThePreview() throws IOException {
        photo();
        assertEquals(KeyCapture.NONE, f.app.keyCapture());
        assertTrue(tool(0));
        assertEquals(KeyCapture.TEXT, f.app.keyCapture());
        assertTrue(f.shows(OgEditorScreen.PLACEHOLDER));
        f.type("hello");
        assertTrue(f.draw().stream().anyMatch(call -> call.startsWith("text(hello, " + MID_X + ", ")));
    }

    @Test
    void overlayTextStopsAtTheLimit() throws IOException {
        photo();
        tool(0);
        f.type("x".repeat(Limits.OG_OVERLAY_TEXT_MAX + 9));
        assertTrue(f.texts().contains("x".repeat(Limits.OG_OVERLAY_TEXT_MAX)));
    }

    @Test
    void theSelectedTextIsDraggedToAPosition() throws IOException {
        photo();
        tool(0);
        f.type("hi");
        assertTrue(f.tap(MID_X, MID_Y));
        f.drag(OgEditorScreen.PREVIEW_X + OgEditorScreen.PREVIEW_W / 4, OgEditorScreen.PREVIEW_Y + 42);
        f.release(0, 0);
        float x = OgEditorScreen.PREVIEW_X + OgEditorScreen.PREVIEW_W / 4;
        assertTrue(f.draw().stream().anyMatch(call -> call.startsWith("text(hi, " + x + ", ")));
        f.drag(MID_X, MID_Y);
        assertTrue(f.draw().stream().anyMatch(call -> call.startsWith("text(hi, " + x + ", ")));
    }

    @Test
    void sizeAndColourCycleAndDeleteRemovesTheText() throws IOException {
        photo();
        tool(0);
        f.type("hi");
        float small = OgOverlay.BASE_TEXT * OgEditorScreen.PREVIEW_W / OgOverlay.BASE_WIDTH;
        assertTrue(f.draw().stream().anyMatch(call -> call.startsWith("text(hi, ") && call.contains(", " + small
                + ", SEMIBOLD, -1, ")));
        assertTrue(f.tap(OgEditorScreen.SIZE_X + 10, PANEL_MID));
        assertTrue(f.tap(OgEditorScreen.COLOUR_X + 10, PANEL_MID));
        float bigger = OgOverlay.BASE_TEXT * OgOverlay.SIZES.get(1) * OgEditorScreen.PREVIEW_W / OgOverlay.BASE_WIDTH;
        int black = 0xFF000000 | OgOverlay.COLOURS.get(1);
        assertTrue(f.draw().stream().anyMatch(call -> call.startsWith("text(hi, ") && call.contains(", " + bigger
                + ", SEMIBOLD, " + black + ", ")));
        assertTrue(f.tap(OgEditorScreen.DELETE_X + 10, PANEL_MID));
        assertFalse(f.draw().stream().anyMatch(call -> call.startsWith("text(hi, ")));
        assertEquals(KeyCapture.NONE, f.app.keyCapture());
    }

    @Test
    void noMoreTextItemsThanTheLimit() throws IOException {
        photo();
        for (int i = 0; i < Limits.OG_OVERLAY_ITEMS_MAX; i++) {
            assertTrue(tool(0));
            f.type("t" + i);
            f.drag(MID_X, OgEditorScreen.PREVIEW_Y + 20 + i * 50);
        }
        f.tap(OgEditorScreen.PREVIEW_X + 4, OgEditorScreen.PREVIEW_Y + OgEditorScreen.PREVIEW_H - 4);
        assertEquals(KeyCapture.NONE, f.app.keyCapture());
        tool(0);
        assertEquals(KeyCapture.NONE, f.app.keyCapture());
        List<String> texts = f.texts();
        for (int i = 0; i < Limits.OG_OVERLAY_ITEMS_MAX; i++) {
            assertTrue(texts.contains("t" + i));
        }
        assertFalse(f.shows(OgEditorScreen.PLACEHOLDER + " " + OgEditorScreen.PLACEHOLDER));
    }

    @Test
    void tappingEmptyPreviewDeselects() throws IOException {
        photo();
        tool(0);
        f.type("hi");
        assertTrue(f.tap(MID_X, OgEditorScreen.PREVIEW_Y + 10));
        assertEquals(KeyCapture.NONE, f.app.keyCapture());
        assertTrue(f.tap(MID_X, MID_Y));
        assertEquals(KeyCapture.TEXT, f.app.keyCapture());
    }

    @Test
    void leavingUnchangedGoesStraightBack() throws IOException {
        photo();
        assertTrue(f.app.onBack());
        assertTrue(f.shows(OgPickerScreen.TITLE));
    }

    @Test
    void leavingWithChangesAsksFirst() throws IOException {
        photo();
        filter(OgFilter.MONO);
        assertTrue(f.tap(30, OgUi.TOP + 20));
        assertTrue(f.shows(OgEditorScreen.DISCARD_TITLE));
        assertTrue(f.tap(180, OgConfirmSheet.CANCEL_Y + 20));
        assertFalse(f.shows(OgEditorScreen.DISCARD_TITLE));
        assertTrue(f.draw().contains(preview("FilteredPhoto[id=" + id + ", filter=MONO]")));
        assertTrue(f.app.onBack());
        assertTrue(f.shows(OgEditorScreen.DISCARD_TITLE));
        assertTrue(f.tap(180, OgConfirmSheet.CONFIRM_Y + 20));
        assertTrue(f.shows(OgPickerScreen.TITLE));
        assertFalse(f.shows(OgEditorScreen.PHOTO_TITLE));
    }

    @Test
    void nextOpensTheCaptionStep() throws IOException {
        photo();
        assertTrue(f.tap(330, OgUi.TOP + 20));
        assertTrue(f.shows(OgCaptionScreen.TITLE));
        assertTrue(f.app.onBack());
        assertTrue(f.shows(OgEditorScreen.PHOTO_TITLE));
    }

    @Test
    void aReelPlaysItsSelectionWithTheFilterOnEachFrame() throws IOException {
        reel(100);
        assertEquals(1, f.ctx.reelPlayer.plays);
        assertEquals(f.ctx.clips().path(id).orElseThrow(), f.ctx.reelPlayer.playedPath);
        assertEquals(0, f.ctx.reelPlayer.fromMillis);
        assertEquals(5_000, f.ctx.reelPlayer.toMillis);
        assertEquals(1f, f.ctx.reelPlayer.soundVolume);
        assertTrue(f.draw().contains(preview("FilteredClip[id=" + id + ", frame=0, filter=NONE]")));
        f.ctx.reelPlayer.position = 6_000;
        filter(OgFilter.VIVID);
        assertTrue(f.draw().contains(preview("FilteredClip[id=" + id + ", frame=20, filter=VIVID]")));
        assertTrue(f.texts().containsAll(List.of(OgEditorScreen.TEXT, OgEditorScreen.TRIM, OgEditorScreen.SOUND)));
    }

    @Test
    void trimHandlesAreDraggedAndThePlayerFollows() throws IOException {
        reel(100);
        assertTrue(f.shows("Selected 5.0 s"));
        float end = OgTrimBar.X + OgTrimBar.W;
        assertTrue(f.tap(end - 2, PANEL_MID));
        f.drag(OgTrimBar.X + OgTrimBar.W * 0.6f, PANEL_MID);
        assertTrue(f.shows("Selected 3.0 s"));
        assertEquals(1, f.ctx.reelPlayer.plays);
        f.release(0, 0);
        assertEquals(2, f.ctx.reelPlayer.plays);
        assertEquals(3_000, f.ctx.reelPlayer.toMillis);
        assertTrue(f.tap(OgTrimBar.X + 2, PANEL_MID));
        f.drag(OgTrimBar.X + OgTrimBar.W * 0.2f, PANEL_MID);
        f.release(0, 0);
        assertEquals(1_000, f.ctx.reelPlayer.fromMillis);
        assertTrue(f.shows("Selected 2.0 s"));
        f.tap(OgTrimBar.X + OgTrimBar.W * 0.6f, PANEL_MID);
        f.drag(OgTrimBar.X, PANEL_MID);
        f.release(0, 0);
        assertTrue(f.shows("Selected 1.0 s"));
    }

    @Test
    void aLongVideoStartsCappedAndSaysHowLongAReelCanBe() throws IOException {
        reel(600);
        assertEquals(Limits.OG_REEL_MAX_MILLIS, f.ctx.reelPlayer.toMillis);
        assertTrue(f.shows("Selected 20.0 s · up to 20 s"));
    }

    @Test
    void theTrimToolReturnsFromTextToTheTrimBar() throws IOException {
        reel(100);
        tool(0);
        assertFalse(f.shows("Selected 5.0 s"));
        assertTrue(tool(1));
        assertTrue(f.shows("Selected 5.0 s"));
        assertEquals(KeyCapture.NONE, f.app.keyCapture());
    }

    @Test
    void soundOpensTheMusicSheetAndItsChoicesReachThePlayer() throws IOException {
        f.ctx.reelPlayer.tracks.add(new ReelPlayer.Track("music.cat", "Cat", 185_000));
        f.ctx.reelPlayer.tracks.add(new ReelPlayer.Track("music.far", "Far", 0));
        reel(100);
        assertTrue(tool(2));
        List<String> texts = f.texts();
        assertTrue(texts.containsAll(List.of(OgMusicSheet.TITLE, OgMusicSheet.NONE, "♪ Cat", "♪ Far",
                OgMusicSheet.RECORDED, OgMusicSheet.MUSIC)));
        assertTrue(texts.indexOf(OgMusicSheet.NONE) < texts.indexOf("♪ Cat"));
        assertFalse(f.shows(OgMusicSheet.STARTS));
        int plays = f.ctx.reelPlayer.plays;
        assertTrue(f.tap(100, OgMusicSheet.LIST_Y + OgMusicSheet.TRACK_H * 1.5f));
        assertEquals("music.cat", f.ctx.reelPlayer.musicTrack);
        assertTrue(f.ctx.reelPlayer.plays > plays);
        assertTrue(f.shows(OgMusicSheet.STARTS + "0:00"));
        assertTrue(f.tap(OgMusicSheet.LATER_X + 10, OgMusicSheet.OFFSET_Y + 20));
        assertTrue(f.tap(OgMusicSheet.LATER_X + 10, OgMusicSheet.OFFSET_Y + 20));
        assertTrue(f.tap(OgMusicSheet.EARLIER_X + 10, OgMusicSheet.OFFSET_Y + 20));
        assertEquals(5_000, f.ctx.reelPlayer.musicStartMillis);
        assertTrue(f.shows(OgMusicSheet.STARTS + "0:05"));
        assertTrue(f.tap(OgMusicSheet.SLIDER_X + OgMusicSheet.SLIDER_W / 2, OgMusicSheet.MUSIC_Y + 20));
        assertEquals(0.5f, f.ctx.reelPlayer.musicVolume);
        assertTrue(f.tap(OgMusicSheet.SLIDER_X, OgMusicSheet.SOUND_Y + 20));
        assertEquals(0f, f.ctx.reelPlayer.soundVolume);
        f.drag(OgMusicSheet.SLIDER_X + OgMusicSheet.SLIDER_W, OgMusicSheet.SOUND_Y + 20);
        f.release(0, 0);
        assertEquals(1f, f.ctx.reelPlayer.soundVolume);
        assertTrue(f.tap(100, OgMusicSheet.LIST_Y + OgMusicSheet.TRACK_H * 2.5f));
        assertEquals("music.far", f.ctx.reelPlayer.musicTrack);
        assertFalse(f.shows(OgMusicSheet.STARTS));
        assertTrue(f.tap(100, OgMusicSheet.LIST_Y + 10));
        assertEquals(null, f.ctx.reelPlayer.musicTrack);
        assertTrue(f.tap(180, 100));
        assertFalse(f.shows(OgMusicSheet.RECORDED));
        assertTrue(f.shows(OgEditorScreen.REEL_TITLE));
    }

    @Test
    void thePlayerStopsWhenTheEditorCloses() throws IOException {
        reel(100);
        int stopped = f.ctx.reelPlayer.stopped;
        assertTrue(f.app.onBack());
        assertEquals(stopped + 1, f.ctx.reelPlayer.stopped);
        assertTrue(f.shows(OgPickerScreen.TITLE));
    }

    @Test
    void thePlayerStopsWhenTheAppCloses() throws IOException {
        reel(100);
        int stopped = f.ctx.reelPlayer.stopped;
        f.app.onClose();
        assertTrue(f.ctx.reelPlayer.stopped > stopped);
    }
}
