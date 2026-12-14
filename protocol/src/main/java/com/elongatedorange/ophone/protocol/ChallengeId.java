package com.elongatedorange.ophone.protocol;

import java.util.HexFormat;
import java.util.random.RandomGenerator;
import java.util.regex.Pattern;

public final class ChallengeId {
    public static final int LENGTH = 40;
    private static final Pattern FORM = Pattern.compile("0[0-9a-f]{" + (LENGTH - 1) + "}");

    private ChallengeId() {}

    public static boolean isValid(String serverId) {
        return serverId != null && FORM.matcher(serverId).matches();
    }

    public static String generate(RandomGenerator random) {
        byte[] bytes = new byte[LENGTH / 2];
        random.nextBytes(bytes);
        return "0" + HexFormat.of().formatHex(bytes).substring(1);
    }
}
