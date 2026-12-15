package com.elongatedorange.ophone.core.secure;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class GroupSealTest {
    private static final SecureRandom RANDOM = new SecureRandom();
    private static final UUID GROUP = UUID.randomUUID();
    private static final UUID SENDER_ID = UUID.randomUUID();
    private static final Identity SENDER = Identity.generate(RANDOM);
    private static final Map<UUID, Identity> MEMBERS = new LinkedHashMap<>();
    private static final byte[] PLAIN = "hello group".getBytes(StandardCharsets.UTF_8);

    static {
        for (int i = 0; i < 16; i++) {
            MEMBERS.put(UUID.randomUUID(), Identity.generate(RANDOM));
        }
    }

    private static Map<UUID, PublicIdentity> bundles() {
        Map<UUID, PublicIdentity> out = new LinkedHashMap<>();
        MEMBERS.forEach((id, identity) -> out.put(id, identity.publicBundle()));
        return out;
    }

    private static GroupSeal.Sealed sealed(String messageId, byte[] plain) {
        return GroupSeal.seal(SENDER, SENDER_ID, GROUP, messageId, bundles(), plain, RANDOM);
    }

    private static Optional<byte[]> opened(UUID memberId, String messageId, byte[] body, byte[] wrappedKey) {
        return GroupSeal.open(
                MEMBERS.get(memberId), memberId, SENDER.publicBundle(), SENDER_ID, GROUP, messageId, body, wrappedKey);
    }

    private static UUID first() {
        return MEMBERS.keySet().iterator().next();
    }

    @Test
    void everyMemberOpens() {
        GroupSeal.Sealed sealed = sealed("g-1", PLAIN);
        assertEquals(MEMBERS.keySet(), sealed.wrappedKeys().keySet());
        for (UUID member : MEMBERS.keySet()) {
            assertArrayEquals(PLAIN, opened(member, "g-1", sealed.body(), sealed.wrappedKeys().get(member)).orElseThrow());
        }
    }

    @Test
    void bodyIsSealedOnceAndIsNotThePlainText() {
        GroupSeal.Sealed sealed = sealed("g-1", PLAIN);
        assertEquals(1 + 12 + PLAIN.length + 16, sealed.body().length);
        assertEquals(1, sealed.body()[0]);
        for (byte[] wrapped : sealed.wrappedKeys().values()) {
            assertEquals(32 + Sealer.OVERHEAD, wrapped.length);
        }
    }

    @Test
    void emptyAndLargeContentRoundTrip() {
        for (int size : new int[] {0, 300 * 1024}) {
            byte[] plain = new byte[size];
            RANDOM.nextBytes(plain);
            GroupSeal.Sealed sealed = sealed("g-size", plain);
            assertArrayEquals(plain, opened(first(), "g-size", sealed.body(), sealed.wrappedKeys().get(first())).orElseThrow());
        }
    }

    @Test
    void aNonMemberCannotOpenWithAnyWrappedKey() {
        GroupSeal.Sealed sealed = sealed("g-1", PLAIN);
        Identity outsider = Identity.generate(RANDOM);
        UUID outsiderId = UUID.randomUUID();
        for (Map.Entry<UUID, byte[]> entry : sealed.wrappedKeys().entrySet()) {
            assertTrue(GroupSeal.open(
                            outsider, outsiderId, SENDER.publicBundle(), SENDER_ID, GROUP, "g-1", sealed.body(),
                            entry.getValue())
                    .isEmpty());
            assertTrue(GroupSeal.open(
                            outsider, entry.getKey(), SENDER.publicBundle(), SENDER_ID, GROUP, "g-1", sealed.body(),
                            entry.getValue())
                    .isEmpty());
        }
    }

    @Test
    void oneMembersWrappedKeyDoesNotServeAnotherMember() {
        GroupSeal.Sealed sealed = sealed("g-1", PLAIN);
        UUID[] ids = MEMBERS.keySet().toArray(new UUID[0]);
        assertTrue(opened(ids[0], "g-1", sealed.body(), sealed.wrappedKeys().get(ids[1])).isEmpty());
    }

    @Test
    void aWrappedKeyDoesNotOpenAnotherMessage() {
        GroupSeal.Sealed one = sealed("g-1", PLAIN);
        GroupSeal.Sealed two = sealed("g-2", PLAIN);
        UUID member = first();
        assertTrue(opened(member, "g-2", two.body(), one.wrappedKeys().get(member)).isEmpty());
        assertTrue(opened(member, "g-1", two.body(), one.wrappedKeys().get(member)).isEmpty());
        assertTrue(opened(member, "g-2", one.body(), one.wrappedKeys().get(member)).isEmpty());
        GroupSeal.Sealed sameId = sealed("g-1", PLAIN);
        assertTrue(opened(member, "g-1", sameId.body(), one.wrappedKeys().get(member)).isEmpty());
    }

    @Test
    void wrongGroupOrSenderDoesNotOpen() {
        GroupSeal.Sealed sealed = sealed("g-1", PLAIN);
        UUID member = first();
        byte[] wrapped = sealed.wrappedKeys().get(member);
        assertTrue(GroupSeal.open(
                        MEMBERS.get(member), member, SENDER.publicBundle(), SENDER_ID, UUID.randomUUID(), "g-1",
                        sealed.body(), wrapped)
                .isEmpty());
        assertTrue(GroupSeal.open(
                        MEMBERS.get(member), member, SENDER.publicBundle(), UUID.randomUUID(), GROUP, "g-1",
                        sealed.body(), wrapped)
                .isEmpty());
        assertTrue(GroupSeal.open(
                        MEMBERS.get(member), member, Identity.generate(RANDOM).publicBundle(), SENDER_ID, GROUP, "g-1",
                        sealed.body(), wrapped)
                .isEmpty());
    }

    @Test
    void anAlteredBodyFails() {
        GroupSeal.Sealed sealed = sealed("g-1", PLAIN);
        UUID member = first();
        byte[] wrapped = sealed.wrappedKeys().get(member);
        byte[] body = sealed.body();
        for (int i = 0; i < body.length; i++) {
            byte[] altered = body.clone();
            altered[i] ^= 1;
            assertTrue(opened(member, "g-1", altered, wrapped).isEmpty(), "index " + i);
        }
        for (int length = 0; length < body.length; length++) {
            assertTrue(opened(member, "g-1", Arrays.copyOf(body, length), wrapped).isEmpty());
        }
    }

    @Test
    void anAlteredWrappedKeyFails() {
        GroupSeal.Sealed sealed = sealed("g-1", PLAIN);
        UUID member = first();
        byte[] wrapped = sealed.wrappedKeys().get(member);
        for (int i = 0; i < wrapped.length; i++) {
            byte[] altered = wrapped.clone();
            altered[i] ^= 1;
            assertTrue(opened(member, "g-1", sealed.body(), altered).isEmpty());
        }
        assertTrue(opened(member, "g-1", sealed.body(), null).isEmpty());
        assertTrue(opened(member, "g-1", null, wrapped).isEmpty());
    }

    @Test
    void aMemberCannotReuseTheMessageKeyToForgeAnotherBody() {
        GroupSeal.Sealed sealed = sealed("g-1", PLAIN);
        UUID[] ids = MEMBERS.keySet().toArray(new UUID[0]);
        byte[] messageKey = Sealer.open(
                        GroupSeal.KEY_DOMAIN, MEMBERS.get(ids[0]), ids[0], SENDER.sealKey(), SENDER_ID,
                        GroupSeal.binding(GROUP, "g-1", sealed.body()), sealed.wrappedKeys().get(ids[0]))
                .orElseThrow();
        byte[] forgedBody = GroupSeal.sealBody(messageKey, GROUP, SENDER_ID, "g-1", "forged".getBytes(StandardCharsets.UTF_8), RANDOM);
        assertTrue(opened(ids[1], "g-1", forgedBody, sealed.wrappedKeys().get(ids[1])).isEmpty());
    }

    @Test
    void membersWithUnusableKeysAreLeftOut() {
        Map<UUID, PublicIdentity> members = bundles();
        UUID broken = UUID.randomUUID();
        members.put(broken, new PublicIdentity(new byte[32], SENDER.signKey(), new byte[64]));
        GroupSeal.Sealed sealed = GroupSeal.seal(SENDER, SENDER_ID, GROUP, "g-1", members, PLAIN, RANDOM);
        assertFalse(sealed.wrappedKeys().containsKey(broken));
        assertEquals(Set.copyOf(MEMBERS.keySet()), sealed.wrappedKeys().keySet());
    }
}
