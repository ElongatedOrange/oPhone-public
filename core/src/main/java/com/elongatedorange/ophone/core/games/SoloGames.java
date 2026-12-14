package com.elongatedorange.ophone.core.games;

import com.elongatedorange.ophone.core.games.bounce.BounceApp;
import com.elongatedorange.ophone.core.games.dash.DashApp;
import com.elongatedorange.ophone.core.games.dash.DashLoadout;
import com.elongatedorange.ophone.core.games.forge.ForgeApp;
import com.elongatedorange.ophone.core.games.glide.GlideApp;
import com.elongatedorange.ophone.core.games.orematch.OreMatchApp;
import com.elongatedorange.ophone.core.games.sweep.SweepApp;
import com.elongatedorange.ophone.core.os.App;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Supplier;

public final class SoloGames {
    public static final String FOLDER = "Games";

    private SoloGames() {}

    public static List<App> all() {
        return with(new DashApp());
    }

    public static List<App> all(Supplier<DashLoadout> dash) {
        return with(DashApp.withLoadout(dash));
    }

    private static List<App> with(DashApp dash) {
        List<App> games = new ArrayList<>();
        games.add(new OreMatchApp());
        games.add(dash);
        games.add(new SweepApp());
        games.add(new ForgeApp());
        games.add(new GlideApp());
        games.add(new BounceApp());
        games.add(new com.elongatedorange.ophone.core.games.slice.SliceApp());
        games.add(new com.elongatedorange.ophone.core.games.crossing.CrossingApp());
        games.add(new com.elongatedorange.ophone.core.games.burrow.BurrowApp());
        return List.copyOf(games);
    }
}
