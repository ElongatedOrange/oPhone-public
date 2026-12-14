package com.elongatedorange.ophone.mod.call;

import com.elongatedorange.ophone.core.call.CallView;
import com.elongatedorange.ophone.core.call.Calls;
import com.elongatedorange.ophone.core.os.PhoneSession;
import com.elongatedorange.ophone.core.phone.PhoneState;
import com.elongatedorange.ophone.mod.Keybinds;
import com.elongatedorange.ophone.mod.OPhoneClient;
import java.util.UUID;
import java.util.function.Supplier;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;

public final class IncomingCallHud {
    static final String BANNER_KEY = "ophone.call.incoming_banner";
    static final String VIDEO_BANNER_KEY = "ophone.call.incoming_video_banner";
    static final String GROUP_BANNER_KEY = "ophone.call.group_invite_banner";
    static final String UNKNOWN_KEY = "ophone.call.unknown_caller";
    private static final int TOP = 4, PAD_X = 6, PAD_Y = 4, BACKING = 0xC0101012, TEXT = 0xFFFFFFFF;

    private static boolean failureLogged;

    private IncomingCallHud() {}

    public static void register(Supplier<PhoneSession> session, Supplier<Calls> calls) {
        HudElementRegistry.addLast(Identifier.fromNamespaceAndPath(OPhoneClient.MOD_ID, "incoming_call"),
                (graphics, delta) -> extract(graphics, delta, session.get(), calls.get()));
    }

    private static void extract(GuiGraphicsExtractor graphics, DeltaTracker delta, PhoneSession session, Calls calls) {
        try {
            if (session == null || calls == null || session.controller().state() != PhoneState.AWAY
                    || !session.os().ringing()) {
                return;
            }
            CallView view = calls.current().orElse(null);
            String name = view == null ? "" : callerName(calls, view);
            Component who = name.isEmpty() ? Component.translatable(UNKNOWN_KEY) : Component.literal(name);
            String key = calls.groupRing() ? GROUP_BANNER_KEY
                    : view != null && view.videoAllowed() ? VIDEO_BANNER_KEY : BANNER_KEY;
            draw(graphics, Component.translatable(key, who, Keybinds.raise().getTranslatedKeyMessage()));
        } catch (RuntimeException e) {
            if (!failureLogged) {
                failureLogged = true;
                OPhoneClient.LOGGER.error("oPhone: the incoming call banner failed; further failures are not logged", e);
            }
        }
    }

    static void draw(GuiGraphicsExtractor graphics, Component text) {
        Font font = Minecraft.getInstance().font;
        int w = font.width(text);
        int x = (graphics.guiWidth() - w) / 2;
        graphics.fill(x - PAD_X, TOP, x + w + PAD_X, TOP + font.lineHeight + 2 * PAD_Y, BACKING);
        graphics.text(font, text, x, TOP + PAD_Y, TEXT, false);
    }

    private static String callerName(Calls calls, CallView view) {
        UUID caller = calls.caller().orElse(null);
        for (CallView.Participant p : view.others()) {
            if (p.uuid().equals(caller)) return p.name();
        }
        return view.others().isEmpty() ? "" : view.others().getFirst().name();
    }
}
