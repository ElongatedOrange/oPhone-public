package com.elongatedorange.ophone.core.apps;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.elongatedorange.ophone.core.apps.CallApp.View;
import com.elongatedorange.ophone.core.apps.call.InCallScreen;
import com.elongatedorange.ophone.core.call.CallLogEntry;
import com.elongatedorange.ophone.core.call.Calls;
import com.elongatedorange.ophone.core.call.Calls.Phase;
import com.elongatedorange.ophone.core.call.FakeMediaEngine;
import com.elongatedorange.ophone.core.call.PeerLink;
import com.elongatedorange.ophone.core.input.KeyCapture;
import com.elongatedorange.ophone.core.input.PhoneKey;
import com.elongatedorange.ophone.core.online.OnlineHarness;
import com.elongatedorange.ophone.core.testing.FakePhoneContext;
import com.elongatedorange.ophone.core.testing.RecordingCanvas;
import com.elongatedorange.ophone.core.ui.ImageRef;
import com.elongatedorange.ophone.core.ui.Theme;
import com.elongatedorange.ophone.core.ui.Widget;
import com.elongatedorange.ophone.protocol.AppCategory;
import com.elongatedorange.ophone.protocol.C2S;
import com.elongatedorange.ophone.protocol.ContactState;
import com.elongatedorange.ophone.protocol.EndReason;
import com.elongatedorange.ophone.protocol.ErrorCode;
import com.elongatedorange.ophone.protocol.Limits;
import com.elongatedorange.ophone.protocol.S2C;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

class CallAppTest {
    static final UUID ME = OnlineHarness.ME;
    static final UUID BOB = UUID.fromString("00000000-0000-0000-0000-0000000000b0");
    static final UUID AMY = UUID.fromString("00000000-0000-0000-0000-000000000001");
    static final UUID ZED = UUID.fromString("f0000000-0000-0000-0000-000000000000");
    static final UUID CAT = UUID.fromString("00000000-0000-0000-0000-0000000000c0");

    @TempDir Path dir;
    FakePhoneContext ctx;
    OnlineHarness h;
    FakeMediaEngine engine;
    final TestClock clock = new TestClock();
    final List<String> opened = new ArrayList<>();
    CallApp app;

    final class TestClock extends Clock {
        @Override public ZoneId getZone() { return ZoneOffset.UTC; }

        @Override public Clock withZone(ZoneId zone) { return this; }

        @Override public Instant instant() { return Instant.ofEpochMilli(h.nowMillis); }
    }

    @BeforeEach
    void setUp() {
        ctx = new FakePhoneContext(dir);
        h = new OnlineHarness(dir.resolve("online"));
        engine = new FakeMediaEngine();
        h.engine = engine;
        ctx.online = h.online;
        app = new CallApp(clock, opened::add);
        app.onOpen(ctx);
    }

    @AfterEach
    void tearDown() {
        app.onClose();
    }

    private Calls calls() {
        return h.online.calls();
    }

    private void loginWithFriends() {
        h.login();
        h.receive(new S2C.Contacts(List.of(
                new S2C.Contact(BOB, "Bob", ContactState.FRIEND),
                new S2C.Contact(AMY, "Amy", ContactState.FRIEND),
                new S2C.Contact(ZED, "Zed", ContactState.FRIEND),
                new S2C.Contact(CAT, "Cat", ContactState.FRIEND))));
    }

    private static S2C.CallMember m(UUID u, String name) {
        return new S2C.CallMember(u, name, true, false, true);
    }

    private static List<S2C.CallMember> fillers(int n) {
        List<S2C.CallMember> out = new ArrayList<>();
        for (int i = 0; i < n; i++) out.add(m(new UUID(0x77L, i + 1), "P" + i));
        return out;
    }

    private static List<S2C.CallMember> with(List<S2C.CallMember> rest, S2C.CallMember... first) {
        List<S2C.CallMember> out = new ArrayList<>(List.of(first));
        out.addAll(rest);
        return out;
    }

    private void state(List<S2C.CallMember> members, List<UUID> ringing) {
        h.receive(new S2C.CallState("c1", false, members, ringing, 1_000L, 3600));
    }

    private void relay() {
        h.receive(new S2C.CallRelay("c1", List.of("turn:relay.example:3478"), "user", "secret", 3900));
    }

    private void dial(UUID... peers) {
        assertTrue(calls().start(List.of(peers), false));
        h.receive(new S2C.CallStarted(h.sent(C2S.CallStart.class).getLast().id(), "c1"));
        relay();
        state(List.of(m(ME, "Me")), List.of(peers));
    }

    private void activeWithBob() {
        dial(BOB);
        state(List.of(m(ME, "Me"), m(BOB, "Bob")), List.of());
        engine.link(BOB).state(PeerLink.State.CONNECTED);
        assertEquals(Phase.ACTIVE, calls().phase());
    }

    private void finishEnded() {
        h.tick(2 * 20 + 1);
        assertEquals(Phase.IDLE, calls().phase());
    }

    private void twoLogEntries() {
        h.receive(new S2C.CallIncoming("c0", BOB, false, List.of(m(BOB, "Bob"))));
        h.receive(new S2C.CallEnded("c0", EndReason.NO_ANSWER));
        finishEnded();
        h.nowMillis += 60_000;
        activeWithBob();
        h.nowMillis += 65_000;
        calls().hangUp();
        finishEnded();
        assertEquals(2, calls().recents().size());
    }

    private List<String> drawnTexts() {
        List<String> texts = new ArrayList<>();
        for (String call : draw()) {
            if (!call.startsWith("text(")) continue;
            String inner = call.substring(5, call.length() - 1);
            for (int i = 0; i < 6; i++) inner = inner.substring(0, inner.lastIndexOf(", "));
            texts.add(inner);
        }
        return texts;
    }

    private List<String> draw() {
        RecordingCanvas c = new RecordingCanvas();
        app.draw(c, 0f);
        return c.calls();
    }

    private boolean shows(String text) {
        return String.join(" | ", drawnTexts()).contains(text);
    }

    private int colourOf(String text) {
        for (String call : draw()) {
            if (call.startsWith("text(" + text + ", ")) {
                String[] parts = call.substring(5, call.length() - 1).split(", ");
                return Integer.parseInt(parts[parts.length - 2]);
            }
        }
        return 0;
    }

    private boolean tap(Widget w) {
        draw();
        assertNotNull(w);
        return app.onTap(w.x + w.w / 2, w.y + w.h / 2);
    }

    private Widget recentRow(int i) {
        draw();
        return app.recentsScreen().row(i);
    }

    private Widget pickRow(UUID who) {
        draw();
        return app.pickScreen().row(who);
    }

    private void typeText(String s) {
        for (char ch : s.toCharArray()) app.onChar(ch);
    }

    @Test void idTitleIconAndCategory() {
        assertEquals("ocall", app.id());
        assertEquals("ocall", CallApp.ID);
        assertEquals("oCall", app.title());
        assertEquals(new ImageRef.Builtin("app/ocall"), app.icon());
        assertEquals(AppCategory.CALL, app.category());
    }

    @Test void offlineShowsOneLineInsteadOfTheList() {
        assertEquals(View.RECENTS, app.view());
        assertTrue(shows("You're offline."), drawnTexts().toString());
        app.onTap(recentsAddX(), recentsAddY());
        assertEquals(View.RECENTS, app.view(), "no new call offline");
    }

    @Test void onlineFeaturesOffShowsTheOfflineLineToo() {
        loginWithFriends();
        twoLogEntries();
        h.settings = h.settings.withOnlineConsent(false);
        List<String> texts = drawnTexts();
        assertTrue(texts.contains("You're offline."), texts.toString());
        assertFalse(texts.contains("Bob"), "no list behind the line: " + texts);
    }

    private static float recentsAddX() {
        return com.elongatedorange.ophone.core.apps.call.RecentsScreen.ADD_X + 10;
    }

    private static float recentsAddY() {
        return com.elongatedorange.ophone.core.apps.call.RecentsScreen.ADD_Y + 10;
    }

    @Test void emptyRecentsSaySo() {
        loginWithFriends();
        assertTrue(shows("No recent calls"), drawnTexts().toString());
    }

    @Test void recentsListNamesDirectionMissedTimeAndDuration() {
        loginWithFriends();
        twoLogEntries();
        List<String> texts = drawnTexts();
        assertEquals(2, texts.stream().filter("Bob"::equals).count(), texts.toString());
        assertTrue(texts.contains("Missed"), texts.toString());
        assertEquals(Theme.DANGER, colourOf("Missed"), "Missed is red");
        assertTrue(texts.contains("Outgoing · 1:05"), texts.toString());
        assertTrue(texts.contains("↙"), "incoming arrow: " + texts);
        assertTrue(texts.contains("↗"), "outgoing arrow: " + texts);
        assertTrue(texts.contains("00:16"), texts.toString());
        assertTrue(texts.contains("00:17"), texts.toString());
    }

