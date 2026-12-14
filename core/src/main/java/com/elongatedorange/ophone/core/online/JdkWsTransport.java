package com.elongatedorange.ophone.core.online;

import com.elongatedorange.ophone.protocol.Limits;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.WebSocket;
import java.time.Duration;
import java.util.ArrayDeque;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionStage;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.LongSupplier;

public final class JdkWsTransport implements Transport {
    static final Duration CONNECT_TIMEOUT = Duration.ofSeconds(10);
    static final Duration SILENCE_LIMIT = Duration.ofSeconds(75);
    static final Duration CHECK_EVERY = Duration.ofSeconds(5);

    private final LongSupplier nanoClock;
    private HttpClient http;
    private Connection current;
    private ScheduledExecutorService watchdog;

    public JdkWsTransport() {
        this(System::nanoTime);
    }

    JdkWsTransport(LongSupplier nanoClock) {
        this.nanoClock = nanoClock;
    }

    @Override
    public void connect(URI uri, Listener l) {
        Connection previous;
        Connection next = new Connection(l, nanoClock);
        synchronized (this) {
            previous = current;
            current = next;
            if (http == null) {
                http = HttpClient.newBuilder().connectTimeout(CONNECT_TIMEOUT).build();
            }
            if (watchdog == null) {
                watchdog = Executors.newSingleThreadScheduledExecutor(r -> {
                    Thread th = new Thread(r, "ophone-ws-watchdog");
                    th.setDaemon(true);
                    return th;
                });
                long every = CHECK_EVERY.toMillis();
                watchdog.scheduleWithFixedDelay(this::checkLivenessQuietly, every, every, TimeUnit.MILLISECONDS);
            }
        }
        if (previous != null) {
            previous.close();
        }
        try {
            http.newWebSocketBuilder()
                    .connectTimeout(CONNECT_TIMEOUT)
                    .buildAsync(uri, next)
                    .whenComplete((ws, err) -> {
                        if (err != null) {
                            next.finish();
                        }
                    });
        } catch (RuntimeException e) {
            next.finish();
        }
    }

    @Override
    public void send(String text) {
        Connection c;
        synchronized (this) {
            c = current;
        }
        if (c != null) {
            c.send(text);
        }
    }

    @Override
    public void close() {
        Connection c;
        synchronized (this) {
            c = current;
            current = null;
        }
        if (c != null) {
            c.close();
        }
    }

    boolean checkLiveness() {
        Connection c;
        synchronized (this) {
            c = current;
        }
        if (c == null || !c.silentFor(SILENCE_LIMIT.toNanos())) {
            return false;
        }
        c.close();
        return true;
    }

    private void checkLivenessQuietly() {
        try {
            checkLiveness();
        } catch (RuntimeException e) {
        }
    }

    long lastHeardNanos() {
        Connection c;
        synchronized (this) {
            c = current;
        }
        return c == null ? Long.MIN_VALUE : c.lastHeard;
    }

    private static final class Connection implements WebSocket.Listener {
        private final Listener listener;
        private final LongSupplier nanoClock;
        private final AtomicBoolean finished = new AtomicBoolean();
        private final StringBuilder partial = new StringBuilder();
        private final ArrayDeque<String> queue = new ArrayDeque<>();
        private WebSocket ws;
        private boolean sending;
        private boolean closeRequested;
        private volatile boolean open;
        private volatile long lastHeard;

        Connection(Listener listener, LongSupplier nanoClock) {
            this.listener = listener;
            this.nanoClock = nanoClock;
        }

        private void heard() {
            lastHeard = nanoClock.getAsLong();
        }

        boolean silentFor(long limitNanos) {
            return open && !finished.get() && nanoClock.getAsLong() - lastHeard > limitNanos;
        }

        @Override
        public void onOpen(WebSocket webSocket) {
            boolean abandoned;
            heard();
            synchronized (this) {
                ws = webSocket;
                abandoned = closeRequested;
            }
            if (abandoned) {
                webSocket.abort();
                finish();
                return;
            }
            open = true;
            webSocket.request(1);
            listener.onOpen();
        }

        @Override
        public CompletionStage<?> onPing(WebSocket webSocket, java.nio.ByteBuffer message) {
            heard();
            webSocket.request(1);
            return null;
        }

        @Override
        public CompletionStage<?> onPong(WebSocket webSocket, java.nio.ByteBuffer message) {
            heard();
            webSocket.request(1);
            return null;
        }

        @Override
        public CompletionStage<?> onBinary(WebSocket webSocket, java.nio.ByteBuffer data, boolean last) {
            heard();
            webSocket.request(1);
            return null;
        }

        @Override
        public CompletionStage<?> onText(WebSocket webSocket, CharSequence data, boolean last) {
            heard();
            String complete = null;
            synchronized (this) {
                partial.append(data);
                if (partial.length() > Limits.FRAME_MAX_BYTES) {
                    partial.setLength(0);
                    webSocket.abort();
                } else if (last) {
                    complete = partial.toString();
                    partial.setLength(0);
                }
            }
            if (webSocket.isInputClosed()) {
                finish();
                return null;
            }
            if (complete != null) {
                listener.onText(complete);
            }
            webSocket.request(1);
            return null;
        }

        @Override
        public CompletionStage<?> onClose(WebSocket webSocket, int statusCode, String reason) {
            webSocket.abort();
            finish();
            return null;
        }

        @Override
        public void onError(WebSocket webSocket, Throwable error) {
            finish();
        }

        synchronized void send(String text) {
            if (ws == null || finished.get() || closeRequested) {
                return;
            }
            queue.add(text);
            if (!sending) {
                pump();
            }
        }

        private void pump() {
            String next = queue.poll();
            if (next == null) {
                sending = false;
                return;
            }
            sending = true;
            CompletableFuture<WebSocket> f;
            try {
                f = ws.sendText(next, true);
            } catch (RuntimeException e) {
                ws.abort();
                CompletableFuture.runAsync(this::finish);
                return;
            }
            f.whenComplete((w, err) -> {
                if (err != null) {
                    ws.abort();
                    finish();
                } else {
                    synchronized (this) {
                        pump();
                    }
                }
            });
        }

        void close() {
            WebSocket w;
            synchronized (this) {
                closeRequested = true;
                queue.clear();
                w = ws;
            }
            if (w == null) {
                return;
            }
            try {
                w.sendClose(WebSocket.NORMAL_CLOSURE, "").whenComplete((x, err) -> w.abort());
            } catch (RuntimeException e) {
                w.abort();
            }
            finish();
        }

        void finish() {
            if (finished.compareAndSet(false, true)) {
                listener.onClosed();
            }
        }
    }
}
