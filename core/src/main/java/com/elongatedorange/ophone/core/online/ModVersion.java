package com.elongatedorange.ophone.core.online;

import java.util.regex.Pattern;

final class ModVersion {
    private static final Pattern FORMAT = Pattern.compile("[0-9]{1,9}([.][0-9]{1,9})*");

    private ModVersion() {}

    static boolean atLeast(String version, String wanted) {
        int[] have = parse(version);
        int[] want = parse(wanted);
        if (have == null || want == null) {
            return false;
        }
        for (int i = 0; i < Math.max(have.length, want.length); i++) {
            int a = i < have.length ? have[i] : 0;
            int b = i < want.length ? want[i] : 0;
            if (a != b) {
                return a > b;
            }
        }
        return true;
    }

    private static int[] parse(String version) {
        if (version == null || !FORMAT.matcher(version).matches()) {
            return null;
        }
        String[] parts = version.split("[.]");
        int[] out = new int[parts.length];
        for (int i = 0; i < parts.length; i++) {
            out[i] = Integer.parseInt(parts[i]);
        }
        return out;
    }
}
