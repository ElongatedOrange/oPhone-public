package com.elongatedorange.ophone.core.online;

import com.elongatedorange.ophone.protocol.C2S;
import com.elongatedorange.ophone.protocol.ChallengeId;
import com.elongatedorange.ophone.protocol.Codec;
import com.elongatedorange.ophone.protocol.ProtocolException;
import com.elongatedorange.ophone.protocol.ProtocolVersion;
import com.elongatedorange.ophone.protocol.S2C;
import java.net.URI;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.Executor;
import java.util.function.Consumer;
import java.util.function.Supplier;

public final class OnlineClient {
    static final int TICKS_PER_SECOND = 20;
    static final int MAX_BACKOFF_SECONDS = 60;
    static final int PROVE_TIMEOUT_TICKS = 30 * TICKS_PER_SECOND;

    private enum Phase { IDLE, CONNECTING, HELLO_SENT, PROVING, AUTH_SENT, ONLINE }

    private final Transport transport;
    private final SessionProver prover;
    private final URI uri;
    private final String modVersion;
    private final Executor clientThread;
    private final Supplier<OnlineGate> gate;
    private final List<Consumer<S2C>> messageListeners = new ArrayList<>();
    private final List<Consumer<OnlineStatus>> statusListeners = new ArrayList<>();

    private OnlineStatus status = OnlineStatus.OFF;
    private Phase phase = Phase.IDLE;
    private int generation;
    private long tickCount;
    private long now = -1;
    private long retryAt;
    private int backoffSeconds = 1;
    private long proveDeadline;
    private OnlineStatus terminal;
    private Long bannedUntil;
    private java.util.function.LongSupplier wallClock = System::currentTimeMillis;
    static final long AFTER_BAN_MILLIS = 5_000;
    private boolean deleted;
    private String helloUsername;
    private String token;
    private String tokenUsername;
    private UUID self;
    private String selfName;
    private int lastId;
    private int droppedFrames;
    private String lastUsername;
    private boolean usernameSeen;

    public OnlineClient(Transport t, SessionProver prover, URI uri, String modVersion, Executor clientThread,
                        Supplier<OnlineGate> gate) {
        this.transport = t;
        this.prover = prover;
        this.uri = uri;
        this.modVersion = modVersion;
        this.clientThread = clientThread;
        this.gate = gate;
    }

    public OnlineStatus status() {
        return status;
    }

    public Optional<UUID> self() {
        return Optional.ofNullable(self);
    }

    public Optional<String> selfName() {
        return Optional.ofNullable(selfName);
    }

    public Optional<String> sessionToken() {
        return phase == Phase.ONLINE && gate.get().allowed() ? Optional.ofNullable(token) : Optional.empty();
    }

    public URI endpoint() {
        return uri;
    }

    public String modVersion() {
        return modVersion;
    }

    public String username() {
        try {
            return prover.username();
        } catch (RuntimeException e) {
            return null;
        }
    }

    public void tick() {
        now = tickCount++;
        String name = username();
        if (usernameSeen && !java.util.Objects.equals(name, lastUsername)) {
            accountChanged();
        }
        usernameSeen = true;
        lastUsername = name;
        if (!gate.get().allowed()) {
            if (phase != Phase.IDLE) {
                abandonConnection();
            }
            deleted = false;
            backoffSeconds = 1;
            retryAt = now;
            setStatus(OnlineStatus.OFF);
            return;
        }
        if (deleted) {
            setStatus(OnlineStatus.OFF);
            return;
        }
        if (terminal == OnlineStatus.BANNED && bannedUntil != null
                && wallClock.getAsLong() >= bannedUntil + AFTER_BAN_MILLIS) {
            reconnectNow();
        }
        if (terminal != null) {
            setStatus(terminal);
            return;
        }
        if (phase == Phase.PROVING && now >= proveDeadline) {
            notVerified();
        } else if (phase == Phase.IDLE && now >= retryAt) {
            startConnect();
        }
    }

    public boolean send(C2S m) {
        if (phase != Phase.ONLINE || !gate.get().allowed()) {
            return false;
        }
        transport.send(Codec.encode(m));
        return true;
    }

    public int nextId() {
        lastId = lastId == Integer.MAX_VALUE ? 1 : lastId + 1;
        return lastId;
    }

    public int droppedFrames() {
        return droppedFrames;
    }

    public void onMessage(Consumer<S2C> listener) {
        messageListeners.add(listener);
    }

    public void onStatus(Consumer<OnlineStatus> listener) {
        statusListeners.add(listener);
    }

    public void reconnectNow() {
        terminal = null;
        bannedUntil = null;
        backoffSeconds = 1;
        if (phase == Phase.IDLE) {
            retryAt = now;
        }
    }

    private void startConnect() {
        int gen = ++generation;
        phase = Phase.CONNECTING;
        if (status != OnlineStatus.NOT_VERIFIED) {
            setStatus(OnlineStatus.CONNECTING);
        }
        transport.connect(uri, new Transport.Listener() {
            @Override
            public void onOpen() {
                post(gen, OnlineClient.this::opened);
            }

            @Override
            public void onText(String text) {
                post(gen, () -> received(text));
            }

            @Override
            public void onClosed() {
                post(gen, OnlineClient.this::closed);
            }
        });
    }

