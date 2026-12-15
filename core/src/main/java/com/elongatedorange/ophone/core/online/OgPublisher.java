package com.elongatedorange.ophone.core.online;

import com.elongatedorange.ophone.core.apps.og.OgDraft;
import com.elongatedorange.ophone.core.apps.og.OgOverlay;
import com.elongatedorange.ophone.core.apps.og.OgPostPrep.Ready;
import com.elongatedorange.ophone.core.online.Og.PublishOutcome;
import com.elongatedorange.ophone.core.online.Og.PublishResult;
import com.elongatedorange.ophone.protocol.C2S;
import com.elongatedorange.ophone.protocol.ErrorCode;
import com.elongatedorange.ophone.protocol.Limits;
import com.elongatedorange.ophone.protocol.OgKind;
import com.elongatedorange.ophone.protocol.S2C;
import java.lang.ref.WeakReference;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;
import java.util.Queue;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.function.Consumer;
import java.util.function.IntFunction;
import java.util.function.LongSupplier;
import java.util.function.Supplier;
import java.util.regex.Pattern;

final class OgPublisher {
    interface Wire {
        boolean send(IntFunction<C2S> message, Consumer<S2C> answered, Consumer<ErrorCode> failed);
    }

    static final long UPLOAD_TIMEOUT_MS = 180_000;
    static final int UNANSWERED_KEPT = 8;

    private static final Pattern PLAIN_ID = Pattern.compile("[A-Za-z0-9_-]{1," + Limits.OG_ID_MAX + "}");
    private static final int VOLUME_MAX = 100;
    private static final int HTTP_TOO_LARGE = 413, HTTP_FULL = 503, HTTP_BUSY = 429, HTTP_TOO_SLOW = 408;

    private enum Stage { STARTING, MEDIA, THUMB, PUBLISHING, OVER }

    private record Post(String caption, String overlay, String music, int musicStartMillis,
            int musicVolume, int soundVolume, int durationMillis) {}

    private record Reached(WeakReference<Ready> ready, String uploadId) {}

    private static final class Attempt {
        final OgKind kind;
        final Post post;
        final Ready ready;
        final Consumer<PublishResult> done;
        Stage stage = Stage.STARTING;
        String uploadId;
        boolean resumed;
        int publishRequest;
        long uploadingSince;

        Attempt(OgKind kind, Post post, Ready ready, Consumer<PublishResult> done) {
            this.kind = kind;
            this.post = post;
            this.ready = ready;
            this.done = done;
        }
    }

    private final Wire wire;
    private final Supplier<Optional<String>> token;
    private final LongSupplier nowMillis;
    private final Runnable posted;
    private final Queue<Runnable> arrived = new ConcurrentLinkedQueue<>();
    private final Map<Integer, WeakReference<Ready>> unanswered = new LinkedHashMap<>();
    private OgMedia.Http http;
    private Attempt current;
    private WeakReference<Ready> publishedMedia = new WeakReference<>(null);
    private String publishedId;
    private Reached reached;

    OgPublisher(Wire wire, Supplier<Optional<String>> token, LongSupplier nowMillis, Runnable posted) {
        this.wire = wire;
        this.token = token;
        this.nowMillis = nowMillis;
        this.posted = posted;
    }

    void uploadThrough(OgMedia.Http http) {
        this.http = http;
    }

    boolean publishing() {
        return current != null;
    }

    void publish(OgDraft draft, Ready ready, Consumer<PublishResult> done) {
        PublishOutcome refusal = refusal(draft, ready);
        if (refusal != null) {
            done.accept(new PublishResult(refusal, null));
            return;
        }
        String already = alreadyPublished(ready);
        if (already != null) {
            done.accept(new PublishResult(PublishOutcome.OK, already));
            return;
        }
        Attempt attempt = new Attempt(draft.kind(), post(draft, ready), ready, done);
        if (current != null || http == null || token.get().isEmpty()) {
            done.accept(new PublishResult(PublishOutcome.FAILED, null));
            return;
        }
        String uploaded = reached != null && reached.ready().get() == ready ? reached.uploadId() : null;
        if (uploaded != null) {
            attempt.uploadId = uploaded;
            attempt.resumed = true;
            current = attempt;
            announce(attempt);
        } else if (start(attempt)) {
            current = attempt;
        } else {
            done.accept(new PublishResult(PublishOutcome.FAILED, null));
        }
    }

