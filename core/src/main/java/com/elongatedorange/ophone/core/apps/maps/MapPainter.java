package com.elongatedorange.ophone.core.apps.maps;

import com.elongatedorange.ophone.core.maps.SurfaceGrid;
import com.elongatedorange.ophone.core.ui.Align;
import com.elongatedorange.ophone.core.ui.Canvas;
import com.elongatedorange.ophone.core.ui.FontWeight;
import com.elongatedorange.ophone.core.ui.ImageRef;
import com.elongatedorange.ophone.core.ui.Theme;
import java.util.List;

public final class MapPainter {
    public enum Kind { WAYPOINT, DEATH, POINT, CONTACT, CONTACT_LIVE }

    public record Mark(Kind kind, double x, double z, int colour, String label, boolean ringed) {}

    public record Scene(double centreX, double centreZ, int blocksAcross, boolean picture, double pictureX,
                        double pictureZ, boolean player, double playerX, double playerZ, float playerYaw,
                        List<Mark> marks, String line, boolean following) {}

    static final String RECENTRE = "My position";

    private static final int GROUND = SurfaceGrid.FLAT, GRID = 0xFF2B3038;
    private static final int PLATE = 0xC7000000, OUTLINE = 0xB3000000, LIVE_HALO = 0x4034C759;
    private static final float LABEL_SIZE = 12, LABEL_H = 18, LABEL_MAX_W = 112, CONTACT_LABEL_MAX_W = 150;
    private static final float PLATE_SIZE = 13, PLATE_H = 24, EDGE = 10;
    private static final float ARROW = 15;
    private static final int WIDEST = 128;

    private MapPainter() {}

    public static float arrowTurn(float yaw) {
        if (!Float.isFinite(yaw)) return 0f;
        float turn = (yaw + 180f) % 360f;
        return turn < 0 ? turn + 360f : turn;
    }

    public static float[] recentreBox(float x, float y, float size) {
        float w = 104;
        return new float[] {x + size - EDGE - w, y + size - EDGE - PLATE_H, w, PLATE_H};
    }

    public static void draw(Canvas c, float x, float y, float size, float radius, int around, Scene s) {
        c.fillRect(x, y, size, size, GROUND);
        c.pushClip(x, y, size, size);
        int blocks = s.blocksAcross();
        float k = size / blocks;
        double west = s.centreX() - blocks / 2.0, north = s.centreZ() - blocks / 2.0;
        boolean known = Double.isFinite(west) && Double.isFinite(north);
        if (known) {
            double firstX = Math.ceil(west / 16) * 16, firstZ = Math.ceil(north / 16) * 16;
            for (int i = 0; i <= blocks / 16; i++) {
                c.fillRect(x + (float) (firstX + 16 * i - west) * k - 0.5f, y, 1, size, GRID);
                c.fillRect(x, y + (float) (firstZ + 16 * i - north) * k - 0.5f, size, 1, GRID);
            }
            if (s.picture() && s.following()) {
                c.image(new ImageRef.SurfaceMap(blocks), x, y, size, size, 0);
            } else if (s.picture()) {
                float side = WIDEST * k, reach = (size + side) / 2;
                float px = x + (float) (s.pictureX() - west) * k, pz = y + (float) (s.pictureZ() - north) * k;
                if (Math.abs(px - (x + size / 2)) < reach && Math.abs(pz - (y + size / 2)) < reach) {
                    c.image(new ImageRef.SurfaceMap(WIDEST), px - side / 2, pz - side / 2, side, side, 0);
                }
            }
            for (Mark m : s.marks()) {
                if (!m.ringed() && !contact(m)) mark(c, x, y, size, k, west, north, m);
            }
            for (Mark m : s.marks()) {
                if (!m.ringed() && contact(m)) mark(c, x, y, size, k, west, north, m);
            }
            for (Mark m : s.marks()) {
                if (m.ringed()) mark(c, x, y, size, k, west, north, m);
            }
            if (s.player()) {
                float px = x + (float) (s.playerX() - west) * k, py = y + (float) (s.playerZ() - north) * k;
                if (inside(px, py, x, y, size)) player(c, px, py, arrowTurn(s.playerYaw()));
            }
        }
        if (s.line() != null) {
            String line = MapText.ellipsize(c, s.line(), PLATE_SIZE, FontWeight.REGULAR, size - 2 * EDGE - 60);
            plate(c, x + EDGE, y + EDGE + 2, c.textWidth(line, PLATE_SIZE, FontWeight.REGULAR) + 24, line,
                    FontWeight.REGULAR);
        }
        north(c, x + size - EDGE - 14, y + EDGE + 14);
        String zoom = MapText.blocks(blocks);
        plate(c, x + EDGE, y + size - EDGE - PLATE_H, c.textWidth(zoom, PLATE_SIZE, FontWeight.SEMIBOLD) + 24, zoom,
                FontWeight.SEMIBOLD);
        if (!s.following()) {
            float[] box = recentreBox(x, y, size);
            c.fillRoundRect(box[0], box[1], box[2], box[3], box[3] / 2, Theme.ACCENT);
            c.text(RECENTRE, box[0] + box[2] / 2, box[1] + (box[3] - PLATE_SIZE) / 2, PLATE_SIZE,
                    FontWeight.SEMIBOLD, Theme.TEXT, Align.CENTER);
        }
        c.popClip();
        Shapes.corners(c, x, y, size, size, radius, around);
    }

    private static boolean contact(Mark m) {
        return m.kind() == Kind.CONTACT || m.kind() == Kind.CONTACT_LIVE;
    }

