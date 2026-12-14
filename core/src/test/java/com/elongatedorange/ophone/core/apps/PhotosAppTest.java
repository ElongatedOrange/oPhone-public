package com.elongatedorange.ophone.core.apps;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.elongatedorange.ophone.core.data.Photo;
import com.elongatedorange.ophone.core.data.Settings;
import com.elongatedorange.ophone.core.online.ChatMessage;
import com.elongatedorange.ophone.core.online.OnlineHarness;
import com.elongatedorange.ophone.protocol.ContactState;
import com.elongatedorange.ophone.protocol.S2C;
import com.elongatedorange.ophone.core.testing.FakePhoneContext;
import com.elongatedorange.ophone.core.testing.RecordingCanvas;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.time.Clock;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class PhotosAppTest {
    private static final byte[] PNG = {(byte) 0x89, 'P', 'N', 'G'};
    private static final UUID BOB = UUID.fromString("00000000-0000-0000-0000-0000000000b0");
    private static final UUID CARA = UUID.fromString("00000000-0000-0000-0000-0000000000c0");

    final List<UUID> opened = new ArrayList<>();

    @TempDir Path dir;
    FakePhoneContext ctx;
    PhotosApp app;

    @BeforeEach
    void setUp() {
        ctx = new FakePhoneContext(dir);
        app = new PhotosApp();
    }

    private List<Photo> withPhotos(int n) throws IOException {
        List<Photo> added = new ArrayList<>();
        for (int i = 0; i < n; i++) {
            added.add(0, ctx.photos().add(PNG, i % 2 == 1));
        }
        app.onOpen(ctx);
        return added;
    }

    private List<String> draw() {
        RecordingCanvas c = new RecordingCanvas();
        app.draw(c, 0f);
        return c.calls();
    }

    private static String cell(Photo p, float x, float y) {
        return "image(Photo[id=" + p.id() + "], " + x + ", " + y + ", 112.0, 199.0, 6.0)";
    }

    private static String viewer(Photo p) {
        return "image(Photo[id=" + p.id() + "], 30.0, 56.0, 300.0, 533.0, 0.0)";
    }

    private void tapCell(int index) {
        float x = PhotosApp.GRID_X + (index % 3) * (PhotosApp.CELL_W + PhotosApp.GAP) + PhotosApp.CELL_W / 2;
        float y = PhotosApp.GRID_Y + (index / 3) * (PhotosApp.CELL_H + PhotosApp.GAP) + PhotosApp.CELL_H / 2;
        assertTrue(app.onTap(x, y));
    }

    @Test void idAndTitle() {
        assertEquals("photos", app.id());
        assertEquals("Photos", app.title());
    }

    @Test void galleryShowsThreeColumnGridNewestFirst() throws IOException {
        List<Photo> photos = withPhotos(4);

        List<String> images = draw().stream().filter(call -> call.startsWith("image(Photo")).toList();

        assertEquals(List.of(
                cell(photos.get(0), 8f, 100f),
                cell(photos.get(1), 124f, 100f),
                cell(photos.get(2), 240f, 100f),
                cell(photos.get(3), 8f, 303f)), images);
    }

    @Test void emptyGalleryShowsAHint() {
        app.onOpen(ctx);
        assertTrue(draw().stream().anyMatch(call -> call.startsWith("text(No photos yet,")));
    }

    @Test void gridScrollsAndStopsAtTheEnd() throws IOException {
        List<Photo> photos = withPhotos(12);

        assertTrue(app.onScroll(180, 400, -1000));

        List<String> calls = draw();
        float lastRowY = PhotosApp.GRID_BOTTOM - PhotosApp.CELL_H;
        assertTrue(calls.contains(cell(photos.get(9), 8f, lastRowY)), calls.toString());
    }

    @Test void tapOpensViewer() throws IOException {
        List<Photo> photos = withPhotos(2);

        tapCell(1);

        List<String> calls = draw();
        assertTrue(calls.contains(viewer(photos.get(1))), calls.toString());
        assertFalse(calls.contains(cell(photos.get(0), 8f, 100f)));
    }

    @Test void backFromViewerReturnsToGridThenLeaves() throws IOException {
        List<Photo> photos = withPhotos(1);
        tapCell(0);

        assertTrue(app.onBack());
        assertTrue(draw().contains(cell(photos.get(0), 8f, 100f)));
        assertFalse(app.onBack());
    }

    @Test void viewerDeleteRemovesPhoto() throws IOException {
        List<Photo> photos = withPhotos(2);
        tapCell(0);

        assertTrue(app.onTap(PhotosApp.DELETE_X, PhotosApp.DELETE_Y));

        assertEquals(List.of(photos.get(1)), ctx.photos().list());
        assertTrue(ctx.photos().path(photos.get(0).id()).isEmpty());
        assertEquals(List.of(cell(photos.get(1), 8f, 100f)),
                draw().stream().filter(call -> call.startsWith("image(Photo")).toList());
    }

    @Test void viewerSetAsWallpaperUpdatesSettings() throws IOException {
        List<Photo> photos = withPhotos(2);
        tapCell(1);

        assertTrue(app.onTap(PhotosApp.WALLPAPER_X, PhotosApp.WALLPAPER_Y));

        assertEquals("photo:" + photos.get(1).id(), ctx.settings.wallpaper());
        assertTrue(draw().stream().anyMatch(call -> call.startsWith("text(Current wallpaper,")));
    }

    @Test void failedSaveWhenSettingWallpaperPostsTheSettingsNotification() throws IOException {
        withPhotos(1);
        tapCell(0);
        ctx.saveSucceeds = false;

        assertTrue(app.onTap(PhotosApp.WALLPAPER_X, PhotosApp.WALLPAPER_Y));

        assertEquals(List.of(SettingsApp.SAVE_FAILED_TITLE),
                ctx.notifications().all().stream().map(n -> n.title()).toList());
    }

    @Test void failedSaveWhenDeletingTheWallpaperPhotoPostsTheSettingsNotification() throws IOException {
        withPhotos(1);
        tapCell(0);
        app.onTap(PhotosApp.WALLPAPER_X, PhotosApp.WALLPAPER_Y);
        assertTrue(ctx.notifications().all().isEmpty());
        ctx.saveSucceeds = false;

        app.onTap(PhotosApp.DELETE_X, PhotosApp.DELETE_Y);

        assertEquals(Settings.defaults().wallpaper(), ctx.settings.wallpaper());
        assertEquals(List.of(SettingsApp.SAVE_FAILED_TITLE),
                ctx.notifications().all().stream().map(n -> n.title()).toList());
    }

    @Test void deletingWallpaperPhotoResetsWallpaperToDefault() throws IOException {
        List<Photo> photos = withPhotos(2);
        tapCell(0);
        app.onTap(PhotosApp.WALLPAPER_X, PhotosApp.WALLPAPER_Y);

        app.onTap(PhotosApp.DELETE_X, PhotosApp.DELETE_Y);

        assertEquals(Settings.defaults().wallpaper(), ctx.settings.wallpaper());
    }

    @Test void deletingAnotherPhotoKeepsTheWallpaper() throws IOException {
        List<Photo> photos = withPhotos(2);
        ctx.settings = ctx.settings.withWallpaper("photo:" + photos.get(1).id());
        tapCell(0);

        app.onTap(PhotosApp.DELETE_X, PhotosApp.DELETE_Y);

        assertEquals("photo:" + photos.get(1).id(), ctx.settings.wallpaper());
    }

    private OnlineHarness online(S2C.Contact... friends) {
        OnlineHarness h = new OnlineHarness(dir.resolve("online"));
        ctx.online = h.online;
        h.login();
        h.receive(new S2C.Contacts(List.of(friends)));
        return h;
    }

    private boolean showsSend() {
        return draw().stream().anyMatch(call -> call.startsWith("text(Send,"));
    }

    @Test void sendOpensContactPickerAndCallsSendPhoto() throws IOException {
        OnlineHarness h = online(new S2C.Contact(BOB, "Bob", ContactState.FRIEND),
                new S2C.Contact(CARA, "", ContactState.FRIEND));
        app = new PhotosApp(Clock.systemUTC(), opened::add);
        Photo p = withPhotos(1).getFirst();
        tapCell(0);
        assertTrue(showsSend());

        assertTrue(app.onTap(PhotosApp.SEND_X, PhotosApp.SEND_Y));
        List<String> calls = draw();
        assertTrue(calls.stream().anyMatch(call -> call.startsWith("text(Send to,")), calls.toString());
        assertTrue(calls.stream().anyMatch(call -> call.startsWith("text(Bob,")));
        assertTrue(calls.stream().anyMatch(call -> call.startsWith("text(Unknown player,")));

        assertTrue(app.onTap(100, PhotosApp.PICKER_Y + PhotosApp.PICKER_ROW_H / 2));
        List<ChatMessage> thread = h.online.messages().orElseThrow().thread(BOB);
        assertEquals(1, thread.size());
        assertEquals(p.id(), thread.getFirst().photoId());
        assertEquals(List.of(BOB), opened, "Messages opens on that thread");
        assertTrue(h.online.messages().orElseThrow().thread(CARA).isEmpty());
    }

    @Test void pickerBackReturnsToTheViewer() throws IOException {
        online(new S2C.Contact(BOB, "Bob", ContactState.FRIEND));
        withPhotos(1);
        tapCell(0);
        app.onTap(PhotosApp.SEND_X, PhotosApp.SEND_Y);
        assertTrue(app.onBack());
        assertTrue(showsSend(), "back in the viewer");
    }

    @Test void pickerSendsToTheContactDrawnUnderTheTap() throws IOException {
        OnlineHarness h = online(new S2C.Contact(BOB, "Bob", ContactState.FRIEND),
                new S2C.Contact(CARA, "Cara", ContactState.FRIEND));
        app = new PhotosApp(Clock.systemUTC(), opened::add);
        withPhotos(1);
        tapCell(0);
        app.onTap(PhotosApp.SEND_X, PhotosApp.SEND_Y);
        draw();
        h.receive(new S2C.Contacts(List.of(new S2C.Contact(CARA, "Cara", ContactState.FRIEND),
                new S2C.Contact(BOB, "Bob", ContactState.FRIEND))));
        assertTrue(app.onTap(100, PhotosApp.PICKER_Y + PhotosApp.PICKER_ROW_H / 2));
        assertEquals(List.of(BOB), opened, "the row drawn first was Bob");
        assertEquals(1, h.online.messages().orElseThrow().thread(BOB).size());
    }

    @Test void sendIsHiddenWhenOfflineOrNoContacts() throws IOException {
        withPhotos(1);
        tapCell(0);
        assertFalse(showsSend(), "offline");
        app.onTap(PhotosApp.SEND_X, PhotosApp.SEND_Y);
        assertTrue(ctx.openedApps.isEmpty());
        assertTrue(draw().stream().anyMatch(call -> call.startsWith("text(Delete,")), "still the viewer");

        OnlineHarness h = online();
        assertFalse(showsSend(), "online without contacts");

        h.receive(new S2C.Contacts(List.of(new S2C.Contact(BOB, "Bob", ContactState.FRIEND))));
        assertTrue(showsSend());
        h.transport.drop();
        assertFalse(showsSend(), "offline again");
    }

    @Test void reopeningShowsPhotosTakenMeanwhile() throws IOException {
        app.onOpen(ctx);
        Photo p = ctx.photos().add(PNG, false);

        app.onClose();
        app.onOpen(ctx);

        assertTrue(draw().contains(cell(p, 8f, 100f)));
    }

    private com.elongatedorange.ophone.core.data.Clip withClip(long takenAt) throws IOException {
        com.elongatedorange.ophone.core.data.ClipIndex clips = ctx.clips();
        String id = clips.newId();
        Files.write(clips.fileFor(id), new byte[] {1});
        Files.write(clips.posterFor(id), PNG);
        com.elongatedorange.ophone.core.data.Clip clip = new com.elongatedorange.ophone.core.data.Clip(
                id, id + ".avi", takenAt, false, 2000, 40, 360, 640);
        clips.add(clip);
        return clip;
    }

    @Test void videosSitInTheGridWithTheirLengthAndPlayWhenOpened() throws IOException {
        com.elongatedorange.ophone.core.data.Clip clip = withClip(Long.MAX_VALUE);
        withPhotos(1);

        List<String> grid = draw();
        assertTrue(grid.contains("image(Photo[id=" + clip.id() + "], 8.0, 100.0, 112.0, 199.0, 6.0)"), grid.toString());
        assertTrue(grid.stream().anyMatch(s -> s.startsWith("text(0:02, ")));

        tapCell(0);
        assertEquals(1, app.screenDepth());
        assertTrue(draw().contains("image(Clip[id=" + clip.id() + ", frame=0], 30.0, 56.0, 300.0, 533.0, 0.0)"));
        for (int i = 0; i < 20; i++) app.tick();
        assertTrue(draw().contains("image(Clip[id=" + clip.id() + ", frame=20], 30.0, 56.0, 300.0, 533.0, 0.0)"));

        assertTrue(app.onTap(180, 300));
        for (int i = 0; i < 10; i++) app.tick();
        assertTrue(draw().contains("image(Clip[id=" + clip.id() + ", frame=20], 30.0, 56.0, 300.0, 533.0, 0.0)"),
                "a tap pauses it");
        assertTrue(app.onTap(180, 300));
        for (int i = 0; i < 20; i++) app.tick();
        assertTrue(draw().contains("image(Clip[id=" + clip.id() + ", frame=0], 30.0, 56.0, 300.0, 533.0, 0.0)"),
                "and it loops");

        assertTrue(app.onBack());
        assertEquals(0, app.screenDepth());
    }

    @Test void deletingAVideoRemovesItFromTheGrid() throws IOException {
        com.elongatedorange.ophone.core.data.Clip clip = withClip(Long.MAX_VALUE);
        withPhotos(1);
        tapCell(0);
        assertTrue(app.onTap(PhotosApp.DELETE_X, PhotosApp.DELETE_Y));
        assertTrue(ctx.clips().list().isEmpty());
        assertEquals(0, app.screenDepth());
        assertFalse(draw().stream().anyMatch(s -> s.contains(clip.id())));
        assertEquals(1, draw().stream().filter(s -> s.startsWith("image(Photo")).count());
    }
}
