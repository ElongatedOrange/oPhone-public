package com.elongatedorange.ophone.core.apps;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.elongatedorange.ophone.core.input.KeyCapture;
import com.elongatedorange.ophone.core.input.PhoneKey;
import com.elongatedorange.ophone.core.online.OnlineHarness;
import com.elongatedorange.ophone.core.online.OnlineStatus;
import com.elongatedorange.ophone.core.testing.FakePhoneContext;
import com.elongatedorange.ophone.core.testing.RecordingCanvas;
import com.elongatedorange.ophone.core.ui.Widget;
import com.elongatedorange.ophone.protocol.C2S;
import com.elongatedorange.ophone.protocol.ContactState;
import com.elongatedorange.ophone.protocol.ErrorCode;
import com.elongatedorange.ophone.protocol.S2C;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class ContactsAppTest {
    static final UUID ALEX = UUID.fromString("00000000-0000-0000-0000-0000000000a1");
    static final UUID BEA = UUID.fromString("00000000-0000-0000-0000-0000000000b2");
    static final UUID CAM = UUID.fromString("00000000-0000-0000-0000-0000000000c3");
    static final UUID GONE = UUID.fromString("00000000-0000-0000-0000-0000000000d4");

    @TempDir Path dir;
    FakePhoneContext ctx;
    OnlineHarness h;
    final List<UUID> openedThreads = new ArrayList<>();
    ContactsApp app;

    @BeforeEach
    void setUp() {
        ctx = new FakePhoneContext(dir);
        h = new OnlineHarness(dir.resolve("online"));
        ctx.online = h.online;
        app = new ContactsApp(openedThreads::add);
        app.onOpen(ctx);
    }

    @AfterEach
    void tearDown() {
        app.onClose();
    }

    private void loginWithContacts() {
        h.login();
        h.receive(new S2C.Contacts(List.of(
                new S2C.Contact(ALEX, "Alex", ContactState.INCOMING),
                new S2C.Contact(BEA, "Bea", ContactState.FRIEND),
                new S2C.Contact(GONE, "", ContactState.FRIEND),
                new S2C.Contact(CAM, "Cam", ContactState.OUTGOING),
                new S2C.Contact(null, "Nobody_42", ContactState.OUTGOING))));
    }

    private List<String> drawnTexts() {
        RecordingCanvas c = new RecordingCanvas();
        app.draw(c, 0f);
        List<String> texts = new ArrayList<>();
        for (String call : c.calls()) {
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

    private Widget row(String key) {
        drawnTexts();
        Widget row = app.row(key);
        assertNotNull(row, key);
        return row;
    }

    private boolean tapRowAt(String key, float x) {
        Widget row = row(key);
        return app.onTap(x, row.y + row.h / 2);
    }

    private boolean tap(Widget w) {
        drawnTexts();
        return app.onTap(w.x + w.w / 2, w.y + w.h / 2);
    }

    private void typeText(String s) {
        for (char ch : s.toCharArray()) app.onChar(ch);
    }

    private void openDetail(UUID who) {
        assertTrue(tapRowAt("contact:" + who, 60));
        assertEquals(ContactsApp.Screen.DETAIL, app.screen());
    }

    @Test void idTitleAndIcon() {
        assertEquals("contacts", app.id());
        assertEquals("Contacts", app.title());
    }

    @Test void showsOnboardingUntilAccepted() {
        h.settings = h.settings.withOnlineConsent(false);
        List<String> texts = drawnTexts();
        assertTrue(texts.contains("Online features"), texts.toString());
        assertTrue(texts.contains("Turn on"), texts.toString());
        assertFalse(texts.contains("No contacts yet"), "no list behind the onboarding panel: " + texts);

        assertTrue(app.onTap(OnboardingPanel.BUTTON_X + 10, OnboardingPanel.BUTTON_Y + 10));
        assertTrue(h.settings.onlineConsent(), "Turn on accepts the terms");
        texts = drawnTexts();
        assertFalse(texts.contains("Online features"), texts.toString());
        assertTrue(texts.contains("Contacts"), texts.toString());
    }

    @Test void gateClosingHidesTheListBehindOnboarding() {
        loginWithContacts();
        assertTrue(drawnTexts().contains("Bea"));
        h.settings = h.settings.withOnlineConsent(false);
        List<String> texts = drawnTexts();
        assertTrue(texts.contains("Online features"), texts.toString());
        assertFalse(texts.contains("Bea"), texts.toString());
    }

    @Test void anInviteSentToTheWrongPersonCanBeCancelled() {
        loginWithContacts();
        assertTrue(drawnTexts().contains(ContactsApp.CANCEL));
        assertFalse(tapRowAt("sent:Nobody_42", 40), "only the Cancel label cancels");
        assertTrue(h.sent(C2S.ContactCancel.class).isEmpty());

        assertTrue(tapRowAt("sent:Nobody_42", 330));
        assertEquals("Nobody_42", h.sent(C2S.ContactCancel.class).getFirst().name());
        assertTrue(tapRowAt("sent:" + CAM, 330));
        assertEquals("Cam", h.sent(C2S.ContactCancel.class).getLast().name());
    }

    @Test void listsRequestsContactsAndSent() {
        loginWithContacts();
        List<String> texts = drawnTexts();
        for (String s : List.of("Requests", "Alex", "Accept", "Decline", "Contacts", "Bea", "Unknown player", "Sent",
                "Cam", "Nobody_42", "Pending")) {
            assertTrue(texts.contains(s), s + " in " + texts);
        }
        assertFalse(texts.contains(""), "an empty name is never drawn: " + texts);
        assertTrue(app.rowKeys().indexOf("requests:header") < app.rowKeys().indexOf("contacts:header"));
        assertTrue(app.rowKeys().indexOf("contacts:header") < app.rowKeys().indexOf("sent:header"));

        h.receive(new S2C.Contacts(List.of(new S2C.Contact(BEA, "Bea", ContactState.FRIEND))));
        texts = drawnTexts();
        assertFalse(texts.contains("Alex"), texts.toString());
        assertFalse(texts.contains("Requests"), "no empty Requests section: " + texts);
        assertFalse(texts.contains("Sent"), "no empty Sent section: " + texts);

        h.receive(new S2C.Contacts(List.of()));
        assertTrue(drawnTexts().contains("No contacts yet"));
    }

    @Test void acceptAndDeclineCallContacts() {
        loginWithContacts();
        assertTrue(tapRowAt("request:" + ALEX, 30), "the name takes the tap");
        assertTrue(h.sent(C2S.ContactAccept.class).isEmpty() && h.sent(C2S.ContactDecline.class).isEmpty());

        assertTrue(tapRowAt("request:" + ALEX, ContactsApp.ACCEPT_X));
        assertEquals(List.of(ALEX), h.sent(C2S.ContactAccept.class).stream().map(C2S.ContactAccept::uuid).toList());

        assertTrue(tapRowAt("request:" + ALEX, ContactsApp.DECLINE_X));
        assertEquals(List.of(ALEX), h.sent(C2S.ContactDecline.class).stream().map(C2S.ContactDecline::uuid).toList());
        assertEquals(1, h.sent(C2S.ContactAccept.class).size());
    }

    @Test void addSendsRequestAndShowsTheSameLineForAnyName() {
        loginWithContacts();
        assertTrue(app.onTap(ContactsApp.ADD_X + 10, ContactsApp.ADD_Y + 10));
        assertEquals(ContactsApp.Screen.ADD, app.screen());

        assertTrue(tap(app.addField()));
        typeText("Ghost_1");
        assertTrue(tap(app.sendRequestButton()));
        C2S.ContactRequest first = h.sent(C2S.ContactRequest.class).getLast();
        assertEquals("Ghost_1", first.name());
        assertEquals("", app.addField().value(), "the field is emptied");
        assertTrue(shows(ContactsApp.SENDING), drawnTexts().toString());
        assertFalse(shows(ContactsApp.REQUEST_SENT));
        h.receive(new S2C.Ok(first.id()));
        assertTrue(shows(ContactsApp.REQUEST_SENT));

        assertTrue(tap(app.addField()));
        typeText("Pat");
        assertTrue(tap(app.sendRequestButton()));
        h.receive(new S2C.Error(h.sent(C2S.ContactRequest.class).getLast().id(), ErrorCode.BAD_REQUEST));
        assertTrue(shows(ContactsApp.REQUEST_SENT));

        assertTrue(tap(app.addField()));
        typeText("Sam");
        assertTrue(tap(app.sendRequestButton()));
        h.receive(new S2C.Error(h.sent(C2S.ContactRequest.class).getLast().id(), ErrorCode.RATE_LIMITED));
        assertTrue(shows(ContactsApp.SEND_FAILED), drawnTexts().toString());
        assertFalse(shows(ContactsApp.REQUEST_SENT), drawnTexts().toString());

        assertEquals(List.of("Ghost_1", "Pat", "Sam"),
                h.sent(C2S.ContactRequest.class).stream().map(C2S.ContactRequest::name).toList());
    }

    @Test void requestLineIsWrappedText() {
        h.login();
        app.onTap(ContactsApp.ADD_X + 10, ContactsApp.ADD_Y + 10);
        tap(app.addField());
        typeText("Pat");
        tap(app.sendRequestButton());
        h.receive(new S2C.Ok(h.sent(C2S.ContactRequest.class).getLast().id()));
        assertTrue(shows("Request sent. They will see it when they next use oPhone."), drawnTexts().toString());
    }

    private int sendRequest(String name) {
        assertTrue(app.onTap(ContactsApp.ADD_X + 10, ContactsApp.ADD_Y + 10));
        assertTrue(tap(app.addField()));
        typeText(name);
        assertTrue(tap(app.sendRequestButton()));
        return h.sent(C2S.ContactRequest.class).getLast().id();
    }

    @Test void staleErrorFromAnotherActionDoesNotAffectTheAddScreen() {
        loginWithContacts();
        tapRowAt("request:" + ALEX, ContactsApp.ACCEPT_X);
        h.receive(new S2C.Error(h.sent(C2S.ContactAccept.class).getLast().id(), ErrorCode.RATE_LIMITED));

        int id = sendRequest("Pat");
        assertTrue(shows(ContactsApp.SENDING), drawnTexts().toString());
        assertFalse(shows(ContactsApp.SEND_FAILED), drawnTexts().toString());
        h.receive(new S2C.Ok(id));
        assertTrue(shows(ContactsApp.REQUEST_SENT), drawnTexts().toString());
        assertFalse(shows(ContactsApp.SEND_FAILED));
    }

    @Test void requestLostWithTheConnectionShowsFailure() {
        h.login();
        sendRequest("Pat");
        h.transport.drop();
        assertTrue(shows(ContactsApp.SEND_FAILED), drawnTexts().toString());
        assertFalse(shows(ContactsApp.REQUEST_SENT));
        assertFalse(shows(ContactsApp.SENDING));
    }

    @Test void unknownOrBlockedTargetErrorStillShowsTheFixedLine() {
        h.login();
        h.receive(new S2C.Error(sendRequest("Nobody"), ErrorCode.NOT_CONTACT));
        assertTrue(shows(ContactsApp.REQUEST_SENT), drawnTexts().toString());
        assertFalse(shows(ContactsApp.SEND_FAILED));
    }

    @Test void reopeningTheAddScreenForgetsTheLastLine() {
        h.login();
        h.receive(new S2C.Ok(sendRequest("Pat")));
        assertTrue(app.onBack());
        assertTrue(app.onTap(ContactsApp.ADD_X + 10, ContactsApp.ADD_Y + 10));
        assertFalse(shows(ContactsApp.REQUEST_SENT), drawnTexts().toString());
    }

    @Test void detailReturnsToTheListWhenThePersonIsNoLongerAContact() {
        loginWithContacts();
        openDetail(BEA);
        h.receive(new S2C.Contacts(List.of(new S2C.Contact(BEA, "Bea_Renamed", ContactState.FRIEND))));
        assertTrue(drawnTexts().contains("Bea_Renamed"), "the name follows the snapshot: " + drawnTexts());
        tap(app.reportButton());
        assertTrue(drawnTexts().contains("Report Bea_Renamed"), drawnTexts().toString());
        assertTrue(app.onBack());

        h.receive(new S2C.Contacts(List.of(new S2C.Contact(BEA, "Bea", ContactState.INCOMING))));
        drawnTexts();
        assertEquals(ContactsApp.Screen.LIST, app.screen());

        h.receive(new S2C.Contacts(List.of(new S2C.Contact(BEA, "Bea", ContactState.FRIEND))));
        openDetail(BEA);
        h.transport.drop();
        drawnTexts();
        assertEquals(ContactsApp.Screen.DETAIL, app.screen());
    }

    @Test void aFriendWithoutUuidHasNoDetail() {
        h.login();
        h.receive(new S2C.Contacts(List.of(new S2C.Contact(null, "Odd", ContactState.FRIEND))));
        assertTrue(tapRowAt("contact:null", 60));
        assertEquals(ContactsApp.Screen.LIST, app.screen());
        assertTrue(openedThreads.isEmpty());
    }

    @Test void emptyNameSendsNothing() {
        h.login();
        app.onTap(ContactsApp.ADD_X + 10, ContactsApp.ADD_Y + 10);
        assertTrue(tap(app.sendRequestButton()));
        assertTrue(h.sent(C2S.ContactRequest.class).isEmpty());
        assertFalse(shows(ContactsApp.REQUEST_SENT));
    }

    @Test void usernameFieldRejectsMoreThan16AndBadCharacters() {
        h.login();
        app.onTap(ContactsApp.ADD_X + 10, ContactsApp.ADD_Y + 10);
        tap(app.addField());
        typeText("a b-c.d!é_Z9");
        assertEquals("abcd_Z9", app.addField().value());
        typeText("0123456789abcdef");
        assertEquals(16, app.addField().value().length());
        assertEquals("abcd_Z9012345678", app.addField().value());
        assertTrue(app.onKey(PhoneKey.BACKSPACE, true));
        assertEquals("abcd_Z901234567", app.addField().value());
    }

    @Test void blockAsksOnceThenCallsBlock() {
        loginWithContacts();
        openDetail(BEA);
        assertTrue(drawnTexts().contains("Block"));

        assertTrue(tap(app.blockButton()));
        assertTrue(h.sent(C2S.Block.class).isEmpty(), "the first tap only asks");
        assertTrue(drawnTexts().contains("Block?"), drawnTexts().toString());
        assertEquals(ContactsApp.Screen.DETAIL, app.screen());

        assertTrue(tap(app.blockButton()));
        assertEquals(List.of(BEA), h.sent(C2S.Block.class).stream().map(C2S.Block::uuid).toList());
        assertEquals(ContactsApp.Screen.DETAIL, app.screen());
        assertTrue(drawnTexts().contains(ContactsApp.BLOCKED), drawnTexts().toString());
        assertTrue(drawnTexts().contains("Report"));
        assertFalse(drawnTexts().contains("Block?"));

        assertTrue(app.onBack());
        openDetail(CAM_AS_FRIEND());
        assertTrue(drawnTexts().contains("Block"));
        assertFalse(drawnTexts().contains("Block?"));
    }

    private UUID CAM_AS_FRIEND() {
        h.receive(new S2C.Contacts(List.of(new S2C.Contact(CAM, "Cam", ContactState.FRIEND))));
        return CAM;
    }

    @Test void afterBlockingFromTheDetailReportIsStillOfferedOnceTheyAreGone() {
        loginWithContacts();
        openDetail(BEA);
        tap(app.blockButton());
        tap(app.blockButton());
        h.receive(new S2C.Contacts(List.of()));
        h.receive(new S2C.Blocked(List.of(new S2C.Contact(BEA, "Bea", ContactState.FRIEND))));
        drawnTexts();
        assertEquals(ContactsApp.Screen.DETAIL, app.screen());

        assertTrue(tap(app.reportButton()));
        assertEquals(ContactsApp.Screen.REPORT, app.screen());
        tap(app.reportField());
        typeText("abuse");
        assertTrue(tap(app.sendReportButton()));
        assertEquals(BEA, h.sent(C2S.Report.class).getLast().about());
        assertEquals(ContactsApp.Screen.DETAIL, app.screen());
        assertTrue(app.onBack());
        assertEquals(ContactsApp.Screen.LIST, app.screen());
    }

    @Test void blockFromARequestAsksFirst() {
        loginWithContacts();
        assertTrue(drawnTexts().contains("Block"));
        assertTrue(tapRowAt("request:" + ALEX, ContactsApp.BLOCK_X));
        assertTrue(h.sent(C2S.Block.class).isEmpty(), "the first tap only asks");
        assertTrue(drawnTexts().contains("Block?"), drawnTexts().toString());

        tapRowAt("contacts:header", 60);
        assertFalse(drawnTexts().contains("Block?"));
        assertTrue(h.sent(C2S.Block.class).isEmpty());

        tapRowAt("request:" + ALEX, ContactsApp.BLOCK_X);
        assertTrue(tapRowAt("request:" + ALEX, ContactsApp.BLOCK_X));
        assertEquals(List.of(ALEX), h.sent(C2S.Block.class).stream().map(C2S.Block::uuid).toList());
        assertTrue(h.sent(C2S.ContactAccept.class).isEmpty());
        assertTrue(h.sent(C2S.ContactDecline.class).isEmpty());
    }

    @Test void blockFromARequestIsDisabledOffline() {
        loginWithContacts();
        h.transport.drop();
        tapRowAt("request:" + ALEX, ContactsApp.BLOCK_X);
        tapRowAt("request:" + ALEX, ContactsApp.BLOCK_X);
        assertTrue(h.sent(C2S.Block.class).isEmpty());
        assertFalse(drawnTexts().contains("Block?"));
    }

    @Test void requestRowFitsTheScreenWithALongName() {
        h.login();
        h.receive(new S2C.Contacts(List.of(new S2C.Contact(ALEX, "Abcdefghijklmnop", ContactState.INCOMING))));
        assertTrue(ContactsApp.ACCEPT_X - 34 > 16 + 40, "room for a name");
        assertTrue(ContactsApp.BLOCK_X + 35 <= com.elongatedorange.ophone.core.ui.Theme.SCREEN_W);
        assertTrue(drawnTexts().stream().anyMatch(t -> t.startsWith("Abc")), drawnTexts().toString());
    }

    @Test void removeCallsContactsAndReturnsToTheList() {
        loginWithContacts();
        openDetail(BEA);
        assertTrue(tap(app.removeButton()));
        assertEquals(List.of(BEA), h.sent(C2S.ContactRemove.class).stream().map(C2S.ContactRemove::uuid).toList());
        assertEquals(ContactsApp.Screen.LIST, app.screen());
    }

    @Test void messageOpensTheThread() {
        loginWithContacts();
        openDetail(BEA);
        assertTrue(tap(app.messageButton()));
        assertEquals(List.of(BEA), openedThreads);
    }

    @Test void detailOfAnUnnamedContactSaysUnknownPlayer() {
        loginWithContacts();
        openDetail(GONE);
        assertTrue(drawnTexts().contains("Unknown player"), drawnTexts().toString());
    }

    @Test void reportSendsReason() {
        loginWithContacts();
        openDetail(BEA);
        assertTrue(tap(app.reportButton()));
        assertEquals(ContactsApp.Screen.REPORT, app.screen());

        assertTrue(tap(app.sendReportButton()));
        assertTrue(h.sent(C2S.Report.class).isEmpty(), "an empty reason sends nothing");

        assertTrue(tap(app.reportField()));
        typeText("Spam, again & again!");
        assertTrue(tap(app.sendReportButton()));
        List<C2S.Report> reports = h.sent(C2S.Report.class);
        assertEquals(1, reports.size());
        assertEquals(BEA, reports.get(0).about());
        assertEquals("Spam, again & again!", reports.get(0).reason());
        assertEquals(ContactsApp.Screen.DETAIL, app.screen());
        assertTrue(shows(ContactsApp.SENDING), drawnTexts().toString());
        assertFalse(shows(ContactsApp.REPORT_SENT));
        h.receive(new S2C.Ok(reports.get(0).id()));
        assertTrue(shows(ContactsApp.REPORT_SENT), drawnTexts().toString());
        assertFalse(app.reportField().focused());
    }

    @Test void aReportSentFromMessagesDoesNotShowOnAContactsPage() {
        loginWithContacts();
        h.online.messenger().report(ALEX, "sent from a Messages thread");
        h.receive(new S2C.Ok(h.sent(C2S.Report.class).getLast().id()));
        openDetail(BEA);
        assertFalse(shows(ContactsApp.REPORT_SENT), drawnTexts().toString());
        assertFalse(shows(ContactsApp.SENDING));
    }

    @Test void reportThatFailsSaysSo() {
        loginWithContacts();
        openDetail(BEA);
        tap(app.reportButton());
        tap(app.reportField());
        typeText("spam");
        tap(app.sendReportButton());
        h.receive(new S2C.Error(h.sent(C2S.Report.class).getLast().id(), ErrorCode.RATE_LIMITED));
        assertTrue(shows(ContactsApp.REPORT_FAILED), drawnTexts().toString());

        tap(app.reportButton());
        assertTrue(app.onBack());
        assertFalse(shows(ContactsApp.REPORT_FAILED), "the old line is gone");
        tap(app.reportButton());
        tap(app.reportField());
        typeText("spam");
        tap(app.sendReportButton());
        assertTrue(shows(ContactsApp.SENDING));
        h.transport.drop();
        assertTrue(shows(ContactsApp.REPORT_FAILED), drawnTexts().toString());
    }

    @Test void reportReasonStopsAt500() {
        loginWithContacts();
        openDetail(BEA);
        tap(app.reportButton());
        tap(app.reportField());
        typeText("x".repeat(600));
        assertEquals(500, app.reportField().value().length());
    }

    @Test void actionsDisabledWhenOffline() {
        loginWithContacts();
        h.transport.drop();
        assertEquals(OnlineStatus.CONNECTING, h.online.status(), "anything but ONLINE is offline");
        int before = h.sent().size();

        List<String> texts = drawnTexts();
        assertTrue(texts.contains(ContactsApp.OFFLINE), texts.toString());
        assertTrue(texts.contains("Bea"), "the last snapshot is still shown: " + texts);

        tapRowAt("request:" + ALEX, ContactsApp.ACCEPT_X);
        tapRowAt("request:" + ALEX, ContactsApp.DECLINE_X);
        app.onTap(ContactsApp.ADD_X + 10, ContactsApp.ADD_Y + 10);
        assertEquals(ContactsApp.Screen.LIST, app.screen(), "+ is disabled offline");

        openDetail(BEA);
        assertTrue(drawnTexts().contains(ContactsApp.OFFLINE));
        tap(app.removeButton());
        tap(app.blockButton());
        tap(app.blockButton());
        tap(app.reportButton());
        assertEquals(ContactsApp.Screen.DETAIL, app.screen(), "Report is disabled offline");
        assertEquals(before, h.sent().size(), "nothing was sent: " + h.sent());
        assertFalse(drawnTexts().contains("Block?"));
    }

    @Test void goingOfflineOnTheAddScreenDisablesSending() {
        h.login();
        app.onTap(ContactsApp.ADD_X + 10, ContactsApp.ADD_Y + 10);
        tap(app.addField());
        typeText("Pat");
        h.transport.drop();
        tap(app.sendRequestButton());
        assertTrue(h.sent(C2S.ContactRequest.class).isEmpty());
        assertTrue(shows(ContactsApp.OFFLINE), drawnTexts().toString());
        assertFalse(shows(ContactsApp.REQUEST_SENT), drawnTexts().toString());
    }

    @Test void keyCaptureIsTextOnlyWhileFieldFocused() {
        loginWithContacts();
        assertEquals(KeyCapture.NONE, app.keyCapture());
        app.onTap(ContactsApp.ADD_X + 10, ContactsApp.ADD_Y + 10);
        assertEquals(KeyCapture.NONE, app.keyCapture());
        tap(app.addField());
        assertEquals(KeyCapture.TEXT, app.keyCapture());

        app.addField().onTapOutside();
        assertEquals(KeyCapture.NONE, app.keyCapture());
        assertFalse(app.onChar('a'), "characters are not taken while no field is focused");

        tap(app.addField());
        assertTrue(app.onBack(), "back first blurs the field");
        assertEquals(KeyCapture.NONE, app.keyCapture());
        assertEquals(ContactsApp.Screen.ADD, app.screen());

        tap(app.addField());
        assertTrue(app.onBack() && app.onBack());
        assertEquals(ContactsApp.Screen.LIST, app.screen());

        openDetail(BEA);
        tap(app.reportButton());
        tap(app.reportField());
        assertEquals(KeyCapture.TEXT, app.keyCapture());
        assertTrue(app.onTap(ContactsApp.BACK_X, ContactsApp.BACK_Y));
        assertEquals(ContactsApp.Screen.DETAIL, app.screen());
        assertFalse(app.reportField().focused());
        assertEquals(KeyCapture.NONE, app.keyCapture());

        tap(app.reportButton());
        tap(app.reportField());
        h.settings = h.settings.withOnlineConsent(false);
        drawnTexts();
        assertFalse(app.reportField().focused());
        assertEquals(KeyCapture.NONE, app.keyCapture());
        assertEquals(ContactsApp.Screen.LIST, app.screen());
    }

    @Test void closingOrPausingBlursTheField() {
        h.login();
        app.onTap(ContactsApp.ADD_X + 10, ContactsApp.ADD_Y + 10);
        tap(app.addField());
        app.onPause();
        assertFalse(app.addField().focused());

        tap(app.addField());
        app.onClose();
        assertFalse(app.addField().focused());
        app.onOpen(ctx);
        assertEquals(ContactsApp.Screen.LIST, app.screen());
    }

    @Test void backFromDetailReturnsToList() {
        loginWithContacts();
        assertFalse(app.onBack(), "back on the list leaves the app");

        openDetail(BEA);
        assertTrue(drawnTexts().contains("Bea"));
        assertTrue(app.onBack());
        assertEquals(ContactsApp.Screen.LIST, app.screen());

        openDetail(BEA);
        assertTrue(app.onTap(ContactsApp.BACK_X, ContactsApp.BACK_Y), "the on-screen back control");
        assertEquals(ContactsApp.Screen.LIST, app.screen());

        openDetail(BEA);
        tap(app.reportButton());
        assertTrue(app.onBack());
        assertEquals(ContactsApp.Screen.DETAIL, app.screen(), "back from a report goes to its contact");
    }

    private final List<UUID> called = new ArrayList<>();
    private final List<UUID> videoCalled = new ArrayList<>();

    private void withCaller() {
        app.onClose();
        app = new ContactsApp(openedThreads::add, called::add, videoCalled::add);
        app.onOpen(ctx);
    }

    @Test void detailVideoStartsAVideoCallThroughOCall() {
        withCaller();
        loginWithContacts();
        openDetail(BEA);
        assertTrue(drawnTexts().contains("Video"), drawnTexts().toString());
        assertTrue(tap(app.videoButton()));
        assertEquals(List.of(BEA), videoCalled);
        assertTrue(called.isEmpty(), "not a voice call");
    }

    @Test void videoIsGoneOnceBlockedHere() {
        withCaller();
        loginWithContacts();
        openDetail(BEA);
        tap(app.blockButton());
        tap(app.blockButton());
        assertFalse(drawnTexts().contains("Video"), drawnTexts().toString());
        tap(app.videoButton());
        assertTrue(videoCalled.isEmpty());
    }

    @Test void videoIsDisabledOffline() {
        withCaller();
        loginWithContacts();
        openDetail(BEA);
        h.transport.drop();
        assertTrue(tap(app.videoButton()));
        assertTrue(videoCalled.isEmpty());
    }

    @Test void theDefaultVideoCallerStartsAVideoCallAndOpensOCall() {
        loginWithContacts();
        h.engine = new com.elongatedorange.ophone.core.call.FakeMediaEngine();
        openDetail(BEA);
        assertTrue(tap(app.videoButton()));
        C2S.CallStart s = h.sent(C2S.CallStart.class).getLast();
        assertEquals(List.of(BEA), s.to());
        assertTrue(s.video());
        assertEquals(List.of(CallApp.ID), ctx.openedApps);
    }

    @Test void detailCallStartsACallThroughOCall() {
        withCaller();
        loginWithContacts();
        openDetail(BEA);
        assertTrue(drawnTexts().contains("Call"), drawnTexts().toString());
        assertTrue(tap(app.callButton()));
        assertEquals(List.of(BEA), called);
    }

    @Test void callIsDisabledOffline() {
        withCaller();
        loginWithContacts();
        openDetail(BEA);
        h.transport.drop();
        assertTrue(tap(app.callButton()));
        assertTrue(called.isEmpty());
    }

    @Test void callIsGoneOnceBlockedHere() {
        withCaller();
        loginWithContacts();
        openDetail(BEA);
        tap(app.blockButton());
        tap(app.blockButton());
        assertTrue(drawnTexts().contains(ContactsApp.BLOCKED), drawnTexts().toString());
        assertFalse(drawnTexts().contains("Call"), drawnTexts().toString());
        tap(app.callButton());
        assertTrue(called.isEmpty());
    }

    @Test void theDefaultCallerStartsAVoiceCallAndOpensOCall() {
        loginWithContacts();
        h.engine = new com.elongatedorange.ophone.core.call.FakeMediaEngine();
        openDetail(BEA);
        assertTrue(tap(app.callButton()));
        C2S.CallStart s = h.sent(C2S.CallStart.class).getLast();
        assertEquals(List.of(BEA), s.to());
        assertFalse(s.video());
        assertEquals(List.of(CallApp.ID), ctx.openedApps);
    }
}
