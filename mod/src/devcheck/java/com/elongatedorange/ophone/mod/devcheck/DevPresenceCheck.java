package com.elongatedorange.ophone.mod.devcheck;

import com.elongatedorange.ophone.mod.OPhoneClient;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.screens.AccessibilityOnboardingScreen;
import net.minecraft.client.gui.screens.ConnectScreen;
import net.minecraft.client.gui.screens.DisconnectedScreen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.multiplayer.ServerData;
import net.minecraft.client.multiplayer.resolver.ServerAddress;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.server.IntegratedServer;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.entity.player.Player;

final class DevPresenceCheck {
    private static final int PORT = 25599;
    private static final String LOG = "oPhone dev presence check: ";

    private final Path out;
    private final boolean host;
    private boolean requested;
    private int waiting;
    private int retryAt;
    private int ticks;
    private int lastTick;
    private long startAt;
    private double meetX, meetY, meetZ;
    private final long launchedAt = System.currentTimeMillis();

    private DevPresenceCheck(Path out, boolean host) {
        this.out = out;
        this.host = host;
    }

    static void registerIfRequested(Path out) {
        String role = System.getProperty("ophone.devPresenceCheck");
        if (role == null) return;
        DevPresenceCheck check = new DevPresenceCheck(out, role.equals("host"));
        ClientTickEvents.END_CLIENT_TICK.register(check::tick);
        OPhoneClient.LOGGER.info(LOG + "enabled as {}", check.host ? "host" : "joiner");
    }

    private void tick(Minecraft mc) {
        try {
            step(mc);
        } catch (RuntimeException e) {
            OPhoneClient.LOGGER.error(LOG + "failed", e);
            mc.stop();
        }
    }

    private void step(Minecraft mc) {
        waiting++;
        if (mc.level == null || mc.player == null) {
            if (waiting % 100 == 1) {
                OPhoneClient.LOGGER.info(LOG + "waiting, screen = {}",
                        mc.gui.screen() == null ? "none" : mc.gui.screen().getClass().getName());
            }
            boolean title = mc.gui.screen() instanceof TitleScreen
                    || mc.gui.screen() instanceof AccessibilityOnboardingScreen;
            if (mc.gui.screen() instanceof DisconnectedScreen && !host && waiting >= retryAt) {
                OPhoneClient.LOGGER.info(LOG + "join failed ({}); retrying", reason(mc.gui.screen()));
                mc.gui.setScreen(new TitleScreen());
                requested = false;
                retryAt = waiting + 200;
            } else if (title && !requested && waiting >= retryAt) {
                requested = true;
                if (host) {
                    DevCameraCheck.openWorld(mc);
                } else {
                    ConnectScreen.startConnecting(new TitleScreen(), mc, new ServerAddress("localhost", PORT),
                            new ServerData("oPhone dev host", "localhost:" + PORT, ServerData.Type.OTHER), false, null);
                }
            }
            return;
        }
        if (mc.gui.screen() != null) return;
        if (host && mc.getSingleplayerServer() instanceof IntegratedServer server && !server.isPublished()) {
            if (System.getProperty("ophone.devLanOffline") != null) {
                server.setUsesAuthentication(false);
            }
            boolean ok = server.publishServer(MinecraftServer.MultiplayerScope.LAN, true, PORT);
            OPhoneClient.LOGGER.info(LOG + "published to LAN on {}: {}", PORT, ok);
        }
        AbstractClientPlayer other = mc.level.players().stream().filter(p -> p != mc.player).findFirst().orElse(null);
        if (other == null) {
            if (waiting % 100 == 0) OPhoneClient.LOGGER.info(LOG + "in the world, waiting for the other player");
            return;
        }
        if (startAt == 0 && !synced(mc, other)) return;
        mc.player.getAbilities().flying = true;
        double dx = meetX - mc.player.getX(), dy = meetY - mc.player.getY(), dz = meetZ - mc.player.getZ();
        double len = Math.sqrt(dx * dx + dy * dy + dz * dz);
        double k = len > 0.8 ? 0.8 / len : 1;
        mc.player.setPos(mc.player.getX() + dx * k, mc.player.getY() + dy * k, mc.player.getZ() + dz * k);
        mc.player.setDeltaMovement(0, 0, 0);
        lookAt(mc.player, other);
        int now = (int) ((System.currentTimeMillis() - startAt) / 50);
        if (now <= lastTick) return;
        for (int t = lastTick + 1; t <= now; t++) {
            ticks = t;
            timeline(mc, other);
        }
        lastTick = now;
    }

