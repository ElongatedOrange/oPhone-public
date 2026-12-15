package com.elongatedorange.ophone.core.apps.og;

import com.elongatedorange.ophone.core.online.Og;

final class OgEmptyPages {
    private int asked;

    boolean ask(Og.Page<?> page, Runnable more) {
        if (!page.items().isEmpty() || !page.more()) {
            asked = 0;
            return false;
        }
        if (page.load() != Og.Load.READY) {
            return false;
        }
        if (asked < OgUi.AUTO_PAGES) {
            asked++;
            more.run();
            return false;
        }
        return true;
    }

    boolean stuck(Og.Page<?> page) {
        return page.items().isEmpty() && page.more() && page.load() == Og.Load.READY && asked >= OgUi.AUTO_PAGES;
    }

    void again(Runnable more) {
        asked = 0;
        more.run();
    }

    void reset() {
        asked = 0;
    }
}
