package com.elongatedorange.ophone.mod.render;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.renderpearl.api.pipeline.RenderPipeline;
import com.mojang.renderpearl.api.textures.FilterMode;
import com.mojang.renderpearl.api.textures.GpuSampler;
import com.mojang.renderpearl.api.textures.GpuTextureView;
import com.elongatedorange.ophone.core.online.OgMedia;
import com.elongatedorange.ophone.core.ui.Align;
import com.elongatedorange.ophone.core.ui.Canvas;
import com.elongatedorange.ophone.core.ui.CoverCrop;
import com.elongatedorange.ophone.core.ui.FigureLayout;
import com.elongatedorange.ophone.core.ui.FigurePose;
import com.elongatedorange.ophone.core.ui.FontWeight;
import com.elongatedorange.ophone.core.ui.ImageRef;
import com.elongatedorange.ophone.core.ui.SkinInfo;
import com.elongatedorange.ophone.core.ui.scene.Scene3D;
import com.elongatedorange.ophone.mod.OPhoneClient;
import com.elongatedorange.ophone.mod.compat.Compat;
import com.elongatedorange.ophone.mod.maps.SurfaceMap;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Deque;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.font.TextRenderable;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.client.resources.DefaultPlayerSkin;
import net.minecraft.network.chat.FontDescription;
import net.minecraft.network.chat.Style;
import net.minecraft.resources.Identifier;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.util.LightCoordsUtil;
import net.minecraft.world.entity.player.PlayerModelPart;
import net.minecraft.world.entity.player.PlayerModelType;
import net.minecraft.world.entity.player.PlayerSkin;
import org.joml.Matrix4f;
import org.jspecify.annotations.Nullable;

public final class McCanvas implements Canvas {
    static final float LINE_EM = (1984f + 494f) / 2048f;
    private static final float LARGE_EM_PX = 56f;
    private static final float THICKEN_REGULAR_EM = 0.03f;
    private static final float THICKEN_SEMIBOLD_EM = 0.012f;
    private static final float THICKEN_MIN_PX = 0.35f;
    private static final float THICKEN_MAX_PX = 2.5f;
    private static final float SMALL_FONT_PX = 8f;
    private static final float LARGE_FONT_PX = 16f;
    private static final FontDescription REGULAR = font("ui");
    private static final FontDescription SEMIBOLD = font("ui_semibold");
    private static final FontDescription REGULAR_LARGE = font("ui_large");
    private static final FontDescription SEMIBOLD_LARGE = font("ui_semibold_large");
    private static final int PLACEHOLDER = 0xFF2C2C2E;
    private static final String UNAVAILABLE = "Photo unavailable";
    private static final float UNAVAILABLE_SIZE = 15;
    private static final int UNAVAILABLE_ARGB = 0xFF8E8E93;
    private static final float SKIN_SIZE = 64f;

    private final float scale;
    private final int widthPx;
    private final int heightPx;
    private final List<Element> elements = new ArrayList<>();
    private final Deque<Clip> clips = new ArrayDeque<>();
    private final Deque<float[]> layers = new ArrayDeque<>();
    private float ls = 1f, lx, ly, la = 1f;

    McCanvas(float scale, int widthPx, int heightPx) {
        this.scale = scale;
        this.widthPx = widthPx;
        this.heightPx = heightPx;
    }

    void reset() {
        elements.clear();
        clips.clear();
        layers.clear();
        ls = 1f;
        lx = 0f;
        ly = 0f;
        la = 1f;
    }

    List<Element> elements() {
        return elements;
    }

    @Override
    public void fillRect(float x, float y, float w, float h, int argb) {
        if (w <= 0 || h <= 0) return;
        int faded = a(argb);
        add(Shape.rect(clip(),
                X(x), Y(y), X(x + w), Y(y + h), faded, faded));
    }

    @Override
    public void fillRoundRect(float x, float y, float w, float h, float radius, int argb) {
        if (w <= 0 || h <= 0) return;
        float r = Math.min(radius, Math.min(w, h) / 2);
        if (r * S() < 0.5f) {
            fillRect(x, y, w, h, argb);
            return;
        }
        add(Shape.roundRect(RenderPipelines.GUI, null, null, clip(),
                X(x), Y(y), X(x + w), Y(y + h), r * S(), a(argb), false, false));
    }

