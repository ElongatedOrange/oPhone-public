package com.elongatedorange.ophone.core.apps.messages;

import com.elongatedorange.ophone.core.apps.MessagesApp;
import com.elongatedorange.ophone.core.apps.maps.MapText;
import com.elongatedorange.ophone.core.maps.WorldPos;
import com.elongatedorange.ophone.core.ui.Align;
import com.elongatedorange.ophone.core.ui.Canvas;
import com.elongatedorange.ophone.core.ui.FontWeight;
import com.elongatedorange.ophone.core.ui.Theme;
import java.util.ArrayList;
import java.util.List;

public final class AttachMenu {
    public enum Step { CLOSED, MENU, LOCATION, CONFIRM }

    public enum Kind { ONCE, LIVE_15, LIVE_60 }

    public record State(String friend, WorldPos position, String refusal, boolean replaces) {}

    public interface Host {
        State state();

        void pickPhoto();

        void pickGame();

        String share(Kind kind);

        default boolean group() {
            return false;
        }
    }

    public static final String PHOTO = "Photo or video", LOCATION = "Location", GAME = "Game";
    public static final String ONCE = "Send my current location", LIVE_15 = "Share live for 15 minutes",
            LIVE_60 = "Share live for 1 hour";
    public static final String SEND = "Send", START = "Start sharing", CANCEL = "Cancel", CLOSE = "Close";
    public static final String MOVED = "You moved to another world. Nothing was shared.";
    public static final String REPLACES = "Replaces the live share already running.";
    public static final String WHAT_IS_SENT = "Sharing sends your coordinates, dimension and server name.";
    public static final String NO_WORLD = "Open a world to share your location.";
    public static final String OFFLINE = "You're offline. Your location can be shared once you're connected.";
    public static final String ONLINE_OFF = "Online features are off.";
    public static final String NOT_CONTACT = "You can only share your location with a contact.";
    public static final String NOT_SHAREABLE = "This place can't be shared.";
    public static final String COULD_NOT = "Couldn't share your location. Try again.";
    public static final String TOO_MANY = "You're sharing live with as many contacts as you can. Stop one first.";

    private static final float X = 12, W = Theme.SCREEN_W - 2 * X, PAD = 16;
    private static final float BOTTOM = Theme.SCREEN_H - Theme.HOME_BAR_H - 8;
    private static final float TITLE_SIZE = 15, TITLE_LINE = 20, BODY_SIZE = 14, BODY_LINE = 19, PLACE_SIZE = 16,
            PLACE_LINE = 23, ITEM_H = 52, ITEM_SIZE = 17;
    private static final int SCRIM = 0x99000000, BG = 0xFF2C2C2E, SEPARATOR = 0xFF3A3A3C;
    private static final int NAME_SHOWN = 20;

    private record Entry(String label, boolean enabled, boolean strong, Runnable action) {}

    private record Line(String text, float size, FontWeight weight, int colour, float step) {}

    private final Host host;
    private Step step = Step.CLOSED;
    private Kind kind;
    private String failed;
    private String pinnedWorld, pinnedDimension;
    private int pinnedConnection;
    private boolean moved;
    private float[] entryTops;
    private float top;
    private List<Entry> drawn = List.of();

    public AttachMenu(Host host) {
        this.host = host;
    }

    public Step step() {
        return step;
    }

    public boolean isOpen() {
        return step != Step.CLOSED;
    }

    public void open() {
        go(Step.MENU);
    }

    public void close() {
        go(Step.CLOSED);
    }

    private void go(Step next) {
        step = next;
        failed = null;
        entryTops = null;
        drawn = List.of();
        moved = false;
        if (next != Step.CONFIRM) {
            kind = null;
            pinnedWorld = null;
            pinnedDimension = null;
        }
    }

    private void checkPlace(State s) {
        if (step != Step.CONFIRM || moved) return;
        WorldPos p = s.position();
        if (p == null || !java.util.Objects.equals(p.worldKey(), pinnedWorld) || p.connection() != pinnedConnection
                || !java.util.Objects.equals(p.dimension(), pinnedDimension)) {
            moved = true;
            failed = null;
        }
    }

