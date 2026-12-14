package com.elongatedorange.ophone.mod.devcheck;

import com.elongatedorange.ophone.core.call.CallLogEntry;
import com.elongatedorange.ophone.core.call.CallView;
import com.elongatedorange.ophone.core.call.Calls;
import com.elongatedorange.ophone.core.call.MediaEngine;
import com.elongatedorange.ophone.core.call.PeerLink;
import com.elongatedorange.ophone.core.call.VideoPreset;
import com.elongatedorange.ophone.core.call.VideoSink;
import com.elongatedorange.ophone.core.online.Contacts;
import com.elongatedorange.ophone.core.online.Online;
import com.elongatedorange.ophone.core.online.OnlineStatus;
import com.elongatedorange.ophone.core.phone.PhoneState;
import com.elongatedorange.ophone.mod.OPhoneClient;
import com.elongatedorange.ophone.protocol.S2C;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.function.BooleanSupplier;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.AccessibilityOnboardingScreen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.sounds.SoundSource;

final class DevLiveCallCheck {
    private static final String LOG = "oPhone live call check: ";
    private static final long LAUNCH_TIMEOUT_MS = 10 * 60_000;
    private static final long SCRIPT_TIMEOUT_MS = 120_000;
    private static final long HOLD_MS = 10_000;
    private static final long MEASURE_MS = 5_000;

    private final Path out;
    private final boolean caller;
    private final String me;
    private final String other;
    private final Path sync;
    private final long launchedAt = System.currentTimeMillis();
    private final List<String> lines = new ArrayList<>();
    private int index;
    private long stepStartedAt;
    private long scriptStartedAt = -1;
    private boolean worldRequested;
    private boolean finished;
    private static volatile boolean failed;

    private UUID otherUuid;
    private boolean requested;
    private long requestAt;
    private long callStartAt;
    private long incomingAt;
    private long activeAt;
    private long holdUntil;
    private long idleAt;
    private long audioPackets1 = -1;
    private long audioBytes1 = -1;
    private final List<Integer> fpsSamples = new ArrayList<>();
    private long nextFpsSample;
    private String fpsBefore;
    private CountingSink sink;
    private long measureFrom = -1;
    private long camOnAt;

    private DevLiveCallCheck(Path out, boolean caller, Path sync) {
        this.out = out;
        this.caller = caller;
        this.me = caller ? "caller" : "callee";
        this.other = caller ? "callee" : "caller";
        this.sync = sync;
    }

    static void registerIfRequested(Path out) {
        String role = System.getProperty("ophone.devLiveCallCheck");
        if (role == null) return;
        String syncDir = System.getProperty("ophone.devLiveSync");
        if (syncDir == null || !(role.equals("caller") || role.equals("callee"))) {
            OPhoneClient.LOGGER.error(LOG + "needs -Dophone.devLiveCallCheck=caller|callee and -Dophone.devLiveSync");
            return;
        }
        DevLiveCallCheck check = new DevLiveCallCheck(out, role.equals("caller"), Path.of(syncDir));
        check.script();
        ClientTickEvents.END_CLIENT_TICK.register(check::tick);
        Runtime.getRuntime().addShutdownHook(new Thread(() -> {
            if (failed) {
                try {
                    Thread.sleep(1500);
                } catch (InterruptedException ignored) {
                }
                Runtime.getRuntime().halt(1);
            }
        }, "ophone-live-call-exit"));
        OPhoneClient.LOGGER.info(LOG + "enabled as {}", role);
    }

    private interface Step {
        boolean run(Minecraft mc) throws Exception;
    }

    private record Timed(String name, long timeoutMs, Step step) {}

    private final List<Timed> timed = new ArrayList<>();

    private void step(String name, long timeoutMs, Step s) {
        timed.add(new Timed(name, timeoutMs, s));
    }