    @Test void olderCallsShowTheirDate() {
        loginWithFriends();
        twoLogEntries();
        h.nowMillis += 3L * 24 * 3600 * 1000;
        assertTrue(drawnTexts().contains("1 Jan"), drawnTexts().toString());
    }

    @Test void groupEntriesListEveryName() {
        loginWithFriends();
        dial(BOB, AMY);
        calls().hangUp();
        finishEnded();
        assertTrue(drawnTexts().contains("Bob, Amy"), drawnTexts().toString());
    }

    @Test void tappingARowCallsThatContactAgainByVoice() {
        loginWithFriends();
        twoLogEntries();
        int before = h.sent(C2S.CallStart.class).size();
        assertTrue(tap(recentRow(0)));
        C2S.CallStart s = h.sent(C2S.CallStart.class).getLast();
        assertEquals(before + 1, h.sent(C2S.CallStart.class).size());
        assertEquals(List.of(BOB), s.to());
        assertFalse(s.video());
        assertEquals(Phase.OUTGOING, calls().phase());
        assertEquals(View.RING, app.view());
    }

    @Test void aFormerContactInAnEntryIsNotCalled() {
        loginWithFriends();
        twoLogEntries();
        h.receive(new S2C.Contacts(List.of(new S2C.Contact(AMY, "Amy", ContactState.FRIEND))));
        int before = h.sent(C2S.CallStart.class).size();
        tap(recentRow(0));
        assertEquals(before, h.sent(C2S.CallStart.class).size(), "only contacts can be called");
        assertEquals(View.RECENTS, app.view());
    }

    @Test void aGroupEntryCallsBackOnlyThoseStillContacts() {
        loginWithFriends();
        dial(BOB, AMY);
        calls().hangUp();
        finishEnded();
        h.receive(new S2C.Contacts(List.of(new S2C.Contact(AMY, "Amy", ContactState.FRIEND),
                new S2C.Contact(ZED, "Zed", ContactState.FRIEND))));
        int before = h.sent(C2S.CallStart.class).size();
        assertTrue(tap(recentRow(0)));
        assertEquals(before + 1, h.sent(C2S.CallStart.class).size());
        assertEquals(List.of(AMY), h.sent(C2S.CallStart.class).getLast().to(), "Bob is no longer a contact");
    }

    @Test void aGroupEntryWithNoContactsLeftCallsNobody() {
        loginWithFriends();
        dial(BOB, AMY);
        calls().hangUp();
        finishEnded();
        h.receive(new S2C.Contacts(List.of(new S2C.Contact(ZED, "Zed", ContactState.FRIEND))));
        int before = h.sent(C2S.CallStart.class).size();
        tap(recentRow(0));
        assertEquals(before, h.sent(C2S.CallStart.class).size());
        assertEquals(View.RECENTS, app.view());
    }

    @Test void plusOpensPick() {
        loginWithFriends();
        draw();
        assertTrue(app.onTap(recentsAddX(), recentsAddY()));
        assertEquals(View.PICK, app.view());
        assertTrue(app.onBack());
        assertEquals(View.RECENTS, app.view());
    }

    private void openReport() {
        loginWithFriends();
        twoLogEntries();
        draw();
        Widget row = recentRow(0);
        assertTrue(app.onTap(Theme.SCREEN_W - 20, row.y + row.h / 2), "the row's menu control");
        Widget item = app.recentsScreen().menuItem(0);
        assertNotNull(item, "the menu offers Report");
        assertTrue(shows("Report Bob"), drawnTexts().toString());
        assertTrue(tap(item));
        assertEquals(View.REPORT, app.view());
    }

    @Test void reportSendsReportCallWithThatEntrysTimeAndDuration() {
        openReport();
        CallLogEntry entry = calls().recents().getFirst();
        assertTrue(tap(app.recentsScreen().reportField()));
        assertEquals(KeyCapture.TEXT, app.keyCapture());
        typeText("shouted at me");
        assertTrue(tap(app.recentsScreen().sendReportButton()));
        C2S.ReportCall r = h.sent(C2S.ReportCall.class).getLast();
        assertEquals(BOB, r.about());
        assertEquals("shouted at me", r.reason());
        assertEquals(entry.at(), r.startedAt());
        assertEquals(65, r.durationSeconds());
        assertFalse(r.video());
        assertTrue(shows("Report sent."), drawnTexts().toString());
    }

    @Test void reportLineIsTheSameWhateverTheServerSays() {
        openReport();
        tap(app.recentsScreen().reportField());
        typeText("abuse");
        tap(app.recentsScreen().sendReportButton());
        int id = h.sent(C2S.ReportCall.class).getLast().id();
        h.receive(new S2C.Error(id, ErrorCode.BAD_REQUEST));
        assertTrue(shows("Report sent."), drawnTexts().toString());
        assertFalse(shows("Couldn't"), drawnTexts().toString());
    }

    @Test void reportReasonIsLimitedLikeMessageReports() {
        openReport();
        tap(app.recentsScreen().reportField());
        typeText("x".repeat(Limits.REPORT_REASON_MAX + 50));
        assertEquals(ContactsApp.REASON_MAX, app.recentsScreen().reportField().value().length());
        app.onKey(PhoneKey.ENTER, true);
        assertEquals(Limits.REPORT_REASON_MAX, h.sent(C2S.ReportCall.class).getLast().reason().length());
    }

    @Test void aBlankReasonSendsNothingAndBackLeavesTheReport() {
        openReport();
        tap(app.recentsScreen().sendReportButton());
        assertTrue(h.sent(C2S.ReportCall.class).isEmpty());
        assertFalse(shows("Report sent."));
        assertTrue(app.onBack());
        assertEquals(View.RECENTS, app.view());
    }

    @Test void aTapOutsideTheMenuClosesIt() {
        loginWithFriends();
        twoLogEntries();
        draw();
        Widget row = recentRow(0);
        app.onTap(Theme.SCREEN_W - 20, row.y + row.h / 2);
        assertTrue(shows("Report Bob"));
        int before = h.sent(C2S.CallStart.class).size();
        assertTrue(app.onTap(20, 760));
        assertFalse(shows("Report Bob"));
        assertEquals(before, h.sent(C2S.CallStart.class).size(), "closing the menu calls nobody");
    }

    private void openPick() {
        loginWithFriends();
        draw();
        app.onTap(recentsAddX(), recentsAddY());
        assertEquals(View.PICK, app.view());
    }

    @Test void pickListsFriendsWithCheckboxesAndAllowsAGroup() {
        openPick();
        List<String> texts = drawnTexts();
        for (String n : List.of("Bob", "Amy", "Zed", "Cat")) assertTrue(texts.contains(n), texts.toString());
        tap(pickRow(BOB));
        tap(pickRow(AMY));
        tap(pickRow(ZED));
        tap(pickRow(CAT));
        assertEquals(List.of(BOB, AMY, ZED, CAT), app.pickScreen().ticked(), "four others fit");
        tap(pickRow(AMY));
        assertEquals(List.of(BOB, ZED, CAT), app.pickScreen().ticked(), "a second tap unticks");
    }

    @Test void voiceCallsEveryTickedFriend() {
        openPick();
        tap(pickRow(CAT));
        tap(pickRow(BOB));
        assertTrue(tap(app.pickScreen().voiceButton()));
        C2S.CallStart s = h.sent(C2S.CallStart.class).getLast();
        assertEquals(List.of(CAT, BOB), s.to());
        assertFalse(s.video());
        assertEquals(View.RING, app.view());
        assertTrue(shows("Cat, Bob"), drawnTexts().toString());
    }

    @Test void voiceAndVideoDoNothingWithNobodyTicked() {
        openPick();
        tap(app.pickScreen().voiceButton());
        tap(app.pickScreen().videoButton());
        assertTrue(h.sent(C2S.CallStart.class).isEmpty());
        assertEquals(Theme.TEXT_DIM, colourOf("Video"), "Video is drawn disabled");
        assertEquals(View.PICK, app.view());
    }

    @Test void videoCallsEveryTickedFriendWithVideo() {
        openPick();
        tap(pickRow(BOB));
        tap(pickRow(AMY));
        assertEquals(Theme.TEXT, colourOf("Video"), "Video is enabled");
        assertTrue(tap(app.pickScreen().videoButton()));
        C2S.CallStart s = h.sent(C2S.CallStart.class).getLast();
        assertEquals(List.of(BOB, AMY), s.to());
        assertTrue(s.video());
        assertEquals(View.RING, app.view());
    }

    @Test void noEngineShowsItsLineInsteadOfTheList() {
        loginWithFriends();
        twoLogEntries();
        h.engine = null;
        tap(recentRow(0));
        assertEquals(Phase.IDLE, calls().phase());
        List<String> texts = drawnTexts();
        assertTrue(texts.contains("Calls aren't available on this device."), texts.toString());
        assertFalse(texts.contains("Bob"), texts.toString());
        assertTrue(app.onTap(180, 400), "a tap puts the list back");
        assertTrue(drawnTexts().contains("Bob"));
    }

