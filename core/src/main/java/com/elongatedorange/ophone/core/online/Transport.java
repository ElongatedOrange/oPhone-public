package com.elongatedorange.ophone.core.online;

import java.net.URI;

public interface Transport {
    void connect(URI uri, Listener l);

    void send(String text);

    void close();

    interface Listener {
        void onOpen();

        void onText(String text);

        void onClosed();
    }
}