    private void script() {
        step("online and engine available", 120_000, mc -> {
            Online o = online();
            MediaEngine e = EngineProbe.engine();
            if (o.status() != OnlineStatus.ONLINE || e == null || !e.available()) return false;
            float master = mc.options.getSoundSourceVolume(SoundSource.MASTER);
            check(master == 0f, "the game's master volume is " + master + ", not 0: refusing to call");
            e.setVolume(0f);
            check(OPhoneClient.settings().callVolume() == 0f, "the call volume setting is "
                    + OPhoneClient.settings().callVolume() + ", not 0 (options/settings not prepared)");
            record("online: ONLINE; call engine available; master volume 0; call playback volume 0");
            return true;
        });
        step("contacts", LAUNCH_TIMEOUT_MS, mc -> {
            Online o = online();
            Optional<S2C.Contact> friend = o.contacts().friends().stream()
                    .filter(c -> otherName().equalsIgnoreCase(c.name())).findFirst();
            if (friend.isPresent()) {
                otherUuid = friend.get().uuid();
                record("contacts: " + otherName() + " is a friend (" + otherUuid + ")");
                return true;
            }
            long now = System.currentTimeMillis();
            if (caller) {
                if (!requested || (o.contacts().lastRequest() == Contacts.RequestOutcome.FAILED && now - requestAt > 3000)) {
                    o.contacts().resetLastRequest();
                    o.contacts().request(otherName());
                    requested = true;
                    requestAt = now;
                    log("requested {} as a contact", otherName());
                }
            } else {
                for (S2C.Contact c : o.contacts().incoming()) {
                    if (otherName().equalsIgnoreCase(c.name()) && now - requestAt > 2000) {
                        o.contacts().accept(c.uuid());
                        requestAt = now;
                        log("accepted {}'s contact request", otherName());
                    }
                }
            }
            return false;
        });
        step("phone raised and both ready", LAUNCH_TIMEOUT_MS, mc -> {
            if (OPhoneClient.controller().state() == PhoneState.AWAY) OPhoneClient.session().toggleRaised();
            Files.createDirectories(sync);
            Path mine = sync.resolve(me + ".ready");
            if (!Files.exists(mine)) Files.writeString(mine, Long.toString(System.currentTimeMillis()));
            if (!Files.exists(sync.resolve(other + ".ready"))) return false;
            scriptStartedAt = System.currentTimeMillis();
            record("sync: both clients ready; phone state " + OPhoneClient.controller().state());
            return true;
        });
        step("fps before the calls", 10_000, mc -> {
            if (!sampleFps(mc, 3)) return false;
            fpsBefore = fpsSummary();
            record("game fps before the calls (3 one-second samples): " + fpsBefore);
            fpsSamples.clear();
            return true;
        });
        if (caller) callerScript();
        else calleeScript();
        step("done", 1000, mc -> {
            finish(true, "all steps passed");
            return true;
        });
    }

