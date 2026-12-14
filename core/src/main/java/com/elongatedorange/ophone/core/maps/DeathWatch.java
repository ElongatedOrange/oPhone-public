package com.elongatedorange.ophone.core.maps;

public final class DeathWatch {
    public static final int JOIN_GRACE_TICKS = 60;

    private Object player;
    private boolean dead;
    private int sinceJoin;

    public boolean update(Object player, boolean dead) {
        if (player == null) {
            this.player = null;
            this.dead = false;
            return false;
        }
        boolean same = player == this.player;
        if (this.player == null) {
            sinceJoin = 0;
        } else if (!same) {
            sinceJoin = JOIN_GRACE_TICKS;
        } else if (sinceJoin < JOIN_GRACE_TICKS) {
            sinceJoin++;
        }
        boolean died = same && dead && !this.dead && sinceJoin >= JOIN_GRACE_TICKS;
        this.player = player;
        this.dead = dead;
        return died;
    }
}
