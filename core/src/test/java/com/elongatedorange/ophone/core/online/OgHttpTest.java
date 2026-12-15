package com.elongatedorange.ophone.core.online;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.URI;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class OgHttpTest {
    HttpServer server;
    OgHttp http;
    final List<String> seen = new CopyOnWriteArrayList<>();
    final byte[] small = {1, 2, 3, 4};
    final byte[] large = new byte[65];

    @BeforeEach
    void setUp() throws IOException {
        server = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
        server.createContext("/og/media/small", x -> {
            seen.add(x.getRequestMethod() + " " + x.getRequestHeaders().getFirst("Authorization"));
            x.sendResponseHeaders(200, small.length);
            x.getResponseBody().write(small);
            x.close();
        });
        server.createContext("/og/media/large", x -> {
            x.sendResponseHeaders(200, large.length);
            x.getResponseBody().write(large);
            x.close();
        });
        server.createContext("/og/media/stream", x -> {
            x.sendResponseHeaders(200, 0);
            x.getResponseBody().write(large);
            x.close();
        });
        server.createContext("/og/media/gone", x -> {
            x.sendResponseHeaders(404, -1);
            x.close();
        });
        server.createContext("/og/media/busy", x -> {
            x.sendResponseHeaders(429, -1);
            x.close();
        });
        server.createContext("/og/upload/u1/media", x -> {
            byte[] body = x.getRequestBody().readAllBytes();
            seen.add(x.getRequestMethod() + " " + x.getRequestHeaders().getFirst("Authorization") + " "
                    + body.length);
            x.sendResponseHeaders(body.length == small.length ? 200 : 413, -1);
            x.close();
        });
        server.start();
        http = new OgHttp(URI.create("ws://127.0.0.1:" + server.getAddress().getPort() + "/ws"), 64);
    }

    @AfterEach
    void tearDown() {
        server.stop(0);
    }

    private OgMedia.Answer answer(String path) throws Exception {
        CompletableFuture<OgMedia.Answer> got = new CompletableFuture<>();
        http.get(path, "tok", got::complete);
        return got.get(10, TimeUnit.SECONDS);
    }

    private Optional<byte[]> get(String path) throws Exception {
        OgMedia.Answer answer = answer(path);
        return answer.status() == 200 && answer.body() != null && answer.body().length > 0
                ? Optional.of(answer.body()) : Optional.empty();
    }

    private int put(String path, byte[] body) throws Exception {
        CompletableFuture<Integer> status = new CompletableFuture<>();
        http.put(path, "tok", body, status::complete);
        return status.get(10, TimeUnit.SECONDS);
    }

    @Test
    void getReturnsTheBodyAndSendsTheToken() throws Exception {
        assertArrayEquals(small, get("/og/media/small").orElseThrow());
        assertEquals(List.of("GET Bearer tok"), seen);
    }

    @Test
    void aResponseOverTheLimitIsRefusedWhetherOrNotItSaysItsLength() throws Exception {
        assertTrue(get("/og/media/large").isEmpty());
        assertTrue(get("/og/media/stream").isEmpty());
    }

    @Test
    void anythingButSuccessIsEmpty() throws Exception {
        assertTrue(get("/og/media/gone").isEmpty());
        server.stop(0);
        assertTrue(get("/og/media/small").isEmpty());
    }

    @Test
    void theStatusOfARefusedDownloadIsPassedOn() throws Exception {
        assertEquals(200, answer("/og/media/small").status());
        assertEquals(404, answer("/og/media/gone").status());
        assertEquals(429, answer("/og/media/busy").status());
        assertEquals(200, answer("/og/media/large").status());
        server.stop(0);
        assertEquals(0, answer("/og/media/small").status());
    }

    @Test
    void putSendsTheBodyAndReportsTheStatus() throws Exception {
        assertEquals(200, put("/og/upload/u1/media", small));
        assertEquals(413, put("/og/upload/u1/media", large));
        assertEquals(List.of("PUT Bearer tok 4", "PUT Bearer tok 65"), seen);
        server.stop(0);
        assertEquals(0, put("/og/upload/u1/media", small));
    }

    @Test
    void uploadsMayTakeThreeMinutesAndDownloadsKeepTheShortWait() {
        assertEquals(java.time.Duration.ofSeconds(180), OgHttp.UPLOAD_TIMEOUT);
        assertEquals(Optional.of(OgHttp.UPLOAD_TIMEOUT), http.upload("/og/upload/u1/media", "tok", small).timeout());
        assertEquals(Optional.of(OgHttp.TIMEOUT), http.download("/og/media/small", "tok").timeout());
        assertEquals("PUT", http.upload("/og/upload/u1/media", "tok", small).method());
        assertEquals("GET", http.download("/og/media/small", "tok").method());
    }
}
