package com.elongatedorange.ophone.core.ui.widgets;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.elongatedorange.ophone.core.testing.RecordingCanvas;
import com.elongatedorange.ophone.core.ui.FontWeight;
import java.util.List;
import java.util.concurrent.atomic.AtomicLong;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

class TextFieldTest {
    private final AtomicLong now = new AtomicLong(1_000_000L);

    private TextField field(int maxLength) {
        TextField f = new TextField("Name", maxLength, now::get);
        f.x = 10;
        f.y = 20;
        f.w = 200;
        f.h = 40;
        return f;
    }

    private static TextField focused(TextField f) {
        assertTrue(f.onTap(f.x + 5, f.y + 5));
        assertTrue(f.focused());
        return f;
    }

    private static void typeAll(TextField f, String s) {
        for (char ch : s.toCharArray()) f.type(ch);
    }

    @AfterEach
    void blurAll() {
        TextField.phoneTapped(-1, -1);
    }

    @Test
    void ignoresControlCharacters() {
        TextField f = focused(field(50));
        typeAll(f, "a\u0000b\nc\td\u001f\u007fe");
        assertEquals("abcde", f.value());
        f.setValue("x\ry\u007fz");
        assertEquals("xyz", f.value());
    }

    @Test
    void stopsAtMaxLength() {
        TextField f = focused(field(5));
        typeAll(f, "abcdefgh");
        assertEquals("abcde", f.value());
        f.backspace();
        f.type('Z');
        f.type('Y');
        assertEquals("abcdZ", f.value());
        f.setValue("123456789");
        assertEquals("12345", f.value());
        f.clear();
        assertEquals("", f.value());
        assertTrue(f.focused(), "clear keeps focus");
    }

    @Test
    void tapOutsideBlurs() {
        TextField f = focused(field(50));
        f.onTapOutside();
        assertFalse(f.focused());

        focused(f);
        assertFalse(f.onTap(f.x + f.w + 5, f.y + 5));
        assertFalse(f.focused());

        focused(f);
        TextField.phoneTapped(f.x + 5, f.y + 5);
        assertTrue(f.focused(), "a phone tap inside the field keeps it focused");
        TextField.phoneTapped(f.x + 5, f.y + f.h + 30);
        assertFalse(f.focused(), "a phone tap anywhere else blurs it");
    }

    @Test
    void focusingAFieldBlursTheOtherOne() {
        TextField a = focused(field(50));
        TextField b = field(50);
        b.y = 100;
        focused(b);
        assertFalse(a.focused());
    }

    @Test
    void longValueDrawsItsEnd() {
        TextField f = focused(field(500));
        typeAll(f, "abcdefghij".repeat(10) + "Q");
        RecordingCanvas c = new RecordingCanvas();
        f.draw(c);

        List<String> texts = c.calls().stream().filter(s -> s.startsWith("text(")).toList();
        assertEquals(1, texts.size());
        String call = texts.get(0);
        String drawn = call.substring("text(".length(), call.indexOf(','));
        assertTrue(drawn.endsWith("Q"), drawn);
        assertTrue(c.textWidth(drawn, 16, FontWeight.REGULAR) <= f.w - 24, drawn);
        assertTrue(drawn.length() > 10, drawn);
        assertTrue(c.calls().contains("pushClip(10.0, 20.0, 200.0, 40.0)"), c.calls().toString());
        assertEquals("popClip()", c.calls().get(c.calls().size() - 1));
    }

    @Test
    void caretBlinksOnlyWhileFocused() {
        TextField f = field(50);
        assertEquals(0, caretCalls(f));

        focused(f);
        typeAll(f, "ab");
        assertEquals(1, caretCalls(f), "visible right after typing");
        now.addAndGet(TextField.BLINK_MS);
        assertEquals(0, caretCalls(f), "hidden for the next half period");
        now.addAndGet(TextField.BLINK_MS);
        assertEquals(1, caretCalls(f));

        f.blur();
        assertEquals(0, caretCalls(f));
    }

    private static long caretCalls(TextField f) {
        RecordingCanvas c = new RecordingCanvas();
        f.draw(c);
        return c.calls().stream().filter(s -> s.startsWith("fillRect(")).count();
    }
}
