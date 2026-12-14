package com.elongatedorange.ophone.core.apps;

import com.elongatedorange.ophone.core.data.NoteStore;
import com.elongatedorange.ophone.core.input.KeyCapture;
import com.elongatedorange.ophone.core.input.PhoneKey;
import com.elongatedorange.ophone.core.os.App;
import com.elongatedorange.ophone.core.ui.Align;
import com.elongatedorange.ophone.core.ui.Canvas;
import com.elongatedorange.ophone.core.ui.FontWeight;
import com.elongatedorange.ophone.core.ui.ImageRef;
import com.elongatedorange.ophone.core.ui.Theme;
import java.time.Clock;
import java.time.Instant;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

public final class NotesApp implements App {
    public static final String ID = "notes";

    static final String NEW = "New", DONE = "Done", DELETE = "Delete", EMPTY = "No notes yet";
    static final String FULL = "Delete a note to make room.";
    static final float PAD = 20, TITLE_Y = 54, LIST_Y = 110, ROW_H = 64;
    static final float LIST_BOTTOM = Theme.SCREEN_H - Theme.HOME_BAR_H - 8;
    static final float TOP_ROW_BOTTOM = 92, EDGE_W = 110;
    static final float TEXT_Y = 104, TEXT_SIZE = 17, LINE_H = 24;
    private static final int PAPER = 0xFFFFD60A, SEPARATOR = 0xFF2C2C2E;
    private static final int CURSOR_BLINK_TICKS = 10;
    private static final DateTimeFormatter WHEN = DateTimeFormatter.ofPattern("d MMM, HH:mm", Locale.ENGLISH);

    private final NoteStore store;
    private final Clock clock;
    private List<NoteStore.Note> notes = List.of();
    private String editing;
    private StringBuilder text = new StringBuilder();
    private String savedText = "";
    private float listScroll;
    private int ticks;
    private boolean deleteArmed, refused;

    public NotesApp(NoteStore store, Clock clock) {
        this.store = store;
        this.clock = clock;
    }

    @Override public String id() { return ID; }

    @Override public String title() { return "Notes"; }

    @Override public ImageRef icon() { return new ImageRef.Builtin("app/notes"); }

    boolean editing() {
        return editing != null;
    }

    String text() {
        return text.toString();
    }

    @Override
    public void onOpen(com.elongatedorange.ophone.core.os.PhoneContext ctx) {
        notes = store.list();
    }

    @Override
    public void onClose() {
        keep();
        editing = null;
    }

    @Override
    public void onPause() {
        keep();
    }

    @Override
    public void tick() {
        ticks++;
    }

    private void keep() {
        if (editing == null) {
            return;
        }
        String now = text.toString();
        if (now.isBlank()) {
            store.delete(editing);
            savedText = "";
        } else if (!now.equals(savedText) && store.save(editing, now)) {
            savedText = now;
        }
    }

    private void open(String id, String content) {
        editing = id;
        text = new StringBuilder(content);
        savedText = content;
        deleteArmed = false;
    }

    private void leave() {
        keep();
        editing = null;
        notes = store.list();
    }

    static List<String> wrap(Canvas c, String content, float width) {
        List<String> lines = new ArrayList<>();
        for (String paragraph : content.split("\n", -1)) {
            String line = null;
            for (String word : paragraph.split(" ", -1)) {
                String joined = line == null ? word : line + " " + word;
                if (c.textWidth(joined, TEXT_SIZE, FontWeight.REGULAR) <= width) {
                    line = joined;
                    continue;
                }
                if (line != null && !line.isEmpty()) {
                    lines.add(line);
                }
                String rest = word;
                while (c.textWidth(rest, TEXT_SIZE, FontWeight.REGULAR) > width && rest.length() > 1) {
                    int cut = rest.length() - 1;
                    while (cut > 1 && c.textWidth(rest.substring(0, cut), TEXT_SIZE, FontWeight.REGULAR) > width) {
                        cut--;
                    }
                    lines.add(rest.substring(0, cut));
                    rest = rest.substring(cut);
                }
                line = rest;
            }
            lines.add(line == null ? "" : line);
        }
        return lines;
    }

    @Override
    public void draw(Canvas c, float partialTick) {
        c.fillRect(0, 0, Theme.SCREEN_W, Theme.SCREEN_H, Theme.BG);
        if (editing == null) {
            drawList(c);
        } else {
            drawNote(c);
        }
    }

    private void drawList(Canvas c) {
        c.text(title(), PAD, TITLE_Y, 30, FontWeight.SEMIBOLD, Theme.TEXT, Align.LEFT);
        c.text(NEW, Theme.SCREEN_W - PAD, TITLE_Y + 10, 17, FontWeight.SEMIBOLD, PAPER, Align.RIGHT);
        if (refused) {
            c.text(FULL, Theme.SCREEN_W / 2f, LIST_Y - 16, 13, FontWeight.REGULAR, Theme.DANGER, Align.CENTER);
        }
        if (notes.isEmpty()) {
            c.text(EMPTY, Theme.SCREEN_W / 2f, 300, 17, FontWeight.REGULAR, Theme.TEXT_DIM, Align.CENTER);
            return;
        }
        float most = Math.max(0, notes.size() * ROW_H - (LIST_BOTTOM - LIST_Y));
        listScroll = Math.max(0, Math.min(most, listScroll));
        c.pushClip(0, LIST_Y, Theme.SCREEN_W, LIST_BOTTOM - LIST_Y);
        for (int i = 0; i < notes.size(); i++) {
            float y = LIST_Y + i * ROW_H - listScroll;
            if (y + ROW_H <= LIST_Y || y >= LIST_BOTTOM) {
                continue;
            }
            NoteStore.Note note = notes.get(i);
            c.text(fit(c, note.title(), 17, FontWeight.SEMIBOLD), PAD, y + 10, 17, FontWeight.SEMIBOLD, Theme.TEXT,
                    Align.LEFT);
            String when = WHEN.format(Instant.ofEpochMilli(note.changedAtMillis()).atZone(clock.getZone()));
            c.text(fit(c, when + "  " + note.preview(), 14, FontWeight.REGULAR), PAD, y + 36, 14,
                    FontWeight.REGULAR, Theme.TEXT_DIM, Align.LEFT);
            c.fillRect(PAD, y + ROW_H - 1, Theme.SCREEN_W - PAD, 1, SEPARATOR);
        }
        c.popClip();
    }

