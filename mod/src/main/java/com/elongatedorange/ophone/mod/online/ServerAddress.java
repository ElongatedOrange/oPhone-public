package com.elongatedorange.ophone.mod.online;

import com.elongatedorange.ophone.core.online.ServerHash;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Minecraft;

public final class ServerAddress {
    static final String DEV_ROOM_PROPERTY = "ophone.devRoom";

    private ServerAddress() {}

    public static String currentHash(Minecraft mc) {
        if (mc.level == null) {
            return null;
        }
        String devRoom = FabricLoader.getInstance().isDevelopmentEnvironment()
                ? System.getProperty(DEV_ROOM_PROPERTY) : null;
        if (devRoom != null) {
            return ServerHash.of("devroom." + devRoom);
        }
        if (mc.isLocalServer()) {
            return null;
        }
        String address = ConnectedServer.address(mc);
        return address == null ? null : ServerHash.room(address);
    }
}
