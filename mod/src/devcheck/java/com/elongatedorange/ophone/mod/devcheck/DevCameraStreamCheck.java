package com.elongatedorange.ophone.mod.devcheck;

import com.elongatedorange.ophone.core.apps.CameraApp;
import com.elongatedorange.ophone.core.call.VideoPreset;
import com.elongatedorange.ophone.core.os.PhoneOS;
import com.elongatedorange.ophone.core.ui.ImageRef.Feed;
import com.elongatedorange.ophone.mod.OPhoneClient;
import com.elongatedorange.ophone.mod.camera.WorldCapture;
import java.nio.ByteBuffer;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.function.Supplier;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.server.IntegratedServer;
import net.minecraft.commands.CommandSourceStack;

final class DevCameraStreamCheck {
    private static final String P = "oPhone dev camera check: stream ";
    private static final int SETTLE = 20, WINDOW = 60;
    private static final int GRID = 4;

    private final Supplier<PhoneOS> os;
    private final List<String> problems = new ArrayList<>();
    private boolean drawPhone = true;
    private boolean vsyncBefore;
    private int limitBefore;
    private boolean pauseBefore;

    private int expectWidth, expectHeight;
    private long received, wrongSize, blank;
    private boolean wantSnapshot;
    private byte[] snapshot;
    private int[] screenshot;
    private int screenshotWidth, screenshotHeight;

    private final long[] winDraws = new long[Feed.values().length];
    private long winNanos, winFrames, winReceived, winRenderNanos, winIssued, winSkipped, winLate,
            winLatency, winDelivered;
    private final List<String> table = new ArrayList<>();

    DevCameraStreamCheck(Supplier<PhoneOS> os) {
        this.os = os;
    }

    boolean drawPhone() {
        return drawPhone;
    }

    private record Window(String name, VideoPreset preset, Feed feed, boolean viewfinder, boolean snapshot) {}

    private static final List<Window> WINDOWS = List.of(
            new Window("no stream", null, Feed.REAR, false, false),
            new Window("REAR LOW", VideoPreset.LOW, Feed.REAR, false, false),
            new Window("REAR MEDIUM", VideoPreset.MEDIUM, Feed.REAR, false, false),
            new Window("REAR HIGH", VideoPreset.HIGH, Feed.REAR, false, true),
            new Window("no stream", null, Feed.REAR, false, false),
            new Window("SELFIE LOW", VideoPreset.LOW, Feed.SELFIE, false, false),
            new Window("SELFIE MEDIUM", VideoPreset.MEDIUM, Feed.SELFIE, false, false),
            new Window("SELFIE HIGH", VideoPreset.HIGH, Feed.SELFIE, false, false),
            new Window("no stream", null, Feed.REAR, false, false),
            new Window("SELFIE viewfinder, no stream", null, Feed.SELFIE, true, false),
            new Window("SELFIE MEDIUM + viewfinder", VideoPreset.MEDIUM, Feed.SELFIE, true, false));

    private final List<Double> baselines = new ArrayList<>();
    private final List<double[]> streamed = new ArrayList<>();

    void step(Minecraft mc, int t) {
        WorldCapture capture = OPhoneClient.worldCapture();
        mc.getFramerateLimitTracker().onInputReceived();
        if (t == 0) {
            setUpScene(mc);
            return;
        }
        int span = SETTLE + WINDOW;
        int index = (t - 1) / span, at = (t - 1) % span;
        if (index < WINDOWS.size()) {
            Window w = WINDOWS.get(index);
            if (at == 0) {
                capture.stopStream();
                Window previous = index == 0 ? null : WINDOWS.get(index - 1);
                if (previous != null && previous.preset() != null && !previous.viewfinder()) {
                    boolean freed = capture.liveTexture(previous.feed()) == null;
                    OPhoneClient.LOGGER.info(P + "after stopping {}: its live texture freed = {}", previous.name(), freed);
                    if (!freed) problems.add(previous.name() + ": live texture kept after the stream stopped");
                }
                if (w.viewfinder()) openSelfieViewfinder();
                if (w.preset() != null) start(capture, w.preset(), w.feed());
            } else if (at == SETTLE) {
                beginWindow(capture);
            } else if (w.snapshot() && at == SETTLE + WINDOW / 2) {
                snapshot(mc);
            } else if (at == span - 1) {
                double fps = endWindow(capture, w.name(), w.preset(), w.feed());
                if (w.preset() == null && !w.viewfinder()) baselines.add(fps);
                else streamed.add(new double[] {index, fps});
                if (w.snapshot()) compareOrientation();
            }
            return;
        }
        int after = t - 1 - WINDOWS.size() * span;
        if (after == 0) {
            capture.stopStream();
            received = 0;
        } else if (after == 10) {
            if (received != 0 || capture.streamSpec() != null) {
                problems.add("frames still arrived after stopStream: " + received);
            }
            OPhoneClient.LOGGER.info(P + "after stopStream: {} frames in 0.5 s", received);
        } else if (after == 20) {
            finish(mc, capture);
        }
    }

