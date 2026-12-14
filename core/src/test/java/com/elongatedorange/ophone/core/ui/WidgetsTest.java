package com.elongatedorange.ophone.core.ui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.elongatedorange.ophone.core.testing.RecordingCanvas;
import com.elongatedorange.ophone.core.ui.widgets.Button;
import com.elongatedorange.ophone.core.ui.widgets.IconTile;
import com.elongatedorange.ophone.core.ui.widgets.Label;
import com.elongatedorange.ophone.core.ui.widgets.ListView;
import com.elongatedorange.ophone.core.ui.widgets.TextField;
import com.elongatedorange.ophone.core.ui.widgets.Toggle;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Test;

class WidgetsTest {
    private static <T extends Widget> T at(T w, float x, float y, float width, float height) {
        w.x = x;
        w.y = y;
        w.w = width;
        w.h = height;
        return w;
    }

    @Test
    void buttonFiresOnlyWhenTapInside() {
        AtomicInteger n = new AtomicInteger();
        Button b = at(new Button("Go", n::incrementAndGet), 10, 10, 100, 40);
        assertFalse(b.onTap(5, 5));
        assertFalse(b.onTap(110, 20));
        assertEquals(0, n.get());
        assertTrue(b.onTap(10, 10));
        assertEquals(1, n.get());
    }

    @Test
    void toggleFlipsValue() {
        boolean[] v = {false};
        Toggle t = at(new Toggle(() -> v[0], x -> v[0] = x), 0, 0, 50, 30);
        assertTrue(t.onTap(10, 10));
        assertTrue(v[0]);
        assertTrue(t.onTap(10, 10));
        assertFalse(v[0]);
        assertFalse(t.onTap(100, 100));
        assertFalse(v[0]);
    }

    @Test
    void toggleColourFollowsValue() {
        boolean[] v = {true};
        Toggle t = at(new Toggle(() -> v[0], x -> v[0] = x), 0, 0, 50, 30);
        RecordingCanvas c = new RecordingCanvas();
        t.draw(c);
        assertTrue(c.calls().get(0).endsWith(", " + Theme.OK + ")"));
        v[0] = false;
        c.calls().clear();
        t.draw(c);
        assertTrue(c.calls().get(0).endsWith(", " + Theme.SURFACE + ")"));
    }

    private static ListView tenRows(List<Widget> rows) {
        for (int i = 0; i < 10; i++) {
            final int idx = i;
            rows.add(at(new Button("r" + i, () -> {}) {
                @Override public boolean onTap(float px, float py) { return contains(px, py) && tapped(idx); }
            }, 0, 0, 0, 60));
        }
        return at(new ListView(rows), 0, 100, 360, 300);
    }

    private static final List<Integer> TAPS = new ArrayList<>();

    private static boolean tapped(int i) { return TAPS.add(i); }

    @Test
    void listViewScrollClampsToContent() {
        ListView lv = tenRows(new ArrayList<>());
        lv.onScroll(10, 150, -10000);
        assertEquals(300f, lv.offset());
        lv.onScroll(10, 150, 10000);
        assertEquals(0f, lv.offset());
    }

    @Test
    void listViewReclampsWhenRowsShrink() {
        List<Widget> rows = new ArrayList<>();
        ListView lv = tenRows(rows);
        lv.onScroll(10, 150, -10000);
        assertEquals(300f, lv.offset());
        for (int i = 0; i < 6; i++) rows.remove(rows.size() - 1);
        lv.draw(new RecordingCanvas());
        assertEquals(0f, lv.offset());
        assertEquals(lv.y, rows.get(0).y);
    }

    @Test
    void listViewTapUsesScrolledCoordinates() {
        TAPS.clear();
        ListView lv = tenRows(new ArrayList<>());
        lv.onScroll(10, 150, -120);
        assertTrue(lv.onTap(10, 110));
        assertEquals(List.of(2), TAPS);
        assertFalse(lv.onTap(10, 500));
    }

    @Test
    void listViewDrawsRowsInsideClip() {
        ListView lv = tenRows(new ArrayList<>());
        RecordingCanvas c = new RecordingCanvas();
        lv.draw(c);
        assertEquals("pushClip(0.0, 100.0, 360.0, 300.0)", c.calls().get(0));
        assertEquals("popClip()", c.calls().get(c.calls().size() - 1));
    }

    @Test
    void textFieldTypesAndBackspaces() {
        TextField f = at(new TextField("Name"), 0, 0, 200, 40);
        f.type('a');
        assertEquals("", f.value());
        assertFalse(f.focused());
        assertTrue(f.onTap(5, 5));
        assertTrue(f.focused());
        f.type('a');
        f.type('b');
        assertEquals("ab", f.value());
        f.backspace();
        assertEquals("a", f.value());
        f.blur();
        f.backspace();
        assertEquals("a", f.value());
    }

    @Test
    void textFieldShowsDimPlaceholderWhenEmpty() {
        TextField f = at(new TextField("Name"), 0, 0, 200, 40);
        RecordingCanvas c = new RecordingCanvas();
        f.draw(c);
        assertTrue(c.calls().stream().anyMatch(s -> s.startsWith("text(Name,") && s.contains(String.valueOf(Theme.TEXT_DIM))));
    }

    @Test
    void labelEllipsisesWhenWiderThanBox() {
        Label l = at(new Label("x".repeat(30), 14, FontWeight.REGULAR, Theme.TEXT, Align.LEFT), 0, 0, 100, 20);
        RecordingCanvas c = new RecordingCanvas();
        l.draw(c);
        String call = c.calls().get(0);
        String drawn = call.substring("text(".length(), call.indexOf(','));
        assertTrue(drawn.endsWith("…"));
        assertTrue(c.textWidth(drawn, 14, FontWeight.REGULAR) <= 100);
        assertTrue(drawn.length() > 5);
    }

    @Test
    void labelUntouchedWhenItFits() {
        Label l = at(new Label("Hi", 14, FontWeight.REGULAR, Theme.TEXT, Align.CENTER), 0, 0, 100, 20);
        RecordingCanvas c = new RecordingCanvas();
        l.draw(c);
        assertTrue(c.calls().get(0).startsWith("text(Hi, 50.0,"));
    }

    @Test
    void iconTileOpensOnTapInside() {
        AtomicInteger n = new AtomicInteger();
        IconTile t = at(new IconTile("camera", "Camera", new ImageRef.Builtin("camera"), n::incrementAndGet), 0, 0, 60, 80);
        assertFalse(t.onTap(100, 100));
        assertTrue(t.onTap(30, 30));
        assertEquals(1, n.get());
        RecordingCanvas c = new RecordingCanvas();
        t.draw(c);
        assertTrue(c.calls().get(0).startsWith("image(Builtin[name=camera]"));
        assertTrue(c.calls().get(0).endsWith(", 14.0)"));
    }
}
