package com.elongatedorange.ophone.core.call;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.elongatedorange.ophone.core.call.Calls.Phase;
import com.elongatedorange.ophone.core.call.FakeMediaEngine.FakeLink;
import com.elongatedorange.ophone.core.online.OnlineHarness;
import com.elongatedorange.ophone.protocol.C2S;
import com.elongatedorange.ophone.protocol.ContactState;
import com.elongatedorange.ophone.protocol.EndReason;
import com.elongatedorange.ophone.protocol.S2C;
import java.nio.ByteBuffer;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class CallVideoSinkTest {
    private static final UUID ME = OnlineHarness.ME;
    private static final UUID BOB = UUID.fromString("00000000-0000-0000-0000-0000000000b0");
    private static final UUID AMY = UUID.fromString("00000000-0000-0000-0000-000000000001");

    @TempDir Path dir;
    private OnlineHarness h;
    private FakeMediaEngine engine;
    private Calls calls;
    private final List<String> events = new ArrayList<>();

    private final VideoSink sink = new VideoSink() {
        @Override
        public void frame(UUID peer, ByteBuffer rgba, int width, int height) {
            events.add("frame " + name(peer) + " " + width + "x" + height + " " + rgba.remaining());
        }

        @Override
        public void gone(UUID peer) {
            events.add("gone " + name(peer));
        }

        @Override
        public void clear() {
            events.add("clear");
        }
    };

    private static String name(UUID u) {
        return u.equals(BOB) ? "BOB" : u.equals(AMY) ? "AMY" : u.toString();
    }

    @BeforeEach
    void setUp() {
        h = new OnlineHarness(dir);
        engine = new FakeMediaEngine();
        h.engine = engine;
        calls = h.online.calls();
        calls.setVideoSink(sink);
        h.login();
        h.receive(new S2C.Contacts(List.of(new S2C.Contact(BOB, "Bob", ContactState.FRIEND),
                new S2C.Contact(AMY, "Amy", ContactState.FRIEND))));
    }

    private static S2C.CallMember m(UUID u, String name) {
        return new S2C.CallMember(u, name, true, true, true);
    }

    private void state(List<S2C.CallMember> members) {
        h.receive(new S2C.CallState("c1", true, members, List.of(), 1_000L, 3600));
    }

    private void groupCall() {
        assertTrue(calls.start(List.of(BOB, AMY), true));
        h.receive(new S2C.CallStarted(h.sent(C2S.CallStart.class).getLast().id(), "c1"));
        h.receive(new S2C.CallRelay("c1", List.of("turn:relay.example:3478"), "user", "secret", 3900));
        state(List.of(m(ME, "Me"), m(BOB, "Bob"), m(AMY, "Amy")));
        engine.link(BOB).state(PeerLink.State.CONNECTED);
        engine.link(AMY).state(PeerLink.State.CONNECTED);
        assertEquals(Phase.ACTIVE, calls.phase());
        events.clear();
    }

    private static void send(FakeLink link, int width, int height) {
        link.listener.videoFrame(ByteBuffer.allocateDirect(width * height * 4), width, height);
    }

    @Test
    void framesAreForwardedWithThePeerOfTheirLink() {
        groupCall();
        send(engine.link(BOB), 4, 2);
        send(engine.link(AMY), 2, 6);
        assertEquals(List.of("frame BOB 4x2 32", "frame AMY 2x6 48"), events);
    }

    @Test
    void aPeerLeavingIsGoneAndTheirOldLinkForwardsNothing() {
        groupCall();
        FakeLink amy = engine.link(AMY);
        state(List.of(m(ME, "Me"), m(BOB, "Bob")));
        assertEquals(List.of("gone AMY"), events);
        events.clear();
        send(amy, 4, 2);
        assertEquals(List.of(), events, "a stale link's frame is dropped");
        send(engine.link(BOB), 4, 2);
        assertEquals(List.of("frame BOB 4x2 32"), events);
    }

    @Test
    void aPausedCameraDropsThePictureAndItsFramesUntilItResumes() {
        groupCall();
        send(engine.link(BOB), 4, 2);
        state(List.of(m(ME, "Me"), new S2C.CallMember(BOB, "Bob", true, false, true), m(AMY, "Amy")));
        assertEquals(List.of("frame BOB 4x2 32", "gone BOB"), events, "the pre-pause frame is dropped");
        events.clear();
        send(engine.link(BOB), 4, 2);
        assertEquals(List.of(), events, "a frame while paused is not shown");
        state(List.of(m(ME, "Me"), new S2C.CallMember(BOB, "Bob", true, false, true), m(AMY, "Amy")));
        assertEquals(List.of(), events, "gone only once");
        state(List.of(m(ME, "Me"), m(BOB, "Bob"), m(AMY, "Amy")));
        send(engine.link(BOB), 2, 2);
        assertEquals(List.of("frame BOB 2x2 16"), events, "resumed: new frames only");
    }

    @Test
    void aDetachedPeersPictureIsDropped() {
        groupCall();
        state(List.of(m(ME, "Me"), new S2C.CallMember(BOB, "Bob", true, true, false), m(AMY, "Amy")));
        assertEquals(List.of("gone BOB"), events);
        events.clear();
        send(engine.link(BOB), 4, 2);
        assertEquals(List.of(), events);
    }

    @Test
    void aLinkGivenUpIsGone() {
        groupCall();
        FakeLink amy = engine.link(AMY);
        amy.state(PeerLink.State.FAILED);
        h.tick(1);
        assertTrue(events.contains("gone AMY"), events.toString());
        events.clear();
        send(amy, 4, 2);
        assertEquals(List.of(), events);
    }

    @Test
    void theCallEndingClearsEverythingAndLaterFramesAreDropped() {
        groupCall();
        FakeLink bob = engine.link(BOB);
        calls.hangUp();
        assertTrue(events.contains("clear"), events.toString());
        events.clear();
        send(bob, 4, 2);
        assertEquals(List.of(), events);
    }

    @Test
    void theServerEndingTheCallClears() {
        groupCall();
        h.receive(new S2C.CallEnded("c1", EndReason.EVERYONE_LEFT));
        assertTrue(events.contains("clear"), events.toString());
    }

    @Test
    void aSinkThatThrowsDoesNotEndTheCall() {
        calls.setVideoSink(new VideoSink() {
            @Override public void frame(UUID peer, ByteBuffer rgba, int width, int height) {
                throw new IllegalStateException("sink");
            }

            @Override public void gone(UUID peer) { throw new IllegalStateException("sink"); }

            @Override public void clear() { throw new IllegalStateException("sink"); }
        });
        groupCall();
        send(engine.link(BOB), 4, 2);
        assertEquals(Phase.ACTIVE, calls.phase());
        state(List.of(m(ME, "Me"), m(BOB, "Bob")));
        assertEquals(Phase.ACTIVE, calls.phase());
        calls.hangUp();
        assertEquals(Phase.ENDED, calls.phase());
    }

    @Test
    void withoutASinkFramesAreIgnored() {
        calls.setVideoSink(null);
        groupCall();
        send(engine.link(BOB), 4, 2);
        assertEquals(Phase.ACTIVE, calls.phase());
    }
}
