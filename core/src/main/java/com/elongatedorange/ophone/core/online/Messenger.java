package com.elongatedorange.ophone.core.online;

import com.elongatedorange.ophone.core.data.ClipIndex;
import com.elongatedorange.ophone.core.data.PhotoIndex;
import com.elongatedorange.ophone.core.online.ChatMessage.Status;
import com.elongatedorange.ophone.core.os.Notification;
import com.elongatedorange.ophone.core.os.NotificationCenter;
import com.elongatedorange.ophone.core.secure.BlobSeal;
import com.elongatedorange.ophone.core.ui.ImageSize;
import com.elongatedorange.ophone.protocol.C2S;
import com.elongatedorange.ophone.protocol.Card;
import com.elongatedorange.ophone.protocol.Cards;
import com.elongatedorange.ophone.protocol.Limits;
import com.elongatedorange.ophone.protocol.MessageHint;
import com.elongatedorange.ophone.protocol.ProtocolException;
import com.elongatedorange.ophone.protocol.S2C;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Base64;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.Consumer;
import java.util.function.LongSupplier;
import java.util.function.Supplier;

public final class Messenger {
    static final int SEND_TIMEOUT_TICKS = Outbox.SEND_TIMEOUT_TICKS;
    static final String APP_ID = "messages";
    static final String PHOTO_UNAVAILABLE = "Photo unavailable";
    static final String SAVE_FAILED = "Couldn't save messages. Check disk space.";
    static final String SHARED_A_LOCATION = " shared a location", SHARED_A_POST = " shared a post";
    static final String VIDEO = "Video", VIDEO_UNAVAILABLE = "Video unavailable";
    static final String VIDEO_NOT_SENT = "Couldn't send video", VIDEO_TOO_LONG = "Try a shorter one.";
    static final String UNKNOWN = "Unknown player";
    static final String COULD_NOT_READ = "Could not read this message";
    static final String COULD_NOT_READ_VIDEO = "Could not read this video";
    static final String COULD_NOT_VERIFY = "Could not verify this message";

    public interface DuelSink {
        boolean receive(UUID from, long at, Card.Duel card);
    }

    interface PlaceSink {
        void received(UUID from, long at, Card card, String sealId);
    }

    private final OnlineClient client;
    private final Contacts contacts;
    private final Groups groups;
    private final Supplier<MessageStore> boundStore;
    private final Supplier<MessageStore> usableStore;
    private final Supplier<UUID> account;
    private final PhotoIndex photos;
    private final NotificationCenter notifications;
    private final LongSupplier nowMillis;
    private final Online.Background background;
    private final SecureKeys keys;

    private final SealedMessages sealed;
    private final Outbox outbox;
    private final KeyNotices keyNotices;
    private final WaitingMessages waiting = new WaitingMessages();
    private boolean reopening;
    private final Set<String> preparing = new HashSet<>();
    private final Set<String> unsendable = new HashSet<>();
    private UUID openThread;
    private boolean saveFailureShown;
    private int reportId;
    private Contacts.RequestOutcome reportOutcome = Contacts.RequestOutcome.NONE;

    private DuelSink duelSink;
    private PlaceSink placeSink;

    private ClipIndex clips = ClipIndex.none();
    private final Map<String, Incoming> incoming = new HashMap<>();
    private final Map<String, Long> writtenAt = new HashMap<>();

    private static final class Incoming {
        final S2C.Message message;
        final String localId;
        final byte[] key;
        final ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        int next;

        Incoming(S2C.Message message, String localId, byte[] key) {
            this.message = message;
            this.localId = localId;
            this.key = key;
        }

        int most() {
            return key == null ? Limits.VIDEO_MAX_BYTES : Limits.SEALED_VIDEO_MAX_BYTES;
        }
    }

    private record Opened(byte[] video, byte[] poster) {}

