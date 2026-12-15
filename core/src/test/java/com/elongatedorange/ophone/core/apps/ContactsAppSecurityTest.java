package com.elongatedorange.ophone.core.apps;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.elongatedorange.ophone.core.apps.contacts.SecurityCodeScreen;
import com.elongatedorange.ophone.core.online.OnlineHarness;
import com.elongatedorange.ophone.core.online.SecureKeys;
import com.elongatedorange.ophone.core.secure.Identity;
import com.elongatedorange.ophone.core.secure.SecurityCode;
import com.elongatedorange.ophone.core.testing.FakePhoneContext;
import com.elongatedorange.ophone.core.testing.RecordingCanvas;
import com.elongatedorange.ophone.core.ui.Theme;
import com.elongatedorange.ophone.core.ui.Widget;
import com.elongatedorange.ophone.protocol.ContactState;
import com.elongatedorange.ophone.protocol.S2C;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.SecureRandom;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class ContactsAppSecurityTest {
    static final UUID BEA = UUID.fromString("00000000-0000-0000-0000-0000000000b2");
    static final UUID OLD = UUID.fromString("00000000-0000-0000-0000-0000000000d4");

    @TempDir Path dir;
    FakePhoneContext ctx;
    OnlineHarness h;
    ContactsApp app;
    final Identity bea = Identity.generate(new SecureRandom());

    @BeforeEach
    void setUp() {
        ctx = new FakePhoneContext(dir);
        h = new OnlineHarness(dir.resolve("online"));
        ctx.online = h.online;
        app = new ContactsApp(id -> { });
        app.onOpen(ctx);
        h.transport.keyBook.put(BEA, OnlineHarness.key(BEA, bea.publicBundle()));
    }

    @AfterEach
    void tearDown() {
        app.onClose();
    }

    private void login() {
        h.login();
        h.receive(new S2C.Contacts(List.of(new S2C.Contact(BEA, "Bea", ContactState.FRIEND),
                new S2C.Contact(OLD, "Old", ContactState.FRIEND))));
    }

    private List<String> calls() {
        RecordingCanvas c = new RecordingCanvas();
        app.draw(c, 0f);
        return c.calls();
    }

    private List<String> texts() {
        List<String> texts = new ArrayList<>();
        for (String call : calls()) {
            if (!call.startsWith("text(")) continue;
            String inner = call.substring(5, call.length() - 1);
            for (int i = 0; i < 6; i++) inner = inner.substring(0, inner.lastIndexOf(", "));
            texts.add(inner);
        }
        return texts;
    }

    private String screen() {
        return String.join(" ", texts());
    }

    private boolean tap(Widget w) {
        calls();
        return app.onTap(w.x + w.w / 2, w.y + w.h / 2);
    }

    private void openCode(UUID who) {
        calls();
        Widget row = app.row("contact:" + who);
        assertTrue(app.onTap(60, row.y + row.h / 2));
        assertTrue(texts().contains(SecurityCodeScreen.TITLE));
        assertTrue(tap(app.securityButton()));
        assertEquals(ContactsApp.Screen.SECURITY, app.screen());
    }

    private SecureKeys keys() {
        return h.online.keys();
    }

    @Test
    void theCodeIsSixtyDigitsInFourRowsOfThreeGroupsWithOneLineSayingWhatItIsFor() {
        login();
        openCode(BEA);
        String code = keys().securityCode(BEA).orElseThrow();
        assertEquals(60, code.length());
        List<String> rows = SecurityCodeScreen.rows(code);
        assertEquals(4, rows.size());
        for (String row : rows) {
            assertTrue(row.matches("\\d{5}  \\d{5}  \\d{5}"), row);
            assertTrue(texts().contains(row), texts().toString());
        }
        assertEquals(code, String.join("", rows).replace(" ", ""));
        assertEquals(SecurityCode.groups(code).size(), 12);
        assertTrue(screen().contains("Compare this with Bea. If it matches on both phones, nobody can read or "
                + "change your messages on the way."), screen());
        assertEquals(2, app.screenDepth());
        assertTrue(app.onBack());
        assertEquals(ContactsApp.Screen.DETAIL, app.screen());
    }

    @Test
    void markingAsVerifiedIsRememberedAndClearedWhenTheKeyChanges() {
        login();
        openCode(BEA);
        String before = String.join("", SecurityCodeScreen.rows(keys().securityCode(BEA).orElseThrow()));
        assertTrue(screen().contains(SecurityCodeScreen.MARK));
        assertFalse(keys().verified(BEA));
        assertTrue(tap(app.verifiedToggle()));
        assertTrue(keys().verified(BEA));

        h.receive(new S2C.Keys(List.of(OnlineHarness.key(BEA, Identity.generate(new SecureRandom()).publicBundle()))));
        assertFalse(keys().verified(BEA));
        String after = String.join("", SecurityCodeScreen.rows(keys().securityCode(BEA).orElseThrow()));
        assertFalse(before.equals(after));
        assertTrue(texts().contains(SecurityCodeScreen.rows(keys().securityCode(BEA).orElseThrow()).getFirst()));
        assertTrue(tap(app.verifiedToggle()));
        assertTrue(keys().verified(BEA));
        assertTrue(tap(app.verifiedToggle()));
        assertFalse(keys().verified(BEA));
    }

    @Test
    void aSwitchPressedAfterTheKeyChangedUnderTheScreenMarksNothingAndAsksToCompareAgain() {
        login();
        openCode(BEA);
        List<String> shown = SecurityCodeScreen.rows(keys().securityCode(BEA).orElseThrow());
        assertTrue(texts().containsAll(shown));
        Widget toggle = app.verifiedToggle();

        h.receive(new S2C.Keys(List.of(OnlineHarness.key(BEA, Identity.generate(new SecureRandom()).publicBundle()))));
        assertTrue(app.onTap(toggle.x + toggle.w / 2, toggle.y + toggle.h / 2));

        assertFalse(keys().verified(BEA), "the code that was on screen is not the one in use any more");
        List<String> now = texts();
        assertTrue(String.join(" ", now).contains(SecurityCodeScreen.CHANGED), now.toString());
        assertFalse(now.containsAll(shown));
        assertTrue(now.containsAll(SecurityCodeScreen.rows(keys().securityCode(BEA).orElseThrow())));

        assertTrue(tap(app.verifiedToggle()));
        assertTrue(keys().verified(BEA), "after seeing the new code it can be marked");
        assertFalse(screen().contains(SecurityCodeScreen.CHANGED));
    }

    @Test
    void aKeyThatChangesWhileTheCodeIsOnScreenIsPointedOutBeforeAnythingCanBeMarked() {
        login();
        openCode(BEA);
        assertFalse(screen().contains(SecurityCodeScreen.CHANGED));

        h.receive(new S2C.Keys(List.of(OnlineHarness.key(BEA, Identity.generate(new SecureRandom()).publicBundle()))));

        assertTrue(screen().contains(SecurityCodeScreen.CHANGED), "the next frame already says so");
        assertTrue(screen().contains(SecurityCodeScreen.CHANGED), "and keeps saying so");
        assertFalse(keys().verified(BEA));
    }

    @Test
    void theCompareAgainLineDoesNotFollowToAnotherContact() {
        Identity old = Identity.generate(new SecureRandom());
        h.transport.keyBook.put(OLD, OnlineHarness.key(OLD, old.publicBundle()));
        login();
        openCode(BEA);
        calls();
        Widget toggle = app.verifiedToggle();
        h.receive(new S2C.Keys(List.of(OnlineHarness.key(BEA, Identity.generate(new SecureRandom()).publicBundle()))));
        assertTrue(app.onTap(toggle.x + toggle.w / 2, toggle.y + toggle.h / 2));
        assertTrue(screen().contains(SecurityCodeScreen.CHANGED));
        assertTrue(app.onBack());
        assertTrue(app.onBack());

        openCode(OLD);
        assertFalse(screen().contains(SecurityCodeScreen.CHANGED));
        assertTrue(tap(app.verifiedToggle()));
        assertTrue(keys().verified(OLD));
        assertFalse(keys().verified(BEA));
    }

    @Test
    void aKeyIsOnlyMarkedVerifiedWhenItIsTheOneThatWasCompared() {
        login();
        byte[] real = bea.publicBundle().signKey();
        byte[] other = Identity.generate(new SecureRandom()).publicBundle().signKey();
        assertFalse(keys().setVerified(BEA, other, true));
        assertFalse(keys().verified(BEA));
        assertTrue(keys().setVerified(BEA, real, true));
        assertTrue(keys().verified(BEA));
        assertFalse(keys().setVerified(OLD, real, true));
    }

    @Test
    void aContactWithNoKeyIsSaidToNeedAnUpdateAndHasNoCodeOrSwitch() {
        login();
        openCode(OLD);
        String screen = screen();
        assertTrue(screen.contains("Old needs to update oPhone for end-to-end encryption."), screen);
        assertFalse(screen.contains(SecurityCodeScreen.MARK), screen);
        assertFalse(screen.matches(".*\\d{5}  \\d{5}.*"), screen);
        Widget toggle = app.verifiedToggle();
        assertFalse(app.onTap(toggle.x + 2, toggle.y + 2));
    }

    @Test
    void whenSavedCodesCannotBeReadTheScreenSaysTheyCannotBeSavedAndOffersNoSwitch() throws IOException {
        Path account = dir.resolve("online").resolve("accounts").resolve(OnlineHarness.ME.toString());
        Files.createDirectories(account.resolve("pins.json"));
        login();
        assertTrue(keys().pinsUnavailable());
        openCode(BEA);
        String screen = screen();
        assertTrue(screen.contains(SecurityCodeScreen.CANNOT_SAVE), screen);
        assertFalse(screen.contains(SecurityCodeScreen.MARK), screen);
        assertTrue(texts().contains(SecurityCodeScreen.rows(keys().securityCode(BEA).orElseThrow()).getFirst()));
    }

    @Test
    void aVerifiedContactHasATickByTheirNameInMessages() {
        login();
        MessagesApp messages = new MessagesApp(Clock.fixed(Instant.ofEpochMilli(5_000L), ZoneOffset.UTC), id -> { });
        messages.onOpen(ctx);
        h.receive(new S2C.Message("s1", OLD, 100L, "hi", null, null));
        h.online.messenger().sendText(BEA, "hello");
        String green = ", " + Theme.OK + ")";
        assertEquals(0, drawn(messages).stream().filter(c -> c.startsWith("fillRect(") && c.endsWith(green)).count());

        keys().setVerified(BEA, true);
        long inList = drawn(messages).stream().filter(c -> c.startsWith("fillRect(") && c.endsWith(green)).count();
        assertTrue(inList > 0);
        messages.openThread(BEA);
        assertTrue(drawn(messages).stream().anyMatch(c -> c.startsWith("fillRect(") && c.endsWith(green)));
        messages.openThread(OLD);
        assertFalse(drawn(messages).stream().anyMatch(c -> c.startsWith("fillRect(") && c.endsWith(green)));
        messages.onClose();
    }

    private static List<String> drawn(MessagesApp messages) {
        RecordingCanvas c = new RecordingCanvas();
        messages.draw(c, 0f);
        return c.calls();
    }
}
