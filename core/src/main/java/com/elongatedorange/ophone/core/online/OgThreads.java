package com.elongatedorange.ophone.core.online;

import com.elongatedorange.ophone.protocol.S2C;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.function.UnaryOperator;

final class OgThreads {
    record Removed(String postId, int count) {}

    private final Map<String, OgList<S2C.OgComment>> byPost = new HashMap<>();

    OgList<S2C.OgComment> of(String postId) {
        return byPost.get(postId);
    }

    OgList<S2C.OgComment> open(String postId) {
        return byPost.computeIfAbsent(postId, k -> new OgList<>());
    }

    S2C.OgComment find(String commentId) {
        for (OgList<S2C.OgComment> list : byPost.values()) {
            for (S2C.OgComment c : list.items()) {
                if (Objects.equals(c.id(), commentId)) {
                    return c;
                }
            }
        }
        return null;
    }

    void add(String postId, S2C.OgComment added) {
        OgList<S2C.OgComment> list = byPost.get(postId);
        if (list == null || !list.loaded()) {
            return;
        }
        list.edit(items -> {
            int at = items.size();
            for (int i = 0; i < items.size(); i++) {
                S2C.OgComment c = items.get(i);
                if (Objects.equals(c.id(), added.id())) {
                    return items;
                }
                if (added.parent() != null
                        && (added.parent().equals(c.id()) || added.parent().equals(c.parent()))) {
                    at = i + 1;
                }
            }
            if (added.parent() == null) {
                at = items.size();
            }
            List<S2C.OgComment> changed = new ArrayList<>(items);
            changed.add(at, added);
            return changed;
        });
    }

    Removed remove(String commentId) {
        for (Map.Entry<String, OgList<S2C.OgComment>> e : byPost.entrySet()) {
            OgList<S2C.OgComment> list = e.getValue();
            List<S2C.OgComment> kept = list.items().stream()
                    .filter(c -> !commentId.equals(c.id()) && !commentId.equals(c.parent())).toList();
            int count = list.items().size() - kept.size();
            if (count > 0) {
                list.edit(items -> kept);
                return new Removed(e.getKey(), count);
            }
        }
        return null;
    }

    List<Removed> removeBy(UUID author) {
        List<Removed> all = new ArrayList<>();
        for (Map.Entry<String, OgList<S2C.OgComment>> e : byPost.entrySet()) {
            OgList<S2C.OgComment> list = e.getValue();
            List<String> theirs = list.items().stream().filter(c -> author.equals(c.author()))
                    .map(S2C.OgComment::id).toList();
            List<S2C.OgComment> kept = list.items().stream()
                    .filter(c -> !theirs.contains(c.id()) && !theirs.contains(c.parent())).toList();
            int count = list.items().size() - kept.size();
            if (count > 0) {
                list.edit(items -> kept);
                all.add(new Removed(e.getKey(), count));
            }
        }
        return all;
    }

    void change(String commentId, UnaryOperator<S2C.OgComment> change) {
        for (OgList<S2C.OgComment> list : byPost.values()) {
            list.edit(items -> {
                for (int i = 0; i < items.size(); i++) {
                    if (Objects.equals(items.get(i).id(), commentId)) {
                        S2C.OgComment fresh = change.apply(items.get(i));
                        if (fresh == items.get(i)) {
                            return items;
                        }
                        List<S2C.OgComment> changed = new ArrayList<>(items);
                        changed.set(i, fresh);
                        return changed;
                    }
                }
                return items;
            });
        }
    }

    void clear() {
        byPost.clear();
    }
}
