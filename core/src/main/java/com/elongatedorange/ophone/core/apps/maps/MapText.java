package com.elongatedorange.ophone.core.apps.maps;

import com.elongatedorange.ophone.core.ui.Canvas;
import com.elongatedorange.ophone.core.ui.FontWeight;

public final class MapText {
    private static final long MINUTE = 60_000L, HOUR = 60 * MINUTE, DAY = 24 * HOUR;

    private MapText() {}

    public static String dimension(String id) {
        if (id == null) return "";
        return switch (id) {
            case "minecraft:overworld" -> "Overworld";
            case "minecraft:the_nether" -> "Nether";
            case "minecraft:the_end" -> "The End";
            default -> id;
        };
    }

    public static String coordinates(int x, int y, int z) {
        return x + ", " + y + ", " + z;
    }

    public static String blocks(long count) {
        return count == 1 ? "1 block" : count + " blocks";
    }

    public static String age(long nowMillis, long at) {
        long ago = nowMillis - at;
        if (ago < MINUTE) return "Just now";
        if (ago < HOUR) return ago / MINUTE + " min ago";
        if (ago < DAY) return ago / HOUR + " hr ago";
        long days = ago / DAY;
        return days == 1 ? "1 day ago" : days + " days ago";
    }

    public static String height(long up) {
        if (up == 0) return "At your height";
        return blocks(Math.abs(up)) + (up > 0 ? " above you" : " below you");
    }

    public static String ellipsize(Canvas c, String s, float size, FontWeight weight, float width) {
        if (c.textWidth(s, size, weight) <= width) return s;
        int lo = 0, hi = s.length();
        while (lo < hi) {
            int mid = (lo + hi + 1) / 2;
            if (c.textWidth(s.substring(0, mid) + "…", size, weight) <= width) lo = mid;
            else hi = mid - 1;
        }
        if (lo > 0 && Character.isHighSurrogate(s.charAt(lo - 1))) lo--;
        return s.substring(0, lo) + "…";
    }
}