    @Test void networkBusyFromTheServerShowsItsLine() {
        openPick();
        tap(pickRow(BOB));
        tap(app.pickScreen().voiceButton());
        h.receive(new S2C.Error(h.sent(C2S.CallStart.class).getLast().id(), ErrorCode.UNAVAILABLE));
        assertEquals(Phase.IDLE, calls().phase());
        assertEquals(View.RECENTS, app.view());
        assertTrue(shows("Network busy. Try again later."), drawnTexts().toString());
    }

    @Test void aCallStartedBeforeTheAppWasClosedLeavesNoProblemWhenItIsReopened() {
        openPick();
        tap(pickRow(BOB));
        tap(app.pickScreen().voiceButton());
        assertEquals(Phase.OUTGOING, calls().phase());
        app.onClose();
        h.receive(new S2C.Error(h.sent(C2S.CallStart.class).getLast().id(), ErrorCode.UNAVAILABLE));
        assertEquals(Phase.IDLE, calls().phase());
        app.onOpen(ctx);
        assertFalse(shows("Network busy. Try again later."), "closing the app forgot the start: " + drawnTexts());
        assertTrue(drawnTexts().contains("oCall"));
    }

    @Test void recentsSaysWhenThereIsNoMicrophoneAndStillListsAndCalls() {
        loginWithFriends();
        twoLogEntries();
        assertFalse(shows("No microphone found."));
        engine.microphoneList = List.of();
        h.tick(2 * 20);
        List<String> texts = drawnTexts();
        assertTrue(texts.contains("No microphone found."), texts.toString());
        assertTrue(texts.contains("Bob"), "the history is still there: " + texts);
        Widget row = recentRow(0);
        assertTrue(app.onTap(row.x + 40, row.y + row.h / 2), "a row under the line still calls");
        assertEquals(Phase.OUTGOING, calls().phase());
    }

    @Test void theNoMicrophoneLineDoesNotCoverTheFirstRow() {
        loginWithFriends();
        twoLogEntries();
        engine.microphoneList = List.of();
        h.tick(2 * 20);
        float lineBottom = 0;
        for (String call : draw()) {
            if (!call.startsWith("text(No microphone found., ")) continue;
            String[] p = call.substring(5, call.length() - 1).split(", ");
            lineBottom = Float.parseFloat(p[p.length - 5]) + Float.parseFloat(p[p.length - 4]);
        }
        assertTrue(lineBottom > 0, "drawn");
        assertTrue(recentRow(0).y >= lineBottom, recentRow(0).y + " under " + lineBottom);
    }

    @Test void aProblemIsForgottenWhenTheAppIsReopened() {
        loginWithFriends();
        twoLogEntries();
        h.engine = null;
        tap(recentRow(0));
        app.onClose();
        app.onOpen(ctx);
        assertTrue(drawnTexts().contains("Bob"), drawnTexts().toString());
    }

    @Test void callFromElsewhereOpensTheAppAndShowsItsProblem() {
        loginWithFriends();
        app.onClose();
        h.engine = null;
        app.call(h.online, List.of(BOB));
        assertEquals(List.of(CallApp.ID), opened);
        app.onOpen(ctx);
        assertTrue(shows("Calls aren't available on this device."), drawnTexts().toString());
    }

    @Test void callFromElsewhereStartsAVoiceCall() {
        loginWithFriends();
        app.call(h.online, List.of(BOB));
        assertEquals(List.of(BOB), h.sent(C2S.CallStart.class).getLast().to());
        assertEquals(View.RING, app.view());
    }

    @Test void outgoingShowsNamesCallingAndCancelHangsUp() {
        loginWithFriends();
        dial(BOB, AMY);
        List<String> texts = drawnTexts();
        assertTrue(texts.contains("Bob, Amy"), texts.toString());
        assertTrue(texts.contains("Calling…"), texts.toString());
        assertTrue(tap(app.ringScreen().cancelButton()));
        assertEquals(new C2S.CallLeave("c1"), h.sent(C2S.CallLeave.class).getLast());
        assertEquals(Phase.ENDED, calls().phase());
        assertTrue(shows("Call ended"), drawnTexts().toString());
    }

    @Test void incomingShowsTheCallerAndAcceptAnswers() {
        loginWithFriends();
        h.receive(new S2C.CallIncoming("c1", BOB, false, List.of(m(BOB, "Bob"))));
        assertEquals(View.RING, app.view());
        List<String> texts = drawnTexts();
        assertTrue(texts.contains("Bob"), texts.toString());
        assertTrue(texts.contains("Incoming call"), "a plain ring keeps its wording: " + texts);
        assertFalse(shows("invites you"), texts.toString());
        assertFalse(texts.contains("In this call:"), texts.toString());
        assertTrue(tap(app.ringScreen().acceptButton()));
        assertEquals(new C2S.CallAnswer("c1", true), h.sent(C2S.CallAnswer.class).getLast());
        assertEquals(Phase.CONNECTING, calls().phase());
        assertEquals(View.IN_CALL, app.view());
    }

    @Test void anIncomingVideoCallSaysVideoCall() {
        loginWithFriends();
        h.receive(new S2C.CallIncoming("c1", BOB, true, List.of(m(BOB, "Bob"))));
        assertTrue(drawnTexts().contains("Video call"), drawnTexts().toString());
        assertFalse(drawnTexts().contains("Incoming call"), drawnTexts().toString());
    }

    @Test void anIncomingVideoCallSaysMyCameraStartsOff() {
        loginWithFriends();
        h.receive(new S2C.CallIncoming("c1", BOB, true, List.of(m(BOB, "Bob"))));
        assertTrue(drawnTexts().contains("Your camera starts off."), drawnTexts().toString());
        h.receive(new S2C.CallEnded("c1", EndReason.NO_ANSWER));
        finishEnded();
        h.receive(new S2C.CallIncoming("c2", BOB, false, List.of(m(BOB, "Bob"))));
        assertFalse(drawnTexts().contains("Your camera starts off."), drawnTexts().toString());
    }

    @Test void anIncomingVoiceCallSaysIncomingCall() {
        loginWithFriends();
        h.receive(new S2C.CallIncoming("c1", BOB, false, List.of(m(BOB, "Bob"))));
        assertTrue(drawnTexts().contains("Incoming call"), drawnTexts().toString());
        assertFalse(drawnTexts().contains("Video call"), drawnTexts().toString());
    }

    @Test void declineDeclines() {
        loginWithFriends();
        h.receive(new S2C.CallIncoming("c1", BOB, false, List.of(m(BOB, "Bob"))));
        assertTrue(tap(app.ringScreen().declineButton()));
        assertEquals(new C2S.CallAnswer("c1", false), h.sent(C2S.CallAnswer.class).getLast());
        assertEquals(Phase.IDLE, calls().phase());
    }

    @Test void anInvitationIntoAGroupNamesTheInviterAndListsEveryMember() {
        loginWithFriends();
        h.receive(new S2C.CallIncoming("c1", AMY, false, List.of(m(BOB, "Bob"), m(ZED, "Zed"), m(AMY, "Amy"))));
        List<String> texts = drawnTexts();
        assertTrue(texts.contains("Amy invites you to a call"), texts.toString());
        int list = texts.indexOf("In this call:");
        assertTrue(list >= 0, texts.toString());
        assertEquals(List.of("Bob", "Zed", "Amy"), texts.subList(list + 1, list + 4), "every member: " + texts);
        assertFalse(shows("not in your contacts"), "all of them are contacts: " + texts);
        assertFalse(texts.contains("Incoming call"), texts.toString());
    }

    @Test void anInvitationMarksMembersWhoAreNotInMyContacts() {
        loginWithFriends();
        UUID eve = UUID.fromString("00000000-0000-0000-0000-0000000000e0");
        h.receive(new S2C.CallIncoming("c1", AMY, true,
                List.of(m(AMY, "Amy"), m(eve, "Eve"), m(BOB, "Bob"))));
        List<String> texts = drawnTexts();
        assertTrue(texts.contains("Amy invites you to a call"), texts.toString());
        int list = texts.indexOf("In this call:");
        assertEquals(List.of("Amy", "Eve", "not in your contacts", "Bob"), texts.subList(list + 1, list + 5),
                texts.toString());
        assertEquals(1, texts.stream().filter("not in your contacts"::equals).count());
        assertTrue(texts.contains("Your camera starts off."), "a video invitation still says so: " + texts);
    }

    @Test void anInvitationListsTheOthersInvitedDimmedUnderThoseInTheCall() {
        loginWithFriends();
        UUID eve = UUID.fromString("00000000-0000-0000-0000-0000000000e0");
        h.receive(new S2C.CallIncoming("c1", AMY, false, List.of(m(AMY, "Amy"), m(BOB, "Bob")),
                List.of(new S2C.CallInvitee(eve, "Eve"))));
        List<String> texts = drawnTexts();
        assertTrue(texts.contains("Amy invites you to a call"), texts.toString());
        int in = texts.indexOf("In this call:");
        assertEquals(List.of("Amy", "Bob", "Also invited:", "Eve", "not in your contacts"),
                texts.subList(in + 1, in + 6), texts.toString());
        assertEquals(Theme.TEXT_DIM, colourOf("Eve"), "the invited are dimmed");
        assertEquals(Theme.TEXT, colourOf("Bob"));
        assertEquals(1, texts.stream().filter("not in your contacts"::equals).count());
    }