    private void callerScript() {
        step("voice: start", 5000, mc -> {
            callStartAt = System.currentTimeMillis();
            check(calls().start(List.of(otherUuid), false), "start refused: " + calls().lastProblem());
            record("voice: started a voice call to " + otherName());
            return true;
        });
        step("voice: ACTIVE and link CONNECTED", 40_000, mc -> {
            checkNotEnded();
            if (!activeAndConnected()) return false;
            activeAt = System.currentTimeMillis();
            record("voice: ACTIVE with the link CONNECTED " + (activeAt - callStartAt) + " ms after start");
            return true;
        });
        voiceMeasureAndHold(true);
        step("voice: hang up", 5000, mc -> {
            calls().hangUp();
            record("voice: hung up after holding " + (System.currentTimeMillis() - activeAt) + " ms");
            return true;
        });
        voiceAfter();
        step("pause between calls", 10_000, mc -> System.currentTimeMillis() - idleAt > 3000);
        step("video: start", 5000, mc -> {
            installSink();
            callStartAt = System.currentTimeMillis();
            check(calls().start(List.of(otherUuid), true), "video start refused: " + calls().lastProblem());
            record("video: started a video call to " + otherName());
            return true;
        });
        step("video: ACTIVE and link CONNECTED", 40_000, mc -> {
            checkNotEnded();
            if (!activeAndConnected()) return false;
            activeAt = System.currentTimeMillis();
            CallView v = calls().current().orElseThrow();
            record("video: ACTIVE with the link CONNECTED " + (activeAt - callStartAt) + " ms after start; video allowed "
                    + v.videoAllowed());
            check(v.videoAllowed(), "the server made the call voice only");
            check(calls().cameraOn(), "my (caller's) camera is off at the start of my video call");
            check(calls().effectivePreset() == VideoPreset.MEDIUM, "my preset is " + calls().effectivePreset()
                    + ", expected MEDIUM (the default quality)");
            record("video: my camera is ON, preset " + calls().effectivePreset());
            CallView.Participant p = participant();
            check(!p.cameraOn(), "the callee's camera is on at once (project rule: the callee starts with it off)");
            record("video: the callee's camera is OFF as the server reports it");
            return true;
        });
        step("video: callee turns the camera on", 40_000, mc -> {
            checkNotEnded();
            sampleFps(mc, Integer.MAX_VALUE);
            CallView.Participant p = participant();
            if (p == null || !p.cameraOn()) return false;
            camOnAt = System.currentTimeMillis();
            record("video: the callee's camera came ON " + (camOnAt - activeAt) + " ms after ACTIVE");
            sink.reset();
            return true;
        });
        step("video: receive the callee's frames", 20_000, mc -> {
            checkNotEnded();
            sampleFps(mc, Integer.MAX_VALUE);
            if (!measureFrames("the callee")) return false;
            return true;
        });
        step("video: stats and fps during the call", 10_000, mc -> {
            checkNotEnded();
            videoStats();
            record("game fps during the video call (one-second samples): " + fpsSummary() + "; before: " + fpsBefore);
            record("video: camera frames handed to the encoder so far: " + EngineProbe.framesSent(EngineProbe.engine()));
            return true;
        });
        step("video: the callee hangs up", 40_000, mc -> {
            Calls.Phase ph = calls().phase();
            if (ph == Calls.Phase.ACTIVE || ph == Calls.Phase.CONNECTING) return false;
            record("video: the call ended (" + calls().current().map(CallView::endedOrNull).orElse(null) + ") "
                    + (System.currentTimeMillis() - activeAt) + " ms after ACTIVE");
            return true;
        });
        videoAfter();
    }

    private void calleeScript() {
        step("voice: ringing", 60_000, mc -> {
            if (calls().phase() != Calls.Phase.INCOMING) return false;
            incomingAt = System.currentTimeMillis();
            CallView v = calls().current().orElseThrow();
            check(!v.videoAllowed(), "the first call rang as a video call");
            calls().answer();
            check(calls().phase() == Calls.Phase.CONNECTING, "answer left the phase " + calls().phase()
                    + " (problem " + calls().lastProblem() + ")");
            record("voice: rang (voice call from " + otherName() + "); answered at once");
            return true;
        });
        step("voice: ACTIVE and link CONNECTED", 40_000, mc -> {
            checkNotEnded();
            if (!activeAndConnected()) return false;
            activeAt = System.currentTimeMillis();
            record("voice: ACTIVE with the link CONNECTED " + (activeAt - incomingAt) + " ms after answering");
            return true;
        });
        voiceMeasureAndHold(false);
        step("voice: the caller hangs up", 40_000, mc -> {
            Calls.Phase ph = calls().phase();
            if (ph == Calls.Phase.ACTIVE || ph == Calls.Phase.CONNECTING) return false;
            record("voice: the call ended (" + calls().current().map(CallView::endedOrNull).orElse(null) + ") "
                    + (System.currentTimeMillis() - activeAt) + " ms after ACTIVE");
            return true;
        });
        voiceAfter();
        step("video: ringing", 60_000, mc -> {
            if (calls().phase() != Calls.Phase.INCOMING) return false;
            installSink();
            incomingAt = System.currentTimeMillis();
            CallView v = calls().current().orElseThrow();
            check(v.videoAllowed(), "the second call rang as a voice call");
            calls().answer();
            record("video: rang (video call from " + otherName() + "); answered at once");
            return true;
        });
        step("video: ACTIVE and link CONNECTED", 40_000, mc -> {
            checkNotEnded();
            if (!activeAndConnected()) return false;
            activeAt = System.currentTimeMillis();
            record("video: ACTIVE with the link CONNECTED " + (activeAt - incomingAt) + " ms after answering");
            check(!calls().cameraOn(), "my (callee's) camera is ON after answering: the callee must start with it off");
            check(calls().effectivePreset() == null, "my preset is " + calls().effectivePreset() + " with the camera off");
            CallView.Participant p = participant();
            record("video: my camera is OFF after answering (preset null); the caller's camera as the server reports "
                    + "it: " + (p.cameraOn() ? "ON" : "OFF"));
            sink.reset();
            return true;
        });
        step("video: receive the caller's frames", 20_000, mc -> {
            checkNotEnded();
            sampleFps(mc, Integer.MAX_VALUE);
            return measureFrames("the caller");
        });
        step("video: camera on", 5000, mc -> {
            calls().setCameraOn(true);
            check(calls().cameraOn(), "setCameraOn(true) left the camera off");
            check(calls().effectivePreset() == VideoPreset.MEDIUM, "my preset is " + calls().effectivePreset()
                    + " after turning the camera on, expected MEDIUM");
            camOnAt = System.currentTimeMillis();
            record("video: turned my camera ON, preset " + calls().effectivePreset());
            return true;
        });
        step("video: hold", 20_000, mc -> {
            checkNotEnded();
            sampleFps(mc, Integer.MAX_VALUE);
            return System.currentTimeMillis() - camOnAt >= HOLD_MS;
        });
        step("video: stats and fps during the call", 10_000, mc -> {
            checkNotEnded();
            videoStats();
            record("game fps during the video call (one-second samples): " + fpsSummary() + "; before: " + fpsBefore);
            record("video: camera frames handed to the encoder so far: " + EngineProbe.framesSent(EngineProbe.engine()));
            return true;
        });
        step("video: hang up", 5000, mc -> {
            calls().hangUp();
            record("video: hung up after holding " + (System.currentTimeMillis() - activeAt) + " ms");
            return true;
        });
        videoAfter();
    }

