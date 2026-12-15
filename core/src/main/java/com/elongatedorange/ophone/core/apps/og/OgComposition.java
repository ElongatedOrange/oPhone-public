package com.elongatedorange.ophone.core.apps.og;

import com.elongatedorange.ophone.core.data.Clip;
import com.elongatedorange.ophone.protocol.Limits;
import com.elongatedorange.ophone.protocol.OgKind;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.function.UnaryOperator;

final class OgComposition {
    static final int MIN_TRIM_MILLIS = 1000, OFFSET_STEP_MILLIS = 5000, FULL_VOLUME = 100;

    private final OgKind kind;
    private final String sourceId;
    private final Path file;
    private final Clip clip;
    private final List<OgOverlay.Item> items = new ArrayList<>();
    private OgFilter filter = OgFilter.NONE;
    private int selected = -1;
    private int trimStart;
    private int trimEnd;
    private int longest;
    private String musicTrack;
    private int trackMillis;
    private int musicStart;
    private int musicVolume = FULL_VOLUME;
    private int soundVolume = FULL_VOLUME;
    private boolean dirty;
    private OgPostPrep.Ready prepared;

    private OgComposition(OgKind kind, String sourceId, Path file, Clip clip) {
        this.kind = kind;
        this.sourceId = sourceId;
        this.file = file;
        this.clip = clip;
        this.trimEnd = Math.min(clipMillis(), Limits.OG_REEL_MAX_MILLIS);
    }

    static OgComposition photo(String photoId, Path file) {
        return new OgComposition(OgKind.PHOTO, photoId, file, null);
    }

    static OgComposition reel(Clip clip, Path file) {
        return new OgComposition(OgKind.REEL, clip.id(), file, clip);
    }

    OgKind kind() {
        return kind;
    }

    boolean reel() {
        return kind == OgKind.REEL;
    }

    String sourceId() {
        return sourceId;
    }

    Path file() {
        return file;
    }

    int clipMillis() {
        return clip == null ? 0 : (int) Math.min(Integer.MAX_VALUE, Math.max(0, clip.durationMillis()));
    }

    boolean dirty() {
        return dirty;
    }

    OgFilter filter() {
        return filter;
    }

    void filter(OgFilter chosen) {
        if (chosen != null && chosen != filter) {
            filter = chosen;
            mediaChanged();
        }
    }

    List<OgOverlay.Item> items() {
        return List.copyOf(items);
    }

    int selected() {
        return selected;
    }

    void select(int index) {
        selected = index >= 0 && index < items.size() ? index : -1;
    }

    boolean addText() {
        if (items.size() >= Limits.OG_OVERLAY_ITEMS_MAX) {
            return false;
        }
        items.add(new OgOverlay.Item("", 0.5f, 0.5f, OgOverlay.SIZES.get(0), OgOverlay.COLOURS.get(0)));
        selected = items.size() - 1;
        dirty = true;
        return true;
    }

    void text(String typed) {
        String text = typed == null ? "" : typed;
        String cut = text.length() > Limits.OG_OVERLAY_TEXT_MAX ? text.substring(0, Limits.OG_OVERLAY_TEXT_MAX) : text;
        edit(item -> new OgOverlay.Item(cut, item.x(), item.y(), item.size(), item.rgb()));
    }

    void move(float x, float y) {
        edit(item -> new OgOverlay.Item(item.text(), unit(x), unit(y), item.size(), item.rgb()));
    }

    void cycleSize() {
        edit(item -> new OgOverlay.Item(item.text(), item.x(), item.y(), after(OgOverlay.SIZES, item.size()),
                item.rgb()));
    }

    void cycleColour() {
        edit(item -> new OgOverlay.Item(item.text(), item.x(), item.y(), item.size(),
                after(OgOverlay.COLOURS, item.rgb())));
    }

    void delete() {
        if (selected >= 0) {
            items.remove(selected);
            selected = -1;
            dirty = true;
        }
    }