    private static boolean inside(float px, float py, float x, float y, float size) {
        return px >= x && px < x + size && py >= y && py < y + size;
    }

    private static void plate(Canvas c, float x, float y, float w, String text, FontWeight weight) {
        c.fillRoundRect(x, y, w, PLATE_H, PLATE_H / 2, PLATE);
        c.text(text, x + w / 2, y + (PLATE_H - PLATE_SIZE) / 2, PLATE_SIZE, weight, Theme.TEXT, Align.CENTER);
    }

    private static void north(Canvas c, float cx, float cy) {
        Shapes.disc(c, cx, cy, 14, PLATE);
        Shapes.polygon(c, new float[] {cx, cy - 11, cx + 4, cy - 5, cx - 4, cy - 5}, Theme.DANGER);
        c.text("N", cx, cy - 4, 12, FontWeight.SEMIBOLD, Theme.TEXT, Align.CENTER);
    }

    private static void player(Canvas c, float px, float py, float turn) {
        float[] outer = Shapes.arrow(px, py, ARROW, turn);
        float[] white = Shapes.inset(outer, 1f);
        Shapes.polygon(c, outer, OUTLINE);
        Shapes.polygon(c, white, Theme.TEXT);
        Shapes.polygon(c, Shapes.inset(white, 2f), Theme.ACCENT);
    }

    private static void mark(Canvas c, float x, float y, float size, float k, double west, double north, Mark m) {
        float sx = x + (float) (m.x() - west) * k, sy = y + (float) (m.z() - north) * k;
        if (!inside(sx, sy, x, y, size)) return;
        if (m.ringed()) {
            Shapes.ring(c, sx, sy, 14.5f, 10.5f, OUTLINE);
            Shapes.ring(c, sx, sy, 13.5f, 11.5f, Theme.TEXT);
        }
        if (contact(m)) {
            contactPin(c, sx, sy, m);
            if (m.label() != null && !m.label().isEmpty()) {
                boolean live = m.kind() == Kind.CONTACT_LIVE;
                label(c, x, y, size, sx, sy, live ? 16 : 6, 25, true, m.label(), live ? Theme.OK : 0);
            }
            return;
        }
        Shapes.disc(c, sx, sy, 9, OUTLINE);
        Shapes.disc(c, sx, sy, 8, Theme.TEXT);
        switch (m.kind()) {
            case WAYPOINT -> Shapes.disc(c, sx, sy, 5.5f, m.colour() | 0xFF000000);
            case DEATH -> {
                Shapes.disc(c, sx, sy, 6.5f, Theme.DANGER);
                Shapes.line(c, sx - 3, sy - 3, sx + 3, sy + 3, 2, Theme.TEXT);
                Shapes.line(c, sx - 3, sy + 3, sx + 3, sy - 3, 2, Theme.TEXT);
            }
            case POINT -> Shapes.disc(c, sx, sy, 4, 0xFF1C1C1E);
            default -> { }
        }
        if (m.label() == null || m.label().isEmpty()) return;
        float gap = m.ringed() ? 17 : 12;
        label(c, x, y, size, sx, sy, gap, gap, false, m.label(), 0);
    }

    private static void label(Canvas c, float x, float y, float size, float sx, float sy, float below, float above,
                              boolean over, String text, int dot) {
        String label = MapText.ellipsize(c, text, LABEL_SIZE, FontWeight.SEMIBOLD,
                over ? CONTACT_LABEL_MAX_W : LABEL_MAX_W);
        float lead = dot != 0 ? 11 : 0;
        float w = c.textWidth(label, LABEL_SIZE, FontWeight.SEMIBOLD) + 12 + lead;
        float lx = Math.max(x + 4, Math.min(x + size - 4 - w, sx - w / 2));
        float under = sy + below, top = sy - above - LABEL_H;
        float ly = over ? (top < y + 4 ? under : top) : (under + LABEL_H > y + size - 4 ? top : under);
        c.fillRoundRect(lx, ly, w, LABEL_H, LABEL_H / 2, PLATE);
        if (dot != 0) c.fillRoundRect(lx + 6, ly + LABEL_H / 2 - 3.5f, 7, 7, 3.5f, dot);
        c.text(label, lx + lead + (w - lead) / 2, ly + (LABEL_H - LABEL_SIZE) / 2, LABEL_SIZE, FontWeight.SEMIBOLD,
                Theme.TEXT, Align.CENTER);
    }

    private static void contactPin(Canvas c, float sx, float sy, Mark m) {
        boolean live = m.kind() == Kind.CONTACT_LIVE;
        int colour = live ? Theme.OK : m.colour() | 0xFF000000;
        if (live) {
            Shapes.disc(c, sx, sy, 11, LIVE_HALO);
            Shapes.ring(c, sx, sy, 13, 11, Theme.OK);
        }
        float hy = sy - 12;
        Shapes.polygon(c, new float[] {sx - 8, hy + 4.5f, sx + 8, hy + 4.5f, sx, sy + 1.5f}, OUTLINE);
        Shapes.disc(c, sx, hy, 9.5f, OUTLINE);
        Shapes.polygon(c, new float[] {sx - 6.6f, hy + 4, sx + 6.6f, hy + 4, sx, sy}, Theme.TEXT);
        Shapes.disc(c, sx, hy, 8.5f, Theme.TEXT);
        Shapes.polygon(c, new float[] {sx - 4.4f, hy + 4.5f, sx + 4.4f, hy + 4.5f, sx, sy - 3}, colour);
        Shapes.disc(c, sx, hy, 6.5f, colour);
        Shapes.disc(c, sx, hy, 2.5f, Theme.TEXT);
    }
}
