package com.elongatedorange.ophone.core.phone;

import java.util.Locale;

public enum CaseDesign {
    PLAIN("Plain", true),
    CARBON("Carbon", true),
    STRIPES("Stripes", true),
    CAMO("Camo", true),
    PIXEL("Pixel", true),
    MARBLE("Marble", true),
    CIRCUIT("Circuit", true),
    GALAXY("Galaxy", false),
    SUNSET("Sunset", false),
    LAVA("Lava", false);

    private static final int PLAIN_MARK = 0xFF;

    private final String label;
    private final boolean tinted;

    CaseDesign(String label, boolean tinted) {
        this.label = label;
        this.tinted = tinted;
    }

    public String label() {
        return label;
    }

    public boolean tinted() {
        return tinted;
    }

    public String texture() {
        return "case/" + name().toLowerCase(Locale.ROOT);
    }

    public String shade() {
        return texture() + "_shade";
    }

    public static CaseDesign of(int packed) {
        int mark = packed >>> 24;
        return mark >= 1 && mark < values().length ? values()[mark] : PLAIN;
    }

    public static int colour(int packed) {
        return packed | 0xFF000000;
    }

    public int on(int packed) {
        return (this == PLAIN ? PLAIN_MARK : ordinal()) << 24 | (packed & 0xFFFFFF);
    }

    public static int shared(int packed) {
        CaseDesign design = of(packed);
        return (design == PLAIN ? 0 : design.ordinal() << 24) | (packed & 0xFFFFFF);
    }
}
