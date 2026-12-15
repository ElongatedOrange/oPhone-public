package com.elongatedorange.ophone.core.online;

import com.elongatedorange.ophone.protocol.C2S;
import com.elongatedorange.ophone.protocol.Codec;
import com.elongatedorange.ophone.protocol.ContactState;
import com.elongatedorange.ophone.protocol.Limits;
import com.elongatedorange.ophone.protocol.ProtocolException;
import com.elongatedorange.ophone.protocol.S2C;
import java.net.URI;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

public final class FakeTransport implements Transport {
    public boolean refuse;
    public int connects;
    public int closes;
    public URI lastUri;
    public final List<String> sent = new ArrayList<>();
    public final List<Listener> listeners = new ArrayList<>();
    public boolean tellsKeys = true;
    public final Map<UUID, S2C.AccountKey> keyBook = new HashMap<>();
    private final Map<UUID, S2C.AccountKey> told = new LinkedHashMap<>();

    @Override
    public void connect(URI uri, Listener l) {
        connects++;
        lastUri = uri;
        listeners.add(l);
        if (refuse) {
            l.onClosed();
        }
    }

    @Override
    public void send(String text) {
        sent.add(text);
    }

    @Override
    public void close() {
        closes++;
    }

    public Listener current() {
        return listeners.getLast();
    }

    public void open() {
        current().onOpen();
    }

    public void receive(S2C m) {
        current().onText(Codec.encode(m));
        if (tellsKeys) {
            tellKeysOf(m);
        }
    }

    private void tellKeysOf(S2C m) {
        List<S2C.AccountKey> about = new ArrayList<>();
        if (m instanceof S2C.Welcome) {
            about.addAll(told.values());
        }
        if (m instanceof S2C.Contacts contacts && contacts.list() != null) {
            for (S2C.Contact c : contacts.list()) {
                if (c.uuid() != null && c.state() == ContactState.FRIEND) {
                    about.add(keyBook.getOrDefault(c.uuid(), S2C.AccountKey.none(c.uuid())));
                }
            }
        }
        if (m instanceof S2C.Groups groups && groups.list() != null) {
            for (S2C.Group g : groups.list()) {
                for (S2C.GroupMember member : g.members()) {
                    if (about.stream().noneMatch(k -> k.uuid().equals(member.uuid()))) {
                        about.add(keyBook.getOrDefault(member.uuid(), S2C.AccountKey.none(member.uuid())));
                    }
                }
            }
        }
        about.forEach(k -> told.put(k.uuid(), k));
        for (int from = 0; from < about.size(); from += Limits.KEYS_PER_REQUEST_MAX) {
            current().onText(Codec.encode(new S2C.Keys(
                    about.subList(from, Math.min(about.size(), from + Limits.KEYS_PER_REQUEST_MAX)))));
        }
    }

    public void receiveRaw(String text) {
        current().onText(text);
    }

    public void drop() {
        current().onClosed();
    }

    public List<C2S> sentMessages() {
        List<C2S> out = new ArrayList<>();
        for (String text : sent) {
            try {
                out.add(Codec.decodeC2S(text));
            } catch (ProtocolException e) {
                throw new AssertionError(e);
            }
        }
        return out;
    }

    public C2S lastSent() {
        try {
            return Codec.decodeC2S(sent.getLast());
        } catch (ProtocolException e) {
            throw new AssertionError(e);
        }
    }
}
