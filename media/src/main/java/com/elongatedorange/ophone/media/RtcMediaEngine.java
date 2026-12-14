package com.elongatedorange.ophone.media;

import dev.onvoid.webrtc.PeerConnectionFactory;
import dev.onvoid.webrtc.RTCIceTransportPolicy;
import dev.onvoid.webrtc.media.MediaDevices;
import dev.onvoid.webrtc.media.audio.AudioDeviceModule;
import dev.onvoid.webrtc.media.audio.AudioDeviceModuleBase;
import dev.onvoid.webrtc.media.audio.AudioOptions;
import dev.onvoid.webrtc.media.audio.AudioTrack;
import dev.onvoid.webrtc.media.audio.AudioTrackSource;
import dev.onvoid.webrtc.media.video.VideoTrack;
import com.elongatedorange.ophone.core.call.AudioDevice;
import com.elongatedorange.ophone.core.call.MediaEngine;
import com.elongatedorange.ophone.core.call.PeerLink;
import com.elongatedorange.ophone.core.call.RelayConfig;
import com.elongatedorange.ophone.core.call.VideoPreset;
import com.elongatedorange.ophone.protocol.SignalKind;
import java.nio.ByteBuffer;
import java.time.Duration;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executor;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.ScheduledThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.function.Supplier;

public final class RtcMediaEngine implements MediaEngine {
    static final String FORCE_UNAVAILABLE = "ophone.media.unavailable";
    static final int OPUS_MAX_BITRATE = 32_000;

    static final System.Logger LOG = System.getLogger("ophone.media");
    private static boolean loadAttempted;
    private static String loadFailure;
    private static String loadFailureType;

    private final Executor callbacks;
    final RTCIceTransportPolicy policy;
    final boolean candidateFilter;
    private final ScheduledThreadPoolExecutor worker;
    private final CompletableFuture<Boolean> ready = new CompletableFuture<>();
    private volatile String failureReason;
    private final VideoPump camera = new VideoPump(this);

    private volatile Supplier<AudioDeviceModuleBase> audioModule;
    private volatile int deviceApplications;
    private volatile Duration connectTimeout = Duration.ofSeconds(20);

    private volatile String microphoneId;
    private volatile String speakerId;
    private volatile float volume = 1f;
    private volatile boolean micMuted;
    private volatile boolean deafened;
    private volatile java.util.Set<UUID> silenced = java.util.Set.of();
    private volatile List<AudioDevice> microphones = List.of();
    private volatile List<AudioDevice> speakers = List.of();
    private volatile boolean closed;
    private volatile boolean mediaOpen;

    private final Set<RtcPeerLink> links = new LinkedHashSet<>();
    private AudioDeviceModuleBase adm;
    private PeerConnectionFactory factory;
    private AudioTrackSource audioSource;
    private AudioTrack audioTrack;

    public RtcMediaEngine(Executor callbacks) {
        this(callbacks, RTCIceTransportPolicy.RELAY, true);
    }

    RtcMediaEngine(Executor callbacks, RTCIceTransportPolicy testPolicy) {
        this(callbacks, testPolicy, false);
    }

    private RtcMediaEngine(Executor callbacks, RTCIceTransportPolicy policy, boolean candidateFilter) {
        this.callbacks = Objects.requireNonNull(callbacks);
        this.policy = policy;
        this.candidateFilter = candidateFilter;
        this.worker = new ScheduledThreadPoolExecutor(1, r -> {
            Thread t = new Thread(r, "ophone-media");
            t.setDaemon(true);
            return t;
        });
        worker.setRemoveOnCancelPolicy(true);
        worker.setExecuteExistingDelayedTasksAfterShutdownPolicy(false);
        if (Boolean.getBoolean(FORCE_UNAVAILABLE)) {
            LOG.log(System.Logger.Level.WARNING, "Calls unavailable: media engine disabled by -D" + FORCE_UNAVAILABLE);
            failureReason = "disabled";
            ready.complete(false);
        } else {
            post(this::init);
        }
    }