    @Override
    public void gradient(float x, float y, float w, float h, int topArgb, int bottomArgb) {
        if (w <= 0 || h <= 0) return;
        add(Shape.rect(clip(),
                X(x), Y(y), X(x + w), Y(y + h), a(topArgb), a(bottomArgb)));
    }

    @Override
    public void text(String s, float x, float y, float size, FontWeight weight, int colour, Align align) {
        if (s.isEmpty() || size <= 0) return;
        int argb = a(colour);
        if ((argb >>> 24) == 0) return;
        Face face = face(size, weight);
        FormattedCharSequence seq = FormattedCharSequence.forward(s, Style.EMPTY.withFont(face.font));
        Font font = Minecraft.getInstance().font;
        float k = size * S() / face.lineFontPx;
        float left = switch (align) {
            case LEFT -> x;
            case CENTER -> x - textWidth(s, size, weight) / 2;
            case RIGHT -> x - textWidth(s, size, weight);
        };
        Matrix4f pose = new Matrix4f().translation(X(left), Y(y), 0f).scale(k, k, 1f);
        float thicken = thickenPx(size, weight);
        boolean opaque = (argb >>> 24) == 0xFF;
        Matrix4f bold = new Matrix4f().translation(X(left) + thicken, Y(y), 0f).scale(k, k, 1f);
        Clip clip = clip();
        font.prepareText(seq, 0f, 0f, argb, false, false, 0).visit(new Font.GlyphVisitor() {
            @Override
            public void acceptRenderable(TextRenderable renderable) {
                add(new Glyph(renderable, pose, clip));
                if (opaque) add(new Glyph(renderable, bold, clip));
            }
        });
    }

    @Override
    public float textWidth(String s, float size, FontWeight weight) {
        if (s.isEmpty() || size <= 0) return 0f;
        Face face = face(size, weight);
        FormattedCharSequence seq = FormattedCharSequence.forward(s, Style.EMPTY.withFont(face.font));
        return Minecraft.getInstance().font.getSplitter().stringWidth(seq) * size / face.lineFontPx;
    }

