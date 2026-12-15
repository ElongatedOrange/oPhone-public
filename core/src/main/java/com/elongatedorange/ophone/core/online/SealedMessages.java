package com.elongatedorange.ophone.core.online;

import com.elongatedorange.ophone.core.data.FileStoreIO;
import com.elongatedorange.ophone.core.secure.BlobSeal;
import com.elongatedorange.ophone.core.secure.GroupSeal;
import com.elongatedorange.ophone.core.secure.Identity;
import com.elongatedorange.ophone.core.secure.Padding;
import com.elongatedorange.ophone.core.secure.PublicIdentity;
import com.elongatedorange.ophone.core.secure.Sealer;
import com.elongatedorange.ophone.protocol.C2S;
import com.elongatedorange.ophone.protocol.Card;
import com.elongatedorange.ophone.protocol.Cards;
import com.elongatedorange.ophone.protocol.MessageHint;
import com.elongatedorange.ophone.protocol.ProtocolException;
import com.elongatedorange.ophone.protocol.S2C;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.SecureRandom;
import java.util.ArrayList;
import java.util.Base64;
import java.util.Collection;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.LongSupplier;

final class SealedMessages {
    enum Way { PLAIN, SEALED, WAIT, HOLD, REFUSED }

    record Route(Way way, List<UUID> ask, List<UUID> missing, String refusal) {
        static Route of(Way way) {
            return new Route(way, List.of(), List.of(), null);
        }
    }

    record Sealed(String body, List<C2S.WrappedKey> keys) {}

    record Hint(MessageHint kind, Integer liveMinutes) {}

    static final String GROUPS_FILE = "sealed-groups.json";
    static final String NOT_DELIVERED_TO = "Not delivered to ";
    static final String NEED_TO_UPDATE = ": they need to update oPhone";
    static final String CHECK_NEW_CODE = ": check their new security code";

    private final SecureKeys keys;
    private final Contacts contacts;
    private final Groups groups;
    private final SecureRandom random;
    private final LongSupplier nowMillis;
    private SealedSeen seen;
    private final GroupRoster roster = new GroupRoster();
    private final Set<UUID> sealedGroups = new HashSet<>();
    private Path file;
    private boolean everyGroupSealed;

    SealedMessages(SecureKeys keys, Contacts contacts, Groups groups, SecureRandom random, LongSupplier nowMillis) {
        this.nowMillis = nowMillis;
        this.seen = new SealedSeen(null, nowMillis);
        this.keys = keys;
        this.contacts = contacts;
        this.groups = groups;
        this.random = random;
    }

    static String couldNotVerify(String name) {
        return "Could not verify " + name + ". Ask them to open oPhone.";
    }

    void bind(Path accountDir) {
        file = accountDir == null ? null : accountDir.resolve(GROUPS_FILE);
        seen = new SealedSeen(accountDir == null ? null : accountDir.resolve(SealedSeen.FOLDER), nowMillis);
        roster.bind(accountDir);
        sealedGroups.clear();
        everyGroupSealed = false;
        if (file == null || !Files.exists(file)) {
            return;
        }
        try {
            JsonObject root = JsonParser.parseString(Files.readString(file)).getAsJsonObject();
            for (JsonElement each : root.getAsJsonArray("groups")) {
                sealedGroups.add(UUID.fromString(each.getAsString()));
            }
        } catch (IOException | RuntimeException e) {
            everyGroupSealed = true;
        }
    }

    boolean everSealed(UUID group) {
        return everyGroupSealed || sealedGroups.contains(group);
    }

    SealedSeen.Verdict seenBefore(UUID from, String sealId, long writtenAt) {
        return seen.check(from, sealId, writtenAt);
    }

    void acknowledgeMembers(MessageStore store) {
        roster.reconcile(groups.list(), keys.account().orElse(null), store, nowMillis.getAsLong());
    }

    List<UUID> withoutEncryption(UUID thread) {
        Optional<S2C.Group> group = groups.find(thread);
        if (group.isEmpty()) {
            return keys.stateOf(thread).sealable() ? List.of() : List.of(thread);
        }
        boolean shown = roster.known(thread);
        List<UUID> out = new ArrayList<>();
        for (UUID member : listedOthers(group.get())) {
            if (!shown || !keys.stateOf(member).sealable()) {
                out.add(member);
            }
        }
        return out;
    }

    private List<UUID> listedOthers(S2C.Group group) {
        UUID me = keys.account().orElse(null);
        List<UUID> out = new ArrayList<>();
        for (S2C.GroupMember member : group.members()) {
            if (member != null && member.uuid() != null && !member.uuid().equals(me)) {
                out.add(member.uuid());
            }
        }
        return out;
    }

