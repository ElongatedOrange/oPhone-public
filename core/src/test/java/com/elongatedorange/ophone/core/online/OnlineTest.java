package com.elongatedorange.ophone.core.online;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.elongatedorange.ophone.protocol.C2S;
import com.elongatedorange.ophone.protocol.ErrorCode;
import com.elongatedorange.ophone.protocol.ProtocolVersion;
import com.elongatedorange.ophone.protocol.S2C;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class OnlineTest {
    private static final UUID BOB = UUID.fromString("00000000-0000-0000-0000-0000000000b0");

    @TempDir Path dir;
    private OnlineHarness h;
    private final List<Boolean> results = new ArrayList<>();

    @BeforeEach
    void setUp() {
        h = new OnlineHarness(dir);
    }

    private Path accountDir() {
        return h.accountsRoot.resolve(OnlineHarness.ME.toString());
    }

    private void loginWithAMessage() {
        h.login();
        h.friends(BOB);
        h.receive(new S2C.Message("srv-1", BOB, 1L, "hi", null, null));
    }

    @Test
    void acceptTermsTurnsConsentOnAndTheClientConnects() {
        h.settings = h.settings.withOnlineConsent(false);
        h.tick(5);
        assertEquals(OnlineStatus.OFF, h.online.status());
        assertFalse(h.online.gate().allowed());
        assertEquals(0, h.transport.connects);

        h.online.acceptTerms();
        assertTrue(h.settings.onlineConsent());
        assertTrue(h.online.gate().allowed());
        h.tick(1);
        assertEquals(1, h.transport.connects);
    }

    @Test
    void deleteAccountWhileOfflineDoesNothing() {
        assertFalse(h.online.deleteAccount(results::add));
        assertTrue(h.sent().isEmpty());
        assertTrue(results.isEmpty());
    }

    @Test
    void deleteAccountRemovesLocalDataTurnsConsentOffAndCallsDoneOnce() {
        loginWithAMessage();
        assertTrue(Files.isDirectory(accountDir()));

        assertTrue(h.online.deleteAccount(results::add));
        C2S.DeleteAccount d = h.sent(C2S.DeleteAccount.class).getFirst();
        assertTrue(results.isEmpty());

        h.receive(new S2C.Ok(d.id()));
        h.receive(new S2C.Closing(S2C.Closing.Reason.DELETED));
        h.tick(5);
        assertEquals(List.of(true), results);
        assertFalse(Files.exists(accountDir()));
        assertFalse(h.settings.onlineConsent());
        assertTrue(h.online.messages().isEmpty());
        assertTrue(h.online.contacts().friends().isEmpty());
    }

    @Test
    void deleteAccountAlsoFinishesOnClosingDeletedAlone() {
        loginWithAMessage();
        assertTrue(h.online.deleteAccount(results::add));
        h.receive(new S2C.Closing(S2C.Closing.Reason.DELETED));
        h.tick(5);
        assertEquals(List.of(true), results);
        assertFalse(Files.exists(accountDir()));
    }

    @Test
    void deleteRefusedByServerReportsFailure() {
        loginWithAMessage();
        assertTrue(h.online.deleteAccount(results::add));
        int id = h.sent(C2S.DeleteAccount.class).getFirst().id();
        h.receive(new S2C.Error(id, ErrorCode.RATE_LIMITED));
        h.tick(5);
        assertEquals(List.of(false), results);
        assertTrue(Files.isDirectory(accountDir()));
        assertTrue(h.settings.onlineConsent());
        assertTrue(h.online.deleteAccount(results::add), "may ask again");
    }

    @Test
    void deleteInterruptedByADroppedConnectionReportsFailureOnce() {
        loginWithAMessage();
        assertTrue(h.online.deleteAccount(results::add));
        h.transport.drop();
        h.tick(100);
        assertEquals(List.of(false), results);
        assertTrue(Files.isDirectory(accountDir()));
    }

    @Test
    void unsolicitedClosingDeletedRemovesLocalData() {
        loginWithAMessage();
        h.receive(new S2C.Closing(S2C.Closing.Reason.DELETED));
        assertFalse(Files.exists(accountDir()));
        assertTrue(h.online.messages().isEmpty());
        assertTrue(h.online.contacts().friends().isEmpty());
        assertFalse(h.settings.onlineConsent());
    }

    @Test
    void tickDrivesTheClientAndReconnectNowLeavesReplaced() {
        h.login();
        assertEquals(OnlineStatus.ONLINE, h.online.status());
        h.receive(new S2C.Closing(S2C.Closing.Reason.REPLACED));
        assertEquals(OnlineStatus.REPLACED, h.online.status());
        h.tick(100);
        assertEquals(1, h.transport.connects);
        h.online.reconnectNow();
        h.tick(1);
        assertEquals(2, h.transport.connects);
    }

    @Test
    void switchingToAnotherUsernameHidesThePreviousAccountsData() {
        loginWithAMessage();
        assertEquals(1, h.online.messages().orElseThrow().thread(BOB).size());
        assertEquals(1, h.online.contacts().friends().size());

        h.username = "SomeoneElse";
        h.tick(1);
        assertTrue(h.online.messages().isEmpty());
        assertTrue(h.online.contacts().friends().isEmpty());

        h.username = "me";
        h.tick(1);
        assertTrue(h.online.messages().isEmpty());
        h.transport.open();
        h.receive(new S2C.Welcome(OnlineHarness.ME, "Me", "tok-again"));
        assertEquals(1, h.online.messages().orElseThrow().thread(BOB).size());
    }

    @Test
    void switchingAccountMidSessionSendsAndStoresNothingUnderTheWrongAccount() {
        UUID other = UUID.fromString("00000000-0000-0000-0000-0000000000c0");
        loginWithAMessage();
        h.online.messenger().sendText(BOB, "in flight when the account changes");
        int closesBefore = h.transport.closes;

        h.username = "Other";
        h.tick(1);
        assertTrue(h.transport.closes > closesBefore);
        assertTrue(h.online.messages().isEmpty());
        MessageStore old = new MessageStore(accountDir());
        assertEquals(ChatMessage.Status.FAILED, old.thread(BOB).getLast().status());

        int sentBefore = h.transport.sent.size();
        h.transport.listeners.getFirst().onText(com.elongatedorange.ophone.protocol.Codec.encode(
                new S2C.Message("srv-late", BOB, 2L, "late", null, null)));
        h.transport.listeners.getFirst().onText(com.elongatedorange.ophone.protocol.Codec.encode(
                new S2C.Sent(old.thread(BOB).getLast().id(), "srv-x", 3L)));
        assertEquals(sentBefore, h.transport.sent.size(), "no Ack on behalf of the old account");
        assertEquals(2, new MessageStore(accountDir()).thread(BOB).size());

        int before = h.transport.connects;
        for (int i = 0; i < 2000 && h.transport.connects == before; i++) {
            h.tick(1);
        }
        h.transport.open();
        assertEquals(new C2S.Hello(ProtocolVersion.CURRENT, OnlineHarness.VERSION, "Other", null), h.transport.lastSent());
        h.online.messenger().sendText(BOB, "before my Welcome");
        assertTrue(h.sent(C2S.Send.class).stream().noneMatch(x -> x.text().equals("before my Welcome")));

        h.receive(new S2C.Welcome(other, "Other", "tok-other"));
        h.friends(BOB);
        h.receive(new S2C.Message("srv-2", BOB, 4L, "for Other", null, null));
        assertEquals(List.of("for Other"), h.online.messages().orElseThrow().thread(BOB).stream()
                .map(ChatMessage::text).toList());
        assertEquals(2, new MessageStore(accountDir()).thread(BOB).size(), "nothing new under the old account");
    }

    @Test
    void gateDisallowedHidesMessagesAndContacts() {
        loginWithAMessage();
        h.settings = h.settings.withOnlineConsent(false);
        assertTrue(h.online.messages().isEmpty());
        assertTrue(h.online.contacts().friends().isEmpty());
        assertTrue(h.online.contacts().nameOf(BOB).isEmpty());

        int before = h.sent().size();
        h.online.messenger().sendText(BOB, "typed while off");
        h.online.messenger().report(BOB, "r");
        assertEquals(before, h.sent().size());

        h.settings = h.settings.withOnlineConsent(true);
        assertEquals(1, h.online.messages().orElseThrow().thread(BOB).size(), "nothing was stored meanwhile");
    }

    @Test
    void sameUsernameSeesItsThreadsBeforeTheFirstWelcome() {
        loginWithAMessage();
        OnlineHarness later = new OnlineHarness(dir);
        assertEquals(List.of(BOB), later.online.messages().orElseThrow().threads());

        later.username = "Stranger";
        later.tick(1);
        assertTrue(later.online.messages().isEmpty());
    }

    @Test
    void ambiguousRecordedNameBindsNothingUntilWelcome() throws Exception {
        loginWithAMessage();
        Path twin = h.accountsRoot.resolve(UUID.randomUUID().toString());
        Files.createDirectories(twin);
        Files.writeString(twin.resolve("account.json"), "{\"name\":\"ME\"}");
        OnlineHarness later = new OnlineHarness(dir);
        assertTrue(later.online.messages().isEmpty());
        later.login();
        assertEquals(List.of(BOB), later.online.messages().orElseThrow().threads());
    }

    @Test
    void sendWhileBoundToNothingStoresNothing() throws Exception {
        assertTrue(h.online.messages().isEmpty());
        h.online.messenger().sendText(BOB, "hello?");
        h.online.messenger().retry(BOB, "x");
        h.online.messenger().report(BOB, "r");
        assertTrue(h.sent().isEmpty());
        assertTrue(h.online.messages().isEmpty());
        assertFalse(Files.exists(h.accountsRoot));
    }

    @Test
    void throwingStatusListenerIsIsolated() {
        h.client.onStatus(s -> { throw new IllegalStateException("boom"); });
        h.client.onMessage(m -> { throw new IllegalStateException("boom"); });
        loginWithAMessage();
        assertEquals(1, h.online.messages().orElseThrow().thread(BOB).size());
        h.online.messenger().sendText(BOB, "x");
        h.transport.drop();
        assertEquals(ChatMessage.Status.FAILED, h.online.messages().orElseThrow().thread(BOB).getLast().status());
    }
}
