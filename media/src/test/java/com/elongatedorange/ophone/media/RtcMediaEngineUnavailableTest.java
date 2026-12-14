package com.elongatedorange.ophone.media;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.elongatedorange.ophone.core.call.PeerLink;
import com.elongatedorange.ophone.core.call.RelayConfig;
import com.elongatedorange.ophone.core.call.VideoPreset;
import com.elongatedorange.ophone.protocol.SignalKind;
import java.nio.ByteBuffer;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

class RtcMediaEngineUnavailableTest {
    @AfterEach
    void clear() {
        System.clearProperty(RtcMediaEngine.FORCE_UNAVAILABLE);
    }

    @Test
    void forcedLoadFailureMakesEveryMethodASafeNoOp() throws Exception {
        System.setProperty(RtcMediaEngine.FORCE_UNAVAILABLE, "true");
        try (RtcMediaEngine engine = new RtcMediaEngine(Runnable::run)) {
            assertFalse(engine.available());
            assertEquals("disabled", engine.failureReason());
            assertEquals(List.of(), engine.microphones());
            assertEquals(List.of(), engine.speakers());
            engine.selectMicrophone("x");
            engine.selectMicrophone(null);
            engine.selectSpeaker("y");
            engine.setVolume(0.5f);
            engine.setMicMuted(true);
            engine.setCamera(VideoPreset.LOW);
            engine.pushFrame(ByteBuffer.allocate(16), 2, 2);

            Recorder r = new Recorder();
            PeerLink link = engine.open(UUID.randomUUID(), new RelayConfig(List.of("turn:x:3478"), "u", "c"),
                    true, true, r);
            assertTrue(Recorder.await(() -> r.states.contains(PeerLink.State.FAILED), 2_000), "" + r.states);
            link.remoteDescription(SignalKind.OFFER, "v=0\r\n");
            link.remoteCandidate("candidate:1 1 udp 1 0.0.0.0 1 typ relay");
            link.close();
            assertTrue(r.descriptions.isEmpty() && r.candidates.isEmpty());
            assertFalse(engine.mediaOpen());
        }
    }
}
