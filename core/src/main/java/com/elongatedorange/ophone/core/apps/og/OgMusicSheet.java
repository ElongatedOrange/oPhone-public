package com.elongatedorange.ophone.core.apps.og;

import com.elongatedorange.ophone.core.phone.ReelPlayer;
import com.elongatedorange.ophone.core.ui.Align;
import com.elongatedorange.ophone.core.ui.Canvas;
import com.elongatedorange.ophone.core.ui.FontWeight;
import com.elongatedorange.ophone.core.ui.Theme;
import java.util.List;

final class OgMusicSheet extends OgScreen {
    static final String TITLE = "Sound", NONE = "No music", RECORDED = "Recorded sound", MUSIC = "Music";
    static final String STARTS = "Starts at ", EARLIER = "-5 s", LATER = "+5 s";

    static final float SHEET_Y = 250, ROW_H = 44, SOUND_Y = SHEET_Y + 46, MUSIC_Y = SOUND_Y + ROW_H;
    static final float OFFSET_Y = MUSIC_Y + ROW_H, LIST_Y = OFFSET_Y + ROW_H + 4, TRACK_H = 44;
    static final float LIST_BOTTOM = Theme.SCREEN_H - Theme.HOME_BAR_H;
    static final float SLIDER_X = 150, SLIDER_W = 190, EARLIER_X = 232, LATER_X = 292, STEP_W = 52;

    private static final float PAD = 16, LABEL_SIZE = 15, STEP_H = 32;
    private static final int SLIDER_STEPS = 20;

    private enum Slider { SOUND, MUSIC }

    private final OrangeGramApp app;
    private final OgComposition draft;
    private final OgDraftPlayer player;
    private final OgScroll scroll = new OgScroll();
    private List<ReelPlayer.Track> tracks = List.of();
    private Slider sliding;

    OgMusicSheet(OrangeGramApp app, OgComposition draft, OgDraftPlayer player) {
        this.app = app;
        this.draft = draft;
        this.player = player;
    }

    @Override
    boolean sheet() {
        return true;
    }

    @Override
    void shown() {
        tracks = app.ctx().reelPlayer().musicTracks();
        player.start();
    }

    @Override
    void hidden() {
        sliding = null;
        player.stop();
    }

    private static String clock(int millis) {
        int seconds = millis / 1000;
        return seconds / 60 + ":" + (seconds % 60 < 10 ? "0" : "") + seconds % 60;
    }

    private void measureChosen() {
        String chosen = draft.musicTrack();
        if (chosen == null) {
            return;
        }
        for (ReelPlayer.Track track : app.ctx().reelPlayer().musicTracks()) {
            if (chosen.equals(track.id())) {
                draft.music(chosen, track.millis());
                return;
            }
        }
    }

    @Override
    void draw(Canvas c, float partialTick) {
        measureChosen();
        OgSheets.titled(c, SHEET_Y, TITLE);
        row(c, RECORDED, SOUND_Y, draft.soundVolume());
        row(c, MUSIC, MUSIC_Y, draft.musicVolume());
        if (draft.offsetKnown()) {
            c.text(STARTS + clock(draft.musicStart()), PAD, OFFSET_Y + (ROW_H - LABEL_SIZE) / 2, LABEL_SIZE,
                    FontWeight.REGULAR, Theme.TEXT, Align.LEFT);
            OgUi.button(c, EARLIER, EARLIER_X, OFFSET_Y + (ROW_H - STEP_H) / 2, STEP_W, STEP_H, false);
            OgUi.button(c, LATER, LATER_X, OFFSET_Y + (ROW_H - STEP_H) / 2, STEP_W, STEP_H, false);
        }
        c.fillRect(PAD, LIST_Y - 2, Theme.SCREEN_W - 2 * PAD, 1, OgUi.LINE);
        float view = LIST_BOTTOM - LIST_Y, content = (tracks.size() + 1) * TRACK_H;
        float offset = scroll.shown(content - view);
        c.pushClip(0, LIST_Y, Theme.SCREEN_W, view);
        for (int i = 0; i <= tracks.size(); i++) {
            float y = LIST_Y + i * TRACK_H - offset;
            if (y + TRACK_H <= LIST_Y || y >= LIST_BOTTOM) {
                continue;
            }
            String id = i == 0 ? null : tracks.get(i - 1).id();
            boolean on = id == null ? draft.musicTrack() == null : id.equals(draft.musicTrack());
            String title = i == 0 ? NONE : OgUi.clip(c, "♪ " + OgUi.plain(tracks.get(i - 1).title()), LABEL_SIZE,
                    FontWeight.REGULAR, Theme.SCREEN_W - 2 * PAD);
            c.text(title, PAD, y + (TRACK_H - LABEL_SIZE) / 2, LABEL_SIZE,
                    on ? FontWeight.SEMIBOLD : FontWeight.REGULAR, on ? OgUi.ACCENT : Theme.TEXT, Align.LEFT);
        }
        c.popClip();
        scroll.thumb(c, LIST_Y, view, content);
    }

    private static void row(Canvas c, String label, float y, int level) {
        c.text(label, PAD, y + (ROW_H - LABEL_SIZE) / 2, LABEL_SIZE, FontWeight.REGULAR, Theme.TEXT, Align.LEFT);
        OgSheets.slider(c, SLIDER_X, y + ROW_H / 2, SLIDER_W, level / (float) OgComposition.FULL_VOLUME);
    }

    private void slide(float x) {
        int level = OgSheets.sliderValue(x, SLIDER_X, SLIDER_W, SLIDER_STEPS, OgComposition.FULL_VOLUME);
        if (sliding == Slider.SOUND) {
            draft.soundVolume(level);
        } else if (sliding == Slider.MUSIC) {
            draft.musicVolume(level);
        }
    }

    @Override
    boolean onTap(float x, float y) {
        if (y < SHEET_Y) {
            app.pop();
            return true;
        }
        if (y >= SOUND_Y && y < OFFSET_Y) {
            if (x >= SLIDER_X - PAD) {
                sliding = y < MUSIC_Y ? Slider.SOUND : Slider.MUSIC;
                slide(x);
                player.restart();
            }
            return true;
        }
        if (y >= OFFSET_Y && y < OFFSET_Y + ROW_H) {
            if (draft.offsetKnown() && x >= EARLIER_X && x < LATER_X + STEP_W) {
                int step = x < EARLIER_X + STEP_W ? -OgComposition.OFFSET_STEP_MILLIS
                        : x >= LATER_X ? OgComposition.OFFSET_STEP_MILLIS : 0;
                draft.musicStart(draft.musicStart() + step);
                player.restart();
            }
            return true;
        }
        if (y >= LIST_Y && y < LIST_BOTTOM) {
            int index = (int) ((y - LIST_Y + scroll.offset()) / TRACK_H);
            if (index == 0) {
                draft.music(null, 0);
                player.restart();
            } else if (index <= tracks.size()) {
                ReelPlayer.Track track = tracks.get(index - 1);
                draft.music(track.id(), track.millis());
                player.restart();
            }
        }
        return true;
    }

    @Override
    void pointer(float x, float y, boolean held) {
        if (sliding == null) {
            return;
        }
        if (held) {
            slide(x);
        } else {
            sliding = null;
            player.restart();
        }
    }

    @Override
    boolean onScroll(float x, float y, float amount) {
        if (y >= LIST_Y) {
            scroll.by(amount);
        }
        return true;
    }
}
