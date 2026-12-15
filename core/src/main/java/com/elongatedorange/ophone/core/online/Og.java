package com.elongatedorange.ophone.core.online;

import com.elongatedorange.ophone.core.apps.og.OgDraft;
import com.elongatedorange.ophone.core.apps.og.OgPostPrep;
import com.elongatedorange.ophone.protocol.C2S;
import com.elongatedorange.ophone.protocol.ErrorCode;
import com.elongatedorange.ophone.protocol.Limits;
import com.elongatedorange.ophone.protocol.OgKind;
import com.elongatedorange.ophone.protocol.OgScope;
import com.elongatedorange.ophone.protocol.S2C;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import java.util.function.IntFunction;
import java.util.function.LongSupplier;
import java.util.function.Predicate;
import java.util.function.UnaryOperator;

public final class Og {
    public enum Load { IDLE, LOADING, READY, FAILED }

    public record Page<T>(Load load, List<T> items, boolean more, ErrorCode error) {}

    public enum PublishOutcome { OK, REJECTED_TEXT, FULL, LIMIT, TOO_LARGE, BUSY, TOO_SLOW, FAILED }

    public record PublishResult(PublishOutcome outcome, String postId) {}

    static final ErrorCode NO_ANSWER = ErrorCode.UNAVAILABLE;

    private static final Page<Object> NOTHING = new Page<>(Load.IDLE, List.of(), false, null);

    private final OnlineClient client;
    private final BooleanSupplier allowed;
    private final LongSupplier nowMillis;
    private final OgRequests requests;
    private final OgPublisher publisher;
    private final OgPosts posts = new OgPosts(this::dropCached);
    private final Map<UUID, S2C.OgUser> users = new HashMap<>();
    private final Set<String> fetching = new HashSet<>();
    private final Set<String> unfetched = new HashSet<>();
    private final OgThreads threads = new OgThreads();
    private final OgSeenBatch seen = new OgSeenBatch();
    private final List<Consumer<S2C.OgEvent>> listeners = new ArrayList<>();

    private OgList<S2C.OgEvent> activity = new OgList<>();
    private OgMedia media;
    private boolean stated;
    private boolean consented;
    private int unread;

    Og(OnlineClient client, BooleanSupplier allowed, LongSupplier nowMillis) {
        this.client = client;
        this.allowed = allowed;
        this.nowMillis = nowMillis;
        this.requests = new OgRequests(nowMillis);
        this.publisher = new OgPublisher(this::send, client::sessionToken, nowMillis,
                () -> changeMine(u -> OgEdits.posts(u, 1)));
    }

    public boolean available() {
        return stated && allowed.getAsBoolean() && client.status() == OnlineStatus.ONLINE;
    }

    public Optional<UUID> self() {
        return client.self();
    }

    public boolean consented() {
        return consented;
    }

    public void consent(Consumer<Boolean> done) {
        boolean sent = send(C2S.OgConsent::new, m -> {
            consented = true;
            done.accept(true);
        }, code -> done.accept(false));
        if (!sent) {
            done.accept(false);
        }
    }

    public int unread() {
        return unread;
    }

    public Page<S2C.OgPost> feed(OgKind kind, OgScope scope) {
        return page(posts.feed(kind, scope));
    }

    public void refresh(OgKind kind, OgScope scope) {
        if (kind == null || scope == null || !available()) {
            return;
        }
        OgList<S2C.OgPost> list = posts.openFeed(kind, scope);
        if (!list.refreshing()) {
            loadPosts(list, true, id -> new C2S.OgFeed(id, kind, scope, null));
        }
    }

    public void more(OgKind kind, OgScope scope) {
        OgList<S2C.OgPost> list = posts.feed(kind, scope);
        if (list != null && list.canExtend()) {
            String cursor = list.next();
            loadPosts(list, false, id -> new C2S.OgFeed(id, kind, scope, cursor));
        }
    }

