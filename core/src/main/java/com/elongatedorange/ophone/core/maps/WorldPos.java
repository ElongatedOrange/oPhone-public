package com.elongatedorange.ophone.core.maps;

public record WorldPos(String worldKey, String serverHash, String label, String dimension,
                       double x, double y, double z, float yaw, boolean surface, int connection) {
    public WorldPos(String worldKey, String serverHash, String label, String dimension,
                    double x, double y, double z, float yaw, boolean surface) {
        this(worldKey, serverHash, label, dimension, x, y, z, yaw, surface, 0);
    }
}
