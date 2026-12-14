package com.elongatedorange.ophone.core.apps;

import com.elongatedorange.ophone.core.apps.maps.Shapes;
import com.elongatedorange.ophone.core.music.MusicPlayer;
import com.elongatedorange.ophone.core.music.Track;
import com.elongatedorange.ophone.core.os.App;
import com.elongatedorange.ophone.core.os.PhoneContext;
import com.elongatedorange.ophone.core.ui.Align;
import com.elongatedorange.ophone.core.ui.Canvas;
import com.elongatedorange.ophone.core.ui.FontWeight;
import com.elongatedorange.ophone.core.ui.ImageRef;
import com.elongatedorange.ophone.core.ui.Theme;
import com.elongatedorange.ophone.core.ui.Widget;
import com.elongatedorange.ophone.core.ui.widgets.ListView;
import java.util.ArrayList;
import java.util.List;

public final class MusicApp implements App {
    public static final String ID = "music";

    static final String HELD = "Paused for your call";
    static final String NOT_AUDIBLE = "The game's Jukebox/Note Blocks volume is off";
    static final String NOTHING = "Nothing playing";
    static final String NO_TRACKS = "No music discs found";

    private static final float TITLE_Y = 54, TITLE_SIZE = 30, NOTICE_Y = 98, NOTICE_SIZE = 14;
    static final float LIST_Y = 128, ROW_H = 56;
    static final float BAR_H = 136, BAR_Y = Theme.SCREEN_H - Theme.HOME_BAR_H - BAR_H;
    static final float CONTROL_Y = BAR_Y + 96;
    static final float SHUFFLE_X = 52, PREVIOUS_X = 116, PLAY_X = 180, NEXT_X = 244, REPEAT_X = 308;
    private static final float BUTTON_REACH = 28;

    private static final float ROW_DISC_X = 36, ROW_DISC_R = 18, ROW_TEXT_X = 68, ROW_MARK_X = Theme.SCREEN_W - 30;
    private static final float NAME_SIZE = 16, ARTIST_SIZE = 13;
    private static final float CARD_X = 8, CARD_Y = BAR_Y + 8, CARD_W = Theme.SCREEN_W - 2 * CARD_X,
            CARD_H = BAR_H - 14, CARD_R = 24;
    private static final float BAR_DISC_X = 40, BAR_DISC_Y = CARD_Y + 34, BAR_DISC_R = 20, BAR_TEXT_X = 72;
    private static final float PLAY_R = 25;
    private static final int SEPARATOR = 0xFF2C2C2E, CARD_BG = Theme.SURFACE, NOTICE = 0xFFFF9F0A;
    private static final int GLYPH = Theme.TEXT, GLYPH_OFF = Theme.TEXT_DIM, GLYPH_ON = Theme.ACCENT;
    private static final int DISC_LABEL = 0xFF111113, PLAY_GLYPH = 0xFF000000;

    private PhoneContext ctx;
    private final List<Widget> rows = new ArrayList<>();
    private final ListView list = new ListView(rows);
    private List<Track> shown = List.of();

    public MusicApp() {
        list.x = 0;
        list.y = LIST_Y;
        list.w = Theme.SCREEN_W;
        list.h = BAR_Y - LIST_Y;
    }

    @Override public String id() { return ID; }

    @Override public String title() { return "Music"; }

    @Override public ImageRef icon() { return new ImageRef.Builtin("app/music"); }

    @Override
    public void onOpen(PhoneContext ctx) {
        this.ctx = ctx;
    }

    @Override
    public void onClose() {
        ctx = null;
    }

    private MusicPlayer player() {
        PhoneContext context = ctx;
        return context == null ? null : context.music();
    }

    private void sync(MusicPlayer player) {
        List<Track> tracks = player == null ? List.of() : player.tracks();
        if (tracks.equals(shown)) return;
        shown = List.copyOf(tracks);
        rows.clear();
        for (Track track : shown) rows.add(new Row(track));
    }

    static String name(String title) {
        int cut = title.indexOf(" - ");
        return cut < 0 ? title : title.substring(cut + 3);
    }

    static String artist(String title) {
        int cut = title.indexOf(" - ");
        return cut < 0 ? "" : title.substring(0, cut);
    }

    static int discColour(String id) {
        int mixed = id.hashCode() * 0x9E3779B1;
        float hue = ((mixed >>> 12) & 0xFFFF) / 65536f * 6f;
        float saturation = 0.58f, value = 0.94f;
        float chroma = value * saturation, low = value - chroma;
        float second = chroma * (1 - Math.abs(hue % 2 - 1));
        float r, g, b;
        switch ((int) hue) {
            case 0 -> { r = chroma; g = second; b = 0; }
            case 1 -> { r = second; g = chroma; b = 0; }
            case 2 -> { r = 0; g = chroma; b = second; }
            case 3 -> { r = 0; g = second; b = chroma; }
            case 4 -> { r = second; g = 0; b = chroma; }
            default -> { r = chroma; g = 0; b = second; }
        }
        return 0xFF000000 | Math.round((r + low) * 255) << 16 | Math.round((g + low) * 255) << 8
                | Math.round((b + low) * 255);
    }