    public Page<S2C.OgPost> profilePosts(UUID who) {
        return page(posts.profile(who));
    }

    public Optional<S2C.OgUser> user(UUID who) {
        return Optional.ofNullable(users.get(who));
    }

    public void openProfile(UUID who) {
        if (who == null || !available()) {
            return;
        }
        OgList<S2C.OgPost> list = posts.openProfile(who);
        if (!list.refreshing()) {
            loadPosts(list, true, id -> new C2S.OgProfileGet(id, who, null));
        }
    }

    public void moreProfile(UUID who) {
        OgList<S2C.OgPost> list = posts.profile(who);
        if (list != null && list.canExtend()) {
            String cursor = list.next();
            loadPosts(list, false, id -> new C2S.OgProfileGet(id, who, cursor));
        }
    }

    public Optional<S2C.OgPost> post(String id) {
        return Optional.ofNullable(posts.get(id));
    }

    public Load postLoad(String id) {
        if (posts.get(id) != null) {
            return Load.READY;
        }
        if (fetching.contains(id)) {
            return Load.LOADING;
        }
        return posts.gone(id) || unfetched.contains(id) ? Load.FAILED : Load.IDLE;
    }

    public void fetchPost(String id) {
        if (!sendable(id) || fetching.contains(id)) {
            return;
        }
        boolean sent = send(i -> new C2S.OgPostGet(i, id), m -> {
            fetching.remove(id);
            List<S2C.OgPost> found = m instanceof S2C.OgPosts p && p.posts() != null ? p.posts() : List.of();
            if (found.stream().noneMatch(p -> p != null && id.equals(p.id()))) {
                posts.lose(id);
            } else {
                posts.remember(found);
            }
        }, code -> {
            fetching.remove(id);
            if (code == ErrorCode.GONE) {
                posts.lose(id);
            } else {
                unfetched.add(id);
            }
        });
        if (sent) {
            fetching.add(id);
            unfetched.remove(id);
        }
    }

    public boolean gone(String id) {
        return posts.gone(id);
    }

    public void like(String postId, boolean on) {
        S2C.OgPost p = posts.get(postId);
        if (p == null || p.liked() == on) {
            return;
        }
        boolean sent = send(id -> new C2S.OgLike(id, postId, on), m -> { }, code -> {
            if (code == ErrorCode.GONE) {
                posts.lose(postId);
            } else {
                posts.change(postId, x -> OgEdits.liked(x, !on));
            }
        });
        if (sent) {
            posts.change(postId, x -> OgEdits.liked(x, on));
        }
    }

    public Page<S2C.OgComment> comments(String postId) {
        return page(threads.of(postId));
    }

    public void openComments(String postId) {
        if (!sendable(postId) || !available()) {
            return;
        }
        OgList<S2C.OgComment> list = threads.open(postId);
        if (!list.refreshing()) {
            loadComments(list, true, postId, null);
        }
    }

    public void moreComments(String postId) {
        OgList<S2C.OgComment> list = threads.of(postId);
        if (list != null && list.canExtend()) {
            loadComments(list, false, postId, list.next());
        }
    }

    public void comment(String postId, String parent, String body, Consumer<ErrorCode> done) {
        String text = body == null ? "" : body.strip();
        if (!sendable(postId) || text.isEmpty() || parent != null && !sendable(parent)) {
            done.accept(ErrorCode.BAD_REQUEST);
            return;
        }
        if (text.length() > Limits.OG_COMMENT_MAX) {
            done.accept(ErrorCode.TOO_LARGE);
            return;
        }
        boolean sent = send(id -> new C2S.OgCommentAdd(id, postId, parent, text), m -> {
            if (m instanceof S2C.OgCommented c && c.comment() != null) {
                threads.add(postId, c.comment());
                posts.change(postId, p -> OgEdits.comments(p, 1));
                done.accept(null);
            } else {
                done.accept(ErrorCode.BAD_REQUEST);
            }
        }, code -> {
            if (code == ErrorCode.GONE) {
                posts.lose(postId);
            }
            done.accept(code);
        });
        if (!sent) {
            done.accept(NO_ANSWER);
        }
    }