    private List<UUID> acknowledgedOthers(S2C.Group group) {
        UUID me = keys.account().orElse(null);
        List<UUID> out = new ArrayList<>();
        for (S2C.GroupMember member : group.members()) {
            if (!member.uuid().equals(me) && roster.acknowledged(group.id(), member.uuid())) {
                out.add(member.uuid());
            }
        }
        return out;
    }

    void taken(UUID from, String sealId, long writtenAt) {
        seen.accept(from, sealId, writtenAt);
    }

    boolean mustBeSealed(UUID from) {
        return keys.stateOf(from).keyed();
    }

    Route route(UUID to) {
        Optional<S2C.Group> group = groups.find(to);
        if (group.isPresent()) {
            return groupRoute(group.get());
        }
        if (keys.held(to)) {
            return Route.of(Way.HOLD);
        }
        SecureKeys.State state = keys.stateOf(to);
        return switch (state) {
            case NONE -> Route.of(Way.PLAIN);
            case UNKNOWN -> new Route(Way.WAIT, List.of(to), List.of(), null);
            case DOWNGRADED -> new Route(Way.REFUSED, List.of(), List.of(),
                    couldNotVerify(contacts.nameOf(to).orElse(Messenger.UNKNOWN)));
            case PINNED, UNPINNED -> Route.of(keys.identity().isPresent() ? Way.SEALED : Way.REFUSED);
        };
    }

    private Route groupRoute(S2C.Group group) {
        List<UUID> unknown = new ArrayList<>();
        List<UUID> missing = new ArrayList<>();
        if (!roster.known(group.id())) {
            return Route.of(Way.WAIT);
        }
        boolean anyKey = false;
        boolean allOld = true;
        for (UUID member : listedOthers(group)) {
            allOld &= keys.stateOf(member) == SecureKeys.State.NONE;
        }
        for (UUID member : acknowledgedOthers(group)) {
            SecureKeys.State state = keys.stateOf(member);
            if (keys.held(member)) {
                missing.add(member);
            } else if (state == SecureKeys.State.UNKNOWN) {
                unknown.add(member);
            } else if (keys.keyOf(member).isPresent()) {
                anyKey = true;
            } else {
                missing.add(member);
            }
        }
        if (!unknown.isEmpty()) {
            return new Route(Way.WAIT, unknown, List.of(), null);
        }
        if (allOld && !everSealed(group.id())) {
            return Route.of(Way.PLAIN);
        }
        if (!anyKey) {
            return new Route(Way.REFUSED, List.of(), missing, notDelivered(group.id(), missing));
        }
        return new Route(keys.identity().isPresent() ? Way.SEALED : Way.REFUSED, List.of(), missing, null);
    }

    String notDelivered(UUID group, Collection<UUID> who) {
        List<String> old = new ArrayList<>();
        List<String> held = new ArrayList<>();
        for (UUID each : who) {
            (keys.held(each) ? held : old).add(groups.memberName(group, each).orElse(Messenger.UNKNOWN));
        }
        List<String> parts = new ArrayList<>();
        if (!old.isEmpty()) {
            parts.add(NOT_DELIVERED_TO + String.join(", ", old) + NEED_TO_UPDATE);
        }
        if (!held.isEmpty()) {
            parts.add(NOT_DELIVERED_TO + String.join(", ", held) + CHECK_NEW_CODE);
        }
        return parts.isEmpty() ? null : String.join(". ", parts);
    }

    Optional<Sealed> seal(UUID to, String sealId, SealedEnvelope envelope) {
        Identity mine = keys.identity().orElse(null);
        UUID me = keys.account().orElse(null);
        if (mine == null || me == null || !envelope.wellFormed()) {
            return Optional.empty();
        }
        byte[] padded = Padding.pad(envelope.writtenAt(nowMillis.getAsLong()).encode());
        Base64.Encoder b64 = Base64.getEncoder();
        try {
            Optional<S2C.Group> group = groups.find(to);
            if (group.isEmpty()) {
                Optional<PublicIdentity> theirs = keys.keyOf(to);
                return theirs.map(key -> new Sealed(
                        b64.encodeToString(Sealer.seal(mine, me, key, to, sealId, padded, random)), null));
            }
            Map<UUID, PublicIdentity> members = new LinkedHashMap<>();
            for (UUID member : acknowledgedOthers(group.get())) {
                if (!keys.held(member)) {
                    keys.keyOf(member).ifPresent(key -> members.put(member, key));
                }
            }
            GroupSeal.Sealed made = GroupSeal.seal(mine, me, to, sealId, members, padded, random);
            if (made.wrappedKeys().isEmpty()) {
                return Optional.empty();
            }
            List<C2S.WrappedKey> wrapped = new ArrayList<>();
            made.wrappedKeys().forEach((who, key) -> wrapped.add(new C2S.WrappedKey(who, b64.encodeToString(key))));
            remember(to);
            return Optional.of(new Sealed(b64.encodeToString(made.body()), wrapped));
        } catch (RuntimeException e) {
            return Optional.empty();
        }
    }