    private static int shade(int argb, float factor) {
        int r = Math.round(((argb >> 16) & 0xFF) * factor), g = Math.round(((argb >> 8) & 0xFF) * factor),
                b = Math.round((argb & 0xFF) * factor);
        return 0xFF000000 | r << 16 | g << 8 | b;
    }

    @Override
    public boolean onTap(float x, float y) {
        MusicPlayer player = player();
        if (player == null) return false;
        sync(player);
        if (y < BAR_Y) return list.onTap(x, y);
        if (Math.abs(y - CONTROL_Y) <= BUTTON_REACH) {
            if (near(x, SHUFFLE_X)) player.setShuffle(!player.shuffle());
            else if (near(x, PREVIOUS_X)) player.previous();
            else if (near(x, PLAY_X)) player.toggle();
            else if (near(x, NEXT_X)) player.next();
            else if (near(x, REPEAT_X)) player.setRepeat(!player.repeat());
        }
        return true;
    }

    private static boolean near(float x, float centre) {
        return Math.abs(x - centre) <= BUTTON_REACH;
    }

    @Override
    public boolean onScroll(float x, float y, float amount) {
        MusicPlayer player = player();
        if (player == null) return false;
        sync(player);
        return list.onScroll(x, y, amount);
    }

    @Override
    public void draw(Canvas c, float partialTick) {
        c.fillRect(0, 0, Theme.SCREEN_W, Theme.SCREEN_H, Theme.BG);
        c.text("Music", 20, TITLE_Y, TITLE_SIZE, FontWeight.SEMIBOLD, Theme.TEXT, Align.LEFT);
        MusicPlayer player = player();
        sync(player);
        if (player != null && !player.audible()) {
            c.text(NOT_AUDIBLE, 20, NOTICE_Y, NOTICE_SIZE, FontWeight.REGULAR, NOTICE, Align.LEFT);
        }
        if (rows.isEmpty()) {
            c.text(NO_TRACKS, Theme.SCREEN_W / 2f, LIST_Y + 120, 17, FontWeight.REGULAR, Theme.TEXT_DIM, Align.CENTER);
        } else {
            list.draw(c);
        }
        drawBar(c, player);
    }

    private void drawBar(Canvas c, MusicPlayer player) {
        c.fillRoundRect(CARD_X, CARD_Y, CARD_W, CARD_H, CARD_R, CARD_BG);
        Track current = player == null ? null : player.current().orElse(null);
        boolean playing = player != null && player.playing();
        boolean held = player != null && player.heldForCall();
        float textW = CARD_X + CARD_W - 16 - BAR_TEXT_X;
        if (current == null) {
            drawDisc(c, BAR_DISC_X, BAR_DISC_Y, BAR_DISC_R, SEPARATOR);
            c.text(NOTHING, BAR_TEXT_X, BAR_DISC_Y - NAME_SIZE / 2 - 1, NAME_SIZE, FontWeight.SEMIBOLD,
                    Theme.TEXT_DIM, Align.LEFT);
        } else {
            drawDisc(c, BAR_DISC_X, BAR_DISC_Y, BAR_DISC_R, discColour(current.id()));
            String line = held ? HELD : artist(current.title());
            float nameY = line.isEmpty() ? BAR_DISC_Y - NAME_SIZE / 2 - 1 : BAR_DISC_Y - 19;
            c.text(fit(c, name(current.title()), NAME_SIZE, FontWeight.SEMIBOLD, textW), BAR_TEXT_X, nameY,
                    NAME_SIZE, FontWeight.SEMIBOLD, Theme.TEXT, Align.LEFT);
            if (!line.isEmpty()) {
                c.text(fit(c, line, ARTIST_SIZE, FontWeight.REGULAR, textW), BAR_TEXT_X, BAR_DISC_Y + 3,
                        ARTIST_SIZE, FontWeight.REGULAR, held ? NOTICE : Theme.TEXT_DIM, Align.LEFT);
            }
        }
        boolean shuffle = player != null && player.shuffle(), repeat = player != null && player.repeat();
        drawShuffle(c, SHUFFLE_X, CONTROL_Y, shuffle ? GLYPH_ON : GLYPH_OFF);
        if (shuffle) Shapes.disc(c, SHUFFLE_X, CONTROL_Y + 18, 2, GLYPH_ON);
        drawSkip(c, PREVIOUS_X, CONTROL_Y, -1);
        Shapes.disc(c, PLAY_X, CONTROL_Y, PLAY_R, GLYPH);
        if (playing) {
            c.fillRoundRect(PLAY_X - 8, CONTROL_Y - 8, 16, 16, 3, PLAY_GLYPH);
        } else {
            Shapes.polygon(c, new float[] {PLAY_X - 6, CONTROL_Y - 10, PLAY_X + 10, CONTROL_Y, PLAY_X - 6,
                    CONTROL_Y + 10}, PLAY_GLYPH);
        }
        drawSkip(c, NEXT_X, CONTROL_Y, 1);
        drawRepeat(c, REPEAT_X, CONTROL_Y, repeat ? GLYPH_ON : GLYPH_OFF);
        if (repeat) Shapes.disc(c, REPEAT_X, CONTROL_Y + 18, 2, GLYPH_ON);
    }

