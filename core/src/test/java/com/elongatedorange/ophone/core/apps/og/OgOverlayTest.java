package com.elongatedorange.ophone.core.apps.og;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.elongatedorange.ophone.core.apps.og.OgOverlay.Item;
import com.elongatedorange.ophone.core.testing.RecordingCanvas;
import com.elongatedorange.ophone.protocol.Limits;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

class OgOverlayTest {
    @Test
    void whatIsEncodedComesBackTheSame() {
        List<Item> items = List.of(new Item("Hello \"there\" <b>", 0.25f, 0.5f, 1.5f, 0xFF8A1F),
                new Item("second", 1f, 0f, 2.2f, 0x000000), new Item("éè 🍊", 0.125f, 0.875f, 1f,
                        0xFFFFFF));
        assertEquals(items, OgOverlay.decode(OgOverlay.encode(items)));
    }

    @Test
    void theEncodedFormIsTheArrayTheServerExpects() {
        String json = OgOverlay.encode(List.of(new Item("hi", 0.25f, 0.75f, 1.5f, 0x00FF8A1F)));
        JsonArray array = JsonParser.parseString(json).getAsJsonArray();
        assertEquals(1, array.size());
        JsonObject o = array.get(0).getAsJsonObject();
        assertEquals(java.util.Set.of("t", "x", "y", "s", "c"), o.keySet());
        assertEquals("hi", o.get("t").getAsString());
        assertEquals(0.25, o.get("x").getAsDouble(), 1e-9);
        assertEquals(0.75, o.get("y").getAsDouble(), 1e-9);
        assertEquals(1.5, o.get("s").getAsDouble(), 1e-9);
        assertEquals("ff8a1f", o.get("c").getAsString());
    }

    @Test
    void nothingEncodesToAnEmptyArray() {
        assertEquals("[]", OgOverlay.encode(List.of()));
        assertEquals("[]", OgOverlay.encode(null));
        assertEquals(List.of(), OgOverlay.decode("[]"));
    }

    @Test
    void encodingKeepsWithinWhatTheServerAccepts() {
        List<Item> many = new ArrayList<>();
        for (int i = 0; i < 9; i++) {
            many.add(new Item("\"".repeat(200), -4f, 9f, 40f, 0xFF123456));
        }
        many.add(1, new Item("   ", 0.5f, 0.5f, 1f, 0));
        many.add(2, null);
        String json = OgOverlay.encode(many);
        assertTrue(json.length() <= Limits.OG_OVERLAY_MAX, "length " + json.length());
        List<Item> back = OgOverlay.decode(json);
        assertEquals(Limits.OG_OVERLAY_ITEMS_MAX, back.size());
        for (Item item : back) {
            assertEquals(new Item("\"".repeat(Limits.OG_OVERLAY_TEXT_MAX), 0f, 1f, 3f, 0x123456), item);
        }
    }

    @Test
    void controlCharactersAndEdgesOfTheTextAreCleaned() {
        List<Item> back = OgOverlay.decode(OgOverlay.encode(List.of(new Item("  a\nb\tc  ", 0.5f, 0.5f, 1f, 0))));
        assertEquals(List.of(new Item("a b c", 0.5f, 0.5f, 1f, 0)), back);
    }

    @Test
    void anythingMalformedDecodesToNothing() {
        String good = "{\"t\":\"a\",\"x\":0.5,\"y\":0.5,\"s\":1,\"c\":\"ffffff\"}";
        String[] bad = {null, "", "   ", "nonsense", "{", "{}", "\"text\"", "12", "null", "[1]", "[null]", "[[]]",
                "[" + good + ",7]", "[" + good,
                "[{\"x\":0.5,\"y\":0.5,\"s\":1,\"c\":\"ffffff\"}]",
                "[{\"t\":5,\"x\":0.5,\"y\":0.5,\"s\":1,\"c\":\"ffffff\"}]",
                "[{\"t\":\"a\",\"x\":\"left\",\"y\":0.5,\"s\":1,\"c\":\"ffffff\"}]",
                "[{\"t\":\"a\",\"x\":0.5,\"y\":{},\"s\":1,\"c\":\"ffffff\"}]",
                "[{\"t\":\"a\",\"x\":0.5,\"y\":0.5,\"c\":\"ffffff\"}]",
                "[{\"t\":\"a\",\"x\":0.5,\"y\":0.5,\"s\":1,\"c\":\"fff\"}]",
                "[{\"t\":\"a\",\"x\":0.5,\"y\":0.5,\"s\":1,\"c\":\"gggggg\"}]",
                "[{\"t\":\"a\",\"x\":0.5,\"y\":0.5,\"s\":1,\"c\":16777215}]",
                "[{\"t\":\"a\",\"x\":0.5,\"y\":0.5,\"s\":1}]",
                "[{\"t\":\"" + "a".repeat(Limits.OG_OVERLAY_TEXT_MAX + 1)
                        + "\",\"x\":0.5,\"y\":0.5,\"s\":1,\"c\":\"ffffff\"}]",
                "[" + (good + ",").repeat(Limits.OG_OVERLAY_ITEMS_MAX) + good + "]",
                "[" + " ".repeat(Limits.OG_OVERLAY_MAX) + "]"};
        for (String json : bad) {
            assertEquals(List.of(), OgOverlay.decode(json), String.valueOf(json));
        }
        assertEquals(1, OgOverlay.decode("[" + good + "]").size());
    }