    Messenger(OnlineClient client, Contacts contacts, Groups groups, Supplier<MessageStore> boundStore,
              Supplier<MessageStore> usableStore, Supplier<UUID> account, PhotoIndex photos,
              NotificationCenter notifications, LongSupplier nowMillis, Online.Background background,
              SecureKeys keys, SealedMessages sealed) {
        this.client = client;
        this.contacts = contacts;
        this.groups = groups;
        this.boundStore = boundStore;
        this.usableStore = usableStore;
        this.account = account;
        this.photos = photos;
        this.notifications = notifications;
        this.nowMillis = nowMillis;
        this.background = background;
        this.keys = keys;
        this.sealed = sealed;
        this.outbox = new Outbox(client, groups, keys, sealed, boundStore);
        this.keyNotices = new KeyNotices(keys, contacts, groups, usableStore, nowMillis);
        keys.onChange((who, change) -> keyNotices.write());
    }

    void bind(Path accountDir) {
        waiting.bind(accountDir);
    }

    public void sendText(UUID to, String text) {
        MessageStore s = usableStore.get();
        if (s == null || text == null || text.isBlank() || text.length() > Limits.TEXT_MAX) {
            return;
        }
        ChatMessage m = new ChatMessage(UUID.randomUUID().toString(), true, nowMillis.getAsLong(), text, null,
                Status.SENDING);
        if (saved(s.add(to, m, null))) {
            outbox.post(Outbox.Parcel.words(to, m.id(), text, null));
        }
    }

    public void sendCard(UUID to, Card card, Consumer<Boolean> accepted) {
        boolean allowed = card instanceof Card.Duel || card instanceof Card.OgPost;
        if (!(allowed && trySendCard(to, card, accepted)) && accepted != null) {
            accepted.accept(false);
        }
    }

    boolean trySendCard(UUID to, Card card, Consumer<Boolean> accepted) {
        return postCard(to, card, accepted) != null;
    }

    String postCard(UUID to, Card card, Consumer<Boolean> accepted) {
        MessageStore s = usableStore.get();
        if (s == null || to == null || card == null || !contacts.isFriend(to)) {
            return null;
        }
        String text = canonical(card);
        if (text == null) {
            return null;
        }
        String id = UUID.randomUUID().toString();
        boolean kept = !(card instanceof Card.Duel);
        if (kept && !saved(s.add(to, ChatMessage.ofCard(id, true, nowMillis.getAsLong(), Status.SENDING, text),
                null))) {
            return null;
        }
        return outbox.post(Outbox.Parcel.card(to, id, text, accepted, kept)) ? id : null;
    }

    public void setDuelSink(DuelSink sink) {
        duelSink = sink;
    }

    void setPlaceSink(PlaceSink sink) {
        placeSink = sink;
    }

    public void sendPhoto(UUID to, String photoId) {
        UUID startedFor = account.get();
        if (usableStore.get() == null || startedFor == null || photoId == null) {
            return;
        }
        String id = UUID.randomUUID().toString();
        long at = nowMillis.getAsLong();
        prepare(photoId, jpeg -> {
            MessageStore s = usableStore.get();
            if (s == null || !startedFor.equals(account.get())) {
                return;
            }
            if (jpeg.isEmpty()) {
                saved(s.add(to, new ChatMessage(id, true, at, "", null, Status.FAILED, photoId, false), null));
                return;
            }
            if (saved(s.add(to, new ChatMessage(id, true, at, "", null, Status.SENDING, photoId, false),
                    jpeg.get()))) {
                outbox.post(Outbox.Parcel.words(to, id, null, jpeg.get()));
            }
        });
    }

    void setClips(ClipIndex index) {
        clips = index == null ? ClipIndex.none() : index;
    }

    public void sendVideo(UUID to, String clipId) {
        UUID startedFor = account.get();
        ClipIndex index = clips;
        if (usableStore.get() == null || startedFor == null || clipId == null || to == null) {
            return;
        }
        String id = UUID.randomUUID().toString();
        long at = nowMillis.getAsLong();
        background.run(() -> index.path(clipId).flatMap(ClipShrink::toSendable).orElse(null), made -> {
            MessageStore s = usableStore.get();
            if (s == null || !startedFor.equals(account.get())) {
                return;
            }
            if (made.isEmpty()) {
                notifications.post(new Notification(APP_ID, VIDEO_NOT_SENT, VIDEO_TOO_LONG, nowMillis.getAsLong(),
                        Notification.thread(to)));
                return;
            }
            ChatMessage m = new ChatMessage(id, true, at, "", null, Status.SENDING);
            if (saved(s.add(to, m, made.get().poster(), made.get().video()))) {
                outbox.post(Outbox.Parcel.video(to, id, made.get().video()));
            }
        });
    }