    private void edit(UnaryOperator<OgOverlay.Item> change) {
        if (selected < 0) {
            return;
        }
        OgOverlay.Item old = items.get(selected), fresh = change.apply(old);
        if (!fresh.equals(old)) {
            items.set(selected, fresh);
            dirty = true;
        }
    }

    private static <T> T after(List<T> choices, T current) {
        return choices.get((choices.indexOf(current) + 1) % choices.size());
    }

    private static float unit(float value) {
        return Float.isNaN(value) ? 0.5f : Math.max(0f, Math.min(1f, value));
    }

    int trimStart() {
        return trimStart;
    }

    int trimEnd() {
        return trimEnd;
    }

    int trimMillis() {
        return trimEnd - trimStart;
    }

    private int shortest() {
        return Math.min(MIN_TRIM_MILLIS, clipMillis());
    }

    int longestMillis() {
        return longest > 0 ? Math.min(longest, Limits.OG_REEL_MAX_MILLIS) : Limits.OG_REEL_MAX_MILLIS;
    }

    boolean unmeasured() {
        return reel() && longest <= 0;
    }

    void measured(int forStart, int millis) {
        if (forStart == trimStart && millis > 0) {
            longest = millis;
            trim(trimStart, trimEnd);
        }
    }

    void trimStart(int millis) {
        int start = Math.max(0, Math.min(trimEnd - shortest(), millis));
        if (start != trimStart) {
            longest = 0;
            trim(start, trimEnd);
        }
    }

    void trimEnd(int millis) {
        trim(trimStart, millis);
    }

    private void trim(int start, int wantedEnd) {
        int latest = Math.min(clipMillis(), start + Math.max(shortest(), longestMillis()));
        int end = Math.max(Math.min(clipMillis(), start + shortest()), Math.min(latest, wantedEnd));
        if (start != trimStart || end != trimEnd) {
            trimStart = start;
            trimEnd = end;
            mediaChanged();
        }
    }

    int frameAt(long positionMillis) {
        if (clip == null) {
            return 0;
        }
        int span = trimMillis();
        return clip.frameAt(trimStart + (span > 0 ? Math.floorMod(positionMillis, (long) span) : 0));
    }

    String musicTrack() {
        return musicTrack;
    }

    void music(String track, int millis) {
        String chosen = track == null || track.isBlank() ? null : track;
        if (chosen == null ? musicTrack != null : !chosen.equals(musicTrack)) {
            musicTrack = chosen;
            musicStart = 0;
            dirty = true;
        }
        trackMillis = chosen == null ? 0 : Math.max(0, millis);
    }

    boolean offsetKnown() {
        return musicTrack != null && trackMillis > OFFSET_STEP_MILLIS;
    }

    int musicStart() {
        return musicStart;
    }

    void musicStart(int millis) {
        int last = offsetKnown() ? Math.min(Limits.OG_MUSIC_START_MAX,
                (trackMillis - 1) / OFFSET_STEP_MILLIS * OFFSET_STEP_MILLIS) : 0;
        int start = Math.max(0, Math.min(last, millis));
        if (start != musicStart) {
            musicStart = start;
            dirty = true;
        }
    }

    int musicVolume() {
        return musicVolume;
    }

    void musicVolume(int level) {
        int volume = volume(level);
        dirty |= volume != musicVolume;
        musicVolume = volume;
    }

    int soundVolume() {
        return soundVolume;
    }

    void soundVolume(int level) {
        int volume = volume(level);
        dirty |= volume != soundVolume;
        soundVolume = volume;
    }

    private static int volume(int level) {
        return Math.max(0, Math.min(FULL_VOLUME, level));
    }

    OgPostPrep.Ready prepared() {
        return prepared;
    }

    void prepared(OgPostPrep.Ready ready) {
        prepared = ready;
    }

    private void mediaChanged() {
        dirty = true;
        prepared = null;
    }

    OgDraft draft(String caption) {
        List<OgOverlay.Item> written = items.stream().filter(item -> !item.text().isBlank()).toList();
        return new OgDraft(kind, sourceId, filter, written, trimStart, trimEnd, musicTrack, musicStart, musicVolume,
                soundVolume, caption);
    }
}