    @Test void aCallWithOnlyTheCallerInItButOthersInvitedIsShownAsAnInvitation() {
        loginWithFriends();
        h.receive(new S2C.CallIncoming("c1", AMY, false, List.of(m(AMY, "Amy")),
                List.of(new S2C.CallInvitee(BOB, "Robert"), new S2C.CallInvitee(ZED, "Zed"))));
        List<String> texts = drawnTexts();
        assertTrue(texts.contains("Amy invites you to a call"), texts.toString());
        assertFalse(texts.contains("Incoming call"), texts.toString());
        int in = texts.indexOf("In this call:");
        assertEquals(List.of("Amy", "Also invited:", "Bob", "Zed"), texts.subList(in + 1, in + 5),
                "contacts by the name I know them by: " + texts);
        assertFalse(shows("not in your contacts"), texts.toString());
        assertFalse(shows("Unknown player"), texts.toString());
    }

    @Test void theInvitationFollowsTheServersRepeatsOfTheRing() {
        loginWithFriends();
        h.receive(new S2C.CallIncoming("c1", AMY, false, List.of(m(AMY, "Amy")),
                List.of(new S2C.CallInvitee(BOB, "Bob"))));
        assertTrue(drawnTexts().contains("Also invited:"));
        h.receive(new S2C.CallIncoming("c1", AMY, false, List.of(m(AMY, "Amy"), m(BOB, "Bob")), List.of()));
        List<String> texts = drawnTexts();
        assertFalse(texts.contains("Also invited:"), "Bob answered: " + texts);
        int in = texts.indexOf("In this call:");
        assertEquals(List.of("Amy", "Bob"), texts.subList(in + 1, in + 3), texts.toString());
        h.receive(new S2C.CallIncoming("c1", AMY, false, List.of(m(AMY, "Amy")), List.of()));
        texts = drawnTexts();
        assertTrue(texts.contains("Incoming call"), "Bob left again, a plain ring: " + texts);
        assertFalse(texts.contains("In this call:"), texts.toString());
        assertEquals(View.RING, app.view());
    }

    @Test void theFullestInvitationFitsAboveTheButtons() {
        loginWithFriends();
        UUID eve = UUID.fromString("00000000-0000-0000-0000-0000000000e0");
        UUID dan = UUID.fromString("00000000-0000-0000-0000-0000000000d0");
        h.receive(new S2C.CallIncoming("c1", AMY, true, List.of(m(AMY, "Amy")),
                List.of(new S2C.CallInvitee(eve, "Eve"), new S2C.CallInvitee(dan, "Dan"))));
        float lowest = 0;
        for (String call : draw()) {
            if (!call.startsWith("text(not in your contacts, ")) continue;
            String[] p = call.substring(5, call.length() - 1).split(", ");
            lowest = Math.max(lowest, Float.parseFloat(p[p.length - 5]) + Float.parseFloat(p[p.length - 4]));
        }
        assertTrue(lowest > 0 && lowest < 540, "above the problem line and the buttons: " + lowest);
    }

    @Test void aLongInviterNameStillShowsTheWholeInvitation() {
        loginWithFriends();
        String longName = "Abcdefghijklmnop";
        h.receive(new S2C.Contacts(List.of(new S2C.Contact(AMY, longName, ContactState.FRIEND),
                new S2C.Contact(BOB, "Bob", ContactState.FRIEND))));
        h.receive(new S2C.CallIncoming("c1", AMY, false, List.of(m(AMY, longName), m(BOB, "Bob"))));
        List<String> texts = drawnTexts();
        assertTrue(texts.contains(longName + " invites you to a call")
                || texts.containsAll(List.of(longName, "invites you to a call")), texts.toString());
        assertFalse(String.join("|", texts).contains("…"), "nothing cut: " + texts);
    }

    @Test void acceptWithoutAnEngineSaysSoAndKeepsRinging() {
        loginWithFriends();
        h.receive(new S2C.CallIncoming("c1", BOB, false, List.of(m(BOB, "Bob"))));
        h.engine = null;
        tap(app.ringScreen().acceptButton());
        assertEquals(Phase.INCOMING, calls().phase());
        assertTrue(shows("Calls aren't available on this device."), drawnTexts().toString());
    }

    @Test void anIncomingCallReplacesWhateverWasOnScreen() {
        openPick();
        h.receive(new S2C.CallIncoming("c1", BOB, false, List.of(m(BOB, "Bob"))));
        assertEquals(View.RING, app.view());
    }

    @Test void inCallShowsNamesElapsedTimeAndAFigurePerParticipant() {
        loginWithFriends();
        activeWithBob();
        h.nowMillis += 65_000;
        List<String> calls = draw();
        assertEquals(View.IN_CALL, app.view());
        assertTrue(drawnTexts().contains("Bob"), drawnTexts().toString());
        assertTrue(drawnTexts().contains("1:05"), drawnTexts().toString());
        assertEquals(1, calls.stream().filter(c -> c.startsWith("playerFigure(")).count());
        state(List.of(m(ME, "Me"), m(BOB, "Bob"), m(AMY, "Amy")), List.of());
        assertEquals(3, draw().stream().filter(c -> c.startsWith("playerFigure(")).count(), "a tile each, me too");
        assertTrue(drawnTexts().containsAll(List.of("Bob", "Amy", "You", "1:05")), drawnTexts().toString());
    }

    @Test void connectingSaysSo() {
        loginWithFriends();
        dial(BOB);
        state(List.of(m(ME, "Me"), m(BOB, "Bob")), List.of());
        assertEquals(Phase.CONNECTING, calls().phase());
        assertTrue(shows("Connecting…"), drawnTexts().toString());
    }

    @Test void participantsShowMutedAndReconnectingMarks() {
        loginWithFriends();
        activeWithBob();
        assertFalse(shows("Muted"));
        assertFalse(shows("Reconnecting…"));
        state(List.of(m(ME, "Me"), new S2C.CallMember(BOB, "Bob", false, false, false)), List.of());
        assertTrue(shows("Muted"), drawnTexts().toString());
        assertTrue(shows("Reconnecting…"), drawnTexts().toString());
    }

    @Test void muteFollowsCalls() {
        loginWithFriends();
        activeWithBob();
        assertTrue(tap(app.inCallScreen().muteButton()));
        assertTrue(calls().muted());
        assertTrue(engine.micMuted);
        draw();
        assertTrue(app.inCallScreen().shownMuted());
        tap(app.inCallScreen().muteButton());
        assertFalse(calls().muted());
        calls().setMuted(true);
        draw();
        assertTrue(app.inCallScreen().shownMuted(), "the screen shows what Calls says");
    }

    @Test void endHangsUp() {
        loginWithFriends();
        activeWithBob();
        assertTrue(tap(app.inCallScreen().endButton()));
        assertEquals(new C2S.CallLeave("c1"), h.sent(C2S.CallLeave.class).getLast());
        assertEquals(Phase.ENDED, calls().phase());
    }

    @Test void backFromTheCallGoesHomeWithoutHangingUp() {
        loginWithFriends();
        activeWithBob();
        assertFalse(app.onBack(), "back leaves the app");
        assertEquals(Phase.ACTIVE, calls().phase());
        assertTrue(h.sent(C2S.CallLeave.class).isEmpty());
    }

    @Test void backWhileRingingLeavesTheRingAlone() {
        loginWithFriends();
        h.receive(new S2C.CallIncoming("c1", BOB, false, List.of(m(BOB, "Bob"))));
        assertFalse(app.onBack());
        assertEquals(Phase.INCOMING, calls().phase());
    }

    @Test void addOpensPickWithOnlyNonMembersAndKeepsTheTotalAtTheLimit() {
        loginWithFriends();
        activeWithBob();
        state(with(fillers(Limits.CALL_MAX_MEMBERS - 4), m(ME, "Me"), m(BOB, "Bob")), List.of());
        assertTrue(tap(app.inCallScreen().addButton()));
        assertEquals(View.PICK, app.view());
        List<String> texts = drawnTexts();
        assertFalse(texts.contains("Bob"), "Bob is already in the call: " + texts);
        assertNotNull(pickRow(AMY));
        tap(pickRow(AMY));
        tap(pickRow(ZED));
        tap(pickRow(CAT));
        assertEquals(List.of(AMY, ZED), app.pickScreen().ticked(), "two more fill it");
        assertTrue(tap(app.pickScreen().addButton()));
        assertEquals(List.of(AMY, ZED), h.sent(C2S.CallInvite.class).stream().map(C2S.CallInvite::who).toList());
        assertEquals(View.IN_CALL, app.view());
    }

