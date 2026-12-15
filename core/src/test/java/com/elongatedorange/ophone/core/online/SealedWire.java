package com.elongatedorange.ophone.core.online;

import com.elongatedorange.ophone.protocol.C2S;
import com.elongatedorange.ophone.protocol.Codec;
import com.elongatedorange.ophone.protocol.ContactState;
import com.elongatedorange.ophone.protocol.S2C;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.UnaryOperator;

final class SealedWire {
    final Map<UUID, OnlineHarness> phones = new LinkedHashMap<>();
    final Map<UUID, String> names = new LinkedHashMap<>();
    final Map<UUID, S2C.AccountKey> book = new HashMap<>();
    final Map<UUID, S2C.Group> groups = new LinkedHashMap<>();
    final List<String> seen = new ArrayList<>();
    final List<S2C.Message> delivered = new ArrayList<>();
    final Map<UUID, List<C2S.Ack>> acks = new HashMap<>();
    UnaryOperator<S2C.Message> tamper = UnaryOperator.identity();
    boolean answersKeyRequests = true;
    long at = 5_000;

    private final Map<UUID, Integer> read = new HashMap<>();
    private final Map<String, List<C2S.BlobPart>> blobs = new HashMap<>();
    private int next;

    void join(OnlineHarness phone, UUID uuid, String name) {
        phone.transport.tellsKeys = false;
        phone.username = name;
        phones.put(uuid, phone);
        read.remove(uuid);
        names.put(uuid, name);
        phone.login(uuid);
        push(uuid, new S2C.Keys(List.of(entry(uuid))));
        pump();
    }

    void outsider(UUID uuid, String name) {
        names.put(uuid, name);
    }

    void befriend(UUID a, UUID b) {
        tellContacts(a, b);
        tellContacts(b, a);
        pump();
    }

    void tellKeys(UUID to, UUID... about) {
        List<S2C.AccountKey> list = new ArrayList<>();
        for (UUID each : about) {
            list.add(entry(each));
        }
        push(to, new S2C.Keys(list));
    }

    void group(UUID id, String title, UUID... members) {
        List<S2C.GroupMember> list = new ArrayList<>();
        for (UUID member : members) {
            list.add(new S2C.GroupMember(member, names.get(member)));
        }
        groups.put(id, new S2C.Group(id, title, members[0], list));
        for (UUID member : members) {
            push(member, new S2C.Groups(groups.values().stream()
                    .filter(g -> g.members().stream().anyMatch(m -> m.uuid().equals(member))).toList()));
            tellKeys(member, members);
        }
        pump();
    }

    void push(UUID to, S2C m) {
        seen.add(Codec.encode(m));
        OnlineHarness phone = phones.get(to);
        if (phone != null) {
            phone.receive(m);
        }
    }

    S2C.AccountKey entry(UUID who) {
        return book.getOrDefault(who, S2C.AccountKey.none(who));
    }

    void pump() {
        boolean moved = true;
        while (moved) {
            moved = false;
            for (Map.Entry<UUID, OnlineHarness> phone : List.copyOf(phones.entrySet())) {
                List<C2S> all = phone.getValue().sent();
                int from = read.getOrDefault(phone.getKey(), 0);
                read.put(phone.getKey(), all.size());
                for (C2S m : all.subList(Math.min(from, all.size()), all.size())) {
                    seen.add(Codec.encode(m));
                    handle(phone.getKey(), m);
                    moved = true;
                }
            }
        }
    }

    void settle(int ticks) {
        for (int i = 0; i < ticks; i++) {
            phones.values().forEach(p -> p.tick(1));
            pump();
        }
    }

    boolean sawText(String needle) {
        return seen.stream().anyMatch(frame -> frame.contains(needle));
    }

    private final Map<UUID, List<UUID>> friends = new HashMap<>();

