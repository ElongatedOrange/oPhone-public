package com.elongatedorange.ophone.core.online;

import com.elongatedorange.ophone.core.online.ChatMessage.Status;
import com.elongatedorange.ophone.core.secure.BlobSeal;
import com.elongatedorange.ophone.protocol.C2S;
import com.elongatedorange.ophone.protocol.Limits;
import com.elongatedorange.ophone.protocol.S2C;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Base64;
import java.util.HashMap;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.Consumer;
import java.util.function.Supplier;

final class Outbox {
    static final int SEND_TIMEOUT_TICKS = 30 * OnlineClient.TICKS_PER_SECOND;
    static final int KEYS_WAIT_TICKS = 10 * OnlineClient.TICKS_PER_SECOND;

    record Parcel(UUID to, String id, String text, byte[] photo, String card, byte[] video,
                  Consumer<Boolean> accepted, boolean kept) {
        static Parcel words(UUID to, String id, String text, byte[] photo) {
            return new Parcel(to, id, text, photo, null, null, null, true);
        }

        static Parcel card(UUID to, String id, String card, Consumer<Boolean> accepted, boolean kept) {
            return new Parcel(to, id, null, null, card, null, accepted, kept);
        }

        static Parcel video(UUID to, String id, byte[] video) {
            return new Parcel(to, id, null, null, null, video, null, true);
        }
    }

    private record InFlight(Parcel parcel, long deadline, List<UUID> missing) {}

    private record Held(Parcel parcel, long deadline) {}

    private static final class Upload {
        final Parcel parcel;
        final byte[] bytes;
        final byte[] key;
        int next;

        Upload(Parcel parcel, byte[] bytes, byte[] key) {
            this.parcel = parcel;
            this.bytes = bytes;
            this.key = key;
        }
    }

    private final OnlineClient client;
    private final Groups groups;
    private final SecureKeys keys;
    private final SealedMessages sealed;
    private final Supplier<MessageStore> boundStore;
    private final Map<String, InFlight> inFlight = new HashMap<>();
    private final Map<String, UUID> late = new HashMap<>();
    private final Map<String, Held> held = new LinkedHashMap<>();
    private final ArrayDeque<Upload> uploads = new ArrayDeque<>();
    private long ticks;

    Outbox(OnlineClient client, Groups groups, SecureKeys keys, SealedMessages sealed,
           Supplier<MessageStore> boundStore) {
        this.client = client;
        this.groups = groups;
        this.keys = keys;
        this.sealed = sealed;
        this.boundStore = boundStore;
    }

    boolean post(Parcel parcel) {
        late.remove(parcel.id());
        SealedMessages.Route route = sealed.route(parcel.to());
        boolean went = switch (route.way()) {
            case WAIT -> {
                if (client.status() != OnlineStatus.ONLINE) {
                    yield false;
                }
                held.put(parcel.id(), new Held(parcel, ticks + KEYS_WAIT_TICKS));
                keys.ask(route.ask());
                yield true;
            }
            case HOLD -> {
                if (client.status() != OnlineStatus.ONLINE) {
                    yield false;
                }
                held.put(parcel.id(), new Held(parcel, Long.MAX_VALUE));
                yield true;
            }
            case REFUSED -> false;
            case PLAIN -> parcel.video() != null ? queue(parcel, parcel.video(), null) : sendPlain(parcel);
            case SEALED -> parcel.video() != null ? queueSealed(parcel) : sendSealed(parcel, envelope(parcel), null);
        };
        MessageStore s = boundStore.get();
        if (s != null && parcel.kept()) {
            s.setPlain(parcel.to(), parcel.id(), went && route.way() == SealedMessages.Way.PLAIN);
        }
        if (!went) {
            mark(parcel, Status.FAILED, route.refusal());
        }
        return went;
    }

    void tick() {
        ticks++;
        pump();
        List<Parcel> over = new ArrayList<>();
        for (Iterator<Map.Entry<String, InFlight>> it = inFlight.entrySet().iterator(); it.hasNext(); ) {
            Map.Entry<String, InFlight> e = it.next();
            if (ticks >= e.getValue().deadline()) {
                it.remove();
                late.put(e.getKey(), e.getValue().parcel().to());
                over.add(e.getValue().parcel());
            }
        }
        for (Iterator<Held> it = held.values().iterator(); it.hasNext(); ) {
            Held h = it.next();
            if (ticks >= h.deadline()) {
                it.remove();
                over.add(h.parcel());
            }
        }
        over.forEach(parcel -> fail(parcel, null));
        release();
    }

    void release() {
        for (Held h : List.copyOf(held.values())) {
            SealedMessages.Way way = sealed.route(h.parcel().to()).way();
            if (way == SealedMessages.Way.HOLD) {
                held.put(h.parcel().id(), new Held(h.parcel(), Long.MAX_VALUE));
            } else if (way != SealedMessages.Way.WAIT && held.remove(h.parcel().id()) != null
                    && !post(h.parcel())) {
                tell(h.parcel(), false);
            }
        }
    }

