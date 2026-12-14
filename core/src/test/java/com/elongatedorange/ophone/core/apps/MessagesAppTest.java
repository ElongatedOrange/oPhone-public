package com.elongatedorange.ophone.core.apps;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.elongatedorange.ophone.core.apps.messages.AttachMenu;
import com.elongatedorange.ophone.core.apps.messages.LocationBubble;
import com.elongatedorange.ophone.core.data.Photo;
import com.elongatedorange.ophone.core.input.KeyCapture;
import com.elongatedorange.ophone.core.input.PhoneKey;
import com.elongatedorange.ophone.core.maps.MapsStore;
import com.elongatedorange.ophone.core.maps.Waypoint;
import com.elongatedorange.ophone.core.maps.WorldPos;
import com.elongatedorange.ophone.core.online.ChatMessage;
import com.elongatedorange.ophone.core.online.MessageStore;
import com.elongatedorange.ophone.core.online.OnlineHarness;
import com.elongatedorange.ophone.core.testing.FakePhoneContext;
import com.elongatedorange.ophone.core.testing.RecordingCanvas;
import com.elongatedorange.ophone.core.ui.ImageRef;
import com.elongatedorange.ophone.core.ui.Theme;
import com.elongatedorange.ophone.core.ui.Widget;
import com.elongatedorange.ophone.protocol.C2S;
import com.elongatedorange.ophone.protocol.Card;
import com.elongatedorange.ophone.protocol.Cards;
import com.elongatedorange.ophone.protocol.ContactState;
import com.elongatedorange.ophone.protocol.ErrorCode;
import com.elongatedorange.ophone.protocol.S2C;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import javax.imageio.ImageIO;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class MessagesAppTest {
    static final UUID BOB = UUID.fromString("00000000-0000-0000-0000-0000000000b0");
    static final UUID CARA = UUID.fromString("00000000-0000-0000-0000-0000000000c0");
    static final UUID DAN = UUID.fromString("00000000-0000-0000-0000-0000000000d0");

    @TempDir Path dir;
    FakePhoneContext ctx;
    OnlineHarness h;
    final List<String> opened = new ArrayList<>();
    MessagesApp app;
    int serverIds;
    final List<String> shownOnMap = new ArrayList<>();
    Long fixedNow = 5_000L;

    @BeforeEach
    void setUp() {
        ctx = new FakePhoneContext(dir);
        h = new OnlineHarness(dir.resolve("online"));
        ctx.online = h.online;
        Clock clock = new Clock() {
            @Override public java.time.ZoneId getZone() { return ZoneOffset.UTC; }
            @Override public Clock withZone(java.time.ZoneId zone) { return this; }
            @Override public long millis() { return fixedNow != null ? fixedNow : h.nowMillis; }
            @Override public Instant instant() { return Instant.ofEpochMilli(millis()); }
        };
        app = new MessagesApp(clock, opened::add, (dimension, x, z) -> shownOnMap.add(dimension + " " + x + " " + z));
    }

    @AfterEach
    void tearDown() {
        app.onClose();
    }

    private void loginWithFriends() {
        h.login();
        h.receive(new S2C.Contacts(List.of(
                new S2C.Contact(BOB, "Bob", ContactState.FRIEND),
                new S2C.Contact(CARA, "Cara", ContactState.FRIEND),
                new S2C.Contact(DAN, "", ContactState.FRIEND))));
    }

    private void receive(UUID from, long at, String text) {
        h.receive(new S2C.Message("s" + (++serverIds), from, at, text, null, null));
    }

    private void receivePhoto(UUID from, long at, byte[] jpeg) {
        h.receive(new S2C.Message("s" + (++serverIds), from, at, null, Base64.getEncoder().encodeToString(jpeg), null));
    }

    private MessageStore store() {
        return h.online.messages().orElseThrow();
    }

    private RecordingCanvas canvas() {
        RecordingCanvas c = new RecordingCanvas();
        app.draw(c, 0f);
        return c;
    }

    private List<String> drawnTexts() {
        List<String> texts = new ArrayList<>();
        for (String call : canvas().calls()) {
            if (!call.startsWith("text(")) continue;
            String inner = call.substring(5, call.length() - 1);
            for (int i = 0; i < 6; i++) inner = inner.substring(0, inner.lastIndexOf(", "));
            texts.add(inner);
        }
        return texts;
    }

    private boolean shows(String line) {
        return String.join(" ", drawnTexts()).contains(line);
    }

    private boolean tap(Widget w) {
        canvas();
        return app.onTap(w.x + w.w / 2, w.y + w.h / 2);
    }

    private void typeText(String s) {
        for (char ch : s.toCharArray()) app.onChar(ch);
    }

    private void openThread(UUID peer) {
        app.onOpen(ctx);
        app.openThread(peer);
        assertEquals(MessagesApp.Screen.THREAD, app.screen());
    }

    private static byte[] jpeg(int w, int h) throws IOException {
        BufferedImage img = new BufferedImage(w, h, BufferedImage.TYPE_INT_RGB);
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        ImageIO.write(img, "jpg", out);
        return out.toByteArray();
    }

    private static byte[] png(int w, int h) throws IOException {
        BufferedImage img = new BufferedImage(w, h, BufferedImage.TYPE_INT_RGB);
        for (int y = 0; y < h; y++) for (int x = 0; x < w; x++) img.setRGB(x, y, (x * 31 + y * 17) * 0x010203);
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        ImageIO.write(img, "png", out);
        return out.toByteArray();
    }

    @Test void idTitleAndIcon() {
        assertEquals("messages", app.id());
        assertEquals("Messages", app.title());
        assertEquals(new ImageRef.Builtin("app/messages"), app.icon());
    }

    @Test void showsOnboardingUntilAccepted() {
        h.settings = h.settings.withOnlineConsent(false);
        app.onOpen(ctx);
        List<String> texts = drawnTexts();
        assertTrue(texts.contains("Online features"), texts.toString());
        assertTrue(texts.contains("Turn on"), texts.toString());

        assertTrue(app.onTap(OnboardingPanel.BUTTON_X + 10, OnboardingPanel.BUTTON_Y + 10));
        assertTrue(h.settings.onlineConsent(), "Turn on accepts the terms");
        texts = drawnTexts();
        assertFalse(texts.contains("Online features"), texts.toString());
        assertTrue(texts.contains("Messages"), texts.toString());
    }

    @Test void threadListNewestFirstWithUnreadDot() {
        loginWithFriends();
        receive(BOB, 100, "hi from bob");
        receive(CARA, 300, "cara here");
        receive(DAN, 200, "x".repeat(3));
        store().markRead(CARA);
        app.onOpen(ctx);

        List<String> texts = drawnTexts();
        int cara = texts.indexOf("Cara"), dan = texts.indexOf("Unknown player"), bob = texts.indexOf("Bob");
        assertTrue(cara >= 0 && dan > cara && bob > dan, texts.toString());
        assertTrue(texts.contains("hi from bob"), texts.toString());
        assertEquals(List.of(DAN, BOB), app.unreadDots(), "read threads have no dot");
    }

    @Test void photoPreviewSaysPhoto() throws IOException {
        loginWithFriends();
        receivePhoto(BOB, 100, jpeg(40, 30));
        app.onOpen(ctx);
        assertTrue(drawnTexts().contains("Photo"));
    }

    @Test void tappingAThreadOpensItAndBackReturns() {
        loginWithFriends();
        receive(BOB, 100, "hello");
        app.onOpen(ctx);
        canvas();
        Widget row = app.row(BOB);
        assertNotNull(row);
        assertTrue(tap(row));
        assertEquals(MessagesApp.Screen.THREAD, app.screen());
        assertTrue(app.onBack());
        assertEquals(MessagesApp.Screen.LIST, app.screen());
        assertFalse(app.onBack(), "back on the list leaves the app");
    }

    @Test void sendingAppendsBubbleAndClearsField() {
        loginWithFriends();
        openThread(BOB);
        assertTrue(tap(app.composeField()));
        typeText("hello bob");
        assertTrue(tap(app.sendButton()));

        List<C2S.Send> sends = h.sent(C2S.Send.class);
        assertEquals(1, sends.size());
        assertEquals("hello bob", sends.getFirst().text());
        assertEquals(BOB, sends.getFirst().to());
        assertEquals("", app.composeField().value());
        assertTrue(drawnTexts().contains("hello bob"), "the bubble is shown");
    }

    @Test void enterSends() {
        loginWithFriends();
        openThread(BOB);
        tap(app.composeField());
        assertEquals(KeyCapture.TEXT, app.keyCapture());
        typeText("via enter");
        assertTrue(app.onKey(PhoneKey.ENTER, true));
        assertEquals(1, h.sent(C2S.Send.class).size());
        assertEquals("", app.composeField().value());
    }

    @Test void emptyOrSpacesOnlyDoesNotSend() {
        loginWithFriends();
        openThread(BOB);
        tap(app.composeField());
        app.onKey(PhoneKey.ENTER, true);
        tap(app.sendButton());
        typeText("   ");
        app.onKey(PhoneKey.ENTER, true);
        tap(app.sendButton());
        assertTrue(h.sent(C2S.Send.class).isEmpty());
        assertTrue(store().thread(BOB).isEmpty());
    }

    @Test void composeStopsAt1000() {
        loginWithFriends();
        openThread(BOB);
        tap(app.composeField());
        typeText("a".repeat(1005));
        assertEquals(1000, app.composeField().value().length());
    }

    @Test void failedBubbleRetriesOnTap() {
        loginWithFriends();
        openThread(BOB);
        tap(app.composeField());
        typeText("try me");
        app.onKey(PhoneKey.ENTER, true);
        String id = h.sent(C2S.Send.class).getFirst().clientMsgId();
        h.receive(new S2C.SendFailed(id, ErrorCode.RATE_LIMITED));
        assertTrue(drawnTexts().contains(MessagesApp.NOT_SENT), drawnTexts().toString());

        Widget bubble = app.bubble(id);
        assertNotNull(bubble);
        assertTrue(tap(bubble));
        List<C2S.Send> sends = h.sent(C2S.Send.class);
        assertEquals(2, sends.size());
        assertEquals(id, sends.getLast().clientMsgId(), "retried under the same id");
        assertFalse(drawnTexts().contains(MessagesApp.NOT_SENT));
    }

    @Test void failedPhotoWhoseCaptureIsGoneShowsPhotoUnavailableAfterRetry() throws IOException {
        loginWithFriends();
        Photo p = h.photos.add(png(64, 48), false);
        openThread(BOB);
        h.online.messenger().sendPhoto(BOB, p.id());
        String id = h.sent(C2S.Send.class).getFirst().clientMsgId();
        h.receive(new S2C.SendFailed(id, ErrorCode.RATE_LIMITED));
        h.photos.delete(p.id());
        assertTrue(drawnTexts().contains(MessagesApp.NOT_SENT));

        assertTrue(tap(app.bubble(id)));
        assertEquals(1, h.sent(C2S.Send.class).size(), "nothing is sent without the genuine capture");
        List<String> texts = drawnTexts();
        assertTrue(texts.contains(MessagesApp.PHOTO_UNAVAILABLE), texts.toString());
        assertFalse(texts.contains(MessagesApp.NOT_SENT), "no endless retry invitation: " + texts);
    }

    @Test void openingThreadMarksRead() {
        loginWithFriends();
        receive(BOB, 100, "one");
        receive(BOB, 200, "two");
        assertEquals(2, store().unread(BOB));
        openThread(BOB);
        assertEquals(0, store().unread(BOB));

        receive(BOB, 300, "three while open");
        canvas();
        assertEquals(0, store().unread(BOB), "messages arriving on the open thread are read");
        assertTrue(h.notifications.all().stream().noneMatch(n -> n.body().equals("three while open")),
                "no notification for the thread on screen");
    }

    @Test void leavingTheThreadClearsTheOpenThread() {
        loginWithFriends();
        openThread(BOB);
        canvas();
        app.onBack();
        receive(BOB, 100, "after leaving");
        assertTrue(h.notifications.all().stream().anyMatch(n -> n.body().equals("after leaving")));

        openThread(BOB);
        canvas();
        app.onPause();
        receive(BOB, 200, "while lowered");
        assertTrue(h.notifications.all().stream().anyMatch(n -> n.body().equals("while lowered")));
        app.onResume();
        canvas();
        receive(BOB, 300, "back again");
        assertTrue(h.notifications.all().stream().noneMatch(n -> n.body().equals("back again")));

        app.onClose();
        receive(BOB, 400, "after close");
        assertTrue(h.notifications.all().stream().anyMatch(n -> n.body().equals("after close")));
    }

    @Test void missingPhotoShowsPlaceholderAndDoesNotThrow() throws IOException {
        loginWithFriends();
        receivePhoto(BOB, 100, jpeg(40, 30));
        ChatMessage m = store().thread(BOB).getFirst();
        Path file = store().photoPath(BOB, m.photoFile()).orElseThrow();
        Files.delete(file);
        openThread(BOB);
        List<String> texts = drawnTexts();
        assertTrue(texts.contains(MessagesApp.PHOTO_UNAVAILABLE), texts.toString());
        assertTrue(canvas().calls().stream().noneMatch(c -> c.startsWith("image(Received")));
    }

    @Test void undecodablePhotoShowsPlaceholder() throws IOException {
        loginWithFriends();
        receivePhoto(BOB, 100, new byte[] {(byte) 0xFF, (byte) 0xD8, (byte) 0xFF, 1, 2, 3});
        openThread(BOB);
        assertTrue(drawnTexts().contains(MessagesApp.PHOTO_UNAVAILABLE));
    }

    @Test void rejectedPhotoShowsPlaceholder() {
        loginWithFriends();
        h.receive(new S2C.Message("s1", BOB, 100, null, Base64.getEncoder().encodeToString(new byte[] {1, 2, 3}), null));
        openThread(BOB);
        assertTrue(drawnTexts().contains(MessagesApp.PHOTO_UNAVAILABLE));
    }

    @Test void photoBubbleKeepsTheImageAspectRatioUpTo200Wide() throws IOException {
        loginWithFriends();
        receivePhoto(BOB, 100, jpeg(400, 300));
        ChatMessage m = store().thread(BOB).getFirst();
        openThread(BOB);
        String call = canvas().calls().stream().filter(c -> c.startsWith("image(Received")).findFirst().orElseThrow();
        String ref = new ImageRef.Received(BOB, m.photoFile()).toString();
        assertTrue(call.startsWith("image(" + ref + ", "), call);
        String[] args = call.substring(("image(" + ref + ", ").length(), call.length() - 1).split(", ");
        assertEquals(200f, Float.parseFloat(args[2]));
        assertEquals(150f, Float.parseFloat(args[3]));
    }

    @Test void corruptThreadNotifiesOnce() throws IOException {
        Path threads = h.accountsRoot.resolve(OnlineHarness.ME.toString()).resolve("threads");
        Files.createDirectories(threads);
        Files.writeString(threads.resolve(BOB + ".json"), "not json at all {");
        loginWithFriends();
        app.onOpen(ctx);
        canvas();
        canvas();
        app.openThread(BOB);
        canvas();
        app.onClose();
        app.onOpen(ctx);
        canvas();
        assertEquals(1, loadProblems(), ctx.notifications().all().toString());
    }

    @Test void partlyRecoveredThreadNotifiesOnce() throws IOException {
        Path threads = h.accountsRoot.resolve(OnlineHarness.ME.toString()).resolve("threads");
        Files.createDirectories(threads);
        Files.writeString(threads.resolve(CARA + ".json"), "{\"unread\":0,\"messages\":["
                + "{\"id\":\"a\",\"mine\":false,\"at\":1,\"text\":\"kept\",\"status\":\"RECEIVED\"},"
                + "{\"id\":\"b\",\"mine\":\"nope\"}]}");
        loginWithFriends();
        app.onOpen(ctx);
        assertTrue(drawnTexts().contains("kept"));
        openThread(CARA);
        canvas();
        assertEquals(1, loadProblems());
    }

    private long loadProblems() {
        return ctx.notifications().all().stream()
                .filter(n -> n.body().equals(MessagesApp.LOAD_PROBLEM) && n.appId().equals(MessagesApp.ID))
                .count();
    }

    @Test void staysAtBottomOnNewMessageUnlessScrolledUp() {
        loginWithFriends();
        for (int i = 0; i < 30; i++) receive(BOB, 100 + i, "message " + i);
        openThread(BOB);
        assertTrue(drawnTexts().contains("message 29"), "opens at the newest message");
        assertFalse(drawnTexts().contains("message 0"));

        receive(BOB, 500, "newest one");
        assertTrue(drawnTexts().contains("newest one"), "follows new messages while at the bottom");

        assertTrue(app.onScroll(180, 400, 200));
        float scrolled = app.threadScroll();
        receive(BOB, 600, "while reading");
        List<String> texts = drawnTexts();
        assertFalse(texts.contains("while reading"), "scrolled up: the view does not jump");
        assertEquals(scrolled, app.threadScroll());

        app.onScroll(180, 400, -100_000);
        assertTrue(drawnTexts().contains("while reading"), "back at the bottom");
        receive(BOB, 700, "and again");
        assertTrue(drawnTexts().contains("and again"));
    }

    @Test void messageFromRemovedContactThreadIsReadOnly() {
        loginWithFriends();
        receive(BOB, 100, "before removal");
        h.receive(new S2C.Contacts(List.of(new S2C.Contact(CARA, "Cara", ContactState.FRIEND))));
        app.onOpen(ctx);
        List<String> list = drawnTexts();
        assertTrue(list.contains("Unknown player"), "the name is gone with the contact: " + list);

        app.openThread(BOB);
        List<String> texts = drawnTexts();
        assertTrue(texts.contains(MessagesApp.NO_LONGER_CONTACTS), texts.toString());
        assertTrue(texts.contains("before removal"));
        assertFalse(texts.contains("Send"), "compose is hidden");
        assertFalse(app.onTap(app.composeField().x + 5, app.composeField().y + 5));
        assertFalse(app.composeField().focused());
        assertEquals(KeyCapture.NONE, app.keyCapture());
    }

    @Test void photoButtonOpensThePickerAndSendsTheChosenPhoto() throws IOException {
        loginWithFriends();
        Photo p = ctx.photos().add(png(32, 32), false);
        openThread(BOB);
        canvas();
        assertTrue(app.onTap(MessagesApp.PHOTO_BUTTON_X + 5, MessagesApp.PHOTO_BUTTON_Y + 5));
        assertEquals(AttachMenu.Step.MENU, app.attach().step());
        assertEquals(List.of("Photo or video", "Location", "Game"), app.attach().options());
        tapOption("Photo or video");
        assertEquals(AttachMenu.Step.CLOSED, app.attach().step());
        assertEquals(MessagesApp.Screen.PICK_PHOTO, app.screen());
        assertTrue(canvas().calls().stream().anyMatch(c -> c.startsWith("image(Photo[id=" + p.id() + "]")));

        assertTrue(app.onTap(PhotosApp.GRID_X + 10, MessagesApp.PICK_GRID_Y + 10));
        assertEquals(MessagesApp.Screen.THREAD, app.screen());
        List<ChatMessage> thread = store().thread(BOB);
        assertEquals(1, thread.size());
        assertEquals(p.id(), thread.getFirst().photoId());
    }

    @Test void openThreadBringsMessagesToTheFrontEvenOffline() {
        app.openThread(BOB);
        assertEquals(List.of(MessagesApp.ID), opened);
        app.onOpen(ctx);
        assertEquals(MessagesApp.Screen.THREAD, app.screen());
        List<String> texts = drawnTexts();
        assertTrue(texts.contains(ContactsApp.OFFLINE), texts.toString());
        assertNull(app.bubble("none"));
    }

    @Test void leavingTheThreadBlursTheComposeField() {
        loginWithFriends();
        openThread(BOB);
        tap(app.composeField());
        assertTrue(app.composeField().focused());
        assertTrue(app.onBack(), "back first blurs");
        assertFalse(app.composeField().focused());
        assertEquals(MessagesApp.Screen.THREAD, app.screen());
        tap(app.composeField());
        app.onTap(MessagesApp.BACK_X, MessagesApp.BACK_Y);
        assertEquals(MessagesApp.Screen.LIST, app.screen());
        assertFalse(app.composeField().focused());
    }

    @Test void sendIsRefusedWhenTheThreadTurnsReadOnlyOrTheGateCloses() {
        loginWithFriends();
        openThread(BOB);
        tap(app.composeField());
        typeText("too late");
        h.receive(new S2C.Contacts(List.of(new S2C.Contact(CARA, "Cara", ContactState.FRIEND))));
        app.onKey(PhoneKey.ENTER, true);
        assertTrue(h.sent(C2S.Send.class).isEmpty(), "no longer contacts");

        openThread(CARA);
        tap(app.composeField());
        typeText("gate");
        h.settings = h.settings.withOnlineConsent(false);
        app.onKey(PhoneKey.ENTER, true);
        h.settings = h.settings.withOnlineConsent(true);
        assertTrue(h.sent(C2S.Send.class).isEmpty(), "gate closed");
    }

    @Test void textAndNamesFromOthersAreCleaned() {
        h.login();
        h.receive(new S2C.Contacts(List.of(new S2C.Contact(BOB, "B​o‮b", ContactState.FRIEND))));
        receive(BOB, 100, "a\u0085b c‍d\u0007e");
        app.onOpen(ctx);
        List<String> list = drawnTexts();
        assertTrue(list.contains("Bob"), list.toString());
        assertTrue(list.contains("a b cd e"), list.toString());
        app.openThread(BOB);
        List<String> thread = drawnTexts();
        assertTrue(thread.contains("Bob"), thread.toString());
        assertTrue(thread.contains("a b cd e"), thread.toString());
    }

    @Test void hardBreaksNeverSplitASurrogatePair() {
        RecordingCanvas c = new RecordingCanvas();
        String emoji = new String(Character.toChars(0x1F600));
        String text = "x" + emoji.repeat(40);
        for (int width = 8; width < 120; width += 8) {
            List<String> lines = MessagesApp.wrap(c, text, width);
            for (String line : lines) {
                assertFalse(!line.isEmpty() && Character.isHighSurrogate(line.charAt(line.length() - 1)), line);
                assertFalse(!line.isEmpty() && Character.isLowSurrogate(line.charAt(0)), line);
            }
            assertEquals(text, String.join("", lines));
        }
    }

    @Test void listRowsAreRebuiltOnlyWhenSomethingChanged() {
        loginWithFriends();
        receive(BOB, 100, "first");
        app.onOpen(ctx);
        canvas();
        Widget before = app.row(BOB);
        canvas();
        canvas();
        assertTrue(before == app.row(BOB), "same rows while nothing changes");
        receive(BOB, 200, "second");
        canvas();
        assertFalse(before == app.row(BOB), "a new message rebuilds the rows");
        assertTrue(drawnTexts().contains("second"));
        Widget after = app.row(BOB);
        h.receive(new S2C.Contacts(List.of(new S2C.Contact(BOB, "Robert", ContactState.FRIEND))));
        assertTrue(drawnTexts().contains("Robert"), "a renamed contact rebuilds the rows");
        assertFalse(after == app.row(BOB));
    }

    private static final class TestClock extends Clock {
        long millis = 5_000;

        @Override public java.time.ZoneId getZone() { return ZoneOffset.UTC; }

        @Override public Clock withZone(java.time.ZoneId zone) { return this; }

        @Override public Instant instant() { return Instant.ofEpochMilli(millis); }
    }

    private boolean tapItem(String item) {
        canvas();
        Widget w = app.menuItem(item);
        assertNotNull(w, item + " is not on the menu: " + drawnTexts());
        return app.onTap(w.x + w.w / 2, w.y + w.h / 2);
    }

    private void openMenu() {
        assertTrue(tap(app.menuButton()));
        assertTrue(shows("Delete conversation"), drawnTexts().toString());
    }

    private void readOnlyThreadWithBob() {
        loginWithFriends();
        receive(BOB, 100, "hello");
        h.receive(new S2C.Contacts(List.of(new S2C.Contact(CARA, "Cara", ContactState.FRIEND))));
        openThread(BOB);
    }

    @Test void menuOfAContactsThreadOnlyDeletes() {
        loginWithFriends();
        receive(BOB, 100, "hello");
        openThread(BOB);
        assertFalse(shows("⋯"), "the UI font has no such glyph: " + drawnTexts());
        Widget control = app.menuButton();
        List<String> dots = canvas().calls().stream().filter(c -> c.startsWith("fillRoundRect(")
                && c.endsWith(", " + MenuDots.SIZE + ", " + MenuDots.SIZE + ", " + MenuDots.SIZE / 2 + ", "
                + Theme.ACCENT + ")")).toList();
        assertEquals(3, dots.size(), "three drawn dots: " + canvas().calls());
        for (String d : dots) {
            String[] p = d.substring("fillRoundRect(".length(), d.length() - 1).split(", ");
            assertTrue(control.contains(Float.parseFloat(p[0]), Float.parseFloat(p[1])), d);
        }
        assertFalse(shows("Delete conversation"), "closed until tapped");
        openMenu();
        assertNull(app.menuItem("report"));
        assertNull(app.menuItem("block"));
        assertNotNull(app.menuItem("delete"));
        assertTrue(tap(app.menuButton()));
        assertFalse(shows("Delete conversation"), "a second tap closes it");
    }

    @Test void menuFitsTheScreen() {
        readOnlyThreadWithBob();
        openMenu();
        for (String item : List.of("report", "block", "delete")) {
            Widget w = app.menuItem(item);
            assertTrue(w.x >= 0 && w.x + w.w <= com.elongatedorange.ophone.core.ui.Theme.SCREEN_W, item);
        }
        Widget b = app.menuButton();
        assertTrue(b.x + b.w <= com.elongatedorange.ophone.core.ui.Theme.SCREEN_W);
    }

    @Test void deleteAsksThenDeletesTheThreadAndItsPhotos() throws IOException {
        loginWithFriends();
        receivePhoto(BOB, 100, jpeg(40, 30));
        String photo = store().thread(BOB).getFirst().photoFile();
        Path file = store().photoPath(BOB, photo).orElseThrow();
        openThread(BOB);
        openMenu();
        assertTrue(tapItem("delete"));
        assertTrue(shows("Delete conversation?"), "the first tap only asks: " + drawnTexts());
        assertEquals(1, store().thread(BOB).size());

        assertTrue(tapItem("delete"));
        assertTrue(store().thread(BOB).isEmpty());
        assertFalse(Files.exists(file), "its photos go too");
        assertFalse(store().threads().contains(BOB));
        assertEquals(MessagesApp.Screen.LIST, app.screen());
    }

    @Test void deleteConfirmationLapsesAfterFiveSeconds() {
        TestClock clock = new TestClock();
        app = new MessagesApp(clock, opened::add);
        loginWithFriends();
        receive(BOB, 100, "hello");
        openThread(BOB);
        openMenu();
        tapItem("delete");
        clock.millis += 5_001;
        assertFalse(shows("Delete conversation?"), drawnTexts().toString());
        tapItem("delete");
        assertEquals(1, store().thread(BOB).size());
        clock.millis += 4_000;
        tapItem("delete");
        assertTrue(store().thread(BOB).isEmpty());
    }

    @Test void deleteWorksOffline() {
        loginWithFriends();
        receive(BOB, 100, "hello");
        h.transport.drop();
        openThread(BOB);
        openMenu();
        tapItem("delete");
        tapItem("delete");
        assertTrue(store().thread(BOB).isEmpty());
    }

    @Test void readOnlyThreadOffersReportAndBlock() {
        readOnlyThreadWithBob();
        openMenu();
        assertTrue(tapItem("block"));
        assertTrue(h.sent(C2S.Block.class).isEmpty(), "the first tap only asks");
        assertTrue(shows("Block?"), drawnTexts().toString());
        assertTrue(tapItem("block"));
        assertEquals(List.of(BOB), h.sent(C2S.Block.class).stream().map(C2S.Block::uuid).toList());
        assertEquals(MessagesApp.Screen.THREAD, app.screen());

        openMenu();
        assertTrue(tapItem("report"));
        assertEquals(MessagesApp.Screen.REPORT, app.screen());
        assertTrue(drawnTexts().contains("Report Unknown player"), drawnTexts().toString());
        assertTrue(tap(app.sendReportButton()));
        assertTrue(h.sent(C2S.Report.class).isEmpty(), "an empty reason sends nothing");
        assertTrue(tap(app.reportField()));
        assertEquals(KeyCapture.TEXT, app.keyCapture());
        typeText("spam");
        assertTrue(tap(app.sendReportButton()));
        C2S.Report r = h.sent(C2S.Report.class).getFirst();
        assertEquals(BOB, r.about());
        assertEquals("spam", r.reason());
        assertEquals(List.of("hello"), r.messages().stream().map(C2S.ReportedMessage::text).toList(),
                "the thread's newest messages go with it");
        assertTrue(shows(ContactsApp.SENDING), drawnTexts().toString());
        h.receive(new S2C.Ok(r.id()));
        assertTrue(shows(ContactsApp.REPORT_SENT), drawnTexts().toString());
        assertTrue(app.onBack());
        assertEquals(MessagesApp.Screen.THREAD, app.screen());
    }

    @Test void leavingTheReportScreenForgetsTheOutcome() {
        readOnlyThreadWithBob();
        openMenu();
        tapItem("report");
        tap(app.reportField());
        typeText("spam");
        tap(app.sendReportButton());
        h.receive(new S2C.Ok(h.sent(C2S.Report.class).getLast().id()));
        assertTrue(shows(ContactsApp.REPORT_SENT));
        assertTrue(app.onBack());
        assertEquals(com.elongatedorange.ophone.core.online.Contacts.RequestOutcome.NONE, h.online.messenger().lastReport(),
                "Contacts shares the outcome: nothing is left for its pages");
    }

    @Test void failedReportFromAThreadSaysSo() {
        readOnlyThreadWithBob();
        openMenu();
        tapItem("report");
        tap(app.reportField());
        typeText("spam");
        tap(app.sendReportButton());
        h.transport.drop();
        assertTrue(shows(ContactsApp.REPORT_FAILED), drawnTexts().toString());
    }

    @Test void reportAndBlockAreDisabledOffline() {
        readOnlyThreadWithBob();
        h.transport.drop();
        openMenu();
        int before = h.sent().size();
        tapItem("block");
        tapItem("block");
        tapItem("report");
        assertEquals(MessagesApp.Screen.THREAD, app.screen());
        assertEquals(before, h.sent().size());
    }

    static final String WORLD_KEY = "s-0123456789abcdef01234567";
    static final String ROOM = "ab".repeat(32), OTHER_ROOM = "cd".repeat(32);
    static final String LABEL = "play.example.test";
    static final String OVERWORLD = "minecraft:overworld", NETHER = "minecraft:the_nether";
    static final long MINUTE = 60_000L;

    private void stand(double x, double y, double z, String dimension, String room) {
        ctx.position = Optional.of(new WorldPos(WORLD_KEY, room, LABEL, dimension, x, y, z, 12f, true));
        h.position = ctx.position;
    }

    private void stand() {
        fixedNow = null;
        stand(10.7, 64.0, -20.2, OVERWORLD, ROOM);
    }

    private void tapOption(String label) {
        canvas();
        float[] p = app.attach().optionCentre(label);
        assertNotNull(p, label + " in " + app.attach().options());
        assertTrue(app.onTap(p[0], p[1]));
    }

    private void openLocationSheet() {
        canvas();
        assertTrue(tap(app.attachButton()));
        tapOption("Location");
        assertEquals(AttachMenu.Step.LOCATION, app.attach().step());
    }

    private void receiveCard(UUID from, long at, Card card) {
        h.receive(new S2C.Message("s" + (++serverIds), from, at, null, null, Cards.encode(card)));
    }

    private String lastId(UUID peer) {
        return store().thread(peer).getLast().id();
    }

    private void serverTakesTheLastSend() {
        C2S.Send send = h.sent(C2S.Send.class).getLast();
        h.receive(new S2C.Sent(send.clientMsgId(), "srv-" + send.clientMsgId(), h.nowMillis));
    }

    private void startLive(UUID to, int minutes) {
        assertTrue(h.online.locations().startLive(to, minutes));
        serverTakesTheLastSend();
        assertTrue(h.online.locations().sharingLive());
    }

    private boolean tapAction(String messageId, String action) {
        canvas();
        Widget w = app.bubbleAction(messageId, action);
        assertNotNull(w, action);
        return app.onTap(w.x + w.w / 2, w.y + w.h / 2);
    }

    @Test void locationSheetOffersTheThreeChoicesAndSaysWhatIsSent() {
        loginWithFriends();
        stand();
        openThread(BOB);
        openLocationSheet();
        assertEquals(List.of("Send my current location", "Share live for 15 minutes", "Share live for 1 hour"),
                app.attach().options());
        assertTrue(shows("your coordinates, dimension and server name"), drawnTexts().toString());
        assertTrue(h.sent(C2S.Send.class).isEmpty(), "opening the sheet sends nothing");
        assertTrue(app.onBack());
        assertEquals(AttachMenu.Step.CLOSED, app.attach().step());
        assertEquals(MessagesApp.Screen.THREAD, app.screen());
    }

    @Test void notInAWorldTheSheetSaysSoAndOffersNothing() {
        loginWithFriends();
        openThread(BOB);
        openLocationSheet();
        assertEquals(List.of(), app.attach().options());
        assertTrue(shows(AttachMenu.NO_WORLD), drawnTexts().toString());
    }

    @Test void theSheetGivesAPlainReasonWhenThePlaceCannotBeSharedOrOffline() {
        loginWithFriends();
        stand(10, 5000, 10, OVERWORLD, ROOM);
        openThread(BOB);
        openLocationSheet();
        assertEquals(List.of(), app.attach().options());
        assertTrue(shows(AttachMenu.NOT_SHAREABLE), drawnTexts().toString());

        stand();
        canvas();
        assertEquals(3, app.attach().options().size());
        h.transport.drop();
        canvas();
        assertEquals(List.of(), app.attach().options());
        assertTrue(shows(AttachMenu.OFFLINE), drawnTexts().toString());
    }

    @Test void nothingIsSentUntilTheConfirmationThatNamesTheFriendAndThePlace() {
        loginWithFriends();
        stand();
        openThread(BOB);
        openLocationSheet();
        tapOption("Send my current location");
        assertEquals(AttachMenu.Step.CONFIRM, app.attach().step());
        assertTrue(h.sent(C2S.Send.class).isEmpty());
        String screen = String.join(" ", drawnTexts());
        assertTrue(screen.contains("Bob"), screen);
        assertTrue(screen.contains("X 10") && screen.contains("Y 64") && screen.contains("Z -21"), screen);
        assertTrue(screen.contains("Overworld"), screen);
        assertTrue(screen.contains(LABEL), screen);
        assertFalse(canvas().calls().toString().contains(WORLD_KEY), "the world key is never shown");

        tapOption("Cancel");
        assertEquals(AttachMenu.Step.CLOSED, app.attach().step());
        assertTrue(h.sent(C2S.Send.class).isEmpty());

        openLocationSheet();
        tapOption("Send my current location");
        tapOption("Send");
        assertEquals(AttachMenu.Step.CLOSED, app.attach().step());
        C2S.Send send = h.sent(C2S.Send.class).getLast();
        assertEquals(BOB, send.to());
        assertEquals(Cards.encode(new Card.Location(10, 64, -21, OVERWORLD, ROOM, LABEL)), send.card());
        assertFalse(h.online.locations().sharingLive());
    }

    @Test void aTapOffTheSheetClosesItAndSendsNothing() {
        loginWithFriends();
        stand();
        openThread(BOB);
        openLocationSheet();
        tapOption("Share live for 15 minutes");
        assertTrue(app.onTap(180, 60), "before the confirmation was ever drawn a tap is swallowed");
        assertEquals(AttachMenu.Step.CONFIRM, app.attach().step());
        canvas();
        assertTrue(app.onTap(180, 60));
        assertEquals(AttachMenu.Step.CLOSED, app.attach().step());
        assertTrue(h.sent(C2S.Send.class).isEmpty());
    }

    @Test void liveShareStartsAfterConfirmAndStopsInOneTapInTheThread() {
        loginWithFriends();
        stand();
        openThread(BOB);
        canvas();
        assertNull(app.liveBar(), "nothing is shared yet");
        openLocationSheet();
        tapOption("Share live for 15 minutes");
        String screen = String.join(" ", drawnTexts());
        assertTrue(screen.contains("Bob") && screen.contains("15 minutes"), screen);
        assertTrue(h.sent(C2S.Send.class).isEmpty());
        tapOption("Start sharing");
        C2S.Send send = h.sent(C2S.Send.class).getLast();
        assertEquals(Cards.encode(new Card.LiveStart(15, 10, 64, -21, OVERWORLD, ROOM, LABEL)), send.card());
        assertTrue(shows("Live location · starting"), drawnTexts().toString());
        assertNull(app.liveBar(), "not running until the server took it");

        serverTakesTheLastSend();
        assertTrue(shows("Live location · 15 min left"), drawnTexts().toString());
        Widget bar = app.liveBar();
        assertNotNull(bar);
        assertTrue(app.onTap(bar.x + bar.w - 20, bar.y + bar.h / 2));
        assertFalse(h.online.locations().sharingLive());
        assertEquals(BOB, h.sent(C2S.LiveStop.class).getLast().to());
        assertTrue(shows("Live location · ended"), drawnTexts().toString());
        assertNull(app.liveBar());
    }

    @Test void theLiveBarAndTheOfflineLineAreNeverDrawnOverEachOther() {
        loginWithFriends();
        stand();
        startLive(BOB, 15);
        openThread(BOB);
        canvas();
        Widget bar = app.liveBar();
        assertNotNull(bar);
        assertEquals(111f, bar.y);
        assertFalse(shows(ContactsApp.OFFLINE));
        h.transport.drop();
        canvas();
        assertTrue(shows(ContactsApp.OFFLINE), drawnTexts().toString());
        assertNull(app.liveBar());
        assertFalse(h.online.locations().sharingLive());
    }

    @Test void myLiveBubbleHasStopAndEndsWhenStopped() {
        loginWithFriends();
        stand();
        startLive(BOB, 60);
        openThread(BOB);
        String id = lastId(BOB);
        assertTrue(shows("Live location · 60 min left"), drawnTexts().toString());
        h.nowMillis += 20 * MINUTE + 1;
        assertTrue(shows("Live location · 40 min left"), drawnTexts().toString());
        assertTrue(tapAction(id, "Stop"));
        assertFalse(h.online.locations().sharingLive());
        canvas();
        assertNull(app.bubbleAction(id, "Stop"));
        assertTrue(shows("Live location · ended"));
    }

    @Test void aSecondLiveShareLeavesTheFirstBubbleEnded() {
        loginWithFriends();
        stand();
        startLive(BOB, 15);
        String first = lastId(BOB);
        startLive(BOB, 60);
        String second = lastId(BOB);
        openThread(BOB);
        canvas();
        assertNull(app.bubbleAction(first, "Stop"));
        assertNotNull(app.bubbleAction(second, "Stop"));
    }

    @Test void receivedLocationShowsLabelDimensionCoordinatesAndAge() {
        loginWithFriends();
        receiveCard(BOB, 5_000 + 0 * MINUTE, new Card.Location(120, 70, -340, NETHER, ROOM, LABEL));
        fixedNow = 5_000 + 5 * MINUTE;
        openThread(BOB);
        String screen = String.join(" | ", drawnTexts());
        assertTrue(screen.contains(LABEL), screen);
        assertTrue(screen.contains("Nether"), screen);
        assertTrue(screen.contains("X 120") && screen.contains("Y 70") && screen.contains("Z -340"), screen);
        assertTrue(screen.contains("5 min ago"), screen);
        assertFalse(screen.contains("Photo unavailable"), screen);
        Widget b = app.bubble(lastId(BOB));
        assertTrue(b.w > 0 && b.h > 0, "no longer an empty bubble");
    }

    @Test void threadListSaysLocationForACard() {
        loginWithFriends();
        receiveCard(BOB, 100, new Card.Location(1, 2, 3, OVERWORLD, ROOM, LABEL));
        receiveCard(CARA, 200, new Card.LiveStart(15, 1, 2, 3, OVERWORLD, ROOM, LABEL));
        app.onOpen(ctx);
        List<String> texts = drawnTexts();
        assertTrue(texts.contains("Location"), texts.toString());
        assertTrue(texts.contains("Live location"), texts.toString());
        assertFalse(texts.contains("Photo"), texts.toString());
    }

    @Test void openInMapsOnlyInTheSameRoomAndDimensionAndNeverWithoutARoom() {
        loginWithFriends();
        receiveCard(BOB, 100, new Card.Location(120, 70, -340, OVERWORLD, ROOM, LABEL));
        String same = lastId(BOB);
        receiveCard(BOB, 200, new Card.Location(1, 70, 1, NETHER, ROOM, LABEL));
        String otherDimension = lastId(BOB);
        receiveCard(BOB, 300, new Card.Location(2, 70, 2, OVERWORLD, OTHER_ROOM, LABEL));
        String otherRoom = lastId(BOB);
        receiveCard(BOB, 400, new Card.Location(3, 70, 3, OVERWORLD, null, "Single-player world"));
        String noRoom = lastId(BOB);

        openThread(BOB);
        canvas();
        assertNull(app.bubbleAction(same, "Open in Maps"), "not in a world");

        stand(0, 64, 0, OVERWORLD, null);
        canvas();
        assertNull(app.bubbleAction(noRoom, "Open in Maps"), "two worlds without a room are not the same world");
        assertNull(app.bubbleAction(same, "Open in Maps"));

        stand();
        canvas();
        assertNotNull(app.bubbleAction(same, "Open in Maps"));
        assertNull(app.bubbleAction(otherDimension, "Open in Maps"));
        assertNull(app.bubbleAction(otherRoom, "Open in Maps"));
        assertNull(app.bubbleAction(noRoom, "Open in Maps"));
        app.onScroll(180, 400, 10_000);
        assertTrue(tapAction(same, "Open in Maps"));
        assertEquals(List.of(OVERWORLD + " 120 -340"), shownOnMap);
    }

    @Test void saveWaypointKeepsThePlaceInThisWorldAndSaysWhenTheWorldIsFull() {
        loginWithFriends();
        receiveCard(BOB, 100, new Card.Location(120, 70, -340, NETHER, ROOM, LABEL));
        String id = lastId(BOB);
        openThread(BOB);
        canvas();
        assertNull(app.bubbleAction(id, "Save waypoint"), "not in a world: nowhere to keep it");
        assertFalse(shows("On another server"));

        stand();
        assertTrue(tapAction(id, "Save waypoint"));
        List<Waypoint> saved = ctx.maps().waypoints(WORLD_KEY);
        assertEquals(1, saved.size());
        assertEquals("Bob", saved.getFirst().name());
        assertEquals(NETHER, saved.getFirst().dimension());
        assertEquals(List.of(120, 70, -340), List.of(saved.getFirst().x(), saved.getFirst().y(), saved.getFirst().z()));
        assertTrue(shows(MessagesApp.SAVED), drawnTexts().toString());

        for (int i = 1; i < MapsStore.WAYPOINTS_MAX; i++) {
            assertTrue(ctx.maps().add(WORLD_KEY, "w" + i, OVERWORLD, i, 64, 0).isPresent());
        }
        assertTrue(tapAction(id, "Save waypoint"));
        assertEquals(MapsStore.WAYPOINTS_MAX, ctx.maps().waypoints(WORLD_KEY).size());
        assertTrue(shows("the most it can keep"), drawnTexts().toString());
    }

    @Test void aPlaceOfAnotherServerIsNeverSavedHere() {
        loginWithFriends();
        receiveCard(BOB, 100, new Card.Location(120, 70, -340, OVERWORLD, OTHER_ROOM, LABEL));
        String otherRoom = lastId(BOB);
        receiveCard(BOB, 200, new Card.Location(3, 70, 3, OVERWORLD, null, "Single-player world"));
        String noRoom = lastId(BOB);
        openThread(BOB);
        stand();
        canvas();
        assertNull(app.bubbleAction(otherRoom, "Save waypoint"));
        assertNull(app.bubbleAction(noRoom, "Save waypoint"));
        assertEquals(2, drawnTexts().stream().filter("On another server"::equals).count(), drawnTexts().toString());
        stand(0, 64, 0, OVERWORLD, null);
        canvas();
        assertNull(app.bubbleAction(noRoom, "Save waypoint"));
        assertTrue(ctx.maps().waypoints(WORLD_KEY).isEmpty());
    }

    @Test void theConfirmationIsOnlyGoodForTheWorldAndDimensionItShowed() {
        loginWithFriends();
        stand();
        openThread(BOB);
        for (int moveTo = 0; moveTo < 4; moveTo++) {
            stand();
            openLocationSheet();
            tapOption("Send my current location");
            canvas();
            float[] send = app.attach().optionCentre("Send");
            assertNotNull(send);
            switch (moveTo) {
                case 0 -> {
                    ctx.position = Optional.of(new WorldPos("s-another0000000000000000", ROOM, LABEL, OVERWORLD,
                            10.7, 64.0, -20.2, 12f, true));
                    h.position = ctx.position;
                }
                case 1 -> stand(10.7, 64.0, -20.2, NETHER, ROOM);
                case 2 -> {
                    ctx.position = Optional.of(new WorldPos(WORLD_KEY, ROOM, LABEL, OVERWORLD,
                            10.7, 64.0, -20.2, 12f, true, 3));
                    h.position = ctx.position;
                }
                default -> {
                    ctx.position = Optional.empty();
                    h.position = ctx.position;
                }
            }
            assertTrue(app.onTap(send[0], send[1]), "the tap that was aimed at Send");
            assertTrue(h.sent(C2S.Send.class).isEmpty(), "nothing is shared, case " + moveTo);
            assertEquals(AttachMenu.Step.CONFIRM, app.attach().step());
            assertTrue(shows(AttachMenu.MOVED), drawnTexts().toString());
            assertEquals(List.of("Close"), app.attach().options());
            stand();
            assertEquals(List.of("Close"), app.attach().options());
            tapOption("Close");
            assertEquals(AttachMenu.Step.CLOSED, app.attach().step());
        }
        assertTrue(h.sent(C2S.Send.class).isEmpty());
    }

    @Test void aNewLiveShareSaysItReplacesTheRunningOneWhichStaysShownUntilItDoes() {
        loginWithFriends();
        stand();
        startLive(BOB, 15);
        String first = lastId(BOB);
        openThread(BOB);
        openLocationSheet();
        tapOption("Share live for 1 hour");
        assertTrue(shows(AttachMenu.REPLACES), drawnTexts().toString());
        tapOption("Start sharing");
        String second = lastId(BOB);
        assertTrue(shows("Live location · 15 min left"), drawnTexts().toString());
        assertTrue(shows("Live location · starting"), drawnTexts().toString());
        assertFalse(shows("ended"), drawnTexts().toString());
        canvas();
        assertNotNull(app.bubbleAction(first, "Stop"));
        serverTakesTheLastSend();
        canvas();
        assertNull(app.bubbleAction(first, "Stop"));
        assertNotNull(app.bubbleAction(lastId(BOB), "Stop"));
        assertTrue(shows("Live location · 60 min left") && shows("Live location · ended"), drawnTexts().toString());

        openLocationSheet();
        tapOption("Send my current location");
        assertFalse(shows(AttachMenu.REPLACES), "a one-off replaces nothing");
    }

    @Test void receivedLiveShareFollowsTheFriendAndEnds() {
        loginWithFriends();
        stand();
        h.nowMillis = 10 * MINUTE;
        receiveCard(BOB, h.nowMillis, new Card.LiveStart(15, 5, 70, 5, OVERWORLD, ROOM, LABEL));
        String id = lastId(BOB);
        openThread(BOB);
        assertTrue(shows("Live location · 15 min left"), drawnTexts().toString());
        canvas();
        assertNull(app.bubbleAction(id, "Stop"), "only the sharer stops a share");

        h.receive(new S2C.LiveLocation(BOB, 40, 71, 50, OVERWORLD, ROOM, LABEL, h.nowMillis + 1000));
        String screen = String.join(" | ", drawnTexts());
        assertTrue(screen.contains("X 40") && screen.contains("Z 50"), screen);
        assertTrue(tapAction(id, "Open in Maps"));
        assertEquals(List.of(OVERWORLD + " 40 50"), shownOnMap);

        h.receive(new S2C.LiveEnded(BOB, false));
        assertTrue(shows("Live location · ended"), drawnTexts().toString());
    }

    @Test void aFailedCardIsNotRetried() {
        loginWithFriends();
        stand();
        assertTrue(h.online.locations().shareOnce(BOB));
        C2S.Send send = h.sent(C2S.Send.class).getLast();
        h.receive(new S2C.SendFailed(send.clientMsgId(), ErrorCode.NOT_CONTACT));
        openThread(BOB);
        assertTrue(drawnTexts().contains(MessagesApp.NOT_SENT_FINAL), drawnTexts().toString());
        int sent = h.sent().size();
        assertTrue(tap(app.bubble(lastId(BOB))));
        assertEquals(sent, h.sent().size());
    }

    @Test void cardWordsFromOthersAreMadeSafeAndCutToFit() {
        RecordingCanvas c = new RecordingCanvas();
        LocationBubble.View v = LocationBubble.view("Evil\u202Eserver\u0007 " + "x".repeat(80), "mod:\u200Bdim" + "y".repeat(80),
                1, 2, 3, "5 min ago", false, false, List.of(), null);
        LocationBubble.draw(c, 12, 100, v);
        for (String call : c.calls()) {
            assertFalse(call.contains("\u202E") || call.contains("\u0007") || call.contains("\u200B"), call);
            if (!call.startsWith("text(")) continue;
            String s = call.substring(5, call.indexOf(", ", 5));
            assertTrue(c.textWidth(s, 16, null) <= LocationBubble.W, s);
        }
        assertTrue(c.calls().stream().anyMatch(call -> call.startsWith("text(Evilserver")), c.calls().toString());
    }
}
