package com.elongatedorange.ophone.core.duel;

import com.elongatedorange.ophone.core.online.OnlineHarness;
import com.elongatedorange.ophone.protocol.C2S;
import com.elongatedorange.ophone.protocol.Card;
import com.elongatedorange.ophone.protocol.Cards;
import com.elongatedorange.ophone.protocol.ContactState;
import com.elongatedorange.ophone.protocol.ErrorCode;
import com.elongatedorange.ophone.protocol.S2C;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

public final class DuelPair {
    public static final UUID ALICE = UUID.fromString("00000000-0000-0000-0000-0000000000a1");
    public static final UUID BOB = UUID.fromString("00000000-0000-0000-0000-0000000000b0");

    public final class Side {
        public final UUID uuid;
        public final String name;
        public OnlineHarness h;
        private final Path dir;
        public boolean refused;
        public boolean held;
        private int seen;
        private final List<Card.Duel> queue = new ArrayList<>();
        public final List<Card.Duel> taken = new ArrayList<>();

        private Side(UUID uuid, String name, Path dir) {
            this.uuid = uuid;
            this.name = name;
            this.dir = dir;
            this.h = new OnlineHarness(dir);
            h.username = name;
        }

        public Path accountDir() {
            return h.accountsRoot.resolve(uuid.toString());
        }

        public Duels duels() {
            return h.online.duels();
        }

        public DuelView game(String id) {
            return duels().get(id).orElseThrow();
        }

        public List<String> notified() {
            return h.notifications.all().stream().map(n -> n.body()).toList().reversed();
        }
    }

    public final Side a, b;
    public boolean twice;
    private int serverIds;

    public DuelPair(Path dir) {
        a = new Side(ALICE, "Alice", dir.resolve("alice"));
        b = new Side(BOB, "Bob", dir.resolve("bob"));
        login(a);
        login(b);
    }

    public Side other(Side s) {
        return s == a ? b : a;
    }

    public void login(Side s) {
        s.h.login(s.uuid);
        friends(s, true);
    }

    public void reconnect(Side s) {
        s.h.tick(20);
        login(s);
    }

    public void restart(Side s) {
        collect(s);
        long now = s.h.nowMillis;
        s.h = new OnlineHarness(s.dir);
        s.h.username = s.name;
        s.h.nowMillis = now;
        s.seen = 0;
        login(s);
    }

    public void friends(Side s, boolean friends) {
        Side o = other(s);
        s.h.receive(new S2C.Contacts(friends ? List.of(new S2C.Contact(o.uuid, o.name, ContactState.FRIEND))
                : List.of()));
    }

    public int pump() {
        int delivered = 0;
        for (boolean moved = true; moved; ) {
            if (delivered > 20_000) throw new AssertionError("the two phones never stop sending");
            moved = false;
            for (Side s : List.of(a, b)) {
                moved |= collect(s);
                if (s.held) continue;
                while (!s.queue.isEmpty()) {
                    Card.Duel card = s.queue.remove(0);
                    deliver(s, card);
                    if (twice) deliver(s, card);
                    delivered++;
                    moved = true;
                }
            }
        }
        return delivered;
    }

    private boolean collect(Side s) {
        List<C2S.Send> sends = s.h.sent(C2S.Send.class);
        boolean any = false;
        while (s.seen < sends.size()) {
            if (s.seen > 50_000) throw new AssertionError(s.name + "'s phone never stops sending");
            C2S.Send send = sends.get(s.seen++);
            if (send.card() == null) continue;
            any = true;
            if (s.refused) {
                s.h.receive(new S2C.SendFailed(send.clientMsgId(), ErrorCode.RATE_LIMITED));
                continue;
            }
            Card card;
            try {
                card = Cards.decode(send.card());
            } catch (Exception e) {
                throw new AssertionError("a card the server would refuse: " + send.card(), e);
            }
            s.h.receive(new S2C.Sent(send.clientMsgId(), "srv-" + (++serverIds), s.h.nowMillis));
            if (card instanceof Card.Duel duel) {
                s.taken.add(duel);
                s.queue.add(duel);
            }
        }
        return any;
    }

    private void deliver(Side from, Card.Duel card) {
        other(from).h.receive(new S2C.Message("m" + (++serverIds), from.uuid, from.h.nowMillis, null, null,
                Cards.encode(card)));
    }

    public void dropHeld(Side s) {
        collect(s);
        s.queue.clear();
    }

    public void forge(Side to, Card.Duel card) {
        deliver(other(to), card);
    }

    public int acks(Side s) {
        return s.h.sent(C2S.Ack.class).size();
    }
}