    public List<UUID> withoutEncryption(UUID thread) {
        return thread == null ? List.of() : sealed.withoutEncryption(thread);
    }

    public void retry(UUID to, String id) {
        MessageStore s = usableStore.get();
        if (s == null || preparing.contains(id)) {
            return;
        }
        ChatMessage m = find(s, to, id);
        if (m == null || !m.mine() || m.status() != Status.FAILED || m.card() != null) {
            return;
        }
        if (m.videoFile() != null) {
            byte[] video = null;
            Optional<Path> path = s.videoPath(to, m.videoFile());
            try {
                video = path.isPresent() ? Files.readAllBytes(path.get()) : null;
            } catch (IOException | RuntimeException e) {
                video = null;
            }
            if (video == null || !MessageStore.isClip(video)) {
                unsendable.add(id);
                return;
            }
            resend(s, Outbox.Parcel.video(to, id, video));
            return;
        }
        if (m.photoId() == null) {
            if (m.photoFile() != null || m.text().isEmpty()) {
                unsendable.add(id);
                return;
            }
            resend(s, Outbox.Parcel.words(to, id, m.text(), null));
            return;
        }
        UUID startedFor = account.get();
        preparing.add(id);
        prepare(m.photoId(), jpeg -> {
            preparing.remove(id);
            MessageStore now = usableStore.get();
            if (now == null || !startedFor.equals(account.get())) {
                return;
            }
            if (jpeg.isEmpty()) {
                unsendable.add(id);
                return;
            }
            ChatMessage still = find(now, to, id);
            if (still == null || still.status() != Status.FAILED) {
                return;
            }
            resend(now, Outbox.Parcel.words(to, id, still.text().isEmpty() ? null : still.text(), jpeg.get()));
        });
    }

    private void resend(MessageStore s, Outbox.Parcel parcel) {
        s.annotate(parcel.to(), parcel.id(), null);
        s.setStatus(parcel.to(), parcel.id(), Status.SENDING, null);
        outbox.post(parcel);
    }

    public void report(UUID about, String reason) {
        MessageStore s = usableStore.get();
        UUID me = account.get();
        if (s == null || me == null) {
            return;
        }
        String r = reason == null ? "" : reason;
        if (r.length() > Limits.REPORT_REASON_MAX) {
            r = r.substring(0, Limits.REPORT_REASON_MAX);
        }
        List<ChatMessage> thread = s.thread(about).stream().filter(m -> m.card() == null && !m.system()).toList();
        List<C2S.ReportedMessage> attached = new ArrayList<>();
        for (ChatMessage m : thread.subList(Math.max(0, thread.size() - Limits.REPORT_MAX_MESSAGES), thread.size())) {
            boolean hadPhoto = m.photoFile() != null || m.photoId() != null || m.photoRejected();
            attached.add(new C2S.ReportedMessage(m.mine() ? me : about, m.at(), m.text(), hadPhoto));
        }
        int id = client.nextId();
        if (client.send(new C2S.Report(id, about, r, attached))) {
            reportId = id;
            reportOutcome = Contacts.RequestOutcome.PENDING;
        } else {
            reportId = 0;
            reportOutcome = Contacts.RequestOutcome.FAILED;
        }
    }

    public Contacts.RequestOutcome lastReport() {
        return reportOutcome;
    }

    public void resetLastReport() {
        reportOutcome = Contacts.RequestOutcome.NONE;
        reportId = 0;
    }

    public boolean photoUnsendable(String id) {
        return unsendable.contains(id);
    }

    public void setOpenThread(UUID peerOrNull) {
        openThread = peerOrNull;
    }

    void tick() {
        sealed.acknowledgeMembers(usableStore.get());
        keyNotices.write();
        openWaiting();
        outbox.tick();
    }

