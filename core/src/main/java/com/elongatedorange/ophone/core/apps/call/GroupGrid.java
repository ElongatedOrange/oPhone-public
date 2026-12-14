package com.elongatedorange.ophone.core.apps.call;

import com.elongatedorange.ophone.core.apps.call.InCallScreen.Tile;
import com.elongatedorange.ophone.core.call.CallView;
import com.elongatedorange.ophone.core.call.Calls;
import com.elongatedorange.ophone.core.ui.Align;
import com.elongatedorange.ophone.core.ui.Canvas;
import com.elongatedorange.ophone.core.ui.FigurePose;
import com.elongatedorange.ophone.core.ui.FontWeight;
import com.elongatedorange.ophone.core.ui.ImageRef;
import com.elongatedorange.ophone.core.ui.Theme;
import com.elongatedorange.ophone.protocol.Limits;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;

final class GroupGrid {
    static final float TOP = 122, BOTTOM = 612, MARGIN = 12, GAP = 8, RADIUS = 14;
    private static final float NAME_SIZE = 15, MARK_SIZE = 13, MARK_STEP = 18, NAME_BOTTOM = 28;
    private static final float SMALL_NAME_SIZE = 12, SMALL_MARK_SIZE = 11, SMALL_MARK_STEP = 14, SMALL_NAME_BOTTOM = 20;
    private static final float FIGURE_TOP = 14, TEXT_ROOM = 104, SMALL_TEXT_ROOM = 56, SCRIM_H = 96;
    private static final int TILE_BG = 0xFF2C2C2E, DIM = 0x99000000, SCRIM = 0xAA000000;
    static final String YOU = "You";
    static final String RINGING = "Ringing…";

    private final List<Tile> tiles = new ArrayList<>();

    List<Tile> tiles() {
        return List.copyOf(tiles);
    }

    void clear() {
        tiles.clear();
    }

    static List<UUID> stillRinging(CallView v) {
        Set<UUID> in = new HashSet<>();
        for (CallView.Participant p : v.others()) in.add(p.uuid());
        List<UUID> out = new ArrayList<>();
        for (UUID u : v.ringing()) {
            if (!in.contains(u) && !out.contains(u)) out.add(u);
        }
        return out;
    }

    static boolean applies(CallView v) {
        return 1 + v.others().size() + stillRinging(v).size() >= 3;
    }

    void draw(Canvas c, CallView v, Calls calls, Set<UUID> cameraSeen, Function<UUID, String> ringingName) {
        tiles.clear();
        int n = Math.min(Limits.CALL_MAX_MEMBERS, v.others().size() + stillRinging(v).size() + 1);
        int cols = columns(n);
        int rows = (n + cols - 1) / cols;
        float w = (Theme.SCREEN_W - 2 * MARGIN - (cols - 1) * GAP) / cols;
        float h = (BOTTOM - TOP - (Math.max(2, rows) - 1) * GAP) / Math.max(2, rows);
        int i = 0;
        for (CallView.Participant p : v.others()) {
            if (i >= n - 1) break;
            Tile t = place(i++, n, w, h, p.uuid(), false, false);
            drawMember(c, t, p, cameraSeen.contains(p.uuid()), calls.silenced(p.uuid()));
        }
        for (UUID u : stillRinging(v)) {
            if (i >= n - 1) break;
            Tile t = place(i++, n, w, h, u, false, true);
            drawRinging(c, t, ringingName.apply(u));
        }
        Tile mine = place(i, n, w, h, null, true, false);
        drawMine(c, mine, calls);
    }

    static int columns(int n) {
        return n <= 4 ? 2 : n <= 9 ? 3 : 4;
    }

    private Tile place(int i, int n, float w, float h, UUID who, boolean self, boolean ringing) {
        int cols = columns(n);
        int row = i / cols, col = i % cols;
        int inLastRow = n % cols;
        float x = MARGIN + col * (w + GAP);
        if (inLastRow != 0 && row == (n - 1) / cols) {
            float rowW = inLastRow * w + (inLastRow - 1) * GAP;
            x = (Theme.SCREEN_W - rowW) / 2 + col * (w + GAP);
        }
        Tile t = new Tile(who, self, ringing, x, TOP + row * (h + GAP), w, h);
        tiles.add(t);
        return t;
    }