    public void cacheIn(OgMedia media) {
        this.media = media;
    }

    private void dropCached(String postId) {
        if (media != null) {
            media.forget(postId);
        }
    }

    public void deleteComment(String commentId) {
        deleteComment(commentId, code -> { });
    }

    public void deleteComment(String commentId, Consumer<ErrorCode> done) {
        if (!sendable(commentId)) {
            done.accept(ErrorCode.BAD_REQUEST);
            return;
        }
        boolean sent = send(id -> new C2S.OgCommentDelete(id, commentId), m -> {
            forget(null, commentId);
            done.accept(null);
        }, code -> {
            if (code == ErrorCode.GONE) {
                forget(null, commentId);
            }
            done.accept(code == ErrorCode.GONE ? null : code);
        });
        if (!sent) {
            done.accept(NO_ANSWER);
        }
    }

    public void likeComment(String commentId, boolean on) {
        S2C.OgComment c = threads.find(commentId);
        if (c == null || c.liked() == on) {
            return;
        }
        boolean sent = send(id -> new C2S.OgCommentLike(id, commentId, on), m -> { },
                code -> threads.change(commentId, x -> OgEdits.liked(x, !on)));
        if (sent) {
            threads.change(commentId, x -> OgEdits.liked(x, on));
        }
    }

    public void follow(UUID who, boolean on) {
        if (who == null || client.self().map(who::equals).orElse(true)) {
            return;
        }
        S2C.OgUser u = users.get(who);
        if (u != null && u.followed() == on) {
            return;
        }
        if (send(id -> new C2S.OgFollow(id, who, on), m -> { }, code -> setFollowed(who, !on))) {
            setFollowed(who, on);
        }
    }

    public void setBio(String bio, Consumer<ErrorCode> done) {
        String text = bio == null ? "" : bio.strip();
        if (text.length() > Limits.OG_BIO_MAX) {
            done.accept(ErrorCode.TOO_LARGE);
            return;
        }
        request(id -> new C2S.OgBio(id, text), () -> changeMine(u -> OgEdits.bio(u, text)), done);
    }

    public Page<S2C.OgEvent> activity() {
        return activity.page();
    }

    public void openActivity() {
        if (!activity.refreshing()) {
            loadActivity(true, null);
        }
    }

    public void moreActivity() {
        if (activity.canExtend()) {
            loadActivity(false, activity.next());
        }
    }

    public void seen(String postId, boolean finished) {
        if (!sendable(postId) || !available()) {
            return;
        }
        seen.add(postId, finished, nowMillis.getAsLong());
        flushSeen();
    }

    public void shared(String postId) {
        if (sendable(postId) && available()) {
            client.send(new C2S.OgShared(client.nextId(), postId));
        }
    }

    public void report(String postId, String commentId, String reason, Consumer<ErrorCode> done) {
        String why = reason == null ? "" : reason.strip();
        boolean named = postId != null || commentId != null;
        if (why.isEmpty() || !named || postId != null && !sendable(postId)
                || commentId != null && !sendable(commentId)) {
            done.accept(ErrorCode.BAD_REQUEST);
            return;
        }
        String cut = why.length() > Limits.REPORT_REASON_MAX ? why.substring(0, Limits.REPORT_REASON_MAX) : why;
        boolean sent = send(id -> new C2S.OgReport(id, postId, commentId, cut), m -> done.accept(null), code -> {
            if (code == ErrorCode.GONE) {
                forget(postId, commentId);
            }
            done.accept(code);
        });
        if (!sent) {
            done.accept(NO_ANSWER);
        }
    }

    public void hideAuthor(UUID who) {
        if (who != null && !client.self().map(who::equals).orElse(false)) {
            posts.loseAuthor(who);
            for (OgThreads.Removed removed : threads.removeBy(who)) {
                posts.change(removed.postId(), p -> OgEdits.comments(p, -removed.count()));
            }
        }
    }