    private boolean start(Attempt a) {
        a.stage = Stage.STARTING;
        a.uploadId = null;
        a.resumed = false;
        return wire.send(id -> new C2S.OgUploadStart(id, a.kind, a.ready.media().length, a.ready.thumb().length),
                m -> started(a, m), code -> refused(a, code));
    }

    void tick() {
        for (Runnable r = arrived.poll(); r != null; r = arrived.poll()) {
            r.run();
        }
        Attempt a = current;
        if (a != null && (a.stage == Stage.MEDIA || a.stage == Stage.THUMB)
                && nowMillis.getAsLong() - a.uploadingSince >= UPLOAD_TIMEOUT_MS) {
            finish(a, PublishOutcome.FAILED, null);
        }
    }

    void late(S2C.OgPublished answer) {
        WeakReference<Ready> waiting = unanswered.remove(answer.re());
        Ready ready = waiting == null ? null : waiting.get();
        if (ready == null || !plain(answer.postId())) {
            return;
        }
        remember(ready, answer.postId());
        Attempt a = current;
        if (a != null && a.ready == ready && (a.stage != Stage.PUBLISHING || a.resumed)) {
            finish(a, PublishOutcome.OK, answer.postId());
        }
    }

    void connectionLost() {
        if (current != null) {
            finish(current, PublishOutcome.FAILED, null);
        }
        unanswered.clear();
    }

    void forget() {
        connectionLost();
        publishedMedia = new WeakReference<>(null);
        publishedId = null;
        reached = null;
    }

    private void started(Attempt a, S2C answer) {
        if (current != a || a.stage != Stage.STARTING) {
            return;
        }
        if (!(answer instanceof S2C.OgUpload u) || !plain(u.uploadId())) {
            finish(a, PublishOutcome.FAILED, null);
            return;
        }
        a.uploadId = u.uploadId();
        upload(a, Stage.MEDIA, "media", a.ready.media());
    }

    private void upload(Attempt a, Stage stage, String part, byte[] body) {
        Optional<String> bearer = token.get();
        if (http == null || bearer.isEmpty()) {
            finish(a, PublishOutcome.FAILED, null);
            return;
        }
        a.stage = stage;
        a.uploadingSince = nowMillis.getAsLong();
        try {
            http.put("/og/upload/" + a.uploadId + "/" + part, bearer.get(), body,
                    status -> arrived.add(() -> uploaded(a, stage, status == null ? 0 : status)));
        } catch (RuntimeException e) {
            finish(a, PublishOutcome.FAILED, null);
        }
    }

    private void uploaded(Attempt a, Stage stage, int status) {
        if (current != a || a.stage != stage) {
            return;
        }
        if (status == HTTP_TOO_LARGE) {
            finish(a, PublishOutcome.TOO_LARGE, null);
        } else if (status == HTTP_FULL) {
            finish(a, PublishOutcome.FULL, null);
        } else if (status == HTTP_BUSY) {
            finish(a, PublishOutcome.BUSY, null);
        } else if (status == HTTP_TOO_SLOW) {
            finish(a, PublishOutcome.TOO_SLOW, null);
        } else if (status < 200 || status > 299) {
            finish(a, PublishOutcome.FAILED, null);
        } else if (stage == Stage.MEDIA) {
            upload(a, Stage.THUMB, "thumb", a.ready.thumb());
        } else {
            announce(a);
        }
    }

    private void announce(Attempt a) {
        Post p = a.post;
        a.stage = Stage.PUBLISHING;
        reached = new Reached(new WeakReference<>(a.ready), a.uploadId);
        boolean sent = wire.send(id -> {
            a.publishRequest = id;
            return new C2S.OgPublish(id, a.uploadId, p.caption(), p.overlay(), p.music(), p.musicStartMillis(),
                    p.musicVolume(), p.soundVolume(), p.durationMillis());
        }, m -> published(a, m), code -> {
            if (code == Og.NO_ANSWER) {
                unanswered.put(a.publishRequest, new WeakReference<>(a.ready));
                if (unanswered.size() > UNANSWERED_KEPT) {
                    unanswered.remove(unanswered.keySet().iterator().next());
                }
            }
            if (code == ErrorCode.GONE) {
                if (reached != null && a.uploadId.equals(reached.uploadId())) {
                    reached = null;
                }
                if (a.resumed && current == a && alreadyPublished(a.ready) == null && start(a)) {
                    return;
                }
            }
            refused(a, code);
        });
        if (!sent) {
            finish(a, PublishOutcome.FAILED, null);
        }
    }

