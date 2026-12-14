package com.elongatedorange.ophone.core.games;

public interface SoloGame {
    void tick();

    boolean over();

    int score();
}
