package com.elongatedorange.ophone.core.online;

import com.elongatedorange.ophone.protocol.Limits;
import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;

public final class OgHttp implements OgMedia.Http {
    static final Duration TIMEOUT = Duration.ofSeconds(20);
    static final Duration UPLOAD_TIMEOUT = Duration.ofSeconds(180);
    static final Duration WHOLE_ANSWER = Duration.ofMinutes(3);

    private final URI endpoint;
    private final int maxBytes;
    private final HttpClient client = HttpClient.newBuilder().connectTimeout(TIMEOUT).build();

    public OgHttp(URI endpoint) {
        this(endpoint, Limits.OG_REEL_MAX_BYTES);
    }

    OgHttp(URI endpoint, int maxBytes) {
        this.endpoint = endpoint;
        this.maxBytes = maxBytes;
    }

    @Override
    public void get(String path, String token, Consumer<OgMedia.Answer> done) {
        try {
            client.sendAsync(download(path, token), HttpResponse.BodyHandlers.ofInputStream())
                    .thenApply(this::body)
                    .orTimeout(WHOLE_ANSWER.toSeconds(), TimeUnit.SECONDS)
                    .exceptionally(e -> OgMedia.Answer.unreachable())
                    .thenAccept(done);
        } catch (RuntimeException e) {
            done.accept(OgMedia.Answer.unreachable());
        }
    }

    @Override
    public void put(String path, String token, byte[] body, Consumer<Integer> status) {
        try {
            client.sendAsync(upload(path, token, body), HttpResponse.BodyHandlers.discarding())
                    .thenApply(HttpResponse::statusCode)
                    .exceptionally(e -> 0)
                    .thenAccept(status);
        } catch (RuntimeException e) {
            status.accept(0);
        }
    }

    HttpRequest download(String path, String token) {
        return request(path, token).GET().build();
    }

    HttpRequest upload(String path, String token, byte[] body) {
        return request(path, token).timeout(UPLOAD_TIMEOUT).PUT(HttpRequest.BodyPublishers.ofByteArray(body))
                .build();
    }

    private HttpRequest.Builder request(String path, String token) {
        return HttpRequest.newBuilder(OgMedia.httpUri(endpoint, path)).timeout(TIMEOUT)
                .header("Authorization", "Bearer " + token);
    }

    private OgMedia.Answer body(HttpResponse<InputStream> response) {
        try (InputStream in = response.body()) {
            int status = response.statusCode();
            if (status != OgMedia.Answer.OK) {
                return new OgMedia.Answer(status, null);
            }
            long declared = response.headers().firstValueAsLong("Content-Length").orElse(-1);
            if (declared > maxBytes) {
                return new OgMedia.Answer(status, new byte[0]);
            }
            byte[] bytes = in.readNBytes(maxBytes + 1);
            return new OgMedia.Answer(status, bytes.length > maxBytes ? new byte[0] : bytes);
        } catch (IOException | RuntimeException e) {
            return OgMedia.Answer.unreachable();
        }
    }
}
