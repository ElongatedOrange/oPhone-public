package com.elongatedorange.ophone.core.online;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.elongatedorange.ophone.protocol.C2S;
import com.elongatedorange.ophone.protocol.Codec;
import com.elongatedorange.ophone.protocol.ProtocolVersion;
import com.elongatedorange.ophone.protocol.S2C;
import java.net.URI;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.Executor;
import java.util.function.Consumer;
import org.junit.jupiter.api.Test;

class OnlineClientTest {
    private static final URI URI_ = URI.create("ws://localhost:8787/ws");
    private static final UUID ME = UUID.fromString("00000000-0000-0000-0000-000000000001");
    private static final OnlineGate ALLOWED = OnlineGate.evaluate(true, true, true, false, true);
    private static final String SID = "0123456789abcdef0123456789abcdef01234567";
    private static final OnlineGate NO_CONSENT = OnlineGate.evaluate(true, true, true, false, false);

    private final FakeTransport t = new FakeTransport();
    private final FakeProver prover = new FakeProver();
    private OnlineGate gate = ALLOWED;
    private final List<OnlineStatus> statuses = new ArrayList<>();
    private final List<S2C> messages = new ArrayList<>();

    private OnlineClient client(Executor executor) {
        OnlineClient c = new OnlineClient(t, prover, URI_, "0.2.0", executor, () -> gate);
        c.onStatus(statuses::add);
        c.onMessage(messages::add);
        return c;
    }

    private OnlineClient client() {
        return client(Runnable::run);
    }

    private static void ticks(OnlineClient c, int n) {
        for (int i = 0; i < n; i++) {
            c.tick();
        }
    }

    private void login(OnlineClient c, String token) {
        c.tick();
        t.open();
        t.receive(new S2C.Welcome(ME, "Steve", token));
    }

    @Test
    void doesNothingWhileGateDisallows() {
        gate = NO_CONSENT;
        OnlineClient c = client();
        ticks(c, 2000);
        assertEquals(0, t.connects);
        assertEquals(OnlineStatus.OFF, c.status());
        assertTrue(t.sent.isEmpty());
    }

    @Test
    void helloThenChallengeThenAuthThenOnline() {
        OnlineClient c = client();
        c.tick();
        assertEquals(1, t.connects);
        assertEquals(URI_, t.lastUri);
        assertEquals(OnlineStatus.CONNECTING, c.status());

        t.open();
        assertEquals(new C2S.Hello(ProtocolVersion.CURRENT, "0.2.0", "Steve", null), t.lastSent());

        t.receive(new S2C.Challenge(SID));
        assertEquals(List.of(SID), prover.serverIds);
        assertEquals(1, t.sent.size());

        prover.complete(true);
        assertEquals(new C2S.Auth(), t.lastSent());
        assertEquals(OnlineStatus.CONNECTING, c.status());

        t.receive(new S2C.Welcome(ME, "Steve", "tok"));
        assertEquals(OnlineStatus.ONLINE, c.status());
        assertEquals(Optional.of(ME), c.self());
        assertEquals(List.of(OnlineStatus.CONNECTING, OnlineStatus.ONLINE), statuses);
        assertTrue(messages.isEmpty());
    }

    @Test
    void tokenIsReusedOnReconnect() {
        OnlineClient c = client();
        login(c, "tok1");
        t.drop();
        assertEquals(OnlineStatus.CONNECTING, c.status());
        ticks(c, 20);
        assertEquals(2, t.connects);
        t.open();
        assertEquals(new C2S.Hello(ProtocolVersion.CURRENT, "0.2.0", "Steve", "tok1"), t.lastSent());
    }

