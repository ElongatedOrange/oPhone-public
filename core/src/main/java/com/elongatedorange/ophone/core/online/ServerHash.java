package com.elongatedorange.ophone.core.online;

import java.net.IDN;
import java.net.Inet6Address;
import java.net.InetAddress;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.text.Normalizer;
import java.util.HexFormat;
import java.util.Locale;
import java.util.regex.Pattern;

public final class ServerHash {
    static final String DEFAULT_PORT = "25565";
    private static final String OCTET = "(?:25[0-5]|2[0-4][0-9]|1[0-9][0-9]|[1-9]?[0-9])";
    private static final Pattern IPV4 = Pattern.compile(OCTET + "(?:[.]" + OCTET + "){3}");
    private static final Pattern IPV6 = Pattern.compile("(?=(?:[^:]*:){2})[0-9a-f:][0-9a-f:.]*");

    private ServerHash() {}

    public static String of(String address) {
        HostPort hp = HostPort.parse(address);
        if (hp == null || hp.host == null) {
            return null;
        }
        String host = hp.host.indexOf(':') >= 0 ? "[" + hp.host + "]" : hp.host;
        String normalized = host + ":" + (hp.port.isEmpty() ? DEFAULT_PORT : hp.port);
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256").digest(normalized.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(digest);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 is required on every Java platform", e);
        }
    }

    public static String room(String address) {
        return isLocal(address) ? null : of(address);
    }

    public static String host(String address) {
        HostPort hp = HostPort.parse(address);
        return hp == null ? null : hp.host;
    }

    public static boolean isLocal(String address) {
        HostPort hp = HostPort.parse(address);
        if (hp == null || hp.host == null) {
            return false;
        }
        if (!isStrictIpLiteral(hp.host)) {
            return isLocalName(hp.host);
        }
        InetAddress ip;
        try {
            ip = InetAddress.getByName(hp.host);
        } catch (java.net.UnknownHostException | IllegalArgumentException e) {
            return false;
        }
        return ip.isLoopbackAddress() || ip.isSiteLocalAddress() || ip.isLinkLocalAddress()
                || ip.isAnyLocalAddress() || (ip instanceof Inet6Address && (ip.getAddress()[0] & 0xFE) == 0xFC);
    }

    static boolean isStrictIpLiteral(String host) {
        return IPV4.matcher(host).matches() || IPV6.matcher(host).matches();
    }

    private static final String[] LOCAL_SUFFIXES = {".localhost", ".local", ".lan", ".home.arpa", ".internal"};

    private static boolean isLocalName(String host) {
        if (host.isEmpty() || host.indexOf(':') >= 0) {
            return false;
        }
        if (host.indexOf('.') < 0) {
            return true;
        }
        for (String suffix : LOCAL_SUFFIXES) {
            if (host.endsWith(suffix)) {
                return true;
            }
        }
        return false;
    }

    private record HostPort(String host, String port) {
        static HostPort parse(String address) {
            if (address == null || address.isBlank()) {
                return null;
            }
            String a = Normalizer.normalize(address.strip(), Normalizer.Form.NFKC)
                    .replace('\u3002', '.').replace('\uFF61', '.').toLowerCase(Locale.ROOT).strip();
            if (a.isEmpty()) {
                return null;
            }
            if (a.startsWith("[")) {
                int close = a.indexOf(']');
                if (close > 0) {
                    String rest = a.substring(close + 1);
                    return new HostPort(ascii(a.substring(1, close)), rest.startsWith(":") ? rest.substring(1) : rest);
                }
                return new HostPort(ascii(a), "");
            }
            int colon = a.indexOf(':');
            if (colon >= 0 && colon == a.lastIndexOf(':')) {
                return new HostPort(ascii(a.substring(0, colon)), a.substring(colon + 1));
            }
            return new HostPort(ascii(a), "");
        }

        private static String ascii(String host) {
            String h = host;
            if (!h.chars().allMatch(c -> c < 0x80)) {
                try {
                    h = IDN.toASCII(h, IDN.ALLOW_UNASSIGNED).toLowerCase(Locale.ROOT);
                } catch (IllegalArgumentException e) {
                    return null;
                }
                if (!h.chars().allMatch(c -> c < 0x80)) {
                    return null;
                }
            }
            if (h.indexOf(':') < 0) {
                int end = h.length();
                while (end > 0 && h.charAt(end - 1) == '.') {
                    end--;
                }
                h = h.substring(0, end);
            }
            return h;
        }
    }
}