    private void voiceMeasureAndHold(boolean hold) {
        step("voice: stats after 2 s", 10_000, mc -> {
            checkNotEnded();
            if (System.currentTimeMillis() - activeAt < 2000) return false;
            List<Object> links = EngineProbe.links(EngineProbe.engine());
            check(links.size() == 1, "expected one engine link, found " + links.size());
            Map<String, EngineProbe.Stat> stats = EngineProbe.stats(links.getFirst());
            EngineProbe.Pair pair = EngineProbe.selectedPair(stats);
            record("voice: selected candidate pair: " + pair);
            check(pair != null && pair.relayed(), "the selected candidate pair is not relay/relay: " + pair);
            EngineProbe.Stat in = EngineProbe.inbound(stats, "audio");
            EngineProbe.Stat outRtp = EngineProbe.outbound(stats, "audio");
            audioPackets1 = in == null ? -1 : in.num("packetsReceived");
            audioBytes1 = in == null ? -1 : in.num("bytesReceived");
            record("voice: inbound audio at +2 s: packetsReceived " + audioPackets1 + ", bytesReceived " + audioBytes1
                    + ", packetsLost " + (in == null ? -1 : in.num("packetsLost")) + ", audioLevel "
                    + (in == null ? null : in.get("audioLevel")) + "; outbound audio packetsSent "
                    + (outRtp == null ? -1 : outRtp.num("packetsSent")));
            check(audioPackets1 > 0, "no inbound audio packets 2 s after ACTIVE");
            check(EngineProbe.mediaOpen(EngineProbe.engine()), "the microphone is not open during the call");
            return true;
        });
        step("voice: stats at the end of the hold", 20_000, mc -> {
            checkNotEnded();
            if (System.currentTimeMillis() - activeAt < HOLD_MS - (hold ? 0 : 3000)) return false;
            List<Object> links = EngineProbe.links(EngineProbe.engine());
            check(!links.isEmpty(), "no engine link during the call");
            Map<String, EngineProbe.Stat> stats = EngineProbe.stats(links.getFirst());
            EngineProbe.Stat in = EngineProbe.inbound(stats, "audio");
            long p2 = in == null ? -1 : in.num("packetsReceived");
            long b2 = in == null ? -1 : in.num("bytesReceived");
            long ms = System.currentTimeMillis() - activeAt;
            record("voice: inbound audio at +" + ms + " ms: packetsReceived " + p2 + ", bytesReceived " + b2
                    + ", jitter " + (in == null ? null : in.get("jitter")) + ", packetsLost "
                    + (in == null ? -1 : in.num("packetsLost")));
            check(p2 > audioPackets1, "inbound audio packets did not grow during the call (" + audioPackets1 + " -> "
                    + p2 + ")");
            record("voice: audio flowing: " + (p2 - audioPackets1) + " packets ("
                    + String.format("%.1f", (p2 - audioPackets1) * 1000.0 / Math.max(1, ms - 2000)) + "/s) since +2 s");
            check(participant().link() == PeerLink.State.CONNECTED, "link not CONNECTED at the end of the hold");
            return true;
        });
    }

