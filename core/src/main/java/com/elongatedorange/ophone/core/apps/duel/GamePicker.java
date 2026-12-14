package com.elongatedorange.ophone.core.apps.duel;

import com.elongatedorange.ophone.core.apps.MessagesApp;
import com.elongatedorange.ophone.core.duel.DuelKinds;
import com.elongatedorange.ophone.core.ui.Align;
import com.elongatedorange.ophone.core.ui.Canvas;
import com.elongatedorange.ophone.core.ui.FontWeight;
import com.elongatedorange.ophone.core.ui.Theme;
import com.elongatedorange.ophone.protocol.DuelKind;
import java.util.ArrayList;
import java.util.List;

public final class GamePicker {
    public interface Host {
        String friend();

        String refusal();

        boolean available(DuelKind kind);

        void pick(DuelKind kind);
    }

    public static final String CANCEL = "Cancel";
    public static final String ONE_AT_A_TIME = "One game of each kind at a time with a contact.";

    private static final float X = 12, W = Theme.SCREEN_W - 2 * X, PAD = 16;
    private static final float BOTTOM = Theme.SCREEN_H - Theme.HOME_BAR_H - 8;
    private static final float TITLE_SIZE = 15, TITLE_LINE = 20, BODY_SIZE = 14, BODY_LINE = 19, ITEM_H = 52,
            ITEM_SIZE = 17;
    private static final int SCRIM = 0x99000000, BG = 0xFF2C2C2E, SEPARATOR = 0xFF3A3A3C;
    private static final int NAME_SHOWN = 20;

    private record Entry(String label, boolean enabled, DuelKind kind) {}

    private final Host host;
    private boolean open;
    private float[] entryTops;
    private float top;
    private List<Entry> drawn = List.of();

    public GamePicker(Host host) {
        this.host = host;
    }

    public boolean isOpen() {
        return open;
    }

    public void open() {
        open = true;
        entryTops = null;
        drawn = List.of();
    }

    public void close() {
        open = false;
        entryTops = null;
        drawn = List.of();
    }

    private List<Entry> entries() {
        if (!open) return List.of();
        boolean can = host.refusal() == null;
        List<Entry> out = new ArrayList<>();
        for (DuelKind kind : DuelKinds.kinds()) {
            out.add(new Entry(DuelKinds.title(kind), can && host.available(kind), kind));
        }
        out.add(new Entry(CANCEL, true, null));
        return out;
    }

    public List<String> options() {
        return entries().stream().filter(Entry::enabled).map(Entry::label).toList();
    }

    public float[] optionCentre(String label) {
        if (entryTops == null) return null;
        for (int i = 0; i < drawn.size(); i++) {
            if (drawn.get(i).label().equals(label) && drawn.get(i).enabled()) {
                return new float[] {X + W / 2, entryTops[i] + ITEM_H / 2};
            }
        }
        return null;
    }

    public void draw(Canvas c) {
        if (!open) return;
        List<Entry> entries = entries();
        String friend = host.friend();
        if (friend.codePointCount(0, friend.length()) > NAME_SHOWN) {
            friend = friend.substring(0, friend.offsetByCodePoints(0, NAME_SHOWN)) + "…";
        }
        float wide = W - 2 * PAD;
        List<String> title = MessagesApp.wrapLine(c, "Play a game with " + friend, TITLE_SIZE, FontWeight.SEMIBOLD,
                wide);
        String refusal = host.refusal();
        boolean someDim = entries.stream().anyMatch(e -> !e.enabled());
        List<String> body = refusal != null ? MessagesApp.wrapLine(c, refusal, BODY_SIZE, FontWeight.REGULAR, wide)
                : someDim ? MessagesApp.wrapLine(c, ONE_AT_A_TIME, BODY_SIZE, FontWeight.REGULAR, wide) : List.of();
        float text = title.size() * TITLE_LINE + (body.isEmpty() ? 0 : 6 + body.size() * BODY_LINE);
        float height = PAD + text + 12 + entries.size() * ITEM_H;
        top = BOTTOM - height;
        c.fillRect(0, 0, Theme.SCREEN_W, Theme.SCREEN_H, SCRIM);
        c.fillRoundRect(X, top, W, height, 16, BG);
        float y = top + PAD;
        for (String line : title) {
            c.text(line, Theme.SCREEN_W / 2f, y + (TITLE_LINE - TITLE_SIZE) / 2, TITLE_SIZE, FontWeight.SEMIBOLD,
                    Theme.TEXT, Align.CENTER);
            y += TITLE_LINE;
        }
        if (!body.isEmpty()) y += 6;
        for (String line : body) {
            c.text(line, Theme.SCREEN_W / 2f, y + (BODY_LINE - BODY_SIZE) / 2, BODY_SIZE, FontWeight.REGULAR,
                    Theme.TEXT_DIM, Align.CENTER);
            y += BODY_LINE;
        }
        y += 12;
        float[] tops = new float[entries.size()];
        for (int i = 0; i < entries.size(); i++) {
            Entry e = entries.get(i);
            tops[i] = y;
            c.fillRect(X, y, W, 1, SEPARATOR);
            c.text(e.label(), Theme.SCREEN_W / 2f, y + (ITEM_H - ITEM_SIZE) / 2, ITEM_SIZE, FontWeight.REGULAR,
                    e.enabled() ? Theme.ACCENT : Theme.TEXT_DIM, Align.CENTER);
            y += ITEM_H;
        }
        entryTops = tops;
        drawn = entries;
    }

    public boolean onTap(float x, float y) {
        if (!open) return false;
        if (entryTops == null) return true;
        if (x < X || x >= X + W || y < top || y >= BOTTOM) {
            close();
            return true;
        }
        List<Entry> now = entries();
        for (int i = 0; i < drawn.size() && i < now.size(); i++) {
            if (y >= entryTops[i] && y < entryTops[i] + ITEM_H) {
                Entry e = now.get(i);
                if (!e.enabled() || !e.label().equals(drawn.get(i).label())) return true;
                close();
                if (e.kind() != null) host.pick(e.kind());
                return true;
            }
        }
        return true;
    }
}