    @Test void addCountsPlayersStillRinging() {
        loginWithFriends();
        dial(BOB, AMY);
        state(with(fillers(Limits.CALL_MAX_MEMBERS - 4), m(ME, "Me"), m(BOB, "Bob")), List.of(AMY));
        tap(app.inCallScreen().addButton());
        assertEquals(View.PICK, app.view());
        assertFalse(drawnTexts().contains("Amy"), "Amy is being rung");
        tap(pickRow(ZED));
        tap(pickRow(CAT));
        assertEquals(List.of(ZED), app.pickScreen().ticked());
        assertTrue(app.onBack());
        assertEquals(View.IN_CALL, app.view());
    }

    @Test void addingFollowsPeopleWhoJoinWhileChoosing() {
        loginWithFriends();
        activeWithBob();
        List<S2C.CallMember> others = fillers(Limits.CALL_MAX_MEMBERS - 4);
        state(with(others, m(ME, "Me"), m(BOB, "Bob")), List.of());
        tap(app.inCallScreen().addButton());
        tap(pickRow(AMY));
        tap(pickRow(ZED));
        assertEquals(List.of(AMY, ZED), app.pickScreen().ticked());
        state(with(others, m(ME, "Me"), m(BOB, "Bob"), m(AMY, "Amy")), List.of());
        draw();
        assertNull(app.pickScreen().row(AMY), "Amy is in the call now");
        assertEquals(List.of(ZED), app.pickScreen().ticked());
        assertTrue(drawnTexts().contains("Choose 1 contact"), drawnTexts().toString());
        state(with(others, m(ME, "Me"), m(BOB, "Bob"), m(AMY, "Amy"), m(CAT, "Cat")), List.of());
        draw();
        assertEquals(List.of(), app.pickScreen().ticked(), "no room left");
        tap(app.pickScreen().addButton());
        assertTrue(h.sent(C2S.CallInvite.class).isEmpty());
    }

    @Test void addIsHiddenWhenTheCallIsFull() {
        loginWithFriends();
        activeWithBob();
        assertTrue(drawnTexts().contains("Add"));
        state(with(fillers(Limits.CALL_MAX_MEMBERS - 4), m(ME, "Me"), m(BOB, "Bob"), m(AMY, "Amy"), m(ZED, "Zed")),
                List.of());
        assertFalse(drawnTexts().contains("Add"), drawnTexts().toString());
        Widget add = app.inCallScreen().addButton();
        app.onTap(add.x + add.w / 2, add.y + add.h / 2);
        assertEquals(View.IN_CALL, app.view());
        assertTrue(drawnTexts().containsAll(List.of("Mute", "Camera", "Flip", "End")), drawnTexts().toString());
    }

    @Test void addIsHiddenWhenPlayersStillRingingFillTheCall() {
        loginWithFriends();
        dial(BOB, AMY, ZED);
        List<S2C.CallMember> members = with(fillers(Limits.CALL_MAX_MEMBERS - 4), m(ME, "Me"), m(BOB, "Bob"));
        state(members, List.of(AMY, ZED));
        assertFalse(drawnTexts().contains("Add"), drawnTexts().toString());
        state(members, List.of(AMY));
        assertTrue(drawnTexts().contains("Add"), drawnTexts().toString());
    }

    @Test void fiveMinuteWarningIsShown() {
        loginWithFriends();
        activeWithBob();
        assertFalse(shows("minutes left"));
        h.receive(new S2C.CallEnding("c1", 300));
        assertTrue(shows("5 minutes left"), drawnTexts().toString());
    }

    @ParameterizedTest
    @EnumSource(EndReason.class)
    void endedShowsOneLineForTheReason(EndReason reason) {
        loginWithFriends();
        activeWithBob();
        h.receive(new S2C.CallEnded("c1", reason));
        assertEquals(Phase.ENDED, calls().phase());
        String expected = switch (reason) {
            case NO_ANSWER -> "No answer";
            case DECLINED -> "Declined";
            case HUNG_UP, EVERYONE_LEFT, ANSWERED_ELSEWHERE -> "Call ended";
            case CONNECTION_LOST -> "Connection lost";
            case TIME_LIMIT -> "Time limit reached";
            case UNAVAILABLE -> "Network busy";
        };
        List<String> texts = drawnTexts();
        assertTrue(texts.contains(expected), texts.toString());
        for (String other : List.of("No answer", "Declined", "Call ended", "Connection lost", "Time limit reached",
                "Network busy")) {
            if (!other.equals(expected)) assertFalse(texts.contains(other), texts.toString());
        }
        assertFalse(texts.contains("Mute"), "no controls once ended");
    }

    @Test void anUnansweredOutgoingCallSaysOnlyNoAnswer() {
        loginWithFriends();
        dial(BOB);
        h.receive(new S2C.CallEnded("c1", EndReason.NO_ANSWER));
        List<String> texts = drawnTexts();
        assertTrue(texts.contains("No answer"), texts.toString());
        assertEquals(List.of("Bob", "No answer"), texts.stream().filter(t -> !t.matches("\\d\\d:\\d\\d")).toList());
    }

    @Test void afterTheEndedScreenTheListIsBack() {
        loginWithFriends();
        activeWithBob();
        calls().hangUp();
        finishEnded();
        assertEquals(View.RECENTS, app.view());
        assertTrue(drawnTexts().contains("Bob"));
    }

    private static S2C.CallMember cam(UUID u, String name, boolean cameraOn) {
        return new S2C.CallMember(u, name, true, cameraOn, true);
    }

    private void videoState(boolean videoAllowed, List<S2C.CallMember> members) {
        h.receive(new S2C.CallState("c1", videoAllowed, members, List.of(), 1_000L, 3600));
    }

    private void videoWithBob(boolean bobCamera) {
        assertTrue(calls().start(List.of(BOB), true));
        h.receive(new S2C.CallStarted(h.sent(C2S.CallStart.class).getLast().id(), "c1"));
        relay();
        videoState(true, List.of(cam(ME, "Me", true), cam(BOB, "Bob", bobCamera)));
        engine.link(BOB).state(PeerLink.State.CONNECTED);
        assertEquals(Phase.ACTIVE, calls().phase());
        assertTrue(calls().cameraOn());
    }

    private List<String> images() {
        return draw().stream().filter(c -> c.startsWith("image(")).toList();
    }

    private static String remote(UUID peer) {
        return "image(" + new ImageRef.CallVideo(peer) + ", ";
    }

    private static String self(ImageRef.Feed feed) {
        return "image(" + new ImageRef.Live(feed) + ", ";
    }

    @Test void remoteVideoFillsTheScreenOverTheFallbackFigureAndName() {
        loginWithFriends();
        videoWithBob(true);
        List<String> calls = draw();
        int figure = -1, video = -1, name = -1;
        for (int i = 0; i < calls.size(); i++) {
            String c = calls.get(i);
            if (c.startsWith("playerFigure(") && figure < 0) figure = i;
            if (c.startsWith(remote(BOB))) video = i;
            if (c.startsWith("text(Bob, ") && name < 0) name = i;
        }
        assertTrue(figure >= 0 && name >= 0, "the fallback figure and name: " + calls);
        assertTrue(video > figure && video > name, "the video is drawn over the fallback: " + calls);
        assertEquals(remote(BOB) + "0.0, 0.0, 360.0, 780.0, 0.0)", calls.get(video), "full screen");
    }

    @Test void selfPreviewIsAnInsetAtTheTopRightAndATapFlipsTheCamera() {
        loginWithFriends();
        videoWithBob(true);
        Widget inset = app.inCallScreen().selfPreview();
        String preview = images().stream().filter(c -> c.startsWith(self(ImageRef.Feed.SELFIE))).findFirst()
                .orElseThrow();
        assertTrue(preview.contains(", 96.0, 170.0, "), preview);
        assertEquals(96f, inset.w);
        assertEquals(170f, inset.h);
        assertTrue(inset.x + inset.w > Theme.SCREEN_W - 20, "at the right");
        assertTrue(inset.y < 100, "at the top");
        int previewIndex = images().indexOf(preview);
        assertTrue(images().stream().anyMatch(c -> c.startsWith(remote(BOB)))
                && images().indexOf(images().stream().filter(c -> c.startsWith(remote(BOB))).findFirst().orElseThrow())
                < previewIndex, "the inset is over the remote video");
        assertTrue(tap(inset));
        assertEquals(ImageRef.Feed.REAR, calls().feed());
        assertTrue(images().stream().anyMatch(c -> c.startsWith(self(ImageRef.Feed.REAR))));
    }

    @Test void noSelfPreviewWhileMyCameraIsOff() {
        loginWithFriends();
        videoWithBob(true);
        calls().setCameraOn(false);
        assertTrue(images().stream().noneMatch(c -> c.startsWith("image(Live")), images().toString());
    }

