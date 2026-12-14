package com.elongatedorange.ophone.core.apps.call;

import static com.elongatedorange.ophone.core.apps.call.CallUi.PAD;
import static com.elongatedorange.ophone.core.apps.call.CallUi.TEXT_SIZE;

import com.elongatedorange.ophone.core.call.CallView;
import com.elongatedorange.ophone.core.ui.Align;
import com.elongatedorange.ophone.core.ui.Canvas;
import com.elongatedorange.ophone.core.ui.FontWeight;
import com.elongatedorange.ophone.core.ui.StatusDot;
import com.elongatedorange.ophone.core.ui.Theme;
import com.elongatedorange.ophone.core.ui.Widget;
import com.elongatedorange.ophone.core.ui.widgets.ListView;
import com.elongatedorange.ophone.protocol.Limits;
import com.elongatedorange.ophone.protocol.S2C;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.UUID;

public final class PickScreen {
    private static final float TITLE_Y = 96, HINT_Y = 134, LIST_Y = 168, ROW_H = 52, BOX = 24;
    private static final float BUTTON_H = 50, BUTTON_Y = Theme.SCREEN_H - Theme.HOME_BAR_H - 16 - BUTTON_H;
    private static final float BUTTON_X = 32, BUTTON_GAP = 12;
    private static final float HALF_W = (Theme.SCREEN_W - 2 * BUTTON_X - BUTTON_GAP) / 2;

    private final CallHost host;
    private final List<Widget> listRows = new ArrayList<>();
    private final List<Row> rows = new ArrayList<>();
    private final ListView list = new ListView(listRows);
    private final List<UUID> ticked = new ArrayList<>();
    private final CallUi.Action voice, video, add;
    private List<S2C.Contact> shownFriends;
    private boolean adding;
    private Set<UUID> exclude = Set.of();
    private Set<UUID> shownExclude;
    private int limit = Limits.CALL_MAX_MEMBERS - 1;

    public PickScreen(CallHost host) {
        this.host = host;
        list.x = 0;
        list.y = LIST_Y;
        list.w = Theme.SCREEN_W;
        list.h = BUTTON_Y - 12 - LIST_Y;
        voice = new CallUi.Action("Voice", Theme.OK, Theme.TEXT, this::canGo, () -> host.start(List.copyOf(ticked), false))
                .place(BUTTON_X, BUTTON_Y, HALF_W, BUTTON_H);
        video = new CallUi.Action("Video", Theme.ACCENT, Theme.TEXT, this::canGo,
                () -> host.start(List.copyOf(ticked), true))
                .place(BUTTON_X + HALF_W + BUTTON_GAP, BUTTON_Y, HALF_W, BUTTON_H);
        add = new CallUi.Action("Add", Theme.OK, Theme.TEXT, this::canGo, this::invite)
                .place(BUTTON_X, BUTTON_Y, Theme.SCREEN_W - 2 * BUTTON_X, BUTTON_H);
    }

    public void open(boolean adding) {
        this.adding = adding;
        ticked.clear();
        shownFriends = null;
        shownExclude = null;
        follow();
    }

    private void follow() {
        if (!adding) {
            exclude = Set.of();
            limit = Limits.CALL_MAX_MEMBERS - 1;
            return;
        }
        CallView v = host.calls().current().orElse(null);
        exclude = v == null ? Set.of() : Set.copyOf(InCallScreen.involved(v));
        limit = v == null ? 0 : Math.min(Limits.CALL_MAX_MEMBERS - 1, InCallScreen.room(v));
        ticked.removeIf(exclude::contains);
        while (ticked.size() > limit) ticked.removeLast();
    }

    public Widget row(UUID who) {
        for (Row r : rows) {
            if (who.equals(r.contact.uuid())) return r;
        }
        return null;
    }

    public List<UUID> ticked() { return List.copyOf(ticked); }

    public Widget voiceButton() { return voice; }

    public Widget videoButton() { return video; }

    public Widget addButton() { return add; }

    private boolean canGo() {
        return host.online() && !ticked.isEmpty();
    }

    private void invite() {
        follow();
        for (UUID who : List.copyOf(ticked)) host.calls().invite(who);
        host.closePick();
    }

