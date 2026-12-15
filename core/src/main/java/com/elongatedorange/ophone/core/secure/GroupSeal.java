package com.elongatedorange.ophone.core.secure;

import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

public final class GroupSeal {
    static final String KEY_DOMAIN = "oPhone/group-key/v1";
    private static final String BODY_DOMAIN = "oPhone/group/v1";
    private static final byte VERSION = 1;
    private static final int NONCE_AT = 1;
    private static final int BODY_AT = NONCE_AT + Aead.NONCE_LENGTH;

    public record Sealed(byte[] body, Map<UUID, byte[]> wrappedKeys) {
    }

    private GroupSeal() {
    }

    public static Sealed seal(Identity sender, UUID senderId, UUID groupId, String messageId,
            Map<UUID, PublicIdentity> members, byte[] plain, SecureRandom random) {
        byte[] messageKey = new byte[Aead.KEY_LENGTH];
        random.nextBytes(messageKey);
        byte[] body = sealBody(messageKey, groupId, senderId, messageId, plain, random);
        byte[] binding = binding(groupId, messageId, body);
        Map<UUID, byte[]> wrapped = new LinkedHashMap<>();
        for (Map.Entry<UUID, PublicIdentity> member : members.entrySet()) {
            try {
                wrapped.put(member.getKey(), Sealer.seal(KEY_DOMAIN, sender, senderId, member.getValue().sealKey(),
                        member.getKey(), binding, messageKey, random));
            } catch (IllegalArgumentException unusableKey) {
            }
        }
        return new Sealed(body, Collections.unmodifiableMap(wrapped));
    }

    public static Optional<byte[]> open(Identity member, UUID memberId, PublicIdentity sender, UUID senderId,
            UUID groupId, String messageId, byte[] body, byte[] wrappedKey) {
        if (sender == null || senderId == null || groupId == null || messageId == null || body == null
                || body.length < BODY_AT + Aead.TAG_LENGTH || body[0] != VERSION) {
            return Optional.empty();
        }
        Optional<byte[]> messageKey = Sealer.open(KEY_DOMAIN, member, memberId, sender.sealKey(), senderId,
                binding(groupId, messageId, body), wrappedKey);
        if (messageKey.isEmpty() || messageKey.get().length != Aead.KEY_LENGTH) {
            return Optional.empty();
        }
        byte[] nonce = Arrays.copyOfRange(body, NONCE_AT, BODY_AT);
        return Aead.open(messageKey.get(), nonce, associated(groupId, senderId, messageId), body, BODY_AT,
                body.length - BODY_AT);
    }

    static byte[] sealBody(byte[] messageKey, UUID groupId, UUID senderId, String messageId, byte[] plain,
            SecureRandom random) {
        byte[] nonce = new byte[Aead.NONCE_LENGTH];
        random.nextBytes(nonce);
        byte[] sealed = Aead.seal(messageKey, nonce, associated(groupId, senderId, messageId), plain, 0, plain.length);
        byte[] body = new byte[BODY_AT + sealed.length];
        body[0] = VERSION;
        System.arraycopy(nonce, 0, body, NONCE_AT, Aead.NONCE_LENGTH);
        System.arraycopy(sealed, 0, body, BODY_AT, sealed.length);
        return body;
    }

    static byte[] binding(UUID groupId, String messageId, byte[] body) {
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256").digest(body);
            return Framing.of(KEY_DOMAIN).id(groupId).text(messageId).bytes(digest).toBytes();
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    private static byte[] associated(UUID groupId, UUID senderId, String messageId) {
        return Framing.of(BODY_DOMAIN).id(groupId).id(senderId).text(messageId).toBytes();
    }
}
