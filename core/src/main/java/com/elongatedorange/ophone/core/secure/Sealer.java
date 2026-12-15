package com.elongatedorange.ophone.core.secure;

import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.util.Arrays;
import java.util.Optional;
import java.util.UUID;

public final class Sealer {
    public static final int OVERHEAD = 1 + Curves.KEY_LENGTH + Aead.NONCE_LENGTH + Aead.TAG_LENGTH;
    private static final byte VERSION = 1;
    private static final String DOMAIN = "oPhone/seal/v1";
    private static final String NOTE_DOMAIN = "oPhone/live/v1";
    private static final byte[] NO_BINDING = new byte[0];
    private static final int KEY_AT = 1;
    private static final int NONCE_AT = KEY_AT + Curves.KEY_LENGTH;
    private static final int BODY_AT = NONCE_AT + Aead.NONCE_LENGTH;

    private Sealer() {
    }

    public static byte[] seal(Identity sender, UUID senderId, PublicIdentity recipient, UUID recipientId,
            String messageId, byte[] plain, SecureRandom random) {
        return seal(DOMAIN, sender, senderId, recipient.sealKey(), recipientId,
                messageId.getBytes(StandardCharsets.UTF_8), plain, random);
    }

    public static Optional<byte[]> open(Identity recipient, UUID recipientId, PublicIdentity sender, UUID senderId,
            String messageId, byte[] sealed) {
        if (sender == null || messageId == null) {
            return Optional.empty();
        }
        return open(DOMAIN, recipient, recipientId, sender.sealKey(), senderId,
                messageId.getBytes(StandardCharsets.UTF_8), sealed);
    }

    public static byte[] sealNote(Identity sender, UUID senderId, PublicIdentity recipient, UUID recipientId,
            byte[] plain, SecureRandom random) {
        return seal(NOTE_DOMAIN, sender, senderId, recipient.sealKey(), recipientId, NO_BINDING, plain, random);
    }

    public static Optional<byte[]> openNote(Identity recipient, UUID recipientId, PublicIdentity sender,
            UUID senderId, byte[] sealed) {
        if (sender == null) {
            return Optional.empty();
        }
        return open(NOTE_DOMAIN, recipient, recipientId, sender.sealKey(), senderId, NO_BINDING, sealed);
    }

    static byte[] seal(String domain, Identity sender, UUID senderId, byte[] recipientKey, UUID recipientId,
            byte[] binding, byte[] plain, SecureRandom random) {
        byte[] oneTimePrivate = Curves.x25519Private(random);
        byte[] oneTimePublic = Curves.x25519Public(oneTimePrivate);
        byte[] fresh = Curves.x25519(oneTimePrivate, recipientKey).orElseThrow(Sealer::unusable);
        byte[] lasting = sender.agree(recipientKey).orElseThrow(Sealer::unusable);
        byte[] context = context(domain, oneTimePublic, sender.sealKey(), recipientKey, senderId, recipientId, binding);
        byte[] key = key(domain, fresh, lasting, context);
        byte[] nonce = new byte[Aead.NONCE_LENGTH];
        random.nextBytes(nonce);
        byte[] body = Aead.seal(key, nonce, context, plain, 0, plain.length);
        byte[] out = new byte[BODY_AT + body.length];
        out[0] = VERSION;
        System.arraycopy(oneTimePublic, 0, out, KEY_AT, Curves.KEY_LENGTH);
        System.arraycopy(nonce, 0, out, NONCE_AT, Aead.NONCE_LENGTH);
        System.arraycopy(body, 0, out, BODY_AT, body.length);
        return out;
    }

    static Optional<byte[]> open(String domain, Identity recipient, UUID recipientId, byte[] senderKey, UUID senderId,
            byte[] binding, byte[] sealed) {
        if (recipient == null || recipientId == null || senderKey == null || senderId == null || binding == null
                || sealed == null || sealed.length < OVERHEAD || sealed[0] != VERSION) {
            return Optional.empty();
        }
        byte[] oneTimePublic = Arrays.copyOfRange(sealed, KEY_AT, NONCE_AT);
        byte[] nonce = Arrays.copyOfRange(sealed, NONCE_AT, BODY_AT);
        Optional<byte[]> fresh = recipient.agree(oneTimePublic);
        Optional<byte[]> lasting = recipient.agree(senderKey);
        if (fresh.isEmpty() || lasting.isEmpty()) {
            return Optional.empty();
        }
        byte[] context = context(domain, oneTimePublic, senderKey, recipient.sealKey(), senderId, recipientId, binding);
        byte[] key = key(domain, fresh.get(), lasting.get(), context);
        return Aead.open(key, nonce, context, sealed, BODY_AT, sealed.length - BODY_AT);
    }

    private static byte[] context(String domain, byte[] oneTimePublic, byte[] senderKey, byte[] recipientKey,
            UUID senderId, UUID recipientId, byte[] binding) {
        return Framing.of(domain)
                .bytes(oneTimePublic)
                .bytes(senderKey)
                .bytes(recipientKey)
                .id(senderId)
                .id(recipientId)
                .bytes(binding)
                .toBytes();
    }

    private static byte[] key(String domain, byte[] fresh, byte[] lasting, byte[] context) {
        byte[] secret = new byte[fresh.length + lasting.length];
        System.arraycopy(fresh, 0, secret, 0, fresh.length);
        System.arraycopy(lasting, 0, secret, fresh.length, lasting.length);
        return Hkdf.derive(domain.getBytes(StandardCharsets.UTF_8), secret, context, Aead.KEY_LENGTH);
    }

    private static IllegalArgumentException unusable() {
        return new IllegalArgumentException("recipient key cannot be used");
    }
}