    private void openWaiting() {
        MessageStore s = waiting.senders().isEmpty() ? null : usableStore.get();
        if (s == null) {
            return;
        }
        for (UUID from : waiting.senders()) {
            if (keys.held(from)) {
                continue;
            }
            for (S2C.Message message : waiting.take(from)) {
                s.remove(threadOf(message), WaitingMessages.LINE_ID + message.serverMsgId());
                reopening = true;
                try {
                    receive(message);
                } finally {
                    reopening = false;
                }
            }
        }
    }

    private void ack(String serverMsgId) {
        if (!reopening) {
            client.send(new C2S.Ack(serverMsgId));
        }
    }

    private void keepWaiting(MessageStore s, S2C.Message msg) {
        String id = msg.serverMsgId();
        boolean kept = msg.video() == null && (waiting.has(id) || waiting.keep(msg));
        String name = msg.group() != null ? groups.memberName(msg.group(), msg.from()).orElse(UNKNOWN)
                : contacts.nameOf(msg.from()).orElse(UNKNOWN);
        String line = WaitingMessages.line(name);
        ChatMessage m = ChatMessage.system(WaitingMessages.LINE_ID + id, Math.min(msg.at(), nowMillis.getAsLong()),
                line).from(msg.group() != null ? msg.from().toString() : null);
        MessageStore.Appended result = s.add(threadOf(msg), m, null);
        if (!saved(result)) {
            return;
        }
        if (result == MessageStore.Appended.SAVED) {
            announce(msg, line);
        }
        if (kept) {
            ack(id);
        }
    }

    void connectionChanged(OnlineStatus status) {
        if (status != OnlineStatus.ONLINE) {
            failAllInFlight();
            if (reportOutcome == Contacts.RequestOutcome.PENDING) {
                reportOutcome = Contacts.RequestOutcome.FAILED;
                reportId = 0;
            }
        }
    }

    void reset() {
        failAllInFlight();
        incoming.clear();
        writtenAt.clear();
        preparing.clear();
        unsendable.clear();
        openThread = null;
        resetLastReport();
    }

    void handle(S2C m) {
        switch (m) {
            case S2C.Sent sent -> outbox.sent(sent);
            case S2C.SendFailed f -> outbox.refused(f);
            case S2C.Keys told -> outbox.release();
            case S2C.Groups told -> sealed.acknowledgeMembers(usableStore.get());
            case S2C.Message msg -> receive(msg);
            case S2C.BlobPart part -> part(part);
            case S2C.Ok ok when reportOutcome == Contacts.RequestOutcome.PENDING && ok.re() == reportId -> {
                reportOutcome = Contacts.RequestOutcome.SENT;
                reportId = 0;
            }
            case S2C.Error e when reportOutcome == Contacts.RequestOutcome.PENDING && e.re() == reportId -> {
                reportOutcome = Contacts.RequestOutcome.FAILED;
                reportId = 0;
            }
            default -> { }
        }
    }

    private static String canonical(Card card) {
        try {
            String text = Cards.encode(card);
            return Cards.encode(Cards.decode(text)).equals(text) ? text : null;
        } catch (ProtocolException | RuntimeException e) {
            return null;
        }
    }

    private static Card decodeCard(String text) {
        try {
            return text == null ? null : Cards.decode(text);
        } catch (ProtocolException | RuntimeException e) {
            return null;
        }
    }

    private void finish(S2C.Message msg) {
        Long written = writtenAt.remove(msg.serverMsgId());
        if (written != null) {
            sealed.taken(msg.from(), msg.sealId(), written);
        }
        ack(msg.serverMsgId());
    }

    private void receiveCard(MessageStore s, S2C.Message msg, String localId, Card card) {
        if (card instanceof Card.Duel duel) {
            boolean done = true;
            if (duelSink != null) {
                try {
                    done = duelSink.receive(msg.from(), msg.at(), duel);
                } catch (RuntimeException e) {
                    done = false;
                }
            }
            if (done) {
                finish(msg);
            }
            return;
        }
        String text = canonical(card);
        if (text == null || !MessageStore.storableCard(text)) {
            finish(msg);
            return;
        }
        MessageStore.Appended result = s.add(msg.from(), ChatMessage.ofCard(localId, false, msg.at(),
                Status.RECEIVED, text).withPlain(msg.sealed() == null), null);
        if (!saved(result)) {
            return;
        }
        if (result == MessageStore.Appended.SAVED) {
            if (!msg.from().equals(openThread)) {
                String name = contacts.nameOf(msg.from()).orElse("Unknown player");
                String what = card instanceof Card.OgPost ? SHARED_A_POST : SHARED_A_LOCATION;
                notifications.post(new Notification(APP_ID, name, name + what, msg.at(),
                        Notification.thread(msg.from())));
            }
            if (placeSink != null && !(card instanceof Card.OgPost)) {
                placeSink.received(msg.from(), msg.at(), card, msg.sealId());
            }
        }
        finish(msg);
    }