    @Test void theCameraButtonTurnsMyCameraOffAndOnAndFlipNeedsTheCamera() {
        loginWithFriends();
        videoWithBob(true);
        for (String label : List.of("Mute", "Camera", "Flip", "Add", "End")) {
            assertTrue(drawnTexts().contains(label), drawnTexts().toString());
        }
        assertTrue(tap(app.inCallScreen().cameraButton()));
        assertFalse(calls().cameraOn());
        assertEquals(Theme.TEXT_DIM, colourOf("Flip"), "nothing to flip with the camera off");
        tap(app.inCallScreen().flipButton());
        assertEquals(ImageRef.Feed.SELFIE, calls().feed());
        assertTrue(tap(app.inCallScreen().cameraButton()));
        assertTrue(calls().cameraOn());
        assertTrue(tap(app.inCallScreen().flipButton()));
        assertEquals(ImageRef.Feed.REAR, calls().feed());
    }

    @Test void defensivelyAVoiceCallCanTurnTheCameraOnIfTheServerEverAllowsVideo() {
        loginWithFriends();
        activeWithBob();
        videoState(true, List.of(cam(ME, "Me", false), cam(BOB, "Bob", false)));
        assertFalse(calls().cameraOn());
        assertEquals(Theme.TEXT, colourOf("Camera"));
        assertTrue(tap(app.inCallScreen().cameraButton()));
        assertTrue(calls().cameraOn());
    }

    @Test void inAVoiceCallTheCameraCanStillBeAskedFor() {
        loginWithFriends();
        activeWithBob();
        assertFalse(shows("Network busy: voice only"), drawnTexts().toString());
        tap(app.inCallScreen().cameraButton());
        assertTrue(calls().cameraOn());
        assertTrue(h.sent(C2S.CallMedia.class).getLast().cameraOn());
    }

    @Test void theCallScreenDeafensAndMutesTheOtherPersonForMe() {
        loginWithFriends();
        activeWithBob();
        tap(app.inCallScreen().deafenButton());
        assertTrue(calls().deafened());
        assertTrue(engine.deafened);
        tap(app.inCallScreen().deafenButton());
        assertFalse(calls().deafened());

        assertTrue(shows("Mute"), drawnTexts().toString());
        assertFalse(shows("Unmute"));
        RecordingCanvas c = new RecordingCanvas();
        app.draw(c, 0f);
        String pill = c.calls().stream().filter(call -> call.startsWith("fillRoundRect(")
                && call.contains(", " + InCallScreen.QUIET_W + ", " + InCallScreen.QUIET_H + ", ")).findFirst()
                .orElseThrow();
        String[] parts = pill.substring("fillRoundRect(".length()).split(", ");
        float x = Float.parseFloat(parts[0]), y = Float.parseFloat(parts[1]);
        assertTrue(app.onTap(x + 10, y + 10));
        assertTrue(calls().silenced(BOB));
        assertEquals(java.util.Set.of(BOB), engine.silenced);
        assertTrue(shows("Unmute"), drawnTexts().toString());
    }

    @Test void aVideoCallTheServerMadeVoiceOnlySaysSo() {
        loginWithFriends();
        app.call(h.online, List.of(BOB), true);
        h.receive(new S2C.CallStarted(h.sent(C2S.CallStart.class).getLast().id(), "c1"));
        relay();
        videoState(false, List.of(cam(ME, "Me", false), cam(BOB, "Bob", false)));
        engine.link(BOB).state(PeerLink.State.CONNECTED);
        assertTrue(shows("Network busy: voice only"), drawnTexts().toString());
    }

    @Test void anIncomingVoiceCallAfterMyVideoCallDoesNotComplain() {
        loginWithFriends();
        app.call(h.online, List.of(BOB), true);
        calls().hangUp();
        finishEnded();
        h.receive(new S2C.CallIncoming("c2", AMY, false, List.of(m(AMY, "Amy"))));
        tap(app.ringScreen().acceptButton());
        h.receive(new S2C.CallRelay("c2", List.of("turn:relay.example:3478"), "user", "secret", 3900));
        h.receive(new S2C.CallState("c2", false, List.of(m(AMY, "Amy"), m(ME, "Me")), List.of(), 1_000L, 3600));
        assertEquals(View.IN_CALL, app.view());
        assertFalse(shows("Network busy: voice only"), drawnTexts().toString());
    }

    @Test void aRemoteCameraThatWasNeverOnShowsTheFigureAndNoPausedLabel() {
        loginWithFriends();
        videoWithBob(false);
        assertTrue(images().stream().noneMatch(c -> c.startsWith(remote(BOB))), images().toString());
        assertEquals(1, draw().stream().filter(c -> c.startsWith("playerFigure(")).count());
        assertFalse(shows("Paused"), drawnTexts().toString());
    }

    @Test void pausedReplacesTheRemoteVideoOnceTheirCameraGoesOff() {
        loginWithFriends();
        videoWithBob(true);
        draw();
        videoState(true, List.of(cam(ME, "Me", true), cam(BOB, "Bob", false)));
        assertTrue(shows("Paused"), drawnTexts().toString());
        assertTrue(images().stream().noneMatch(c -> c.startsWith(remote(BOB))), images().toString());
        videoState(true, List.of(cam(ME, "Me", true), cam(BOB, "Bob", true)));
        assertFalse(shows("Paused"), drawnTexts().toString());
        assertTrue(images().stream().anyMatch(c -> c.startsWith(remote(BOB))));
    }

    @Test void pausedIsForgottenWithTheCall() {
        loginWithFriends();
        videoWithBob(true);
        draw();
        calls().hangUp();
        draw();
        finishEnded();
        draw();
        assertTrue(calls().start(List.of(BOB), true));
        h.receive(new S2C.CallStarted(h.sent(C2S.CallStart.class).getLast().id(), "c2"));
        h.receive(new S2C.CallRelay("c2", List.of("turn:relay.example:3478"), "user", "secret", 3900));
        h.receive(new S2C.CallState("c2", true, List.of(cam(ME, "Me", true), cam(BOB, "Bob", false)), List.of(),
                1_000L, 3600));
        engine.link(BOB).state(PeerLink.State.CONNECTED);
        assertFalse(shows("Paused"), "a new call: " + drawnTexts());
    }

    @Test void controlsFadeAfterThreeSecondsWhileVideoShowsAndATapBringsThemBack() {
        loginWithFriends();
        videoWithBob(true);
        assertTrue(shows("Mute"));
        h.nowMillis += 2_999;
        assertTrue(shows("Mute"), "still there");
        h.nowMillis += 1;
        assertFalse(shows("Mute"), drawnTexts().toString());
        assertFalse(shows("End"), drawnTexts().toString());
        Widget end = app.inCallScreen().endButton();
        assertTrue(app.onTap(end.x + end.w / 2, end.y + end.h / 2), "the tap is taken");
        assertEquals(Phase.ACTIVE, calls().phase(), "the hidden End is not pressed");
        assertTrue(shows("Mute"), drawnTexts().toString());
        h.nowMillis += 2_000;
        tap(app.inCallScreen().muteButton());
        h.nowMillis += 2_000;
        assertTrue(shows("Mute"), "each tap starts the three seconds again");
        assertTrue(calls().muted());
    }

    @Test void controlsStayWhileNoVideoShows() {
        loginWithFriends();
        activeWithBob();
        draw();
        h.nowMillis += 60_000;
        assertTrue(shows("Mute"), drawnTexts().toString());
        assertTrue(shows("End"), drawnTexts().toString());
    }

    @Test void aGroupVideoCallsControlsWorkInTheGrid() {
        loginWithFriends();
        videoWithBob(true);
        videoState(true, List.of(cam(ME, "Me", true), cam(BOB, "Bob", true), cam(AMY, "Amy", true)));
        assertEquals(3, tiles().size());
        assertTrue(tap(app.inCallScreen().cameraButton()));
        assertFalse(calls().cameraOn());
        assertTrue(tap(app.inCallScreen().cameraButton()));
        assertTrue(tap(app.inCallScreen().flipButton()));
        assertEquals(ImageRef.Feed.REAR, calls().feed());
        assertTrue(tap(app.inCallScreen().muteButton()));
        assertTrue(calls().muted());
        assertTrue(tap(app.inCallScreen().endButton()));
        assertEquals(Phase.ENDED, calls().phase());
    }

    @Test void callFromElsewhereCanStartAVideoCall() {
        loginWithFriends();
        app.call(h.online, List.of(BOB), true);
        assertTrue(h.sent(C2S.CallStart.class).getLast().video());
        assertEquals(View.RING, app.view());
    }

