package com.elongatedorange.ophone.core.secure;

import java.util.Locale;
import java.util.Optional;
import java.util.SortedSet;
import java.util.TreeSet;
import java.util.UUID;
import java.util.regex.Pattern;

public final class CallProof {
    private static final String DOMAIN = "oPhone/call/v1";
    private static final String ATTRIBUTE = "a=fingerprint:";
    private static final Pattern LINE_BREAK = Pattern.compile("\\r\\n|\\r|\\n");
    private static final Pattern SPACES = Pattern.compile("\\s+");
    private static final Pattern ALGORITHM = Pattern.compile("[A-Za-z0-9-]+");
    private static final Pattern HEX = Pattern.compile("[0-9A-Fa-f]{2}(:[0-9A-Fa-f]{2})*");

    private CallProof() {
    }

    public static Optional<byte[]> sign(Identity me, String callId, UUID from, UUID to, String kind, String sdp) {
        return signedForm(callId, from, to, kind, sdp).map(me::sign);
    }

    public static boolean verify(byte[] signKey, String callId, UUID from, UUID to, String kind, String sdp,
            byte[] proof) {
        return signedForm(callId, from, to, kind, sdp)
                .map(form -> Identity.verify(signKey, form, proof))
                .orElse(false);
    }

    static Optional<SortedSet<String>> fingerprints(String sdp) {
        if (sdp == null) {
            return Optional.empty();
        }
        SortedSet<String> found = new TreeSet<>();
        for (String line : LINE_BREAK.split(sdp)) {
            String trimmed = line.strip();
            if (!trimmed.regionMatches(true, 0, ATTRIBUTE, 0, ATTRIBUTE.length())) {
                continue;
            }
            String[] parts = SPACES.split(trimmed.substring(ATTRIBUTE.length()).strip());
            if (parts.length != 2 || !ALGORITHM.matcher(parts[0]).matches() || !HEX.matcher(parts[1]).matches()) {
                return Optional.empty();
            }
            found.add(parts[0].toLowerCase(Locale.ROOT) + " " + parts[1].toUpperCase(Locale.ROOT));
        }
        return found.isEmpty() ? Optional.empty() : Optional.of(found);
    }

    private static Optional<byte[]> signedForm(String callId, UUID from, UUID to, String kind, String sdp) {
        if (callId == null || from == null || to == null || kind == null) {
            return Optional.empty();
        }
        return fingerprints(sdp).map(found -> {
            Framing framing = Framing.of(DOMAIN).text(callId).id(from).id(to).text(kind).number(found.size());
            found.forEach(framing::text);
            return framing.toBytes();
        });
    }
}
