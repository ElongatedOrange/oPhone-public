package com.elongatedorange.ophone.core.online;

import com.elongatedorange.ophone.protocol.OgKind;
import com.elongatedorange.ophone.protocol.OgScope;
import com.elongatedorange.ophone.protocol.S2C;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Consumer;
import java.util.function.UnaryOperator;

final class OgPosts {
    private record Feed(OgKind kind, OgScope scope) {}

    private final Map<Feed, OgList<S2C.OgPost>> feeds = new HashMap<>();
    private final Map<UUID, OgList<S2C.OgPost>> profiles = new HashMap<>();
    private final Map<String, S2C.OgPost> known = new HashMap<>();
    private final Set<String> gone = new HashSet<>();
    private final Consumer<String> lost;

    OgPosts(Consumer<String> lost) {
        this.lost = lost;
    }

    OgList<S2C.OgPost> feed(OgKind kind, OgScope scope) {
        return feeds.get(new Feed(kind, scope));
    }

    OgList<S2C.OgPost> openFeed(OgKind kind, OgScope scope) {
        return feeds.computeIfAbsent(new Feed(kind, scope), k -> new OgList<>());
    }

    OgList<S2C.OgPost> profile(UUID who) {
        return profiles.get(who);
    }

    OgList<S2C.OgPost> openProfile(UUID who) {
        return profiles.computeIfAbsent(who, k -> new OgList<>());
    }

    S2C.OgPost get(String id) {
        return known.get(id);
    }

    boolean gone(String id) {
        return gone.contains(id);
    }

    List<S2C.OgPost> remember(List<S2C.OgPost> arrived) {
        List<S2C.OgPost> kept = new ArrayList<>();
        for (S2C.OgPost p : arrived == null ? List.<S2C.OgPost>of() : arrived) {
            if (p == null || p.id() == null) {
                continue;
            }
            kept.add(p);
            gone.remove(p.id());
            if (known.put(p.id(), p) != null) {
                everyList(items -> swapped(items, p));
            }
        }
        return kept;
    }

    void lose(String id) {
        gone.add(id);
        lost.accept(id);
        if (known.remove(id) != null) {
            everyList(items -> items.stream().anyMatch(p -> p.id().equals(id))
                    ? items.stream().filter(p -> !p.id().equals(id)).toList() : items);
        }
    }

    void loseAuthor(UUID who) {
        List<String> theirs = known.values().stream().filter(p -> who.equals(p.author())).map(S2C.OgPost::id)
                .toList();
        theirs.forEach(this::lose);
        profiles.remove(who);
    }

    void change(String id, UnaryOperator<S2C.OgPost> change) {
        S2C.OgPost old = known.get(id);
        if (old == null) {
            return;
        }
        S2C.OgPost fresh = change.apply(old);
        if (fresh != old) {
            known.put(id, fresh);
            everyList(items -> swapped(items, fresh));
        }
    }

    void clear() {
        feeds.clear();
        profiles.clear();
        known.clear();
        gone.clear();
    }

    private void everyList(UnaryOperator<List<S2C.OgPost>> change) {
        feeds.values().forEach(list -> list.edit(change));
        profiles.values().forEach(list -> list.edit(change));
    }

    private static List<S2C.OgPost> swapped(List<S2C.OgPost> items, S2C.OgPost fresh) {
        for (int i = 0; i < items.size(); i++) {
            if (items.get(i).id().equals(fresh.id()) && !items.get(i).equals(fresh)) {
                List<S2C.OgPost> changed = new ArrayList<>(items);
                changed.set(i, fresh);
                return changed;
            }
        }
        return items;
    }
}
