package com.elongatedorange.ophone.core.online;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.elongatedorange.ophone.core.online.SecureKeys.Change;
import com.elongatedorange.ophone.core.online.SecureKeys.State;
import com.elongatedorange.ophone.core.os.Notification;
import com.elongatedorange.ophone.core.secure.Identity;
import com.elongatedorange.ophone.core.secure.PublicIdentity;
import com.elongatedorange.ophone.protocol.C2S;
import com.elongatedorange.ophone.protocol.ContactState;
import com.elongatedorange.ophone.protocol.S2C;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.SecureRandom;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class SecureKeysTest {
    private static final UUID BOB = UUID.fromString("00000000-0000-0000-0000-0000000000b0");
    private static final UUID EVE = UUID.fromString("00000000-0000-0000-0000-0000000000e0");
    private static final SecureRandom RANDOM = new SecureRandom();

    @TempDir Path dir;
    private OnlineHarness h;
    private SecureKeys keys;
    private final Identity bob = Identity.generate(RANDOM);
    private final Identity bobAgain = Identity.generate(RANDOM);

    @BeforeEach
    void setUp() {
        h = new OnlineHarness(dir);
        h.transport.tellsKeys = false;
        keys = h.online.keys();
    }

    private static OnlineHarness quiet(OnlineHarness harness) {
        harness.transport.tellsKeys = false;
        return harness;
    }

    public static S2C.AccountKey entry(UUID who, PublicIdentity key) {
        Base64.Encoder b64 = Base64.getEncoder();
        return new S2C.AccountKey(who, b64.encodeToString(key.sealKey()), b64.encodeToString(key.signKey()),
                b64.encodeToString(key.sealKeySignature()));
    }

    private void told(S2C.AccountKey... list) {
        h.receive(new S2C.Keys(List.of(list)));
    }

    private Path accountDir() {
        return h.accountsRoot.resolve(OnlineHarness.ME.toString());
    }

    private void loginWithBob() {
        h.login();
        h.receive(new S2C.Contacts(List.of(new S2C.Contact(BOB, "Bob", ContactState.FRIEND))));
    }

    private PublicIdentity published(C2S.KeyPublish p) {
        Base64.Decoder b64 = Base64.getDecoder();
        return new PublicIdentity(b64.decode(p.sealKey()), b64.decode(p.signKey()),
                b64.decode(p.sealKeySignature()));
    }

    @Test
    void nothingIsMadeBeforeGoingOnline() {
        assertTrue(keys.identity().isEmpty());
        assertFalse(Files.exists(h.accountsRoot));
        assertEquals(State.UNKNOWN, keys.stateOf(BOB));
    }

    @Test
    void goingOnlineMakesAnIdentityAndPublishesItWhenTheServerHasNone() {
        h.login();
        assertTrue(Files.isRegularFile(accountDir().resolve(SecureKeys.IDENTITY_FILE)));
        PublicIdentity mine = keys.identity().orElseThrow().publicBundle();
        assertTrue(h.sent(C2S.KeyPublish.class).isEmpty(), "waits to hear what the server has");

        told(S2C.AccountKey.none(OnlineHarness.ME));

        List<C2S.KeyPublish> sent = h.sent(C2S.KeyPublish.class);
        assertEquals(1, sent.size());
        assertEquals(mine, published(sent.getFirst()));
        assertTrue(published(sent.getFirst()).valid());
    }

    @Test
    void aKeyTheServerAlreadyHasIsNotPublishedAgain() {
        h.login();
        told(entry(OnlineHarness.ME, keys.identity().orElseThrow().publicBundle()));
        assertTrue(h.sent(C2S.KeyPublish.class).isEmpty());
    }

    @Test
    void aDifferentKeyOnTheServerIsReplacedOncePerConnection() {
        h.login();
        told(entry(OnlineHarness.ME, bob.publicBundle()));
        assertEquals(1, h.sent(C2S.KeyPublish.class).size());
        told(entry(OnlineHarness.ME, bob.publicBundle()));
        told(S2C.AccountKey.none(OnlineHarness.ME));
        assertEquals(1, h.sent(C2S.KeyPublish.class).size(), "no publishing loop with a stubborn server");
        assertEquals(State.UNKNOWN, keys.stateOf(OnlineHarness.ME), "our own entry is not a contact");

        h.transport.drop();
        for (int i = 0; i < 2000 && h.transport.connects < 2; i++) {
            h.tick(1);
        }
        h.transport.open();
        h.receive(new S2C.Welcome(OnlineHarness.ME, "Me", "tok"));
        told(S2C.AccountKey.none(OnlineHarness.ME));
        assertEquals(2, h.sent(C2S.KeyPublish.class).size());
    }

    @Test
    void theSameIdentityIsUsedAfterARestart() {
        h.login();
        PublicIdentity first = keys.identity().orElseThrow().publicBundle();
        OnlineHarness again = quiet(new OnlineHarness(dir));
        again.login();
        assertEquals(first, again.online.keys().identity().orElseThrow().publicBundle());
        assertTrue(again.notifications.all().isEmpty());
    }

    @Test
    void aContactGoesFromUnknownToNoneToPinnedAndIsNeverQuietlyDowngraded() {
        loginWithBob();
        assertEquals(State.UNKNOWN, keys.stateOf(BOB), "nothing has been said about Bob yet");
        told(S2C.AccountKey.none(OnlineHarness.ME));
        assertEquals(State.UNKNOWN, keys.stateOf(BOB), "hearing about someone else says nothing about Bob");
        assertTrue(keys.keyOf(BOB).isEmpty());

        told(S2C.AccountKey.none(BOB));
        assertEquals(State.NONE, keys.stateOf(BOB));
        assertTrue(keys.keyOf(BOB).isEmpty());

        told(entry(BOB, bob.publicBundle()));
        assertEquals(State.PINNED, keys.stateOf(BOB));
        assertEquals(Optional.of(bob.publicBundle()), keys.keyOf(BOB));
        assertTrue(Files.isRegularFile(accountDir().resolve(SecureKeys.PINS_FILE)));

        told(S2C.AccountKey.none(BOB));
        assertEquals(State.DOWNGRADED, keys.stateOf(BOB));
        assertEquals(Optional.of(bob.publicBundle()), keys.keyOf(BOB));

        told(entry(BOB, bob.publicBundle()));
        assertEquals(State.PINNED, keys.stateOf(BOB));
    }

    @Test
    void pinsOutliveARestartAndASilentServer() {
        loginWithBob();
        told(entry(BOB, bob.publicBundle()));

        OnlineHarness again = quiet(new OnlineHarness(dir));
        assertEquals(State.PINNED, again.online.keys().stateOf(BOB), "known from the file before any connection");
        again.login();
        assertEquals(State.PINNED, again.online.keys().stateOf(BOB));
        again.receive(new S2C.Keys(List.of(S2C.AccountKey.none(BOB))));
        assertEquals(State.DOWNGRADED, again.online.keys().stateOf(BOB));
    }

    @Test
    void aKeyThatDoesNotCheckOutIsNotPinned() {
        loginWithBob();
        PublicIdentity forged = new PublicIdentity(bob.sealKey(), bob.signKey(),
                bobAgain.publicBundle().sealKeySignature());
        told(entry(BOB, forged));
        assertEquals(State.UNKNOWN, keys.stateOf(BOB));

        told(entry(BOB, bob.publicBundle()));
        told(entry(BOB, forged));
        assertEquals(State.PINNED, keys.stateOf(BOB));
        assertEquals(Optional.of(bob.publicBundle()), keys.keyOf(BOB));
        h.transport.receiveRaw("{\"t\":\"keys\",\"list\":[{\"uuid\":\"" + BOB + "\",\"sealKey\":\"AAAA\"}]}");
        assertEquals(State.PINNED, keys.stateOf(BOB));
    }

    @Test
    void bothPhonesShowTheSameSixtyDigitCode() throws IOException {
        loginWithBob();
        assertTrue(keys.securityCode(BOB).isEmpty());
        told(entry(BOB, bob.publicBundle()));
        String mine = keys.securityCode(BOB).orElseThrow();
        assertEquals(60, mine.length());
        assertTrue(mine.chars().allMatch(Character::isDigit));

        OnlineHarness other = quiet(new OnlineHarness(Files.createDirectories(dir.resolve("other"))));
        other.username = "Bob";
        other.login(BOB);
        other.receive(new S2C.Keys(List.of(entry(OnlineHarness.ME, keys.identity().orElseThrow().publicBundle()))));
        Identity theirs = other.online.keys().identity().orElseThrow();
        told(entry(BOB, theirs.publicBundle()));
        assertEquals(keys.securityCode(BOB).orElseThrow(),
                other.online.keys().securityCode(OnlineHarness.ME).orElseThrow());
        assertNotEquals(mine, keys.securityCode(BOB).orElseThrow());
    }

    @Test
    void verifiedIsSetByHandAndClearedWhenTheKeyChanges() {
        loginWithBob();
        keys.setVerified(BOB, true);
        assertFalse(keys.verified(BOB), "nothing to verify yet");
        told(entry(BOB, bob.publicBundle()));
        assertFalse(keys.verified(BOB));
        long before = keys.version();
        keys.setVerified(BOB, true);
        assertTrue(keys.verified(BOB));
        assertNotEquals(before, keys.version());
        assertTrue(new OnlineHarness(dir).online.keys().verified(BOB));

        told(entry(BOB, bobAgain.publicBundle()));
        assertFalse(keys.verified(BOB));
        keys.setVerified(BOB, true);
        keys.setVerified(BOB, false);
        assertFalse(keys.verified(BOB));
    }

    @Test
    void listenersHearTheFirstKeyAndEveryChange() {
        List<String> heard = new ArrayList<>();
        keys.onChange((who, change) -> heard.add(who + " " + change));
        loginWithBob();
        told(S2C.AccountKey.none(BOB));
        told(entry(BOB, bob.publicBundle()));
        told(entry(BOB, bob.publicBundle()));
        told(entry(BOB, bobAgain.publicBundle()));
        assertEquals(List.of(BOB + " " + Change.FIRST, BOB + " " + Change.CHANGED), heard);
    }

    @Test
    void aChangedKeyLeavesANoticeInThatConversation() {
        loginWithBob();
        told(entry(BOB, bob.publicBundle()));
        assertTrue(h.online.messages().orElseThrow().thread(BOB).isEmpty(), "a first key is not news");

        told(entry(BOB, bobAgain.publicBundle()));

        List<ChatMessage> thread = h.online.messages().orElseThrow().thread(BOB);
        assertEquals(1, thread.size());
        assertEquals("Bob" + CHANGED,
                thread.getFirst().text());
        assertTrue(thread.getFirst().system());
        assertFalse(thread.getFirst().mine());
        assertEquals(Optional.of(bobAgain.publicBundle()), keys.keyOf(BOB));
        assertTrue(h.sent(C2S.Ack.class).isEmpty());

        told(entry(BOB, bobAgain.publicBundle()));
        assertEquals(1, h.online.messages().orElseThrow().thread(BOB).size());
        assertEquals(1, new MessageStore(accountDir()).thread(BOB).size(), "the notice is kept");
        assertTrue(new MessageStore(accountDir()).thread(BOB).getFirst().system());
    }

    @Test
    void aChangedKeyOfAGroupMemberWhoIsNotAContactIsNotedInTheGroup() {
        UUID group = UUID.fromString("00000000-0000-0000-0000-00000000aaaa");
        loginWithBob();
        h.receive(new S2C.Groups(List.of(new S2C.Group(group, "Miners", OnlineHarness.ME, List.of(
                new S2C.GroupMember(OnlineHarness.ME, "Me"), new S2C.GroupMember(EVE, "Eve"),
                new S2C.GroupMember(BOB, "Bob"))))));
        told(entry(EVE, bob.publicBundle()), entry(BOB, bob.publicBundle()));
        told(entry(EVE, bobAgain.publicBundle()), entry(BOB, bobAgain.publicBundle()));

        MessageStore store = h.online.messages().orElseThrow();
        assertTrue(store.thread(EVE).isEmpty());
        assertEquals(List.of(GroupRoster.firstSeen(List.of("Me", "Eve", "Bob")), "Eve" + CHANGED),
                store.thread(group).stream().map(ChatMessage::text).toList());
        assertEquals(1, store.thread(BOB).size());
    }

    @Test
    void aBrokenIdentityFileIsReplacedAndThePlayerIsToldOnce() throws IOException {
        Files.createDirectories(accountDir());
        Files.writeString(accountDir().resolve(SecureKeys.IDENTITY_FILE), "{\"version\":1,\"sealPrivate\":\"no\"}");
        h.login();
        assertTrue(keys.identity().isPresent());
        List<Notification> told = h.notifications.all();
        assertEquals(1, told.size());
        assertEquals("Your oPhone security code changed.", told.getFirst().body());

        OnlineHarness again = quiet(new OnlineHarness(dir));
        again.login();
        assertTrue(again.notifications.all().isEmpty());
        assertEquals(keys.identity().orElseThrow().publicBundle(),
                again.online.keys().identity().orElseThrow().publicBundle());
    }

    @Test
    void deletingTheAccountDeletesTheIdentityAndThePins() {
        loginWithBob();
        told(entry(BOB, bob.publicBundle()));
        assertTrue(Files.exists(accountDir().resolve(SecureKeys.IDENTITY_FILE)));
        assertTrue(Files.exists(accountDir().resolve(SecureKeys.PINS_FILE)));

        h.receive(new S2C.Closing(S2C.Closing.Reason.DELETED));

        assertFalse(Files.exists(accountDir()));
        assertTrue(keys.identity().isEmpty());
        assertEquals(State.UNKNOWN, keys.stateOf(BOB));
        assertTrue(keys.keyOf(BOB).isEmpty());
    }

    @Test
    void anotherAccountOnTheSameComputerHasItsOwnIdentityAndPins() {
        loginWithBob();
        told(entry(BOB, bob.publicBundle()));
        PublicIdentity first = keys.identity().orElseThrow().publicBundle();

        h.username = "Other";
        h.tick(1);
        assertTrue(keys.identity().isEmpty());
        assertEquals(State.UNKNOWN, keys.stateOf(BOB));
        for (int i = 0; i < 2000 && h.transport.connects < 2; i++) {
            h.tick(1);
        }
        h.transport.open();
        h.receive(new S2C.Welcome(EVE, "Other", "tok"));
        assertNotEquals(first, keys.identity().orElseThrow().publicBundle());
        assertEquals(State.UNKNOWN, keys.stateOf(BOB));
    }

    @Test
    void keysAreAskedForOnlyWhenNotYetTold() {
        loginWithBob();
        keys.ask(List.of(BOB, EVE));
        assertEquals(List.of(BOB, EVE), h.sent(C2S.KeysGet.class).getLast().of());
        told(S2C.AccountKey.none(BOB));
        int before = h.sent(C2S.KeysGet.class).size();
        keys.ask(List.of(BOB));
        assertEquals(before, h.sent(C2S.KeysGet.class).size());
    }

    private static final String CHANGED = KeyNotices.CODE_CHANGED;

    private List<String> lines(MessageStore store, UUID thread) {
        return store.thread(thread).stream().map(ChatMessage::text).toList();
    }

    @Test
    void aBrokenPinsFileIsSetAsideAndThePlayerIsToldOnce() throws IOException {
        loginWithBob();
        told(entry(BOB, bob.publicBundle()));
        keys.setVerified(BOB, true);
        Files.writeString(accountDir().resolve(SecureKeys.PINS_FILE), "{\"version\":1,\"pins\":{\"x\":1}}");

        OnlineHarness again = quiet(new OnlineHarness(dir));
        assertEquals(List.of(SecureKeys.PINS_LOST), again.notifications.all().stream().map(Notification::body).toList());
        assertEquals(State.UNKNOWN, again.online.keys().stateOf(BOB));
        assertFalse(again.online.keys().verified(BOB));
        again.login();
        again.receive(new S2C.Keys(List.of(entry(BOB, bobAgain.publicBundle()))));
        assertEquals(State.PINNED, again.online.keys().stateOf(BOB));
        assertFalse(again.online.keys().verified(BOB));

        OnlineHarness third = quiet(new OnlineHarness(dir));
        assertTrue(third.notifications.all().isEmpty());
        assertEquals(Optional.of(bobAgain.publicBundle()), third.online.keys().keyOf(BOB));
    }

    @Test
    void aPinsFileThatCannotBeReadIsNeverOverwrittenAndNobodyIsTrustedInTheClear() throws IOException {
        h.login();
        Path pins = accountDir().resolve(SecureKeys.PINS_FILE);
        Files.deleteIfExists(pins);
        Files.createDirectories(pins);
        Files.writeString(pins.resolve("kept"), "still here");

        OnlineHarness again = quiet(new OnlineHarness(dir));
        SecureKeys blind = again.online.keys();
        assertEquals(List.of(SecureKeys.PINS_LOST), again.notifications.all().stream().map(Notification::body).toList());
        assertEquals(State.DOWNGRADED, blind.stateOf(BOB), "never told, so never in the clear");
        again.login();
        again.receive(new S2C.Contacts(List.of(new S2C.Contact(BOB, "Bob", ContactState.FRIEND),
                new S2C.Contact(EVE, "Eve", ContactState.FRIEND))));
        again.receive(new S2C.Keys(List.of(entry(BOB, bob.publicBundle()), S2C.AccountKey.none(EVE))));

        assertEquals(State.UNPINNED, blind.stateOf(BOB), "a key that was seen can be sealed to, but is not kept");
        assertTrue(blind.pinsUnavailable());
        assertFalse(keys.pinsUnavailable());
        assertEquals(Optional.of(bob.publicBundle()), blind.keyOf(BOB));
        assertEquals(State.DOWNGRADED, blind.stateOf(EVE));
        assertTrue(blind.keyOf(EVE).isEmpty());
        blind.setVerified(BOB, true);
        assertFalse(blind.verified(BOB));
        assertEquals(60, blind.securityCode(BOB).orElseThrow().length());
        assertTrue(Files.isDirectory(pins));
        assertEquals("still here", Files.readString(pins.resolve("kept")));

        again.receive(new S2C.Keys(List.of(entry(BOB, bobAgain.publicBundle()))));
        assertEquals(Optional.of(bobAgain.publicBundle()), blind.keyOf(BOB));
        assertEquals(List.of("Bob" + CHANGED), lines(again.online.messages().orElseThrow(), BOB));
        assertTrue(Files.isDirectory(pins));

        again.transport.drop();
        assertEquals(State.UNPINNED, blind.stateOf(BOB), "remembered for as long as the game runs");
        assertEquals(Optional.of(bobAgain.publicBundle()), blind.keyOf(BOB));
        for (int i = 0; i < 2000 && again.transport.connects < 2; i++) {
            again.tick(1);
        }
        again.transport.open();
        again.receive(new S2C.Welcome(OnlineHarness.ME, "Me", "tok"));
        again.receive(new S2C.Contacts(List.of(new S2C.Contact(BOB, "Bob", ContactState.FRIEND))));
        assertEquals(State.UNPINNED, blind.stateOf(BOB));
        again.receive(new S2C.Keys(List.of(entry(BOB, bob.publicBundle()))));
        assertEquals(Optional.of(bob.publicBundle()), blind.keyOf(BOB));
        assertEquals(List.of("Bob" + CHANGED, "Bob" + CHANGED), lines(again.online.messages().orElseThrow(), BOB),
                "a different key after reconnecting is a change like any other");
        again.receive(new S2C.Keys(List.of(S2C.AccountKey.none(BOB))));
        assertEquals(State.DOWNGRADED, blind.stateOf(BOB));

        again.username = "Other";
        again.tick(1);
        assertTrue(blind.keyOf(BOB).isEmpty(), "another account starts from nothing");
    }

    @Test
    void aKeyChangeHeardBeforeTheContactListStillLeavesItsNotice() {
        h.login();
        told(entry(BOB, bob.publicBundle()));
        told(entry(BOB, bobAgain.publicBundle()));
        assertTrue(h.online.messages().orElseThrow().thread(BOB).isEmpty());

        h.receive(new S2C.Contacts(List.of(new S2C.Contact(BOB, "Bob", ContactState.FRIEND))));
        h.tick(1);
        assertEquals(List.of("Bob" + CHANGED), lines(h.online.messages().orElseThrow(), BOB));
        h.tick(5);
        told(entry(BOB, bobAgain.publicBundle()));
        assertEquals(1, h.online.messages().orElseThrow().thread(BOB).size(), "written once");
    }

    @Test
    void aNoticeThatCouldNotBeWrittenIsOwedUntilItIs() throws IOException {
        loginWithBob();
        told(entry(BOB, bob.publicBundle()));
        Path threads = accountDir().resolve("threads");
        Files.writeString(threads, "in the way");

        told(entry(BOB, bobAgain.publicBundle()));
        h.tick(3);
        assertEquals(Optional.of(bobAgain.publicBundle()), keys.keyOf(BOB));
        assertTrue(Files.isRegularFile(threads));

        Files.delete(threads);
        OnlineHarness again = quiet(new OnlineHarness(dir));
        again.login();
        again.receive(new S2C.Contacts(List.of(new S2C.Contact(BOB, "Bob", ContactState.FRIEND))));
        again.tick(1);
        assertEquals(List.of("Bob" + CHANGED), lines(again.online.messages().orElseThrow(), BOB));

        OnlineHarness third = quiet(new OnlineHarness(dir));
        third.login();
        third.receive(new S2C.Contacts(List.of(new S2C.Contact(BOB, "Bob", ContactState.FRIEND))));
        third.tick(3);
        assertEquals(1, third.online.messages().orElseThrow().thread(BOB).size(), "owed once, paid once");
    }

    @Test
    void aKeyChangeIsNotedInAnExistingConversationWithSomeoneWhoIsNoLongerAContact() {
        h.login();
        MessageStore store = h.online.messages().orElseThrow();
        store.append(EVE, new ChatMessage("old", false, 1L, "from before", null, ChatMessage.Status.RECEIVED), null);
        told(entry(EVE, bob.publicBundle()));
        told(entry(EVE, bobAgain.publicBundle()));
        h.tick(1);
        assertEquals(List.of("from before", Messenger.UNKNOWN + CHANGED), lines(store, EVE));
    }

    @Test
    void aListenerThatThrowsIsReportedByClassOnlyAndTheOthersStillHear() {
        List<String> problems = new ArrayList<>();
        List<Change> heard = new ArrayList<>();
        keys.onProblem(problems::add);
        keys.onChange((who, change) -> {
            throw new IllegalStateException(Base64.getEncoder().encodeToString(bob.sealKey()));
        });
        keys.onChange((who, change) -> heard.add(change));
        loginWithBob();
        told(entry(BOB, bob.publicBundle()));
        assertEquals(List.of(Change.FIRST), heard);
        assertEquals(1, problems.size());
        assertTrue(problems.getFirst().contains("IllegalStateException"));
        assertFalse(problems.getFirst().contains(Base64.getEncoder().encodeToString(bob.sealKey())));
    }

    @Test
    void pinsDeletedByHandAreReportedOnceLikeAReset() throws IOException {
        loginWithBob();
        told(entry(BOB, bob.publicBundle()));
        keys.setVerified(BOB, true);
        Files.delete(accountDir().resolve(SecureKeys.PINS_FILE));

        OnlineHarness again = quiet(new OnlineHarness(dir));
        assertEquals(List.of(SecureKeys.PINS_LOST), again.notifications.all().stream().map(Notification::body).toList());
        assertFalse(again.online.keys().verified(BOB));

        OnlineHarness third = quiet(new OnlineHarness(dir));
        assertTrue(third.notifications.all().isEmpty(), "told once");
    }

    @Test
    void anAccountThatHasNotSeenAnyKeyYetHasNotLostAnything() {
        h.login();
        assertTrue(Files.isRegularFile(accountDir().resolve(SecureKeys.IDENTITY_FILE)));

        OnlineHarness again = quiet(new OnlineHarness(dir));
        assertTrue(again.notifications.all().isEmpty());
    }
}
