package com.elongatedorange.ophone.core.apps.messages;

import com.elongatedorange.ophone.core.apps.MessagesApp;
import com.elongatedorange.ophone.core.apps.maps.MapText;
import com.elongatedorange.ophone.core.apps.maps.Shapes;
import com.elongatedorange.ophone.core.ui.Align;
import com.elongatedorange.ophone.core.ui.Canvas;
import com.elongatedorange.ophone.core.ui.FontWeight;
import com.elongatedorange.ophone.core.ui.Theme;
import java.util.List;

public final class LocationBubble {
    public static final float W = 244;
    public static final String OPEN = "Open in Maps", SAVE = "Save waypoint", STOP = "Stop";

    private static final float PAD = 12, INNER = W - 2 * PAD, RADIUS = 16;
    private static final float LABEL_SIZE = 16, LABEL_H = 24, COORDS_SIZE = 15, COORDS_H = 22, SMALL_SIZE = 13,
            SMALL_H = 18;
    private static final float ICON = 24;
    private static final float ACTION_H = 34, ACTION_GAP = 6, ACTION_SIZE = 15, NOTE_STEP = 17;
    private static final int ON_MINE_DIM = 0xD9FFFFFF, MINE_BUTTON = 0x33FFFFFF, THEIR_BUTTON = 0xFF2C2C2E;
    private static final int SENDING = 0xFF0A5BB0;

    public record View(String label, String dimension, String coordinates, String status, boolean running,
                       boolean mine, List<String> actions, String note, int fill) {
        public View sending() {
            return new View(label, dimension, coordinates, status, running, mine, actions, note, SENDING);
        }
    }

    private LocationBubble() {}

    public static View view(String label, String dimensionId, int x, int y, int z, String status, boolean running,
                            boolean mine, List<String> actions, String note) {
        String place = safe(label == null ? "" : label);
        return new View(place.isEmpty() ? "Location" : place, safe(MapText.dimension(dimensionId)),
                coordinates(x, y, z), status, running, mine, List.copyOf(actions), note,
                mine ? Theme.ACCENT : Theme.SURFACE);
    }

    public static String coordinates(int x, int y, int z) {
        return "X " + x + "   Y " + y + "   Z " + z;
    }

    public static String safe(String s) {
        return MessagesApp.clean(s).strip();
    }

    private static List<String> noteLines(Canvas c, View v) {
        return v.note() == null ? List.of()
                : MessagesApp.wrapLine(c, v.note(), SMALL_SIZE, FontWeight.REGULAR, INNER);
    }

    private static float actionsTop() {
        return PAD + LABEL_H + COORDS_H + 2 * SMALL_H + 4;
    }

    public static float height(Canvas c, View v) {
        float h = actionsTop();
        int n = v.actions().size();
        if (n > 0) h += ACTION_GAP + n * ACTION_H + (n - 1) * ACTION_GAP;
        int notes = noteLines(c, v).size();
        if (notes > 0) h += 6 + notes * NOTE_STEP;
        return h + PAD - 2;
    }

    public static float[] actionBox(View v, float x, float y, String action) {
        int i = v.actions().indexOf(action);
        if (i < 0) return null;
        return new float[] {x + PAD, y + actionsTop() + ACTION_GAP + i * (ACTION_H + ACTION_GAP), INNER, ACTION_H};
    }

    public static void draw(Canvas c, float x, float y, View v) {
        c.fillRoundRect(x, y, W, height(c, v), RADIUS, v.fill());
        int dim = v.mine() ? ON_MINE_DIM : Theme.TEXT_DIM;
        int lively = v.mine() ? Theme.TEXT : Theme.OK;

        pin(c, x + PAD + 8, y + PAD + 8, v.running() ? lively : v.mine() ? Theme.TEXT : Theme.ACCENT, v.fill());
        float ty = y + PAD;
        c.text(MapText.ellipsize(c, v.label(), LABEL_SIZE, FontWeight.SEMIBOLD, INNER - ICON), x + PAD + ICON,
                ty + (LABEL_H - LABEL_SIZE) / 2 - 2, LABEL_SIZE, FontWeight.SEMIBOLD, Theme.TEXT, Align.LEFT);
        ty += LABEL_H;
        c.text(MapText.ellipsize(c, v.coordinates(), COORDS_SIZE, FontWeight.REGULAR, INNER), x + PAD,
                ty + (COORDS_H - COORDS_SIZE) / 2, COORDS_SIZE, FontWeight.REGULAR, Theme.TEXT, Align.LEFT);
        ty += COORDS_H;
        c.text(MapText.ellipsize(c, v.dimension(), SMALL_SIZE, FontWeight.REGULAR, INNER), x + PAD,
                ty + (SMALL_H - SMALL_SIZE) / 2, SMALL_SIZE, FontWeight.REGULAR, dim, Align.LEFT);
        ty += SMALL_H;
        c.text(MapText.ellipsize(c, v.status(), SMALL_SIZE, FontWeight.REGULAR, INNER), x + PAD,
                ty + (SMALL_H - SMALL_SIZE) / 2, SMALL_SIZE, v.running() ? FontWeight.SEMIBOLD : FontWeight.REGULAR,
                v.running() ? lively : dim, Align.LEFT);

        for (String action : v.actions()) {
            float[] box = actionBox(v, x, y, action);
            c.fillRoundRect(box[0], box[1], box[2], box[3], 10, v.mine() ? MINE_BUTTON : THEIR_BUTTON);
            c.text(action, box[0] + box[2] / 2, box[1] + (box[3] - ACTION_SIZE) / 2, ACTION_SIZE, FontWeight.SEMIBOLD,
                    v.mine() ? Theme.TEXT : STOP.equals(action) ? Theme.DANGER : Theme.ACCENT, Align.CENTER);
        }
        List<String> notes = noteLines(c, v);
        if (!notes.isEmpty()) {
            int n = v.actions().size();
            float ny = y + actionsTop() + (n > 0 ? ACTION_GAP + n * ACTION_H + (n - 1) * ACTION_GAP : 0) + 6;
            for (String line : notes) {
                c.text(line, x + PAD, ny + (NOTE_STEP - SMALL_SIZE) / 2, SMALL_SIZE, FontWeight.REGULAR, dim,
                        Align.LEFT);
                ny += NOTE_STEP;
            }
        }
    }

    public static void pin(Canvas c, float cx, float cy, int colour, int hole) {
        Shapes.polygon(c, new float[] {cx - 5.6f, cy + 3.2f, cx + 5.6f, cy + 3.2f, cx, cy + 11.5f}, colour);
        Shapes.disc(c, cx, cy, 6.5f, colour);
        Shapes.disc(c, cx, cy, 2.6f, hole);
    }
}