    private void forget(String postId, String commentId) {
        if (postId != null) {
            posts.lose(postId);
        }
        OgThreads.Removed removed = commentId == null ? null : threads.remove(commentId);
        if (removed != null) {
            posts.change(removed.postId(), p -> OgEdits.comments(p, -removed.count()));
        }
    }

    public void delete(String postId) {
        delete(postId, code -> { });
    }

    public void delete(String postId, Consumer<ErrorCode> done) {
        if (!sendable(postId)) {
            done.accept(ErrorCode.BAD_REQUEST);
            return;
        }
        boolean sent = send(id -> new C2S.OgDelete(id, postId), m -> {
            S2C.OgPost p = posts.get(postId);
            if (p != null && p.author() != null) {
                users.computeIfPresent(p.author(), (k, u) -> OgEdits.posts(u, -1));
            }
            posts.lose(postId);
            done.accept(null);
        }, code -> {
            if (code == ErrorCode.GONE) {
                posts.lose(postId);
            }
            done.accept(code == ErrorCode.GONE ? null : code);
        });
        if (!sent) {
            done.accept(NO_ANSWER);
        }
    }

    public void uploadThrough(OgMedia.Http http) {
        publisher.uploadThrough(http);
    }

    public void publish(OgDraft draft, OgPostPrep.Ready ready, Consumer<PublishResult> done) {
        publisher.publish(draft, ready, done);
    }

    public boolean publishing() {
        return publisher.publishing();
    }

    public void onEvent(Consumer<S2C.OgEvent> listener) {
        listeners.add(listener);
    }

    void tick() {
        requests.expire(NO_ANSWER);
        publisher.tick();
        flushSeen();
    }

    void handle(S2C m) {
        switch (m) {
            case S2C.OgState s -> {
                stated = true;
                consented = s.consented();
                unread = s.unread();
            }
            case S2C.Ok ok -> requests.answered(ok.re(), m);
            case S2C.Error e -> {
                if (e.code() == ErrorCode.CONSENT_NEEDED && requests.waitsFor(e.re())) {
                    consented = false;
                }
                requests.failed(e.re(), e.code());
            }
            case S2C.OgNotice n -> noticed(n);
            case S2C.OgPosts p -> requests.answered(p.re(), m);
            case S2C.OgProfile p -> requests.answered(p.re(), m);
            case S2C.OgCommentList l -> requests.answered(l.re(), m);
            case S2C.OgCommented c -> requests.answered(c.re(), m);
            case S2C.OgActivity a -> requests.answered(a.re(), m);
            case S2C.OgUpload u -> requests.answered(u.re(), m);
            case S2C.OgPublished p -> {
                if (requests.waitsFor(p.re())) {
                    requests.answered(p.re(), m);
                } else {
                    publisher.late(p);
                }
            }
            default -> { }
        }
    }

    void connectionChanged(OnlineStatus status) {
        if (status != OnlineStatus.ONLINE) {
            forgetSession();
        }
    }

    void bind() {
        forgetSession();
        publisher.forget();
        consented = false;
        unread = 0;
    }

    private void forgetSession() {
        stated = false;
        requests.failAll(NO_ANSWER);
        publisher.connectionLost();
        posts.clear();
        users.clear();
        fetching.clear();
        unfetched.clear();
        threads.clear();
        seen.clear();
        activity = new OgList<>();
    }

    private void noticed(S2C.OgNotice n) {
        unread = n.unread();
        S2C.OgEvent event = n.event();
        if (event == null) {
            return;
        }
        if (activity.loaded()) {
            activity.edit(items -> {
                if (items.stream().anyMatch(e -> e.seq() == event.seq())) {
                    return items;
                }
                List<S2C.OgEvent> changed = new ArrayList<>(items);
                changed.addFirst(event);
                return changed;
            });
        }
        for (Consumer<S2C.OgEvent> l : List.copyOf(listeners)) {
            try {
                l.accept(event);
            } catch (RuntimeException e) {
            }
        }
    }

