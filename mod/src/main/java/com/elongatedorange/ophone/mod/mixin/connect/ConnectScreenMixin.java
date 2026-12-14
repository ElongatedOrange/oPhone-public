package com.elongatedorange.ophone.mod.mixin.connect;

import com.elongatedorange.ophone.mod.online.ConnectedServer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.ConnectScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.multiplayer.ServerData;
import net.minecraft.client.multiplayer.TransferState;
import net.minecraft.client.multiplayer.resolver.ServerAddress;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ConnectScreen.class)
abstract class ConnectScreenMixin {
    @Inject(method = "startConnecting", at = @At("HEAD"), require = 0)
    private static void ophone$connecting(Screen parent, Minecraft minecraft, ServerAddress hostAndPort,
                                          ServerData data, boolean isQuickPlay, TransferState transferState,
                                          CallbackInfo ci) {
        ConnectedServer.connecting(data, hostAndPort == null ? null : hostAndPort.getHost(),
                hostAndPort == null ? 0 : hostAndPort.getPort(), transferState != null);
    }
}