    private void setUpScene(Minecraft mc) {
        drawPhone = false;
        OPhoneClient.session().forceAway();
        if (!mc.gui.hud.isHidden()) mc.gui.hud.toggle();
        mc.player.setXRot(20f);
        mc.player.getAbilities().flying = true;
        vsyncBefore = mc.options.enableVsync().get();
        limitBefore = mc.options.framerateLimit().get();
        pauseBefore = mc.options.pauseOnLostFocus;
        mc.options.enableVsync().set(false);
        mc.options.framerateLimit().set(260);
        mc.options.pauseOnLostFocus = false;
        IntegratedServer server = mc.getSingleplayerServer();
        if (server != null) {
            server.execute(() -> {
                CommandSourceStack source = server.createCommandSourceStack();
                server.getCommands().performPrefixedCommand(source, "time set noon");
                server.getCommands().performPrefixedCommand(source, "weather clear");
                server.getCommands().performPrefixedCommand(source, "execute as @a at @s run tp @s ~ 200 ~");
            });
        }
        OPhoneClient.LOGGER.info(P + "scene: phone away, HUD hidden, flying at y 200 looking 20 degrees down, noon, vsync off, no frame limit");
    }

    private void start(WorldCapture capture, VideoPreset preset, Feed feed) {
        expectWidth = preset.width;
        expectHeight = preset.height;
        capture.requestStream(feed, preset.width, preset.height, preset.fps, this::frame);
    }

    private void frame(ByteBuffer rgba) {
        received++;
        int bytes = expectWidth * expectHeight * 4;
        if (rgba.remaining() != bytes) {
            wrongSize++;
            return;
        }
        int sum = 0;
        for (int i = 0; i < bytes; i += 4 * 97) sum |= rgba.get(rgba.position() + i) | rgba.get(rgba.position() + i + 1);
        if (sum == 0) blank++;
        if (wantSnapshot) {
            wantSnapshot = false;
            snapshot = new byte[bytes];
            rgba.duplicate().get(snapshot);
        }
    }

    private void beginWindow(WorldCapture capture) {
        WorldCapture.StreamStats s = capture.streamStats();
        winNanos = System.nanoTime();
        winFrames = capture.frames();
        winReceived = received;
        winRenderNanos = s.renderThreadNanos;
        winIssued = s.issued;
        winSkipped = s.skippedBusy;
        winLate = s.droppedLate;
        winLatency = s.latencyNanos;
        winDelivered = s.delivered;
        for (Feed f : Feed.values()) winDraws[f.ordinal()] = capture.liveDraws(f);
        wrongSize = 0;
        blank = 0;
    }

