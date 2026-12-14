package com.elongatedorange.ophone.core.update;

public interface Installable {
    enum State {
        NONE,
        CHECKING,
        AVAILABLE,
        DOWNLOADING,
        INSTALLED,
        RESTART,
        FAILED
    }

    State state();

    float progress();

    long bytes();

    String version();

    String source();

    void act();

    default boolean supported() {
        return true;
    }

    static String size(long bytes) {
        if (bytes >= 1_000_000) return String.format(java.util.Locale.ROOT, "%.1f MB", bytes / 1_000_000.0);
        return Math.max(1, Math.round(bytes / 1000.0)) + " KB";
    }

    static Installable installed(String version) {
        return new Installable() {
            @Override public State state() { return State.INSTALLED; }
            @Override public float progress() { return 0; }
            @Override public long bytes() { return 0; }
            @Override public String version() { return version; }
            @Override public String source() { return ""; }
            @Override public void act() { }
        };
    }

    static Installable unsupported(String version) {
        return new Installable() {
            @Override public State state() { return State.NONE; }
            @Override public float progress() { return 0; }
            @Override public long bytes() { return 0; }
            @Override public String version() { return version; }
            @Override public String source() { return ""; }
            @Override public void act() { }
            @Override public boolean supported() { return false; }
        };
    }
}