    private void sync() {
        follow();
        List<S2C.Contact> friends = host.contacts().friends();
        if (friends.equals(shownFriends) && exclude.equals(shownExclude)) return;
        shownFriends = friends;
        shownExclude = exclude;
        rows.clear();
        for (S2C.Contact f : friends) {
            if (f.uuid() != null && !exclude.contains(f.uuid())) rows.add(new Row(f));
        }
        ticked.removeIf(u -> rows.stream().noneMatch(r -> u.equals(r.contact.uuid())));
        listRows.clear();
        listRows.addAll(rows);
        if (rows.isEmpty()) listRows.add(new Empty());
    }

    public void draw(Canvas c) {
        follow();
        c.fillRect(0, 0, Theme.SCREEN_W, Theme.SCREEN_H, Theme.BG);
        CallUi.back(c, adding ? "Call" : "oCall");
        c.text(adding ? "Add to call" : "New call", 20, TITLE_Y, 26, FontWeight.SEMIBOLD, Theme.TEXT, Align.LEFT);
        if (!host.online()) {
            CallUi.line(c, CallUi.OFFLINE, HINT_Y);
        } else {
            CallUi.line(c, limit == 1 ? "Choose 1 contact" : "Choose up to " + limit + " contacts", HINT_Y);
            sync();
            list.draw(c);
        }
        if (adding) {
            add.draw(c);
        } else {
            voice.draw(c);
            video.draw(c);
        }
    }

    public boolean onTap(float x, float y) {
        follow();
        if (CallUi.backTapped(x, y)) {
            host.closePick();
            return true;
        }
        if (adding ? add.onTap(x, y) : voice.onTap(x, y) || video.onTap(x, y)) return true;
        if (!host.online()) return false;
        sync();
        return list.onTap(x, y);
    }

    public boolean onScroll(float x, float y, float amount) {
        return host.online() && list.onScroll(x, y, amount);
    }

    private final class Row extends Widget {
        final S2C.Contact contact;

        Row(S2C.Contact contact) {
            this.contact = contact;
            this.h = ROW_H;
        }

        @Override
        public void draw(Canvas c) {
            boolean on = ticked.contains(contact.uuid());
            boolean full = !on && ticked.size() >= limit;
            String name = CallUi.ellipsize(c, CallUi.displayName(contact.name()), TEXT_SIZE, FontWeight.REGULAR,
                    w - 3 * PAD - BOX - StatusDot.ROOM);
            StatusDot.draw(c, PAD + StatusDot.SIZE / 2, y + h / 2, host.contacts().availability(contact.uuid()));
            c.text(name, PAD + StatusDot.ROOM, y + (h - TEXT_SIZE) / 2, TEXT_SIZE, FontWeight.REGULAR, full ? Theme.TEXT_DIM : Theme.TEXT,
                    Align.LEFT);
            float bx = Theme.SCREEN_W - PAD - BOX, by = y + (h - BOX) / 2;
            if (on) {
                c.fillRoundRect(bx, by, BOX, BOX, BOX / 2, Theme.ACCENT);
                c.text("✓", bx + BOX / 2, by + (BOX - 16) / 2, 16, FontWeight.SEMIBOLD, Theme.TEXT, Align.CENTER);
            } else {
                c.fillRoundRect(bx, by, BOX, BOX, BOX / 2, full ? Theme.SURFACE : CallUi.OUTLINE);
                c.fillRoundRect(bx + 2, by + 2, BOX - 4, BOX - 4, BOX / 2 - 2, Theme.BG);
            }
            c.fillRect(PAD, y + h - 1, w - PAD, 1, CallUi.SEPARATOR);
        }

        @Override
        public boolean onTap(float px, float py) {
            if (!contains(px, py)) return false;
            UUID who = contact.uuid();
            if (!ticked.remove(who) && ticked.size() < limit) ticked.add(who);
            return true;
        }
    }

    private static final class Empty extends Widget {
        Empty() {
            this.h = ROW_H;
        }

        @Override
        public void draw(Canvas c) {
            c.text("No contacts yet", PAD, y + (h - TEXT_SIZE) / 2, TEXT_SIZE, FontWeight.REGULAR, Theme.TEXT_DIM,
                    Align.LEFT);
        }
    }
}