    @Test void anAnsweredVideoCallShowsMyCameraOffButReadyAndNoInset() {
        loginWithFriends();
        h.receive(new S2C.CallIncoming("c1", BOB, true, List.of(cam(BOB, "Bob", true))));
        assertTrue(tap(app.ringScreen().acceptButton()));
        relay();
        videoState(true, List.of(cam(BOB, "Bob", true), cam(ME, "Me", false)));
        engine.link(BOB).state(PeerLink.State.CONNECTED);
        assertFalse(calls().cameraOn(), "answering never turns my camera on");
        assertEquals(Theme.TEXT, colourOf("Camera"), "Camera is enabled");
        Widget camera = app.inCallScreen().cameraButton();
        String fill = "fillRoundRect(" + camera.x + ", " + camera.y + ", ";
        assertTrue(draw().stream().anyMatch(c -> c.startsWith(fill) && c.endsWith(", " + Theme.SURFACE + ")")),
                "Camera is drawn off: " + draw());
        assertTrue(images().stream().noneMatch(c -> c.startsWith("image(Live")), images().toString());
        assertTrue(images().stream().anyMatch(c -> c.startsWith(remote(BOB))), "their video shows");
        assertTrue(tap(camera));
        assertTrue(calls().cameraOn());
        assertTrue(images().stream().anyMatch(c -> c.startsWith(self(ImageRef.Feed.SELFIE))));
    }

    @Test void tappingTheInsetWhileTheControlsAreHiddenFlipsAndBringsThemBack() {
        loginWithFriends();
        videoWithBob(true);
        draw();
        h.nowMillis += 3_000;
        assertFalse(shows("Mute"));
        Widget inset = app.inCallScreen().selfPreview();
        assertTrue(app.onTap(inset.x + inset.w / 2, inset.y + inset.h / 2));
        assertEquals(ImageRef.Feed.REAR, calls().feed());
        assertTrue(shows("Mute"), drawnTexts().toString());
    }

    @Test void theTimeWarningStaysWhileTheControlsAreHidden() {
        loginWithFriends();
        videoWithBob(true);
        h.receive(new S2C.CallEnding("c1", 300));
        draw();
        h.nowMillis += 3_000;
        assertFalse(shows("Mute"));
        assertTrue(shows("5 minutes left"), drawnTexts().toString());
    }

    @Test void whenBothRingAtOnceTheirVoiceCallDoesNotSayVoiceOnly() {
        loginWithFriends();
        app.call(h.online, List.of(BOB), true);
        h.receive(new S2C.CallIncoming("c9", BOB, false, List.of(m(BOB, "Bob"))));
        assertEquals(Phase.CONNECTING, calls().phase());
        h.receive(new S2C.CallRelay("c9", List.of("turn:relay.example:3478"), "user", "secret", 3900));
        h.receive(new S2C.CallState("c9", false, List.of(m(BOB, "Bob"), m(ME, "Me")), List.of(), 1_000L, 3600));
        assertEquals(View.IN_CALL, app.view());
        assertFalse(shows("Network busy: voice only"), drawnTexts().toString());
    }

    private List<InCallScreen.Tile> tiles() {
        draw();
        return app.inCallScreen().tiles();
    }

    private InCallScreen.Tile tileOf(UUID who) {
        return tiles().stream().filter(t -> who.equals(t.who())).findFirst().orElse(null);
    }

    private InCallScreen.Tile myTile() {
        return tiles().stream().filter(InCallScreen.Tile::self).findFirst().orElseThrow();
    }

    private static float[] box(String call) {
        String[] parts = call.substring(call.indexOf('(') + 1, call.length() - 1).split(", ");
        int n = parts.length;
        if (call.startsWith("playerFigure(")) {
            float h = Float.parseFloat(parts[n - 2]);
            return new float[] {Float.parseFloat(parts[n - 4]), Float.parseFloat(parts[n - 3]), h / 2, h};
        }
        return new float[] {Float.parseFloat(parts[n - 5]), Float.parseFloat(parts[n - 4]),
                Float.parseFloat(parts[n - 3]), Float.parseFloat(parts[n - 2])};
    }

    private static boolean inside(float[] b, InCallScreen.Tile t) {
        return b[0] >= t.x() - 0.01f && b[1] >= t.y() - 0.01f && b[0] + b[2] <= t.x() + t.w() + 0.01f
                && b[1] + b[3] <= t.y() + t.h() + 0.01f;
    }

    private static boolean overlap(InCallScreen.Tile a, InCallScreen.Tile b) {
        return a.x() < b.x() + b.w() && b.x() < a.x() + a.w() && a.y() < b.y() + b.h() && b.y() < a.y() + a.h();
    }

    private void fourWay(boolean bob, boolean amy, boolean zed) {
        assertTrue(calls().start(List.of(BOB, AMY, ZED), true));
        h.receive(new S2C.CallStarted(h.sent(C2S.CallStart.class).getLast().id(), "c1"));
        relay();
        videoState(true, List.of(cam(ME, "Me", true), cam(BOB, "Bob", bob), cam(AMY, "Amy", amy),
                cam(ZED, "Zed", zed)));
        engine.link(BOB).state(PeerLink.State.CONNECTED);
        assertEquals(Phase.ACTIVE, calls().phase());
    }

    @Test void threeMembersShowTwoTilesOnTopAndOneCentredBelowWithMeAsATile() {
        loginWithFriends();
        activeWithBob();
        state(List.of(m(ME, "Me"), m(BOB, "Bob"), m(AMY, "Amy")), List.of());
        List<InCallScreen.Tile> t = tiles();
        assertEquals(3, t.size(), t.toString());
        assertEquals(1, t.stream().filter(InCallScreen.Tile::self).count(), "I am one of the tiles");
        assertEquals(t.get(0).y(), t.get(1).y(), "two on top");
        assertTrue(t.get(2).y() > t.get(0).y() + t.get(0).h(), "one below");
        assertEquals(Theme.SCREEN_W / 2f, t.get(2).x() + t.get(2).w() / 2, 0.01f, "centred");
        for (int i = 0; i < t.size(); i++) {
            for (int j = i + 1; j < t.size(); j++) assertFalse(overlap(t.get(i), t.get(j)), t.toString());
            assertTrue(t.get(i).x() >= 0 && t.get(i).x() + t.get(i).w() <= Theme.SCREEN_W);
            assertTrue(t.get(i).y() > Theme.STATUS_BAR_H);
            assertTrue(t.get(i).y() + t.get(i).h() < app.inCallScreen().muteButton().y, "clear of the controls");
        }
    }

    @Test void fourMembersShowATwoByTwoGrid() {
        loginWithFriends();
        fourWay(false, false, false);
        List<InCallScreen.Tile> t = tiles();
        assertEquals(4, t.size(), t.toString());
        assertEquals(t.get(0).y(), t.get(1).y());
        assertEquals(t.get(2).y(), t.get(3).y());
        assertEquals(t.get(0).x(), t.get(2).x());
        assertEquals(t.get(1).x(), t.get(3).x());
        assertTrue(t.get(0).x() < t.get(1).x() && t.get(0).y() < t.get(2).y());
        assertNotNull(tileOf(BOB));
        assertNotNull(tileOf(AMY));
        assertNotNull(tileOf(ZED));
        assertTrue(drawnTexts().containsAll(List.of("Bob", "Amy", "Zed", "You")), drawnTexts().toString());
    }

    @Test void eachTileShowsOnlyThatMembersVideoAndMyTileShowsMyCamera() {
        loginWithFriends();
        fourWay(true, false, true);
        List<String> calls = draw();
        for (UUID u : List.of(BOB, ZED)) {
            List<String> pics = calls.stream().filter(c -> c.startsWith(remote(u))).toList();
            assertEquals(1, pics.size(), u + ": " + calls);
            assertTrue(inside(box(pics.getFirst()), tileOf(u)), "in their own tile: " + pics + " " + tileOf(u));
        }
        assertTrue(calls.stream().noneMatch(c -> c.startsWith(remote(AMY))), "Amy's camera is off");
        List<String> mine = calls.stream().filter(c -> c.startsWith(self(ImageRef.Feed.SELFIE))).toList();
        assertEquals(1, mine.size(), calls.toString());
        assertTrue(inside(box(mine.getFirst()), myTile()), "my camera is my tile, not an inset");
        assertTrue(calls.stream().anyMatch(c -> c.startsWith("playerFigure(") && inside(box(c), tileOf(AMY))),
                "Amy's figure: " + calls);
        assertTrue(calls.stream().noneMatch(c -> c.startsWith("image(") && box(c)[2] >= Theme.SCREEN_W),
                "nobody is full screen: " + calls);

        calls().setCameraOn(false);
        calls = draw();
        assertTrue(calls.stream().noneMatch(c -> c.startsWith("image(Live")), calls.toString());
        List<String> figures = calls.stream().filter(c -> c.startsWith("playerFigure(")).toList();
        assertTrue(figures.stream().anyMatch(c -> inside(box(c), myTile())), "my figure: " + figures);
    }

    @Test void aMemberWhoLeftHasNoTileAndNoPicture() {
        loginWithFriends();
        fourWay(true, true, true);
        videoState(true, List.of(cam(ME, "Me", true), cam(BOB, "Bob", true), cam(ZED, "Zed", true)));
        assertNull(tileOf(AMY));
        assertEquals(3, tiles().size());
        assertTrue(images().stream().noneMatch(c -> c.startsWith(remote(AMY))), images().toString());
        assertFalse(drawnTexts().contains("Amy"), drawnTexts().toString());
    }

