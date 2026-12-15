package com.elongatedorange.ophone.core.apps.og;

import com.elongatedorange.ophone.core.online.OgMedia;
import com.elongatedorange.ophone.core.phone.ClipRecorder;
import com.elongatedorange.ophone.core.phone.ReelPlayer;
import com.elongatedorange.ophone.protocol.Limits;
import com.elongatedorange.ophone.protocol.S2C;
import java.nio.file.Path;
import java.util.Optional;

final class OgReelPlayback {
    private static final float FULL_VOLUME = 100f;

    private final OrangeGramApp app;
    private String postId;
    private boolean started;
    private boolean paused;
    private boolean finished;
    private boolean muted;

    OgReelPlayback(OrangeGramApp app) {
        this.app = app;
    }

    private ReelPlayer player() {
        return app.ctx().reelPlayer();
    }

    boolean paused() {
        return paused;
    }

    boolean muted() {
        return muted;
    }

    OgMedia.State media(S2C.OgPost post) {
        return app.ctx().ogMedia().map(m -> m.reel(post.id())).orElse(OgMedia.State.MISSING);
    }

    void show(S2C.OgPost post) {
        if (post == null) {
            stop();
            return;
        }
        if (!post.id().equals(postId)) {
            stop();
            postId = post.id();
            app.og().seen(postId, false);
        }
        if (!started) {
            start(post);
        } else if (!finished && post.durationMillis() > 0 && player().positionMillis() >= post.durationMillis()) {
            finished = true;
            app.og().seen(postId, true);
        }
    }

    private void start(S2C.OgPost post) {
        Optional<Path> file = app.ctx().ogMedia()
                .filter(m -> m.reel(post.id()) == OgMedia.State.READY)
                .flatMap(m -> m.reelFile(post.id()));
        if (file.isEmpty()) {
            return;
        }
        ReelPlayer player = player();
        int musicStart = Math.max(0, Math.min(Limits.OG_MUSIC_START_MAX, post.musicStartMillis()));
        player.play(file.get(), post.soundVolume() / FULL_VOLUME, post.music(), musicStart,
                post.musicVolume() / FULL_VOLUME);
        player.mute(muted);
        if (paused) {
            player.pause(true);
        }
        started = true;
    }

    void prefetch(S2C.OgPost next) {
        if (next != null) {
            app.ctx().ogMedia().ifPresent(m -> {
                m.thumb(next.id());
                m.reel(next.id());
            });
        }
    }

    void halt() {
        if (started) {
            player().stop();
        }
        started = false;
    }

    void stop() {
        halt();
        postId = null;
        paused = false;
        finished = false;
    }

    void togglePause() {
        paused = !paused;
        if (started) {
            player().pause(paused);
        }
    }

    void toggleMute() {
        muted = !muted;
        player().mute(muted);
    }

    private boolean playing(S2C.OgPost post) {
        return started && post.id().equals(postId) && post.durationMillis() > 0;
    }

    int frame(S2C.OgPost post) {
        if (!playing(post)) {
            return 0;
        }
        long at = Math.floorMod(player().positionMillis(), (long) post.durationMillis());
        return (int) (at * ClipRecorder.FPS / 1000);
    }

    float done(S2C.OgPost post) {
        if (!playing(post)) {
            return 0f;
        }
        return Math.floorMod(player().positionMillis(), (long) post.durationMillis()) / (float) post.durationMillis();
    }

    Optional<String> musicTitle(S2C.OgPost post) {
        if (post.music() == null) {
            return Optional.empty();
        }
        return player().musicTracks().stream().filter(t -> post.music().equals(t.id())).map(ReelPlayer.Track::title)
                .findFirst();
    }
}