    private void voiceAfter() {
        afterCall("voice", false);
    }

    private void videoAfter() {
        afterCall("video", true);
    }

    private void afterCall(String what, boolean video) {
        step(what + ": IDLE", 10_000, mc -> {
            if (calls().phase() != Calls.Phase.IDLE) return false;
            idleAt = System.currentTimeMillis();
            record(what + ": back to IDLE");
            return true;
        });
        step(what + ": released", 10_000, mc -> {
            if (System.currentTimeMillis() - idleAt < 1000) return false;
            MediaEngine e = EngineProbe.engine();
            List<Object> links = EngineProbe.links(e);
            boolean mic = EngineProbe.mediaOpen(e);
            record(what + ": after the call: engine links " + links.size() + ", microphone held " + mic
                    + ", received-video textures " + OPhoneClient.callVideoTextures().size());
            check(links.isEmpty(), "engine links left open after the call: " + links.size());
            check(!mic, "the microphone is still held after the call");
            check(OPhoneClient.callVideoTextures().size() == 0, "video textures left after the call");
            List<CallLogEntry> recents = calls().recents();
            check(!recents.isEmpty(), "no call-log entry");
            CallLogEntry last = recents.getFirst();
            record(what + ": call log newest entry: outcome " + last.outcome() + ", incoming " + last.incoming()
                    + ", video " + last.video() + ", duration " + last.durationSeconds() + " s, with " + last.names()
                    + ", at " + Instant.ofEpochMilli(last.at()));
            check(last.outcome() == CallLogEntry.Outcome.ANSWERED, "log outcome " + last.outcome());
            check(last.video() == video, "log video flag " + last.video());
            check(last.incoming() != caller, "log incoming flag " + last.incoming());
            check(last.durationSeconds() >= 8 && last.durationSeconds() <= 40, "implausible log duration "
                    + last.durationSeconds() + " s");
            if (sink != null) {
                calls().setVideoSink(OPhoneClient.callVideoTextures());
                sink = null;
            }
            return true;
        });
    }

    private boolean measureFrames(String who) throws Failure {
        if (sink.frames == 0) return false;
        if (measureFrom < 0) {
            measureFrom = System.currentTimeMillis();
            sink.startCount();
            record("video: first frame from " + who + " " + (measureFrom - activeAt) + " ms after ACTIVE ("
                    + sink.width + "x" + sink.height + ")");
            return false;
        }
        long ms = System.currentTimeMillis() - measureFrom;
        if (ms < MEASURE_MS) return false;
        long n = sink.counted;
        double fps = n * 1000.0 / ms;
        record("video: received from " + who + ": " + n + " frames in " + ms + " ms = " + String.format("%.1f", fps)
                + " frames/s, size " + sink.width + "x" + sink.height + " (sizes seen " + sink.sizes + "), peer "
                + (sink.peer == null ? null : sink.peer.equals(otherUuid) ? "is " + otherName() : sink.peer)
                + "; textures held " + OPhoneClient.callVideoTextures().size());
        check(n > 0, "no frames from " + who);
        check(sink.width == VideoPreset.MEDIUM.width && sink.height == VideoPreset.MEDIUM.height,
                "frame size " + sink.width + "x" + sink.height + ", expected MEDIUM " + VideoPreset.MEDIUM.width + "x"
                        + VideoPreset.MEDIUM.height);
        check(OPhoneClient.callVideoTextures().size() == 1, "expected one received-video texture, have "
                + OPhoneClient.callVideoTextures().size());
        var view = OPhoneClient.callVideoTextures().view(otherUuid);
        check(view != null, "no GPU texture for " + who + "'s video");
        record("video: " + who + "'s picture is a GPU texture of " + view.getWidth(0) + "x" + view.getHeight(0));
        measureFrom = -1;
        return true;
    }

