package com.elongatedorange.ophone.core.secure;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.elongatedorange.ophone.core.data.LoadOutcome;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.SecureRandom;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicLong;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class PinsTest {
    private static final SecureRandom RANDOM = new SecureRandom();
    private static final UUID BOB = UUID.randomUUID();
    private static final UUID CAROL = UUID.randomUUID();

    @TempDir
    Path dir;

    private final AtomicLong now = new AtomicLong(1000);

    private Path file() {
        return dir.resolve("account").resolve("pins.json");
    }

    private Pins pins() {
        return Pins.load(file(), now::get);
    }

    private static PublicIdentity bundle() {
        return Identity.generate(RANDOM).publicBundle();
    }

    @Test
    void startsEmptyWhenThereIsNoFile() {
        Pins pins = pins();
        assertEquals(LoadOutcome.MISSING, pins.loadOutcome());
        assertEquals(Optional.empty(), pins.pinned(BOB));
        assertEquals(Optional.empty(), pins.pin(BOB));
    }

    @Test
    void firstSightingPins() {
        Pins pins = pins();
        PublicIdentity bob = bundle();
        assertEquals(Pins.Outcome.FIRST, pins.observe(BOB, bob));
        assertEquals(Optional.of(bob), pins.pinned(BOB));
        Pins.Pin pin = pins.pin(BOB).orElseThrow();
        assertFalse(pin.verified());
        assertEquals(1000, pin.firstSeen());
        assertTrue(pins.persisted());
    }

    @Test
    void sameKeyAgainIsSameAndKeepsVerifiedAndFirstSeen() {
        Pins pins = pins();
        PublicIdentity bob = bundle();
        pins.observe(BOB, bob);
        assertTrue(pins.setVerified(BOB, true));
        now.set(5000);
        PublicIdentity copy = new PublicIdentity(bob.sealKey(), bob.signKey(), bob.sealKeySignature());
        assertEquals(Pins.Outcome.SAME, pins.observe(BOB, copy));
        assertTrue(pins.pin(BOB).orElseThrow().verified());
        assertEquals(1000, pins.pin(BOB).orElseThrow().firstSeen());
    }

    @Test
    void changedKeyRePinsAndClearsVerified() {
        Pins pins = pins();
        PublicIdentity old = bundle();
        PublicIdentity fresh = bundle();
        pins.observe(BOB, old);
        pins.setVerified(BOB, true);
        now.set(7000);
        assertEquals(Pins.Outcome.CHANGED, pins.observe(BOB, fresh));
        assertEquals(Optional.of(fresh), pins.pinned(BOB));
        assertFalse(pins.pin(BOB).orElseThrow().verified());
        assertEquals(7000, pins.pin(BOB).orElseThrow().firstSeen());
        assertEquals(Pins.Outcome.SAME, pins.observe(BOB, fresh));
        assertEquals(Pins.Outcome.CHANGED, pins.observe(BOB, old));
    }

    @Test
    void aChangedSealKeyAloneIsAChange() {
        Pins pins = pins();
        Identity bob = Identity.generate(RANDOM);
        Identity rotated = Identity.restore(Identity.generate(RANDOM).sealPrivate(), bob.signSeed(), bob.signKey());
        pins.observe(BOB, bob.publicBundle());
        pins.setVerified(BOB, true);
        assertTrue(rotated.publicBundle().valid());
        assertEquals(Pins.Outcome.CHANGED, pins.observe(BOB, rotated.publicBundle()));
        assertFalse(pins.pin(BOB).orElseThrow().verified());
    }

    @Test
    void anInvalidBundleIsRejectedAndNeverPinned() {
        Pins pins = pins();
        PublicIdentity honest = bundle();
        PublicIdentity other = bundle();
        PublicIdentity forged = new PublicIdentity(other.sealKey(), honest.signKey(), honest.sealKeySignature());
        assertEquals(Pins.Outcome.REJECTED, pins.observe(BOB, forged));
        assertEquals(Optional.empty(), pins.pinned(BOB));
        assertEquals(Pins.Outcome.REJECTED, pins.observe(BOB, null));
        assertFalse(Files.exists(file()));
        pins.observe(BOB, honest);
        pins.setVerified(BOB, true);
        assertEquals(Pins.Outcome.REJECTED, pins.observe(BOB, forged));
        assertEquals(Optional.of(honest), pins.pinned(BOB));
        assertTrue(pins.pin(BOB).orElseThrow().verified());
    }

    @Test
    void verifiedCanBeSetAndClearedOnlyForPinnedContacts() {
        Pins pins = pins();
        assertFalse(pins.setVerified(BOB, true));
        assertEquals(Optional.empty(), pins.pin(BOB));
        pins.observe(BOB, bundle());
        assertTrue(pins.setVerified(BOB, true));
        assertTrue(pins.pin(BOB).orElseThrow().verified());
        assertTrue(pins.setVerified(BOB, false));
        assertFalse(pins.pin(BOB).orElseThrow().verified());
    }

    @Test
    void forgetRemovesThePinSoTheNextSightingIsFirst() {
        Pins pins = pins();
        PublicIdentity bob = bundle();
        pins.observe(BOB, bob);
        pins.observe(CAROL, bundle());
        assertTrue(pins.forget(BOB));
        assertFalse(pins.forget(BOB));
        assertEquals(Optional.empty(), pins.pinned(BOB));
        assertTrue(pins.pinned(CAROL).isPresent());
        assertEquals(Optional.empty(), pins().pinned(BOB));
        assertEquals(Pins.Outcome.FIRST, pins.observe(BOB, bob));
    }

    @Test
    void everythingSurvivesAReload() {
        Pins pins = pins();
        PublicIdentity bob = bundle();
        PublicIdentity carol = bundle();
        pins.observe(BOB, bob);
        now.set(2000);
        pins.observe(CAROL, carol);
        pins.setVerified(CAROL, true);

        Pins reloaded = pins();
        assertEquals(LoadOutcome.OK, reloaded.loadOutcome());
        assertEquals(Optional.of(bob), reloaded.pinned(BOB));
        assertEquals(Optional.of(carol), reloaded.pinned(CAROL));
        assertFalse(reloaded.pin(BOB).orElseThrow().verified());
        assertTrue(reloaded.pin(CAROL).orElseThrow().verified());
        assertEquals(1000, reloaded.pin(BOB).orElseThrow().firstSeen());
        assertEquals(2000, reloaded.pin(CAROL).orElseThrow().firstSeen());
        assertEquals(Pins.Outcome.SAME, reloaded.observe(BOB, bob));
        assertEquals(Pins.Outcome.CHANGED, reloaded.observe(CAROL, bob));
        assertFalse(pins().pin(CAROL).orElseThrow().verified());
    }

    @Test
    void fileIsVersionedJsonWithoutATempFileLeftBehind() throws IOException {
        Pins pins = pins();
        pins.observe(BOB, bundle());
        JsonObject json = JsonParser.parseString(Files.readString(file())).getAsJsonObject();
        assertEquals(1, json.get("version").getAsInt());
        assertTrue(json.getAsJsonObject("pins").has(BOB.toString()));
        assertFalse(Files.exists(file().resolveSibling("pins.json.tmp")));
    }

    private void assertResetCorrupt(String text) throws IOException {
        Files.createDirectories(file().getParent());
        Files.writeString(file(), text);
        Pins pins = pins();
        assertEquals(LoadOutcome.RESET_CORRUPT, pins.loadOutcome(), text);
        assertEquals(Optional.empty(), pins.pinned(BOB));
        assertEquals(text, Files.readString(file().resolveSibling("pins.json.corrupt")));
        assertFalse(Files.exists(file()));
        assertEquals(Pins.Outcome.FIRST, pins.observe(BOB, bundle()));
        assertEquals(LoadOutcome.OK, pins().loadOutcome());
    }

    @Test
    void aCorruptFileIsQuarantinedAndPinsStartEmpty() throws IOException {
        assertResetCorrupt("{{{ not json");
    }

    @Test
    void wrongShapesAreCorrupt() throws IOException {
        assertResetCorrupt("");
        Files.delete(file());
        assertResetCorrupt("[]");
        Files.delete(file());
        assertResetCorrupt("{\"version\":2,\"pins\":{}}");
        Files.delete(file());
        assertResetCorrupt("{\"version\":1,\"pins\":{\"not-a-uuid\":{}}}");
    }

    @Test
    void aStoredPinThatDoesNotVerifyMakesTheFileCorrupt() throws IOException {
        Pins pins = pins();
        PublicIdentity bob = bundle();
        pins.observe(BOB, bob);
        String text = Files.readString(file());
        JsonObject json = JsonParser.parseString(text).getAsJsonObject();
        JsonObject entry = json.getAsJsonObject("pins").getAsJsonObject(BOB.toString());
        entry.addProperty("sealKey", java.util.Base64.getEncoder().encodeToString(bundle().sealKey()));
        Files.delete(file());
        assertResetCorrupt(json.toString());
    }

    @Test
    void aChangedKeyOwesANoticeUntilItIsGivenAndAFirstKeyOwesNone() {
        Pins pins = pins();
        pins.observe(BOB, bundle());
        pins.observe(CAROL, bundle());
        assertTrue(pins.noticesDue().isEmpty());
        assertFalse(JsonParser.parseString(read()).toString().contains("noticeDue"));

        pins.observe(BOB, bundle());
        assertEquals(java.util.Set.of(BOB), pins.noticesDue());
        pins.setVerified(BOB, true);
        assertEquals(java.util.Set.of(BOB), pins().noticesDue(), "owed across a restart and a verify");

        Pins later = pins();
        later.noticed(BOB);
        later.noticed(CAROL);
        assertTrue(later.noticesDue().isEmpty());
        assertTrue(pins().noticesDue().isEmpty());
        assertTrue(pins().pin(BOB).orElseThrow().verified());
    }

    @Test
    void aFileThatCouldNotBeReadIsLeftExactlyAsItWas() throws IOException {
        Files.createDirectories(file());
        Files.writeString(file().resolve("kept"), "still here");
        Pins pins = pins();
        assertEquals(LoadOutcome.UNREADABLE, pins.loadOutcome());

        pins.observe(BOB, bundle());
        pins.setVerified(BOB, true);
        pins.forget(BOB);

        assertFalse(pins.persisted());
        assertTrue(Files.isDirectory(file()));
        assertEquals("still here", Files.readString(file().resolve("kept")));
    }

    private String read() {
        try {
            return Files.readString(file());
        } catch (IOException e) {
            throw new java.io.UncheckedIOException(e);
        }
    }
}