    private double endWindow(WorldCapture capture, String name, VideoPreset preset, Feed feed) {
        WorldCapture.StreamStats s = capture.streamStats();
        double seconds = (System.nanoTime() - winNanos) / 1e9;
        double fps = (capture.frames() - winFrames) / seconds;
        long got = received - winReceived;
        double rate = got / seconds;
        long draws = capture.liveDraws(feed) - winDraws[feed.ordinal()];
        Feed other = feed == Feed.REAR ? Feed.SELFIE : Feed.REAR;
        long otherDraws = capture.liveDraws(other) - winDraws[other.ordinal()];
        long delivered = s.delivered - winDelivered;
        double msPerFrameOnRenderThread = delivered == 0 ? 0 : (s.renderThreadNanos - winRenderNanos) / 1e6 / delivered;
        double latencyMs = delivered == 0 ? 0 : (s.latencyNanos - winLatency) / 1e6 / delivered;
        String line = String.format(Locale.ROOT,
                "%-32s game %6.1f fps%s | frames %3d in %.2f s = %5.2f/s | %s draws %5.2f/s, %s %5.2f/s | read-backs %d, "
                        + "skipped busy %d, late %d, max in flight %d | render thread %.3f ms/frame | latency %.1f ms",
                name, fps, "",
                got, seconds, rate, feed, draws / seconds, other, otherDraws / seconds, s.issued - winIssued, s.skippedBusy - winSkipped,
                s.droppedLate - winLate, s.maxInFlight, msPerFrameOnRenderThread, latencyMs);
        OPhoneClient.LOGGER.info(P + "{}", line);
        table.add(line);
        if (preset != null) {
            if (rate < 0.85 * preset.fps || rate > 1.05 * preset.fps) {
                problems.add(name + ": " + String.format(Locale.ROOT, "%.2f", rate) + " frames/s, wanted about " + preset.fps);
            }
            if (wrongSize != 0) problems.add(name + ": " + wrongSize + " frames of the wrong size");
            if (blank != 0) problems.add(name + ": " + blank + " all-black frames");
            if (s.maxInFlight > WorldCapture.STREAM_MAX_IN_FLIGHT) problems.add("more than two read-backs in flight");
            if (draws / seconds > 1.1 * Math.max(preset.fps, 20)) {
                problems.add(name + ": the feed was drawn " + String.format(Locale.ROOT, "%.1f", draws / seconds)
                        + " times a second: viewfinder and stream did not share draws");
            }
            if (feed == Feed.SELFIE && otherDraws != 0) problems.add(name + ": the viewfinder was not on the streamed feed");
            if (capture.streamSpec() == null || capture.streamSpec().feed() != feed) problems.add(name + ": stream not running");
        }
        return fps;
    }

    private void snapshot(Minecraft mc) {
        wantSnapshot = true;
        Screenshot.takeScreenshot(mc.gameRenderer.mainRenderTarget(), image -> {
            try (image) {
                screenshotWidth = image.getWidth();
                screenshotHeight = image.getHeight();
                screenshot = new int[screenshotWidth * screenshotHeight];
                for (int y = 0; y < screenshotHeight; y++) {
                    for (int x = 0; x < screenshotWidth; x++) {
                        screenshot[x + y * screenshotWidth] = image.getPixel(x, y);
                    }
                }
            }
        });
    }

