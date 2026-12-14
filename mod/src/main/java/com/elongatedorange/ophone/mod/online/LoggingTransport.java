package com.elongatedorange.ophone.mod.online;

import com.elongatedorange.ophone.core.online.Transport;
import com.elongatedorange.ophone.mod.OPhoneClient;
import java.net.URI;
import java.util.concurrent.atomic.AtomicInteger;
import org.slf4j.event.Level;

public final class LoggingTransport implements Transport {
    static final int INFO_FAILURES = 3;

    private final Transport delegate;
    private final AtomicInteger failures = new AtomicInteger();

    public LoggingTransport(Transport delegate) {
        this.delegate = delegate;
    }

    @Override
    public void connect(URI uri, Listener l) {
        log("oPhone: connecting to {}", uri);
        delegate.connect(uri, new Listener() {
            private volatile boolean opened;

            @Override
            public void onOpen() {
                opened = true;
                failures.set(0);
                OPhoneClient.LOGGER.info("oPhone: connected to {}", uri);
                l.onOpen();
            }

            @Override
            public void onText(String text) {
                l.onText(text);
            }

            @Override
            public void onClosed() {
                log("oPhone: connection to {} closed", uri);
                if (!opened) {
                    failures.incrementAndGet();
                }
                l.onClosed();
            }
        });
    }

    private void log(String format, URI uri) {
        Level level = failures.get() < INFO_FAILURES ? Level.INFO : Level.DEBUG;
        OPhoneClient.LOGGER.atLevel(level).log(format, uri);
    }

    @Override
    public void send(String text) {
        delegate.send(text);
    }

    @Override
    public void close() {
        delegate.close();
    }
}
