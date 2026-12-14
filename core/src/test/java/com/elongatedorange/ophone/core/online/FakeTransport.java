package com.elongatedorange.ophone.core.online;

import com.elongatedorange.ophone.protocol.C2S;
import com.elongatedorange.ophone.protocol.Codec;
import com.elongatedorange.ophone.protocol.ProtocolException;
import com.elongatedorange.ophone.protocol.S2C;
import java.net.URI;
import java.util.ArrayList;
import java.util.List;

public final class FakeTransport implements Transport {
    public boolean refuse;
    public int connects;
    public int closes;
    public URI lastUri;
    public final List<String> sent = new ArrayList<>();
    public final List<Listener> listeners = new ArrayList<>();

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