    private void tellContacts(UUID to, UUID friend) {
        List<UUID> mine = friends.computeIfAbsent(to, k -> new ArrayList<>());
        if (!mine.contains(friend)) {
            mine.add(friend);
        }
        List<S2C.Contact> list = new ArrayList<>();
        for (UUID each : mine) {
            list.add(new S2C.Contact(each, names.get(each), ContactState.FRIEND));
        }
        push(to, new S2C.Contacts(list));
        if (answersKeyRequests) {
            tellKeys(to, friend);
        }
    }

    private void handle(UUID from, C2S m) {
        switch (m) {
            case C2S.KeyPublish p -> {
                book.put(from, new S2C.AccountKey(from, p.sealKey(), p.signKey(), p.sealKeySignature()));
                for (UUID to : phones.keySet()) {
                    if (to.equals(from) || friends.getOrDefault(to, List.of()).contains(from) || shares(to, from)) {
                        tellKeys(to, from);
                    }
                }
            }
            case C2S.KeysGet get -> {
                if (answersKeyRequests) {
                    tellKeys(from, get.of().toArray(UUID[]::new));
                }
            }
            case C2S.BlobPart part -> blobs.computeIfAbsent(from + "/" + part.blobId(), k -> new ArrayList<>())
                    .add(part);
            case C2S.Send send -> forward(from, send);
            case C2S.Ack ack -> acks.computeIfAbsent(from, k -> new ArrayList<>()).add(ack);
            case C2S.LiveUpdate update -> {
                if (update.sealed() != null) {
                    push(update.to(), S2C.LiveLocation.sealed(from, at, update.sealed()));
                } else {
                    for (UUID to : friends.getOrDefault(from, List.of())) {
                        push(to, new S2C.LiveLocation(from, update.x(), update.y(), update.z(), update.dimension(),
                                update.serverHash(), update.label(), at));
                    }
                }
            }
            case C2S.LiveStop stop -> push(from, new S2C.Ok(stop.id()));
            default -> { }
        }
    }

    private boolean shares(UUID a, UUID b) {
        return groups.values().stream().anyMatch(g -> g.members().stream().anyMatch(m -> m.uuid().equals(a))
                && g.members().stream().anyMatch(m -> m.uuid().equals(b)));
    }

    private void forward(UUID from, C2S.Send send) {
        List<UUID> recipients = new ArrayList<>();
        if (send.group() != null) {
            for (S2C.GroupMember member : groups.get(send.group()).members()) {
                if (!member.uuid().equals(from)) {
                    recipients.add(member.uuid());
                }
            }
        } else {
            recipients.add(send.to());
        }
        Map<UUID, String> wrapped = new HashMap<>();
        if (send.keys() != null) {
            send.keys().forEach(k -> wrapped.put(k.to(), k.key()));
        }
        List<UUID> skipped = new ArrayList<>();
        String first = null;
        at++;
        for (UUID to : recipients) {
            if (send.sealed() != null && send.group() != null && !wrapped.containsKey(to)) {
                skipped.add(to);
                continue;
            }
            String id = "srv-" + (++next);
            first = first == null ? id : first;
            String video = send.video() == null ? null : id;
            S2C.Message message = send.sealed() == null
                    ? new S2C.Message(id, from, at, send.text(), send.photoBase64(), send.card(), send.group(), video)
                    : S2C.Message.sealed(id, from, at, send.group(), video, send.sealed(), send.hint(),
                            send.liveMinutes(), wrapped.get(to)).withSealId(send.clientMsgId());
            deliver(to, tamper.apply(message));
            if (video != null) {
                for (C2S.BlobPart part : blobs.getOrDefault(from + "/" + send.video(), List.of())) {
                    push(to, new S2C.BlobPart(id, part.index(), part.total(), part.chunk()));
                }
            }
        }
        push(from, new S2C.Sent(send.clientMsgId(), first == null ? "srv-" + (++next) : first, at,
                skipped.isEmpty() ? null : skipped));
    }

    void deliver(UUID to, S2C.Message message) {
        delivered.add(message);
        push(to, message);
    }
}
