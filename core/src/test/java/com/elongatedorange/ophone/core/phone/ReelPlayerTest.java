package com.elongatedorange.ophone.core.phone;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.elongatedorange.ophone.core.online.OgMedia;
import com.elongatedorange.ophone.core.os.PhoneContext;
import com.elongatedorange.ophone.core.testing.FakePhoneContext;
import com.elongatedorange.ophone.core.ui.ImageRef;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class ReelPlayerTest {
    @TempDir Path dir;

    record Bare(FakePhoneContext inner) implements PhoneContext {
        @Override public com.elongatedorange.ophone.core.data.Settings settings() { return inner.settings(); }
        @Override public boolean updateSettings(
                java.util.function.UnaryOperator<com.elongatedorange.ophone.core.data.Settings> change) {
            return inner.updateSettings(change);
        }
        @Override public com.elongatedorange.ophone.core.os.NotificationCenter notifications() {
            return inner.notifications();
        }
        @Override public com.elongatedorange.ophone.core.data.PhotoIndex photos() { return inner.photos(); }
        @Override public com.elongatedorange.ophone.core.data.ScoreStore scores() { return inner.scores(); }
        @Override public void play(String soundId) { }
        @Override public long worldTime() { return 0; }
        @Override public boolean raining() { return false; }
        @Override public boolean thundering() { return false; }
        @Override public int moonPhase() { return 0; }
        @Override public void capture(ImageRef.Feed feed, java.util.function.Consumer<Optional<byte[]>> result) { }
        @Override public <T> void background(java.util.function.Supplier<T> work,
                                             java.util.function.Consumer<Optional<T>> then) { }
        @Override public void openApp(String appId) { }
        @Override public String playerName() { return ""; }
        @Override public Optional<com.elongatedorange.ophone.core.maps.WorldPos> position() {
            return Optional.empty();
        }
        @Override public com.elongatedorange.ophone.core.maps.MapsStore maps() { return inner.maps(); }
        @Override public com.elongatedorange.ophone.core.music.MusicPlayer music() { return inner.music(); }
        @Override public com.elongatedorange.ophone.core.online.Online online() { return inner.online(); }
    }

    @Test
    void aPhoneWithoutReelsHasASilentPlayerAndNoMedia() {
        PhoneContext bare = new Bare(new FakePhoneContext(dir));
        ReelPlayer none = bare.reelPlayer();
        assertSame(ReelPlayer.NONE, none);
        none.play(dir.resolve("a.avi"), 1f, "records/cat", 0, 1f);
        none.pause(true);
        none.mute(true);
        none.stop();
        assertEquals(0L, none.positionMillis());
        assertEquals(List.of(), none.musicTracks());
        assertTrue(bare.ogMedia().isEmpty());
    }

    @Test
    void theFakePlayerRecordsWhatScreensAskFor() {
        FakePhoneContext ctx = new FakePhoneContext(dir);
        FakePhoneContext.FakeReelPlayer fake = ctx.reelPlayer;
        assertSame(fake, ctx.reelPlayer());
        fake.tracks.add(new ReelPlayer.Track("records/cat", "C418 - cat", 185_000));
        fake.position = 1_234;
        Path reel = dir.resolve("r.avi");
        ctx.reelPlayer().play(reel, 0.5f, "records/cat", 5_000, 0.25f);
        ctx.reelPlayer().pause(true);
        ctx.reelPlayer().mute(true);
        ctx.reelPlayer().stop();
        assertEquals(reel, fake.playedPath);
        assertEquals(1, fake.plays);
        assertEquals(0.5f, fake.soundVolume);
        assertEquals("records/cat", fake.musicTrack);
        assertEquals(5_000, fake.musicStartMillis);
        assertEquals(0.25f, fake.musicVolume);
        assertTrue(fake.paused);
        assertTrue(fake.muted);
        assertEquals(1, fake.stopped);
        assertEquals(1_234L, ctx.reelPlayer().positionMillis());
        assertEquals(List.of(new ReelPlayer.Track("records/cat", "C418 - cat", 185_000)),
                ctx.reelPlayer().musicTracks());
    }

    @Test
    void theFakeContextHasMediaOverAFakeConnection() throws Exception {
        FakePhoneContext ctx = new FakePhoneContext(dir);
        OgMedia media = ctx.ogMedia().orElseThrow();
        assertSame(ctx.ogMedia, media);
        assertEquals(OgMedia.State.LOADING, media.thumb("p1"));
        assertEquals(List.of("/og/thumb/p1"), ctx.ogHttp.requested);
        assertEquals(OgMedia.State.LOADING, media.thumb("p1"));
        ctx.ogHttp.answer("/og/thumb/p1", null);
        assertEquals(OgMedia.State.FAILED, media.thumb("p1"));
        assertTrue(media.thumbFile("p1").isEmpty());
        ctx.ogHttp.put("/og/upload/u1/media", "token", new byte[] {1, 2}, status -> assertEquals(200, status));
        assertEquals(List.of("/og/upload/u1/media"), ctx.ogHttp.uploaded);
        assertTrue(Files.isDirectory(dir));
    }

    @Test
    void musicStartsFromTheBeginningWhenTheOffsetIsAtOrPastTheEndOfTheTrack() {
        ReelPlayer.Track cat = new ReelPlayer.Track("records/cat", "C418 - cat", 185_000);
        assertEquals(0, cat.startWithin(0));
        assertEquals(5_000, cat.startWithin(5_000));
        assertEquals(184_999, cat.startWithin(184_999));
        assertEquals(0, cat.startWithin(185_000));
        assertEquals(0, cat.startWithin(600_000));
        assertEquals(0, cat.startWithin(-1));
        ReelPlayer.Track unmeasured = new ReelPlayer.Track("records/far", "C418 - far", 0);
        assertEquals(5_000, unmeasured.startWithin(5_000));
    }

    @Test
    void orangeGramPicturesAreNamedByPost() {
        assertEquals(new ImageRef.OgThumb("p1"), new ImageRef.OgThumb("p1"));
        assertEquals("p1", new ImageRef.OgPhoto("p1").postId());
        ImageRef.OgReel reel = new ImageRef.OgReel("p1", 7);
        assertEquals("p1", reel.postId());
        assertEquals(7, reel.frame());
    }
}