    private static void drawDisc(Canvas c, float cx, float cy, float r, int colour) {
        Shapes.disc(c, cx, cy, r, colour);
        Shapes.disc(c, cx, cy, r * 0.74f, shade(colour, 0.7f));
        Shapes.disc(c, cx, cy, r * 0.66f, colour);
        Shapes.disc(c, cx, cy, r * 0.4f, DISC_LABEL);
        Shapes.disc(c, cx, cy, r * 0.12f, colour);
    }

    private static void drawSkip(Canvas c, float cx, float cy, int direction) {
        Shapes.polygon(c, new float[] {cx - 9 * direction, cy - 9, cx + 5 * direction, cy, cx - 9 * direction,
                cy + 9}, GLYPH);
        c.fillRoundRect(direction > 0 ? cx + 6 : cx - 10, cy - 9, 4, 18, 1.5f, GLYPH);
    }

    private static void drawShuffle(Canvas c, float cx, float cy, int colour) {
        for (int side = -1; side <= 1; side += 2) {
            float from = cy - 6 * side, to = cy + 6 * side;
            c.fillRect(cx - 11, from - 1, 7, 2, colour);
            Shapes.line(c, cx - 5, from, cx + 3, to, 2, colour);
            c.fillRect(cx + 2, to - 1, 6, 2, colour);
            Shapes.polygon(c, new float[] {cx + 7, to - 4.5f, cx + 12, to, cx + 7, to + 4.5f}, colour);
        }
    }

    private static void drawRepeat(Canvas c, float cx, float cy, int colour) {
        c.fillRoundRect(cx - 11, cy - 7, 22, 14, 7, colour);
        c.fillRoundRect(cx - 9, cy - 5, 18, 10, 5, CARD_BG);
        c.fillRect(cx + 1, cy - 8, 6, 4, CARD_BG);
        Shapes.polygon(c, new float[] {cx - 3, cy - 10.5f, cx + 2.5f, cy - 6, cx - 3, cy - 1.5f}, colour);
    }

    private static String fit(Canvas c, String s, float size, FontWeight weight, float width) {
        if (c.textWidth(s, size, weight) <= width) return s;
        int end = s.length();
        while (end > 0 && c.textWidth(s.substring(0, end) + "...", size, weight) > width) {
            end--;
            if (end > 0 && Character.isHighSurrogate(s.charAt(end - 1))) end--;
        }
        return s.substring(0, end).stripTrailing() + "...";
    }

    private final class Row extends Widget {
        private final Track track;

        Row(Track track) {
            this.track = track;
            this.h = ROW_H;
        }

        @Override
        public void draw(Canvas c) {
            MusicPlayer player = player();
            boolean chosen = player != null
                    && player.current().map(current -> current.id().equals(track.id())).orElse(false);
            boolean sounding = chosen && player.playing() && !player.heldForCall();
            float cy = y + h / 2;
            drawDisc(c, ROW_DISC_X, cy, ROW_DISC_R, discColour(track.id()));
            String name = name(track.title()), artist = artist(track.title());
            float textW = (sounding ? ROW_MARK_X - 14 : w - 16) - ROW_TEXT_X;
            float nameY = artist.isEmpty() ? cy - NAME_SIZE / 2 - 1 : cy - 19;
            c.text(fit(c, name, NAME_SIZE, FontWeight.SEMIBOLD, textW), ROW_TEXT_X, nameY, NAME_SIZE,
                    FontWeight.SEMIBOLD, chosen ? Theme.ACCENT : Theme.TEXT, Align.LEFT);
            if (!artist.isEmpty()) {
                c.text(fit(c, artist, ARTIST_SIZE, FontWeight.REGULAR, textW), ROW_TEXT_X, cy + 3, ARTIST_SIZE,
                        FontWeight.REGULAR, Theme.TEXT_DIM, Align.LEFT);
            }
            if (sounding) {
                float[] heights = {8, 14, 10};
                for (int i = 0; i < 3; i++) {
                    c.fillRoundRect(ROW_MARK_X - 7 + i * 5, cy + 7 - heights[i], 3, heights[i], 1.5f, Theme.ACCENT);
                }
            }
            c.fillRect(ROW_TEXT_X, y + h - 1, w - ROW_TEXT_X, 1, SEPARATOR);
        }

        @Override
        public boolean onTap(float px, float py) {
            MusicPlayer player = player();
            if (player == null || !contains(px, py)) return false;
            player.play(track.id());
            return true;
        }
    }
}