    private void receive(S2C.Message msg) {
        String id = msg.serverMsgId();
        boolean grouped = msg.group() != null;
        boolean known = grouped ? groups.has(msg.group(), msg.from()) : contacts.isFriend(msg.from());
        if (id == null || id.isBlank() || !known) {
            ack(id);
            return;
        }
        MessageStore s = usableStore.get();
        if (s == null) {
            return;
        }
        if (msg.sealed() != null) {
            if (keys.held(msg.from())) {
                keepWaiting(s, msg);
                return;
            }
            s.remove(threadOf(msg), WaitingMessages.LINE_ID + id);
            SealedEnvelope opened = sealed.open(msg).orElse(null);
            boolean clip = msg.video() != null;
            if (opened == null || (opened.videoKey() != null) != clip) {
                unreadable(s, msg, clip || msg.hint() == MessageHint.VIDEO ? COULD_NOT_READ_VIDEO : COULD_NOT_READ);
                return;
            }
            SealedSeen.Verdict before = sealed.seenBefore(msg.from(), msg.sealId(), opened.at());
            if (before == SealedSeen.Verdict.REPEATED) {
                ack(id);
                return;
            }
            if (before == SealedSeen.Verdict.REFUSED) {
                unreadable(s, msg, COULD_NOT_READ);
                return;
            }
            writtenAt.put(id, opened.at());
            msg = new S2C.Message(id, msg.from(), Math.min(opened.at(), nowMillis.getAsLong()), null, null, null,
                    msg.group(), msg.video(), msg.sealed(), msg.hint(), msg.liveMinutes(), msg.key(), msg.sealId());
            String card = opened.card() == null ? null : SealedMessages.withoutClaims(opened.card());
            deliver(s, msg, msg.sealId(), opened.text(), opened.photo(), opened.photo() != null, card,
                    opened.videoKey());
            return;
        }
        if (sealed.mustBeSealed(msg.from())) {
            unreadable(s, msg, COULD_NOT_VERIFY);
            return;
        }
        deliver(s, msg, id, msg.text(), decodePhoto(msg.photoBase64()), msg.photoBase64() != null, msg.card(), null);
    }

    private void deliver(MessageStore s, S2C.Message msg, String localId, String words, byte[] photo,
                         boolean photoGiven, String cardText, byte[] videoKey) {
        boolean grouped = msg.group() != null;
        if (cardText != null) {
            Card card = grouped ? null : decodeCard(cardText);
            if (card == null) {
                finish(msg);
            } else {
                receiveCard(s, msg, localId, card);
            }
            return;
        }
        if (msg.video() != null) {
            incoming.put(msg.video(), new Incoming(msg, localId, videoKey));
            return;
        }
        boolean rejected = photoGiven
                && (photo == null || !MessageStore.isJpeg(photo) || !ImageSize.acceptableReceivedPhoto(photo));
        String text = words == null ? "" : words;
        ChatMessage m = new ChatMessage(localId, false, msg.at(), text, null, Status.RECEIVED, null, rejected)
                .from(grouped ? msg.from().toString() : null).withPlain(msg.sealed() == null);
        MessageStore.Appended result = s.add(threadOf(msg), m, rejected ? null : photo);
        if (!saved(result)) {
            return;
        }
        if (result == MessageStore.Appended.SAVED) {
            announce(msg, !text.isEmpty() ? text : rejected ? PHOTO_UNAVAILABLE : photo != null ? "Photo" : "");
        }
        finish(msg);
    }

