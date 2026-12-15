package com.elongatedorange.ophone.core.apps;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.elongatedorange.ophone.core.online.MessageStore;
import com.elongatedorange.ophone.core.online.OnlineHarness;
import com.elongatedorange.ophone.core.testing.FakePhoneContext;
import com.elongatedorange.ophone.core.testing.RecordingCanvas;
import com.elongatedorange.ophone.core.ui.Theme;
import com.elongatedorange.ophone.protocol.C2S;
import com.elongatedorange.ophone.protocol.ContactState;
import com.elongatedorange.ophone.protocol.S2C;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import java.util.UUID;
import javax.imageio.ImageIO;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class MessagesAppGroupsTest {
    static final UUID BOB = UUID.fromString("00000000-0000-0000-0000-0000000000b0");
    static final UUID CARA = UUID.fromString("00000000-0000-0000-0000-0000000000c0");
    static final UUID EVE = UUID.fromString("00000000-0000-0000-0000-0000000000e0");
    static final UUID CREW = UUID.fromString("00000000-0000-0000-0000-00000000c0c0");
    static final float HEADER_ROW_Y = 60;

    @TempDir Path dir;
    FakePhoneContext ctx;
    OnlineHarness h;
    MessagesApp app;
    final List<String> opened = new ArrayList<>();

    @BeforeEach
    void setUp() {
        ctx = new FakePhoneContext(dir);
        h = new OnlineHarness(dir.resolve("online"));
        ctx.online = h.online;
        app = new MessagesApp(Clock.fixed(Instant.ofEpochMilli(5_000L), ZoneOffset.UTC), opened::add,
                (dimension, x, z) -> { });
        h.login();
        h.receive(new S2C.Contacts(List.of(new S2C.Contact(BOB, "Bob", ContactState.FRIEND),
                new S2C.Contact(CARA, "Cara", ContactState.FRIEND))));
    }

    @AfterEach
    void tearDown() {
        app.onClose();
    }

    private void crewExists() {
        h.receive(new S2C.Groups(List.of(crew("Crew"))));
    }

    private static S2C.Group crew(String title) {
        return new S2C.Group(CREW, title, OnlineHarness.ME, List.of(new S2C.GroupMember(OnlineHarness.ME, "Me"),
                new S2C.GroupMember(BOB, "Bob"), new S2C.GroupMember(CARA, "Cara"),
                new S2C.GroupMember(EVE, "Eve")));
    }

    private MessageStore store() {
        return h.online.messages().orElseThrow();
    }

    private record Drawn(String text, float x, float y) {}

    private List<Drawn> drawn() {
        RecordingCanvas c = new RecordingCanvas();
        app.draw(c, 0f);
        List<Drawn> out = new ArrayList<>();
        for (String call : c.calls()) {
            if (!call.startsWith("text(")) continue;
            String inner = call.substring(5, call.length() - 1);
            String[] tail = new String[6];
            for (int i = 5; i >= 0; i--) {
                int cut = inner.lastIndexOf(", ");
                tail[i] = inner.substring(cut + 2);
                inner = inner.substring(0, cut);
            }
            out.add(new Drawn(inner, Float.parseFloat(tail[0]), Float.parseFloat(tail[1])));
        }
        return out;
    }

    private List<String> texts() {
        return drawn().stream().map(Drawn::text).toList();
    }

    private Drawn find(String text) {
        return drawn().stream().filter(d -> d.text().equals(text)).findFirst().orElseThrow(
                () -> new AssertionError(text + " not in " + texts()));
    }

    private boolean tapText(String text) {
        Drawn d = find(text);
        return app.onTap(d.x(), d.y() + 6);
    }

    private void type(String s) {
        for (char ch : s.toCharArray()) app.onChar(ch);
    }

    private static byte[] jpeg(int w, int h) throws IOException {
        BufferedImage img = new BufferedImage(w, h, BufferedImage.TYPE_INT_RGB);
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        ImageIO.write(img, "jpg", out);
        return out.toByteArray();
    }

    @Test
    void aGroupIsMadeFromANameAndAtLeastTwoContactsAndOpensOnceTheServerHasIt() {
        app.onOpen(ctx);
        assertTrue(tapText(MessagesApp.NEW_GROUP));
        assertEquals(MessagesApp.Screen.GROUP_FORM, app.screen());
        assertTrue(app.onTap(Theme.SCREEN_W / 2f, MessagesApp.GROUP_FIELD_Y + 10));
        type("Crew");
        tapText("Bob");
        assertTrue(texts().contains(MessagesApp.PICK_TWO));
        tapText(MessagesApp.CREATE);
        assertTrue(h.sent(C2S.GroupCreate.class).isEmpty(), "one person is not a group");

        tapText("Cara");
        tapText(MessagesApp.CREATE);
        C2S.GroupCreate create = h.sent(C2S.GroupCreate.class).getFirst();
        assertEquals("Crew", create.title());
        assertEquals(List.of(BOB, CARA), create.members());

        h.receive(new S2C.GroupMade(create.id(), CREW));
        crewExists();
        texts();
        assertEquals(MessagesApp.Screen.THREAD, app.screen());
        assertTrue(texts().contains("Crew"));
    }

    @Test
    void aGroupShowsInTheListAndItsThreadNamesWhoSaidWhat() {
        crewExists();
        app.onOpen(ctx);
        assertTrue(texts().contains("Crew"));
        assertTrue(texts().stream().anyMatch(line -> line.startsWith("This group has 4 members")),
                texts().toString());

        h.receive(new S2C.Message("s1", EVE, 100L, "hello crew", null, null, CREW, null));
        assertTrue(texts().contains("Eve: hello crew"), texts().toString());

        app.openThread(CREW);
        List<String> thread = texts();
        assertTrue(thread.contains("Eve"), thread.toString());
        assertTrue(thread.contains("hello crew"), thread.toString());
        assertTrue(thread.contains("Me, Bob, Cara, Eve"), thread.toString());
    }

    @Test
    void theGroupMenuRenamesAndLeavesOnlyAfterAskingTwice() {
        crewExists();
        app.onOpen(ctx);
        app.openThread(CREW);
        app.onTap(Theme.SCREEN_W - 30, HEADER_ROW_Y);
        tapText(MessagesApp.RENAME_GROUP);
        assertEquals(MessagesApp.Screen.GROUP_FORM, app.screen());
        app.onTap(Theme.SCREEN_W / 2f, MessagesApp.GROUP_FIELD_Y + 10);
        type("!");
        tapText(MessagesApp.SAVE);
        assertEquals("Crew!", h.sent(C2S.GroupRename.class).getFirst().title());
        assertEquals(MessagesApp.Screen.THREAD, app.screen());

        app.onTap(Theme.SCREEN_W - 30, HEADER_ROW_Y);
        tapText(MessagesApp.LEAVE_GROUP);
        assertTrue(h.sent(C2S.GroupLeave.class).isEmpty());
        tapText(MessagesApp.LEAVE_GROUP + "?");
        assertEquals(CREW, h.sent(C2S.GroupLeave.class).getFirst().group());
        assertEquals(MessagesApp.Screen.LIST, app.screen());
    }

    @Test
    void theThreadHeaderStartsAVoiceOrVideoCallWithThatContact() {
        List<String> started = new ArrayList<>();
        app.setCaller((who, video) -> started.add(who + " " + video));
        app.onOpen(ctx);
        app.openThread(BOB);
        assertTrue(tapText(MessagesApp.CALL));
        assertTrue(tapText(MessagesApp.VIDEO));
        assertEquals(List.of(List.of(BOB) + " false", List.of(BOB) + " true"), started);
    }

    @Test
    void callingFromAGroupRingsOnlyTheMembersWhoAreContacts() {
        crewExists();
        List<UUID> rung = new ArrayList<>();
        List<Boolean> withVideo = new ArrayList<>();
        app.setCaller((who, video) -> {
            rung.addAll(who);
            withVideo.add(video);
        });
        app.onOpen(ctx);
        app.openThread(CREW);
        assertTrue(tapText(MessagesApp.VIDEO));

        assertEquals(List.of(BOB, CARA), rung);
        assertEquals(List.of(true), withVideo);
    }

    @Test
    void rightClickingAReceivedPictureOffersToSaveItAndSavesItToPhotos() throws IOException {
        h.receive(new S2C.Message("s1", BOB, 100L, null, Base64.getEncoder().encodeToString(jpeg(64, 48)), null));
        app.onOpen(ctx);
        app.openThread(BOB);
        RecordingCanvas c = new RecordingCanvas();
        app.draw(c, 0f);
        String image = c.calls().stream().filter(call -> call.startsWith("image(") && call.contains("Received"))
                .findFirst().orElseThrow(() -> new AssertionError(c.calls().toString()));
        String[] parts = image.substring(0, image.length() - 1).split(", ");
        int n = parts.length;
        float x = Float.parseFloat(parts[n - 5]), y = Float.parseFloat(parts[n - 4]);
        float w = Float.parseFloat(parts[n - 3]), tall = Float.parseFloat(parts[n - 2]);

        assertFalse(app.onAltTap(x + w + 60, y + tall / 2), "nothing to save beside the picture");
        assertTrue(app.onAltTap(x + w / 2, y + tall / 2));
        assertTrue(ctx.photos().list().isEmpty());
        assertTrue(tapText(MessagesApp.SAVE_TO_PHOTOS));

        assertEquals(1, ctx.photos().list().size());
        assertTrue(texts().contains(MessagesApp.SAVED_TO_PHOTOS));
        app.onTap(20, 400);
        assertFalse(texts().contains(MessagesApp.SAVED_TO_PHOTOS));
        assertEquals(1, store().thread(BOB).size());
    }
}
