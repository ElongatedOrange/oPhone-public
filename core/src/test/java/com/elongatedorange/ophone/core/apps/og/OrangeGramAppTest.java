package com.elongatedorange.ophone.core.apps.og;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.elongatedorange.ophone.core.input.KeyCapture;
import com.elongatedorange.ophone.core.ui.ImageRef;
import com.elongatedorange.ophone.core.ui.Theme;
import com.elongatedorange.ophone.protocol.C2S;
import com.elongatedorange.ophone.protocol.ErrorCode;
import com.elongatedorange.ophone.protocol.OgEventKind;
import com.elongatedorange.ophone.protocol.S2C;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class OrangeGramAppTest {
    @TempDir Path dir;
    OgFixture f;

    @BeforeEach
    void setUp() {
        f = new OgFixture(dir);
    }

    @AfterEach
    void tearDown() {
        f.app.onClose();
    }

    private float agreeX() {
        return OgConsentScreen.BUTTON_X + OgConsentScreen.BUTTON_W / 2;
    }

    private float agreeY() {
        return OgConsentScreen.AGREE_Y + OgConsentScreen.BUTTON_H / 2;
    }

    @Test
    void identity() {
        assertEquals("orangegram", f.app.id());
        assertEquals("OrangeGram", f.app.title());
        assertEquals(new ImageRef.Builtin("app/orangegram"), f.app.icon());
    }

    @Test
    void withOnlineFeaturesOffItShowsTheSharedOnboardingPanel() {
        f.h.settings = f.h.settings.withOnlineConsent(false);
        f.app.onOpen(f.ctx);
        assertTrue(f.shows("Online features"));
        assertFalse(f.shows("Photos"));
        assertTrue(f.h.sent().isEmpty());
    }

    @Test
    void offlineItSaysSoAndLoadsNothing() {
        f.app.onOpen(f.ctx);
        assertTrue(f.shows(OrangeGramApp.OFFLINE));
        assertFalse(f.shows("Photos"));
        assertFalse(f.tap(180, 400));
    }

    @Test
    void aServerWithoutOrangeGramShowsUnavailable() {
        f.h.login();
        f.app.onOpen(f.ctx);
        assertTrue(f.shows(OrangeGramApp.UNAVAILABLE));
        assertTrue(f.h.sent(C2S.OgFeed.class).isEmpty());
    }

    @Test
    void firstOpenShowsTheConsentScreenAndLoadsNothing() {
        f.ready(false);
        f.app.onOpen(f.ctx);
        List<String> texts = f.texts();
        assertTrue(texts.contains("Welcome to OrangeGram"));
        String all = String.join(" ", texts);
        assertTrue(all.contains("Everything you post here is public. Every oPhone user can see it."));
        assertTrue(all.contains("No slurs, hate or harassment. Posts and comments can be reported and removed, and "
                + "accounts banned."));
        assertTrue(all.contains("Use the ••• menu on any post or comment to report it or block its author."));
        assertTrue(all.contains("ophone.elongatedorange.com/privacy"));
        assertTrue(texts.contains("I understand"));
        assertTrue(texts.contains("Not now"));
        assertFalse(texts.contains("Photos"));
        f.app.tick();
        assertTrue(f.h.sent(C2S.OgFeed.class).isEmpty());
    }

    @Test
    void agreeingRecordsConsentThenLoadsTheFeed() {
        f.ready(false);
        f.app.onOpen(f.ctx);
        assertTrue(f.tap(agreeX(), agreeY()));
        List<C2S.OgConsent> sent = f.h.sent(C2S.OgConsent.class);
        assertEquals(1, sent.size());
        assertTrue(f.h.sent(C2S.OgFeed.class).isEmpty());
        f.tap(agreeX(), agreeY());
        assertEquals(1, f.h.sent(C2S.OgConsent.class).size());
        f.h.receive(new S2C.Ok(sent.get(0).id()));
        assertTrue(f.shows("Photos"));
        assertEquals(1, f.h.sent(C2S.OgFeed.class).size());
    }

    @Test
    void aFailedConsentCanBeTriedAgain() {
        f.ready(false);
        f.app.onOpen(f.ctx);
        f.tap(agreeX(), agreeY());
        f.h.receive(new S2C.Error(f.h.sent(C2S.OgConsent.class).get(0).id(), ErrorCode.UNAVAILABLE));
        assertTrue(f.shows(OgConsentScreen.FAILED));
        f.tap(agreeX(), agreeY());
        assertEquals(2, f.h.sent(C2S.OgConsent.class).size());
    }

    @Test
    void notNowLeavesTheApp() {
        f.ready(false);
        f.app.onOpen(f.ctx);
        assertTrue(f.tap(180, OgConsentScreen.NOT_NOW_Y + OgConsentScreen.BUTTON_H / 2));
        assertEquals(1, f.left);
        assertTrue(f.h.sent(C2S.OgConsent.class).isEmpty());
        assertFalse(f.app.onBack());
    }

    @Test
    void theBottomBarHasTheFiveAgreedEntries() {
        f.openReady();
        List<String> texts = f.texts();
        int photos = texts.lastIndexOf("Photos"), reels = texts.lastIndexOf("Reels"), plus = texts.lastIndexOf("+");
        int activity = texts.lastIndexOf("Activity"), me = texts.lastIndexOf("Me");
        assertTrue(photos >= 0 && photos < reels && reels < plus && plus < activity && activity < me);
        assertTrue(f.draw().stream().anyMatch(call -> call.startsWith("text(Photos, 36.0, ")
                && call.contains(String.valueOf(OgUi.ACCENT))));
        assertTrue(OgUi.TAB_Y + OgUi.TAB_H <= Theme.SCREEN_H - 26);
    }

    @Test
    void theActivityTabCarriesTheUnreadCount() {
        f.h.login();
        f.h.receive(new S2C.OgState(true, 3));
        f.app.onOpen(f.ctx);
        assertTrue(f.texts().contains("3"));
        f.h.receive(new S2C.OgNotice(new S2C.OgEvent(1, OgEventKind.FOLLOW, OgFixture.BOB, "Bob", null, null, null,
                OgFixture.NOW), 0));
        assertFalse(f.texts().contains("3"));
    }

    @Test
    void plusOpensThePickerOverTheTabs() {
        f.openReady();
        assertTrue(f.tapTab(OgTabBar.Tab.PLUS));
        assertTrue(f.notices().isEmpty());
        assertTrue(f.shows(OgPickerScreen.TITLE));
        assertFalse(f.texts().contains("Activity"));
        assertEquals(1, f.app.screenDepth());
        assertEquals(OgTabBar.Tab.PHOTOS, f.app.tab());
        f.tap(OgTabBar.x(OgTabBar.Tab.REELS), OgTabBar.TAP_Y);
        assertEquals(OgTabBar.Tab.PHOTOS, f.app.tab());
        assertTrue(f.app.onBack());
        assertTrue(f.texts().contains("Activity"));
    }

    @Test
    void switchingTabsKeepsOneSelected() {
        f.openReady();
        assertTrue(f.tapTab(OgTabBar.Tab.REELS));
        assertEquals(OgTabBar.Tab.REELS, f.app.tab());
        assertTrue(f.tapTab(OgTabBar.Tab.PHOTOS));
        assertEquals(OgTabBar.Tab.PHOTOS, f.app.tab());
    }

    @Test
    void backOnATabClosesTheApp() {
        f.openReady();
        assertFalse(f.app.onBack());
        assertEquals(0, f.app.screenDepth());
        assertEquals(KeyCapture.NONE, f.app.keyCapture());
    }

    @Test
    void aDroppedConnectionShowsOfflineAndTheFeedLoadsAgainAfterwards() {
        f.openReady();
        f.answerFeed(null, OgFixture.photo("p1"));
        assertTrue(f.shows("caption p1"));
        f.h.transport.drop();
        assertTrue(f.shows(OrangeGramApp.OFFLINE));
        assertFalse(f.shows("caption p1"));
        f.h.tick(40);
        f.h.transport.open();
        f.h.receive(new S2C.Welcome(OgFixture.ME, f.h.username, "tok"));
        f.h.receive(new S2C.OgState(true, 0));
        f.draw();
        assertEquals(2, f.h.sent(C2S.OgFeed.class).size());
    }
}