    private void unreadable(MessageStore s, S2C.Message msg, String line) {
        ChatMessage m = ChatMessage.system(msg.serverMsgId(), msg.at(), line)
                .from(msg.group() != null ? msg.from().toString() : null);
        MessageStore.Appended result = s.add(threadOf(msg), m, null);
        if (!saved(result)) {
            return;
        }
        if (result == MessageStore.Appended.SAVED) {
            announce(msg, line);
        }
        finish(msg);
    }

    private static UUID threadOf(S2C.Message msg) {
        return msg.group() != null ? msg.group() : msg.from();
    }

    private void announce(S2C.Message msg, String body) {
        UUID thread = threadOf(msg);
        if (thread.equals(openThread)) {
            return;
        }
        String title, text;
        if (msg.group() != null) {
            title = groups.find(msg.group()).map(S2C.Group::title).orElse("Group");
            text = groups.memberName(msg.group(), msg.from()).orElse(UNKNOWN) + ": " + body;
        } else {
            title = contacts.nameOf(msg.from()).orElse(UNKNOWN);
            text = body;
        }
        notifications.post(new Notification(APP_ID, title, text, msg.at(), Notification.thread(thread)));
    }

    private void part(S2C.BlobPart p) {
        Incoming in = incoming.get(p.blobId());
        if (in == null) {
            return;
        }
        byte[] chunk = decodePhoto(p.chunk());
        if (p.index() != in.next || chunk == null || chunk.length == 0
                || in.bytes.size() + chunk.length > in.most()) {
            incoming.remove(p.blobId());
            if (chunk == null || in.bytes.size() + (chunk == null ? 0 : chunk.length) > in.most()) {
                finish(in.message);
            }
            return;
        }
        in.bytes.writeBytes(chunk);
        in.next++;
        if (in.next < p.total()) {
            return;
        }
        incoming.remove(p.blobId());
        byte[] raw = in.bytes.toByteArray();
        UUID startedFor = account.get();
        background.run(() -> {
            byte[] plain = in.key == null ? raw : BlobSeal.open(in.key, raw).orElse(null);
            return plain == null ? null : new Opened(plain, ClipShrink.poster(plain).orElse(null));
        }, opened -> {
            MessageStore s = usableStore.get();
            if (s == null || !Objects.equals(startedFor, account.get())) {
                return;
            }
            S2C.Message msg = in.message;
            byte[] video = opened.map(Opened::video).orElse(null);
            byte[] poster = opened.map(Opened::poster).orElse(null);
            boolean ok = video != null && MessageStore.isClip(video) && poster != null;
            if (!ok && in.key != null) {
                unreadable(s, msg, COULD_NOT_READ_VIDEO);
                return;
            }
            ChatMessage m = new ChatMessage(in.localId, false, msg.at(), "", null, Status.RECEIVED, null, !ok)
                    .from(msg.group() != null ? msg.from().toString() : null).withPlain(in.key == null);
            MessageStore.Appended result = s.add(threadOf(msg), m, ok ? poster : null, ok ? video : null);
            if (!saved(result)) {
                return;
            }
            if (result == MessageStore.Appended.SAVED) {
                announce(msg, ok ? VIDEO : VIDEO_UNAVAILABLE);
            }
            finish(msg);
        });
    }

    private boolean saved(MessageStore.Appended result) {
        if (result != MessageStore.Appended.NOT_SAVED) {
            return true;
        }
        if (!saveFailureShown) {
            saveFailureShown = true;
            notifications.post(new Notification(APP_ID, "Messages", SAVE_FAILED, nowMillis.getAsLong()));
        }
        return false;
    }

    private void prepare(String photoId, Consumer<Optional<byte[]>> then) {
        background.run(() -> photos.verifiedBytes(photoId).flatMap(PhotoPrep::toSendableJpeg).orElse(null), then);
    }

    private static ChatMessage find(MessageStore s, UUID peer, String id) {
        return s.thread(peer).stream().filter(x -> x.id().equals(id)).findFirst().orElse(null);
    }

    private static byte[] decodePhoto(String b64) {
        if (b64 == null) {
            return null;
        }
        try {
            return Base64.getDecoder().decode(b64);
        } catch (IllegalArgumentException e) {
            return null;
        }
    }

    private void failAllInFlight() {
        outbox.failAll();
        incoming.clear();
    }
}
