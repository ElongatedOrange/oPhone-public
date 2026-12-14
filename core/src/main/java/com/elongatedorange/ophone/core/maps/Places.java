package com.elongatedorange.ophone.core.maps;

import com.elongatedorange.ophone.protocol.Limits;
import java.util.regex.Pattern;

public final class Places {
    private static final Pattern DIMENSION = Pattern.compile("[a-z0-9_.:/-]{1," + Limits.DIMENSION_MAX + "}");

    private Places() {}

    public static boolean shareable(String dimension, int x, int y, int z) {
        return dimension != null && DIMENSION.matcher(dimension).matches()
                && x >= -Limits.COORD_MAX && x <= Limits.COORD_MAX && z >= -Limits.COORD_MAX && z <= Limits.COORD_MAX
                && y >= Limits.Y_MIN && y <= Limits.Y_MAX;
    }

    public static boolean shareable(Waypoint w) {
        return w != null && shareable(w.dimension(), w.x(), w.y(), w.z());
    }

    public static boolean shareable(Death d) {
        return d != null && shareable(d.dimension(), d.x(), d.y(), d.z());
    }
}
