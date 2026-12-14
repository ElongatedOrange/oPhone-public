package com.elongatedorange.ophone.protocol;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

public final class IceRules {
    private static final String ANON4 = "0.0.0.0";
    private static final String ANON6 = "::";
    private static final Set<String> SDP_O_OK = Set.of("127.0.0.1", ANON4, ANON6);
    private static final Set<String> WILDCARD = Set.of(ANON4, ANON6);

    private IceRules() {}

    public static boolean candidateAllowed(String candidate) {
        List<String> t = parseRelay(candidate);
        if (t == null) {
            return false;
        }
        boolean hasRelated = t.size() > 8 && t.get(8).equals("raddr");
        return !hasRelated || (t.get(9).equals(ANON4) && t.get(11).equals("0"));
    }

    public static String sanitiseCandidate(String candidate) {
        List<String> t = parseRelay(candidate);
        if (t == null) {
            return null;
        }
        if (t.size() > 8 && t.get(8).equals("raddr")) {
            t.set(9, ANON4);
            t.set(11, "0");
        }
        return String.join(" ", t);
    }

    private static List<String> parseRelay(String c) {
        if (c == null || c.length() > Limits.CANDIDATE_MAX || !c.startsWith("candidate:")) {
            return null;
        }
        for (int i = 0; i < c.length(); i++) {
            char ch = c.charAt(i);
            if (ch < 0x20 || (ch >= 0x7f && ch <= 0x9f)) {
                return null;
            }
        }
        String[] parts = c.split(" ", -1);
        if (parts.length < 8) {
            return null;
        }
        for (String p : parts) {
            if (p.isEmpty()) {
                return null;
            }
        }
        if (parts[0].length() == "candidate:".length() || !isNumber(parts[1], Integer.MAX_VALUE)
                || !(parts[2].equalsIgnoreCase("udp") || parts[2].equalsIgnoreCase("tcp"))
                || !isNumber(parts[3], Long.MAX_VALUE) || !isIpLiteral(parts[4]) || !isNumber(parts[5], 65535)
                || !parts[6].equals("typ") || !parts[7].equals("relay")) {
            return null;
        }
        int next = 8;
        if (parts.length > 8 && parts[8].equals("raddr")) {
            if (parts.length < 12 || !isIpLiteral(parts[9]) || !parts[10].equals("rport")
                    || !isNumber(parts[11], 65535)) {
                return null;
            }
            next = 12;
        }
        if ((parts.length - next) % 2 != 0) {
            return null;
        }
        for (int i = next; i < parts.length; i += 2) {
            if (parts[i].equals("raddr") || parts[i].equals("rport") || parts[i + 1].equals("raddr")
                    || parts[i + 1].equals("rport")) {
                return null;
            }
        }
        return new ArrayList<>(List.of(parts));
    }

    private static boolean isNumber(String s, long max) {
        if (s.isEmpty() || s.length() > 19) {
            return false;
        }
        for (int i = 0; i < s.length(); i++) {
            if (s.charAt(i) < '0' || s.charAt(i) > '9') {
                return false;
            }
        }
        return Long.parseLong(s) <= max;
    }

    static boolean isIpLiteral(String s) {
        return isIpv4(s) || isIpv6(s);
    }

    private static boolean isIpv4(String s) {
        String[] parts = s.split("[.]", -1);
        if (parts.length != 4) {
            return false;
        }
        for (String p : parts) {
            if (p.isEmpty() || p.length() > 3 || (p.length() > 1 && p.charAt(0) == '0') || !isNumber(p, 255)) {
                return false;
            }
        }
        return true;
    }

    private static boolean isIpv6(String s) {
        if (s.length() < 2 || s.length() > 45) {
            return false;
        }
        int gap = s.indexOf("::");
        if (gap >= 0 && s.indexOf("::", gap + 1) >= 0) {
            return false;
        }
        if (gap < 0) {
            return ipv6Groups(s, true) == 8;
        }
        String head = s.substring(0, gap);
        String tail = s.substring(gap + 2);
        int before = head.isEmpty() ? 0 : ipv6Groups(head, false);
        int after = tail.isEmpty() ? 0 : ipv6Groups(tail, true);
        return before >= 0 && after >= 0 && before + after <= 7;
    }