    @Override
    public void image(ImageRef ref, float x, float y, float w, float h, float cornerRadius) {
        if (w <= 0 || h <= 0) return;
        switch (ref) {
            case ImageRef.Builtin b -> builtin(b.name(), x, y, w, h, cornerRadius);
            case ImageRef.Photo p -> texture(OPhoneClient.photoTextures().view(p.id(), w * S(), h * S()), false,
                    x, y, w, h, cornerRadius);
            case ImageRef.Live l -> {
                OPhoneClient.worldCapture().requestLive(l.feed());
                texture(OPhoneClient.worldCapture().liveTexture(l.feed()), true, x, y, w, h, cornerRadius);
            }
            case ImageRef.Clip clip -> {
                GpuTextureView playing = OPhoneClient.clipTextures().view(clip.id(), clip.frame());
                texture(playing != null ? playing : OPhoneClient.photoTextures().view(clip.id(), w * S(), h * S()),
                        false, x, y, w, h, cornerRadius);
            }
            case ImageRef.FilteredPhoto p -> texture(OPhoneClient.photoTextures().viewFiltered(p.id(), p.filter(),
                    w * S(), h * S()), false, x, y, w, h, cornerRadius);
            case ImageRef.FilteredClip clip -> {
                GpuTextureView playing = OPhoneClient.draftTextures().view(clip.id(), clip.frame(), clip.filter());
                texture(playing != null ? playing : OPhoneClient.photoTextures().viewFiltered(clip.id(),
                        clip.filter(), w * S(), h * S()), false, x, y, w, h, cornerRadius);
            }
            case ImageRef.Received r -> {
                PhotoTextures photos = OPhoneClient.photoTextures();
                GpuTextureView view = photos.viewMessagePhoto(r.peer(), r.file());
                if (view == null && photos.messagePhotoFailed(r.peer(), r.file())) {
                    unavailable(x, y, w, h, cornerRadius);
                } else {
                    texture(view, false, x, y, w, h, cornerRadius);
                }
            }
            case ImageRef.OgThumb t -> ogThumb(t.postId(), x, y, w, h, cornerRadius);
            case ImageRef.OgPhoto p -> {
                OgMedia.State state = OPhoneClient.ogMedia().photo(p.postId());
                PhotoTextures photos = OPhoneClient.photoTextures();
                if (state != OgMedia.State.READY) {
                    photos.retryOgPhoto(p.postId());
                    waiting(state, x, y, w, h, cornerRadius);
                } else {
                    GpuTextureView view = photos.viewOgPhoto(p.postId());
                    if (view == null && photos.ogPhotoFailed(p.postId())) {
                        ogUnavailable(x, y, w, h, cornerRadius);
                    } else {
                        texture(view, false, x, y, w, h, cornerRadius);
                    }
                }
            }
            case ImageRef.OgReel reel -> {
                GpuTextureView playing = OPhoneClient.ogMedia().reel(reel.postId()) == OgMedia.State.READY
                        ? OPhoneClient.reelTextures().view(reel.postId(), reel.frame()) : null;
                if (playing != null) {
                    texture(playing, false, x, y, w, h, cornerRadius);
                } else {
                    ogThumb(reel.postId(), x, y, w, h, cornerRadius);
                }
            }
            case ImageRef.CallVideo v -> {
                GpuTextureView view = OPhoneClient.callVideoTextures().view(v.peer());
                if (view != null) texture(view, false, x, y, w, h, cornerRadius);
            }
            case ImageRef.Vanilla v -> {
                Identifier id = Identifier.tryParse(Compat.sceneTexturePath(v.path()));
                if (id == null) {
                    fillRoundRect(x, y, w, h, cornerRadius, PLACEHOLDER);
                } else {
                    GpuTextureView view = Minecraft.getInstance().getTextureManager().getTexture(id).getTextureView();
                    if (v.turn() != 0f) {
                        float cx = X(x + w / 2), cy = Y(y + h / 2), hw = w * S() / 2, hh = h * S() / 2;
                        float cos = (float) Math.cos(v.turn()), sin = (float) Math.sin(v.turn());
                        float[] corners = {-hw, -hh, -hw, hh, hw, hh, hw, -hh};
                        float[] xy = new float[8];
                        for (int i = 0; i < 8; i += 2) {
                            xy[i] = cx + corners[i] * cos - corners[i + 1] * sin;
                            xy[i + 1] = cy + corners[i] * sin + corners[i + 1] * cos;
                        }
                        int tint = a(v.tint());
                        add(new Shape(RenderPipelines.GUI_TEXTURED, view, nearest(), clip(), xy,
                                new float[] {v.u0(), v.v0(), v.u0(), v.v1(), v.u1(), v.v1(), v.u1(), v.v0()},
                                new int[] {tint, tint, tint, tint}, false));
                        return;
                    }
                    add(Shape.roundRect(RenderPipelines.GUI_TEXTURED, view, nearest(), clip(), X(x), Y(y),
                            X(x + w), Y(y + h), Math.min(cornerRadius, Math.min(w, h) / 2) * S(), a(v.tint()),
                            true, false, new CoverCrop.UvRect(v.u0(), v.v0(), v.u1(), v.v1())));
                }
            }
            case ImageRef.SurfaceMap m -> {
                SurfaceMap.Picture map = OPhoneClient.surfaceMap().picture(m.blocksAcross(), w, h);
                if (map != null) {
                    add(Shape.roundRect(RenderPipelines.GUI_TEXTURED, map.view(), nearest(), clip(), X(x), Y(y),
                            X(x + w), Y(y + h), Math.min(cornerRadius, Math.min(w, h) / 2) * S(), a(0xFFFFFFFF),
                            true, false, map.crop()));
                }
            }
        }
    }

    private void ogThumb(String postId, float x, float y, float w, float h, float cornerRadius) {
        OgMedia.State state = OPhoneClient.ogMedia().thumb(postId);
        PhotoTextures photos = OPhoneClient.photoTextures();
        if (state != OgMedia.State.READY) {
            photos.retryOgThumb(postId);
            waiting(state, x, y, w, h, cornerRadius);
            return;
        }
        GpuTextureView view = photos.viewOgThumb(postId);
        if (view == null && photos.ogThumbFailed(postId)) {
            ogUnavailable(x, y, w, h, cornerRadius);
        } else {
            texture(view, false, x, y, w, h, cornerRadius);
        }
    }