    private boolean synced(Minecraft mc, AbstractClientPlayer other) {
        Path sync = Path.of(System.getProperty("ophone.devPresenceSync"));
        try {
            Path ready = Path.of(sync + ".ready");
            if (!host && !Files.exists(ready)) {
                Files.writeString(ready, Long.toString(System.currentTimeMillis()));
            }
            if (host && Files.exists(ready) && Long.parseLong(Files.readString(ready).strip()) > launchedAt) {
                startAt = System.currentTimeMillis() + 8000;
                meetX = mc.player.getX();
                meetY = mc.player.getY() + 30;
                meetZ = mc.player.getZ();
                Files.writeString(sync, startAt + " " + meetX + " " + meetY + " " + meetZ);
            } else if (Files.exists(sync)) {
                String[] f = Files.readString(sync).strip().split(" ");
                long at = Long.parseLong(f[0]);
                if (at > launchedAt) {
                    startAt = at;
                    meetX = Double.parseDouble(f[1]) + 2;
                    meetY = Double.parseDouble(f[2]);
                    meetZ = Double.parseDouble(f[3]);
                }
            }
        } catch (IOException | NumberFormatException e) {
            OPhoneClient.LOGGER.warn(LOG + "sync file", e);
        }
        if (startAt != 0) OPhoneClient.LOGGER.info(LOG + "timeline starts at {}", startAt);
        return startAt != 0;
    }

    private void timeline(Minecraft mc, AbstractClientPlayer other) {
        if (ticks % 20 == 0) {
            OPhoneClient.LOGGER.info(LOG + "t={} me={} other={} raise={} focus={} peer={}", ticks,
                    OPhoneClient.controller().state(), other.getUUID(),
                    OPhoneClient.peerAnimator().raise(other.getUUID(), 1f),
                    OPhoneClient.peerAnimator().focus(other.getUUID(), 1f),
                    OPhoneClient.peerAnimator().lastPeer(other.getUUID()).orElse(null));
        }
        String me = host ? "host" : "join";
        String them = host ? "join" : "host";
        switch (ticks) {
            case 40 -> {
                if (host || System.getProperty("ophone.devPresenceJoinAway") == null) {
                    OPhoneClient.session().toggleRaised();
                }
            }
            case 100 -> dump(mc, "presence-" + me + "-sees-" + them + "-out.png");
            default -> { }
        }
        if (host) {
            switch (ticks) {
                case 120 -> OPhoneClient.session().toggleFocus();
                case 200 -> {
                    OPhoneClient.session().toggleFocus();
                    OPhoneClient.context().updateSettings(s -> s.withHidePhone(true));
                }
                case 280 -> OPhoneClient.context().updateSettings(s -> s.withHidePhone(false));
                case 380 -> dump(mc, "presence-host-sees-join-focused.png");
                default -> { }
            }
        } else {
            switch (ticks) {
                case 180 -> dump(mc, "presence-join-sees-host-focused.png");
                case 260 -> dump(mc, "presence-join-sees-host-hidden.png");
                case 300 -> {
                    if (System.getProperty("ophone.devPresenceJoinAway") == null) OPhoneClient.session().toggleFocus();
                }
                default -> { }
            }
        }
        if (ticks == (host ? 420 : 460)) {
            OPhoneClient.LOGGER.info(LOG + "done");
            mc.stop();
        }
    }

    private static String reason(Object screen) {
        try {
            java.lang.reflect.Field f = DisconnectedScreen.class.getDeclaredField("details");
            f.setAccessible(true);
            return String.valueOf(f.get(screen));
        } catch (ReflectiveOperationException | RuntimeException e) {
            return "unknown: " + e;
        }
    }

    private static void lookAt(Player me, Player other) {
        double dx = other.getX() - me.getX();
        double dy = other.getEyeY() - 0.4 - me.getEyeY();
        double dz = other.getZ() - me.getZ();
        float yaw = (float) Math.toDegrees(Math.atan2(-dx, dz));
        float pitch = (float) -Math.toDegrees(Math.atan2(dy, Math.sqrt(dx * dx + dz * dz)));
        me.setYRot(yaw);
        me.setYHeadRot(yaw);
        me.setXRot(pitch);
    }

    private void dump(Minecraft mc, String name) {
        Screenshot.takeScreenshot(mc.gameRenderer.mainRenderTarget(), image -> {
            try (image) {
                Files.createDirectories(out);
                image.writeToFile(out.resolve(name));
                OPhoneClient.LOGGER.info(LOG + "wrote {}", name);
            } catch (IOException e) {
                OPhoneClient.LOGGER.warn(LOG + "could not write {}", name, e);
            }
        });
    }
}