    @Test
    void usernameChangeAbandonsTheConnectionAndForgetsTheToken() {
        OnlineClient c = client();
        login(c, "tok1");
        assertEquals(Optional.of(ME), c.self());
        int closes = t.closes;

        prover.name = "Alex";
        c.tick();
        assertTrue(t.closes > closes);
        assertEquals(OnlineStatus.CONNECTING, c.status());
        assertEquals(Optional.empty(), c.self());
        assertFalse(c.send(new C2S.Ack("x")));

        ticks(c, 20);
        assertEquals(2, t.connects);
        t.open();
        assertEquals(new C2S.Hello(ProtocolVersion.CURRENT, "0.2.0", "Alex", null), t.lastSent());

        t.receive(new S2C.Welcome(UUID.randomUUID(), "Alex", "tok2"));
        prover.name = "Steve";
        ticks(c, 20);
        t.open();
        assertEquals(new C2S.Hello(ProtocolVersion.CURRENT, "0.2.0", "Steve", null), t.lastSent());
    }

    @Test
    void usernameChangeLeavesReplacedOrBannedOfTheOldAccount() {
        OnlineClient c = client();
        login(c, "tok1");
        t.receive(new S2C.Closing(S2C.Closing.Reason.BANNED));
        assertEquals(OnlineStatus.BANNED, c.status());
        prover.name = "Alex";
        ticks(c, 2);
        assertEquals(2, t.connects);
    }

    @Test
    void proverFailureGivesNotVerified() {
        OnlineClient c = client();
        c.tick();
        t.open();
        t.receive(new S2C.Challenge(SID));
        prover.complete(false);
        assertEquals(OnlineStatus.NOT_VERIFIED, c.status());
        assertEquals(1, t.closes);
        assertFalse(t.sent.stream().anyMatch(s -> s.contains("\"auth\"")));
        ticks(c, 1199);
        assertEquals(1, t.connects);
        c.tick();
        assertEquals(2, t.connects);
    }

    @Test
    void challengeThatLooksLikeAMinecraftLoginHashIsRefused() {
        assertChallengeRefused("1123456789abcdef0123456789abcdef01234567");
        assertChallengeRefused("-123456789abcdef0123456789abcdef01234567");
    }

    @Test
    void shortOrUppercaseChallengeIsRefused() {
        assertChallengeRefused("abc");
        assertChallengeRefused(SID.toUpperCase(java.util.Locale.ROOT));
        assertChallengeRefused(SID + "0");
    }

    private void assertChallengeRefused(String serverId) {
        FakeTransport transport = new FakeTransport();
        FakeProver p = new FakeProver();
        OnlineClient c = new OnlineClient(transport, p, URI_, "0.2.0", Runnable::run, () -> gate);
        c.tick();
        transport.open();
        transport.receive(new S2C.Challenge(serverId));
        assertTrue(p.serverIds.isEmpty(), serverId);
        assertEquals(1, transport.sent.size(), serverId);
        assertEquals(OnlineStatus.NOT_VERIFIED, c.status(), serverId);
        assertEquals(1, transport.closes, serverId);
        ticks(c, 1199);
        assertEquals(1, transport.connects, serverId);
        c.tick();
        assertEquals(2, transport.connects, serverId);
    }

    @Test
    void proverThatNeverAnswersTimesOutAfter30Seconds() {
        OnlineClient c = client();
        c.tick();
        t.open();
        t.receive(new S2C.Challenge(SID));
        ticks(c, 599);
        assertEquals(OnlineStatus.CONNECTING, c.status());
        c.tick();
        assertEquals(OnlineStatus.NOT_VERIFIED, c.status());
        assertEquals(1, t.closes);
        prover.complete(true);
        assertFalse(t.sent.stream().anyMatch(s -> s.contains("\"auth\"")));
    }

    @Test
    void authFailedNotVerifiedRetriesAtTheCap() {
        OnlineClient c = client();
        c.tick();
        t.open();
        t.receive(new S2C.Challenge(SID));
        prover.complete(true);
        t.receive(new S2C.AuthFailed(S2C.AuthFailed.Reason.NOT_VERIFIED));
        assertEquals(OnlineStatus.NOT_VERIFIED, c.status());
        t.drop();
        ticks(c, 1199);
        assertEquals(1, t.connects);
        c.tick();
        assertEquals(2, t.connects);
    }

