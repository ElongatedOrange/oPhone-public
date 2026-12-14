package com.elongatedorange.ophone.core.online;

import com.elongatedorange.ophone.core.maps.Places;
import com.elongatedorange.ophone.core.maps.WorldKeys;
import com.elongatedorange.ophone.core.maps.WorldPos;
import com.elongatedorange.ophone.core.os.Notification;
import com.elongatedorange.ophone.core.os.NotificationCenter;
import com.elongatedorange.ophone.protocol.C2S;
import com.elongatedorange.ophone.protocol.Card;
import com.elongatedorange.ophone.protocol.Cards;
import com.elongatedorange.ophone.protocol.Limits;
import com.elongatedorange.ophone.protocol.ProtocolException;
import com.elongatedorange.ophone.protocol.S2C;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import java.util.function.BooleanSupplier;
import java.util.function.LongSupplier;
import java.util.function.Supplier;

public final class Locations {
    public record Shared(UUID peer, boolean live, int x, int y, int z, String dimension, String serverHash,
                         String label, long at, long endsAt) {
        @Override
        public String toString() {
            return "Shared[hidden]";
        }
    }

    static final int UPDATE_EVERY_TICKS = 100;
    static final int MOVED_BLOCKS = 4;
    static final int LOST_AFTER_TICKS = 200;
    static final long ONE_OFF_FOR_MILLIS = 24 * 60 * 60_000L;
    static final long LONGEST_MILLIS = 60 * 60_000L;
    static final String TITLE = "Location";
    static final String STOPPED = "Live location sharing stopped.";
    static final String COULD_NOT_START = "Couldn't start sharing.";

    private record Place(int x, int y, int z, String dimension, String serverHash, String label) {
        boolean farFrom(Place o) {
            long dx = (long) x - o.x;
            long dy = (long) y - o.y;
            long dz = (long) z - o.z;
            return dx * dx + dy * dy + dz * dz >= (long) MOVED_BLOCKS * MOVED_BLOCKS
                    || !dimension.equals(o.dimension) || !Objects.equals(serverHash, o.serverHash)
                    || !label.equals(o.label);
        }

        Shared shared(UUID peer, boolean live, long at, long endsAt) {
            return new Shared(peer, live, x, y, z, dimension, serverHash, label, at, endsAt);
        }
    }

    private final OnlineClient client;
    private final Contacts contacts;
    private final Messenger messenger;
    private final Supplier<Optional<WorldPos>> position;
    private final NotificationCenter notifications;
    private final LongSupplier nowMillis;
    private final BooleanSupplier allowed;
    private final Supplier<MessageStore> usableStore;

    private final Map<UUID, Shared> outgoing = new LinkedHashMap<>();
    private final Map<UUID, Shared> incomingLive = new LinkedHashMap<>();
    private final Map<UUID, Integer> starting = new HashMap<>();
    private int epoch;
    private Place lastSent;
    private String sharedWorld;
    private String startingWorld;
    private int sinceCheck;
    private int withoutPosition;

    private MessageStore oneOffsStore;
    private long oneOffsVersion;
    private List<S2C.Contact> oneOffsFriends;
    private List<Shared> oneOffs = List.of();

    Locations(OnlineClient client, Contacts contacts, Messenger messenger, Supplier<Optional<WorldPos>> position,
              NotificationCenter notifications, LongSupplier nowMillis, BooleanSupplier allowed,
              Supplier<MessageStore> usableStore) {
        this.client = client;
        this.contacts = contacts;
        this.messenger = messenger;
        this.position = position;
        this.notifications = notifications;
        this.nowMillis = nowMillis;
        this.allowed = allowed;
        this.usableStore = usableStore;
    }

    public boolean shareOnce(UUID to) {
        Place here = sendable(to);
        if (here == null) {
            return false;
        }
        return messenger.trySendCard(to,
                new Card.Location(here.x, here.y, here.z, here.dimension, here.serverHash, here.label), null);
    }

