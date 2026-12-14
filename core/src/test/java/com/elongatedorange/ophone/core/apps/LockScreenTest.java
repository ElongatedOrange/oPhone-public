package com.elongatedorange.ophone.core.apps;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.elongatedorange.ophone.core.os.Notification;
import com.elongatedorange.ophone.core.os.PhoneOS;
import com.elongatedorange.ophone.core.testing.FakePhoneContext;
import com.elongatedorange.ophone.core.testing.RecordingCanvas;
import com.elongatedorange.ophone.core.ui.Align;
import com.elongatedorange.ophone.core.ui.FontWeight;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class LockScreenTest {
    @TempDir Path dir;
    FakePhoneContext ctx;
    PhoneOS os;

    record Line(String s, float y, float width) {}

    @BeforeEach
    void setUp() {
        ctx = new FakePhoneContext(dir);
        os = new PhoneOS(ctx, List.of(), Clock.fixed(Instant.parse("2026-12-04T09:41:00Z"), ZoneOffset.UTC));
    }

    private void post(String title, String body) {
        ctx.notifications().post(new Notification("test", title, body, 0));
    }

    private List<Line> lines(RecordingCanvas[] out) {
        List<Line> lines = new ArrayList<>();
        RecordingCanvas c = new RecordingCanvas() {
            @Override
            public void text(String s, float x, float y, float size, FontWeight weight, int argb, Align align) {
                lines.add(new Line(s, y, textWidth(s, size, weight)));
                super.text(s, x, y, size, weight, argb, align);
            }
        };
        for (int i = 0; i < 100; i++) ctx.notifications().tick(true);
        os.draw(c, 0f);
        out[0] = c;
        return lines;
    }

    private static float yOf(List<Line> lines, String s) {
        return lines.stream().filter(l -> l.s().equals(s)).findFirst().orElseThrow(() -> new AssertionError(s)).y();
    }

    @Test void listsTheMostRecentFourNewestFirstBetweenClockAndHint() {
        for (int i = 1; i <= 6; i++) post("Title " + i, "Body " + i);
        RecordingCanvas[] c = new RecordingCanvas[1];
        List<Line> lines = lines(c);
        List<String> titles = lines.stream().map(Line::s).filter(s -> s.startsWith("Title ")).toList();
        assertEquals(List.of("Title 6", "Title 5", "Title 4", "Title 3"), titles);
        assertTrue(lines.stream().anyMatch(l -> l.s().equals("Body 6")), "one line of body");
        float clockBottom = yOf(lines, "09:41") + 72;
        float hint = yOf(lines, "Tap to unlock");
        for (Line l : lines) {
            if (l.s().startsWith("Title ") || l.s().startsWith("Body ")) {
                assertTrue(l.y() >= clockBottom && l.y() + 20 <= hint, l + " sits between the clock and the hint");
            }
        }
        assertTrue(yOf(lines, "Title 6") < yOf(lines, "Title 5"), "newest on top");
    }

    @Test void eachRowSitsOnATranslucentDarkCard() {
        post("Hello", "World");
        RecordingCanvas[] c = new RecordingCanvas[1];
        lines(c);
        List<String> cards = c[0].calls().stream().filter(s -> s.startsWith("fillRoundRect(")).toList();
        assertEquals(1, cards.size(), c[0].calls().toString());
        String[] args = cards.get(0).substring("fillRoundRect(".length(), cards.get(0).length() - 1).split(", ");
        int argb = Integer.parseInt(args[5]);
        int alpha = argb >>> 24;
        assertTrue(alpha > 0x80 && alpha < 0xFF, "translucent but mostly opaque: " + Integer.toHexString(argb));
        assertTrue((argb & 0xFFFFFF) <= 0x202020, "dark: " + Integer.toHexString(argb));
        int cardIndex = c[0].calls().indexOf(cards.get(0));
        int titleIndex = c[0].calls().indexOf(c[0].calls().stream().filter(s -> s.startsWith("text(Hello,")).findFirst().orElseThrow());
        assertTrue(cardIndex < titleIndex, "card under the text");
    }

    @Test void longTextIsTruncatedToFitTheCard() {
        post("A very long title ".repeat(10), "word ".repeat(100));
        RecordingCanvas[] c = new RecordingCanvas[1];
        List<Line> lines = lines(c);
        List<Line> row = lines.stream().filter(l -> l.s().startsWith("A very") || l.s().startsWith("word")).toList();
        assertEquals(2, row.size(), lines.toString());
        for (Line l : row) {
            assertTrue(l.s().endsWith("…"), l.s());
            assertTrue(l.width() <= 328 - 2 * 12, "fits inside the card: " + l);
        }
    }

    @Test void noNotificationsMeansNoCards() {
        RecordingCanvas[] c = new RecordingCanvas[1];
        lines(c);
        assertFalse(c[0].calls().stream().anyMatch(s -> s.startsWith("fillRoundRect(")));
    }

    @Test void doNotDisturbHidesTheBannerButTheListStillShowsIt() {
        ctx.settings = ctx.settings.withDoNotDisturb(true);
        post("Quiet", "Shh");
        assertTrue(ctx.notifications().banner().isEmpty());
        RecordingCanvas c = new RecordingCanvas();
        os.draw(c, 0f);
        assertTrue(c.calls().stream().anyMatch(s -> s.startsWith("text(Quiet,")));
    }

    @Test void theListIsOnlyOnTheLockScreen() {
        post("Hello", "World");
        for (int i = 0; i < 100; i++) ctx.notifications().tick(true);
        os.tap(180, 400);
        RecordingCanvas c = new RecordingCanvas();
        os.draw(c, 0f);
        assertFalse(c.calls().stream().anyMatch(s -> s.startsWith("text(Hello,")));
    }
}