    private static int ipv6Groups(String s, boolean ipv4Tail) {
        String[] parts = s.split(":", -1);
        int groups = 0;
        for (int i = 0; i < parts.length; i++) {
            String p = parts[i];
            if (ipv4Tail && i == parts.length - 1 && p.indexOf('.') >= 0) {
                if (!isIpv4(p)) {
                    return -1;
                }
                groups += 2;
                continue;
            }
            if (p.isEmpty() || p.length() > 4) {
                return -1;
            }
            for (int k = 0; k < p.length(); k++) {
                if (Character.digit(p.charAt(k), 16) < 0 || p.charAt(k) > 'f') {
                    return -1;
                }
            }
            groups++;
        }
        return groups;
    }

    public static boolean sdpAllowed(String sdp) {
        if (sdp == null || sdp.length() > Limits.SDP_MAX) {
            return false;
        }
        for (String[] l : lines(sdp)) {
            if (!lineOk(l[0])) {
                return false;
            }
        }
        return true;
    }

    public static String sanitiseSdp(String sdp) {
        if (sdp == null || sdp.length() > Limits.SDP_MAX) {
            return null;
        }
        StringBuilder out = new StringBuilder(sdp.length());
        for (String[] l : lines(sdp)) {
            String line = l[0];
            if (isCandidateLine(line) || (line.startsWith("a=rtcp:") && !lineOk(line))) {
                continue;
            }
            if (line.startsWith("c=")) {
                String[] f = line.substring(2).split(" ", -1);
                if (f.length != 3 || !f[0].equals("IN") || !(f[1].equals("IP4") || f[1].equals("IP6"))) {
                    return null;
                }
                line = "c=IN " + f[1] + " " + (f[1].equals("IP4") ? ANON4 : ANON6);
            } else if (line.startsWith("o=")) {
                String[] f = line.substring(2).split(" ", -1);
                if (f.length != 6 || !f[3].equals("IN") || !(f[4].equals("IP4") || f[4].equals("IP6"))) {
                    return null;
                }
                f[5] = f[4].equals("IP4") ? ANON4 : ANON6;
                line = "o=" + String.join(" ", f);
            }
            out.append(line).append(l[1]);
        }
        String result = out.toString();
        return result.length() > Limits.SDP_MAX ? null : result;
    }

    private static boolean isCandidateLine(String line) {
        String s = line.stripLeading();
        return s.startsWith("a=candidate") || s.startsWith("a=remote-candidates");
    }

    private static boolean lineOk(String line) {
        if (isCandidateLine(line)) {
            return false;
        }
        if (line.startsWith("c=")) {
            return line.equals("c=IN IP4 " + ANON4) || line.equals("c=IN IP6 " + ANON6);
        }
        if (line.startsWith("o=")) {
            String[] f = line.substring(2).split(" ", -1);
            return f.length == 6 && f[3].equals("IN") && (f[4].equals("IP4") || f[4].equals("IP6"))
                    && SDP_O_OK.contains(f[5]);
        }
        if (line.startsWith("a=rtcp:")) {
            String[] f = line.substring("a=rtcp:".length()).split(" ", -1);
            return f.length == 1 || (f.length == 4 && f[1].equals("IN") && (f[2].equals("IP4") || f[2].equals("IP6"))
                    && WILDCARD.contains(f[3]));
        }
        return true;
    }

    private static List<String[]> lines(String s) {
        List<String[]> out = new ArrayList<>();
        int start = 0;
        int i = 0;
        while (i < s.length()) {
            char ch = s.charAt(i);
            if (ch == '\r' || ch == '\n') {
                int end = i + (ch == '\r' && i + 1 < s.length() && s.charAt(i + 1) == '\n' ? 2 : 1);
                out.add(new String[] {s.substring(start, i), s.substring(i, end)});
                start = end;
                i = end;
            } else {
                i++;
            }
        }
        if (start < s.length()) {
            out.add(new String[] {s.substring(start), ""});
        }
        return out;
    }
}