    private void videoStats() throws Exception {
        List<Object> links = EngineProbe.links(EngineProbe.engine());
        check(links.size() == 1, "expected one engine link, found " + links.size());
        Map<String, EngineProbe.Stat> stats = EngineProbe.stats(links.getFirst());
        EngineProbe.Pair pair = EngineProbe.selectedPair(stats);
        record("video: selected candidate pair: " + pair);
        check(pair != null && pair.relayed(), "the selected candidate pair is not relay/relay: " + pair);
        EngineProbe.Stat vin = EngineProbe.inbound(stats, "video");
        EngineProbe.Stat vout = EngineProbe.outbound(stats, "video");
        EngineProbe.Stat ain = EngineProbe.inbound(stats, "audio");
        record("video: inbound video framesDecoded " + (vin == null ? -1 : vin.num("framesDecoded")) + ", "
                + (vin == null ? null : vin.get("frameWidth")) + "x" + (vin == null ? null : vin.get("frameHeight"))
                + ", framesPerSecond " + (vin == null ? null : vin.get("framesPerSecond")) + ", bytesReceived "
                + (vin == null ? -1 : vin.num("bytesReceived")) + "; outbound video framesEncoded "
                + (vout == null ? -1 : vout.num("framesEncoded")) + ", " + (vout == null ? null : vout.get("frameWidth"))
                + "x" + (vout == null ? null : vout.get("frameHeight")) + ", framesPerSecond "
                + (vout == null ? null : vout.get("framesPerSecond")) + ", qualityLimitationReason "
                + (vout == null ? null : vout.get("qualityLimitationReason")) + "; inbound audio packetsReceived "
                + (ain == null ? -1 : ain.num("packetsReceived")));
    }

    private void tick(Minecraft mc) {
        if (finished) return;
        try {
            long now = System.currentTimeMillis();
            if (now - launchedAt > LAUNCH_TIMEOUT_MS && scriptStartedAt < 0) {
                throw new Failure("not ready within " + LAUNCH_TIMEOUT_MS / 1000 + " s of launch (at step '"
                        + timed.get(index).name() + "')");
            }
            if (scriptStartedAt >= 0 && now - scriptStartedAt > SCRIPT_TIMEOUT_MS) {
                throw new Failure("overall timeout: " + SCRIPT_TIMEOUT_MS / 1000 + " s passed since both were ready (at "
                        + "step '" + timed.get(index).name() + "', phase " + calls().phase() + ")");
            }
            if (mc.level == null || mc.player == null) {
                if (!worldRequested && (mc.gui.screen() instanceof TitleScreen
                        || mc.gui.screen() instanceof AccessibilityOnboardingScreen)) {
                    worldRequested = true;
                    DevCameraCheck.openWorld(mc);
                }
                return;
            }
            if (mc.gui.screen() != null && scriptStartedAt < 0) return;
            if (stepStartedAt == 0) stepStartedAt = now;
            Timed t = timed.get(index);
            if (now - stepStartedAt > t.timeoutMs()) {
                throw new Failure("step '" + t.name() + "' timed out after " + t.timeoutMs() / 1000 + " s (phase "
                        + calls().phase() + ", call " + calls().current().orElse(null) + ", problem "
                        + calls().lastProblem() + ", online " + online().status() + ")");
            }
            if (t.step().run(mc)) {
                log("step '{}' done", t.name());
                index++;
                stepStartedAt = now;
            }
        } catch (Failure f) {
            finish(false, f.getMessage());
        } catch (Exception | LinkageError e) {
            OPhoneClient.LOGGER.error(LOG + "error", e);
            finish(false, "error at step '" + timed.get(Math.min(index, timed.size() - 1)).name() + "': " + e);
        }
    }

