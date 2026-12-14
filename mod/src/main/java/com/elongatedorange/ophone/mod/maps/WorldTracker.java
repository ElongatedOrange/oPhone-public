package com.elongatedorange.ophone.mod.maps;

import com.elongatedorange.ophone.core.maps.ConnectionWatch;
import com.elongatedorange.ophone.core.maps.Death;
import com.elongatedorange.ophone.core.maps.DeathWatch;
import com.elongatedorange.ophone.core.maps.MapsStore;
import com.elongatedorange.ophone.core.maps.WorldKeySecret;
import com.elongatedorange.ophone.core.maps.WorldKeys;
import com.elongatedorange.ophone.core.maps.WorldPos;
import com.elongatedorange.ophone.mod.online.ConnectedServer;
import com.elongatedorange.ophone.mod.online.ServerAddress;
import java.nio.file.Path;
import java.util.Optional;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.multiplayer.ServerData;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.server.IntegratedServer;
import net.minecraft.core.BlockPos;
import net.minecraft.util.Mth;
import net.minecraft.world.level.storage.LevelResource;

public final class WorldTracker {
    private final MapsStore maps;
    private final WorldKeySecret keySecret;
    private final DeathWatch deathWatch = new DeathWatch();
    private final ConnectionWatch connections = new ConnectionWatch();
    private Optional<WorldPos> position = Optional.empty();

    private Object namedFor;
    private String namedAddress;
    private String worldKey;
    private String label;

    public WorldTracker(MapsStore maps, WorldKeySecret keySecret) {
        this.maps = maps;
        this.keySecret = keySecret;
    }

    public Optional<WorldPos> position() {
        return position;
    }

    public void tick(Minecraft mc) {
        try {
            sample(mc);
        } catch (RuntimeException e) {
            position = Optional.empty();
        }
    }

    private void sample(Minecraft mc) {
        ClientLevel level = mc.level;
        LocalPlayer player = mc.player;
        if (level == null || player == null || !nameWorld(mc)) {
            position = Optional.empty();
            deathWatch.update(null, false);
            return;
        }
        int connection = connections.update(player.connection == null ? null : player.connection.getConnection());
        String dimension = level.dimension().identifier().toString();
        String serverHash = mc.isLocalServer() ? null : ServerAddress.currentHash(mc);
        position = Optional.of(new WorldPos(worldKey, serverHash, label, dimension, player.getX(), player.getY(),
                player.getZ(), Mth.wrapDegrees(player.getYRot()), !level.dimensionType().hasCeiling(), connection));
        if (deathWatch.update(player, player.isDeadOrDying())) {
            BlockPos at = player.blockPosition();
            maps.recordDeath(worldKey, new Death(dimension, at.getX(), at.getY(), at.getZ(),
                    System.currentTimeMillis()));
        }
    }

    private boolean nameWorld(Minecraft mc) {
        if (mc.isLocalServer()) {
            IntegratedServer server = mc.getSingleplayerServer();
            if (server == null) {
                return false;
            }
            if (namedFor != server) {
                Path folder = server.getWorldPath(LevelResource.ROOT).toAbsolutePath().normalize().getFileName();
                worldKey = WorldKeys.singleplayer(folder == null ? "" : folder.toString());
                label = WorldKeys.SINGLEPLAYER_LABEL;
                namedFor = server;
                namedAddress = null;
            }
            return true;
        }
        ServerData server = mc.getCurrentServer();
        if (server == null) {
            return false;
        }
        String address = ConnectedServer.address(mc);
        if (namedFor != server || address == null || !address.equals(namedAddress)) {
            worldKey = WorldKeys.server(keySecret.bytes(), address);
            label = WorldKeys.label(address);
            namedFor = server;
            namedAddress = address;
        }
        return true;
    }
}