    void sent(S2C.Sent sent) {
        InFlight f = inFlight.remove(sent.clientMsgId());
        UUID peer = f != null ? f.parcel().to() : late.remove(sent.clientMsgId());
        MessageStore s = boundStore.get();
        if (peer != null && s != null) {
            Set<UUID> left = new LinkedHashSet<>(f == null ? List.of() : f.missing());
            if (sent.skipped() != null) {
                left.addAll(sent.skipped());
            }
            if (!left.isEmpty()) {
                s.annotate(peer, sent.clientMsgId(), sealed.notDelivered(peer, left));
            }
            String server = sent.serverMsgId() == null || sent.serverMsgId().isBlank() ? null : sent.serverMsgId();
            s.setStatus(peer, sent.clientMsgId(), Status.SENT, server);
        }
        if (f != null) {
            tell(f.parcel(), true);
        }
    }

    void refused(S2C.SendFailed failed) {
        InFlight f = inFlight.remove(failed.clientMsgId());
        UUID peer = f != null ? f.parcel().to() : late.remove(failed.clientMsgId());
        MessageStore s = boundStore.get();
        if (peer != null && s != null) {
            s.setStatus(peer, failed.clientMsgId(), Status.FAILED, null);
        }
        if (f != null) {
            tell(f.parcel(), false);
        }
    }

    void failAll() {
        List<Parcel> all = new ArrayList<>();
        inFlight.values().forEach(f -> all.add(f.parcel()));
        uploads.forEach(up -> all.add(up.parcel));
        held.values().forEach(h -> all.add(h.parcel()));
        inFlight.clear();
        uploads.clear();
        held.clear();
        late.clear();
        all.forEach(parcel -> fail(parcel, null));
    }

    private void fail(Parcel parcel, String note) {
        mark(parcel, Status.FAILED, note);
        tell(parcel, false);
    }

    private void mark(Parcel parcel, Status status, String note) {
        MessageStore s = boundStore.get();
        if (s != null && parcel.kept()) {
            s.setStatus(parcel.to(), parcel.id(), status, null);
            if (note != null) {
                s.annotate(parcel.to(), parcel.id(), note);
            }
        }
    }

    private static void tell(Parcel parcel, boolean accepted) {
        if (parcel.accepted() != null) {
            parcel.accepted().accept(accepted);
        }
    }

    private static SealedEnvelope envelope(Parcel parcel) {
        return parcel.card() != null ? SealedEnvelope.card(SealedMessages.withoutClaims(parcel.card()))
                : SealedEnvelope.words(parcel.text(), parcel.photo());
    }

    private UUID groupOf(Parcel parcel) {
        return groups.isGroup(parcel.to()) ? parcel.to() : null;
    }

    private boolean sendPlain(Parcel parcel) {
        String photo = parcel.photo() == null ? null : Base64.getEncoder().encodeToString(parcel.photo());
        return flying(parcel, List.of(), client.send(new C2S.Send(parcel.to(), parcel.id(), parcel.text(), photo,
                parcel.card(), groupOf(parcel), null)));
    }

    private boolean sendSealed(Parcel parcel, SealedEnvelope envelope, String video) {
        SealedMessages.Hint hint = SealedMessages.hint(envelope);
        List<UUID> missing = sealed.route(parcel.to()).missing();
        Optional<SealedMessages.Sealed> made = hint == null ? Optional.empty()
                : sealed.seal(parcel.to(), parcel.id(), envelope);
        if (made.isEmpty()) {
            return false;
        }
        C2S.Send send = groupOf(parcel) != null
                ? C2S.Send.sealedToGroup(parcel.to(), parcel.id(), made.get().body(), hint.kind(), made.get().keys(),
                        video)
                : C2S.Send.sealed(parcel.to(), parcel.id(), made.get().body(), hint.kind(), hint.liveMinutes(),
                        video);
        return flying(parcel, missing, client.send(send));
    }

    private boolean flying(Parcel parcel, List<UUID> missing, boolean sent) {
        if (sent) {
            inFlight.put(parcel.id(), new InFlight(parcel, ticks + SEND_TIMEOUT_TICKS, missing));
        }
        return sent;
    }

    private boolean queue(Parcel parcel, byte[] bytes, byte[] key) {
        uploads.add(new Upload(parcel, bytes, key));
        return true;
    }

    private boolean queueSealed(Parcel parcel) {
        BlobSeal.Sealed made = sealed.sealBlob(parcel.video());
        return queue(parcel, made.blob(), made.key());
    }

    private void pump() {
        Upload up = uploads.peekFirst();
        if (up == null) {
            return;
        }
        int total = (up.bytes.length + Limits.BLOB_CHUNK_BYTES - 1) / Limits.BLOB_CHUNK_BYTES;
        String id = up.parcel.id();
        boolean sent;
        if (up.next < total) {
            int from = up.next * Limits.BLOB_CHUNK_BYTES;
            int to = Math.min(up.bytes.length, from + Limits.BLOB_CHUNK_BYTES);
            sent = client.send(new C2S.BlobPart(id, up.next, total,
                    Base64.getEncoder().encodeToString(Arrays.copyOfRange(up.bytes, from, to))));
            up.next++;
            if (sent) {
                return;
            }
        } else {
            late.remove(id);
            sent = up.key == null
                    ? flying(up.parcel, List.of(), client.send(new C2S.Send(up.parcel.to(), id, null, null, null,
                            groupOf(up.parcel), id)))
                    : sendSealed(up.parcel, SealedEnvelope.video(id, up.key), id);
        }
        uploads.pollFirst();
        if (!sent) {
            mark(up.parcel, Status.FAILED, null);
        }
    }
}
