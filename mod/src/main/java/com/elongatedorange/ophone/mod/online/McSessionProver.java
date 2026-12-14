package com.elongatedorange.ophone.mod.online;

import com.mojang.authlib.minecraft.SessionService;
import com.elongatedorange.ophone.core.online.SessionProver;
import com.elongatedorange.ophone.core.os.PhoneContext;
import com.elongatedorange.ophone.protocol.ChallengeId;
import com.elongatedorange.ophone.mod.OPhoneClient;
import java.util.function.Consumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.User;

public final class McSessionProver implements SessionProver {
    private final PhoneContext context;
    private final boolean devEnvironment;

    public McSessionProver(PhoneContext context, boolean devEnvironment) {
        this.context = context;
        this.devEnvironment = devEnvironment;
    }

    @Override
    public String username() {
        return Minecraft.getInstance().getUser().getName();
    }

    @Override
    public void prove(String serverId, Consumer<Boolean> done) {
        if (!ChallengeId.isValid(serverId)) {
            OPhoneClient.LOGGER.warn("oPhone: refused a login challenge that is not of the oPhone form");
            done.accept(false);
            return;
        }
        if (devEnvironment) {
            context.background(() -> true, ok -> done.accept(ok.orElse(false)));
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        User user = mc.getUser();
        SessionService sessions = mc.services().sessionService();
        context.background(() -> {
            try {
                sessions.joinServer(user.getProfileId(), user.getAccessToken(), serverId);
                return true;
            } catch (Exception e) {
                OPhoneClient.LOGGER.warn("oPhone: Mojang session join failed ({}: {})", e.getClass().getSimpleName(),
                        e.getMessage());
                return false;
            }
        }, ok -> done.accept(ok.orElse(false)));
    }
}
