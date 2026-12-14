package com.elongatedorange.ophone.mod.compat;

import com.elongatedorange.ophone.mod.mixin.GameRendererAccessor;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.TextureFilteringMethod;
import net.minecraft.client.renderer.GameRenderer;

public final class CameraPass {
    private CameraPass() {}

    public static boolean levelRendered(Minecraft mc) {
        return mc.isGameLoadFinished() && mc.level != null;
    }

    public static void render(Minecraft mc) {
        GameRenderer gameRenderer = mc.gameRenderer;
        GameRendererAccessor access = (GameRendererAccessor) gameRenderer;
        DeltaTracker delta = mc.getDeltaTracker();
        boolean hideGui = mc.options.hideGui;
        LevelRendererPass levelPass = (LevelRendererPass) mc.levelRenderer;
        levelPass.ophone$beforePass();
        try {
            gameRenderer.setRenderBlockOutline(false);
            mc.options.hideGui = true;
            gameRenderer.updateCamera(delta);
            access.ophone$globalSettingsUniform().update(mc.getWindow().getWidth(), mc.getWindow().getHeight(),
                    mc.options.glintStrength().get(), mc.level == null ? 0L : mc.level.getGameTime(), delta,
                    mc.options.getMenuBackgroundBlurriness(), gameRenderer.getMainCamera(),
                    mc.options.textureFiltering().get() == TextureFilteringMethod.RGSS);
            gameRenderer.renderLevel(delta);
        } finally {
            levelPass.ophone$afterPass();
            mc.options.hideGui = hideGui;
            gameRenderer.setRenderBlockOutline(true);
            access.ophone$fogRenderer().endFrame();
        }
    }
}
