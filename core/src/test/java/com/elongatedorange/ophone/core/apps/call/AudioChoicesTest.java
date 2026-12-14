package com.elongatedorange.ophone.core.apps.call;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

import com.elongatedorange.ophone.core.call.AudioDevice;
import com.elongatedorange.ophone.core.call.FakeMediaEngine;
import com.elongatedorange.ophone.core.data.Settings;
import java.util.List;
import org.junit.jupiter.api.Test;

class AudioChoicesTest {
    private final AudioChoices choices = new AudioChoices();
    private final FakeMediaEngine engine = new FakeMediaEngine();
    private final Settings stored = Settings.defaults().withMicrophone("mic-2").withSpeaker("spk-1")
            .withCallVolume(0.4f);

    @Test void appliesTheStoredChoicesOnceTheEngineIsAvailable() {
        engine.microphoneList = List.of(new AudioDevice("mic-1", "Desk"), new AudioDevice("mic-2", "Headset"));
        choices.tick(null, stored);
        engine.available = false;
        choices.tick(engine, stored);
        assertEquals(0, engine.count("selectMicrophone"), "not while it is still loading");
        engine.available = true;
        choices.tick(engine, stored);
        assertEquals("mic-2", engine.selectedMicrophone);
        assertEquals("spk-1", engine.selectedSpeaker);
        assertEquals(0.4f, engine.volume, 0.0001f);
        choices.tick(engine, stored);
        assertEquals(1, engine.count("selectMicrophone"), "once per engine");
        assertEquals(1, engine.count("setVolume"));
    }

    @Test void aStoredDeviceTheEngineDoesNotListIsAppliedAsTheDefault() {
        choices.tick(engine, stored.withSpeaker("unplugged"));
        assertNull(engine.selectedMicrophone, "mic-2 is not listed");
        assertEquals(1, engine.count("selectMicrophone"));
        assertNull(engine.selectedSpeaker);
    }

    @Test void anEngineThatListsNothingGetsTheStoredIdAsItIs() {
        engine.microphoneList = List.of();
        engine.speakerList = List.of();
        choices.tick(engine, stored);
        assertEquals("mic-2", engine.selectedMicrophone);
        assertEquals("spk-1", engine.selectedSpeaker);
    }

    @Test void aNewEngineGetsThemAgain() {
        choices.tick(engine, stored);
        FakeMediaEngine next = new FakeMediaEngine();
        choices.tick(next, Settings.defaults());
        assertNull(next.selectedMicrophone);
        assertEquals(1, next.count("selectMicrophone"));
        assertEquals(1f, next.volume, 0.0001f);
    }

    @Test void aThrowingEngineIsTriedOnceAndNeverThrows() {
        engine.throwFrom.add("selectMicrophone");
        assertDoesNotThrow(() -> choices.tick(engine, stored));
        assertDoesNotThrow(() -> choices.tick(engine, stored));
        assertEquals(1, engine.count("selectMicrophone"));
    }
}