    void audioModule(Supplier<AudioDeviceModuleBase> supplier) {
        this.audioModule = supplier;
    }

    void connectTimeout(Duration timeout) {
        this.connectTimeout = timeout;
    }

    long framesSent() {
        return camera.sent();
    }

    boolean mediaOpen() {
        return mediaOpen;
    }

    @Override
    public boolean available() {
        return ready.getNow(false);
    }

    public String failureReason() {
        return ready.isDone() && !ready.getNow(false) ? failureReason : null;
    }

    boolean loaded() {
        return ready.getNow(false);
    }

    private boolean usable() {
        return !closed && !(ready.isDone() && !ready.getNow(false));
    }

    @Override
    public List<AudioDevice> microphones() {
        if (!usable()) {
            return List.of();
        }
        post(this::refreshDevices);
        return microphones;
    }

    @Override
    public List<AudioDevice> speakers() {
        if (!usable()) {
            return List.of();
        }
        post(this::refreshDevices);
        return speakers;
    }

    @Override
    public void selectMicrophone(String idOrNull) {
        if (!usable()) {
            return;
        }
        microphoneId = idOrNull;
        post(() -> applyMicrophone(true));
    }

    @Override
    public void selectSpeaker(String idOrNull) {
        if (!usable()) {
            return;
        }
        speakerId = idOrNull;
        post(() -> applySpeaker(true));
    }

    @Override
    public void setVolume(float zeroToOne) {
        if (!usable()) {
            return;
        }
        volume = Float.isNaN(zeroToOne) ? 0f : Math.clamp(zeroToOne, 0f, 1f);
        post(() -> links.forEach(l -> l.applyVolume(volumeFor(l.peer()))));
    }

    @Override
    public void setSilenced(boolean everyone, java.util.Set<UUID> peers) {
        if (!usable()) {
            return;
        }
        deafened = everyone;
        silenced = java.util.Set.copyOf(peers);
        post(() -> links.forEach(l -> l.applyVolume(volumeFor(l.peer()))));
    }

    float volumeFor(UUID peer) {
        return deafened || silenced.contains(peer) ? 0f : volume;
    }

    @Override
    public PeerLink open(UUID peer, RelayConfig relay, boolean offerer, boolean video, PeerLink.Listener listener) {
        Objects.requireNonNull(listener);
        if (!usable()) {
            deliver(() -> listener.state(PeerLink.State.FAILED));
            return new DeadLink(listener);
        }
        RtcPeerLink link = new RtcPeerLink(this, peer, relay, offerer, video, listener);
        post(() -> {
            links.add(link);
            link.start();
            videoLinksChanged();
        });
        return link;
    }

    @Override
    public void setMicMuted(boolean muted) {
        if (!usable()) {
            return;
        }
        micMuted = muted;
        post(() -> {
            if (audioTrack != null) {
                audioTrack.setEnabled(!micMuted);
            }
        });
    }

    @Override
    public void setCamera(VideoPreset presetOrNull) {
        if (!usable()) {
            return;
        }
        camera.preset(presetOrNull);
        if (presetOrNull != null) {
            post(() -> links.forEach(RtcPeerLink::applyVideoCap));
        }
    }

    @Override
    public void pushFrame(ByteBuffer rgba, int width, int height) {
        if (!usable()) {
            return;
        }
        camera.push(rgba, width, height);
    }