    private static String fit(Canvas c, String s, float size, FontWeight weight) {
        float room = Theme.SCREEN_W - 2 * PAD;
        if (c.textWidth(s, size, weight) <= room) {
            return s;
        }
        String cut = s;
        while (cut.length() > 1 && c.textWidth(cut + "...", size, weight) > room) {
            cut = cut.substring(0, cut.length() - 1);
        }
        return cut + "...";
    }

    private void drawNote(Canvas c) {
        c.text(DONE, PAD, TITLE_Y + 2, 17, FontWeight.SEMIBOLD, PAPER, Align.LEFT);
        c.text(deleteArmed ? DELETE + "?" : DELETE, Theme.SCREEN_W - PAD, TITLE_Y + 2, 17, FontWeight.REGULAR,
                Theme.DANGER, Align.RIGHT);
        float bottom = LIST_BOTTOM;
        List<String> lines = wrap(c, text.toString(), Theme.SCREEN_W - 2 * PAD);
        int room = (int) ((bottom - TEXT_Y) / LINE_H);
        int first = Math.max(0, lines.size() - room);
        c.pushClip(0, TEXT_Y, Theme.SCREEN_W, bottom - TEXT_Y);
        for (int i = first; i < lines.size(); i++) {
            float y = TEXT_Y + (i - first) * LINE_H;
            boolean heading = i == 0;
            c.text(lines.get(i), PAD, y, TEXT_SIZE, heading ? FontWeight.SEMIBOLD : FontWeight.REGULAR, Theme.TEXT,
                    Align.LEFT);
        }
        if (text.isEmpty()) {
            c.text("Start typing", PAD + 6, TEXT_Y, TEXT_SIZE, FontWeight.REGULAR, Theme.TEXT_DIM, Align.LEFT);
        }
        if (ticks / CURSOR_BLINK_TICKS % 2 == 0) {
            String last = lines.get(lines.size() - 1);
            FontWeight weight = lines.size() == 1 ? FontWeight.SEMIBOLD : FontWeight.REGULAR;
            float x = PAD + c.textWidth(last, TEXT_SIZE, weight) + 1;
            c.fillRect(x, TEXT_Y + (lines.size() - 1 - first) * LINE_H, 2, TEXT_SIZE + 3, PAPER);
        }
        c.popClip();
    }

    @Override
    public boolean onTap(float x, float y) {
        if (editing != null) {
            if (y < TOP_ROW_BOTTOM && x < EDGE_W) {
                leave();
                return true;
            }
            if (y < TOP_ROW_BOTTOM && x >= Theme.SCREEN_W - EDGE_W) {
                if (!deleteArmed) {
                    deleteArmed = true;
                } else {
                    store.delete(editing);
                    editing = null;
                    notes = store.list();
                }
                return true;
            }
            deleteArmed = false;
            return false;
        }
        if (y < TOP_ROW_BOTTOM && x >= Theme.SCREEN_W - EDGE_W) {
            refused = store.full();
            if (!refused) {
                open(store.newId(), "");
            }
            return true;
        }
        if (y < LIST_Y || y >= LIST_BOTTOM) {
            return false;
        }
        int i = (int) Math.floor((y - LIST_Y + listScroll) / ROW_H);
        if (i < 0 || i >= notes.size()) {
            return false;
        }
        open(notes.get(i).id(), notes.get(i).text());
        return true;
    }

    @Override
    public boolean onScroll(float x, float y, float amount) {
        if (editing != null) {
            return false;
        }
        listScroll = Math.max(0, listScroll - amount);
        return true;
    }

    @Override
    public KeyCapture keyCapture() {
        return editing != null ? KeyCapture.TEXT : KeyCapture.NONE;
    }

    @Override
    public boolean onChar(char ch) {
        if (editing == null) {
            return false;
        }
        if (ch >= ' ' && ch != 127 && text.length() < NoteStore.NOTE_MAX_CHARS) {
            text.append(ch);
            deleteArmed = false;
        }
        return true;
    }

    @Override
    public boolean onKey(PhoneKey key, boolean down) {
        if (editing == null) {
            return false;
        }
        if (down && key == PhoneKey.BACKSPACE && !text.isEmpty()) {
            text.setLength(text.length() - 1);
        } else if (down && key == PhoneKey.ENTER && text.length() < NoteStore.NOTE_MAX_CHARS) {
            text.append('\n');
        }
        return true;
    }

    @Override
    public boolean onBack() {
        if (editing == null) {
            return false;
        }
        leave();
        return true;
    }

    @Override
    public int screenDepth() {
        return editing == null ? 0 : 1;
    }
}
