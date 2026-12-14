package com.elongatedorange.ophone.core.data;

public record Clip(String id, String file, long takenAtMillis, boolean selfie, long durationMillis, int frames,
                   int width, int height) {
    public static final String POSTER_SUFFIX = ".png";

    public String poster() {
        return id + POSTER_SUFFIX;
    }

    public int frameAt(long millis) {
        if (frames <= 1 || durationMillis <= 0) return 0;
        long at = Math.floorMod(millis, durationMillis);
        return (int) Math.min(frames - 1, at * frames / durationMillis);
    }

    public String length() {
        long seconds = Math.max(0, Math.round(durationMillis / 1000.0));
        return seconds / 60 + ":" + (seconds % 60 < 10 ? "0" : "") + seconds % 60;
    }
}