    public boolean startLive(UUID to, int minutes) {
        if (minutes != 15 && minutes != 60) {
            return false;
        }
        Place here = sendable(to);
        if (here == null) {
            return false;
        }
        String world = position.get().map(Locations::worldOf).orElse(null);
        worldSeen(world);
        startingWorld = world;
        int others = 0;
        for (UUID u : outgoing.keySet()) {
            others += u.equals(to) ? 0 : 1;
        }
        for (UUID u : starting.keySet()) {
            others += u.equals(to) || outgoing.containsKey(u) ? 0 : 1;
        }
        if (others >= Limits.LIVE_SHARES_MAX) {
            return false;
        }
        int startedIn = epoch;
        starting.merge(to, 1, Integer::sum);
        boolean sent = messenger.trySendCard(to,
                new Card.LiveStart(minutes, here.x, here.y, here.z, here.dimension, here.serverHash, here.label),
                accepted -> started(startedIn, to, minutes, here, world, accepted));
        if (!sent) {
            starting.computeIfPresent(to, (k, n) -> n > 1 ? n - 1 : null);
        }
        return sent;
    }

    public void stopLive(UUID to) {
        if (to != null && outgoing.remove(to) != null) {
            sendStop(to);
            sharesChanged();
        }
    }

    public void stopAll() {
        List<UUID> peers = new ArrayList<>(outgoing.keySet());
        outgoing.clear();
        peers.forEach(this::sendStop);
        sharesChanged();
    }

    public List<Shared> outgoing() {
        return allowed.getAsBoolean() ? List.copyOf(outgoing.values()) : List.of();
    }

    public List<Shared> incoming() {
        MessageStore store = usableStore.get();
        if (store == null) {
            return List.of();
        }
        long now = nowMillis.getAsLong();
        List<Shared> out = new ArrayList<>();
        for (Shared s : incomingLive.values()) {
            if (s.endsAt() > now && contacts.isFriend(s.peer())) {
                out.add(s);
            }
        }
        for (Shared s : oneOffs(store)) {
            if (now - s.at() < ONE_OFF_FOR_MILLIS) {
                out.add(s);
            }
        }
        return out;
    }

    public boolean sharingLive() {
        return !outgoing.isEmpty() && allowed.getAsBoolean();
    }

    void tick() {
        if (!allowed.getAsBoolean()) {
            endAll(false);
            return;
        }
        long now = nowMillis.getAsLong();
        for (UUID to : new ArrayList<>(outgoing.keySet())) {
            if (!contacts.isFriend(to)) {
                outgoing.remove(to);
            } else if (outgoing.get(to).endsAt() <= now) {
                stopLive(to);
            }
        }
        incomingLive.values().removeIf(s -> s.endsAt() <= now || !contacts.isFriend(s.peer()));
        sharesChanged();
        Optional<WorldPos> pos = position.get();
        boolean inWorld = pos != null && pos.isPresent();
        if (inWorld && worldSeen(worldOf(pos.get()))) {
            return;
        }
        if (outgoing.isEmpty()) {
            return;
        }
        if (!inWorld) {
            if (++withoutPosition >= LOST_AFTER_TICKS) {
                stopAll();
                notifications.post(new Notification(Messenger.APP_ID, TITLE, STOPPED, now));
            }
            return;
        }
        withoutPosition = 0;
        if (++sinceCheck < UPDATE_EVERY_TICKS) {
            return;
        }
        sinceCheck = 0;
        Place here = place(pos.get());
        if (here == null || (lastSent != null && !here.farFrom(lastSent))) {
            return;
        }
        if (client.send(new C2S.LiveUpdate(here.x, here.y, here.z, here.dimension, here.serverHash, here.label))) {
            lastSent = here;
            outgoing.replaceAll((to, s) -> here.shared(to, true, now, s.endsAt()));
        }
    }

    void connectionChanged(OnlineStatus status) {
        if (status != OnlineStatus.ONLINE) {
            endAll(true);
        }
    }