    @Override
    public void close() {
        if (closed) {
            return;
        }
        closed = true;
        post(() -> {
            for (RtcPeerLink link : List.copyOf(links)) {
                link.closeOnWorker();
            }
            releaseMedia();
        });
        worker.shutdown();
        try {
            if (!worker.awaitTermination(3, TimeUnit.SECONDS)) {
                LOG.log(System.Logger.Level.WARNING, "media engine did not stop within 3 s");
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    private void init() {
        String failure = loadNative();
        if (failure != null) {
            failureReason = loadFailureType();
            ready.complete(false);
            return;
        }
        refreshDevices();
        ready.complete(true);
    }

    private static synchronized String loadFailureType() {
        return loadFailureType;
    }

    private static synchronized String loadNative() {
        if (!loadAttempted) {
            loadAttempted = true;
            try {
                Class.forName("dev.onvoid.webrtc.PeerConnectionFactory", true, RtcMediaEngine.class.getClassLoader());
            } catch (Throwable t) {
                Throwable cause = t;
                while (cause.getCause() != null) {
                    cause = cause.getCause();
                }
                loadFailureType = cause.getClass().getSimpleName();
                loadFailure = (cause.getClass().getSimpleName() + ": " + cause.getMessage()).replaceAll("\\s+", " ");
                LOG.log(System.Logger.Level.WARNING, "Calls unavailable: native WebRTC library did not load: "
                        + loadFailure);
            }
        }
        return loadFailure;
    }

    private void refreshDevices() {
        try {
            microphones = toDevices(MediaDevices.getAudioCaptureDevices());
            speakers = toDevices(MediaDevices.getAudioRenderDevices());
        } catch (Throwable t) {
            LOG.log(System.Logger.Level.DEBUG, "audio device enumeration failed", t);
        }
    }

    private static List<AudioDevice> toDevices(List<dev.onvoid.webrtc.media.audio.AudioDevice> devices) {
        List<AudioDevice> out = new ArrayList<>();
        if (devices != null) {
            for (dev.onvoid.webrtc.media.audio.AudioDevice d : devices) {
                out.add(new AudioDevice(d.getDescriptor(), d.getName()));
            }
        }
        return List.copyOf(out);
    }

    void ensureMedia() {
        if (factory != null) {
            return;
        }
        try {
            Supplier<AudioDeviceModuleBase> supplier = audioModule;
            adm = supplier != null ? supplier.get() : new AudioDeviceModule();
            factory = new PeerConnectionFactory(adm);
            mediaOpen = true;
            AudioOptions options = new AudioOptions();
            options.echoCancellation = true;
            options.noiseSuppression = true;
            options.autoGainControl = true;
            options.highpassFilter = true;
            audioSource = factory.createAudioSource(options);
            audioTrack = factory.createAudioTrack("ophone-mic", audioSource);
            audioTrack.setEnabled(!micMuted);
        } catch (RuntimeException | Error e) {
            releaseMedia();
            throw e;
        }
    }

    void connectionCreated(RtcPeerLink link) {
        for (RtcPeerLink other : links) {
            if (other != link && other.holdsConnection()) {
                return;
            }
        }
        deviceApplications++;
        applyMicrophone(false);
        applySpeaker(false);
    }

    int deviceApplications() {
        return deviceApplications;
    }

    PeerConnectionFactory factory() {
        return factory;
    }

    AudioTrack audioTrack() {
        return audioTrack;
    }

    VideoTrack videoTrack() {
        VideoTrack track = camera.track(factory);
        videoLinksChanged();
        return track;
    }

    VideoPreset cameraPreset() {
        return camera.preset();
    }

    private void videoLinksChanged() {
        boolean any = false;
        for (RtcPeerLink link : links) {
            any |= link.live() && link.sendsVideo();
        }
        camera.linksChanged(any);
    }

    float volume() {
        return volume;
    }

    Duration connectTimeoutValue() {
        return connectTimeout;
    }

    void linkClosed(RtcPeerLink link) {
        links.remove(link);
        linkReleased();
    }

    void linkReleased() {
        videoLinksChanged();
        for (RtcPeerLink link : links) {
            if (link.live()) {
                return;
            }
        }
        releaseMedia();
    }

    private void releaseMedia() {
        camera.release();
        if (audioTrack != null) {
            quietly(audioTrack::dispose);
        }
        if (audioSource != null) {
            quietly(audioSource::dispose);
        }
        if (adm != null) {
            AudioDeviceModuleBase m = adm;
            quietly(m::stopRecording);
            quietly(m::stopPlayout);
        }
        if (factory != null) {
            quietly(factory::dispose);
        }
        if (adm != null) {
            quietly(adm::dispose);
        }
        audioTrack = null;
        audioSource = null;
        factory = null;
        adm = null;
        mediaOpen = false;
    }

    private void applyMicrophone(boolean restart) {
        if (adm == null) {
            return;
        }
        String id = microphoneId;
        if (id == null && !restart) {
            return;
        }
        try {
            dev.onvoid.webrtc.media.audio.AudioDevice device = id != null
                    ? find(adm.getRecordingDevices(), id)
                    : find(adm.getRecordingDevices(), descriptor(MediaDevices.getDefaultAudioCaptureDevice()));
            if (device == null) {
                return;
            }
            if (restart) {
                adm.stopRecording();
            }
            adm.setRecordingDevice(device);
            if (restart) {
                adm.initRecording();
                adm.startRecording();
            }
        } catch (Throwable t) {
            LOG.log(System.Logger.Level.WARNING, "could not switch microphone", t);
        }
    }

    private void applySpeaker(boolean restart) {
        if (adm == null) {
            return;
        }
        String id = speakerId;
        if (id == null && !restart) {
            return;
        }
        try {
            dev.onvoid.webrtc.media.audio.AudioDevice device = id != null
                    ? find(adm.getPlayoutDevices(), id)
                    : find(adm.getPlayoutDevices(), descriptor(MediaDevices.getDefaultAudioRenderDevice()));
            if (device == null) {
                return;
            }
            if (restart) {
                adm.stopPlayout();
            }
            adm.setPlayoutDevice(device);
            if (restart) {
                adm.initPlayout();
                adm.startPlayout();
            }
        } catch (Throwable t) {
            LOG.log(System.Logger.Level.WARNING, "could not switch speaker", t);
        }
    }

    private static String descriptor(dev.onvoid.webrtc.media.audio.AudioDevice d) {
        return d == null ? null : d.getDescriptor();
    }

    private static dev.onvoid.webrtc.media.audio.AudioDevice find(
            List<dev.onvoid.webrtc.media.audio.AudioDevice> devices, String id) {
        if (devices == null || id == null) {
            return null;
        }
        for (dev.onvoid.webrtc.media.audio.AudioDevice d : devices) {
            if (id.equals(d.getDescriptor())) {
                return d;
            }
        }
        return null;
    }

    boolean post(Runnable task) {
        try {
            worker.execute(() -> {
                try {
                    task.run();
                } catch (Throwable t) {
                    LOG.log(System.Logger.Level.WARNING, "media task failed", t);
                }
            });
            return true;
        } catch (RejectedExecutionException ignored) {
            return false;
        }
    }

    ScheduledFuture<?> schedule(Runnable task, Duration delay) {
        try {
            return worker.schedule(() -> {
                try {
                    task.run();
                } catch (Throwable t) {
                    LOG.log(System.Logger.Level.WARNING, "media task failed", t);
                }
            }, delay.toMillis(), TimeUnit.MILLISECONDS);
        } catch (RejectedExecutionException e) {
            return null;
        }
    }

    boolean deliver(Runnable call) {
        try {
            callbacks.execute(() -> {
                try {
                    call.run();
                } catch (RuntimeException e) {
                    LOG.log(System.Logger.Level.WARNING, "call listener threw", e);
                }
            });
            return true;
        } catch (RejectedExecutionException ignored) {
            return false;
        }
    }

    private static void quietly(Runnable r) {
        try {
            r.run();
        } catch (Throwable t) {
            LOG.log(System.Logger.Level.DEBUG, "release step failed", t);
        }
    }

    private final class DeadLink implements PeerLink {
        private final PeerLink.Listener listener;
        private boolean closed;

        DeadLink(PeerLink.Listener listener) {
            this.listener = listener;
        }

        @Override
        public void remoteDescription(SignalKind kind, String sdp) {}

        @Override
        public void remoteCandidate(String candidate) {}

        @Override
        public void close() {
            if (!closed) {
                closed = true;
                deliver(() -> listener.state(PeerLink.State.CLOSED));
            }
        }
    }
}