    private void waiting(OgMedia.State state, float x, float y, float w, float h, float cornerRadius) {
        if (state == OgMedia.State.FAILED) {
            ogUnavailable(x, y, w, h, cornerRadius);
        } else {
            fillRoundRect(x, y, w, h, cornerRadius, PLACEHOLDER);
        }
    }

    private void ogUnavailable(float x, float y, float w, float h, float cornerRadius) {
        if (w >= textWidth(UNAVAILABLE, UNAVAILABLE_SIZE, FontWeight.REGULAR)) {
            unavailable(x, y, w, h, cornerRadius);
        } else {
            fillRoundRect(x, y, w, h, cornerRadius, PLACEHOLDER);
        }
    }

    private void unavailable(float x, float y, float w, float h, float cornerRadius) {
        fillRoundRect(x, y, w, h, cornerRadius, PLACEHOLDER);
        if (h >= UNAVAILABLE_SIZE) {
            text(UNAVAILABLE, x + w / 2, y + (h - UNAVAILABLE_SIZE) / 2, UNAVAILABLE_SIZE,
                    FontWeight.REGULAR, UNAVAILABLE_ARGB, Align.CENTER);
        }
    }

    private void texture(@Nullable GpuTextureView view, boolean flipV, float x, float y, float w, float h,
                         float cornerRadius) {
        if (view == null) {
            fillRoundRect(x, y, w, h, cornerRadius, PLACEHOLDER);
            return;
        }
        float r = Math.min(cornerRadius, Math.min(w, h) / 2) * S();
        CoverCrop.UvRect crop = CoverCrop.cover(w, h, view.getWidth(0), view.getHeight(0));
        add(Shape.roundRect(RenderPipelines.GUI_TEXTURED, view, linear(), clip(),
                X(x), Y(y), X(x + w), Y(y + h), r, a(0xFFFFFFFF), true, flipV, crop));
    }

    private void builtin(String name, float x, float y, float w, float h, float cornerRadius) {
        Identifier id = Identifier.tryBuild(OPhoneClient.MOD_ID, "textures/" + name + ".png");
        if (id == null) {
            fillRoundRect(x, y, w, h, cornerRadius, PLACEHOLDER);
            return;
        }
        GpuTextureView view = Minecraft.getInstance().getTextureManager().getTexture(id).getTextureView();
        float r = Math.min(cornerRadius, Math.min(w, h) / 2) * S();
        add(Shape.roundRect(RenderPipelines.GUI_TEXTURED, view, linear(), clip(),
                X(x), Y(y), X(x + w), Y(y + h), r, a(0xFFFFFFFF), true, false));
    }

    @Override
    public void playerFigure(float x, float y, float height, FigurePose pose) {
        if (height <= 0) return;
        Minecraft mc = Minecraft.getInstance();
        PlayerSkin skin = localSkin();
        Set<FigureLayout.Overlay> overlays = shownOverlays();
        GpuTextureView view = mc.getTextureManager().getTexture(skin.body().texturePath()).getTextureView();
        Clip clip = clip();
        int tint = a(0xFFFFFFFF);
        for (FigureLayout.Part p : FigureLayout.layout(pose, isSlim(skin), overlays,
                x, y, height)) {
            float x0 = X(p.x()), y0 = Y(p.y()), x1 = X(p.x() + p.w()), y1 = Y(p.y() + p.h());
            float u0 = p.u0() / SKIN_SIZE, v0 = p.v0() / SKIN_SIZE, u1 = p.u1() / SKIN_SIZE, v1 = p.v1() / SKIN_SIZE;
            add(new Shape(RenderPipelines.GUI_TEXTURED, view, nearest(), clip,
                    new float[] {x0, y0, x0, y1, x1, y1, x1, y0}, new float[] {u0, v0, u0, v1, u1, v1, u1, v0},
                    new int[] {tint, tint, tint, tint}, false));
        }
    }