    public List<String> options() {
        checkPlace(host.state());
        return entries(host.state()).stream().filter(Entry::enabled).map(Entry::label).toList();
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

    private List<Entry> entries(State s) {
        boolean can = s.refusal() == null && s.position() != null;
        return switch (step) {
            case CLOSED -> List.of();
            case MENU -> host.group() ? List.of(new Entry(PHOTO, true, false, () -> {
                close();
                host.pickPhoto();
            })) : List.of(
                    new Entry(PHOTO, true, false, () -> {
                        close();
                        host.pickPhoto();
                    }),
                    new Entry(LOCATION, true, false, () -> go(Step.LOCATION)),
                    new Entry(GAME, true, false, () -> {
                        close();
                        host.pickGame();
                    }));
            case LOCATION -> s.position() == null ? List.of() : List.of(
                    new Entry(ONCE, can, false, () -> confirm(Kind.ONCE)),
                    new Entry(LIVE_15, can, false, () -> confirm(Kind.LIVE_15)),
                    new Entry(LIVE_60, can, false, () -> confirm(Kind.LIVE_60)));
            case CONFIRM -> moved ? List.of(new Entry(CLOSE, true, false, this::close)) : List.of(
                    new Entry(kind == Kind.ONCE ? SEND : START, can, true, this::share),
                    new Entry(CANCEL, true, false, this::close));
        };
    }

    private void confirm(Kind chosen) {
        WorldPos p = host.state().position();
        go(Step.CONFIRM);
        kind = chosen;
        pinnedWorld = p == null ? null : p.worldKey();
        pinnedConnection = p == null ? 0 : p.connection();
        pinnedDimension = p == null ? null : p.dimension();
        moved = p == null;
    }

    private void share() {
        Kind chosen = kind;
        checkPlace(host.state());
        if (chosen == null || moved) return;
        String problem = host.share(chosen);
        if (problem == null) {
            close();
        } else {
            failed = problem;
        }
    }

    private static String shortName(String name) {
        if (name.codePointCount(0, name.length()) <= NAME_SHOWN) return name;
        return name.substring(0, name.offsetByCodePoints(0, NAME_SHOWN)) + "…";
    }

    private List<Line> lines(Canvas c, State s) {
        List<Line> out = new ArrayList<>();
        float wide = W - 2 * PAD;
        String friend = shortName(s.friend());
        String title = switch (step) {
            case MENU -> "Add to this conversation";
            case LOCATION -> "Share your location with " + friend;
            case CONFIRM -> moved ? "Nothing was shared" : kind == Kind.ONCE ? "Send your location to " + friend + "?"
                    : "Share your live location with " + friend + " for "
                            + (kind == Kind.LIVE_15 ? "15 minutes" : "1 hour") + "?";
            default -> "";
        };
        for (String part : MessagesApp.wrapLine(c, title, TITLE_SIZE, FontWeight.SEMIBOLD, wide)) {
            out.add(new Line(part, TITLE_SIZE, FontWeight.SEMIBOLD, Theme.TEXT, TITLE_LINE));
        }
        if (step == Step.MENU) return out;
        if (moved) {
            out.add(new Line("", BODY_SIZE, FontWeight.REGULAR, Theme.TEXT, 6));
            for (String part : MessagesApp.wrapLine(c, MOVED, BODY_SIZE, FontWeight.REGULAR, wide)) {
                out.add(new Line(part, BODY_SIZE, FontWeight.REGULAR, Theme.TEXT_DIM, BODY_LINE));
            }
            return out;
        }
        WorldPos p = s.position();
        if (step == Step.CONFIRM && p != null && s.refusal() == null) {
            out.add(new Line("", BODY_SIZE, FontWeight.REGULAR, Theme.TEXT, 8));
            out.add(new Line(MapText.ellipsize(c, LocationBubble.coordinates(block(p.x()), block(p.y()), block(p.z())),
                    PLACE_SIZE, FontWeight.SEMIBOLD, wide), PLACE_SIZE, FontWeight.SEMIBOLD, Theme.TEXT, PLACE_LINE));
            out.add(new Line(MapText.ellipsize(c, LocationBubble.safe(MapText.dimension(p.dimension())), BODY_SIZE,
                    FontWeight.REGULAR, wide), BODY_SIZE, FontWeight.REGULAR, Theme.TEXT_DIM, BODY_LINE));
            out.add(new Line(MapText.ellipsize(c, LocationBubble.safe(p.label() == null ? "" : p.label()), BODY_SIZE,
                    FontWeight.REGULAR, wide), BODY_SIZE, FontWeight.REGULAR, Theme.TEXT_DIM, BODY_LINE));
        }
        out.add(new Line("", BODY_SIZE, FontWeight.REGULAR, Theme.TEXT, 6));
        String body;
        int colour = Theme.TEXT_DIM;
        if (s.refusal() != null) {
            body = s.refusal();
        } else if (failed != null) {
            body = failed;
            colour = Theme.DANGER;
        } else if (step == Step.LOCATION) {
            body = WHAT_IS_SENT;
        } else if (kind == Kind.ONCE) {
            body = friend + " gets this place once, as a message. " + WHAT_IS_SENT;
        } else {
            body = friend + " sees where you are as you move, until you stop or the time is up. " + WHAT_IS_SENT;
            if (s.replaces()) body = REPLACES + " " + body;
        }
        for (String part : MessagesApp.wrapLine(c, body, BODY_SIZE, FontWeight.REGULAR, wide)) {
            out.add(new Line(part, BODY_SIZE, FontWeight.REGULAR, colour, BODY_LINE));
        }
        return out;
    }

    private static int block(double v) {
        return (int) Math.floor(v);
    }

    public void draw(Canvas c) {
        if (step == Step.CLOSED) return;
        State s = host.state();
        checkPlace(s);
        List<Entry> entries = entries(s);
        List<Line> lines = lines(c, s);
        float text = 0;
        for (Line l : lines) text += l.step();
        float height = PAD + text + 12 + entries.size() * ITEM_H;
        top = BOTTOM - height;
        c.fillRect(0, 0, Theme.SCREEN_W, Theme.SCREEN_H, SCRIM);
        c.fillRoundRect(X, top, W, height, 16, BG);
        float y = top + PAD;
        for (Line l : lines) {
            if (!l.text().isEmpty()) {
                c.text(l.text(), Theme.SCREEN_W / 2f, y + (l.step() - l.size()) / 2, l.size(), l.weight(), l.colour(),
                        Align.CENTER);
            }
            y += l.step();
        }
        y += 12;
        float[] tops = new float[entries.size()];
        for (int i = 0; i < entries.size(); i++) {
            Entry e = entries.get(i);
            tops[i] = y;
            c.fillRect(X, y, W, 1, SEPARATOR);
            c.text(e.label(), Theme.SCREEN_W / 2f, y + (ITEM_H - ITEM_SIZE) / 2, ITEM_SIZE,
                    e.strong() ? FontWeight.SEMIBOLD : FontWeight.REGULAR, e.enabled() ? Theme.ACCENT : Theme.TEXT_DIM,
                    Align.CENTER);
            y += ITEM_H;
        }
        entryTops = tops;
        drawn = entries;
    }

    public boolean onTap(float x, float y) {
        if (step == Step.CLOSED) return false;
        if (entryTops == null) return true;
        if (x < X || x >= X + W || y < top || y >= BOTTOM) {
            close();
            return true;
        }
        State s = host.state();
        checkPlace(s);
        List<Entry> now = entries(s);
        for (int i = 0; i < drawn.size() && i < now.size(); i++) {
            if (y >= entryTops[i] && y < entryTops[i] + ITEM_H) {
                Entry e = now.get(i);
                if (e.enabled() && e.label().equals(drawn.get(i).label())) e.action().run();
                return true;
            }
        }
        return true;
    }
}
