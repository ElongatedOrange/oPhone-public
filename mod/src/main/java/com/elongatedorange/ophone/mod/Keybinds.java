package com.elongatedorange.ophone.mod;

import com.elongatedorange.ophone.mod.compat.Compat;
import com.mojang.blaze3d.platform.InputConstants;
import java.util.ArrayList;
import java.util.List;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.minecraft.client.KeyMapping;
import net.minecraft.resources.Identifier;

public final class Keybinds {
    private static KeyMapping raise;
    private static KeyMapping focus;
    private static KeyMapping testNotification;

    private Keybinds() {}

    static void register() {
        KeyMapping.Category category =
                KeyMapping.Category.register(Identifier.fromNamespaceAndPath(OPhoneClient.MOD_ID, "ophone"));
        raise = KeyMappingHelper.registerKeyMapping(
                new KeyMapping("key.ophone.raise", InputConstants.KEY_R, category));
        focus = KeyMappingHelper.registerKeyMapping(
                new KeyMapping("key.ophone.focus", InputConstants.KEY_Z, category));
        testNotification = KeyMappingHelper.registerKeyMapping(
                new KeyMapping("key.ophone.test_notification", InputConstants.UNKNOWN.getValue(), category));
    }

    public static KeyMapping raise() { return raise; }

    public static KeyMapping focus() { return focus; }

    public static KeyMapping testNotification() { return testNotification; }

    public static boolean isPhoneKey(InputConstants.Key key) {
        return Compat.matches(raise, key) || Compat.matches(focus, key) || Compat.matches(testNotification, key);
    }

    public static boolean isPhoneMapping(KeyMapping mapping) {
        return mapping != null && (mapping == raise || mapping == focus || mapping == testNotification);
    }

    static List<String> defaultClashes(KeyMapping[] all) {
        List<String> clashes = new ArrayList<>();
        for (KeyMapping other : all) {
            if (other == raise || other == focus) continue;
            InputConstants.Key key = other.getDefaultKey();
            if (key.equals(raise.getDefaultKey()) || key.equals(focus.getDefaultKey())) {
                clashes.add(other.getName());
            }
        }
        return clashes;
    }
}
