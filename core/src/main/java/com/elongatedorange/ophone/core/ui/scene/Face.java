package com.elongatedorange.ophone.core.ui.scene;

public enum Face {
    DOWN(0, -1, 0),
    UP(0, 1, 0),
    NORTH(0, 0, -1),
    SOUTH(0, 0, 1),
    WEST(-1, 0, 0),
    EAST(1, 0, 0);

    private final Vec3 normal;

    Face(float x, float y, float z) {
        this.normal = new Vec3(x, y, z);
    }

    public Vec3 normal() {
        return normal;
    }
}
