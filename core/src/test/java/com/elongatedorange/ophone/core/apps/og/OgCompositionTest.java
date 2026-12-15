package com.elongatedorange.ophone.core.apps.og;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.elongatedorange.ophone.core.data.Clip;
import com.elongatedorange.ophone.protocol.Limits;
import com.elongatedorange.ophone.protocol.OgKind;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.Test;

class OgCompositionTest {
    static final Path FILE = Path.of("clip.avi");

    private static OgComposition reel(long millis) {
        return OgComposition.reel(new Clip("c1", "c1.avi", 0, false, millis, (int) (millis / 50), 360, 640), FILE);
    }

    private static OgComposition photo() {
        return OgComposition.photo("p1", Path.of("p1.png"));
    }

    @Test
    void aFreshPhotoIsUnchangedAndUnfiltered() {
        OgComposition c = photo();
        assertEquals(OgKind.PHOTO, c.kind());
        assertEquals(OgFilter.NONE, c.filter());
        assertFalse(c.dirty());
        OgDraft draft = c.draft("hello");
        assertEquals(new OgDraft(OgKind.PHOTO, "p1", OgFilter.NONE, List.of(), 0, 0, null, 0, 100, 100, "hello"),
                draft);
    }

    @Test
    void aFreshReelSelectsFromTheStartUpToTheCap() {
        assertEquals(8_000, reel(8_000).trimEnd());
        OgComposition longer = reel(45_000);
        assertEquals(0, longer.trimStart());
        assertEquals(Limits.OG_REEL_MAX_MILLIS, longer.trimEnd());
        assertFalse(longer.dirty());
    }

    @Test
    void choosingAFilterMarksItChangedAndDropsPreparedMedia() {
        OgComposition c = photo();
        OgPostPrep.Ready ready = new OgPostPrep.Ready(new byte[1], new byte[1], 0);
        c.prepared(ready);
        c.filter(OgFilter.NONE);
        assertSame(ready, c.prepared());
        assertFalse(c.dirty());
        c.filter(OgFilter.SEPIA);
        assertTrue(c.dirty());
        assertNull(c.prepared());
        assertEquals(OgFilter.SEPIA, c.draft("").filter());
    }

    @Test
    void textItemsAreAddedSelectedAndCapped() {
        OgComposition c = photo();
        for (int i = 0; i < Limits.OG_OVERLAY_ITEMS_MAX; i++) {
            assertTrue(c.addText());
            assertEquals(i, c.selected());
        }
        assertFalse(c.addText());
        assertEquals(Limits.OG_OVERLAY_ITEMS_MAX, c.items().size());
        assertEquals(new OgOverlay.Item("", 0.5f, 0.5f, OgOverlay.SIZES.get(0), OgOverlay.COLOURS.get(0)),
                c.items().get(0));
        assertTrue(c.dirty());
    }

    @Test
    void theSelectedTextIsTypedMovedSizedColouredAndDeleted() {
        OgComposition c = photo();
        c.addText();
        c.text("x".repeat(Limits.OG_OVERLAY_TEXT_MAX + 5));
        assertEquals(Limits.OG_OVERLAY_TEXT_MAX, c.items().get(0).text().length());
        c.text("hi");
        c.move(0.25f, 2f);
        c.cycleSize();
        c.cycleColour();
        assertEquals(new OgOverlay.Item("hi", 0.25f, 1f, OgOverlay.SIZES.get(1), OgOverlay.COLOURS.get(1)),
                c.items().get(0));
        for (int i = 1; i < OgOverlay.SIZES.size(); i++) c.cycleSize();
        for (int i = 1; i < OgOverlay.COLOURS.size(); i++) c.cycleColour();
        assertEquals(OgOverlay.SIZES.get(0), c.items().get(0).size());
        assertEquals(OgOverlay.COLOURS.get(0), c.items().get(0).rgb());
        c.delete();
        assertTrue(c.items().isEmpty());
        assertEquals(-1, c.selected());
        c.text("ignored");
        c.move(0, 0);
        c.cycleSize();
        c.delete();
        assertTrue(c.items().isEmpty());
    }

    @Test
    void emptyTextItemsAreLeftOutOfTheDraft() {
        OgComposition c = photo();
        c.addText();
        c.addText();
        c.text("kept");
        assertEquals(List.of(new OgOverlay.Item("kept", 0.5f, 0.5f, 1f, 0xFFFFFF)), c.draft("").overlay());
    }

    @Test
    void selectingOutsideTheListSelectsNothing() {
        OgComposition c = photo();
        c.addText();
        c.select(4);
        assertEquals(-1, c.selected());
        c.select(0);
        assertEquals(0, c.selected());
    }

