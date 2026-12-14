package com.elongatedorange.ophone.core.online;

import com.elongatedorange.ophone.core.data.ClipIndex;
import com.elongatedorange.ophone.core.data.PhotoIndex;
import com.elongatedorange.ophone.core.online.ChatMessage.Status;
import com.elongatedorange.ophone.core.os.Notification;
import com.elongatedorange.ophone.core.os.NotificationCenter;
import com.elongatedorange.ophone.core.ui.ImageSize;
import com.elongatedorange.ophone.protocol.C2S;
import com.elongatedorange.ophone.protocol.Card;
import com.elongatedorange.ophone.protocol.Cards;
import com.elongatedorange.ophone.protocol.Limits;
import com.elongatedorange.ophone.protocol.ProtocolException;
import com.elongatedorange.ophone.protocol.S2C;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Base64;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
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
    static final int SEND_TIMEOUT_TICKS = 30 * OnlineClient.TICKS_PER_SECOND;
    static final String APP_ID = "messages";
    static final String PHOTO_UNAVAILABLE = "Photo unavailable";
    static final String SAVE_FAILED = "Couldn't save messages. Check disk space.";
    static final String SHARED_A_LOCATION = " shared a location";
    static final String VIDEO = "Video", VIDEO_UNAVAILABLE = "Video unavailable";
    static final String VIDEO_NOT_SENT = "Couldn't send video", VIDEO_TOO_LONG = "Try a shorter one.";
    static final String UNKNOWN = "Unknown player";

    public interface DuelSink {
        boolean receive(UUID from, long at, Card.Duel card);
    }

    interface PlaceSink {
        void received(UUID from, long at, Card card);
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

    private final Map<String, InFlight> inFlight = new HashMap<>();
    private final Map<String, UUID> late = new HashMap<>();
    private final Set<String> preparing = new HashSet<>();
    private final Set<String> unsendable = new HashSet<>();
    private long ticks;
    private UUID openThread;
    private boolean saveFailureShown;
    private int reportId;
    private Contacts.RequestOutcome reportOutcome = Contacts.RequestOutcome.NONE;

    private DuelSink duelSink;
    private PlaceSink placeSink;

    private record InFlight(UUID peer, long deadline, Consumer<Boolean> accepted) {}

    private ClipIndex clips = ClipIndex.none();
    private final ArrayDeque<Upload> uploads = new ArrayDeque<>();
    private final Map<String, Incoming> incoming = new HashMap<>();

    private static final class Upload {
        final UUID to;
        final String id;
        final byte[] bytes;
        int next;

        Upload(UUID to, String id, byte[] bytes) {
            this.to = to;
            this.id = id;
            this.bytes = bytes;
        }
    }

    private static final class Incoming {
        final S2C.Message message;
        final ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        int next;

        Incoming(S2C.Message message) {
            this.message = message;
        }
    }

    Messenger(OnlineClient client, Contacts contacts, Groups groups, Supplier<MessageStore> boundStore,
              Supplier<MessageStore> usableStore, Supplier<UUID> account, PhotoIndex photos,
              NotificationCenter notifications, LongSupplier nowMillis, Online.Background background) {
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
    }

    public void sendText(UUID to, String text) {
        MessageStore s = usableStore.get();
        if (s == null || text == null || text.isBlank() || text.length() > Limits.TEXT_MAX) {
            return;
        }
        ChatMessage m = new ChatMessage(UUID.randomUUID().toString(), true, nowMillis.getAsLong(), text, null,
                Status.SENDING);
        if (saved(s.add(to, m, null))) {
            transmit(s, to, m.id(), text, null);
        }
    }

    public void sendCard(UUID to, Card card, Consumer<Boolean> accepted) {
        if (!(card instanceof Card.Duel && trySendCard(to, card, accepted)) && accepted != null) {
            accepted.accept(false);
        }
    }

    boolean trySendCard(UUID to, Card card, Consumer<Boolean> accepted) {
        MessageStore s = usableStore.get();
        if (s == null || to == null || card == null || !contacts.isFriend(to)) {
            return false;
        }
        String text = canonical(card);
        if (text == null) {
            return false;
        }
        String id = UUID.randomUUID().toString();
        boolean kept = !(card instanceof Card.Duel);
        if (kept && !saved(s.add(to, ChatMessage.ofCard(id, true, nowMillis.getAsLong(), Status.SENDING, text),
                null))) {
            return false;
        }
        if (!client.send(new C2S.Send(to, id, null, null, text))) {
            if (kept) {
                s.setStatus(to, id, Status.FAILED, null);
            }
            return false;
        }
        inFlight.put(id, new InFlight(to, ticks + SEND_TIMEOUT_TICKS, accepted));
        return true;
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
                transmit(s, to, id, null, jpeg.get());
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
                uploads.add(new Upload(to, id, made.get().video()));
            }
        });
    }

    private void pump() {
        Upload up = uploads.peekFirst();
        if (up == null) {
            return;
        }
        int total = (up.bytes.length + Limits.BLOB_CHUNK_BYTES - 1) / Limits.BLOB_CHUNK_BYTES;
        boolean sent;
        if (up.next < total) {
            int from = up.next * Limits.BLOB_CHUNK_BYTES;
            int to = Math.min(up.bytes.length, from + Limits.BLOB_CHUNK_BYTES);
            sent = client.send(new C2S.BlobPart(up.id, up.next, total,
                    Base64.getEncoder().encodeToString(Arrays.copyOfRange(up.bytes, from, to))));
            up.next++;
            if (sent) {
                return;
            }
        } else {
            late.remove(up.id);
            sent = client.send(new C2S.Send(up.to, up.id, null, null, null, groups.isGroup(up.to) ? up.to : null,
                    up.id));
            if (sent) {
                inFlight.put(up.id, new InFlight(up.to, ticks + SEND_TIMEOUT_TICKS, null));
            }
        }
        uploads.pollFirst();
        MessageStore s = boundStore.get();
        if (!sent && s != null) {
            s.setStatus(up.to, up.id, Status.FAILED, null);
        }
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
            s.setStatus(to, id, Status.SENDING, null);
            uploads.add(new Upload(to, id, video));
            return;
        }
        if (m.photoId() == null) {
            if (m.photoFile() != null || m.text().isEmpty()) {
                unsendable.add(id);
                return;
            }
            s.setStatus(to, id, Status.SENDING, null);
            transmit(s, to, id, m.text(), null);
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
            now.setStatus(to, id, Status.SENDING, null);
            transmit(now, to, id, still.text().isEmpty() ? null : still.text(), jpeg.get());
        });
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
        List<ChatMessage> thread = s.thread(about).stream().filter(m -> m.card() == null).toList();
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
        ticks++;
        pump();
        MessageStore s = boundStore.get();
        List<InFlight> timedOut = new ArrayList<>();
        for (Iterator<Map.Entry<String, InFlight>> it = inFlight.entrySet().iterator(); it.hasNext(); ) {
            Map.Entry<String, InFlight> e = it.next();
            if (ticks >= e.getValue().deadline()) {
                it.remove();
                late.put(e.getKey(), e.getValue().peer());
                if (s != null) {
                    s.setStatus(e.getValue().peer(), e.getKey(), Status.FAILED, null);
                }
                timedOut.add(e.getValue());
            }
        }
        timedOut.forEach(f -> tell(f, false));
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
        preparing.clear();
        unsendable.clear();
        openThread = null;
        resetLastReport();
    }

    void handle(S2C m) {
        switch (m) {
            case S2C.Sent sent -> confirm(sent.clientMsgId(), Status.SENT,
                    sent.serverMsgId() == null || sent.serverMsgId().isBlank() ? null : sent.serverMsgId());
            case S2C.SendFailed f -> confirm(f.clientMsgId(), Status.FAILED, null);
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

    private void confirm(String clientMsgId, Status status, String serverMsgId) {
        InFlight f = inFlight.remove(clientMsgId);
        UUID peer = f != null ? f.peer() : late.remove(clientMsgId);
        MessageStore s = boundStore.get();
        if (peer != null && s != null) {
            s.setStatus(peer, clientMsgId, status, serverMsgId);
        }
        if (f != null) {
            tell(f, status == Status.SENT);
        }
    }

    private static void tell(InFlight f, boolean accepted) {
        if (f.accepted() != null) {
            f.accepted().accept(accepted);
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

    private void receiveCard(MessageStore s, S2C.Message msg, Card card) {
        String id = msg.serverMsgId();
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
                client.send(new C2S.Ack(id));
            }
            return;
        }
        String text = canonical(card);
        if (text == null || !MessageStore.storableCard(text)) {
            client.send(new C2S.Ack(id));
            return;
        }
        MessageStore.Appended result = s.add(msg.from(), ChatMessage.ofCard(id, false, msg.at(), Status.RECEIVED,
                text), null);
        if (!saved(result)) {
            return;
        }
        if (result == MessageStore.Appended.SAVED) {
            if (!msg.from().equals(openThread)) {
                String name = contacts.nameOf(msg.from()).orElse("Unknown player");
                notifications.post(new Notification(APP_ID, name, name + SHARED_A_LOCATION, msg.at(),
                        Notification.thread(msg.from())));
            }
            if (placeSink != null) {
                placeSink.received(msg.from(), msg.at(), card);
            }
        }
        client.send(new C2S.Ack(id));
    }

    private void receive(S2C.Message msg) {
        String id = msg.serverMsgId();
        boolean grouped = msg.group() != null;
        boolean known = grouped ? groups.has(msg.group(), msg.from()) : contacts.isFriend(msg.from());
        if (id == null || id.isBlank() || !known) {
            client.send(new C2S.Ack(id));
            return;
        }
        MessageStore s = usableStore.get();
        if (s == null) {
            return;
        }
        if (msg.card() != null) {
            Card card = grouped ? null : decodeCard(msg.card());
            if (card == null) {
                client.send(new C2S.Ack(id));
            } else {
                receiveCard(s, msg, card);
            }
            return;
        }
        if (msg.video() != null) {
            incoming.put(msg.video(), new Incoming(msg));
            return;
        }
        byte[] photo = decodePhoto(msg.photoBase64());
        boolean rejected = msg.photoBase64() != null
                && (photo == null || !MessageStore.isJpeg(photo) || !ImageSize.acceptableReceivedPhoto(photo));
        String text = msg.text() == null ? "" : msg.text();
        ChatMessage m = new ChatMessage(id, false, msg.at(), text, null, Status.RECEIVED, null, rejected)
                .from(grouped ? msg.from().toString() : null);
        MessageStore.Appended result = s.add(threadOf(msg), m, rejected ? null : photo);
        if (!saved(result)) {
            return;
        }
        if (result == MessageStore.Appended.SAVED) {
            announce(msg, !text.isEmpty() ? text : rejected ? PHOTO_UNAVAILABLE : photo != null ? "Photo" : "");
        }
        client.send(new C2S.Ack(id));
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
                || in.bytes.size() + chunk.length > Limits.VIDEO_MAX_BYTES) {
            incoming.remove(p.blobId());
            if (chunk == null || in.bytes.size() + (chunk == null ? 0 : chunk.length) > Limits.VIDEO_MAX_BYTES) {
                client.send(new C2S.Ack(in.message.serverMsgId()));
            }
            return;
        }
        in.bytes.writeBytes(chunk);
        in.next++;
        if (in.next < p.total()) {
            return;
        }
        incoming.remove(p.blobId());
        byte[] video = in.bytes.toByteArray();
        UUID startedFor = account.get();
        background.run(() -> ClipShrink.poster(video).orElse(null), poster -> {
            MessageStore s = usableStore.get();
            if (s == null || !Objects.equals(startedFor, account.get())) {
                return;
            }
            S2C.Message msg = in.message;
            boolean ok = MessageStore.isClip(video) && poster.isPresent();
            String text = msg.text() == null ? "" : msg.text();
            ChatMessage m = new ChatMessage(msg.serverMsgId(), false, msg.at(), text, null, Status.RECEIVED, null, !ok)
                    .from(msg.group() != null ? msg.from().toString() : null);
            MessageStore.Appended result = s.add(threadOf(msg), m, ok ? poster.get() : null, ok ? video : null);
            if (!saved(result)) {
                return;
            }
            if (result == MessageStore.Appended.SAVED) {
                announce(msg, !text.isEmpty() ? text : ok ? VIDEO : VIDEO_UNAVAILABLE);
            }
            client.send(new C2S.Ack(msg.serverMsgId()));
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

    private void transmit(MessageStore s, UUID to, String id, String text, byte[] photo) {
        String b64 = photo == null ? null : Base64.getEncoder().encodeToString(photo);
        late.remove(id);
        if (client.send(new C2S.Send(to, id, text, b64, null, groups.isGroup(to) ? to : null, null))) {
            inFlight.put(id, new InFlight(to, ticks + SEND_TIMEOUT_TICKS, null));
        } else {
            s.setStatus(to, id, Status.FAILED, null);
        }
    }

    private void failAllInFlight() {
        MessageStore s = boundStore.get();
        if (s != null) {
            inFlight.forEach((id, f) -> s.setStatus(f.peer(), id, Status.FAILED, null));
            uploads.forEach(up -> s.setStatus(up.to, up.id, Status.FAILED, null));
        }
        uploads.clear();
        incoming.clear();
        List<InFlight> failed = new ArrayList<>(inFlight.values());
        inFlight.clear();
        late.clear();
        failed.forEach(f -> tell(f, false));
    }
}
