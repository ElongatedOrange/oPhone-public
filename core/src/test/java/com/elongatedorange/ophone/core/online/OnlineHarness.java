package com.elongatedorange.ophone.core.online;

import com.elongatedorange.ophone.core.call.MediaEngine;
import com.elongatedorange.ophone.core.data.ClipIndex;
import com.elongatedorange.ophone.core.data.PhotoIndex;
import com.elongatedorange.ophone.core.data.ScoreStore;
import com.elongatedorange.ophone.core.data.Settings;
import com.elongatedorange.ophone.core.maps.WorldPos;
import com.elongatedorange.ophone.core.os.NotificationCenter;
import com.elongatedorange.ophone.protocol.C2S;
import com.elongatedorange.ophone.protocol.ContactState;
import com.elongatedorange.ophone.protocol.Limits;
import com.elongatedorange.ophone.protocol.S2C;
import java.net.URI;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Consumer;
import java.util.function.Supplier;

public final class OnlineHarness {
    public static final UUID ME = UUID.fromString("00000000-0000-0000-0000-00000000000a");

    public final FakeTransport transport = new FakeTransport();
    public final NotificationCenter notifications = new NotificationCenter(() -> false);
    public final PhotoIndex photos;
    public final ClipIndex clips;
    public final ScoreStore scores;
    public String playerName;
    public final Path accountsRoot;
    public Settings settings = Settings.defaults().withOnlineConsent(true);
    public String username = "Me";
    public long nowMillis = 1_000_000L;
    public Optional<WorldPos> position = Optional.empty();
    public boolean deferBackground;
    public MediaEngine engine;
    public final List<Runnable> pendingBackground = new ArrayList<>();
    public final OnlineClient client;
    public final Online online;

    public OnlineHarness(Path dir) {
        this(dir, new ScoreStore(dir.resolve("scores")));
    }

    public OnlineHarness(Path dir, ScoreStore scores) {
        this.scores = scores;
        this.photos = new PhotoIndex(dir.resolve("photos"));
        this.clips = new ClipIndex(dir.resolve("clips"));
        this.accountsRoot = dir.resolve("accounts");
        Supplier<OnlineGate> gate = () -> OnlineGate.evaluate(true, true, true, false, settings.onlineConsent());
        SessionProver prover = new SessionProver() {
            @Override
            public String username() {
                return username;
            }

            @Override
            public void prove(String serverId, Consumer<Boolean> done) {
                done.accept(true);
            }
        };
        this.client = new OnlineClient(transport, prover, URI.create("ws://localhost:8787/ws"), VERSION,
                Runnable::run, gate);
        this.online = new Online(client, gate, accountsRoot, photos, notifications,
                change -> settings = change.apply(settings), () -> nowMillis, this::background, () -> settings,
                () -> engine, scores, () -> playerName != null ? playerName : username, () -> position);
        online.setClips(clips);
    }

    private <T> void background(Supplier<T> work, Consumer<Optional<T>> then) {
        Runnable job = () -> {
            Optional<T> value;
            try {
                value = Optional.ofNullable(work.get());
            } catch (RuntimeException e) {
                value = Optional.empty();
            }
            then.accept(value);
        };
        if (deferBackground) {
            pendingBackground.add(job);
        } else {
            job.run();
        }
    }

    public void runBackground() {
        while (!pendingBackground.isEmpty()) {
            pendingBackground.remove(0).run();
        }
    }

    public static final String VERSION = Limits.E2E_SINCE;

    public static S2C.AccountKey key(UUID who, com.elongatedorange.ophone.core.secure.PublicIdentity key) {
        return SecureKeysTest.entry(who, key);
    }

    public void login(UUID account) {
        online.tick();
        transport.open();
        transport.receive(new S2C.Welcome(account, username, "tok"));
    }

    public void login() {
        login(ME);
    }

    public void receive(S2C m) {
        transport.receive(m);
    }

    public void friends(UUID... uuids) {
        List<S2C.Contact> list = new ArrayList<>();
        for (UUID u : uuids) {
            list.add(new S2C.Contact(u, "Friend-" + u.toString().substring(0, 4), ContactState.FRIEND));
        }
        receive(new S2C.Contacts(list));
    }

    public void tick(int n) {
        for (int i = 0; i < n; i++) {
            online.tick();
        }
    }

    public List<C2S> sent() {
        return transport.sentMessages();
    }

    public <T extends C2S> List<T> sent(Class<T> type) {
        return sent().stream().filter(type::isInstance).map(type::cast).toList();
    }
}
