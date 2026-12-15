package com.elongatedorange.ophone.core.online;

import com.elongatedorange.ophone.protocol.ErrorCode;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.function.Function;
import java.util.function.UnaryOperator;

final class OgList<T> {
    private List<T> items = List.of();
    private String next;
    private Og.Load load = Og.Load.IDLE;
    private ErrorCode error;
    private int request;
    private boolean replacing;
    private Og.Page<T> page;

    Og.Page<T> page() {
        if (page == null) {
            page = new Og.Page<>(load, items, next != null, error);
        }
        return page;
    }

    List<T> items() {
        return items;
    }

    String next() {
        return next;
    }

    boolean loaded() {
        return load == Og.Load.READY || !items.isEmpty();
    }

    boolean refreshing() {
        return request != 0 && replacing;
    }

    boolean canExtend() {
        return request == 0 && next != null;
    }

    void begin(int id, boolean replace) {
        request = id;
        replacing = replace;
        load = Og.Load.LOADING;
        error = null;
        page = null;
    }

    boolean owns(int id) {
        return id != 0 && request == id;
    }

    void arrived(List<T> fresh, String cursor, Function<T, ?> key) {
        List<T> all = new ArrayList<>(replacing ? List.of() : items);
        Set<Object> seen = new HashSet<>();
        for (T item : all) {
            seen.add(key.apply(item));
        }
        for (T item : fresh == null ? List.<T>of() : fresh) {
            if (item != null && seen.add(key.apply(item))) {
                all.add(item);
            }
        }
        items = List.copyOf(all);
        next = cursor;
        request = 0;
        load = Og.Load.READY;
        error = null;
        page = null;
    }

    void fail(ErrorCode code) {
        request = 0;
        load = Og.Load.FAILED;
        error = code;
        page = null;
    }

    void edit(UnaryOperator<List<T>> change) {
        List<T> changed = change.apply(items);
        if (changed != items) {
            items = List.copyOf(changed);
            page = null;
        }
    }
}
