package com.elongatedorange.ophone.core.online;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.elongatedorange.ophone.core.data.ClipFile;
import com.elongatedorange.ophone.core.online.OgMedia.State;
import com.elongatedorange.ophone.core.ui.ImageSize;
import com.elongatedorange.ophone.protocol.Limits;
import com.elongatedorange.ophone.protocol.S2C;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.net.URI;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.FileTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Random;
import java.util.UUID;
import java.util.function.Consumer;
import java.util.stream.Stream;
import javax.imageio.ImageIO;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class OgMediaTest {
    static final class FakeHttp implements OgMedia.Http {
        record Get(String path, String token, Consumer<OgMedia.Answer> done) {}

        final List<Get> gets = new ArrayList<>();

        @Override
        public void get(String path, String token, Consumer<OgMedia.Answer> done) {
            gets.add(new Get(path, token, done));
        }

        @Override
        public void put(String path, String token, byte[] body, Consumer<Integer> status) {
            status.accept(0);
        }

        void answer(int index, byte[] bytes) {
            gets.get(index).done().accept(OgMedia.Answer.of(bytes));
        }

        void status(int index, int status) {
            gets.get(index).done().accept(new OgMedia.Answer(status, null));
        }
    }

    @TempDir Path dir;
    FakeHttp http;
    Optional<String> token = Optional.of("tok");
    long now = 5_000_000L;
    byte[] jpeg;
    OgMedia media;

    @BeforeEach
    void setUp() throws IOException {
        http = new FakeHttp();
        jpeg = PhotoPrepTest.baselineJpeg();
        media = fresh(OgMedia.CAP_BYTES);
    }

    static final UUID ACCOUNT = UUID.fromString("00000000-0000-0000-0000-00000000000a");
    static final UUID OTHER = UUID.fromString("00000000-0000-0000-0000-0000000000b0");

    private OgMedia fresh(long cap) {
        OgMedia made = new OgMedia(http, () -> token, dir, () -> now, cap);
        made.bind(ACCOUNT);
        return made;
    }

    private Path cache() {
        return dir.resolve(OgMedia.FOLDER).resolve(ACCOUNT.toString());
    }

    private List<String> cached() throws IOException {
        if (!Files.isDirectory(cache())) {
            return List.of();
        }
        try (Stream<Path> files = Files.list(cache())) {
            return files.map(p -> p.getFileName().toString()).sorted().toList();
        }
    }

    private void thumbReady(String id) {
        assertEquals(State.LOADING, media.thumb(id));
        http.answer(http.gets.size() - 1, jpeg);
        assertEquals(State.READY, media.thumb(id));
    }

    private static byte[] bigJpeg() throws IOException {
        BufferedImage img = new BufferedImage(640, 640, BufferedImage.TYPE_INT_RGB);
        Random r = new Random(7);
        for (int y = 0; y < 640; y++) {
            for (int x = 0; x < 640; x++) {
                img.setRGB(x, y, r.nextInt(0x1000000));
            }
        }
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        ImageIO.write(img, "jpg", out);
        return out.toByteArray();
    }

    private byte[] clipWithFrames(byte[]... frames) throws IOException {
        return clip(frames.length * 50L, frames);
    }

    private byte[] clip(long millis, byte[]... frames) throws IOException {
        Path file = dir.resolve("made.avi");
        Files.deleteIfExists(file);
        try (ClipFile.Writer writer = new ClipFile.Writer(file, 64, 48)) {
            for (byte[] frame : frames) {
                writer.add(frame);
            }
            writer.finish(millis, new short[0]);
        }
        byte[] bytes = Files.readAllBytes(file);
        Files.delete(file);
        return bytes;
    }

    @Test
    void aThumbnailIsDownloadedOnceAndThenServedFromDisk() throws IOException {
        assertTrue(media.thumbFile("p1").isEmpty());
        assertTrue(http.gets.isEmpty(), "asking for the file alone starts nothing");
        assertEquals(State.LOADING, media.thumb("p1"));
        assertEquals(1, http.gets.size());
        assertEquals("/og/thumb/p1", http.gets.getFirst().path());
        assertEquals("tok", http.gets.getFirst().token());
        assertTrue(media.thumbFile("p1").isEmpty());
        http.answer(0, jpeg);
        assertEquals(State.READY, media.thumb("p1"));
        Path file = media.thumbFile("p1").orElseThrow();
        assertEquals(cache().resolve("p1.t.jpg"), file);
        assertArrayEquals(jpeg, Files.readAllBytes(file));
        assertEquals(List.of("p1.t.jpg"), cached(), "no temporary file is left behind");
        assertEquals(1, http.gets.size());

        OgMedia later = fresh(OgMedia.CAP_BYTES);
        assertEquals(State.READY, later.thumb("p1"));
        assertEquals(file, later.thumbFile("p1").orElseThrow());
        assertEquals(1, http.gets.size());
    }

    @Test
    void photosAndReelsComeFromTheMediaRouteAndAreKeptApart() throws IOException {
        byte[] clip = MessengerGroupsTest.clipBytes(dir, 3);
        assertEquals(State.LOADING, media.photo("p1"));
        assertEquals(State.LOADING, media.reel("r1"));
        assertEquals("/og/media/p1", http.gets.get(0).path());
        assertEquals("/og/media/r1", http.gets.get(1).path());
        http.answer(0, jpeg);
        http.answer(1, clip);
        assertEquals(State.READY, media.photo("p1"));
        assertEquals(State.READY, media.reel("r1"));
        assertEquals(cache().resolve("p1.p.jpg"), media.photoFile("p1").orElseThrow());
        assertArrayEquals(clip, Files.readAllBytes(media.reelFile("r1").orElseThrow()));
        assertEquals(cache().resolve("r1.r.avi"), media.reelFile("r1").orElseThrow());
        assertTrue(media.thumbFile("p1").isEmpty());
        assertTrue(media.reelFile("p1").isEmpty());
    }

    @Test
    void askingAgainWhileADownloadRunsSharesIt() {
        assertEquals(State.LOADING, media.thumb("p1"));
        assertEquals(State.LOADING, media.thumb("p1"));
        assertEquals(State.LOADING, media.thumb("p1"));
        assertEquals(1, http.gets.size());
    }

    @Test
    void atMostTwoDownloadsRunAtOnceAndTheRestWaitTheirTurn() {
        for (int i = 0; i < 4; i++) {
            assertEquals(State.LOADING, media.thumb("p" + i));
        }
        assertEquals(2, http.gets.size());
        http.answer(1, jpeg);
        assertEquals(3, http.gets.size());
        assertEquals("/og/thumb/p2", http.gets.get(2).path());
        http.answer(0, null);
        assertEquals(4, http.gets.size());
        assertEquals(State.READY, media.thumb("p1"));
        assertEquals(State.LOADING, media.thumb("p3"));
    }

    @Test
    void aBusyServerKeepsTheDownloadWaitingAndItIsAskedAgainWithALongerPauseEachTime() {
        long[] pauses = {2_000, 4_000, 8_000, 10_000, 10_000};
        assertEquals(State.LOADING, media.thumb("p1"));
        for (int i = 0; i < pauses.length; i++) {
            http.status(i, i % 2 == 0 ? 429 : 503);
            assertEquals(State.LOADING, media.thumb("p1"), "attempt " + i);
            assertEquals(i + 1, http.gets.size(), "not asked again at once");
            now += pauses[i] - 1;
            assertEquals(State.LOADING, media.thumb("p1"));
            assertEquals(i + 1, http.gets.size(), "not asked again before " + pauses[i] + " ms");
            now += 1;
            assertEquals(State.LOADING, media.thumb("p1"));
            assertEquals(i + 2, http.gets.size(), "asked again after " + pauses[i] + " ms");
        }
        http.answer(pauses.length, jpeg);
        assertEquals(State.READY, media.thumb("p1"));
    }

    @Test
    void aWaitingDownloadDoesNotHoldUpTheOthers() {
        media.thumb("p1");
        media.thumb("p2");
        media.thumb("p3");
        http.status(0, 429);
        assertEquals(3, http.gets.size());
        assertEquals("/og/thumb/p3", http.gets.get(2).path());
        http.answer(1, jpeg);
        http.answer(2, jpeg);
        now += OgMedia.BUSY_MS;
        assertEquals(State.LOADING, media.thumb("p1"));
        assertEquals(4, http.gets.size());
        http.answer(3, jpeg);
        now += OgMedia.BUSY_MS;
        media.thumb("p4");
        http.status(4, 429);
        now += OgMedia.BUSY_MS;
        media.thumb("p4");
        assertEquals(6, http.gets.size(), "each download keeps its own pause");
    }

    @Test
    void aRefusedOrMissingFileIsNotAskedForAgainThisSession() {
        media.thumb("p1");
        media.photo("p2");
        http.status(0, 403);
        http.status(1, 404);
        assertEquals(State.FAILED, media.thumb("p1"));
        assertEquals(State.FAILED, media.photo("p2"));
        now += 10 * OgMedia.RETRY_MS;
        assertEquals(State.FAILED, media.thumb("p1"));
        assertEquals(State.FAILED, media.photo("p2"));
        assertEquals(2, http.gets.size());
    }

    @Test
    void aSlowOrBrokenAnswerIsTriedAgainAfterTheUsualPause() {
        media.thumb("p1");
        media.thumb("p2");
        http.status(0, 408);
        http.status(1, 500);
        assertEquals(State.FAILED, media.thumb("p1"));
        assertEquals(State.FAILED, media.thumb("p2"));
        now += OgMedia.RETRY_MS;
        assertEquals(State.LOADING, media.thumb("p1"));
        assertEquals(State.LOADING, media.thumb("p2"));
        assertEquals(4, http.gets.size());
    }

    @Test
    void eachAccountHasItsOwnFolderAndNothingCrossesOver() throws IOException {
        thumbReady("p1");
        assertEquals(dir.resolve(OgMedia.FOLDER).resolve(ACCOUNT.toString()).resolve("p1.t.jpg"),
                media.thumbFile("p1").orElseThrow());
        media.bind(OTHER);
        assertTrue(media.thumbFile("p1").isEmpty());
        assertEquals(State.LOADING, media.thumb("p1"));
        assertEquals(2, http.gets.size());
        http.answer(1, jpeg);
        assertEquals(dir.resolve(OgMedia.FOLDER).resolve(OTHER.toString()).resolve("p1.t.jpg"),
                media.thumbFile("p1").orElseThrow());
        media.bind(ACCOUNT);
        assertEquals(State.READY, media.thumb("p1"));
        assertEquals(cache().resolve("p1.t.jpg"), media.thumbFile("p1").orElseThrow());
        assertEquals(2, http.gets.size());
    }

    @Test
    void withNoAccountNothingIsFetchedOrShown() throws IOException {
        thumbReady("p1");
        media.bind(null);
        assertEquals(State.MISSING, media.thumb("p1"));
        assertTrue(media.thumbFile("p1").isEmpty());
        assertEquals(1, http.gets.size());
    }

    @Test
    void aDownloadThatLandsAfterTheAccountChangedIsThrownAway() throws IOException {
        media.thumb("p1");
        media.bind(OTHER);
        http.answer(0, jpeg);
        assertTrue(media.thumbFile("p1").isEmpty());
        assertTrue(cached().isEmpty());
        assertFalse(Files.exists(dir.resolve(OgMedia.FOLDER).resolve(OTHER.toString()).resolve("p1.t.jpg")));
    }

    @Test
    void wipingAnAccountRemovesItsFolderAndWipingEverythingRemovesTheRest() throws IOException {
        thumbReady("p1");
        media.bind(OTHER);
        media.thumb("p2");
        http.answer(1, jpeg);
        Path mine = dir.resolve(OgMedia.FOLDER).resolve(ACCOUNT.toString());
        Path theirs = dir.resolve(OgMedia.FOLDER).resolve(OTHER.toString());
        assertTrue(Files.exists(mine.resolve("p1.t.jpg")));
        media.wipe(ACCOUNT);
        assertFalse(Files.exists(mine));
        assertEquals(State.READY, media.thumb("p2"));
        media.wipe();
        assertFalse(Files.exists(theirs));
        assertTrue(media.thumbFile("p2").isEmpty());
        assertEquals(State.LOADING, media.thumb("p2"));
    }

    @Test
    void filesLeftInTheSharedFolderByAnOlderVersionAreRemoved() throws IOException {
        Path shared = dir.resolve(OgMedia.FOLDER);
        Files.createDirectories(shared);
        Files.write(shared.resolve("p9.t.jpg"), jpeg);
        Files.writeString(shared.resolve("notes.txt"), "mine");
        media = fresh(OgMedia.CAP_BYTES);
        assertFalse(Files.exists(shared.resolve("p9.t.jpg")));
        assertTrue(Files.exists(shared.resolve("notes.txt")));
        assertEquals(State.LOADING, media.thumb("p9"));
    }

    @Test
    void aReelThatDeclaresTooManyFramesOrTooLongARunIsRejectedBeforeItsFramesAreRead() throws IOException {
        byte[][] many = new byte[OgMedia.REEL_MAX_FRAMES + 1][];
        java.util.Arrays.fill(many, jpeg);
        media.reel("r1");
        http.answer(0, clip(OgMedia.REEL_MAX_FRAMES * 50L, many));
        assertEquals(State.FAILED, media.reel("r1"));

        media.reel("r2");
        http.answer(1, clip(OgMedia.REEL_MAX_MILLIS + 500, jpeg, jpeg));
        assertEquals(State.FAILED, media.reel("r2"));

        media.reel("r3");
        http.answer(2, clip(Limits.OG_REEL_MAX_MILLIS, jpeg, jpeg));
        assertEquals(State.READY, media.reel("r3"));
        assertTrue(ClipShrink.poster(clip(OgMedia.REEL_MAX_MILLIS + 500, jpeg, jpeg)).isPresent(),
                "a video sent in Messages keeps its own limits");
    }

    @Test
    void anImageThatIsNotASafeJpegIsRejectedAndNeverCached() throws IOException {
        media.thumb("p1");
        http.answer(0, new byte[] {1, 2, 3, 4, 5});
        assertEquals(State.FAILED, media.thumb("p1"));
        assertTrue(media.thumbFile("p1").isEmpty());
        assertTrue(cached().isEmpty());

        media.photo("p2");
        http.answer(1, PhotoPrepTest.progressiveJpeg(64, 48));
        assertEquals(State.FAILED, media.photo("p2"));

        byte[] truncated = java.util.Arrays.copyOf(jpeg, jpeg.length / 3);
        media.photo("p3");
        http.answer(2, truncated);
        assertEquals(ImageSize.acceptableReceivedPhoto(truncated) ? State.READY : State.FAILED, media.photo("p3"));

        now += 10 * OgMedia.RETRY_MS;
        assertEquals(State.FAILED, media.thumb("p1"));
        assertEquals(3, http.gets.size(), "a rejected file is not fetched again this session");
        assertTrue(cached().stream().noneMatch(n -> n.startsWith("p1") || n.startsWith("p2")));
    }

    @Test
    void anImageOverItsSizeLimitIsRejected() throws IOException {
        byte[] big = bigJpeg();
        assertTrue(big.length > Limits.OG_THUMB_MAX_BYTES && big.length <= Limits.OG_PHOTO_MAX_BYTES,
                "test image is " + big.length);
        media.thumb("p1");
        media.photo("p1");
        http.answer(0, big);
        http.answer(1, big);
        assertEquals(State.FAILED, media.thumb("p1"));
        assertEquals(State.READY, media.photo("p1"));
    }

    @Test
    void aReelWithABadFrameOrNoFramesIsRejectedAndNeverCached() throws IOException {
        media.reel("r1");
        http.answer(0, clipWithFrames(jpeg, PhotoPrepTest.progressiveJpeg(64, 48), jpeg));
        assertEquals(State.FAILED, media.reel("r1"));
        media.reel("r2");
        http.answer(1, new byte[] {'R', 'I', 'F', 'F', 0, 0, 0, 0});
        assertEquals(State.FAILED, media.reel("r2"));
        media.reel("r3");
        http.answer(2, jpeg);
        assertEquals(State.FAILED, media.reel("r3"));
        media.reel("r4");
        http.answer(3, clipWithFrames(new byte[] {9, 9, 9}, jpeg));
        assertEquals(State.FAILED, media.reel("r4"));
        assertTrue(cached().isEmpty());
        assertTrue(media.reelFile("r1").isEmpty());
    }

    @Test
    void aFailedDownloadIsTriedAgainAfterAPause() {
        media.thumb("p1");
        http.answer(0, null);
        assertEquals(State.FAILED, media.thumb("p1"));
        now += OgMedia.RETRY_MS - 1;
        assertEquals(State.FAILED, media.thumb("p1"));
        assertEquals(1, http.gets.size());
        now += 1;
        assertEquals(State.LOADING, media.thumb("p1"));
        assertEquals(2, http.gets.size());
        http.answer(1, jpeg);
        assertEquals(State.READY, media.thumb("p1"));
    }

    @Test
    void theLeastRecentlyUsedFilesAreEvictedAtTheCap() throws IOException {
        media = fresh(jpeg.length * 2L + jpeg.length / 2);
        thumbReady("a");
        thumbReady("b");
        assertEquals(State.READY, media.thumb("a"));
        thumbReady("c");
        assertEquals(List.of("a.t.jpg", "c.t.jpg"), cached());
        assertTrue(media.thumbFile("b").isEmpty());
        assertEquals(State.READY, media.thumb("c"));
        thumbReady("d");
        assertEquals(List.of("c.t.jpg", "d.t.jpg"), cached());
        assertEquals(State.LOADING, media.thumb("b"), "an evicted file is simply fetched again");
    }

    @Test
    void recencySurvivesARestartThroughTheFilesTimes() throws IOException {
        thumbReady("a");
        thumbReady("b");
        thumbReady("c");
        Files.setLastModifiedTime(cache().resolve("a.t.jpg"), FileTime.fromMillis(3_000_000L));
        Files.setLastModifiedTime(cache().resolve("b.t.jpg"), FileTime.fromMillis(1_000_000L));
        Files.setLastModifiedTime(cache().resolve("c.t.jpg"), FileTime.fromMillis(2_000_000L));
        media = fresh(jpeg.length * 3L + jpeg.length / 2);
        thumbReady("d");
        assertEquals(List.of("a.t.jpg", "c.t.jpg", "d.t.jpg"), cached());
        media = fresh(jpeg.length);
        assertEquals(1, cached().size(), "a smaller cap is enforced when the cache is opened");
    }

    @Test
    void aFileInUseHasItsTimeRefreshedNowAndThen() throws IOException {
        thumbReady("a");
        Path file = cache().resolve("a.t.jpg");
        FileTime old = FileTime.fromMillis(1_000_000L);
        Files.setLastModifiedTime(file, old);
        now += OgMedia.TOUCH_MS;
        assertEquals(State.READY, media.thumb("a"));
        assertTrue(Files.getLastModifiedTime(file).compareTo(old) > 0);
    }

    @Test
    void aFolderThatCannotBeWrittenStillServesTheMediaForThisSession() throws IOException {
        Files.writeString(dir.resolve(OgMedia.FOLDER), "in the way");
        media = fresh(OgMedia.CAP_BYTES);
        thumbReady("p1");
        Path file = media.thumbFile("p1").orElseThrow();
        assertArrayEquals(jpeg, Files.readAllBytes(file));
        assertEquals(1, http.gets.size());
        assertEquals(State.READY, media.thumb("p1"));
        assertEquals(1, http.gets.size());

        OgMedia later = fresh(OgMedia.CAP_BYTES);
        assertEquals(State.LOADING, later.thumb("p1"));
        media.forget("p1");
        assertFalse(Files.exists(file));
    }

    @Test
    void aCacheFileDeletedUnderneathIsFetchedAgain() throws IOException {
        thumbReady("p1");
        Files.delete(cache().resolve("p1.t.jpg"));
        Files.delete(cache());
        now += OgMedia.RECHECK_MS;
        assertEquals(State.LOADING, media.thumb("p1"));
        assertTrue(media.thumbFile("p1").isEmpty());
        http.answer(1, jpeg);
        assertEquals(State.READY, media.thumb("p1"));
        assertArrayEquals(jpeg, Files.readAllBytes(media.thumbFile("p1").orElseThrow()));
    }

    @Test
    void forgettingAPostRemovesItsFilesAndIgnoresADownloadStillOnItsWay() throws IOException {
        thumbReady("p1");
        media.photo("p1");
        media.forget("p1");
        assertTrue(cached().isEmpty());
        assertTrue(media.thumbFile("p1").isEmpty());
        http.answer(1, jpeg);
        assertTrue(media.photoFile("p1").isEmpty());
        assertTrue(cached().isEmpty());
        assertEquals(State.LOADING, media.photo("p1"));
        assertEquals(3, http.gets.size());
    }

    @Test
    void withoutASessionNothingIsFetchedButCachedFilesStillShow() {
        thumbReady("p1");
        token = Optional.empty();
        assertEquals(State.MISSING, media.thumb("p2"));
        assertEquals(State.READY, media.thumb("p1"));
        assertEquals(1, http.gets.size());
        token = Optional.of("tok2");
        assertEquals(State.LOADING, media.thumb("p2"));
        assertEquals("tok2", http.gets.getLast().token());
    }

    @Test
    void aPostIdThatIsNotAPlainIdNeverReachesTheNetworkOrTheDisk() {
        for (String id : new String[] {"../x", "a/b", "a\\b", "", "a.b", "x".repeat(Limits.OG_ID_MAX + 1), "a b"}) {
            assertEquals(State.FAILED, media.thumb(id), id);
            assertEquals(State.FAILED, media.reel(id), id);
            assertTrue(media.photoFile(id).isEmpty(), id);
            media.forget(id);
        }
        assertEquals(State.FAILED, media.photo(null));
        assertTrue(http.gets.isEmpty());
    }

    @Test
    void foreignFilesInTheFolderAreLeftAloneAndStaleTemporariesCleared() throws IOException {
        Files.createDirectories(cache());
        Files.writeString(cache().resolve("notes.txt"), "mine");
        Files.writeString(cache().resolve("p1.t.jpg.tmp"), "half");
        media = fresh(1);
        assertEquals(List.of("notes.txt"), cached());
    }

    @Test
    void theHttpAddressComesFromTheSocketAddress() {
        assertEquals(URI.create("http://localhost:8787/og/thumb/p1"),
                OgMedia.httpUri(URI.create("ws://localhost:8787/ws"), "/og/thumb/p1"));
        assertEquals(URI.create("https://phone.example.com/og/media/p1"),
                OgMedia.httpUri(URI.create("wss://phone.example.com/ws"), "/og/media/p1"));
        assertEquals(URI.create("https://phone.example.com:8443/og/upload/u1/thumb"),
                OgMedia.httpUri(URI.create("wss://phone.example.com:8443/some/ws?x=1"), "/og/upload/u1/thumb"));
    }

    @Test
    void theClientGivesItsSessionTokenOnlyWhileOnline() {
        OnlineHarness h = new OnlineHarness(dir.resolve("online"));
        assertEquals(URI.create("ws://localhost:8787/ws"), h.client.endpoint());
        assertTrue(h.client.sessionToken().isEmpty());
        h.login();
        assertEquals(Optional.of("tok"), h.client.sessionToken());
        h.receive(new S2C.OgState(true, 0));
        h.transport.drop();
        assertTrue(h.client.sessionToken().isEmpty());
        h.tick(2 * OnlineClient.TICKS_PER_SECOND);
        h.transport.open();
        h.receive(new S2C.Welcome(OnlineHarness.ME, h.username, "tok2"));
        assertEquals(Optional.of("tok2"), h.client.sessionToken());
        h.settings = h.settings.withOnlineConsent(false);
        assertTrue(h.client.sessionToken().isEmpty());
    }
}