    @Test
    void valuesOutOfRangeAreClampedWhenDecoding() {
        List<Item> back = OgOverlay.decode(
                "[{\"t\":\"a\",\"x\":-3,\"y\":1e9,\"s\":0.01,\"c\":\"FF8A1F\"},"
                        + "{\"t\":\"b\",\"x\":0.5,\"y\":0.5,\"s\":77,\"c\":\"000000\"}]");
        assertEquals(List.of(new Item("a", 0f, 1f, 0.5f, 0xFF8A1F), new Item("b", 0.5f, 0.5f, 3f, 0x000000)), back);
    }

    @Test
    void itemsAreDrawnCentredWithAShadowBehind() {
        RecordingCanvas c = new RecordingCanvas();
        OgOverlay.draw(c, List.of(new Item("hey", 0.5f, 0.25f, 2f, 0xFF8A1F)), 10f, 20f, 360f, 640f);
        assertEquals(List.of(
                "pushClip(10.0, 20.0, 360.0, 640.0)",
                "text(hey, 191.5, 162.3, 32.0, SEMIBOLD, " + 0xB3000000 + ", CENTER)",
                "text(hey, 190.0, 160.8, 32.0, SEMIBOLD, " + 0xFFFF8A1F + ", CENTER)",
                "popClip()"), c.calls());
    }

    @Test
    void receivedTextLosesControlFormatAndDirectionCharacters() {
        String json = "[{\"t\":\"  a\\u202Eb\\u0007c\\u200B\\u2066d\\u2028e  \",\"x\":0.5,\"y\":0.5,\"s\":1,\"c\":\"ffffff\"},"
                + "{\"t\":\"\\u202E\\u200F\",\"x\":0.5,\"y\":0.5,\"s\":1,\"c\":\"ffffff\"},"
                + "{\"t\":\"ok\",\"x\":0.5,\"y\":0.5,\"s\":1,\"c\":\"000000\"}]";
        assertEquals(List.of(new Item("ab cd e", 0.5f, 0.5f, 1f, 0xFFFFFF), new Item("ok", 0.5f, 0.5f, 1f, 0)),
                OgOverlay.decode(json));
    }

    @Test
    void textIsKeptInsideTheMediaItIsDrawnOver() {
        RecordingCanvas c = new RecordingCanvas();
        OgOverlay.draw(c, List.of(new Item("w".repeat(60), 0.95f, 0.99f, 3f, 0xFFFFFF)), 45f, 92f, 270f, 480f);
        assertEquals("pushClip(45.0, 92.0, 270.0, 480.0)", c.calls().getFirst());
        assertEquals("popClip()", c.calls().getLast());
        assertEquals(4, c.calls().size());
    }

    @Test
    void textScalesWithTheAreaItIsDrawnIn() {
        RecordingCanvas c = new RecordingCanvas();
        OgOverlay.draw(c, List.of(new Item("hey", 0f, 1f, 1f, 0xFFFFFF)), 0f, 0f, 90f, 160f);
        assertEquals("text(hey, 0.0, 157.6, 4.0, SEMIBOLD, -1, CENTER)", c.calls().get(2));
    }

    @Test
    void drawingNothingDrawsNothing() {
        RecordingCanvas c = new RecordingCanvas();
        OgOverlay.draw(c, List.of(), 0f, 0f, 360f, 640f);
        OgOverlay.draw(c, null, 0f, 0f, 360f, 640f);
        assertEquals(List.of(), c.calls());
    }

    @Test
    void theOfferedSizesAndColoursAreTheOnesTheEditorShows() {
        assertEquals(List.of(1f, 1.5f, 2.2f), OgOverlay.SIZES);
        assertEquals(List.of(0xFFFFFF, 0x000000, 0xFF8A1F, 0xFFD60A, 0xFF3B30, 0x0A84FF), OgOverlay.COLOURS);
    }
}
