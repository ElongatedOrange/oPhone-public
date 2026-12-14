package com.elongatedorange.ophone.core.online;

import java.util.function.Consumer;

public interface SessionProver {
    String username();

    void prove(String serverId, Consumer<Boolean> done);
}
