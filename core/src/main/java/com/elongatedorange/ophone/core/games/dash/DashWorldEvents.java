package com.elongatedorange.ophone.core.games.dash;

import com.elongatedorange.ophone.core.games.dash.DashGame.Event;
import com.elongatedorange.ophone.core.games.dash.DashWorld.Region;
import com.elongatedorange.ophone.core.games.dash.DashWorld.SetPiece;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

final class DashWorldEvents {
    private final DashWorld world;
    private Region region;

    DashWorldEvents(DashWorld world, double start) {
        this.world = world;
        this.region = world.regionAt((float) start);
    }

    void advance(double from, double to, Consumer<Event> sink) {
        List<double[]> found = new ArrayList<>();
        while ((float) to >= region.to()) {
            found.add(new double[] {region.to(), 0});
            region = world.regionAt(region.to());
        }
        for (SetPiece p : world.setPieces((float) from, (float) to + 1f)) {
            if (p.kind() != SetPiece.Kind.PORTAL_IN && p.kind() != SetPiece.Kind.PORTAL_OUT) continue;
            double middle = (p.from() + p.to()) / 2.0;
            if (middle > from && middle <= to) found.add(new double[] {middle, 1});
        }
        found.sort((a, b) -> Double.compare(a[0], b[0]));
        for (double[] f : found) sink.accept(f[1] == 0 ? Event.BIOME : Event.PORTAL);
    }
}
