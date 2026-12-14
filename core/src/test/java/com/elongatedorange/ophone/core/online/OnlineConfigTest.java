package com.elongatedorange.ophone.core.online;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.io.IOException;
import java.net.URI;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class OnlineConfigTest {
    private static final URI DEV = URI.create("ws://localhost:8787/ws");

    @TempDir
    Path dir;

    private Path file(String text) throws IOException {
        Path f = dir.resolve("server.txt");
        Files.writeString(f, text);
        return f;
    }

    @Test
    void systemPropertyWins() throws IOException {
        assertEquals(URI.create("wss://a.example/ws"),
                OnlineConfig.resolve("wss://a.example/ws", file("wss://b.example/ws"), true));
    }

    @Test
    void blankSystemPropertyFallsToFile() throws IOException {
        assertEquals(URI.create("wss://b.example/ws"),
                OnlineConfig.resolve("  ", file("wss://b.example/ws"), true));
    }

    @Test
    void fileUsesFirstNonBlankLineTrimmed() throws IOException {
        assertEquals(URI.create("ws://b.example:9000/ws"),
                OnlineConfig.resolve(null, file("\n   \n  ws://b.example:9000/ws  \nwss://c.example/ws\n"), true));
    }

    @Test
    void theBuiltInServerIsTheOwnersEncryptedAddress() {
        assertEquals("wss://ophone.elongatedorange.com/ws", OnlineConfig.DEFAULT_URL);
        assertEquals(URI.create("wss://ophone.elongatedorange.com/ws"), OnlineConfig.resolve(null, null, false));
        assertEquals(URI.create("ws://localhost:8787/ws"), OnlineConfig.resolve(null, null, true));
    }

    @Test
    void plainWsOutsideDevIsOnlyForLoopbackElseIgnoredWithOneWarning() throws IOException {
        java.util.List<String> warnings = new java.util.ArrayList<>();
        assertEquals(URI.create(OnlineConfig.DEFAULT_URL),
                OnlineConfig.resolve("ws://b.example:9000/ws", null, false, warnings::add));
        assertEquals(1, warnings.size());
        assertEquals(URI.create("wss://c.example/ws"),
                OnlineConfig.resolve("ws://b.example/ws", file("wss://c.example/ws"), false, warnings::add));
        assertEquals(URI.create(OnlineConfig.DEFAULT_URL),
                OnlineConfig.resolve("ws://b.example/ws", file("ws://10.0.0.5/ws"), false, warnings::add));
        assertEquals(3, warnings.size(), "one line per resolve, however many sources were ignored");
        assertEquals(false, warnings.getFirst().contains("b.example"), "the address itself is not logged");

        for (String loopback : new String[] {"ws://localhost:8787/ws", "ws://LOCALHOST/ws", "ws://127.0.0.1:8787/ws",
                "ws://127.1.2.3/ws", "ws://[::1]:8787/ws"}) {
            assertEquals(URI.create(loopback), OnlineConfig.resolve(loopback, null, false, warnings::add));
        }
        assertEquals(URI.create(OnlineConfig.DEFAULT_URL),
                OnlineConfig.resolve("ws://127.0.0.1.evil.example/ws", null, false, warnings::add));
        assertEquals(URI.create(OnlineConfig.DEFAULT_URL),
                OnlineConfig.resolve("ws://localhost.evil.example/ws", null, false, warnings::add));
        assertEquals(5, warnings.size());

        assertEquals(URI.create("ws://b.example/ws"),
                OnlineConfig.resolve("ws://b.example/ws", null, true, warnings::add), "anything goes in dev");
        assertEquals(5, warnings.size());
    }

    @Test
    void missingFileGivesDevDefaultInDev() {
        assertEquals(DEV, OnlineConfig.resolve(null, dir.resolve("absent.txt"), true));
    }

    @Test
    void missingFileGivesDefaultUrlOutsideDev() {
        assertEquals(URI.create(OnlineConfig.DEFAULT_URL), OnlineConfig.resolve(null, dir.resolve("absent.txt"), false));
    }

    @Test
    void nullFileIsSkipped() {
        assertEquals(URI.create(OnlineConfig.DEFAULT_URL), OnlineConfig.resolve(null, null, false));
    }

    @Test
    void invalidSystemPropertyFallsThroughToFile() throws IOException {
        assertEquals(URI.create("wss://b.example/ws"),
                OnlineConfig.resolve("https://a.example/ws", file("wss://b.example/ws"), false));
        assertEquals(URI.create("wss://b.example/ws"),
                OnlineConfig.resolve("not a uri", file("wss://b.example/ws"), false));
    }

    @Test
    void invalidFileLineFallsThroughToDefault() throws IOException {
        assertEquals(DEV, OnlineConfig.resolve(null, file("http://b.example/ws"), true));
        assertEquals(URI.create(OnlineConfig.DEFAULT_URL), OnlineConfig.resolve(null, file("ws://"), false));
    }

    @Test
    void blankFileFallsThroughToDefault() throws IOException {
        assertEquals(URI.create(OnlineConfig.DEFAULT_URL), OnlineConfig.resolve(null, file(" \n\n"), false));
    }

    @Test
    void unreadableFileFallsThrough() throws IOException {
        Path d = dir.resolve("server.txt");
        Files.createDirectory(d);
        assertEquals(URI.create(OnlineConfig.DEFAULT_URL), OnlineConfig.resolve(null, d, false));
    }
}
