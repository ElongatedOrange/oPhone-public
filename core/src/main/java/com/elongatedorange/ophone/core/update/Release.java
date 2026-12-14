package com.elongatedorange.ophone.core.update;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.IOException;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.KeyFactory;
import java.security.PublicKey;
import java.security.Signature;
import java.security.spec.X509EncodedKeySpec;
import java.util.Base64;
import java.util.regex.Pattern;

public record Release(String version, String file, String sha256, long size) {
    private static final Pattern FILE = Pattern.compile("ophone-[0-9A-Za-z.+_-]{1,60}\\.jar");
    private static final Pattern VERSION = Pattern.compile("[0-9]{1,5}(\\.[0-9]{1,5}){0,3}");
    private static final Pattern SHA256 = Pattern.compile("[0-9a-fA-F]{64}");
    static final long MAX_SIZE = 64L * 1024 * 1024;

    public static PublicKey key(String base64) {
        if (base64 == null || base64.isBlank()) return null;
        try {
            return KeyFactory.getInstance("Ed25519")
                    .generatePublic(new X509EncodedKeySpec(Base64.getDecoder().decode(base64.trim())));
        } catch (GeneralSecurityException | IllegalArgumentException e) {
            return null;
        }
    }

    public static Release read(byte[] list, byte[] signatureBase64, PublicKey key, String minecraft)
            throws IOException {
        try {
            Signature verifier = Signature.getInstance("Ed25519");
            verifier.initVerify(key);
            verifier.update(list);
            byte[] signature = Base64.getDecoder()
                    .decode(new String(signatureBase64, StandardCharsets.US_ASCII).trim());
            if (!verifier.verify(signature)) throw new IOException("the release list is not signed by oPhone");
        } catch (GeneralSecurityException | IllegalArgumentException e) {
            throw new IOException("the release list's signature could not be checked");
        }
        try {
            JsonObject root = JsonParser.parseString(new String(list, StandardCharsets.UTF_8)).getAsJsonObject();
            String version = root.get("version").getAsString();
            JsonObject files = root.getAsJsonObject("files");
            if (!files.has(minecraft)) return null;
            JsonObject f = files.getAsJsonObject(minecraft);
            Release r = new Release(version, f.get("file").getAsString(), f.get("sha256").getAsString(),
                    f.get("size").getAsLong());
            if (!VERSION.matcher(r.version).matches() || !FILE.matcher(r.file).matches()
                    || !SHA256.matcher(r.sha256).matches() || r.size <= 0 || r.size > MAX_SIZE) {
                throw new IOException("the release list is not in the expected form");
            }
            return r;
        } catch (RuntimeException e) {
            throw new IOException("the release list is not in the expected form");
        }
    }

    public URI jar(URI list) {
        return list.resolve(file);
    }

    public static boolean newer(String a, String b) {
        int[] x = parts(a), y = parts(b);
        for (int i = 0; i < Math.max(x.length, y.length); i++) {
            int xi = i < x.length ? x[i] : 0, yi = i < y.length ? y[i] : 0;
            if (xi != yi) return xi > yi;
        }
        return false;
    }

    private static int[] parts(String version) {
        java.util.regex.Matcher m = Pattern.compile("^[0-9]+(\\.[0-9]+)*").matcher(version == null ? "" : version);
        if (!m.find()) return new int[0];
        String[] split = m.group().split("\\.");
        int[] out = new int[split.length];
        for (int i = 0; i < split.length; i++) {
            try {
                out[i] = Integer.parseInt(split[i]);
            } catch (NumberFormatException e) {
                out[i] = Integer.MAX_VALUE;
            }
        }
        return out;
    }
}
