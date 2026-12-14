package com.elongatedorange.ophone.core.ui;

import com.elongatedorange.ophone.protocol.Availability;

public final class StatusDot {
    public static final float SIZE = 10, ROOM = 18;
    public static final int ONLINE = Theme.OK;
    public static final int IN_CALL = 0xFFFF9F0A;
    private static final int OFFLINE = 0xFF636366;

    private StatusDot() {}

    public static void draw(Canvas c, float cx, float cy, Availability a) {
        float r = SIZE / 2;
        switch (a == null ? Availability.OFFLINE : a) {
            case ONLINE -> c.fillRoundRect(cx - r, cy - r, SIZE, SIZE, r, ONLINE);
            case IN_CALL -> {
                c.fillRoundRect(cx - r, cy - r, SIZE, SIZE, r, IN_CALL);
                c.fillRoundRect(cx - 2, cy - 2, 4, 4, 2, 0xFF7A4A00);
            }
            case OFFLINE -> {
                c.fillRoundRect(cx - r, cy - r, SIZE, SIZE, r, OFFLINE);
                c.fillRoundRect(cx - r + 2, cy - r + 2, SIZE - 4, SIZE - 4, r - 2, Theme.BG);
            }
        }
    }

    public static String label(Availability a) {
        return switch (a == null ? Availability.OFFLINE : a) {
            case ONLINE -> "Online";
            case IN_CALL -> "In a call";
            case OFFLINE -> "Offline";
        };
    }

    public static int colour(Availability a) {
        return switch (a == null ? Availability.OFFLINE : a) {
            case ONLINE -> ONLINE;
            case IN_CALL -> IN_CALL;
            case OFFLINE -> Theme.TEXT_DIM;
        };
    }
}
