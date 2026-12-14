package com.elongatedorange.ophone.core.games;

import com.elongatedorange.ophone.core.ui.ImageRef;
import com.elongatedorange.ophone.protocol.Game;
import java.util.List;
import java.util.Objects;

public record GameInfo(Game game, String title, List<String> help) {
    public GameInfo {
        Objects.requireNonNull(game, "game");
        Objects.requireNonNull(title, "title");
        help = List.copyOf(help);
    }

    public String id() {
        return game.id();
    }

    public ImageRef icon() {
        return new ImageRef.Builtin("app/" + game.id());
    }
}
