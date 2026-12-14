package com.elongatedorange.ophone.core.games.dash;

import static com.elongatedorange.ophone.core.games.dash.DashModels.DIRT;
import static com.elongatedorange.ophone.core.games.dash.DashModels.GRASS;
import static com.elongatedorange.ophone.core.games.dash.DashModels.GRASS_TOP;
import static com.elongatedorange.ophone.core.games.dash.DashModels.GRAVEL;
import static com.elongatedorange.ophone.core.games.dash.DashModels.WHITE;
import static com.elongatedorange.ophone.core.games.dash.DashModels.block;

import com.elongatedorange.ophone.core.games.dash.DashWorld.SetPiece;
import com.elongatedorange.ophone.core.ui.scene.Box;
import com.elongatedorange.ophone.core.ui.scene.Face;
import com.elongatedorange.ophone.core.ui.scene.FaceUv;
import com.elongatedorange.ophone.core.ui.scene.Mat4;
import com.elongatedorange.ophone.core.ui.scene.TextureRef;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;

public final class DashTheme {
    public record Tex(TextureRef.Block sprite, int tint) {
        static Tex of(TextureRef.Block sprite) {
            return new Tex(sprite, WHITE);
        }
    }

    private static final int JUNGLE_GRASS = 0xFF59C93C;
    private static final TextureRef.Block DIRT_PATH = block("dirt_path_top");
    private static final TextureRef.Block SAND = block("sand");
    private static final TextureRef.Block RED_SAND = block("red_sand");
    private static final TextureRef.Block TERRACOTTA = block("terracotta");
    private static final TextureRef.Block NETHERRACK = block("netherrack");
    private static final TextureRef.Block BLACKSTONE = block("blackstone");

    private static final Map<Biome, DashTheme> THEMES = new EnumMap<>(Biome.class);

    static {
        Tex grass = new Tex(GRASS_TOP, GRASS), dirt = Tex.of(DIRT), gravel = Tex.of(GRAVEL);
        add(Biome.PLAINS, grass, dirt, gravel, grass, 0xFF1B2440, 0xFFE39A62);
        add(Biome.VILLAGE, grass, dirt, gravel, Tex.of(DIRT_PATH), 0xFF22305A, 0xFFEBB07A);
        add(Biome.DESERT, Tex.of(SAND), Tex.of(DashThemeModels.SANDSTONE), Tex.of(DashThemeModels.SANDSTONE_TOP),
                Tex.of(SAND), 0xFF2E4A7A, 0xFFF2D39A);
        add(Biome.SNOWY_TAIGA, Tex.of(DashThemeModels.SNOW), dirt, gravel, Tex.of(DashThemeModels.SNOW),
                0xFF26344F, 0xFFC9D5E3);
        Tex jungleGrass = new Tex(GRASS_TOP, JUNGLE_GRASS);
        add(Biome.JUNGLE, jungleGrass, dirt, gravel, jungleGrass, 0xFF1A3436, 0xFFB9C98A);
        add(Biome.BADLANDS, Tex.of(RED_SAND), Tex.of(TERRACOTTA), Tex.of(TERRACOTTA), Tex.of(RED_SAND),
                0xFF3A2234, 0xFFE0874E);
        add(Biome.NETHER, Tex.of(NETHERRACK), Tex.of(NETHERRACK), Tex.of(BLACKSTONE), Tex.of(NETHERRACK),
                0xFF160404, 0xFF4A140C);
    }

    private final Biome biome;
    private final Tex groundTop, groundSide, trackBed, strip;
    private final int skyTop, horizon;
    private final Map<Face, FaceUv> bedFaces, groundFaces, stripFaces;
    private final List<Box> wall, beam, gap;

    private DashTheme(Biome biome, Tex groundTop, Tex groundSide, Tex trackBed, Tex strip, int skyTop, int horizon) {
        this.biome = biome;
        this.groundTop = groundTop;
        this.groundSide = groundSide;
        this.trackBed = trackBed;
        this.strip = strip;
        this.skyTop = skyTop;
        this.horizon = horizon;
        this.bedFaces = DashModels.bedFaces(trackBed.sprite(), trackBed.tint());
        this.groundFaces = DashModels.topFaces(groundTop.sprite(), groundTop.tint(), 1f);
        this.stripFaces = DashModels.topFaces(strip.sprite(), strip.tint(), DashScene.STRIP_WIDTH);
        this.wall = List.copyOf(DashThemeModels.wall(biome));
        this.beam = List.copyOf(DashThemeModels.beam(biome));
        this.gap = List.copyOf(DashThemeModels.gap(biome, DashScene.GAP_LENGTH, gapRim()));
    }

    private static void add(Biome biome, Tex groundTop, Tex groundSide, Tex trackBed, Tex strip, int skyTop, int horizon) {
        THEMES.put(biome, new DashTheme(biome, groundTop, groundSide, trackBed, strip, skyTop, horizon));
    }

    public static DashTheme of(Biome biome) {
        return THEMES.get(biome);
    }

    public Biome biome() { return biome; }

    public Tex groundTop() { return groundTop; }

    public Tex groundSide() { return groundSide; }

    public Tex trackBed() { return trackBed; }

    public Tex strip() { return strip; }

    public int skyTop() { return skyTop; }

    public int horizon() { return horizon; }

    Map<Face, FaceUv> bedFaces() { return bedFaces; }

    Map<Face, FaceUv> groundFaces() { return groundFaces; }

    Map<Face, FaceUv> stripFaces() { return stripFaces; }

    private TextureRef.Block gapRim() {
        return biome == Biome.SNOWY_TAIGA ? DashThemeModels.PACKED_ICE : groundSide.sprite();
    }

    public List<Box> wall(float x, float z) {
        return DashModels.placed(Mat4.translation(x, 0f, z), wall);
    }

    public List<Box> beam(float x, float z) {
        return DashModels.placed(Mat4.translation(x, 0f, z), beam);
    }

    public List<Box> gap(float x, float z, float length) {
        List<Box> local = length == DashScene.GAP_LENGTH ? gap : DashThemeModels.gap(biome, length, gapRim());
        return DashModels.placed(Mat4.translation(x, 0f, z), local);
    }

    public static int skyTop(DashWorld world, float d) {
        return sky(world, d, true);
    }

    public static int horizon(DashWorld world, float d) {
        return sky(world, d, false);
    }

    private static int sky(DashWorld world, float d, boolean top) {
        for (SetPiece p : world.setPieces(d, Math.nextUp(d))) {
            if (!passage(p.kind()) || d < p.from() || d >= p.to()) continue;
            DashTheme before = of(world.biomeAt(p.from() - 1f)), after = of(world.biomeAt(p.to() + 1f));
            float t = (d - p.from()) / (p.to() - p.from());
            return top ? blend(before.skyTop, after.skyTop, t) : blend(before.horizon, after.horizon, t);
        }
        DashTheme theme = of(world.biomeAt(d));
        return top ? theme.skyTop : theme.horizon;
    }

    private static boolean passage(SetPiece.Kind kind) {
        return kind == SetPiece.Kind.GATEWAY || kind == SetPiece.Kind.PORTAL_IN || kind == SetPiece.Kind.PORTAL_OUT;
    }

    static int blend(int a, int b, float t) {
        int out = 0;
        for (int shift = 0; shift < 32; shift += 8) {
            int ca = (a >>> shift) & 0xFF, cb = (b >>> shift) & 0xFF;
            out |= Math.round(ca + (cb - ca) * t) << shift;
        }
        return out;
    }
}