    @Override
    public SkinInfo playerSkin() {
        return new SkinInfo(isSlim(localSkin()), shownOverlays());
    }

    @Override
    public void scene(float x, float y, float w, float h, Scene3D scene) {
        if (w <= 0 || h <= 0) return;
        Clip box = new Clip(Math.round(X(x)), Math.round(Y(y)), Math.round(X(x + w)), Math.round(Y(y + h)));
        add(new SceneElement(scene, clip(), box));
    }

    static PlayerSkin localSkin() {
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer player = mc.player;
        return player != null ? player.getSkin() : DefaultPlayerSkin.get(mc.getUser().getProfileId());
    }

    private static boolean isSlim(PlayerSkin skin) {
        return skin.model() == PlayerModelType.SLIM;
    }

    private static Set<FigureLayout.Overlay> shownOverlays() {
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer player = mc.player;
        Set<FigureLayout.Overlay> overlays = EnumSet.noneOf(FigureLayout.Overlay.class);
        for (FigureLayout.Overlay o : FigureLayout.Overlay.values()) {
            PlayerModelPart part = modelPart(o);
            if (player != null ? player.isModelPartShown(part) : mc.options.isModelPartEnabled(part)) overlays.add(o);
        }
        return overlays;
    }

    @Override
    public void pushClip(float x, float y, float w, float h) {
        Clip box = new Clip((int) Math.floor(X(x)), (int) Math.floor(Y(y)),
                (int) Math.ceil(X(x + w)), (int) Math.ceil(Y(y + h)));
        Clip current = clips.peek();
        clips.push(current == null ? box.intersect(new Clip(0, 0, widthPx, heightPx)) : box.intersect(current));
    }

    @Override
    public void popClip() {
        if (!clips.isEmpty()) clips.pop();
    }

    private @Nullable Clip clip() {
        return clips.peek();
    }

    private void add(Element e) {
        Clip c = e.clip();
        if (c == null || !c.isEmpty()) elements.add(e);
    }

    @Override
    public void pushLayer(float dx, float dy, float layerScale, float alpha) {
        layers.push(new float[] {ls, lx, ly, la});
        lx += dx * ls;
        ly += dy * ls;
        ls *= layerScale;
        la *= Math.clamp(alpha, 0f, 1f);
    }

    @Override
    public void popLayer() {
        float[] saved = layers.poll();
        if (saved == null) return;
        ls = saved[0];
        lx = saved[1];
        ly = saved[2];
        la = saved[3];
    }

    private float X(float units) {
        return (units * ls + lx) * scale;
    }

    private float Y(float units) {
        return (units * ls + ly) * scale;
    }

    private float S() {
        return scale * ls;
    }

    private int a(int argb) {
        if (la >= 1f) return argb;
        return (Math.round((argb >>> 24) * la) << 24) | (argb & 0x00FFFFFF);
    }

    private float thickenPx(float size, FontWeight weight) {
        float emPx = size * S() / LINE_EM;
        float px = emPx * (weight == FontWeight.SEMIBOLD ? THICKEN_SEMIBOLD_EM : THICKEN_REGULAR_EM);
        return Math.clamp(px, THICKEN_MIN_PX, THICKEN_MAX_PX);
    }

    private Face face(float size, FontWeight weight) {
        float emPx = size * S() / LINE_EM;
        boolean large = emPx > LARGE_EM_PX;
        FontDescription font = weight == FontWeight.SEMIBOLD
                ? (large ? SEMIBOLD_LARGE : SEMIBOLD)
                : (large ? REGULAR_LARGE : REGULAR);
        return new Face(font, (large ? LARGE_FONT_PX : SMALL_FONT_PX) * LINE_EM);
    }

    private static FontDescription font(String name) {
        return new FontDescription.Resource(Identifier.fromNamespaceAndPath(OPhoneClient.MOD_ID, name));
    }

    static GpuSampler linear() {
        return RenderSystem.getSamplerCache().getClampToEdge(FilterMode.LINEAR);
    }

