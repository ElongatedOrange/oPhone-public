package com.elongatedorange.ophone.core.apps.og;

import com.elongatedorange.ophone.core.phone.ReelPlayer;

final class OgDraftPlayer {
    private final OrangeGramApp app;
    private final OgComposition draft;
    private boolean playing;

    OgDraftPlayer(OrangeGramApp app, OgComposition draft) {
        this.app = app;
        this.draft = draft;
    }

    private ReelPlayer player() {
        return app.ctx().reelPlayer();
    }

    void start() {
        if (!draft.reel() || draft.file() == null) {
            return;
        }
        float full = OgComposition.FULL_VOLUME;
        player().play(draft.file(), draft.trimStart(), draft.trimEnd(), draft.soundVolume() / full,
                draft.musicTrack(), draft.musicStart(), draft.musicVolume() / full);
        playing = true;
    }

    void restart() {
        if (playing) {
            start();
        }
    }

    void stop() {
        if (playing) {
            player().stop();
        }
        playing = false;
    }

    int frame() {
        return draft.frameAt(playing ? player().positionMillis() : 0L);
    }
}
