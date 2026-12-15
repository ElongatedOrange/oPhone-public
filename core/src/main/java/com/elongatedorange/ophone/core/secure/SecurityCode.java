package com.elongatedorange.ophone.core.secure;

import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.UUID;

public final class SecurityCode {
    public static final int GROUP_DIGITS = 5;
    public static final int HALF_DIGITS = 30;
    public static final int DIGITS = 2 * HALF_DIGITS;
    private static final String DOMAIN = "oPhone/code/v2";
    private static final int ROUNDS = 5200;
    private static final int CHUNK_BYTES = 5;
    private static final long GROUP_RANGE = 100_000L;

    private SecurityCode() {
    }

    public static String of(UUID firstId, byte[] firstSignKey, UUID secondId, byte[] secondSignKey) {
        requireKey(firstSignKey);
        requireKey(secondSignKey);
        int order = Arrays.compareUnsigned(Framing.idBytes(firstId), Framing.idBytes(secondId));
        if (order == 0) {
            order = Arrays.compareUnsigned(firstSignKey, secondSignKey);
        }
        String first = half(firstId, firstSignKey);
        String second = half(secondId, secondSignKey);
        return order <= 0 ? first + second : second + first;
    }

    public static String half(UUID id, byte[] signKey) {
        requireKey(signKey);
        MessageDigest sha = sha512();
        byte[] value = Framing.of(DOMAIN).id(id).bytes(signKey).toBytes();
        for (int i = 0; i < ROUNDS; i++) {
            sha.update(value);
            value = sha.digest(signKey);
        }
        StringBuilder digits = new StringBuilder(HALF_DIGITS);
        for (int chunk = 0; chunk < HALF_DIGITS / GROUP_DIGITS; chunk++) {
            long number = 0;
            for (int i = 0; i < CHUNK_BYTES; i++) {
                number = number << 8 | value[chunk * CHUNK_BYTES + i] & 0xFF;
            }
            digits.append(String.format("%05d", number % GROUP_RANGE));
        }
        return digits.toString();
    }

    public static List<String> groups(String digits) {
        if (digits == null || digits.isEmpty() || digits.length() % GROUP_DIGITS != 0) {
            throw new IllegalArgumentException("code length");
        }
        List<String> out = new ArrayList<>();
        for (int i = 0; i < digits.length(); i += GROUP_DIGITS) {
            out.add(digits.substring(i, i + GROUP_DIGITS));
        }
        return List.copyOf(out);
    }

    private static void requireKey(byte[] key) {
        if (key == null || key.length != Curves.KEY_LENGTH) {
            throw new IllegalArgumentException("key length");
        }
    }

    private static MessageDigest sha512() {
        try {
            return MessageDigest.getInstance("SHA-512");
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }
}