    private static PlayerModelPart modelPart(FigureLayout.Overlay overlay) {
        return switch (overlay) {
            case HAT -> PlayerModelPart.HAT;
            case JACKET -> PlayerModelPart.JACKET;
            case LEFT_SLEEVE -> PlayerModelPart.LEFT_SLEEVE;
            case RIGHT_SLEEVE -> PlayerModelPart.RIGHT_SLEEVE;
            case LEFT_PANTS_LEG -> PlayerModelPart.LEFT_PANTS_LEG;
            case RIGHT_PANTS_LEG -> PlayerModelPart.RIGHT_PANTS_LEG;
        };
    }

    static GpuSampler nearest() {
        return RenderSystem.getSamplerCache().getClampToEdge(FilterMode.NEAREST);
    }

    private record Face(FontDescription font, float lineFontPx) {}

    public record Clip(int x0, int y0, int x1, int y1) {
        public Clip intersect(Clip o) {
            return new Clip(Math.max(x0, o.x0), Math.max(y0, o.y0), Math.min(x1, o.x1), Math.min(y1, o.y1));
        }

        public boolean isEmpty() {
            return x1 <= x0 || y1 <= y0;
        }
    }

    sealed interface Element {
        @Nullable Clip clip();
    }

    sealed interface FlatElement extends Element {
        RenderPipeline pipeline();

        @Nullable GpuTextureView texture();

        @Nullable GpuSampler sampler();

        void build(VertexConsumer vc);
    }

    record SceneElement(Scene3D scene, @Nullable Clip clip, Clip box) implements Element {}

    private record Glyph(TextRenderable renderable, Matrix4f pose, @Nullable Clip clip) implements FlatElement {
        @Override public RenderPipeline pipeline() { return renderable.guiPipeline(); }

        @Override public GpuTextureView texture() { return renderable.textureView(); }

        @Override public GpuSampler sampler() { return linear(); }

        @Override
        public void build(VertexConsumer vc) {
            InsetQuads inset = new InsetQuads(vc);
            renderable.render(pose, inset, LightCoordsUtil.FULL_BRIGHT, true);
            inset.finish();
        }
    }

    private static final class InsetQuads implements VertexConsumer {
        private static final float HALF_TEXEL = 0.5f / 256f;
        private final VertexConsumer out;
        private final List<float[]> quad = new ArrayList<>(4);

        InsetQuads(VertexConsumer out) {
            this.out = out;
        }

        private float[] current() {
            return quad.get(quad.size() - 1);
        }

        @Override
        public VertexConsumer addVertex(float x, float y, float z) {
            if (quad.size() == 4) flush();
            quad.add(new float[] {x, y, z, 0f, 0f, Float.intBitsToFloat(0xFFFFFFFF), Float.NaN, Float.NaN});
            return this;
        }

        @Override
        public VertexConsumer setColor(int r, int g, int b, int a) {
            return setColor((a & 0xFF) << 24 | (r & 0xFF) << 16 | (g & 0xFF) << 8 | (b & 0xFF));
        }

        @Override
        public VertexConsumer setColor(int color) {
            current()[5] = Float.intBitsToFloat(color);
            return this;
        }

        @Override
        public VertexConsumer setUv(float u, float v) {
            current()[3] = u;
            current()[4] = v;
            return this;
        }

        @Override public VertexConsumer setUv1(int u, int v) { return this; }

        @Override
        public VertexConsumer setUv2(int u, int v) {
            current()[6] = u;
            current()[7] = v;
            return this;
        }

        public VertexConsumer setUv3(float u, float v) { return this; }

        @Override public VertexConsumer setNormal(float x, float y, float z) { return this; }

        @Override public VertexConsumer setLineWidth(float width) { return this; }

        void finish() {
            if (!quad.isEmpty()) flush();
        }

        private void flush() {
            float u0 = Float.MAX_VALUE, u1 = -Float.MAX_VALUE, v0 = Float.MAX_VALUE, v1 = -Float.MAX_VALUE;
            for (float[] p : quad) {
                u0 = Math.min(u0, p[3]);
                u1 = Math.max(u1, p[3]);
                v0 = Math.min(v0, p[4]);
                v1 = Math.max(v1, p[4]);
            }
            float du = Math.min(HALF_TEXEL, (u1 - u0) / 2), dv = Math.min(HALF_TEXEL, (v1 - v0) / 2);
            for (float[] p : quad) {
                float u = p[3] <= u0 ? p[3] + du : p[3] >= u1 ? p[3] - du : p[3];
                float v = p[4] <= v0 ? p[4] + dv : p[4] >= v1 ? p[4] - dv : p[4];
                VertexConsumer vertex = out.addVertex(p[0], p[1], p[2]).setUv(u, v)
                        .setColor(Float.floatToRawIntBits(p[5]));
                if (!Float.isNaN(p[6])) vertex.setUv2((int) p[6], (int) p[7]);
            }
            quad.clear();
        }
    }

