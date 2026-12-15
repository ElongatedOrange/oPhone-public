package com.elongatedorange.ophone.core.online;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.elongatedorange.ophone.core.online.OgMedia.State;
import com.elongatedorange.ophone.protocol.C2S;
import com.elongatedorange.ophone.protocol.ErrorCode;
import com.elongatedorange.ophone.protocol.OgKind;
import com.elongatedorange.ophone.protocol.OgScope;
import com.elongatedorange.ophone.protocol.S2C;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class OgCacheTest {
    static final UUID ME = OnlineHarness.ME;
    static final UUID BOB = UUID.fromString("00000000-0000-0000-0000-0000000000b0");
    static final UUID EVE = UUID.fromString("00000000-0000-0000-0000-0000000000e0");

    @TempDir Path dir;
    OnlineHarness h;
    Og og;
    OgMediaTest.FakeHttp http;
    OgMedia media;
    byte[] jpeg;

    @BeforeEach
    void setUp() throws IOException {
        h = new OnlineHarness(dir);
        og = h.online.og();
        http = new OgMediaTest.FakeHttp();
        jpeg = PhotoPrepTest.baselineJpeg();
        media = new OgMedia(http, h.client::sessionToken, dir, () -> h.nowMillis);
        h.online.setOgMedia(media);
        h.login();
        h.receive(new S2C.OgState(true, 0));
    }

    private Path folder(UUID account) {
        return dir.resolve(OgMedia.FOLDER).resolve(account.toString());
    }

    private void cache(String id) {
        assertEquals(State.LOADING, media.thumb(id));
        http.answer(http.gets.size() - 1, jpeg);
        assertEquals(State.LOADING, media.photo(id));
        http.answer(http.gets.size() - 1, jpeg);
        assertTrue(cached(id));
    }

    private boolean cached(String id) {
        return media.thumbFile(id).isPresent() || media.photoFile(id).isPresent()
                || Files.exists(folder(ME).resolve(id + ".t.jpg")) || Files.exists(folder(ME).resolve(id + ".p.jpg"));
    }

    private void feed(S2C.OgPost... posts) {
        og.refresh(OgKind.PHOTO, OgScope.EVERYONE);
        h.receive(new S2C.OgPosts(h.sent(C2S.OgFeed.class).getLast().id(), List.of(posts), null));
    }

    @Test
    void theCacheBelongsToTheSignedInAccount() {
        cache("p1");
        assertEquals(folder(ME).resolve("p1.t.jpg"), media.thumbFile("p1").orElseThrow());
    }

    @Test
    void anotherAccountOnTheSameComputerSeesNothingOfTheFirst() {
        cache("p1");
        h.transport.drop();
        h.username = "Other";
        h.tick(2 * OnlineClient.TICKS_PER_SECOND);
        h.transport.open();
        h.receive(new S2C.Welcome(BOB, "Other", "tok2"));
        h.receive(new S2C.OgState(true, 0));
        assertTrue(media.thumbFile("p1").isEmpty());
        assertEquals(State.LOADING, media.thumb("p1"));
        assertTrue(Files.exists(folder(ME).resolve("p1.t.jpg")));
    }

    @Test
    void aPostThatTurnsOutToBeGoneLosesItsFiles() {
        cache("p1");
        og.fetchPost("p1");
        h.receive(new S2C.Error(h.sent(C2S.OgPostGet.class).getLast().id(), ErrorCode.GONE));
        assertFalse(cached("p1"));
    }

    @Test
    void likingAPostThatIsGoneDropsItsFiles() {
        feed(OgTest.photo("p1"), OgTest.photo("p2"));
        cache("p1");
        cache("p2");
        og.like("p1", true);
        h.receive(new S2C.Error(h.sent(C2S.OgLike.class).getLast().id(), ErrorCode.GONE));
        assertFalse(cached("p1"));
        assertTrue(cached("p2"));
    }

    @Test
    void deletingYourPostDropsItsFiles() {
        feed(OgTest.post("p1", ME, OgKind.PHOTO));
        cache("p1");
        og.delete("p1", code -> { });
        assertTrue(cached("p1"));
        h.receive(new S2C.Ok(h.sent(C2S.OgDelete.class).getLast().id()));
        assertFalse(cached("p1"));
    }

    @Test
    void blockingAnAuthorDropsTheFilesOfTheirPosts() {
        feed(OgTest.photo("p1"), OgTest.post("p2", EVE, OgKind.PHOTO));
        cache("p1");
        cache("p2");
        og.hideAuthor(BOB);
        assertFalse(cached("p1"));
        assertTrue(cached("p2"));
    }

    @Test
    void deletingTheAccountWipesItsCache() {
        cache("p1");
        assertTrue(h.online.deleteAccount(done -> { }));
        h.receive(new S2C.Ok(h.sent(C2S.DeleteAccount.class).getFirst().id()));
        assertFalse(Files.exists(folder(ME)));
        assertTrue(media.thumbFile("p1").isEmpty());
    }

    @Test
    void turningOnlineFeaturesOffWipesTheWholeCache() throws IOException {
        cache("p1");
        Files.createDirectories(folder(BOB));
        Files.write(folder(BOB).resolve("p7.t.jpg"), jpeg);
        h.tick(1);
        assertTrue(Files.exists(folder(ME).resolve("p1.t.jpg")));
        h.settings = h.settings.withOnlineConsent(false);
        h.tick(1);
        assertFalse(Files.exists(folder(ME)));
        assertFalse(Files.exists(folder(BOB)));
        assertTrue(media.thumbFile("p1").isEmpty());
    }
}
