package com.elongatedorange.ophone.core.update;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Duration;
import java.util.HexFormat;
import java.util.function.DoubleConsumer;

public final class Fetcher {
    public interface Source {
        InputStream open(URI uri) throws IOException;
    }

    private Fetcher() {}

    public static Source https() {
        HttpClient client = HttpClient.newBuilder().followRedirects(HttpClient.Redirect.NEVER)
                .connectTimeout(Duration.ofSeconds(15)).build();
        return uri -> {
            if (!"https".equalsIgnoreCase(uri.getScheme())) throw new IOException("not an https address");
            HttpRequest request = HttpRequest.newBuilder(uri).timeout(Duration.ofMinutes(5))
                    .header("User-Agent", "oPhone").GET().build();
            try {
                HttpResponse<InputStream> response = client.send(request, HttpResponse.BodyHandlers.ofInputStream());
                if (response.statusCode() != 200) {
                    response.body().close();
                    throw new IOException("HTTP " + response.statusCode());
                }
                return response.body();
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                throw new IOException("interrupted");
            }
        };
    }

    public static byte[] read(Source source, URI uri, int maxBytes) throws IOException {
        try (InputStream in = source.open(uri)) {
            byte[] bytes = in.readNBytes(maxBytes + 1);
            if (bytes.length > maxBytes) throw new IOException("larger than expected");
            return bytes;
        }
    }

    public static void fetch(Source source, URI uri, Path target, String sha256, long size, DoubleConsumer progress)
            throws IOException {
        Files.createDirectories(target.toAbsolutePath().getParent());
        Path part = target.resolveSibling(target.getFileName() + ".part");
        try {
            MessageDigest digest = sha256();
            long got = 0;
            try (InputStream in = source.open(uri); OutputStream out = Files.newOutputStream(part)) {
                byte[] buffer = new byte[64 * 1024];
                for (int n; (n = in.read(buffer)) > 0; ) {
                    got += n;
                    if (got > size) throw new IOException("larger than expected");
                    digest.update(buffer, 0, n);
                    out.write(buffer, 0, n);
                    progress.accept(size <= 0 ? 0 : (double) got / size);
                }
            }
            if (got != size) throw new IOException("smaller than expected");
            if (!HexFormat.of().formatHex(digest.digest()).equalsIgnoreCase(sha256)) {
                throw new IOException("the file is not the expected one");
            }
            Files.move(part, target, StandardCopyOption.REPLACE_EXISTING);
        } finally {
            Files.deleteIfExists(part);
        }
    }

    public static String sha256(Path file) throws IOException {
        MessageDigest digest = sha256();
        try (InputStream in = Files.newInputStream(file)) {
            byte[] buffer = new byte[64 * 1024];
            for (int n; (n = in.read(buffer)) > 0; ) digest.update(buffer, 0, n);
        }
        return HexFormat.of().formatHex(digest.digest());
    }

    private static MessageDigest sha256() {
        try {
            return MessageDigest.getInstance("SHA-256");
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }
}
