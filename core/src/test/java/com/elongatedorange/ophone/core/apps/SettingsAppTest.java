package com.elongatedorange.ophone.core.apps;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.elongatedorange.ophone.core.call.AudioDevice;
import com.elongatedorange.ophone.core.call.FakeMediaEngine;
import com.elongatedorange.ophone.core.call.MediaEngine;
import com.elongatedorange.ophone.core.data.Settings;
import com.elongatedorange.ophone.core.data.VideoQuality;
import com.elongatedorange.ophone.core.online.Boards;
import com.elongatedorange.ophone.core.online.OnlineHarness;
import com.elongatedorange.ophone.core.online.OnlineStatus;
import com.elongatedorange.ophone.core.os.Notification;
import com.elongatedorange.ophone.protocol.C2S;
import com.elongatedorange.ophone.protocol.ContactState;
import com.elongatedorange.ophone.protocol.ErrorCode;
import com.elongatedorange.ophone.protocol.S2C;
import com.elongatedorange.ophone.core.testing.FakePhoneContext;
import com.elongatedorange.ophone.core.testing.RecordingCanvas;
import com.elongatedorange.ophone.core.ui.Theme;
import com.elongatedorange.ophone.core.ui.Widget;
import com.elongatedorange.ophone.core.ui.widgets.Toggle;
import java.lang.reflect.RecordComponent;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class SettingsAppTest {
    private static final Instant NOW = Instant.parse("2026-12-04T09:41:00Z");
    private static final int[] SWATCHES = {
        0xFF1C1C1E, 0xFFF2F2F7, 0xFF0A84FF, 0xFFFF453A, 0xFF34C759, 0xFFFFD60A, 0xFFBF5AF2, 0xFFFF9F0A};

    @TempDir Path dir;
    FakePhoneContext ctx;
    SettingsApp app;
    final MutableClock clock = new MutableClock();

    static final class MutableClock extends Clock {
        Instant now = NOW;

        void advanceMillis(long ms) { now = now.plusMillis(ms); }

        @Override public ZoneId getZone() { return ZoneOffset.UTC; }

        @Override public Clock withZone(ZoneId zone) { return this; }

        @Override public Instant instant() { return now; }
    }

    @BeforeEach
    void setUp() {
        ctx = new FakePhoneContext(dir);
        app = new SettingsApp(clock);
        app.onOpen(ctx);
    }

    private List<String> draw() {
        RecordingCanvas c = new RecordingCanvas();
        app.draw(c, 0f);
        return c.calls();
    }

    private Widget visibleRow(String key) {
        assertTrue(app.reveal(key), key);
        draw();
        Widget row = app.row(key);
        assertNotNull(row, key);
        float bottom = SettingsApp.LIST_Y + SettingsApp.LIST_H;
        for (int i = 0; i < 40 && row.y + row.h > bottom; i++) {
            assertTrue(app.onScroll(180, 400, -20));
            draw();
        }
        assertTrue(row.y >= SettingsApp.LIST_Y && row.y + row.h <= bottom, key + " at " + row.y);
        return row;
    }

    private void tapRow(String key) {
        Widget row = visibleRow(key);
        assertTrue(app.onTap(row.x + row.w / 2, row.y + row.h / 2), key);
    }

    private void tapSwatch(int i) {
        Widget row = visibleRow("caseColor");
        assertTrue(app.onTap(row.x + SettingsApp.swatchCenterX(i), row.y + SettingsApp.SWATCH_CENTER_Y));
    }

    private void tapWallpaperPreview(int i) {
        Widget row = visibleRow("wallpaper:builtin");
        assertTrue(app.onTap(row.x + SettingsApp.previewCenterX(i), row.y + SettingsApp.PREVIEW_CENTER_Y));
    }

    private boolean drawn(String fragment) {
        return draw().stream().anyMatch(call -> call.contains(fragment));
    }

    @Test void idAndTitle() {
        assertEquals("settings", app.id());
        assertEquals("Settings", app.title());
    }

    @Test void toggleDoNotDisturbPersists() {
        assertFalse(ctx.settings().doNotDisturb());

        tapRow("doNotDisturb");
        assertTrue(ctx.settings().doNotDisturb());

        tapRow("doNotDisturb");
        assertFalse(ctx.settings().doNotDisturb());
    }

    @Test void hidePhoneAndLowerOnDamageToggle() {
        tapRow("hidePhone");
        tapRow("lowerOnDamage");
        assertTrue(ctx.settings().hidePhone());
        assertTrue(ctx.settings().lowerOnDamage());
    }

    @Test void thePhoneHandIsChosenHereOffHandByDefault() {
        assertFalse(ctx.settings().phoneInMainHand());
        tapRow("phoneInMainHand");
        assertTrue(ctx.settings().phoneInMainHand());
        tapRow("phoneInMainHand");
        assertFalse(ctx.settings().phoneInMainHand());
    }

    @Test void recordingYourVoiceInVideosIsOnByDefaultAndSwitchesOffHere() {
        assertTrue(ctx.settings().recordVoice());
        tapRow("recordVoice");
        assertFalse(ctx.settings().recordVoice());
        tapRow("recordVoice");
        assertTrue(ctx.settings().recordVoice());
    }

    @Test void caseColourSwatchUpdatesSettings() {
        for (int i = 0; i < SWATCHES.length; i++) {
            tapSwatch(i);
            assertEquals(SWATCHES[i], ctx.settings().caseColor(), "swatch " + i);
        }
    }

    @Test void pickingACaseDesignKeepsTheColourAndPickingAColourKeepsTheDesign() {
        tapSwatch(3);
        Widget row = visibleRow("caseDesign");
        int sunset = com.elongatedorange.ophone.core.phone.CaseDesign.SUNSET.ordinal();
        assertTrue(app.onTap(SettingsApp.designX(sunset) + 10, row.y + SettingsApp.designY(sunset) + 10));
        assertEquals(com.elongatedorange.ophone.core.phone.CaseDesign.SUNSET,
                com.elongatedorange.ophone.core.phone.CaseDesign.of(ctx.settings().caseColor()));
        assertEquals(SWATCHES[3], com.elongatedorange.ophone.core.phone.CaseDesign.colour(ctx.settings().caseColor()));

        tapSwatch(5);
        assertEquals(com.elongatedorange.ophone.core.phone.CaseDesign.SUNSET,
                com.elongatedorange.ophone.core.phone.CaseDesign.of(ctx.settings().caseColor()));
        assertEquals(SWATCHES[5], com.elongatedorange.ophone.core.phone.CaseDesign.colour(ctx.settings().caseColor()));

        row = visibleRow("caseDesign");
        assertTrue(app.onTap(SettingsApp.designX(0) + 10, row.y + SettingsApp.designY(0) + 10));
        assertEquals(SWATCHES[5], ctx.settings().caseColor());
    }

    @Test void onlyTheCurrentCaseColourSwatchHasTheSelectionRing() {
        tapSwatch(4);
        Widget row = visibleRow("caseColor");
        List<String> rings = draw().stream()
                .filter(c -> c.startsWith("fillRoundRect(") && c.endsWith(", " + Theme.ACCENT + ")")
                        && c.contains(", " + (row.y + SettingsApp.SWATCH_TOP - SettingsApp.RING) + ","))
                .toList();
        assertEquals(1, rings.size());
        float ringX = SettingsApp.swatchCenterX(4) - SettingsApp.SWATCH_D / 2 - SettingsApp.RING;
        assertTrue(rings.get(0).startsWith("fillRoundRect(" + ringX + ","), rings.get(0));
    }

    @Test void ringtoneTapPlaysPreview() {
        tapRow("ringtone:noteblock");
        assertEquals(List.of("noteblock"), ctx.played);
        assertEquals("noteblock", ctx.settings().ringtone());

        tapRow("ringtone:bell");
        tapRow("ringtone:chime");
        assertEquals(List.of("noteblock", "bell", "chime"), ctx.played);
        assertEquals("chime", ctx.settings().ringtone());
    }

    @Test void videoQualityCyclesThroughEveryValue() {
        assertEquals(VideoQuality.MEDIUM, ctx.settings().videoQuality());
        tapRow("videoQuality");
        assertEquals(VideoQuality.HIGH, ctx.settings().videoQuality());
        tapRow("videoQuality");
        assertEquals(VideoQuality.LOW, ctx.settings().videoQuality());
        tapRow("videoQuality");
        assertEquals(VideoQuality.MEDIUM, ctx.settings().videoQuality());
    }

    @Test void videoQualityShowsPlainWords() {
        visibleRow("videoQuality");
        assertTrue(drawn("text(Medium,"));
        tapRow("videoQuality");
        assertTrue(drawn("text(High,"));
    }

    @Test void builtInWallpaperPreviewsSelectAndMarkTheCurrent() {
        String[] names = {"dusk", "meadow", "deep"};
        for (int i = 0; i < names.length; i++) {
            tapWallpaperPreview(i);
            assertEquals("builtin:" + names[i], ctx.settings().wallpaper());
        }
        List<String> calls = draw();
        for (String n : names) {
            assertTrue(calls.stream().anyMatch(c -> c.startsWith("image(Builtin[name=" + n + "]")), n);
        }
    }

    @Test void onlyTheCurrentBuiltInWallpaperHasTheSelectionRing() {
        Widget row = visibleRow("wallpaper:builtin");
        List<String> calls = draw();
        long rings = calls.stream().filter(c -> c.endsWith(", " + Theme.ACCENT + ")") && c.startsWith("fillRoundRect(")
                && c.contains(", " + (row.y + SettingsApp.PREVIEW_Y - SettingsApp.RING) + ",")).count();
        assertEquals(1, rings);
        assertTrue(calls.contains("fillRoundRect(" + (SettingsApp.previewCenterX(0) - SettingsApp.PREVIEW_W / 2
                - SettingsApp.RING) + ", " + (row.y + SettingsApp.PREVIEW_Y - SettingsApp.RING) + ", "
                + (SettingsApp.PREVIEW_W + 2 * SettingsApp.RING) + ", "
                + (SettingsApp.PREVIEW_H + 2 * SettingsApp.RING) + ", " + SettingsApp.RING_RADIUS + ", "
                + Theme.ACCENT + ")"));
    }

    @Test void photoWallpaperMarksNoBuiltInAndSaysSo() {
        ctx.settings = ctx.settings.withWallpaper("photo:0123456789abcdef");
        Widget row = visibleRow("wallpaper:builtin");
        List<String> calls = draw();
        assertFalse(calls.stream().anyMatch(c -> c.startsWith("fillRoundRect(") && c.endsWith(", " + Theme.ACCENT + ")")
                && c.contains(", " + (row.y + SettingsApp.PREVIEW_Y - SettingsApp.RING) + ",")));
        assertTrue(calls.stream().anyMatch(c -> c.startsWith("text(A photo is in use,")));
    }

    @Test void tappingTheWallpaperTitleOrTheGapsAroundThePreviewsChangesNothing() {
        Widget row = visibleRow("wallpaper:builtin");
        float x = row.x + SettingsApp.previewCenterX(1);
        float[] ys = {row.y + 18, row.y + SettingsApp.PREVIEW_Y - 2,
                row.y + SettingsApp.PREVIEW_Y + SettingsApp.PREVIEW_H + 2};
        for (float y : ys) {
            assertFalse(app.onTap(x, y), "y=" + y);
        }
        assertEquals("builtin:dusk", ctx.settings().wallpaper());
    }

    @Test void tappingTheCaseColourTitleOrTheGapsAroundTheSwatchesChangesNothing() {
        Widget row = visibleRow("caseColor");
        float x = row.x + SettingsApp.swatchCenterX(3);
        float[] ys = {row.y + 18, row.y + SettingsApp.SWATCH_TOP - 2,
                row.y + SettingsApp.SWATCH_TOP + SettingsApp.SWATCH_D + 2};
        for (float y : ys) {
            assertFalse(app.onTap(x, y), "y=" + y);
        }
        assertEquals(Settings.defaults().caseColor(), ctx.settings().caseColor());
    }

    private OnlineHarness signedIn() {
        OnlineHarness h = new OnlineHarness(dir.resolve("online"));
        ctx.online = h.online;
        h.login();
        app.onOpen(ctx);
        return h;
    }

    private String globalBoardsTrack() {
        Widget row = visibleRow("globalBoards");
        String start = "fillRoundRect(" + (Theme.SCREEN_W - 32 - 51f) + ", ";
        return draw().stream().filter(s -> s.startsWith(start) && s.contains(", 51.0, 31.0,")
                && Float.parseFloat(s.split(", ")[1]) >= row.y && Float.parseFloat(s.split(", ")[1]) < row.y + row.h)
                .findFirst().orElseThrow();
    }

    @Test void gamesSectionHasTheGlobalLeaderboardsToggle() {
        OnlineHarness h = signedIn();
        List<String> keys = app.rowKeys();
        assertTrue(keys.contains("games:header"));
        assertEquals(keys.indexOf("games:header") + 1, keys.indexOf("globalBoards"));
        assertTrue(keys.indexOf("games:header") < keys.indexOf("online:header"));
        visibleRow("games:header");
        assertTrue(drawn("text(Games,"));
        visibleRow("globalBoards");
        assertTrue(drawn("text(Show me on global leaderboards,"));

        assertTrue(globalBoardsTrack().endsWith(", " + Toggle.OFF + ")"), "not asked yet shows as off");
        tapRow("globalBoards");
        assertEquals(Boards.GlobalBoards.LISTED, h.online.boards().listed());
        assertTrue(globalBoardsTrack().endsWith(", " + Theme.OK + ")"));
        List<C2S.BoardVisibility> sent = h.sent(C2S.BoardVisibility.class);
        assertEquals(1, sent.size());
        assertTrue(sent.getFirst().global());
        h.receive(new S2C.Ok(sent.getFirst().id()));

        tapRow("globalBoards");
        assertEquals(Boards.GlobalBoards.HIDDEN, h.online.boards().listed());
        assertTrue(globalBoardsTrack().endsWith(", " + Toggle.OFF + ")"));
        sent = h.sent(C2S.BoardVisibility.class);
        assertEquals(2, sent.size());
        assertFalse(sent.get(1).global());
        assertTrue(ctx.notifications().all().isEmpty());
    }

    @Test void theGlobalLeaderboardsRowIsDisabledWithAReasonWithoutASignedInAccount() {
        ctx.settings = ctx.settings.withOnlineConsent(true);
        app.onOpen(ctx);
        visibleRow("globalBoards");
        assertTrue(drawn("text(" + SettingsApp.GLOBAL_BOARDS_SIGNED_OUT + ","));
        tapRow("globalBoards");
        assertEquals(Boards.GlobalBoards.UNASKED, ctx.online().boards().listed());
        assertTrue(globalBoardsTrack().endsWith(", " + Toggle.OFF + ")"));
    }

    @Test void theGlobalLeaderboardsRowGivesTheGatesReasonWhileOnlineFeaturesAreOff() {
        OnlineHarness h = signedIn();
        h.online.boards().setListed(true);
        h.settings = h.settings.withOnlineConsent(false);
        visibleRow("globalBoards");
        assertTrue(drawn("text(Turn on online features to use this.,"));
        assertFalse(drawn("text(" + SettingsApp.GLOBAL_BOARDS_SIGNED_OUT + ","));
        tapRow("globalBoards");
        h.settings = h.settings.withOnlineConsent(true);
        assertEquals(Boards.GlobalBoards.LISTED, h.online.boards().listed(), "the tap changed nothing");
        visibleRow("globalBoards");
        assertFalse(drawn("text(Turn on online features to use this.,"));
    }

    @Test void theGlobalLeaderboardsRowShowsTheAnswerOfTheAccountInUse() {
        OnlineHarness h = signedIn();
        tapRow("globalBoards");
        h.receive(new S2C.Ok(h.sent(C2S.BoardVisibility.class).getFirst().id()));
        h.username = "Second";
        h.tick(1);
        h.transport.open();
        h.receive(new S2C.Welcome(UUID.fromString("00000000-0000-0000-0000-0000000000b0"), "Second", "tok"));
        assertTrue(globalBoardsTrack().endsWith(", " + Toggle.OFF + ")"), "the second account has not answered");
        assertEquals(1, h.sent(C2S.BoardVisibility.class).size());
    }

    @Test void aGlobalLeaderboardsChangeThatCannotBeSavedSaysSo() throws java.io.IOException {
        OnlineHarness h = signedIn();
        java.nio.file.Files.createDirectories(
                h.accountsRoot.resolve(OnlineHarness.ME.toString()).resolve("boards.json").resolve("in-the-way"));
        tapRow("globalBoards");
        assertEquals(Boards.GlobalBoards.LISTED, h.online.boards().listed());
        assertEquals(1, ctx.notifications().all().size());
        assertEquals(SettingsApp.SAVE_FAILED_TITLE, ctx.notifications().all().getFirst().title());
    }

    @Test void chooseFromPhotosOpensPhotos() {
        tapRow("wallpaper:photos");
        assertEquals(List.of("photos"), ctx.openedApps);
        assertEquals("builtin:dusk", ctx.settings().wallpaper());
    }

    @Test void everySettingsFieldHasARow() {
        Set<String> fields = new HashSet<>();
        for (RecordComponent rc : Settings.class.getRecordComponents()) {
            fields.add(rc.getName());
        }
        assertTrue(fields.remove("onlineConsent"));
        assertTrue(fields.remove("voiceNoticeSeen"));
        assertEquals(12, fields.size());
        for (String field : fields) {
            assertTrue(app.rowFields().contains(field), "no settings row for " + field);
        }
        for (String field : app.rowFields()) {
            assertTrue(fields.contains(field), "row for unknown field " + field);
        }
    }

    @Test void everyRowIsAtLeast44UnitsHighAndTheListScrolls() {
        draw();
        float total = 0;
        for (String key : app.rowKeys()) {
            Widget row = app.row(key);
            assertTrue(row.h >= 44 || key.endsWith(":header"), key + " is " + row.h);
            total += row.h;
        }
        assertTrue(total > SettingsApp.LIST_H, "content " + total + " must overflow " + SettingsApp.LIST_H);
        assertTrue(SettingsApp.LIST_Y + SettingsApp.LIST_H <= Theme.SCREEN_H - Theme.HOME_BAR_H);
    }

    @Test void listScrollsBackToTheTop() {
        assertTrue(app.reveal("wallpaper:builtin"));
        draw();
        float top = app.row("wallpaper:builtin").y;
        assertTrue(app.onScroll(180, 400, -100));
        draw();
        assertTrue(app.row("wallpaper:builtin").y <= top);
        assertTrue(app.onScroll(180, 400, 10_000));
        draw();
        assertEquals(top, app.row("wallpaper:builtin").y);
    }

    @Test void failedSaveNotifiesWithoutThrowingAndKeepsWorking() {
        ctx.saveSucceeds = false;

        tapRow("doNotDisturb");

        List<Notification> all = ctx.notifications().all();
        assertEquals(1, all.size());
        assertEquals("Couldn't save settings", all.get(0).title());
        assertEquals("settings", all.get(0).appId());
        assertEquals(NOW.toEpochMilli(), all.get(0).epochMillis());
        assertTrue(ctx.settings().doNotDisturb());

        ctx.saveSucceeds = true;
        tapRow("doNotDisturb");
        assertFalse(ctx.settings().doNotDisturb());
        assertEquals(1, ctx.notifications().all().size());
    }

    @Test void successfulSavesPostNoNotification() {
        tapRow("hidePhone");
        tapSwatch(2);
        assertTrue(ctx.notifications().all().isEmpty());
    }

    @Test void labelsUseBritishEnglish() {
        visibleRow("caseColor");
        List<String> all = new ArrayList<>(draw());
        visibleRow("lowerOnDamage");
        all.addAll(draw());
        assertTrue(all.stream().anyMatch(c -> c.startsWith("text(Case colour,")));
        assertTrue(all.stream().anyMatch(c -> c.startsWith("text(Hide my phone from others,")));
        assertTrue(all.stream().anyMatch(c -> c.startsWith("text(Lower phone when hurt,")));
    }

    private OnlineHarness online() {
        OnlineHarness h = new OnlineHarness(dir.resolve("online"));
        ctx.online = h.online;
        app.onOpen(ctx);
        return h;
    }

    private List<String> drawnTexts() {
        return draw().stream().filter(c -> c.startsWith("text(")).map(c -> c.substring(5, c.indexOf(','))).toList();
    }

    @Test void onlineSectionRowsAreThere() {
        ctx.settings = ctx.settings.withOnlineConsent(true);
        app.onOpen(ctx);
        List<String> keys = app.rowKeys();
        assertTrue(keys.contains("online:header"));
        assertTrue(keys.contains("online:status"));
        assertTrue(keys.contains("online:blocked:header"));
        assertTrue(keys.contains("online:delete"));
        visibleRow("online:delete");
        List<String> texts = drawnTexts();
        assertTrue(texts.contains("Blocked contacts"), texts.toString());
        assertTrue(texts.contains("Delete oPhone account"), texts.toString());
    }

    @Test void deleteRowIsHiddenWhileTheGateDisallows() {
        assertFalse(ctx.settings.onlineConsent());
        assertFalse(app.rowKeys().contains("online:delete"), "deleting is impossible without online use");
        visibleRow("online:blocked:header");
        assertFalse(drawnTexts().contains("Delete oPhone account"));

        OnlineHarness h = online();
        assertTrue(app.rowKeys().contains("online:delete"));
        h.settings = h.settings.withOnlineConsent(false);
        draw();
        assertFalse(app.rowKeys().contains("online:delete"), "the row goes when the gate closes");
        h.settings = h.settings.withOnlineConsent(true);
        draw();
        assertTrue(app.rowKeys().contains("online:delete"), "and comes back when it opens");
    }

    @Test void statusLinePerStatus() {
        OnlineHarness h = online();
        assertEquals(OnlineStatus.OFF, h.online.status());
        assertEquals("Offline", app.statusLine());

        h.online.tick();
        assertEquals(OnlineStatus.CONNECTING, h.online.status());
        assertEquals("Connecting\u2026", app.statusLine());

        h.transport.open();
        h.receive(new S2C.Welcome(OnlineHarness.ME, h.username, "tok"));
        assertEquals(OnlineStatus.ONLINE, h.online.status());
        assertEquals("Online", app.statusLine());

        h.receive(new S2C.Closing(S2C.Closing.Reason.REPLACED));
        assertEquals(OnlineStatus.REPLACED, h.online.status());
        assertEquals("Signed in on another device", app.statusLine());

        reconnectTo(h, new S2C.UpdateRequired("0.3.0"));
        assertEquals(OnlineStatus.UPDATE_REQUIRED, h.online.status());
        assertEquals("Update oPhone to use online features", app.statusLine());

        reconnectTo(h, new S2C.AuthFailed(S2C.AuthFailed.Reason.BANNED));
        assertEquals(OnlineStatus.BANNED, h.online.status());
        assertEquals("This account is banned from oPhone online features.", app.statusLine(),
                "an oPhone ban is not the Minecraft ban line");

        assertEquals("This account is banned from oPhone online features until 14 Dec 2026, 15:30."
                        + " It will reconnect by itself.",
                SettingsApp.bannedLine(java.time.Instant.parse("2026-12-14T15:30:00Z").toEpochMilli(),
                        java.time.ZoneOffset.UTC));
        assertEquals("This account is banned from oPhone online features until 15 Dec 2026, 02:30."
                        + " It will reconnect by itself.",
                SettingsApp.bannedLine(java.time.Instant.parse("2026-12-14T15:30:00Z").toEpochMilli(),
                        java.time.ZoneId.of("Australia/Sydney")), "in the player's own time zone");

        reconnectTo(h, new S2C.AuthFailed(S2C.AuthFailed.Reason.NOT_VERIFIED));
        assertEquals(OnlineStatus.NOT_VERIFIED, h.online.status());
        assertEquals("Offline", app.statusLine());

        h.settings = h.settings.withOnlineConsent(false);
        h.online.tick();
        assertEquals(OnlineStatus.OFF, h.online.status());
        assertEquals("Turn on online features to use this.", app.statusLine(), "the gate reason line");
    }

    private static void reconnectTo(OnlineHarness h, S2C answer) {
        h.online.reconnectNow();
        h.online.tick();
        h.transport.open();
        h.receive(answer);
    }

    @Test void statusRowDrawsTheLine() {
        OnlineHarness h = online();
        h.login();
        visibleRow("online:status");
        assertTrue(drawnTexts().contains("Online"));
        assertFalse(drawnTexts().contains("Reconnect"));
    }

    @Test void replacedShowsReconnectWhichReconnects() {
        OnlineHarness h = online();
        h.login();
        h.receive(new S2C.Closing(S2C.Closing.Reason.REPLACED));
        Widget row = visibleRow("online:status");
        assertTrue(drawnTexts().contains("Reconnect"));

        assertTrue(app.onTap(Theme.SCREEN_W - 40, row.y + row.h / 2));
        h.online.tick();
        assertEquals(OnlineStatus.CONNECTING, h.online.status());
    }

    @Test void blockedContactsAreListedAndUnknownNamesSaySo() {
        OnlineHarness h = online();
        visibleRow("online:blocked:header");
        assertTrue(drawnTexts().contains("No blocked contacts"));

        h.login();
        UUID pat = UUID.randomUUID(), stranger = UUID.randomUUID();
        h.receive(new S2C.Blocked(List.of(new S2C.Contact(pat, "Pat", ContactState.FRIEND),
                new S2C.Contact(stranger, "", ContactState.FRIEND))));
        visibleRow("online:blocked:" + stranger);
        List<String> texts = drawnTexts();
        assertTrue(texts.contains("Pat"), texts.toString());
        assertTrue(texts.contains("Unknown player"), texts.toString());
        assertFalse(texts.contains("No blocked contacts"), texts.toString());
    }

    @Test void unblockCallsContacts() {
        OnlineHarness h = online();
        h.login();
        UUID pat = UUID.randomUUID();
        h.receive(new S2C.Blocked(List.of(new S2C.Contact(pat, "Pat", ContactState.FRIEND))));
        Widget row = visibleRow("online:blocked:" + pat);
        assertTrue(drawnTexts().contains("Unblock"));

        assertFalse(app.onTap(30, row.y + row.h / 2), "tapping the name does nothing");
        assertTrue(h.sent(C2S.Unblock.class).isEmpty());

        assertTrue(app.onTap(Theme.SCREEN_W - 40, row.y + row.h / 2));
        assertEquals(List.of(pat), h.sent(C2S.Unblock.class).stream().map(C2S.Unblock::uuid).toList());
    }

    @Test void deleteNeedsTwoTapsWithin5Seconds() {
        OnlineHarness h = online();
        h.login();

        tapRow("online:delete");
        assertTrue(h.sent(C2S.DeleteAccount.class).isEmpty(), "the first tap only asks");
        assertTrue(drawnTexts().contains("Tap again within 5 seconds to delete"), drawnTexts().toString());

        clock.advanceMillis(5_001);
        tapRow("online:delete");
        assertTrue(h.sent(C2S.DeleteAccount.class).isEmpty(), "too late: this tap asks again");

        clock.advanceMillis(5_000);
        tapRow("online:delete");
        List<C2S.DeleteAccount> sent = h.sent(C2S.DeleteAccount.class);
        assertEquals(1, sent.size());
        assertTrue(ctx.notifications().all().isEmpty());

        h.receive(new S2C.Ok(sent.get(0).id()));
        List<Notification> all = ctx.notifications().all();
        assertEquals(1, all.size());
        assertEquals("Account deleted", all.get(0).title());
        assertEquals("settings", all.get(0).appId());
        assertFalse(h.settings.onlineConsent());
    }

    @Test void deleteRefusedShowsAFailureLineAndPostsNothing() {
        OnlineHarness h = online();
        h.login();
        tapRow("online:delete");
        tapRow("online:delete");
        int id = h.sent(C2S.DeleteAccount.class).getFirst().id();
        h.receive(new S2C.Error(id, ErrorCode.RATE_LIMITED));

        visibleRow("online:delete");
        assertTrue(drawnTexts().contains("Couldn't delete account. Try again."), drawnTexts().toString());
        assertTrue(ctx.notifications().all().isEmpty());
        assertTrue(h.settings.onlineConsent());
    }

    @Test void deleteWhileOfflineShowsAFailureLine() {
        online();
        tapRow("online:delete");
        tapRow("online:delete");
        assertTrue(drawnTexts().contains("Couldn't delete account. Try again."), drawnTexts().toString());
        assertTrue(ctx.notifications().all().isEmpty());
    }

    private final FakeMediaEngine engine = new FakeMediaEngine();
    private MediaEngine shownEngine;

    private void withEngine(MediaEngine e) {
        shownEngine = e;
        app = new SettingsApp(clock, () -> shownEngine);
        app.onOpen(ctx);
    }

    @Test void callsSectionHoldsDevicesVolumeAndVideoQuality() {
        engine.microphoneList = List.of(new AudioDevice("mic-1", "Desk mic"), new AudioDevice("mic-2", "Headset"));
        withEngine(engine);
        List<String> keys = app.rowKeys();
        int header = keys.indexOf("calls:header");
        assertTrue(header >= 0, keys.toString());
        assertEquals(List.of("calls:header", "microphone:header", "microphone:default", "microphone:mic-1",
                "microphone:mic-2", "speaker:header", "speaker:default", "speaker:spk-1", "callVolume", "videoQuality"),
                keys.subList(header, header + 10));
        visibleRow("microphone:mic-2");
        List<String> texts = drawnTexts();
        assertTrue(texts.contains("Calls"), texts.toString());
        assertTrue(texts.contains("System default"), texts.toString());
        assertTrue(texts.contains("Headset"), texts.toString());
    }

    @Test void withoutAnEngineOnlySystemDefaultIsOffered() {
        withEngine(null);
        assertTrue(app.rowKeys().contains("microphone:default"));
        assertTrue(app.rowKeys().stream().noneMatch(k -> k.startsWith("microphone:mic")), app.rowKeys().toString());
        assertTrue(app.rowKeys().stream().noneMatch(k -> k.startsWith("speaker:spk")), app.rowKeys().toString());
        engine.available = false;
        withEngine(engine);
        assertTrue(app.rowKeys().stream().noneMatch(k -> k.startsWith("microphone:mic")), app.rowKeys().toString());
        assertEquals(0, engine.count("microphones"), "an unavailable engine is not asked");
    }

    @Test void devicesThatAppearLaterAreListed() {
        engine.microphoneList = List.of();
        withEngine(engine);
        assertFalse(app.rowKeys().contains("microphone:mic-1"));
        engine.microphoneList = List.of(new AudioDevice("mic-1", "Desk mic"));
        for (int i = 0; i < 2 * 20; i++) app.tick();
        assertTrue(app.rowKeys().contains("microphone:mic-1"), app.rowKeys().toString());
    }

    @Test void choosingADeviceSelectsItAndStoresItsId() {
        withEngine(engine);
        tapRow("microphone:mic-1");
        assertEquals("mic-1", ctx.settings().microphone());
        assertEquals("mic-1", engine.selectedMicrophone);
        tapRow("speaker:spk-1");
        assertEquals("spk-1", ctx.settings().speaker());
        assertEquals("spk-1", engine.selectedSpeaker);
        tapRow("microphone:default");
        assertNull(ctx.settings().microphone());
        assertNull(engine.selectedMicrophone);
        assertEquals(2, engine.count("selectMicrophone"), "the default is selected too");
    }

    @Test void choosingADeviceWithoutAnEngineStillStoresIt() {
        withEngine(null);
        ctx.settings = ctx.settings.withMicrophone("gone");
        tapRow("microphone:default");
        assertNull(ctx.settings().microphone());
    }

    @Test void theSelectedDeviceIsMarked() {
        withEngine(engine);
        ctx.settings = ctx.settings.withSpeaker("spk-1");
        Widget def = visibleRow("speaker:default");
        Widget spk = visibleRow("speaker:spk-1");
        List<String> calls = draw();
        assertTrue(calls.stream().anyMatch(c -> c.startsWith("fillRoundRect(") && c.contains(", " + (spk.y + 16.0f) + ", ")),
                "a dot on the chosen speaker: " + calls);
        assertFalse(calls.stream().anyMatch(c -> c.startsWith("fillRoundRect(") && c.contains(", " + (def.y + 16.0f) + ", ")),
                "none on System default");
    }

    @Test void aStoredDeviceThatIsNoLongerListedShowsSystemDefaultAsChosen() {
        withEngine(engine);
        ctx.settings = ctx.settings.withSpeaker("unplugged");
        Widget def = visibleRow("speaker:default");
        Widget spk = visibleRow("speaker:spk-1");
        List<String> calls = draw();
        assertTrue(calls.stream().anyMatch(c -> c.startsWith("fillRoundRect(") && c.contains(", " + (def.y + 16.0f) + ", ")),
                "a dot on System default: " + calls);
        assertFalse(calls.stream().anyMatch(c -> c.startsWith("fillRoundRect(") && c.contains(", " + (spk.y + 16.0f) + ", ")),
                "none on the listed speaker");
        assertEquals("unplugged", ctx.settings().speaker(), "the stored choice is kept for when it comes back");
    }

    @Test void callVolumeFollowsTheTapAndIsApplied() {
        withEngine(engine);
        Widget row = visibleRow("callVolume");
        assertTrue(app.onTap(SettingsApp.VOLUME_X, row.y + row.h / 2));
        assertEquals(0f, ctx.settings().callVolume(), 0.001f);
        assertEquals(0f, engine.volume, 0.001f);
        assertTrue(app.onTap(SettingsApp.VOLUME_X + SettingsApp.VOLUME_W / 2, row.y + row.h / 2));
        assertEquals(0.5f, ctx.settings().callVolume(), 0.001f);
        assertEquals(0.5f, engine.volume, 0.001f);
        assertTrue(app.onTap(Theme.SCREEN_W - 1, row.y + row.h / 2));
        assertEquals(1f, ctx.settings().callVolume(), 0.001f);
        assertTrue(drawnTexts().contains("Call volume"), drawnTexts().toString());
    }

    @Test void aThrowingEngineNeverBreaksSettings() {
        engine.throwFrom.add("microphones");
        engine.throwFrom.add("selectSpeaker");
        engine.throwFrom.add("setVolume");
        withEngine(engine);
        assertTrue(app.rowKeys().contains("microphone:default"));
        tapRow("speaker:spk-1");
        assertEquals("spk-1", ctx.settings().speaker());
        Widget row = visibleRow("callVolume");
        app.onTap(SettingsApp.VOLUME_X, row.y + row.h / 2);
        assertEquals(0f, ctx.settings().callVolume(), 0.001f);
    }

    private static final class FakeInstall implements com.elongatedorange.ophone.core.update.Installable {
        State state = State.AVAILABLE;
        int acts;
        @Override public State state() { return state; }
        @Override public float progress() { return 0.42f; }
        @Override public long bytes() { return 9_336_979; }
        @Override public String version() { return "0.7.0"; }
        @Override public String source() { return "repo1.maven.org"; }
        @Override public void act() { acts++; }
    }

    @Test void aLibraryToDownloadHasARowThatSaysWhatAndWhereFromAndActsOnATap() {
        FakeInstall lib = new FakeInstall(), update = new FakeInstall();
        ctx = new FakePhoneContext(dir) {
            @Override public com.elongatedorange.ophone.core.update.Installable callLibrary() { return lib; }
            @Override public com.elongatedorange.ophone.core.update.Installable modUpdate() { return update; }
        };
        app = new SettingsApp(clock);
        app.onOpen(ctx);
        assertTrue(app.rowKeys().containsAll(List.of("callLibrary", "update:header", "update")));
        assertEquals("Calls need this once: 9.3 MB from repo1.maven.org, the library's public home. It is checked "
                + "before use.", SettingsApp.libraryLine(lib));
        assertEquals("Version 0.7.0 is available: 9.3 MB from repo1.maven.org. It is checked against oPhone's "
                + "signature.", SettingsApp.updateLine(update));

        Widget row = visibleRow("callLibrary");
        assertTrue(app.onTap(row.x + row.w - 20, row.y + 16));
        assertEquals(1, lib.acts);

        lib.state = com.elongatedorange.ophone.core.update.Installable.State.DOWNLOADING;
        assertEquals("Downloading\u2026 42%", SettingsApp.libraryLine(lib));
        assertNull(SettingsApp.installAction("callLibrary", lib));
        assertFalse(app.onTap(row.x + row.w - 20, row.y + 16), "nothing to tap while it downloads");
        assertEquals(1, lib.acts);

        update.state = com.elongatedorange.ophone.core.update.Installable.State.RESTART;
        assertEquals("Version 0.7.0 is installed. Restart the game to finish.", SettingsApp.updateLine(update));
        update.state = com.elongatedorange.ophone.core.update.Installable.State.INSTALLED;
        assertEquals(SettingsApp.CHECK, SettingsApp.installAction("update", update));
    }

    @Test void aBuildThatCarriesItsLibraryAndCannotUpdateShowsNeitherRow() {
        assertFalse(app.rowKeys().contains("callLibrary"));
        assertFalse(app.rowKeys().contains("update"));
    }
}
