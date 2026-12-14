package com.elongatedorange.ophone.core.online;

import com.elongatedorange.ophone.protocol.Availability;
import com.elongatedorange.ophone.protocol.C2S;
import com.elongatedorange.ophone.protocol.ContactState;
import com.elongatedorange.ophone.protocol.ErrorCode;
import com.elongatedorange.ophone.protocol.S2C;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import java.util.function.IntFunction;

public final class Contacts {
    public enum RequestOutcome { NONE, PENDING, SENT, FAILED }

    private final OnlineClient client;
    private final BooleanSupplier visible;
    private List<S2C.Contact> contacts = List.of();
    private List<S2C.Contact> blocked = List.of();
    private final Set<Integer> pending = new HashSet<>();
    private ErrorCode lastError;
    private int requestId;
    private RequestOutcome requestOutcome = RequestOutcome.NONE;
    private Consumer<UUID> onCut;
    private final Map<UUID, Availability> statuses = new HashMap<>();

    Contacts(OnlineClient client, BooleanSupplier visible) {
        this.client = client;
        this.visible = visible;
    }

    public List<S2C.Contact> friends() {
        return withState(ContactState.FRIEND);
    }

    public List<S2C.Contact> incoming() {
        return withState(ContactState.INCOMING);
    }

    public List<S2C.Contact> outgoing() {
        return withState(ContactState.OUTGOING);
    }

    public List<S2C.Contact> blocked() {
        return visible.getAsBoolean() ? blocked : List.of();
    }

    public Availability availability(UUID uuid) {
        if (uuid == null || !visible.getAsBoolean() || !isFriend(uuid)) {
            return Availability.OFFLINE;
        }
        return statuses.getOrDefault(uuid, Availability.OFFLINE);
    }

    public Optional<String> nameOf(UUID uuid) {
        if (!visible.getAsBoolean()) {
            return Optional.empty();
        }
        for (List<S2C.Contact> list : List.of(contacts, blocked)) {
            for (S2C.Contact c : list) {
                if (uuid.equals(c.uuid())) {
                    return c.name() == null || c.name().isEmpty() ? Optional.empty() : Optional.of(c.name());
                }
            }
        }
        return Optional.empty();
    }

    public void request(String name) {
        int id = act(i -> new C2S.ContactRequest(i, name));
        requestId = id;
        requestOutcome = id != 0 ? RequestOutcome.PENDING : RequestOutcome.FAILED;
    }

    public RequestOutcome lastRequest() {
        return requestOutcome;
    }

    public void resetLastRequest() {
        requestOutcome = RequestOutcome.NONE;
        requestId = 0;
    }

    public void accept(UUID u) {
        act(id -> new C2S.ContactAccept(id, u));
    }

    public void decline(UUID u) {
        act(id -> new C2S.ContactDecline(id, u));
    }

    public void cancel(String name) {
        if (name != null && !name.isBlank()) {
            act(id -> new C2S.ContactCancel(id, name));
        }
    }

    public void remove(UUID u) {
        cut(u);
        act(id -> new C2S.ContactRemove(id, u));
    }

    public void block(UUID u) {
        cut(u);
        act(id -> new C2S.Block(id, u));
    }

    public void unblock(UUID u) {
        act(id -> new C2S.Unblock(id, u));
    }

    public Optional<ErrorCode> lastError() {
        return Optional.ofNullable(lastError);
    }

    void onCut(Consumer<UUID> listener) {
        onCut = listener;
    }

    private void cut(UUID u) {
        if (onCut != null && u != null) {
            onCut.accept(u);
        }
    }

    boolean isFriend(UUID uuid) {
        for (S2C.Contact c : contacts) {
            if (c.state() == ContactState.FRIEND && uuid.equals(c.uuid())) {
                return true;
            }
        }
        return false;
    }

    void handle(S2C m) {
        settleRequest(m);
        switch (m) {
            case S2C.Contacts c -> contacts = c.list() == null ? List.of() : List.copyOf(c.list());
            case S2C.Blocked b -> blocked = b.list() == null ? List.of() : List.copyOf(b.list());
            case S2C.ContactStatus s when s.uuid() != null && s.status() != null -> {
                if (s.status() == Availability.OFFLINE) statuses.remove(s.uuid());
                else statuses.put(s.uuid(), s.status());
            }
            case S2C.Ok ok when pending.remove(ok.re()) -> lastError = null;
            case S2C.Error e when e.re() != 0 && pending.remove(e.re()) -> lastError = e.code();
            default -> { }
        }
    }

    void connectionLost() {
        pending.clear();
        statuses.clear();
        if (requestOutcome == RequestOutcome.PENDING) {
            requestOutcome = RequestOutcome.FAILED;
            requestId = 0;
        }
    }

    private void settleRequest(S2C m) {
        if (requestOutcome != RequestOutcome.PENDING) {
            return;
        }
        switch (m) {
            case S2C.Ok ok when ok.re() == requestId -> requestOutcome = RequestOutcome.SENT;
            case S2C.Error e when e.re() == requestId -> requestOutcome =
                    e.code() == ErrorCode.RATE_LIMITED || e.code() == ErrorCode.LIMIT_REACHED
                            ? RequestOutcome.FAILED : RequestOutcome.SENT;
            default -> { return; }
        }
        requestId = 0;
    }

    void clear() {
        statuses.clear();
        contacts = List.of();
        blocked = List.of();
        pending.clear();
        lastError = null;
        resetLastRequest();
    }

    private int act(IntFunction<C2S> message) {
        int id = client.nextId();
        if (client.send(message.apply(id))) {
            pending.add(id);
            return id;
        }
        return 0;
    }

    private List<S2C.Contact> withState(ContactState s) {
        return visible.getAsBoolean() ? contacts.stream().filter(c -> c.state() == s).toList() : List.of();
    }
}
