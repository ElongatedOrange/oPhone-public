package com.elongatedorange.ophone.core.apps.og;

import com.elongatedorange.ophone.core.ui.PixelFilter;

public enum OgFilter implements PixelFilter {
    NONE, VIVID, MONO, SEPIA, NETHER;

    private static final double LUMA_RED = 0.299, LUMA_GREEN = 0.587, LUMA_BLUE = 0.114;
    private static final double VIVID_SATURATION = 1.45, VIVID_CONTRAST = 1.08;
    private static final double NETHER_RED = 1.15, NETHER_GREEN = 0.85, NETHER_BLUE = 0.7, NETHER_CONTRAST = 1.1;
    private static final double MIDDLE = 127.5;

    @Override
    public int apply(int rgb) {
        double r = rgb >> 16 & 0xFF, g = rgb >> 8 & 0xFF, b = rgb & 0xFF;
        double luma = LUMA_RED * r + LUMA_GREEN * g + LUMA_BLUE * b;
        int colour = switch (this) {
            case NONE -> rgb & 0xFFFFFF;
            case VIVID -> pack(contrast(saturated(r, luma), VIVID_CONTRAST),
                    contrast(saturated(g, luma), VIVID_CONTRAST), contrast(saturated(b, luma), VIVID_CONTRAST));
            case MONO -> pack(luma, luma, luma);
            case SEPIA -> pack(0.393 * r + 0.769 * g + 0.189 * b, 0.349 * r + 0.686 * g + 0.168 * b,
                    0.272 * r + 0.534 * g + 0.131 * b);
            case NETHER -> pack(contrast(r * NETHER_RED, NETHER_CONTRAST), contrast(g * NETHER_GREEN, NETHER_CONTRAST),
                    contrast(b * NETHER_BLUE, NETHER_CONTRAST));
        };
        return rgb & 0xFF000000 | colour;
    }

    private static double saturated(double channel, double luma) {
        return luma + (channel - luma) * VIVID_SATURATION;
    }

    private static double contrast(double channel, double amount) {
        return (channel - MIDDLE) * amount + MIDDLE;
    }

    private static int pack(double r, double g, double b) {
        return channel(r) << 16 | channel(g) << 8 | channel(b);
    }

    private static int channel(double value) {
        return (int) Math.max(0, Math.min(255, Math.round(value)));
    }
}