    private void post(int gen, Runnable r) {
        clientThread.execute(() -> {
            if (gen == generation) {
                r.run();
            }
        });
    }

    private void opened() {
        if (phase != Phase.CONNECTING) {
            return;
        }
        if (!gate.get().allowed()) {
            abandonConnection();
            return;
        }
        phase = Phase.HELLO_SENT;
        helloUsername = prover.username();
        String reuse = helloUsername != null && helloUsername.equals(tokenUsername) ? token : null;
        transport.send(Codec.encode(new C2S.Hello(ProtocolVersion.CURRENT, modVersion, helloUsername, reuse)));
    }

    private void received(String text) {
        S2C m;
        try {
            m = Codec.decodeS2C(text);
        } catch (ProtocolException e) {
            droppedFrames++;
            return;
        }
        if (phase == Phase.ONLINE) {
            if (m instanceof S2C.Closing c) {
                closing(c);
            }
            for (Consumer<S2C> l : List.copyOf(messageListeners)) {
                try {
                    l.accept(m);
                } catch (RuntimeException e) {
                }
            }
            return;
        }
        switch (m) {
            case S2C.Challenge c when phase == Phase.HELLO_SENT -> prove(c.serverId());
            case S2C.Welcome w when phase == Phase.HELLO_SENT || phase == Phase.AUTH_SENT -> welcome(w);
            case S2C.UpdateRequired ignored -> stop(OnlineStatus.UPDATE_REQUIRED);
            case S2C.AuthFailed f when f.reason() == S2C.AuthFailed.Reason.BANNED -> banned(f.until());
            case S2C.AuthFailed ignored -> notVerified();
            case S2C.Closing c -> closing(c);
            default -> { }
        }
    }

    private void prove(String serverId) {
        if (!ChallengeId.isValid(serverId)) {
            notVerified();
            return;
        }
        phase = Phase.PROVING;
        proveDeadline = now + PROVE_TIMEOUT_TICKS;
        int gen = generation;
        try {
            prover.prove(serverId, ok -> post(gen, () -> proved(ok)));
        } catch (RuntimeException e) {
            if (gen == generation) {
                proved(false);
            }
        }
    }

    private void proved(boolean ok) {
        if (phase != Phase.PROVING) {
            return;
        }
        if (!gate.get().allowed()) {
            abandonConnection();
            return;
        }
        if (ok) {
            phase = Phase.AUTH_SENT;
            transport.send(Codec.encode(new C2S.Auth()));
        } else {
            notVerified();
        }
    }

    private void welcome(S2C.Welcome w) {
        phase = Phase.ONLINE;
        self = w.uuid();
        selfName = w.name();
        token = w.token();
        tokenUsername = helloUsername;
        backoffSeconds = 1;
        setStatus(OnlineStatus.ONLINE);
    }

    private void closing(S2C.Closing c) {
        switch (c.reason()) {
            case REPLACED -> stop(OnlineStatus.REPLACED);
            case BANNED -> banned(c.until());
            case DELETED -> {
                abandonConnection();
                deleted = true;
                token = null;
                tokenUsername = null;
                self = null;
                selfName = null;
                setStatus(OnlineStatus.OFF);
            }
            case null, default -> {
                abandonConnection();
                closed();
            }
        }
    }

    private void closed() {
        phase = Phase.IDLE;
        retryAt = now + (long) backoffSeconds * TICKS_PER_SECOND;
        backoffSeconds = Math.min(backoffSeconds * 2, MAX_BACKOFF_SECONDS);
        if (status != OnlineStatus.NOT_VERIFIED) {
            setStatus(OnlineStatus.CONNECTING);
        }
    }

    private void notVerified() {
        abandonConnection();
        backoffSeconds = MAX_BACKOFF_SECONDS;
        retryAt = now + (long) MAX_BACKOFF_SECONDS * TICKS_PER_SECOND;
        setStatus(OnlineStatus.NOT_VERIFIED);
    }

    private void stop(OnlineStatus s) {
        abandonConnection();
        terminal = s;
        setStatus(s);
    }

    private void banned(Long until) {
        bannedUntil = until;
        stop(OnlineStatus.BANNED);
    }

    public Long bannedUntil() {
        return terminal == OnlineStatus.BANNED ? bannedUntil : null;
    }

    void wallClock(java.util.function.LongSupplier clock) {
        this.wallClock = clock;
    }

    private void accountChanged() {
        if (phase != Phase.IDLE) {
            abandonConnection();
        }
        token = null;
        tokenUsername = null;
        self = null;
        selfName = null;
        deleted = false;
        if (terminal != OnlineStatus.UPDATE_REQUIRED) {
            terminal = null;
            bannedUntil = null;
        }
        backoffSeconds = 1;
        retryAt = now;
        if (terminal == null && status != OnlineStatus.OFF) {
            setStatus(OnlineStatus.CONNECTING);
        }
    }

    private void abandonConnection() {
        generation++;
        phase = Phase.IDLE;
        transport.close();
    }

    private void setStatus(OnlineStatus s) {
        if (s == status) {
            return;
        }
        status = s;
        for (Consumer<OnlineStatus> l : List.copyOf(statusListeners)) {
            try {
                l.accept(s);
            } catch (RuntimeException e) {
            }
        }
    }
}
