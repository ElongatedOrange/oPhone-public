package com.elongatedorange.ophone.mod.call;

import com.elongatedorange.ophone.core.call.MediaEngine;
import com.elongatedorange.ophone.media.RtcMediaEngine;
import com.elongatedorange.ophone.mod.OPhoneClient;
import net.minecraft.client.Minecraft;

public final class CallMedia {
    private RtcMediaEngine engine;
    private boolean created;
    private boolean reported;

    public MediaEngine engine() {
        return engine;
    }

    public void tick(boolean onlineConsent, boolean libraryReady) {
        if (!created && onlineConsent && libraryReady) {
            created = true;
            try {
                engine = new RtcMediaEngine(task -> Minecraft.getInstance().schedule(task));
            } catch (Throwable t) {
                reported = true;
                OPhoneClient.LOGGER.info("oPhone call engine: unavailable ({})", t.getClass().getSimpleName());
                OPhoneClient.LOGGER.debug("oPhone call engine construction failed", t);
            }
        }
        if (engine == null || reported) {
            return;
        }
        String line = outcome(engine.available(), engine.failureReason());
        if (line != null) {
            reported = true;
            OPhoneClient.LOGGER.info(line);
        }
    }

    static String outcome(boolean available, String failureReason) {
        if (failureReason != null) {
            return "oPhone call engine: unavailable (" + failureReason + ")";
        }
        return available ? "oPhone call engine: available" : null;
    }

    public void close() {
        RtcMediaEngine e = engine;
        engine = null;
        if (e == null) {
            return;
        }
        Thread closer = new Thread(() -> {
            try {
                e.close();
            } catch (Throwable t) {
                OPhoneClient.LOGGER.warn("oPhone call engine did not close cleanly", t);
            }
        }, "ophone-media-close");
        closer.setDaemon(true);
        closer.start();
    }
}
