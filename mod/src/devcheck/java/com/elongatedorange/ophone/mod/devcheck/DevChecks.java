package com.elongatedorange.ophone.mod.devcheck;

import com.elongatedorange.ophone.mod.DevCheck;
import java.nio.file.Path;
import net.fabricmc.loader.api.FabricLoader;

public final class DevChecks implements DevCheck {
    @Override
    public void register() {
        Path out = FabricLoader.getInstance().getGameDir().resolve("ophone-debug");
        DevCameraCheck.registerIfRequested(out);
        DevDashCheck.registerIfRequested(out);
        DevGameCheck.registerIfRequested(out);
        DevHomeCheck.registerIfRequested(out);
        DevPresenceCheck.registerIfRequested(out);
        DevCallCheck.registerIfRequested(out);
        DevLiveCallCheck.registerIfRequested(out);
        DevMapCheck.registerIfRequested(out);
        DevMusicCheck.registerIfRequested(out);
        DevShareCheck.registerIfRequested(out);
        DevDuelCheck.registerIfRequested(out);
        DevBoatsCheck.registerIfRequested(out);
        DevChessCheck.registerIfRequested(out);
        DevOgCheck.registerIfRequested(out);
    }
}
