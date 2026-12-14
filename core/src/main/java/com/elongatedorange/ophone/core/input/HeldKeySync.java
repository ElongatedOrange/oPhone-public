package com.elongatedorange.ophone.core.input;

import java.util.HashSet;
import java.util.Set;

public final class HeldKeySync<K> {
    public enum Action { NONE, RELEASE, PRESS }

    private final Set<K> phoneRouted = new HashSet<>();
    private final Set<K> heldOver = new HashSet<>();

    public Action update(K key, Route route, boolean bindingDown, boolean physicallyDown, boolean restorable,
                         boolean phoneFocused) {
        if (!physicallyDown) heldOver.remove(key);
        if (route == Route.PHONE) {
            phoneRouted.add(key);
            heldOver.remove(key);
            return bindingDown ? Action.RELEASE : Action.NONE;
        }
        boolean returning = phoneRouted.remove(key);
        if (returning && physicallyDown && phoneFocused) {
            heldOver.add(key);
            return Action.NONE;
        }
        return returning && restorable && physicallyDown && !bindingDown ? Action.PRESS : Action.NONE;
    }

    public boolean heldOver(K key) {
        return heldOver.contains(key);
    }

    public void released(K key) {
        heldOver.remove(key);
    }

    public void clear() {
        phoneRouted.clear();
        heldOver.clear();
    }
}
