package com.elongatedorange.ophone.mod.call;

import com.elongatedorange.ophone.core.call.Calls;
import com.elongatedorange.ophone.core.os.PhoneSession;
import com.elongatedorange.ophone.core.phone.HudPills;
import com.elongatedorange.ophone.core.phone.PhoneState;
import com.elongatedorange.ophone.mod.Keybinds;
import com.elongatedorange.ophone.mod.OPhoneClient;
import java.util.function.Supplier;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;

public final class OnCallHud {
    static final String PILL_KEY = "ophone.call.on_call_pill";

    private static boolean failureLogged;

    private OnCallHud() {}

    public static void register(Supplier<PhoneSession> session, Supplier<Calls> calls) {
        HudElementRegistry.addLast(Identifier.fromNamespaceAndPath(OPhoneClient.MOD_ID, "on_call"),
                (graphics, delta) -> extract(graphics, delta, session.get(), calls.get()));
    }

    static boolean shows(boolean inWorld, boolean hudHidden, PhoneState phone, boolean firstPerson,
                         boolean phoneNotDrawn, Calls.Phase phase) {
        return HudPills.shows(inWorld, hudHidden, phone, firstPerson, phoneNotDrawn,
                phase == Calls.Phase.CONNECTING || phase == Calls.Phase.ACTIVE);
    }

    private static void extract(GuiGraphicsExtractor graphics, DeltaTracker delta, PhoneSession session, Calls calls) {
        try {
            Minecraft mc = Minecraft.getInstance();
            if (session == null || calls == null
                    || !shows(mc.level != null, mc.gui.hud.isHidden(), session.controller().state(),
                            mc.options.getCameraType().isFirstPerson(), OPhoneClient.phoneNotDrawn(mc),
                            calls.phase())) {
                return;
            }
            IncomingCallHud.draw(graphics,
                    Component.translatable(PILL_KEY, Keybinds.raise().getTranslatedKeyMessage()));
        } catch (RuntimeException e) {
            if (!failureLogged) {
                failureLogged = true;
                OPhoneClient.LOGGER.error("oPhone: the on-call pill failed; further failures are not logged", e);
            }
        }
    }
}
