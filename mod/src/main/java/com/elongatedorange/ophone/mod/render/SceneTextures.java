package com.elongatedorange.ophone.mod.render;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.renderpearl.api.textures.FilterMode;
import com.mojang.renderpearl.api.textures.GpuSampler;
import com.mojang.renderpearl.api.textures.GpuTextureView;
import com.elongatedorange.ophone.core.ui.scene.Scene3D;
import com.elongatedorange.ophone.core.ui.scene.SceneMesh;
import com.elongatedorange.ophone.core.ui.scene.TextureRef;
import com.elongatedorange.ophone.mod.OPhoneClient;
import com.elongatedorange.ophone.mod.compat.Compat;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.TextureAtlas;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.data.AtlasIds;
import net.minecraft.resources.Identifier;
import org.jspecify.annotations.Nullable;

public final class SceneTextures {
    private static @Nullable Scene3D lastScene;
    private static Map<TextureRef, List<SceneMesh.Quad>> lastQuads = Map.of();

    private SceneTextures() {}

    public record Resolved(GpuTextureView view, GpuSampler sampler, float u0, float v0, float u1, float v1) {
        public float u(float u) { return u0 + u * (u1 - u0); }

        public float v(float v) { return v0 + v * (v1 - v0); }
    }

    public record Batch(GpuTextureView view, GpuSampler sampler, List<Part> parts) {}

    public record Part(Resolved where, List<SceneMesh.Quad> quads) {}

    public static Resolved resolve(TextureRef ref) {
        return switch (ref) {
            case TextureRef.Block b -> sprite(Identifier.tryParse(b.sprite()));
            case TextureRef.Entity e -> whole(Identifier.tryParse(Compat.sceneTexturePath(e.path())));
            case TextureRef.Builtin b ->
                    whole(Identifier.tryBuild(OPhoneClient.MOD_ID, "textures/" + b.name() + ".png"));
            case TextureRef.Skin s -> whole(McCanvas.localSkin().body().texturePath());
        };
    }

    public static List<Batch> batches(Scene3D scene) {
        if (scene != lastScene) {
            lastQuads = byTexture(SceneMesh.quads(scene));
            lastScene = scene;
        }
        return batch(lastQuads);
    }

    static Map<TextureRef, List<SceneMesh.Quad>> byTexture(List<SceneMesh.Quad> quads) {
        Map<TextureRef, List<SceneMesh.Quad>> out = new LinkedHashMap<>();
        for (SceneMesh.Quad q : quads) out.computeIfAbsent(q.texture(), t -> new ArrayList<>()).add(q);
        return out;
    }

    static List<Batch> batch(Map<TextureRef, List<SceneMesh.Quad>> byTexture) {
        Map<GpuTextureView, List<Part>> byView = new LinkedHashMap<>();
        Map<GpuTextureView, GpuSampler> samplers = new HashMap<>();
        byTexture.forEach((ref, quads) -> {
            Resolved r = resolve(ref);
            byView.computeIfAbsent(r.view(), v -> new ArrayList<>()).add(new Part(r, quads));
            samplers.putIfAbsent(r.view(), r.sampler());
        });
        List<Batch> batches = new ArrayList<>(byView.size());
        byView.forEach((view, parts) -> batches.add(new Batch(view, samplers.get(view), List.copyOf(parts))));
        return batches;
    }

    private static Resolved sprite(@Nullable Identifier name) {
        TextureAtlas atlas = Minecraft.getInstance().getAtlasManager().getAtlasOrThrow(AtlasIds.BLOCKS);
        TextureAtlasSprite sprite = name == null ? atlas.missingSprite() : atlas.getSprite(name);
        return new Resolved(atlas.getTextureView(), mipmapped(),
                sprite.getU0(), sprite.getV0(), sprite.getU1(), sprite.getV1());
    }

    private static GpuSampler mipmapped() {
        return RenderSystem.getSamplerCache().getClampToEdge(FilterMode.NEAREST, true);
    }

    private static Resolved whole(@Nullable Identifier path) {
        if (path == null) return sprite(null);
        GpuTextureView view = Minecraft.getInstance().getTextureManager().getTexture(path).getTextureView();
        return new Resolved(view, McCanvas.nearest(), 0f, 0f, 1f, 1f);
    }
}