    private void finish(boolean ok, String why) {
        finished = true;
        failed = !ok;
        try {
            if (!ok && calls().phase() != Calls.Phase.IDLE) calls().hangUp();
        } catch (RuntimeException ignored) {
        }
        record((ok ? "RESULT PASS: " : "RESULT FAIL: ") + why);
        try {
            Files.createDirectories(out);
            Files.write(out.resolve("live-call-" + me + ".txt"), lines);
        } catch (IOException e) {
            OPhoneClient.LOGGER.error(LOG + "could not write the result", e);
        }
        Minecraft.getInstance().stop();
    }

    private boolean activeAndConnected() {
        if (calls().phase() != Calls.Phase.ACTIVE) return false;
        CallView.Participant p = participant();
        return p != null && p.link() == PeerLink.State.CONNECTED;
    }

    private void checkNotEnded() throws Failure {
        Calls.Phase ph = calls().phase();
        if (ph == Calls.Phase.ENDED || ph == Calls.Phase.IDLE) {
            throw new Failure("the call ended early: " + calls().current().map(CallView::endedOrNull).orElse(null)
                    + " (problem " + calls().lastProblem() + ")");
        }
    }

    private CallView.Participant participant() {
        return calls().current().flatMap(v -> v.others().stream().filter(p -> p.uuid().equals(otherUuid)).findFirst())
                .orElse(null);
    }

    private boolean sampleFps(Minecraft mc, int n) {
        long now = System.currentTimeMillis();
        if (now >= nextFpsSample) {
            if (nextFpsSample != 0) fpsSamples.add(mc.getFps());
            nextFpsSample = now + 1000;
        }
        return fpsSamples.size() >= n;
    }

    private String fpsSummary() {
        if (fpsSamples.isEmpty()) return "no samples";
        int min = fpsSamples.stream().mapToInt(Integer::intValue).min().orElse(0);
        double avg = fpsSamples.stream().mapToInt(Integer::intValue).average().orElse(0);
        return String.format("avg %.0f, min %d, n %d", avg, min, fpsSamples.size());
    }

    private void installSink() {
        sink = new CountingSink(OPhoneClient.callVideoTextures());
        calls().setVideoSink(sink);
    }

    private String otherName() {
        return caller ? "Bob" : "Alice";
    }

    private static Online online() {
        return OPhoneClient.context().online();
    }

    private static Calls calls() {
        return online().calls();
    }

    private void record(String line) {
        String stamped = String.format("[%6.1f s] %s", (System.currentTimeMillis() - launchedAt) / 1000.0, line);
        lines.add(stamped);
        log("{}", stamped);
    }

    private static void log(String message, Object... args) {
        OPhoneClient.LOGGER.info(LOG + message, args);
    }

    private static void check(boolean ok, String why) throws Failure {
        if (!ok) throw new Failure(why);
    }

    private static final class Failure extends Exception {
        Failure(String message) {
            super(message);
        }
    }

    private static final class CountingSink implements VideoSink {
        private final VideoSink next;
        volatile long frames;
        volatile long counted;
        volatile boolean counting;
        volatile int width;
        volatile int height;
        volatile UUID peer;
        final java.util.Set<String> sizes = new java.util.LinkedHashSet<>();

        CountingSink(VideoSink next) {
            this.next = next;
        }

        void reset() {
            frames = 0;
            counted = 0;
            counting = false;
        }

        void startCount() {
            counted = 0;
            counting = true;
        }

        @Override
        public void frame(UUID p, ByteBuffer rgba, int w, int h) {
            frames++;
            if (counting) counted++;
            width = w;
            height = h;
            peer = p;
            sizes.add(w + "x" + h);
            next.frame(p, rgba, w, h);
        }

        @Override
        public void gone(UUID p) {
            next.gone(p);
        }

        @Override
        public void clear() {
            next.clear();
        }
    }
}
