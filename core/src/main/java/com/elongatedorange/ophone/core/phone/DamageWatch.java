package com.elongatedorange.ophone.core.phone;

public final class DamageWatch {
    private Object player;
    private float health;
    private int hurtTime;

    public boolean update(Object player, float health, int hurtTime) {
        boolean sameSubject = player != null && player == this.player;
        boolean damaged = sameSubject && (health < this.health || hurtTime > this.hurtTime);
        this.player = player;
        this.health = health;
        this.hurtTime = hurtTime;
        return damaged;
    }
}