    @Test
    void backoffIs1_2_4UpTo60Seconds() {
        t.refuse = true;
        OnlineClient c = client();
        List<Integer> at = new ArrayList<>();
        for (int i = 0; i < 6000; i++) {
            int before = t.connects;
            c.tick();
            if (t.connects > before) {
                at.add(i);
            }
        }
        assertEquals(List.of(0, 20, 60, 140, 300, 620, 1260, 2460, 3660, 4860), at);
        for (int i = 1; i < at.size(); i++) {
            assertTrue(at.get(i) - at.get(i - 1) <= 1200);
        }
        assertEquals(OnlineStatus.CONNECTING, c.status());
    }

    @Test
    void backoffResetsAfterWelcome() {
        t.refuse = true;
        OnlineClient c = client();
        ticks(c, 141);
        assertEquals(4, t.connects);
        t.refuse = false;
        ticks(c, 160);
        assertEquals(5, t.connects);
        t.open();
        t.receive(new S2C.Welcome(ME, "Steve", "tok"));
        assertEquals(OnlineStatus.ONLINE, c.status());
        t.drop();
        ticks(c, 19);
        assertEquals(5, t.connects);
        c.tick();
        assertEquals(6, t.connects);
    }

    @Test
    void updateRequiredIsTerminal() {
        OnlineClient c = client();
        c.tick();
        t.open();
        t.receive(new S2C.UpdateRequired("0.3.0"));
        assertEquals(OnlineStatus.UPDATE_REQUIRED, c.status());
        assertEquals(1, t.closes);
        t.drop();
        ticks(c, 5000);
        assertEquals(1, t.connects);
        assertEquals(OnlineStatus.UPDATE_REQUIRED, c.status());

        c.reconnectNow();
        c.tick();
        assertEquals(2, t.connects);
        assertEquals(OnlineStatus.CONNECTING, c.status());
    }

    @Test
    void replacedDoesNotReconnectUntilAsked() {
        OnlineClient c = client();
        login(c, "tok");
        t.receive(new S2C.Closing(S2C.Closing.Reason.REPLACED));
        assertEquals(OnlineStatus.REPLACED, c.status());
        assertEquals(1, t.closes);
        ticks(c, 5000);
        assertEquals(1, t.connects);

        c.reconnectNow();
        c.tick();
        assertEquals(2, t.connects);
        t.open();
        assertEquals(new C2S.Hello(ProtocolVersion.CURRENT, "0.2.0", "Steve", "tok"), t.lastSent());
    }

    @Test
    void aTimedBanIsKnownAndTheClientSignsInAgainOnceItIsOver() {
        long[] wall = {1_000_000};
        OnlineClient c = client();
        c.wallClock(() -> wall[0]);
        c.tick();
        t.open();
        t.receive(new S2C.AuthFailed(S2C.AuthFailed.Reason.BANNED, 1_060_000L));
        assertEquals(OnlineStatus.BANNED, c.status());
        assertEquals(1_060_000L, c.bannedUntil());
        wall[0] = 1_060_000 + OnlineClient.AFTER_BAN_MILLIS - 1;
        ticks(c, 100);
        assertEquals(1, t.connects, "not before the ban is over");

        wall[0]++;
        ticks(c, 2);
        assertEquals(2, t.connects);
        assertEquals(null, c.bannedUntil());

        login(c, "tok");
        t.receive(new S2C.Closing(S2C.Closing.Reason.BANNED));
        assertEquals(OnlineStatus.BANNED, c.status());
        assertEquals(null, c.bannedUntil());
        wall[0] = Long.MAX_VALUE / 2;
        ticks(c, 100);
        assertEquals(2, t.connects);
    }

