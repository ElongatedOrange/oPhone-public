package com.elongatedorange.ophone.core.call;

public enum VideoPreset {
    LOW(180, 320, 15, 150),
    MEDIUM(270, 480, 20, 300),
    HIGH(360, 640, 20, 500);

    public final int width;
    public final int height;
    public final int fps;
    public final int kbps;

    VideoPreset(int width, int height, int fps, int kbps) {
        this.width = width;
        this.height = height;
        this.fps = fps;
        this.kbps = kbps;
    }
}
