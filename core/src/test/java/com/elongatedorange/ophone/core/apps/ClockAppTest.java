package com.elongatedorange.ophone.core.apps;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.elongatedorange.ophone.core.maps.WorldPos;
import com.elongatedorange.ophone.core.testing.FakePhoneContext;
import com.elongatedorange.ophone.core.testing.RecordingCanvas;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class ClockAppTest {
    static final Clock CLOCK = Clock.fixed(Instant.parse("2026-12-10T13:05:09Z"), ZoneOffset.ofHours(1));

    @TempDir Path dir;
    FakePhoneContext ctx;
    ClockApp app;

    @BeforeEach
    void setUp() {
        ctx = new FakePhoneContext(dir);
        ctx.position = Optional.of(new WorldPos("w", "h", "World", "minecraft:overworld", 1, 64, 1, 0f, true));
        app = new ClockApp(CLOCK);
        app.onOpen(ctx);
    }

    private List<String> texts() {
        RecordingCanvas c = new RecordingCanvas();
        app.draw(c, 0f);
        List<String> out = new ArrayList<>();
        for (String call : c.calls()) {
            if (!call.startsWith("text(")) continue;
            int end = call.length();
            for (int i = 0; i < 6; i++) end = call.lastIndexOf(", ", end - 1);
            out.add(call.substring(5, end));
        }
        return out;
    }

    private RecordingCanvas draw() {
        RecordingCanvas c = new RecordingCanvas();
        app.draw(c, 0f);
        return c;
    }

    @Test
    void identity() {
        assertEquals("clock", ClockApp.ID);
        assertEquals("clock", app.id());
        assertEquals("Clock", app.title());
    }

    @Test
    void showsRealTimeAndDateInTheClockZone() {
        List<String> t = texts();
        assertTrue(t.contains("14:05"), t.toString());
        assertTrue(t.contains("Thursday, 10 December"), t.toString());
    }

    @Test
    void worldTimeAtKeyTicks() {
        long[] ticks = {0, 6000, 12000, 18000, 23999};
        String[] want = {"06:00", "12:00", "18:00", "00:00", "05:59"};
        for (int i = 0; i < ticks.length; i++) {
            ctx.worldTime = ticks[i];
            assertTrue(texts().contains(want[i]), ticks[i] + " -> " + want[i] + " in " + texts());
        }
    }

    @Test
    void dayNumberRollsOver() {
        ctx.worldTime = 23999;
        assertTrue(texts().contains("Day 1"));
        ctx.worldTime = 24000;
        assertTrue(texts().contains("Day 2"));
        assertTrue(texts().contains("06:00"));
        ctx.worldTime = 24000L * 41 + 5;
        assertTrue(texts().contains("Day 42"));
    }

    @Test
    void weatherInWords() {
        assertTrue(texts().contains("Clear"));
        ctx.raining = true;
        assertTrue(texts().contains("Rain"));
        ctx.thundering = true;
        assertTrue(texts().contains("Thunderstorm"));
        ctx.raining = false;
        assertTrue(texts().contains("Thunderstorm"));
    }

    @Test
    void notInAWorld() {
        ctx.position = Optional.empty();
        List<String> t = texts();
        assertTrue(t.contains("Not in a world."), t.toString());
        assertFalse(t.contains("Clear"));
        assertFalse(t.stream().anyMatch(s -> s.startsWith("Day ")));
        assertTrue(t.contains("14:05"));
    }

    @Test
    void notOpenedDrawsWithoutWorld() {
        List<String> t = new ArrayList<>();
        RecordingCanvas c = new RecordingCanvas();
        new ClockApp(CLOCK).draw(c, 0f);
        c.calls().forEach(t::add);
        assertTrue(t.stream().anyMatch(s -> s.contains("Not in a world.")));
    }

    @Test
    void sunByDayMoonByNight() {
        ctx.worldTime = 6000;
        String day = draw().calls().toString();
        ctx.worldTime = 18000;
        String night = draw().calls().toString();
        assertNotEquals(day, night);
        ctx.worldTime = 12000;
        assertEquals(night.replace("00:00", "18:00"), draw().calls().toString());
    }

    @Test
    void everyMoonPhaseDrawsAndTheyDiffer() {
        ctx.worldTime = 18000;
        Set<String> seen = new HashSet<>();
        for (int phase = 0; phase < 8; phase++) {
            ctx.moonPhase = phase;
            RecordingCanvas c = draw();
            assertTrue(c.calls().stream().anyMatch(s -> s.startsWith("fillRect(")), "phase " + phase);
            seen.add(c.calls().toString());
        }
        assertEquals(8, seen.size(), "each phase looks different");
    }

    @Test
    void newMoonHasNoLitStripAndFullMoonHasTheMost() {
        ctx.worldTime = 18000;
        ctx.moonPhase = 4;
        long newLit = litStrips();
        ctx.moonPhase = 0;
        long full = litStrips();
        assertEquals(0, newLit);
        assertTrue(full > 10);
    }

    private long litStrips() {
        return draw().calls().stream().filter(s -> s.startsWith("fillRect(") && s.endsWith(", " + ClockApp.MOON_LIT + ")"))
                .count();
    }

    @Test
    void moonPhaseOutOfRangeNeverThrows() {
        ctx.worldTime = 18000;
        for (int p : new int[] {-1, 8, 99, Integer.MIN_VALUE}) {
            ctx.moonPhase = p;
            draw();
        }
        ctx.worldTime = -5;
        draw();
    }
}