    void reset() {
        endAll(false);
        oneOffsStore = null;
        oneOffs = List.of();
    }

    void cut(UUID peer) {
        stopLive(peer);
        incomingLive.remove(peer);
    }

    void handle(S2C m) {
        switch (m) {
            case S2C.LiveLocation l -> located(l);
            case S2C.LiveEnded e when e.peer() != null -> {
                if (e.outgoing()) {
                    outgoing.remove(e.peer());
                    sharesChanged();
                } else {
                    incomingLive.remove(e.peer());
                }
            }
            default -> { }
        }
    }

    void cardReceived(UUID from, long at, Card card) {
        if (!(card instanceof Card.LiveStart start) || !allowed.getAsBoolean() || !contacts.isFriend(from)) {
            return;
        }
        long endsAt = nowMillis.getAsLong() + start.minutes() * 60_000L;
        Shared known = incomingLive.get(from);
        if (known != null && known.at() >= at) {
            incomingLive.put(from, new Shared(from, true, known.x(), known.y(), known.z(), known.dimension(),
                    known.serverHash(), known.label(), known.at(), endsAt));
            return;
        }
        Place place = checked(start.x(), start.y(), start.z(), start.dimension(), start.serverHash(), start.label());
        if (place != null) {
            incomingLive.put(from, place.shared(from, true, at, endsAt));
        }
    }

    private void started(int startedIn, UUID to, int minutes, Place from, String world, boolean accepted) {
        if (startedIn != epoch) {
            if (accepted) {
                sendStop(to);
            }
            notifyCouldNotStart();
            return;
        }
        starting.computeIfPresent(to, (k, n) -> n > 1 ? n - 1 : null);
        Optional<WorldPos> pos = position.get();
        boolean sameWorld = (outgoing.isEmpty() || Objects.equals(world, sharedWorld))
                && (pos == null || pos.isEmpty() || Objects.equals(world, worldOf(pos.get())));
        if (accepted && sameWorld && allowed.getAsBoolean() && contacts.isFriend(to)) {
            long now = nowMillis.getAsLong();
            if (outgoing.isEmpty()) {
                lastSent = from;
                sharedWorld = world;
                sinceCheck = 0;
                withoutPosition = 0;
            }
            outgoing.remove(to);
            outgoing.put(to, from.shared(to, true, now, now + minutes * 60_000L));
            return;
        }
        outgoing.remove(to);
        sendStop(to);
        sharesChanged();
        notifyCouldNotStart();
    }

    private static String worldOf(WorldPos p) {
        return p.worldKey() + "#" + p.connection();
    }

    private boolean worldSeen(String world) {
        if (!starting.isEmpty() && !Objects.equals(world, startingWorld)) {
            starting.clear();
            epoch++;
        }
        if (outgoing.isEmpty() || Objects.equals(world, sharedWorld)) {
            return false;
        }
        stopAll();
        notifications.post(new Notification(Messenger.APP_ID, TITLE, STOPPED, nowMillis.getAsLong()));
        return true;
    }

    private void notifyCouldNotStart() {
        if (client.status() != OnlineStatus.ONLINE && !outgoing.isEmpty()) {
            return;
        }
        notifications.post(new Notification(Messenger.APP_ID, TITLE, COULD_NOT_START, nowMillis.getAsLong()));
    }

    private void sendStop(UUID to) {
        client.send(new C2S.LiveStop(client.nextId(), to));
    }

    private void sharesChanged() {
        if (outgoing.isEmpty()) {
            lastSent = null;
            sharedWorld = null;
            sinceCheck = 0;
            withoutPosition = 0;
        }
    }

    private void endAll(boolean tell) {
        boolean had = !outgoing.isEmpty();
        if (had) {
            stopAll();
            if (tell) {
                notifications.post(new Notification(Messenger.APP_ID, TITLE, STOPPED, nowMillis.getAsLong()));
            }
        }
        if (had || !starting.isEmpty() || !incomingLive.isEmpty()) {
            epoch++;
        }
        starting.clear();
        incomingLive.clear();
        sharesChanged();
    }