    @Test void gridTilesShowMutedReconnectingAndPausedMarks() {
        loginWithFriends();
        fourWay(true, false, false);
        draw();
        assertFalse(shows("Muted"));
        h.receive(new S2C.CallState("c1", true, List.of(cam(ME, "Me", true),
                new S2C.CallMember(BOB, "Bob", true, false, true),
                new S2C.CallMember(AMY, "Amy", false, false, true),
                new S2C.CallMember(ZED, "Zed", true, false, false)),
                List.of(), 1_000L, 3600));
        List<String> calls = draw();
        assertMarkIn(calls, "Paused", tileOf(BOB));
        assertMarkIn(calls, "Muted", tileOf(AMY));
        assertMarkIn(calls, "Reconnecting…", tileOf(ZED));
        assertEquals(1, drawnTexts().stream().filter("Muted"::equals).count(), drawnTexts().toString());
    }

    private static void assertMarkIn(List<String> calls, String mark, InCallScreen.Tile tile) {
        List<String> marks = calls.stream().filter(c -> c.startsWith("text(" + mark + ", ")).toList();
        assertEquals(1, marks.size(), mark + ": " + calls);
        String[] p = marks.getFirst().substring(5, marks.getFirst().length() - 1).split(", ");
        float x = Float.parseFloat(p[1]), y = Float.parseFloat(p[2]), size = Float.parseFloat(p[3]);
        assertTrue(x >= tile.x() && x <= tile.x() + tile.w() && y >= tile.y() && y + size <= tile.y() + tile.h(),
                mark + " in " + tile + ": " + marks);
    }

    @Test void myTileShowsMutedAsCallsSaysIt() {
        loginWithFriends();
        fourWay(false, false, false);
        assertFalse(shows("Muted"));
        calls().setMuted(true);
        assertMarkIn(draw(), "Muted", myTile());
        assertTrue(app.inCallScreen().shownMuted());
    }

    @Test void ringingInviteesAreDimmedTilesThatSayRinging() {
        loginWithFriends();
        activeWithBob();
        assertTrue(calls().invite(AMY));
        state(List.of(m(ME, "Me"), m(BOB, "Bob")), List.of(AMY));
        List<InCallScreen.Tile> t = tiles();
        assertEquals(3, t.size(), "Bob, Amy ringing and me: " + t);
        InCallScreen.Tile amy = tileOf(AMY);
        assertNotNull(amy);
        assertTrue(amy.ringing());
        assertFalse(tileOf(BOB).ringing());
        List<String> calls = draw();
        assertMarkIn(calls, "Ringing…", amy);
        assertEquals(Theme.TEXT_DIM, colourOf("Amy"), "a dimmed name");
        assertFalse(drawnTexts().stream().anyMatch(s -> s.startsWith("Ringing Amy")), "the tile says it");

        state(List.of(m(ME, "Me"), m(BOB, "Bob"), m(AMY, "Amy")), List.of());
        assertFalse(tileOf(AMY).ringing(), "Amy joined");
        assertFalse(shows("Ringing…"));
    }

    @Test void aRingingPlayerWhoIsNotMyContactIsNeverCalledUnknownPlayer() {
        loginWithFriends();
        UUID eve = UUID.fromString("00000000-0000-0000-0000-0000000000e0");
        h.receive(new S2C.CallIncoming("c1", AMY, false, List.of(m(AMY, "Amy")),
                List.of(new S2C.CallInvitee(eve, "Eve"))));
        tap(app.ringScreen().acceptButton());
        relay();
        state(List.of(m(AMY, "Amy"), m(ME, "Me")), List.of(eve));
        engine.link(AMY).state(PeerLink.State.CONNECTED);
        InCallScreen.Tile t = tileOf(eve);
        assertNotNull(t);
        assertTrue(t.ringing());
        assertMarkIn(draw(), "Ringing…", t);
        assertEquals(Theme.TEXT_DIM, colourOf("Eve"));
        assertFalse(shows("Unknown player"), drawnTexts().toString());
    }

    @Test void aRingingPlayerWithNoNameKnownShowsOnlyRinging() {
        loginWithFriends();
        UUID eve = UUID.fromString("00000000-0000-0000-0000-0000000000e0");
        activeWithBob();
        state(List.of(m(ME, "Me"), m(BOB, "Bob")), List.of(eve));
        InCallScreen.Tile t = tileOf(eve);
        assertNotNull(t);
        assertMarkIn(draw(), "Ringing…", t);
        assertFalse(shows("Unknown player"), drawnTexts().toString());
    }

    @Test void theTwoPlayerScreenNeverSaysRingingUnknownPlayer() {
        loginWithFriends();
        UUID eve = UUID.fromString("00000000-0000-0000-0000-0000000000e0");
        dial(BOB);
        state(List.of(m(ME, "Me")), List.of(BOB, eve));
        state(List.of(m(ME, "Me")), List.of(eve));
        assertFalse(shows("Unknown player"), drawnTexts().toString());
    }

    @Test void theGridsControlsNeverHide() {
        loginWithFriends();
        fourWay(true, true, true);
        draw();
        h.nowMillis += 60_000;
        assertTrue(drawnTexts().containsAll(List.of("Mute", "Camera", "Flip", "End")), drawnTexts().toString());
        Widget mute = app.inCallScreen().muteButton();
        assertTrue(app.onTap(mute.x + mute.w / 2, mute.y + mute.h / 2));
        assertTrue(calls().muted(), "a tap presses at once");
    }

    @Test void theGridShowsTheTimeAndTheTimeWarning() {
        loginWithFriends();
        fourWay(false, false, false);
        h.nowMillis += 65_000;
        h.receive(new S2C.CallEnding("c1", 120));
        List<String> texts = drawnTexts();
        assertTrue(texts.contains("1:05"), texts.toString());
        assertTrue(texts.contains("2 minutes left"), texts.toString());
    }

    @Test void backToTwoTheVideoFillsTheScreenAgain() {
        loginWithFriends();
        fourWay(true, true, true);
        videoState(true, List.of(cam(ME, "Me", true), cam(BOB, "Bob", true)));
        assertTrue(tiles().isEmpty(), "no grid for two");
        assertTrue(images().contains(remote(BOB) + "0.0, 0.0, 360.0, 780.0, 0.0)"), images().toString());
    }

    private float[] textAt(String text) {
        for (String call : draw()) {
            if (call.startsWith("text(" + text + ", ")) {
                String[] parts = call.substring(5, call.length() - 1).split(", ");
                int n = parts.length;
                return new float[] {Float.parseFloat(parts[n - 6]), Float.parseFloat(parts[n - 5])};
            }
        }
        throw new AssertionError(text + " is not drawn: " + drawnTexts());
    }

    @Test void aCallGoingOnShowsAJoinCardThatJoinsIt() {
        loginWithFriends();
        assertFalse(shows("Call in progress"));
        h.receive(new S2C.CallLive("g1", false, List.of(m(BOB, "Bob"), m(AMY, "Amy"))));
        assertTrue(shows("Call in progress"), drawnTexts().toString());
        assertTrue(shows("Join"));
        assertTrue(shows("Bob"));
        float[] join = textAt("Join");
        app.onTap(join[0], join[1] + 2);
        assertEquals(List.of(new C2S.CallJoin("g1")), h.sent(C2S.CallJoin.class));
        assertEquals(View.IN_CALL, app.view());
        assertEquals(Phase.CONNECTING, calls().phase());
    }

    @Test void theJoinCardGoesWhenTheCallEnds() {
        loginWithFriends();
        h.receive(new S2C.CallLive("g1", false, List.of(m(BOB, "Bob"))));
        assertTrue(shows("Call in progress"));
        h.receive(new S2C.CallEnded("g1", EndReason.EVERYONE_LEFT));
        assertFalse(shows("Call in progress"), drawnTexts().toString());
    }

    @Test void inACallTheWheelZoomsMyCameraWhileItIsOn() {
        loginWithFriends();
        videoWithBob(true);
        float notch = com.elongatedorange.ophone.core.phone.CameraZoom.UNITS_PER_NOTCH;
        assertTrue(app.onScroll(180, 300, 2 * notch));
        float z = ctx.zoom.zoom(calls().feed());
        assertTrue(z > 1.2f, String.valueOf(z));
        assertTrue(shows(ctx.zoom.label(calls().feed())), drawnTexts().toString());
        assertTrue(tap(app.inCallScreen().cameraButton()));
        assertFalse(app.onScroll(180, 300, notch), "no camera, nothing to zoom");
        assertEquals(z, ctx.zoom.zoom(calls().feed()));
    }

    @Test void theNextCallStartsAt1x() {
        loginWithFriends();
        videoWithBob(true);
        app.onScroll(180, 300, 3 * com.elongatedorange.ophone.core.phone.CameraZoom.UNITS_PER_NOTCH);
        h.receive(new S2C.CallEnded("c1", EndReason.HUNG_UP));
        draw();
        assertEquals(1f, ctx.zoom.zoom(ImageRef.Feed.SELFIE));
        assertEquals(1f, ctx.zoom.zoom(ImageRef.Feed.REAR));
    }
}
