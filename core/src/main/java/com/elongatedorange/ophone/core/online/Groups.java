package com.elongatedorange.ophone.core.online;

import com.elongatedorange.ophone.core.data.FileStoreIO;
import com.elongatedorange.ophone.protocol.C2S;
import com.elongatedorange.ophone.protocol.Codec;
import com.elongatedorange.ophone.protocol.ErrorCode;
import com.elongatedorange.ophone.protocol.Limits;
import com.elongatedorange.ophone.protocol.ProtocolException;
import com.elongatedorange.ophone.protocol.S2C;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.BooleanSupplier;

public final class Groups {
    static final String FILE = "groups.json";

    private final OnlineClient client;
    private final BooleanSupplier visible;
    private final Set<Integer> pending = new HashSet<>();
    private List<S2C.Group> groups = List.of();
    private Path file;
    private int createId;
    private Contacts.RequestOutcome createOutcome = Contacts.RequestOutcome.NONE;
    private UUID made;
    private ErrorCode lastError;
    private long version;

    Groups(OnlineClient client, BooleanSupplier visible) {
        this.client = client;
        this.visible = visible;
    }

    public List<S2C.Group> list() {
        return visible.getAsBoolean() ? groups : List.of();
    }

    public long version() {
        return version;
    }

    public Optional<S2C.Group> find(UUID id) {
        for (S2C.Group g : list()) {
            if (g.id().equals(id)) {
                return Optional.of(g);
            }
        }
        return Optional.empty();
    }

    public boolean isGroup(UUID id) {
        return id != null && find(id).isPresent();
    }

    public boolean has(UUID group, UUID who) {
        return find(group).map(g -> g.members().stream().anyMatch(m -> m.uuid().equals(who))).orElse(false);
    }

    public Optional<String> memberName(UUID group, UUID who) {
        return find(group).flatMap(g -> g.members().stream().filter(m -> m.uuid().equals(who)).findFirst())
                .map(S2C.GroupMember::name).filter(n -> n != null && !n.isEmpty());
    }

    public static boolean validTitle(String title) {
        return title != null && !title.isBlank() && title.equals(title.strip())
                && title.length() <= Limits.GROUP_TITLE_MAX && MessageStore.showable(title);
    }

    public boolean create(String title, List<UUID> members) {
        if (!validTitle(title) || members.isEmpty() || members.size() > Limits.GROUP_MEMBERS_MAX - 1) {
            return false;
        }
        int id = client.nextId();
        made = null;
        if (!client.send(new C2S.GroupCreate(id, title, List.copyOf(members)))) {
            createOutcome = Contacts.RequestOutcome.FAILED;
            return false;
        }
        createId = id;
        createOutcome = Contacts.RequestOutcome.PENDING;
        return true;
    }

    public Contacts.RequestOutcome lastCreate() {
        return createOutcome;
    }

    public Optional<UUID> made() {
        return Optional.ofNullable(made);
    }

    public void resetLastCreate() {
        createOutcome = Contacts.RequestOutcome.NONE;
        createId = 0;
        made = null;
    }

    public Optional<ErrorCode> lastError() {
        return Optional.ofNullable(lastError);
    }

    public boolean add(UUID group, UUID who) {
        return act(new C2S.GroupAdd(client.nextId(), group, who));
    }

    public boolean leave(UUID group) {
        return act(new C2S.GroupLeave(client.nextId(), group));
    }

    public boolean rename(UUID group, String title) {
        return validTitle(title) && act(new C2S.GroupRename(client.nextId(), group, title));
    }

    private boolean act(C2S message) {
        int id = switch (message) {
            case C2S.GroupAdd m -> m.id();
            case C2S.GroupLeave m -> m.id();
            case C2S.GroupRename m -> m.id();
            default -> 0;
        };
        if (!client.send(message)) {
            return false;
        }
        pending.add(id);
        return true;
    }

    void handle(S2C m) {
        switch (m) {
            case S2C.Groups g -> {
                groups = g.list() == null ? List.of() : List.copyOf(g.list());
                version++;
                save();
            }
            case S2C.GroupMade g when createOutcome == Contacts.RequestOutcome.PENDING && g.re() == createId -> {
                made = g.group();
                createOutcome = Contacts.RequestOutcome.SENT;
                createId = 0;
            }
            case S2C.Error e when createOutcome == Contacts.RequestOutcome.PENDING && e.re() == createId -> {
                createOutcome = Contacts.RequestOutcome.FAILED;
                lastError = e.code();
                createId = 0;
            }
            case S2C.Ok ok when pending.remove(ok.re()) -> lastError = null;
            case S2C.Error e when e.re() != 0 && pending.remove(e.re()) -> lastError = e.code();
            default -> { }
        }
    }

    void connectionLost() {
        pending.clear();
        if (createOutcome == Contacts.RequestOutcome.PENDING) {
            createOutcome = Contacts.RequestOutcome.FAILED;
            createId = 0;
        }
    }

    void bind(Path accountDir) {
        file = accountDir == null ? null : accountDir.resolve(FILE);
        groups = List.of();
        pending.clear();
        lastError = null;
        resetLastCreate();
        version++;
        if (file == null || !Files.isRegularFile(file)) {
            return;
        }
        try {
            if (Codec.decodeS2C(Files.readString(file)) instanceof S2C.Groups known && known.list() != null) {
                groups = List.copyOf(known.list());
            }
        } catch (IOException | ProtocolException | RuntimeException e) {
            groups = List.of();
        }
    }

    private void save() {
        if (file == null) {
            return;
        }
        try {
            FileStoreIO.writeAtomically(file, Codec.encode(new S2C.Groups(groups)).getBytes(StandardCharsets.UTF_8));
        } catch (IOException | RuntimeException e) {
            version++;
        }
    }
}