    @Test
    void trimKeepsAtLeastOneSecond() {
        OgComposition c = reel(10_000);
        c.trimEnd(200);
        assertEquals(OgComposition.MIN_TRIM_MILLIS, c.trimEnd());
        c.trimEnd(6_000);
        c.trimStart(5_900);
        assertEquals(5_000, c.trimStart());
        assertEquals(6_000, c.trimEnd());
        assertTrue(c.dirty());
    }

    @Test
    void aClipShorterThanASecondIsUsedWhole() {
        OgComposition c = reel(600);
        c.trimStart(300);
        c.trimEnd(100);
        assertEquals(0, c.trimStart());
        assertEquals(600, c.trimEnd());
    }

    @Test
    void trimNeverRunsPastTheClipOrTheLengthCap() {
        OgComposition c = reel(45_000);
        c.trimEnd(99_000);
        assertEquals(Limits.OG_REEL_MAX_MILLIS, c.trimEnd());
        c.trimStart(30_000);
        assertEquals(19_000, c.trimStart());
        assertEquals(20_000, c.trimEnd());
        c.trimEnd(99_000);
        assertEquals(39_000, c.trimEnd());
        c.trimStart(2_000);
        assertEquals(2_000 + Limits.OG_REEL_MAX_MILLIS, c.trimEnd());
        c.trimStart(30_000);
        c.trimEnd(99_000);
        assertEquals(41_000, c.trimEnd());
        c.trimStart(40_000);
        c.trimEnd(99_000);
        assertEquals(45_000, c.trimEnd());
    }

    @Test
    void theMeasuredLongestLengthForTheStartCapsTheEnd() {
        OgComposition c = reel(45_000);
        assertTrue(c.unmeasured());
        c.measured(5_000, 3_000);
        assertTrue(c.unmeasured());
        assertEquals(Limits.OG_REEL_MAX_MILLIS, c.trimEnd());
        c.measured(0, 7_000);
        assertFalse(c.unmeasured());
        assertEquals(7_000, c.trimEnd());
        assertEquals(7_000, c.longestMillis());
        c.trimEnd(9_000);
        assertEquals(7_000, c.trimEnd());
        c.trimStart(1_000);
        assertTrue(c.unmeasured());
        assertEquals(Limits.OG_REEL_MAX_MILLIS, c.longestMillis());
    }

    @Test
    void trimChangesDropPreparedMedia() {
        OgComposition c = reel(10_000);
        c.prepared(new OgPostPrep.Ready(new byte[1], new byte[1], 10_000));
        c.trimEnd(10_000);
        assertTrue(c.prepared() != null);
        c.trimEnd(4_000);
        assertNull(c.prepared());
    }

    @Test
    void soundSettingsAreClampedAndReachTheDraft() {
        OgComposition c = reel(10_000);
        c.music("music.cat", 185_000);
        c.musicStart(15_000);
        c.musicVolume(140);
        c.soundVolume(-3);
        OgDraft draft = c.draft("cap");
        assertEquals("music.cat", draft.musicTrack());
        assertEquals(15_000, draft.musicStartMillis());
        assertEquals(100, draft.musicVolume());
        assertEquals(0, draft.soundVolume());
        c.musicStart(999_000);
        assertEquals(180_000, c.musicStart());
        c.musicStart(-5);
        assertEquals(0, c.musicStart());
        assertTrue(c.dirty());
    }

    @Test
    void theMusicOffsetStopsAtTheLimitHoweverLongTheTrack() {
        OgComposition c = reel(10_000);
        c.music("music.long", 1_800_000);
        c.musicStart(999_000);
        assertEquals(com.elongatedorange.ophone.protocol.Limits.OG_MUSIC_START_MAX, c.musicStart());
        assertEquals(600_000, c.draft("").musicStartMillis());
    }

    @Test
    void changingOrClearingTheTrackResetsWhereItStarts() {
        OgComposition c = reel(10_000);
        c.music("music.cat", 185_000);
        c.musicStart(15_000);
        c.music("music.far", 0);
        assertEquals(0, c.musicStart());
        assertFalse(c.offsetKnown());
        c.musicStart(5_000);
        assertEquals(0, c.musicStart());
        c.music(null, 0);
        assertNull(c.draft("").musicTrack());
    }

    @Test
    void soundSettingsKeepPreparedMedia() {
        OgComposition c = reel(10_000);
        OgPostPrep.Ready ready = new OgPostPrep.Ready(new byte[1], new byte[1], 10_000);
        c.prepared(ready);
        c.soundVolume(50);
        c.addText();
        assertSame(ready, c.prepared());
    }

    @Test
    void theFrameShownLoopsInsideTheSelection() {
        OgComposition c = reel(10_000);
        c.trimStart(2_000);
        c.trimEnd(4_000);
        assertEquals(40, c.frameAt(0));
        assertEquals(60, c.frameAt(1_000));
        assertEquals(40, c.frameAt(2_000));
        assertEquals(0, photo().frameAt(500));
    }
}