    private void compareOrientation() {
        if (snapshot == null || screenshot == null) {
            problems.add("orientation: no stream frame or screenshot to compare");
            return;
        }
        int w = expectWidth, h = expectHeight;
        double[][] stream = new double[GRID * GRID][3];
        int[] counts = new int[GRID * GRID];
        for (int y = 0; y < h; y++) {
            for (int x = 0; x < w; x++) {
                int cell = (y * GRID / h) * GRID + x * GRID / w;
                int i = (x + y * w) * 4;
                for (int c = 0; c < 3; c++) stream[cell][c] += snapshot[i + c] & 0xFF;
                counts[cell]++;
            }
        }
        for (int i = 0; i < stream.length; i++) for (int c = 0; c < 3; c++) stream[i][c] /= counts[i];
        double aspect = (double) screenshotWidth / screenshotHeight, target = 9.0 / 16.0;
        int cw = aspect > target ? (int) Math.round(screenshotHeight * target) : screenshotWidth;
        int ch = aspect > target ? screenshotHeight : (int) Math.round(screenshotWidth / target);
        int x0 = (screenshotWidth - cw) / 2, y0 = (screenshotHeight - ch) / 2;
        double[][] main = new double[GRID * GRID][3];
        int[] mainCounts = new int[GRID * GRID];
        for (int y = 0; y < ch; y++) {
            for (int x = 0; x < cw; x++) {
                int argb = screenshot[(x0 + x) + (y0 + y) * screenshotWidth];
                int cell = (y * GRID / ch) * GRID + x * GRID / cw;
                main[cell][0] += (argb >> 16) & 0xFF;
                main[cell][1] += (argb >> 8) & 0xFF;
                main[cell][2] += argb & 0xFF;
                mainCounts[cell]++;
            }
        }
        for (int i = 0; i < main.length; i++) for (int c = 0; c < 3; c++) main[i][c] /= mainCounts[i];
        double asIs = 0, flipped = 0, swapped = 0;
        for (int row = 0; row < GRID; row++) {
            for (int col = 0; col < GRID; col++) {
                double[] m = main[row * GRID + col];
                double[] s = stream[row * GRID + col];
                double[] f = stream[(GRID - 1 - row) * GRID + col];
                for (int c = 0; c < 3; c++) {
                    asIs += Math.abs(m[c] - s[c]);
                    flipped += Math.abs(m[c] - f[c]);
                    swapped += Math.abs(m[c] - s[2 - c]);
                }
            }
        }
        int n = GRID * GRID * 3;
        asIs /= n;
        flipped /= n;
        swapped /= n;
        double[] top = mean(stream, 0), bottom = mean(stream, GRID - 1);
        double[] mainTop = mean(main, 0), mainBottom = mean(main, GRID - 1);
        OPhoneClient.LOGGER.info(P + String.format(Locale.ROOT,
                "orientation: stream top row RGB (%.0f, %.0f, %.0f), bottom row (%.0f, %.0f, %.0f); main view top "
                        + "(%.0f, %.0f, %.0f), bottom (%.0f, %.0f, %.0f); mean error as read %.1f, upside down %.1f, "
                        + "red/blue swapped %.1f (of 255)", top[0], top[1], top[2], bottom[0], bottom[1], bottom[2],
                mainTop[0], mainTop[1], mainTop[2], mainBottom[0], mainBottom[1], mainBottom[2], asIs, flipped, swapped));
        if (!(asIs < 12 && flipped > 2 * asIs + 3 && swapped > 2 * asIs + 3)) {
            problems.add(String.format(Locale.ROOT, "orientation/channels: error %.1f as read, %.1f flipped, %.1f swapped",
                    asIs, flipped, swapped));
        }
        if (!(top[2] > top[0])) problems.add("orientation: the top of the stream frame is not sky blue");
        snapshot = null;
        screenshot = null;
    }

    private static double[] mean(double[][] cells, int row) {
        double[] m = new double[3];
        for (int col = 0; col < GRID; col++) for (int c = 0; c < 3; c++) m[c] += cells[row * GRID + col][c] / GRID;
        return m;
    }

    private void openSelfieViewfinder() {
        if (drawPhone) return;
        PhoneOS phone = os.get();
        drawPhone = true;
        phone.tap(180, 400);
        phone.openApp(CameraApp.ID);
        phone.tap(DevCameraCheck.FLIP_X, DevCameraCheck.CONTROLS_Y);
    }

    private void finish(Minecraft mc, WorldCapture capture) {
        drawPhone = false;
        mc.options.enableVsync().set(vsyncBefore);
        mc.options.framerateLimit().set(limitBefore);
        mc.options.pauseOnLostFocus = pauseBefore;
        if (mc.gui.hud.isHidden()) mc.gui.hud.toggle();
        WorldCapture.StreamStats s = capture.streamStats();
        OPhoneClient.LOGGER.info(P + "totals: read-backs {}, delivered {}, skipped busy {}, late {}, dropped as stopped "
                + "{}, given up {}, failures {}, max in flight {}", s.issued, s.delivered, s.skippedBusy, s.droppedLate,
                s.droppedStopped, s.abandoned, s.failures, s.maxInFlight);
        if (s.failures != 0) problems.add(s.failures + " stream failures");
        double base = baselines.stream().mapToDouble(Double::doubleValue).average().orElse(0);
        OPhoneClient.LOGGER.info(P + String.format(Locale.ROOT, "game fps without a stream: %s, mean %.1f",
                baselines.stream().map(f -> String.format(Locale.ROOT, "%.1f", f)).toList(), base));
        for (double[] w : streamed) {
            double fps = w[1];
            OPhoneClient.LOGGER.info(P + String.format(Locale.ROOT, "fps cost %-28s %7.1f fps vs %7.1f: %+.1f%%, %+.3f ms/frame",
                    WINDOWS.get((int) w[0]).name(), fps, base, 100 * (fps - base) / base, 1000 / fps - 1000 / base));
        }
        OPhoneClient.LOGGER.info(P + "check: {}", problems.isEmpty() ? "PASS" : "FAIL " + problems);
        OPhoneClient.LOGGER.info("oPhone dev camera check: done");
        mc.stop();
    }
}