    private void published(Attempt a, S2C answer) {
        if (current != a) {
            return;
        }
        String earlier = alreadyPublished(a.ready);
        String made = answer instanceof S2C.OgPublished p && plain(p.postId()) ? p.postId() : null;
        if (earlier != null) {
            if (made != null && !made.equals(earlier)) {
                wire.send(id -> new C2S.OgDelete(id, made), m -> { }, code -> { });
            }
            finish(a, PublishOutcome.OK, earlier);
        } else if (made != null) {
            remember(a.ready, made);
            finish(a, PublishOutcome.OK, made);
        } else {
            finish(a, PublishOutcome.FAILED, null);
        }
    }

    private void refused(Attempt a, ErrorCode code) {
        if (current != a) {
            return;
        }
        String earlier = alreadyPublished(a.ready);
        if (earlier != null) {
            finish(a, PublishOutcome.OK, earlier);
            return;
        }
        finish(a, switch (code == null ? ErrorCode.UNAVAILABLE : code) {
            case RATE_LIMITED -> PublishOutcome.LIMIT;
            case FULL -> PublishOutcome.FULL;
            case REJECTED_TEXT -> PublishOutcome.REJECTED_TEXT;
            case TOO_LARGE -> PublishOutcome.TOO_LARGE;
            case BUSY -> PublishOutcome.BUSY;
            default -> PublishOutcome.FAILED;
        }, null);
    }

    private void finish(Attempt a, PublishOutcome outcome, String postId) {
        if (current != a) {
            return;
        }
        current = null;
        a.stage = Stage.OVER;
        a.done.accept(new PublishResult(outcome, postId));
    }

    private void remember(Ready ready, String postId) {
        publishedMedia = new WeakReference<>(ready);
        publishedId = postId;
        if (reached != null && reached.ready().get() == ready) {
            reached = null;
        }
        posted.run();
    }

    private String alreadyPublished(Ready ready) {
        return publishedMedia.get() == ready ? publishedId : null;
    }

    private static PublishOutcome refusal(OgDraft draft, Ready ready) {
        if (draft == null || draft.kind() == null || ready == null || ready.media() == null
                || ready.media().length == 0 || ready.thumb() == null || ready.thumb().length == 0) {
            return PublishOutcome.FAILED;
        }
        boolean reel = draft.kind() == OgKind.REEL;
        if (ready.media().length > (reel ? Limits.OG_REEL_MAX_BYTES : Limits.OG_PHOTO_MAX_BYTES)
                || ready.thumb().length > Limits.OG_THUMB_MAX_BYTES
                || reel && ready.durationMillis() > Limits.OG_REEL_MAX_MILLIS) {
            return PublishOutcome.TOO_LARGE;
        }
        if (caption(draft).length() > Limits.OG_CAPTION_MAX) {
            return PublishOutcome.REJECTED_TEXT;
        }
        String music = music(draft);
        return music != null && music.length() > Limits.OG_MUSIC_MAX ? PublishOutcome.FAILED : null;
    }

    private static Post post(OgDraft draft, Ready ready) {
        boolean reel = draft.kind() == OgKind.REEL;
        String music = music(draft);
        return new Post(caption(draft), OgOverlay.encode(draft.overlay()), music,
                music == null ? 0 : Math.max(0, Math.min(Limits.OG_MUSIC_START_MAX, draft.musicStartMillis())),
                volume(draft.musicVolume()),
                volume(draft.soundVolume()), reel ? Math.max(0, ready.durationMillis()) : 0);
    }

    private static String caption(OgDraft draft) {
        return draft.caption() == null ? "" : draft.caption().strip();
    }

    private static String music(OgDraft draft) {
        String track = draft.kind() == OgKind.REEL && draft.musicTrack() != null ? draft.musicTrack().strip() : "";
        return track.isEmpty() ? null : track;
    }

    private static int volume(int value) {
        return Math.max(0, Math.min(VOLUME_MAX, value));
    }

    private static boolean plain(String id) {
        return id != null && PLAIN_ID.matcher(id).matches();
    }
}
