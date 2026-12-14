package com.elongatedorange.ophone.core.maps;

import java.lang.ref.WeakReference;

public final class ConnectionWatch {
    private WeakReference<Object> last = new WeakReference<>(null);
    private int generation;

    public int update(Object connection) {
        if (connection != null && last.get() != connection) {
            generation++;
            last = new WeakReference<>(connection);
        }
        return generation;
    }

    public int generation() {
        return generation;
    }
}