    Optional<SealedEnvelope> open(S2C.Message m) {
        Identity mine = keys.identity().orElse(null);
        UUID me = keys.account().orElse(null);
        PublicIdentity theirs = keys.keyOf(m.from()).orElse(null);
        if (mine == null || me == null || theirs == null || m.sealId() == null || m.sealed() == null) {
            return Optional.empty();
        }
        try {
            Base64.Decoder b64 = Base64.getDecoder();
            byte[] raw = b64.decode(m.sealed());
            Optional<byte[]> padded = m.group() == null
                    ? Sealer.open(mine, me, theirs, m.from(), m.sealId(), raw)
                    : m.key() == null ? Optional.empty()
                    : GroupSeal.open(mine, me, theirs, m.from(), m.group(), m.sealId(), raw, b64.decode(m.key()));
            return padded.flatMap(Padding::unpad).flatMap(SealedEnvelope::decode);
        } catch (RuntimeException e) {
            return Optional.empty();
        }
    }

    BlobSeal.Sealed sealBlob(byte[] plain) {
        return BlobSeal.seal(plain, random);
    }

    Optional<String> sealNote(UUID to, String json) {
        Identity mine = keys.identity().orElse(null);
        UUID me = keys.account().orElse(null);
        PublicIdentity theirs = keys.keyOf(to).orElse(null);
        if (mine == null || me == null || theirs == null) {
            return Optional.empty();
        }
        try {
            return Optional.of(Base64.getEncoder().encodeToString(Sealer.sealNote(mine, me, theirs, to,
                    Padding.pad(json.getBytes(StandardCharsets.UTF_8)), random)));
        } catch (RuntimeException e) {
            return Optional.empty();
        }
    }

    Optional<String> openNote(UUID from, String sealed) {
        Identity mine = keys.identity().orElse(null);
        UUID me = keys.account().orElse(null);
        PublicIdentity theirs = keys.keyOf(from).orElse(null);
        if (mine == null || me == null || theirs == null || sealed == null) {
            return Optional.empty();
        }
        try {
            return Sealer.openNote(mine, me, theirs, from, Base64.getDecoder().decode(sealed))
                    .flatMap(Padding::unpad).map(plain -> new String(plain, StandardCharsets.UTF_8));
        } catch (RuntimeException e) {
            return Optional.empty();
        }
    }

    static Hint hint(SealedEnvelope envelope) {
        if (envelope.videoKey() != null) {
            return new Hint(MessageHint.VIDEO, null);
        }
        if (envelope.card() == null) {
            return new Hint(envelope.photo() != null ? MessageHint.PHOTO : MessageHint.TEXT, null);
        }
        try {
            return switch (Cards.decode(envelope.card())) {
                case Card.Location c -> new Hint(MessageHint.LOCATION, null);
                case Card.LiveStart c -> new Hint(MessageHint.LIVE, c.minutes());
                case Card.Duel c -> new Hint(MessageHint.DUEL, null);
                case Card.OgPost c -> new Hint(MessageHint.POST, null);
            };
        } catch (ProtocolException | RuntimeException e) {
            return null;
        }
    }

    static String withoutClaims(String card) {
        try {
            if (Cards.decode(card) instanceof Card.OgPost post) {
                return Cards.encode(new Card.OgPost(post.postId(), post.author(), "", post.kind(), ""));
            }
        } catch (ProtocolException | RuntimeException e) {
            return card;
        }
        return card;
    }

    private void remember(UUID group) {
        if (!sealedGroups.add(group) || file == null || everyGroupSealed) {
            return;
        }
        JsonArray list = new JsonArray();
        sealedGroups.forEach(each -> list.add(each.toString()));
        JsonObject root = new JsonObject();
        root.add("groups", list);
        try {
            FileStoreIO.writeAtomically(file, root.toString().getBytes(StandardCharsets.UTF_8));
        } catch (IOException | RuntimeException e) {
            everyGroupSealed = true;
        }
    }
}
