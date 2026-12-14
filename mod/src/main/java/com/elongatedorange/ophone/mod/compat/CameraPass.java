package com.elongatedorange.ophone.mod.compat;

import com.elongatedorange.ophone.mod.mixin.GameRendererAccessor;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.TextureFilteringMethod;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.client.renderer.state.GameRenderState;
import net.minecraft.client.renderer.state.OptionsRenderState;
import net.minecraft.client.renderer.state.level.LevelRenderState;

public final class CameraPass {
    private CameraPass() {}

    public static boolean levelRendered(Minecraft mc) {
        return mc.gameRenderer.gameRenderState().shouldRenderLevel;
    }

    public static void render(Minecraft mc) {
        GameRenderer gameRenderer = mc.gameRenderer;
        GameRendererAccessor access = (GameRendererAccessor) gameRenderer;
        GameRenderState state = gameRenderer.gameRenderState();
        DeltaTracker delta = mc.getDeltaTracker();
        boolean hudHidden = state.guiRenderState.isHudHidden;
        try {
            gameRenderer.setRenderBlockOutline(false);
            gameRenderer.update(delta);
            float partialTick = delta.getGameTimeDeltaPartialTick(false);
            access.ophone$extractCamera(delta, partialTick);
            mc.levelExtractor.extract(delta, gameRenderer.mainCamera(), partialTick);
            state.guiRenderState.isHudHidden = true;
            OptionsRenderState options = state.optionsRenderState;
            LevelRenderState level = state.levelRenderState;
            access.ophone$globalSettingsUniform().update(state.windowRenderState.width, state.windowRenderState.height,
                    options.glintStrength, level.gameTime, level.worldPartialTicks, options.menuBackgroundBlurriness,
                    level.cameraRenderState.pos, options.textureFiltering == TextureFilteringMethod.RGSS);
            gameRenderer.renderLevel();
        } finally {
            state.guiRenderState.isHudHidden = hudHidden;
            gameRenderer.setRenderBlockOutline(true);
            access.ophone$fogRenderer().endFrame();
        }
    }
}
