package com.elongatedorange.ophone.core.apps;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.elongatedorange.ophone.core.call.Calls;
import com.elongatedorange.ophone.core.music.FakeMusicOutput;
import com.elongatedorange.ophone.core.music.MusicPlayer;
import com.elongatedorange.ophone.core.music.Track;
import com.elongatedorange.ophone.core.testing.FakePhoneContext;
import com.elongatedorange.ophone.core.testing.RecordingCanvas;
import com.elongatedorange.ophone.core.ui.Theme;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class MusicAppTest {
    @TempDir Path dir;
    FakePhoneContext ctx;
    FakeMusicOutput out;
    Calls.Phase phase = Calls.Phase.IDLE;
    MusicPlayer player;
    MusicApp app;

    @BeforeEach
    void setUp() {
        ctx = new FakePhoneContext(dir);
        out = new FakeMusicOutput("cat", "far", "wait", "ward");
        player = new MusicPlayer(out, () -> phase, 3L);
        ctx.music = player;
        app = new MusicApp();
        app.onOpen(ctx);
    }

    private RecordingCanvas draw() {
        RecordingCanvas c = new RecordingCanvas();
        app.draw(c, 0f);
        return c;
    }

    private List<String> texts() {
        List<String> found = new ArrayList<>();
        for (String call : draw().calls()) {
            if (!call.startsWith("text(")) continue;
            int end = call.length();
            for (int i = 0; i < 6; i++) end = call.lastIndexOf(", ", end - 1);
            found.add(call.substring(5, end));
        }
        return found;
    }

    private static float rowY(int row) {
        return MusicApp.LIST_Y + row * MusicApp.ROW_H + MusicApp.ROW_H / 2;
    }

    private String current() {
        return player.current().map(Track::id).orElse(null);
    }

    @Test
    void identity() {
        assertEquals("music", MusicApp.ID);
        assertEquals("music", app.id());
        assertEquals("Music", app.title());
        assertEquals("app/music", ((com.elongatedorange.ophone.core.ui.ImageRef.Builtin) app.icon()).name());
    }

    @Test
    void listsEveryTrackByTitleAndArtist() {
        List<String> t = texts();
        assertTrue(t.contains("Music"), t.toString());
        for (String id : List.of("cat", "far", "wait", "ward")) {
            assertTrue(t.contains(id), id + " in " + t);
        }
        assertTrue(t.contains("Artist"), t.toString());
    }

    @Test
    void aTitleWithoutAnArtistIsShownWhole() {
        assertEquals("Solo", MusicApp.name("Solo"));
        assertEquals("", MusicApp.artist("Solo"));
        assertEquals("cat", MusicApp.name("C418 - cat"));
        assertEquals("C418", MusicApp.artist("C418 - cat"));
        assertEquals("b - c", MusicApp.name("a - b - c"));
    }

    @Test
    void tappingARowPlaysThatTrack() {
        assertTrue(app.onTap(120, rowY(2)));
        assertEquals(List.of("start wait"), out.log);
        assertEquals("wait", current());
        assertTrue(app.onTap(120, rowY(0)));
        assertEquals("cat", current());
    }

    @Test
    void theBarsButtons() {
        assertTrue(app.onTap(MusicApp.PLAY_X, MusicApp.CONTROL_Y));
        assertTrue(player.playing());
        assertEquals("cat", current());
        assertTrue(app.onTap(MusicApp.NEXT_X, MusicApp.CONTROL_Y));
        assertEquals("far", current());
        assertTrue(app.onTap(MusicApp.NEXT_X, MusicApp.CONTROL_Y));
        assertTrue(app.onTap(MusicApp.PREVIOUS_X, MusicApp.CONTROL_Y));
        assertEquals("far", current());
        assertTrue(app.onTap(MusicApp.PLAY_X, MusicApp.CONTROL_Y));
        assertFalse(player.playing());
        assertEquals("stop", out.log.get(out.log.size() - 1));

        assertTrue(app.onTap(MusicApp.SHUFFLE_X, MusicApp.CONTROL_Y));
        assertTrue(player.shuffle());
        assertTrue(app.onTap(MusicApp.SHUFFLE_X, MusicApp.CONTROL_Y));
        assertFalse(player.shuffle());
        assertTrue(app.onTap(MusicApp.REPEAT_X, MusicApp.CONTROL_Y));
        assertTrue(player.repeat());
        assertTrue(app.onTap(MusicApp.REPEAT_X, MusicApp.CONTROL_Y));
        assertFalse(player.repeat());
    }

    @Test
    void aTapBetweenTheBarsButtonsDoesNothingToTheListBehind() {
        assertTrue(app.onTap(180, MusicApp.BAR_Y + 20));
        assertEquals(List.of(), out.log);
    }

    @Test
    void theBarNamesWhatIsPlaying() {
        assertTrue(texts().contains("Nothing playing"));
        player.play("far");
        List<String> t = texts();
        assertFalse(t.contains("Nothing playing"));
        assertEquals(2, t.stream().filter("far"::equals).count(), "in the list and in the bar: " + t);
    }

    @Test
    void playAndStopLookDifferent() {
        player.play("cat");
        String playing = draw().calls().toString();
        player.toggle();
        assertNotEquals(playing, draw().calls().toString());
    }

    @Test
    void shuffleAndRepeatShowWhenOn() {
        String off = draw().calls().toString();
        player.setShuffle(true);
        String shuffle = draw().calls().toString();
        player.setShuffle(false);
        player.setRepeat(true);
        String repeat = draw().calls().toString();
        assertNotEquals(off, shuffle);
        assertNotEquals(off, repeat);
        assertNotEquals(shuffle, repeat);
    }

    @Test
    void saysPausedForYourCallWhileHeld() {
        player.play("cat");
        assertFalse(texts().contains("Paused for your call"));
        phase = Calls.Phase.ACTIVE;
        player.tick();
        assertTrue(texts().contains("Paused for your call"), texts().toString());
        phase = Calls.Phase.IDLE;
        player.tick();
        assertFalse(texts().contains("Paused for your call"));
    }

    @Test
    void saysTheVolumeIsOffWhenNotAudible() {
        String line = "The game's Jukebox/Note Blocks volume is off";
        assertFalse(texts().contains(line));
        out.audible = false;
        assertTrue(texts().contains(line), texts().toString());
    }

    @Test
    void leavingTheAppOrLoweringThePhoneDoesNotStopTheMusic() {
        player.play("ward");
        app.onPause();
        app.onResume();
        app.onPause();
        app.onClose();
        assertEquals(List.of("start ward"), out.log);
        assertTrue(player.playing());
        assertTrue(out.active);
    }

    @Test
    void eachTrackHasItsOwnDiscColour() {
        Set<Integer> colours = new HashSet<>();
        for (String id : List.of("13", "cat", "blocks", "chirp", "far", "mall", "mellohi", "stal", "strad", "ward",
                "11", "wait", "pigstep", "otherside", "5", "relic", "precipice", "creator", "creator_music_box",
                "tears", "lava_chicken", "bounce")) {
            int colour = MusicApp.discColour(id);
            assertEquals(0xFF, colour >>> 24, "opaque");
            assertEquals(colour, MusicApp.discColour(id), "stable");
            colours.add(colour);
        }
        assertEquals(22, colours.size());
        String calls = draw().calls().toString();
        for (String id : List.of("cat", "far", "wait", "ward")) {
            assertTrue(calls.contains(", " + MusicApp.discColour(id) + ")"), "disc of " + id);
        }
    }

    @Test
    void aLongListScrollsAndTapsFollow() {
        String[] ids = new String[22];
        for (int i = 0; i < ids.length; i++) ids[i] = "t" + i;
        out = new FakeMusicOutput(ids);
        player = new MusicPlayer(out, () -> phase, 3L);
        ctx.music = player;
        app = new MusicApp();
        app.onOpen(ctx);
        assertFalse(texts().contains("t21"));
        assertTrue(app.onScroll(100, rowY(1), -10_000));
        assertTrue(texts().contains("t21"));
        float lastRowBottom = MusicApp.BAR_Y;
        assertTrue(app.onTap(120, lastRowBottom - MusicApp.ROW_H / 2));
        assertEquals("t21", current());
    }

    @Test
    void noTracksSaysSo() {
        out.tracks = List.of();
        assertTrue(texts().contains("No music discs found"), texts().toString());
        assertTrue(app.onTap(MusicApp.PLAY_X, MusicApp.CONTROL_Y));
        assertFalse(player.playing());
    }

    @Test
    void aTrackListThatChangesIsFollowed() {
        draw();
        out.tracks = List.of(new Track("tears", "Amos - Tears"));
        assertTrue(texts().contains("Tears"));
        assertFalse(texts().contains("cat"));
        assertTrue(app.onTap(120, rowY(0)));
        assertEquals("tears", current());
    }

    @Test
    void drawsAndTapsBeforeOpenOrAfterClose() {
        MusicApp closed = new MusicApp();
        closed.draw(new RecordingCanvas(), 0f);
        assertFalse(closed.onTap(120, rowY(0)));
        app.onClose();
        app.draw(new RecordingCanvas(), 0f);
        assertFalse(app.onTap(MusicApp.PLAY_X, MusicApp.CONTROL_Y));
    }

    @Test
    void everythingStaysOnTheScreen() {
        player.play("cat");
        for (String call : draw().calls()) {
            if (!call.startsWith("fillRoundRect(") && !call.startsWith("fillRect(")) continue;
            String[] a = call.substring(call.indexOf('(') + 1, call.length() - 1).split(", ");
            float x = Float.parseFloat(a[0]), y = Float.parseFloat(a[1]);
            float w = Float.parseFloat(a[2]), h = Float.parseFloat(a[3]);
            assertTrue(x >= 0 && y >= 0 && x + w <= Theme.SCREEN_W && y + h <= Theme.SCREEN_H, call);
        }
    }
}
