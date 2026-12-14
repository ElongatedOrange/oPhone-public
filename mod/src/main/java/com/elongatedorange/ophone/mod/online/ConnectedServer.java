package com.elongatedorange.ophone.mod.online;

import java.lang.ref.WeakReference;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ServerData;

public final class ConnectedServer {
    private static volatile WeakReference<ServerData> transferredEntry = new WeakReference<>(null);
    private static volatile String transferredTo;

    private ConnectedServer() {}

    public static void connecting(ServerData entry, String host, int port, boolean transfer) {
        if (transfer && entry != null && host != null) {
            transferredTo = (host.indexOf(':') >= 0 && !host.startsWith("[") ? "[" + host + "]" : host) + ":" + port;
            transferredEntry = new WeakReference<>(entry);
        } else {
            transferredEntry = new WeakReference<>(null);
            transferredTo = null;
        }
    }

    public static String address(Minecraft mc) {
        ServerData server = mc.getCurrentServer();
        if (server == null) {
            return null;
        }
        String to = transferredTo;
        return to != null && transferredEntry.get() == server ? to : server.ip;
    }
}
