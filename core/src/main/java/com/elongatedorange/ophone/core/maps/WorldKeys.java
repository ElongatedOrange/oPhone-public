package com.elongatedorange.ophone.core.maps;

import com.elongatedorange.ophone.core.online.ServerHash;
import com.elongatedorange.ophone.protocol.Limits;
import java.nio.charset.StandardCharsets;
import java.security.InvalidKeyException;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.regex.Pattern;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;

public final class WorldKeys {
    public static final String PRIVATE_LABEL = "Private server";
    public static final String SERVER_LABEL = "Server";
    public static final String SINGLEPLAYER_LABEL = "Single-player world";

    private static final int SECRET_MIN = 32;
    private static final int KEY_MAX = 96;
    private static final int FOLDER_MAX = 32;
    private static final Pattern KEY = Pattern.compile("[A-Za-z0-9_-]{1," + KEY_MAX + "}");
    private static final Pattern EMBEDDED_IPV4 = Pattern.compile("(?:^|[.])[0-9]{1,3}(?:[.][0-9]{1,3}){3}(?:[.]|$)");

    private WorldKeys() {}

    public static String server(byte[] secret, String address) {
        if (secret == null || secret.length < SECRET_MIN) {
            throw new IllegalArgumentException("a world key needs the install's secret");
        }
        String normalised = ServerHash.of(address);
        if (normalised == null && address != null && !address.isBlank()) {
            normalised = address.strip();
        }
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(secret, "HmacSHA256"));
            byte[] digest = mac.doFinal((normalised == null ? "" : normalised).getBytes(StandardCharsets.UTF_8));
            return "s-" + HexFormat.of().formatHex(digest).substring(0, 24);
        } catch (NoSuchAlgorithmException | InvalidKeyException e) {
            throw new IllegalStateException("HmacSHA256 is required on every Java platform", e);
        }
    }

    public static String singleplayer(String folder) {
        String name = folder == null ? "" : folder;
        StringBuilder safe = new StringBuilder();
        for (int i = 0; i < name.length() && i < FOLDER_MAX; i++) {
            char c = name.charAt(i);
            boolean ok = (c >= 'A' && c <= 'Z') || (c >= 'a' && c <= 'z') || (c >= '0' && c <= '9') || c == '_'
                    || c == '-';
            safe.append(ok ? c : '_');
        }
        return "w-" + safe + "-" + sha256(name).substring(0, 8);
    }

    public static boolean isKey(String key) {
        return key != null && KEY.matcher(key).matches();
    }

    public static String label(String address) {
        if (address == null || address.isBlank()) {
            return SERVER_LABEL;
        }
        if (ServerHash.isLocal(address)) {
            return PRIVATE_LABEL;
        }
        String host = ServerHash.host(address);
        if (host == null) {
            return SERVER_LABEL;
        }
        if (host.indexOf(':') >= 0 || host.indexOf('[') >= 0 || host.indexOf(']') >= 0 || endsInANumber(host)
                || EMBEDDED_IPV4.matcher(host).find()) {
            return SERVER_LABEL;
        }
        StringBuilder out = new StringBuilder();
        for (int i = 0; i < host.length() && out.length() < Limits.LABEL_MAX; i++) {
            char c = host.charAt(i);
            switch (Character.getType(c)) {
                case Character.CONTROL, Character.FORMAT, Character.LINE_SEPARATOR, Character.PARAGRAPH_SEPARATOR,
                     Character.SURROGATE, Character.UNASSIGNED, Character.PRIVATE_USE -> { }
                default -> out.append(c);
            }
        }
        String label = out.toString().strip();
        return label.isEmpty() ? SERVER_LABEL : label;
    }

    private static boolean endsInANumber(String host) {
        String h = host;
        while (h.endsWith(".")) {
            h = h.substring(0, h.length() - 1);
        }
        String last = h.substring(h.lastIndexOf('.') + 1);
        if (last.isEmpty()) {
            return false;
        }
        if (last.startsWith("0x")) {
            return true;
        }
        for (int i = 0; i < last.length(); i++) {
            if (last.charAt(i) < '0' || last.charAt(i) > '9') {
                return false;
            }
        }
        return true;
    }

    private static String sha256(String text) {
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256").digest(text.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(digest);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 is required on every Java platform", e);
        }
    }
}