    @Test
    void bannedIsTerminal() {
        OnlineClient c = client();
        c.tick();
        t.open();
        t.receive(new S2C.AuthFailed(S2C.AuthFailed.Reason.BANNED));
        assertEquals(OnlineStatus.BANNED, c.status());
        ticks(c, 5000);
        assertEquals(1, t.connects);

        c.reconnectNow();
        login(c, "tok");
        t.receive(new S2C.Closing(S2C.Closing.Reason.BANNED));
        assertEquals(OnlineStatus.BANNED, c.status());
        ticks(c, 5000);
        assertEquals(2, t.connects);
    }

    @Test
    void deletedStaysOffUntilTheGateChangesAndForgetsTheToken() {
        OnlineClient c = client();
        login(c, "tok");
        t.receive(new S2C.Closing(S2C.Closing.Reason.DELETED));
        assertEquals(OnlineStatus.OFF, c.status());
        assertEquals(Optional.empty(), c.self());
        ticks(c, 5000);
        assertEquals(1, t.connects);

        gate = NO_CONSENT;
        c.tick();
        gate = ALLOWED;
        c.tick();
        assertEquals(2, t.connects);
        t.open();
        assertEquals(new C2S.Hello(ProtocolVersion.CURRENT, "0.2.0", "Steve", null), t.lastSent());
    }

    @Test
    void sendWhileOfflineReturnsFalse() {
        OnlineClient c = client();
        assertFalse(c.send(new C2S.Ack("m1")));
        c.tick();
        t.open();
        assertFalse(c.send(new C2S.Ack("m1")));
        int before = t.sent.size();
        t.receive(new S2C.Welcome(ME, "Steve", "tok"));
        assertTrue(c.send(new C2S.Ack("m1")));
        assertEquals(before + 1, t.sent.size());
        assertEquals(new C2S.Ack("m1"), t.lastSent());
    }

    @Test
    void nextIdIncreases() {
        OnlineClient c = client();
        int a = c.nextId();
        int b = c.nextId();
        assertTrue(a > 0);
        assertEquals(a + 1, b);
    }

    @Test
    void garbageFrameIsIgnored() {
        OnlineClient c = client();
        login(c, "tok");
        t.receiveRaw("{not json");
        t.receiveRaw("{\"t\":\"no_such_type\"}");
        t.receiveRaw("{\"t\":\"ok\"}");
        assertEquals(OnlineStatus.ONLINE, c.status());
        assertEquals(3, c.droppedFrames());
        assertTrue(messages.isEmpty());

        t.receive(new S2C.Ok(7));
        assertEquals(List.of(new S2C.Ok(7)), messages);
    }

    @Test
    void listenersRunOnClientThreadExecutor() throws InterruptedException {
        QueueExecutor exec = new QueueExecutor();
        OnlineClient c = client(exec);
        c.tick();
        List<Boolean> onClientThread = new ArrayList<>();
        c.onStatus(s -> onClientThread.add(exec.running));
        c.onMessage(m -> onClientThread.add(exec.running));

        Thread io = new Thread(() -> {
            t.open();
            t.receive(new S2C.Welcome(ME, "Steve", "tok"));
            t.receive(new S2C.Ok(1));
        });
        io.start();
        io.join();
        assertTrue(t.sent.isEmpty(), "transport callbacks must not touch state off the client thread");
        assertEquals(OnlineStatus.CONNECTING, c.status());

        exec.drain();
        assertEquals(OnlineStatus.ONLINE, c.status());
        assertEquals(List.of(new S2C.Ok(1)), messages);
        assertFalse(onClientThread.isEmpty());
        assertTrue(onClientThread.stream().allMatch(b -> b));
    }

    @Test
    void gateTurningOffClosesTheConnection() {
        OnlineClient c = client();
        login(c, "tok");
        gate = NO_CONSENT;
        c.tick();
        assertEquals(1, t.closes);
        assertEquals(OnlineStatus.OFF, c.status());
        assertFalse(c.send(new C2S.Ack("m1")));
        ticks(c, 2000);
        assertEquals(1, t.connects);

        gate = ALLOWED;
        c.tick();
        assertEquals(2, t.connects);
    }