    private void flushSeen() {
        if (seen.due(nowMillis.getAsLong()) && available()) {
            client.send(seen.take(client.nextId()));
        }
    }

    private void setFollowed(UUID who, boolean on) {
        S2C.OgUser u = users.get(who);
        if (u == null || u.followed() == on) {
            return;
        }
        users.put(who, OgEdits.followed(u, on));
        changeMine(mine -> OgEdits.following(mine, on ? 1 : -1));
    }

    private void changeMine(UnaryOperator<S2C.OgUser> change) {
        client.self().ifPresent(me -> users.computeIfPresent(me, (k, u) -> change.apply(u)));
    }

    private void request(IntFunction<C2S> message, Runnable accepted, Consumer<ErrorCode> done) {
        boolean sent = send(message, m -> {
            accepted.run();
            done.accept(null);
        }, done);
        if (!sent) {
            done.accept(NO_ANSWER);
        }
    }

    private void loadComments(OgList<S2C.OgComment> list, boolean replace, String postId, String cursor) {
        load(list, replace, id -> new C2S.OgCommentsGet(id, postId, cursor), m -> {
            if (!(m instanceof S2C.OgCommentList l)) {
                return false;
            }
            list.arrived(l.comments(), l.next(), S2C.OgComment::id);
            return true;
        }, code -> {
            if (code == ErrorCode.GONE) {
                posts.lose(postId);
            }
        });
    }

    private void loadActivity(boolean opening, String cursor) {
        OgList<S2C.OgEvent> list = activity;
        load(list, opening, id -> new C2S.OgActivityGet(id, cursor), m -> {
            if (!(m instanceof S2C.OgActivity a)) {
                return false;
            }
            list.arrived(a.events(), a.next(), S2C.OgEvent::seq);
            if (opening) {
                unread = 0;
                client.send(new C2S.OgActivitySeen(client.nextId()));
            }
            return true;
        }, code -> { });
    }

    private boolean send(IntFunction<C2S> message, Consumer<S2C> answered, Consumer<ErrorCode> failed) {
        if (!available()) {
            return false;
        }
        int id = client.nextId();
        if (!client.send(message.apply(id))) {
            return false;
        }
        requests.await(id, answered, failed);
        return true;
    }

    private void loadPosts(OgList<S2C.OgPost> list, boolean replace, IntFunction<C2S> message) {
        load(list, replace, message, m -> {
            switch (m) {
                case S2C.OgPosts p -> list.arrived(posts.remember(p.posts()), p.next(), S2C.OgPost::id);
                case S2C.OgProfile p -> {
                    if (p.user() != null && p.user().uuid() != null) {
                        users.put(p.user().uuid(), p.user());
                    }
                    list.arrived(posts.remember(p.posts()), p.next(), S2C.OgPost::id);
                }
                default -> {
                    return false;
                }
            }
            return true;
        }, code -> { });
    }

    private <T> void load(OgList<T> list, boolean replace, IntFunction<C2S> message, Predicate<S2C> arrived,
                          Consumer<ErrorCode> refused) {
        if (!available()) {
            return;
        }
        int id = client.nextId();
        if (!client.send(message.apply(id))) {
            return;
        }
        list.begin(id, replace);
        requests.await(id, m -> {
            if (list.owns(id) && !arrived.test(m)) {
                list.fail(ErrorCode.BAD_REQUEST);
            }
        }, code -> {
            if (list.owns(id)) {
                list.fail(code);
                refused.accept(code);
            }
        });
    }

    private static boolean sendable(String id) {
        return id != null && !id.isEmpty() && id.length() <= Limits.OG_ID_MAX;
    }

    @SuppressWarnings("unchecked")
    private static <T> Page<T> page(OgList<T> list) {
        return list == null ? (Page<T>) NOTHING : list.page();
    }
}
