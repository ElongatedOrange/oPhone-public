package com.elongatedorange.ophone.core.online;

public record OnlineGate(boolean allowed, String reasonLine) {
    public static OnlineGate evaluate(boolean onlineAccount, boolean multiplayerAllowed, boolean chatAllowed,
                                      boolean banned, boolean consent) {
        if (banned) {
            return denied("This Minecraft account is banned from online play.");
        }
        if (!multiplayerAllowed) {
            return denied("Multiplayer is turned off for this Minecraft account.");
        }
        if (!chatAllowed) {
            return denied("Chat is turned off for this Minecraft account.");
        }
        if (!onlineAccount) {
            return denied("Online features need a signed-in Minecraft account.");
        }
        if (!consent) {
            return denied("Turn on online features to use this.");
        }
        return new OnlineGate(true, "");
    }

    public static OnlineGate checking() {
        return denied("Checking your Minecraft account.");
    }

    private static OnlineGate denied(String reasonLine) {
        return new OnlineGate(false, reasonLine);
    }
}