    @Test
    void callbacksFromAStaleConnectionAreIgnored() {
        OnlineClient c = client();
        c.tick();
        Transport.Listener first = t.current();
        gate = NO_CONSENT;
        c.tick();
        gate = ALLOWED;
        c.tick();
        assertEquals(2, t.connects);

        first.onOpen();
        first.onText(Codec.encode(new S2C.Welcome(ME, "Steve", "tok")));
        first.onClosed();
        assertTrue(t.sent.isEmpty());
        assertEquals(OnlineStatus.CONNECTING, c.status());

        ticks(c, 100);
        assertEquals(2, t.connects);
    }

    @Test
    void gateFlippingWhileProveIsPendingSendsNoAuth() {
        OnlineClient c = client();
        c.tick();
        t.open();
        t.receive(new S2C.Challenge(SID));
        gate = NO_CONSENT;
        prover.complete(true);
        assertFalse(t.sent.stream().anyMatch(s -> s.contains("\"auth\"")));
        assertTrue(t.closes >= 1);
    }

    @Test
    void gateFlippingBeforeOpenSendsNoHelloAndSendIsRefused() {
        OnlineClient c = client();
        c.tick();
        gate = NO_CONSENT;
        t.open();
        assertTrue(t.sent.isEmpty());

        gate = ALLOWED;
        ticks(c, 2);
        login(c, "tok");
        int before = t.sent.size();
        gate = NO_CONSENT;
        assertFalse(c.send(new C2S.Ack("m1")));
        assertEquals(before, t.sent.size());
    }

    @Test
    void throwingListenerDoesNotBreakReplacedHandling() {
        OnlineClient c = new OnlineClient(t, prover, URI_, "0.2.0", Runnable::run, () -> gate);
        c.onMessage(m -> { throw new IllegalStateException("boom"); });
        c.onMessage(messages::add);
        c.onStatus(s -> { throw new IllegalStateException("boom"); });
        c.onStatus(statuses::add);
        login(c, "tok");
        assertEquals(OnlineStatus.ONLINE, c.status());
        t.receive(new S2C.Closing(S2C.Closing.Reason.REPLACED));
        assertEquals(OnlineStatus.REPLACED, c.status());
        assertEquals(1, t.closes);
        assertEquals(List.of(new S2C.Closing(S2C.Closing.Reason.REPLACED)), messages);
        assertEquals(List.of(OnlineStatus.CONNECTING, OnlineStatus.ONLINE, OnlineStatus.REPLACED), statuses);
    }

    @Test
    void throwingProverCountsAsFailed() {
        SessionProver throwing = new SessionProver() {
            @Override
            public String username() {
                return "Steve";
            }

            @Override
            public void prove(String serverId, Consumer<Boolean> done) {
                throw new IllegalStateException("session service broke");
            }
        };
        OnlineClient c = new OnlineClient(t, throwing, URI_, "0.2.0", Runnable::run, () -> gate);
        c.tick();
        t.open();
        t.receive(new S2C.Challenge(SID));
        assertEquals(OnlineStatus.NOT_VERIFIED, c.status());
        assertEquals(1, t.closes);
    }

    private static final class FakeProver implements SessionProver {
        final List<String> serverIds = new ArrayList<>();
        private Consumer<Boolean> pending;

        String name = "Steve";

        @Override
        public String username() {
            return name;
        }

        @Override
        public void prove(String serverId, Consumer<Boolean> done) {
            serverIds.add(serverId);
            pending = done;
        }

        void complete(boolean ok) {
            pending.accept(ok);
        }
    }

    private static final class QueueExecutor implements Executor {
        private final ArrayDeque<Runnable> queue = new ArrayDeque<>();
        boolean running;

        @Override
        public synchronized void execute(Runnable r) {
            queue.add(r);
        }

        void drain() {
            while (true) {
                Runnable r;
                synchronized (this) {
                    r = queue.poll();
                }
                if (r == null) {
                    return;
                }
                running = true;
                try {
                    r.run();
                } finally {
                    running = false;
                }
            }
        }
    }
}
