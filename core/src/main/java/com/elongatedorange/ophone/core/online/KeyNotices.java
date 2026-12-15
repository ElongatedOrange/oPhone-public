package com.elongatedorange.ophone.core.online;

import com.elongatedorange.ophone.protocol.Limits;
import com.elongatedorange.ophone.protocol.S2C;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.function.LongSupplier;
import java.util.function.Supplier;

final class KeyNotices {
    static final String CODE_CHANGED = "'s security code changed. If they did not reinstall oPhone, compare codes "
            + "before sharing anything private.";
    static final String SENT_RECENTLY = " Messages you sent recently may not have reached them.";
    static final long QUEUED_FOR_MILLIS = Limits.QUEUE_TTL_DAYS * 24L * 60 * 60_000L;

    private final SecureKeys keys;
    private final Contacts contacts;
    private final Groups groups;
    private final Supplier<MessageStore> usableStore;
    private final LongSupplier nowMillis;

    KeyNotices(SecureKeys keys, Contacts contacts, Groups groups, Supplier<MessageStore> usableStore,
               LongSupplier nowMillis) {
        this.keys = keys;
        this.contacts = contacts;
        this.groups = groups;
        this.usableStore = usableStore;
        this.nowMillis = nowMillis;
    }

    void write() {
        Set<UUID> due = keys.noticesDue();
        MessageStore s = due.isEmpty() ? null : usableStore.get();
        if (s == null) {
            return;
        }
        long at = nowMillis.getAsLong();
        for (UUID who : due) {
            List<UUID> threads = new ArrayList<>();
            String name = contacts.nameOf(who).orElse(null);
            if (contacts.isFriend(who) || !s.thread(who).isEmpty()) {
                threads.add(who);
            } else {
                for (S2C.Group group : groups.list()) {
                    if (groups.has(group.id(), who)) {
                        threads.add(group.id());
                        name = name != null ? name : groups.memberName(group.id(), who).orElse(null);
                    }
                }
            }
            String line = (name == null ? Messenger.UNKNOWN : name) + CODE_CHANGED;
            boolean written = !threads.isEmpty();
            for (UUID thread : threads) {
                String whole = sentRecently(s, thread, at) ? line + SENT_RECENTLY : line;
                written &= s.add(thread, ChatMessage.system("key-" + UUID.randomUUID(), at, whole), null)
                        == MessageStore.Appended.SAVED;
            }
            if (written) {
                keys.noticed(who);
            }
        }
    }

    private static boolean sentRecently(MessageStore s, UUID thread, long now) {
        for (ChatMessage m : s.thread(thread)) {
            if (m.mine() && m.status() != ChatMessage.Status.FAILED && now - m.at() <= QUEUED_FOR_MILLIS) {
                return true;
            }
        }
        return false;
    }
}