    private Place sendable(UUID to) {
        if (to == null || !allowed.getAsBoolean() || client.status() != OnlineStatus.ONLINE
                || !contacts.isFriend(to)) {
            return null;
        }
        Optional<WorldPos> pos = position.get();
        return pos == null || pos.isEmpty() ? null : place(pos.get());
    }

    private static Place place(WorldPos p) {
        if (!Double.isFinite(p.x()) || !Double.isFinite(p.y()) || !Double.isFinite(p.z())) {
            return null;
        }
        double x = Math.floor(p.x());
        double y = Math.floor(p.y());
        double z = Math.floor(p.z());
        if (Math.abs(x) > Limits.COORD_MAX || Math.abs(z) > Limits.COORD_MAX || Math.abs(y) > Limits.Y_MAX) {
            return null;
        }
        return checked((int) x, (int) y, (int) z, p.dimension(), roomToShare(p), p.label());
    }

    private static String roomToShare(WorldPos p) {
        String label = p.label();
        boolean named = label != null && !label.equals(WorldKeys.SERVER_LABEL)
                && !label.equals(WorldKeys.PRIVATE_LABEL) && !label.equals(WorldKeys.SINGLEPLAYER_LABEL);
        return named ? p.serverHash() : null;
    }

    private static Place checked(int x, int y, int z, String dimension, String serverHash, String label) {
        if (!MessageStore.showable(label) || !Places.shareable(dimension, x, y, z)) {
            return null;
        }
        try {
            Cards.decode(Cards.encode(new Card.Location(x, y, z, dimension, serverHash, label)));
        } catch (ProtocolException | RuntimeException e) {
            return null;
        }
        return new Place(x, y, z, dimension, serverHash, label);
    }

    private void located(S2C.LiveLocation l) {
        if (l.from() == null || !allowed.getAsBoolean() || !contacts.isFriend(l.from())) {
            return;
        }
        Place place = checked(l.x(), l.y(), l.z(), l.dimension(), l.serverHash(), l.label());
        if (place == null) {
            return;
        }
        long now = nowMillis.getAsLong();
        Shared known = incomingLive.get(l.from());
        if (known != null && known.at() > l.at()) {
            return;
        }
        long endsAt = known != null ? known.endsAt() : now + LONGEST_MILLIS;
        incomingLive.put(l.from(), place.shared(l.from(), true, l.at(), endsAt));
    }

    private List<Shared> oneOffs(MessageStore store) {
        List<S2C.Contact> friends = contacts.friends();
        if (store == oneOffsStore && store.version() == oneOffsVersion && friends.equals(oneOffsFriends)) {
            return oneOffs;
        }
        List<Shared> found = new ArrayList<>();
        for (S2C.Contact friend : friends) {
            if (friend.uuid() == null) {
                continue;
            }
            List<ChatMessage> thread = store.thread(friend.uuid());
            for (int i = thread.size() - 1; i >= 0; i--) {
                ChatMessage m = thread.get(i);
                if (m.mine() || m.card() == null) {
                    continue;
                }
                Shared s = oneOff(friend.uuid(), m);
                if (s != null) {
                    found.add(s);
                    break;
                }
            }
        }
        oneOffsStore = store;
        oneOffsVersion = store.version();
        oneOffsFriends = friends;
        oneOffs = found;
        return found;
    }

    private static Shared oneOff(UUID peer, ChatMessage m) {
        try {
            if (Cards.decode(m.card()) instanceof Card.Location c) {
                Place place = checked(c.x(), c.y(), c.z(), c.dimension(), c.serverHash(), c.label());
                return place == null ? null : place.shared(peer, false, m.at(), 0);
            }
        } catch (ProtocolException | RuntimeException e) {
        }
        return null;
    }
}