    private void drawMember(Canvas c, Tile t, CallView.Participant p, boolean seen, boolean silenced) {
        background(c, t);
        figure(c, t);
        boolean video = p.cameraOn();
        if (video) {
            c.image(new ImageRef.CallVideo(p.uuid()), t.x(), t.y(), t.w(), t.h(), RADIUS);
            scrim(c, t);
        }
        List<Mark> marks = new ArrayList<>();
        if (!p.cameraOn() && seen) marks.add(new Mark(InCallScreen.PAUSED, Theme.TEXT_DIM));
        if (silenced) marks.add(new Mark(InCallScreen.SILENCED, Theme.DANGER));
        if (!p.micOn()) marks.add(new Mark(InCallScreen.MUTED, Theme.TEXT_DIM));
        if (!p.attached()) marks.add(new Mark(InCallScreen.RECONNECTING, CallUi.AMBER));
        label(c, t, CallUi.displayName(p.name()), Theme.TEXT, marks, video);
    }

    private void drawRinging(Canvas c, Tile t, String name) {
        background(c, t);
        figure(c, t);
        c.fillRoundRect(t.x(), t.y(), t.w(), t.h(), RADIUS, DIM);
        if (name == null || name.isEmpty()) {
            label(c, t, RINGING, Theme.TEXT_DIM, List.of(), false);
        } else {
            label(c, t, name, Theme.TEXT_DIM, List.of(new Mark(RINGING, Theme.TEXT_DIM)), false);
        }
    }

    private void drawMine(Canvas c, Tile t, Calls calls) {
        background(c, t);
        figure(c, t);
        boolean video = calls.cameraOn();
        if (video) {
            c.image(new ImageRef.Live(calls.feed()), t.x(), t.y(), t.w(), t.h(), RADIUS);
            scrim(c, t);
        }
        List<Mark> marks = calls.muted() ? List.of(new Mark(InCallScreen.MUTED, Theme.TEXT_DIM)) : List.of();
        label(c, t, YOU, Theme.TEXT, marks, video);
    }

    private static void background(Canvas c, Tile t) {
        c.fillRoundRect(t.x(), t.y(), t.w(), t.h(), RADIUS, TILE_BG);
    }

    private static boolean small(Tile t) {
        return t.w() < (Theme.SCREEN_W - 2 * MARGIN - GAP) / 2 - 1;
    }

    private static void figure(Canvas c, Tile t) {
        float fh = Math.max(32, t.h() - (small(t) ? SMALL_TEXT_ROOM : TEXT_ROOM));
        c.playerFigure(t.x() + (t.w() - fh / 2) / 2, t.y() + FIGURE_TOP, fh, FigurePose.STAND);
    }

    private static void scrim(Canvas c, Tile t) {
        c.gradient(t.x(), t.y() + t.h() - SCRIM_H, t.w(), SCRIM_H, 0, SCRIM);
    }

    private record Mark(String text, int argb) {}

    private static void label(Canvas c, Tile t, String name, int argb, List<Mark> marks, boolean overVideo) {
        boolean small = small(t);
        float nameSize = small ? SMALL_NAME_SIZE : NAME_SIZE, markSize = small ? SMALL_MARK_SIZE : MARK_SIZE;
        float step = small ? SMALL_MARK_STEP : MARK_STEP;
        float cx = t.x() + t.w() / 2, width = t.w() - (small ? 8 : 16);
        float y = t.y() + t.h() - (small ? SMALL_NAME_BOTTOM : NAME_BOTTOM);
        c.text(CallUi.ellipsize(c, name, nameSize, FontWeight.SEMIBOLD, width), cx, y, nameSize,
                FontWeight.SEMIBOLD, argb, Align.CENTER);
        for (Mark m : marks) {
            y -= step;
            int colour = overVideo && m.argb() == Theme.TEXT_DIM ? Theme.TEXT : m.argb();
            c.text(CallUi.ellipsize(c, m.text(), markSize, FontWeight.REGULAR, width), cx, y, markSize,
                    FontWeight.REGULAR, colour, Align.CENTER);
        }
    }
}
