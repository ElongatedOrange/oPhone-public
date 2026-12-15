package com.elongatedorange.ophone.core.apps.og;

import com.elongatedorange.ophone.core.ui.Align;
import com.elongatedorange.ophone.core.ui.Canvas;
import com.elongatedorange.ophone.core.ui.FontWeight;
import com.elongatedorange.ophone.core.ui.Theme;
import com.elongatedorange.ophone.protocol.Card;
import com.elongatedorange.ophone.protocol.Limits;
import com.elongatedorange.ophone.protocol.S2C;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

final class OgSharePicker extends OgScreen {
    static final String TITLE = "Share to", EMPTY = "No contacts yet";
    static final String SENDING = "Sending…", SENT = "Sent", FAILED = "Couldn't send";
    static final float SHEET_Y = 300, LIST_Y = SHEET_Y + 46, ROW_H = 52;

    private static final float PAD = 20, HEAD = 36, NAME_SIZE = 16, NOTE_SIZE = 13;

    private enum State { SENDING, SENT, FAILED }

    private final OrangeGramApp app;
    private final S2C.OgPost post;
    private final Map<UUID, State> states = new HashMap<>();
    private float scroll;

    OgSharePicker(OrangeGramApp app, S2C.OgPost post) {
        this.app = app;
        this.post = post;
    }

    @Override
    boolean sheet() {
        return true;
    }

    private List<S2C.Contact> friends() {
        return app.ctx().online().contacts().friends().stream()
                .sorted(Comparator.comparing((S2C.Contact f) -> OgUi.name(f.name()), String.CASE_INSENSITIVE_ORDER)
                        .thenComparing(S2C.Contact::uuid))
                .toList();
    }

    private float maxScroll(int rows) {
        return Math.max(0, rows * ROW_H - (Theme.SCREEN_H - LIST_Y));
    }

    @Override
    void draw(Canvas c, float partialTick) {
        OgSheets.titled(c, SHEET_Y, TITLE);
        List<S2C.Contact> friends = friends();
        if (friends.isEmpty()) {
            OgUi.state(c, EMPTY, LIST_Y + 2 * ROW_H);
            return;
        }
        scroll = Math.max(0, Math.min(maxScroll(friends.size()), scroll));
        c.pushClip(0, LIST_Y, Theme.SCREEN_W, Theme.SCREEN_H - LIST_Y);
        for (int i = 0; i < friends.size(); i++) {
            float y = LIST_Y + i * ROW_H - scroll;
            if (y + ROW_H < LIST_Y || y >= Theme.SCREEN_H) {
                continue;
            }
            S2C.Contact friend = friends.get(i);
            OgUi.head(c, friend.uuid(), friend.name(), PAD, y + (ROW_H - HEAD) / 2, HEAD);
            State state = states.get(friend.uuid());
            String note = state == null ? "" : state == State.SENT ? SENT : state == State.FAILED ? FAILED : SENDING;
            float noteW = note.isEmpty() ? 0 : c.textWidth(note, NOTE_SIZE, FontWeight.REGULAR) + 12;
            float nameX = PAD + HEAD + 12;
            c.text(OgUi.clip(c, OgUi.name(friend.name()), NAME_SIZE, FontWeight.REGULAR,
                    Theme.SCREEN_W - PAD - nameX - noteW), nameX, y + (ROW_H - NAME_SIZE) / 2, NAME_SIZE,
                    FontWeight.REGULAR, Theme.TEXT, Align.LEFT);
            if (!note.isEmpty()) {
                c.text(note, Theme.SCREEN_W - PAD, y + (ROW_H - NOTE_SIZE) / 2, NOTE_SIZE, FontWeight.REGULAR,
                        state == State.FAILED ? Theme.DANGER : state == State.SENT ? OgUi.ACCENT : Theme.TEXT_DIM,
                        Align.RIGHT);
            }
        }
        c.popClip();
    }

    private Card.OgPost card() {
        String caption = OgUi.plain(post.caption());
        int end = Math.min(caption.length(), Limits.OG_CARD_CAPTION_MAX);
        if (end > 0 && end < caption.length() && Character.isHighSurrogate(caption.charAt(end - 1))) {
            end--;
        }
        String name = OgUi.plain(post.authorName());
        return new Card.OgPost(post.id(), post.author(), name.length() > Limits.NAME_MAX ? "" : name, post.kind(),
                caption.substring(0, end).strip());
    }

    private void send(UUID to) {
        State now = states.get(to);
        if (now == State.SENDING || now == State.SENT) {
            return;
        }
        states.put(to, State.SENDING);
        app.ctx().online().messenger().sendCard(to, card(), accepted -> {
            states.put(to, accepted ? State.SENT : State.FAILED);
            if (accepted) {
                app.og().shared(post.id());
            }
        });
    }

    @Override
    boolean onTap(float x, float y) {
        if (y < SHEET_Y) {
            app.pop();
            return true;
        }
        List<S2C.Contact> friends = friends();
        int index = (int) Math.floor((y - LIST_Y + scroll) / ROW_H);
        if (y >= LIST_Y && index >= 0 && index < friends.size()) {
            send(friends.get(index).uuid());
        }
        return true;
    }

    @Override
    boolean onScroll(float x, float y, float amount) {
        scroll = Math.max(0, Math.min(maxScroll(friends().size()), scroll - amount));
        return true;
    }
}
