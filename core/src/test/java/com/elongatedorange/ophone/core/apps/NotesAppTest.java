package com.elongatedorange.ophone.core.apps;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.elongatedorange.ophone.core.data.NoteStore;
import com.elongatedorange.ophone.core.input.PhoneKey;
import com.elongatedorange.ophone.core.testing.RecordingCanvas;
import com.elongatedorange.ophone.core.ui.Theme;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class NotesAppTest {
    @TempDir Path dir;
    private NoteStore store;
    private NotesApp app;

    @BeforeEach
    void setUp() {
        store = new NoteStore(dir.resolve("notes"));
        app = new NotesApp(store, Clock.fixed(Instant.ofEpochMilli(5_000L), ZoneOffset.UTC));
        app.onOpen(null);
    }

    private void type(String s) {
        for (char ch : s.toCharArray()) {
            if (ch == '\n') app.onKey(PhoneKey.ENTER, true);
            else app.onChar(ch);
        }
    }

    private boolean tapNew() {
        return app.onTap(Theme.SCREEN_W - 30, 60);
    }

    private String drawn() {
        RecordingCanvas c = new RecordingCanvas();
        app.draw(c, 0f);
        return String.join("\n", c.calls());
    }

    @Test
    void aNoteIsKeptWhenYouLeaveItAndListedByItsFirstLine() {
        assertTrue(drawn().contains(NotesApp.EMPTY));
        assertTrue(tapNew());
        type("Shopping\n12 iron, 3 redstone");
        assertTrue(app.onBack());

        List<NoteStore.Note> notes = store.list();
        assertEquals(1, notes.size());
        assertEquals("Shopping", notes.getFirst().title());
        assertEquals("12 iron, 3 redstone", notes.getFirst().preview());
        assertTrue(drawn().contains("Shopping"));
    }

    @Test
    void aNoteCanBeReopenedEditedAndSurvivesTheAppClosing() {
        tapNew();
        type("Base at 100 64");
        app.onBack();
        assertTrue(app.onTap(100, NotesApp.LIST_Y + 20));
        assertEquals("Base at 100 64", app.text());
        app.onKey(PhoneKey.BACKSPACE, true);
        type("5");
        app.onClose();

        assertEquals("Base at 100 65", new NoteStore(dir.resolve("notes")).list().getFirst().text());
    }

    @Test
    void anEmptyNoteIsNotKeptAndDeleteAsksTwice() {
        tapNew();
        app.onBack();
        assertTrue(store.list().isEmpty());

        tapNew();
        type("temp");
        app.onBack();
        app.onTap(100, NotesApp.LIST_Y + 20);
        app.onTap(Theme.SCREEN_W - 30, 60);
        assertTrue(app.editing());
        assertEquals(1, store.list().size());
        app.onTap(Theme.SCREEN_W - 30, 60);
        assertFalse(app.editing());
        assertTrue(store.list().isEmpty());
    }

    @Test
    void longLinesWrapInsideTheScreen() {
        RecordingCanvas c = new RecordingCanvas();
        List<String> lines = NotesApp.wrap(c, "one two three four five six seven eight nine ten eleven twelve "
                + "thirteen\n\nlast", 200);
        assertTrue(lines.size() > 3, lines.toString());
        assertEquals("last", lines.getLast());
        assertEquals("", lines.get(lines.size() - 2));
        for (String line : lines) {
            assertTrue(c.textWidth(line, NotesApp.TEXT_SIZE, com.elongatedorange.ophone.core.ui.FontWeight.REGULAR)
                    <= 200, line);
        }
    }
}
