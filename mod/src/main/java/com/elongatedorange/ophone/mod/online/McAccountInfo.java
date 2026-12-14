package com.elongatedorange.ophone.mod.online;

import com.mojang.authlib.minecraft.UserApiService.UserFlag;
import com.elongatedorange.ophone.mod.mixin.MinecraftAccessor;
import net.minecraft.client.Minecraft;

public final class McAccountInfo {
    private final boolean devEnvironment;

    public McAccountInfo(boolean devEnvironment) {
        this.devEnvironment = devEnvironment;
    }

    public boolean ready() {
        return ((MinecraftAccessor) Minecraft.getInstance()).ophone$userPropertiesFuture().isDone();
    }

    public boolean onlineAccount() {
        if (devEnvironment) {
            return true;
        }
        Minecraft mc = Minecraft.getInstance();
        return !mc.isOfflineDeveloperMode() && mc.getUser().getProfileId().version() == 4;
    }

    public boolean multiplayerAllowed() {
        return Minecraft.getInstance().allowsMultiplayer();
    }

    public boolean chatAllowed() {
        MinecraftAccessor mc = (MinecraftAccessor) Minecraft.getInstance();
        return mc.ophone$allowsChat() && mc.ophone$userProperties().flag(UserFlag.CHAT_ALLOWED);
    }

    public boolean banned() {
        return Minecraft.getInstance().multiplayerBan() != null;
    }
}
