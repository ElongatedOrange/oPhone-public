package com.elongatedorange.ophone.core.apps.og;

import com.elongatedorange.ophone.core.data.Clip;
import com.elongatedorange.ophone.core.data.ClipFile;
import com.elongatedorange.ophone.core.online.OnlineHarness;
import com.elongatedorange.ophone.core.testing.FakePhoneContext;
import com.elongatedorange.ophone.core.testing.RecordingCanvas;
import com.elongatedorange.ophone.protocol.C2S;
import com.elongatedorange.ophone.protocol.OgKind;
import com.elongatedorange.ophone.protocol.S2C;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import javax.imageio.ImageIO;

final class OgFixture {
    static final UUID ME = OnlineHarness.ME;
    static final UUID BOB = UUID.fromString("00000000-0000-0000-0000-0000000000b0");
    static final UUID EVE = UUID.fromString("00000000-0000-0000-0000-0000000000e0");
    static final long NOW = 10_000_000L;

    final FakePhoneContext ctx;
    final OnlineHarness h;
    final OrangeGramApp app;
    long now = NOW;
    int left;

    OgFixture(Path dir) {
        ctx = new FakePhoneContext(dir);
        h = new OnlineHarness(dir.resolve("online"));
        ctx.online = h.online;
        h.online.setOgMedia(ctx.ogMedia);
        Clock clock = new Clock() {
            @Override public ZoneId getZone() { return ZoneOffset.UTC; }
            @Override public Clock withZone(ZoneId zone) { return this; }
            @Override public long millis() { return now; }
            @Override public Instant instant() { return Instant.ofEpochMilli(now); }
        };
        app = new OrangeGramApp(clock);
        app.setLeave(() -> left++);
    }

    void ready(boolean consented) {
        h.login();
        h.receive(new S2C.OgState(consented, 0));
    }

    void openReady() {
        ready(true);
        app.onOpen(ctx);
        draw();
    }

    static S2C.OgPost photo(String id) {
        return post(id, BOB, "Bob", OgKind.PHOTO, false, false);
    }

    static S2C.OgPost reel(String id) {
        return new S2C.OgPost(id, BOB, "Bob", OgKind.REEL, NOW - 7_200_000L, "caption " + id, "[]", "music.cat", 5000, 80,
                60, 4000, 1000, 3, 2, false, false);
    }

    static S2C.OgPost post(String id, UUID author, String name, OgKind kind, boolean liked, boolean hidden) {
        return new S2C.OgPost(id, author, name, kind, NOW - 7_200_000L, "caption " + id, "[]", null, 0, 100, 100,
                kind == OgKind.REEL ? 4000 : 0, 1000, 3, 2, liked, hidden);
    }

    static List<S2C.OgPost> photos(int from, int count) {
        List<S2C.OgPost> posts = new ArrayList<>();
        for (int i = from; i < from + count; i++) {
            posts.add(photo("p" + i));
        }
        return posts;
    }

    C2S.OgFeed lastFeed() {
        return h.sent(C2S.OgFeed.class).getLast();
    }

    void answerFeed(String next, List<S2C.OgPost> posts) {
        h.receive(new S2C.OgPosts(lastFeed().id(), posts, next));
    }

    void answerFeed(String next, S2C.OgPost... posts) {
        answerFeed(next, List.of(posts));
    }

    RecordingCanvas canvas() {
        RecordingCanvas c = new RecordingCanvas();
        app.draw(c, 0f);
        return c;
    }

    List<String> draw() {
        return canvas().calls();
    }

    List<String> texts() {
        List<String> texts = new ArrayList<>();
        for (String call : draw()) {
            if (!call.startsWith("text(")) continue;
            String inner = call.substring(5, call.length() - 1);
            for (int i = 0; i < 6; i++) inner = inner.substring(0, inner.lastIndexOf(", "));
            texts.add(inner);
        }
        return texts;
    }

    boolean shows(String line) {
        return String.join(" ", texts()).contains(line);
    }

    boolean tap(float x, float y) {
        draw();
        return app.onTap(x, y);
    }

    boolean tapTab(OgTabBar.Tab tab) {
        return tap(OgTabBar.x(tab), OgTabBar.TAP_Y);
    }

    void scroll(float amount) {
        draw();
        app.onScroll(180, 400, amount);
        draw();
    }

    void type(String s) {
        for (char ch : s.toCharArray()) app.onChar(ch);
    }

    byte[] reelBytes() throws IOException {
        BufferedImage image = new BufferedImage(64, 48, BufferedImage.TYPE_INT_RGB);
        ByteArrayOutputStream jpeg = new ByteArrayOutputStream();
        ImageIO.write(image, "jpg", jpeg);
        Path file = Files.createTempFile("reel", ".avi");
        try {
            Files.delete(file);
            try (ClipFile.Writer writer = new ClipFile.Writer(file, 64, 48)) {
                writer.add(jpeg.toByteArray());
                writer.add(jpeg.toByteArray());
                writer.finish(100L, new short[0]);
            }
            return Files.readAllBytes(file);
        } finally {
            Files.deleteIfExists(file);
        }
    }

    void serveReel(String id) throws IOException {
        ctx.ogHttp.served.put("/og/media/" + id, reelBytes());
    }

    String addPhoto() throws IOException {
        BufferedImage image = new BufferedImage(90, 160, BufferedImage.TYPE_INT_RGB);
        for (int x = 0; x < 90; x++) {
            for (int y = 0; y < 160; y++) {
                image.setRGB(x, y, 0x3070C0 + x);
            }
        }
        ByteArrayOutputStream png = new ByteArrayOutputStream();
        ImageIO.write(image, "png", png);
        return ctx.photos().add(png.toByteArray(), false).id();
    }

    String addClip(int frames, long takenAtMillis) throws IOException {
        BufferedImage image = new BufferedImage(64, 48, BufferedImage.TYPE_INT_RGB);
        ByteArrayOutputStream jpeg = new ByteArrayOutputStream();
        ImageIO.write(image, "jpg", jpeg);
        String id = ctx.clips().newId();
        long millis = frames * 50L;
        try (ClipFile.Writer writer = new ClipFile.Writer(ctx.clips().fileFor(id), 64, 48)) {
            for (int i = 0; i < frames; i++) {
                writer.add(jpeg.toByteArray());
            }
            writer.finish(millis, new short[0]);
        }
        ctx.clips().add(new Clip(id, id + ClipFile.EXTENSION, takenAtMillis, false, millis, frames, 64, 48));
        return id;
    }

    void uploads() {
        h.online.og().uploadThrough(ctx.ogHttp);
    }

    void drag(float x, float y) {
        app.onPointer(x, y, true);
    }

    void release(float x, float y) {
        app.onPointer(x, y, false);
    }

    void expire() {
        h.nowMillis += 30_000L;
        h.tick(1);
    }

    List<String> notices() {
        return ctx.notifications().all().stream().map(n -> n.title() + ": " + n.body()).toList();
    }
}
