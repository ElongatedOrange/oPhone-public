package com.elongatedorange.ophone.core.apps.og;

import com.elongatedorange.ophone.core.ui.Align;
import com.elongatedorange.ophone.core.ui.Canvas;
import com.elongatedorange.ophone.core.ui.FontWeight;
import com.elongatedorange.ophone.protocol.Limits;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.google.gson.JsonPrimitive;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.regex.Pattern;

public final class OgOverlay {
    public record Item(String text, float x, float y, float size, int rgb) {}

    public static final List<Float> SIZES = List.of(1f, 1.5f, 2.2f);
    public static final List<Integer> COLOURS = List.of(0xFFFFFF, 0x000000, 0xFF8A1F, 0xFFD60A, 0xFF3B30, 0x0A84FF);
    public static final float SIZE_MIN = 0.5f, SIZE_MAX = 3f;

    static final float BASE_TEXT = 16f, BASE_WIDTH = 360f;
    static final int SHADOW = 0xB3000000;

    private static final float SHADOW_SHIFT = 0.046875f, TEXT_RISE = 0.6f;
    private static final Pattern COLOUR = Pattern.compile("[0-9a-fA-F]{6}");
    private static final double PRECISION = 1000.0;

    private OgOverlay() {
    }

    public static String encode(List<Item> items) {
        JsonArray array = new JsonArray();
        if (items != null) {
            for (Item item : items) {
                if (array.size() >= Limits.OG_OVERLAY_ITEMS_MAX) {
                    break;
                }
                String text = item == null ? "" : cleaned(item.text());
                if (text.isEmpty()) {
                    continue;
                }
                JsonObject o = new JsonObject();
                o.addProperty("t", text);
                o.addProperty("x", rounded(clamp(item.x(), 0f, 1f)));
                o.addProperty("y", rounded(clamp(item.y(), 0f, 1f)));
                o.addProperty("s", rounded(clamp(item.size(), SIZE_MIN, SIZE_MAX)));
                o.addProperty("c", String.format(Locale.ROOT, "%06x", item.rgb() & 0xFFFFFF));
                array.add(o);
            }
        }
        return array.toString();
    }

    public static List<Item> decode(String json) {
        if (json == null || json.length() > Limits.OG_OVERLAY_MAX) {
            return List.of();
        }
        try {
            if (!(JsonParser.parseString(json) instanceof JsonArray array)
                    || array.size() > Limits.OG_OVERLAY_ITEMS_MAX) {
                return List.of();
            }
            List<Item> items = new ArrayList<>();
            for (JsonElement e : array) {
                Item item = item(e);
                if (item == null) {
                    return List.of();
                }
                if (!item.text().isEmpty()) {
                    items.add(item);
                }
            }
            return List.copyOf(items);
        } catch (RuntimeException e) {
            return List.of();
        }
    }

    public static void draw(Canvas c, List<Item> items, float x, float y, float w, float h) {
        if (items == null) {
            return;
        }
        boolean clipped = false;
        for (Item item : items) {
            if (item == null || item.text() == null || item.text().isEmpty()) {
                continue;
            }
            if (!clipped) {
                c.pushClip(x, y, w, h);
                clipped = true;
            }
            float size = BASE_TEXT * clamp(item.size(), SIZE_MIN, SIZE_MAX) * w / BASE_WIDTH;
            float cx = x + clamp(item.x(), 0f, 1f) * w;
            float top = y + clamp(item.y(), 0f, 1f) * h - size * TEXT_RISE;
            float shift = size * SHADOW_SHIFT;
            c.text(item.text(), cx + shift, top + shift, size, FontWeight.SEMIBOLD, SHADOW, Align.CENTER);
            c.text(item.text(), cx, top, size, FontWeight.SEMIBOLD, 0xFF000000 | item.rgb(), Align.CENTER);
        }
        if (clipped) {
            c.popClip();
        }
    }

    private static Item item(JsonElement e) {
        if (!(e instanceof JsonObject o)) {
            return null;
        }
        String text = string(o.get("t"));
        String colour = string(o.get("c"));
        Float x = number(o.get("x")), y = number(o.get("y")), size = number(o.get("s"));
        if (text == null || text.length() > Limits.OG_OVERLAY_TEXT_MAX || colour == null
                || !COLOUR.matcher(colour).matches() || x == null || y == null || size == null) {
            return null;
        }
        return new Item(OgUi.plain(text), clamp(x, 0f, 1f), clamp(y, 0f, 1f), clamp(size, SIZE_MIN, SIZE_MAX),
                Integer.parseInt(colour, 16));
    }

    private static String string(JsonElement e) {
        return e instanceof JsonPrimitive p && p.isString() ? p.getAsString() : null;
    }

    private static Float number(JsonElement e) {
        if (!(e instanceof JsonPrimitive p) || !p.isNumber()) {
            return null;
        }
        double value = p.getAsDouble();
        return Double.isNaN(value) ? null : (float) Math.max(-Float.MAX_VALUE, Math.min(Float.MAX_VALUE, value));
    }

    private static String cleaned(String text) {
        if (text == null) {
            return "";
        }
        StringBuilder plain = new StringBuilder(text.length());
        text.strip().codePoints().forEach(cp -> plain.appendCodePoint(Character.isISOControl(cp) ? ' ' : cp));
        if (plain.length() <= Limits.OG_OVERLAY_TEXT_MAX) {
            return plain.toString();
        }
        int end = Limits.OG_OVERLAY_TEXT_MAX;
        if (Character.isHighSurrogate(plain.charAt(end - 1))) {
            end--;
        }
        return plain.substring(0, end).stripTrailing();
    }

    private static double rounded(float value) {
        return Math.round(value * PRECISION) / PRECISION;
    }

    private static float clamp(float value, float min, float max) {
        return Float.isNaN(value) ? min : Math.max(min, Math.min(max, value));
    }
}
