package com.elongatedorange.ophone.mod.maps;

import com.elongatedorange.ophone.core.call.Calls;
import com.elongatedorange.ophone.core.online.Online;
import com.elongatedorange.ophone.core.os.PhoneSession;
import com.elongatedorange.ophone.core.phone.HudPills;
import com.elongatedorange.ophone.core.phone.PhoneState;
import com.elongatedorange.ophone.mod.Keybinds;
import com.elongatedorange.ophone.mod.OPhoneClient;
import java.util.function.Supplier;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;

public final class LiveShareHud {
    static final String PILL_KEY = "ophone.maps.sharing_pill";
    private static final int TOP = 4, PAD_X = 6, PAD_Y = 4, BACKING = 0xC0101012, TEXT = 0xFFFFFFFF;
    private static final int DOT = 5, DOT_GAP = 5, DOT_COLOUR = 0xFF34C759, LINE_GAP = 3;

    private static boolean failureLogged;

    private LiveShareHud() {}

    public static void register(Supplier<PhoneSession> session, Supplier<Online> online) {
        HudElementRegistry.addLast(Identifier.fromNamespaceAndPath(OPhoneClient.MOD_ID, "live_share"),
                (graphics, delta) -> extract(graphics, delta, session.get(), online.get()));
    }

    static boolean shows(boolean inWorld, boolean hudHidden, PhoneState phone, boolean firstPerson,
                         boolean phoneNotDrawn, boolean sharingLive) {
        return HudPills.shows(inWorld, hudHidden, phone, firstPerson, phoneNotDrawn, sharingLive);
    }

    static boolean callLineShown(boolean ringing, Calls.Phase phase, PhoneState phone) {
        return (ringing && phone == PhoneState.AWAY) || phase == Calls.Phase.CONNECTING
                || phase == Calls.Phase.ACTIVE;
    }

    public static void draw(GuiGraphicsExtractor graphics, boolean secondLine) {
        Font font = Minecraft.getInstance().font;
        int lineHeight = font.lineHeight + 2 * PAD_Y;
        int top = TOP + (secondLine ? lineHeight + LINE_GAP : 0);
        Component text = Component.translatable(PILL_KEY, Keybinds.raise().getTranslatedKeyMessage());
        int w = DOT + DOT_GAP + font.width(text);
        int x = (graphics.guiWidth() - w) / 2;
        graphics.fill(x - PAD_X, top, x + w + PAD_X, top + lineHeight, BACKING);
        int dotY = top + (lineHeight - DOT) / 2;
        graphics.fill(x, dotY, x + DOT, dotY + DOT, DOT_COLOUR);
        graphics.text(font, text, x + DOT + DOT_GAP, top + PAD_Y, TEXT, false);
    }

    private static void extract(GuiGraphicsExtractor graphics, DeltaTracker delta, PhoneSession session,
                                Online online) {
        try {
            Minecraft mc = Minecraft.getInstance();
            if (session == null || online == null || !shows(mc.level != null, mc.gui.hud.isHidden(),
                    session.controller().state(), mc.options.getCameraType().isFirstPerson(),
                    OPhoneClient.phoneNotDrawn(mc), online.locations().sharingLive())) {
                return;
            }
            draw(graphics, callLineShown(session.os().ringing(), session.os().callPhase(),
                    session.controller().state()));
        } catch (RuntimeException e) {
            if (!failureLogged) {
                failureLogged = true;
                OPhoneClient.LOGGER.error("oPhone: the sharing-location pill failed; further failures are not logged",
                        e);
            }
        }
    }
}