    private record Shape(RenderPipeline pipeline, @Nullable GpuTextureView texture, @Nullable GpuSampler sampler,
                         @Nullable Clip clip, float[] xy, float @Nullable [] uv, int[] colors, boolean fan)
            implements FlatElement {
        static Shape rect(@Nullable Clip clip, float x0, float y0, float x1, float y1, int top, int bottom) {
            return new Shape(RenderPipelines.GUI, null, null, clip,
                    new float[] {x0, y0, x0, y1, x1, y1, x1, y0}, null,
                    new int[] {top, bottom, bottom, top}, false);
        }

        static Shape roundRect(RenderPipeline pipeline, @Nullable GpuTextureView texture, @Nullable GpuSampler sampler,
                               @Nullable Clip clip, float x0, float y0, float x1, float y1, float r, int argb,
                               boolean textured, boolean flipV) {
            return roundRect(pipeline, texture, sampler, clip, x0, y0, x1, y1, r, argb, textured, flipV,
                    CoverCrop.UvRect.FULL);
        }

        static Shape roundRect(RenderPipeline pipeline, @Nullable GpuTextureView texture, @Nullable GpuSampler sampler,
                               @Nullable Clip clip, float x0, float y0, float x1, float y1, float r, int argb,
                               boolean textured, boolean flipV, CoverCrop.UvRect crop) {
            int seg = Math.clamp((int) Math.ceil(r / 3f), 2, 12);
            int n = 4 * (seg + 1);
            float[] xy = new float[2 * (n + 1)];
            xy[0] = (x0 + x1) / 2;
            xy[1] = (y0 + y1) / 2;
            float[][] centres = {{x1 - r, y0 + r}, {x0 + r, y0 + r}, {x0 + r, y1 - r}, {x1 - r, y1 - r}};
            int i = 1;
            for (int corner = 0; corner < 4; corner++) {
                for (int s = 0; s <= seg; s++) {
                    double a = Math.toRadians(90.0 * corner + 90.0 * s / seg);
                    xy[2 * i] = centres[corner][0] + (float) (r * Math.cos(a));
                    xy[2 * i + 1] = centres[corner][1] - (float) (r * Math.sin(a));
                    i++;
                }
            }
            float[] uv = null;
            if (textured) {
                uv = new float[xy.length];
                for (int v = 0; v < xy.length; v += 2) {
                    float s = (xy[v] - x0) / (x1 - x0);
                    float t = (xy[v + 1] - y0) / (y1 - y0);
                    uv[v] = crop.u0() + s * (crop.u1() - crop.u0());
                    float imageV = crop.v0() + t * (crop.v1() - crop.v0());
                    uv[v + 1] = flipV ? 1f - imageV : imageV;
                }
            }
            int[] colors = new int[n + 1];
            Arrays.fill(colors, argb);
            return new Shape(pipeline, texture, sampler, clip, xy, uv, colors, true);
        }

        @Override
        public void build(VertexConsumer vc) {
            if (!fan) {
                for (int v = 0; v < 4; v++) vertex(vc, v);
                return;
            }
            int ring = colors.length - 1;
            for (int v = 1; v <= ring; v++) {
                int next = v % ring + 1;
                vertex(vc, 0);
                vertex(vc, v);
                vertex(vc, next);
                vertex(vc, next);
            }
        }

        private void vertex(VertexConsumer vc, int v) {
            VertexConsumer c = vc.addVertex(xy[2 * v], xy[2 * v + 1], 0f);
            if (uv != null) c.setUv(uv[2 * v], uv[2 * v + 1]);
            c.setColor(colors[v]);
        }
    }
}
