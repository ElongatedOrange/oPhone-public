package com.elongatedorange.ophone.mod.devcheck;

import com.elongatedorange.ophone.core.games.dash.Biome;
import com.elongatedorange.ophone.core.games.dash.Chaser;
import com.elongatedorange.ophone.core.games.dash.DashMobs;
import com.elongatedorange.ophone.core.games.dash.DashModels;
import com.elongatedorange.ophone.core.games.dash.DashProgressTakes;
import com.elongatedorange.ophone.core.games.dash.DashTakes;
import com.elongatedorange.ophone.core.games.dash.DashTheme;
import com.elongatedorange.ophone.core.games.dash.DashTour;
import com.elongatedorange.ophone.core.games.dash.Mount;
import com.elongatedorange.ophone.core.games.dash.PowerUp;
import com.elongatedorange.ophone.core.os.App;
import com.elongatedorange.ophone.core.ui.Align;
import com.elongatedorange.ophone.core.ui.Canvas;
import com.elongatedorange.ophone.core.ui.FigurePose;
import com.elongatedorange.ophone.core.ui.FontWeight;
import com.elongatedorange.ophone.core.ui.ImageRef;
import com.elongatedorange.ophone.core.ui.SkinInfo;
import com.elongatedorange.ophone.core.ui.Theme;
import com.elongatedorange.ophone.core.ui.scene.Box;
import com.elongatedorange.ophone.core.ui.scene.Camera;
import com.elongatedorange.ophone.core.ui.scene.Mat4;
import com.elongatedorange.ophone.core.ui.scene.PlayerModel;
import com.elongatedorange.ophone.core.ui.scene.PlayerModel.Limbs;
import com.elongatedorange.ophone.core.ui.scene.Scene3D;
import com.elongatedorange.ophone.core.ui.scene.Vec3;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;

final class DashModelSheet implements App {
    static final String ID = "dev-dash-models";

    int page;
    static final int PAGES = 8;
    private static final int PROPS_A_PAGE = 12;

    private static final int SKY = 0xFF8FB4E8;
    private static final float PANEL_W = Theme.SCREEN_W / 2f, PANEL_H = Theme.SCREEN_H / 4f;
    private static final float JUMP_PEAK = 1.1f, SWING = 0.9f, GAP_LENGTH = DashTour.gapLength();

    @Override public String id() { return ID; }

    @Override public String title() { return "Dash models"; }

    @Override public ImageRef icon() { return new ImageRef.Builtin("pointer"); }

    @Override
    public void draw(Canvas c, float partialTick) {
        SkinInfo skin = c.playerSkin();
        c.fillRect(0, 0, Theme.SCREEN_W, Theme.SCREEN_H, SKY);
        if (page == 1) {
            drawMobsAndPickups(c, skin);
            return;
        }
        if (page == 2) {
            drawThemes(c);
            return;
        }
        if (page == 5) {
            drawIntroAndTotem(c, skin);
            return;
        }
        if (page == 6) {
            drawChasersAndMounts(c, skin);
            return;
        }
        if (page == 7) {
            drawCatchMoves(c);
            return;
        }
        if (page >= 3) {
            drawProps(c, (page - 3) * PROPS_A_PAGE);
            return;
        }
        Camera side = new Camera(new Vec3(6f, 1f, 0.3f), new Vec3(0f, 1f, 0.3f), 45f, 0.05f, 100f);
        Camera beamSide = new Camera(new Vec3(5f, 2f, -4f), new Vec3(0f, 1.5f, 0.3f), 50f, 0.05f, 100f);
        panel(c, 0, 0, "slide under beam", beamSide, with(track(), DashModels.lowBeam(0, 0.8f),
                DashModels.runner(0, 0, FigurePose.SLIDE, 0, skin)));
        panel(c, 1, 0, "jump peak by beam", beamSide, with(track(), DashModels.lowBeam(0, 0),
                DashModels.runner(0, JUMP_PEAK, FigurePose.JUMP, 0, skin)));
        panel(c, 0, 1, "minecart front", new Camera(new Vec3(1.6f, 1.6f, -3.2f), new Vec3(0f, 0.7f, 0f), 45f, 0.05f, 100f),
                with(track(), DashModels.tntMinecart(0, 0)));
        List<Box> cart = new ArrayList<>(DashModels.tntMinecart(0, 0));
        cart.remove(cart.size() - 1);
        panel(c, 1, 1, "empty cart above", new Camera(new Vec3(-1.2f, 2.8f, 2.4f), new Vec3(0f, 0.4f, 0f), 50f, 0.05f, 100f),
                with(track(), cart));
        panel(c, 0, 2, "runner front", new Camera(new Vec3(0.8f, 1.3f, 3f), new Vec3(0f, 0.9f, 0f), 45f, 0.05f, 100f),
                with(track(), DashModels.runner(0, 0, FigurePose.STAND, 0, skin)));
        panel(c, 1, 2, "run_a side", side, with(track(), DashModels.runner(0, 0, FigurePose.RUN_A, SWING, skin)));
        panel(c, 0, 3, "pit, jump peak", new Camera(new Vec3(2.6f, 3.2f, -3.4f), new Vec3(0f, 0.2f, 1f), 50f, 0.05f, 100f),
                with(pitTrack(), DashModels.gapPit(0, 1f + GAP_LENGTH / 2, GAP_LENGTH),
                        DashModels.runner(0, JUMP_PEAK, FigurePose.JUMP, 0, skin)));
        panel(c, 1, 3, "beam close", new Camera(new Vec3(1.4f, 1.3f, -2.2f), new Vec3(0f, 0.8f, 0f), 50f, 0.05f, 100f),
                with(track(), DashModels.lowBeam(0, 0)));
    }

    private static void drawMobsAndPickups(Canvas c, SkinInfo skin) {
        float h = Theme.SCREEN_H / 5f;
        panel(c, 0, 0, h, "train with ramp", new Camera(new Vec3(-5.5f, 4.5f, -3f), new Vec3(0f, 1f, 5f), 55f, 0.05f, 100f),
                with(track(-4, 14), DashModels.train(0, 0, 2, true, false)));
        panel(c, 1, 0, h, "rolling train", new Camera(new Vec3(2f, 2.2f, -3.6f), new Vec3(0f, 1f, 0.5f), 50f, 0.05f, 100f),
                with(track(-4, 10), DashModels.train(0, 0, 2, false, true)));
        Camera mob = new Camera(new Vec3(1.6f, 1.6f, 3.2f), new Vec3(0f, 1f, 0f), 45f, 0.05f, 100f);
        panel(c, 0, 1, h, "zombie", mob, with(track(), DashMobs.zombie(Mat4.translation(0, 0, 0), SWING)));
        panel(c, 1, 1, h, "zombie behind", new Camera(new Vec3(-1.2f, 2.4f, -3.4f), new Vec3(0f, 1.1f, 0f), 45f, 0.05f, 100f),
                with(track(), DashMobs.zombie(Mat4.translation(0, 0, 0), -SWING)));
        panel(c, 0, 2, h, "pig with rider", new Camera(new Vec3(2.4f, 1.8f, 2.6f), new Vec3(0f, 0.9f, 0f), 45f, 0.05f, 100f),
                with(track(), DashMobs.pig(Mat4.translation(0, 0, 0), SWING),
                        PlayerModel.boxes(Mat4.translation(0, DashMobs.PIG_SEAT_Y, 0), Limbs.ride(), skin)));
        panel(c, 1, 2, h, "allay", new Camera(new Vec3(0.9f, 1.0f, 1.4f), new Vec3(0f, 0.75f, 0f), 45f, 0.05f, 100f),
                with(track(), DashMobs.allay(Mat4.translation(0, 0.5f, 0), 0.3f)));
        Camera pickup = new Camera(new Vec3(0.9f, 1.3f, -1.5f), new Vec3(0f, 0.75f, 0f), 45f, 0.05f, 100f);
        float y = DashModels.PICKUP_HOVER, spin = 0.5f;
        panel(c, 0, 3, h, "elytra pickup", pickup, with(track(), DashModels.pickup(PowerUp.ELYTRA, 0, y, 0, spin)));
        panel(c, 1, 3, h, "leaping pickup", pickup, with(track(), DashModels.pickup(PowerUp.LEAPING, 0, y, 0, spin)));
        panel(c, 0, 4, h, "allay pickup", pickup, with(track(), DashModels.pickup(PowerUp.ALLAY, 0, y, 0, spin)));
        panel(c, 1, 4, h, "fortune pickup + diamond", pickup,
                with(track(), DashModels.pickup(PowerUp.FORTUNE, 0.3f, y, 0.3f, spin), DashModels.diamond(-0.45f, y, -0.3f, spin)));
    }

    private static void drawThemes(Canvas c) {
        Biome[] biomes = Biome.values();
        float w = Theme.SCREEN_W / 3f, h = Theme.SCREEN_H / (float) biomes.length;
        Camera cam = new Camera(new Vec3(3.2f, 3.4f, -5f), new Vec3(0f, 1.3f, 0.4f), 50f, 0.05f, 100f);
        float gap = GAP_LENGTH;
        for (int row = 0; row < biomes.length; row++) {
            DashTheme theme = DashTheme.of(biomes[row]);
            String name = biomes[row].name().toLowerCase(Locale.ROOT);
            int sky = theme.horizon();
            panel(c, 0, row, w, h, name + " wall", cam, with(DashTour.track(biomes[row], -3, 3, 0, 0), theme.wall(0, 0)), sky);
            panel(c, 1, row, w, h, name + " beam", cam, with(DashTour.track(biomes[row], -3, 3, 0, 0), theme.beam(0, 0)), sky);
            panel(c, 2, row, w, h, name + " gap", new Camera(new Vec3(1.8f, 2.6f, -2.8f), new Vec3(0f, 0f, 1f), 50f, 0.05f,
                    100f), with(DashTour.track(biomes[row], -3, 5, 0.2f, 0.2f + gap), theme.gap(0, 0.2f, gap)), sky);
        }
    }

    private static void drawIntroAndTotem(Canvas c, SkinInfo skin) {
        Camera ore = new Camera(new Vec3(-1.9f, 1.2f, -1.1f), new Vec3(0f, 0.5f, 0f), 45f, 0.05f, 100f);
        int[] stages = {0, 3, 6, 9};
        for (int i = 0; i < stages.length; i++) {
            panel(c, i % 2, i / 2, "ore, crack " + stages[i], ore, with(track(), DashTakes.ore(stages[i])));
        }
        Camera runner = new Camera(new Vec3(-1.6f, 1.6f, 2.4f), new Vec3(0f, 1f, 0f), 45f, 0.05f, 100f);
        panel(c, 0, 2, "mining (intro tick 2)", runner, with(track(), DashTakes.introRunner(2, skin)));
        panel(c, 1, 2, "putting away (tick 34)", runner, with(track(), DashTakes.introRunner(34, skin)));
        panel(c, 0, 3, "totem up (revive 8)", new Camera(new Vec3(1.2f, 1.7f, 3f), new Vec3(0f, 1.2f, 0f), 50f, 0.05f, 100f),
                with(track(), DashTakes.reviveRunner(8f, skin)));
        panel(c, 1, 3, "totem side on", new Camera(new Vec3(3.2f, 1.6f, 0.4f), new Vec3(0f, 1.2f, 0f), 50f, 0.05f, 100f),
                with(track(), DashTakes.reviveRunner(8f, skin)));
    }

    private static void drawChasersAndMounts(Canvas c, SkinInfo skin) {
        float h = Theme.SCREEN_H / 5f;
        int i = 0;
        for (Chaser ch : Chaser.values()) {
            fitted(c, i % 2, i / 2, h, lower(ch), DashProgressTakes.chaser(ch, SWING, 0f));
            i++;
        }
        for (Mount m : Mount.values()) {
            fitted(c, i % 2, i / 2, h, lower(m) + " ridden", DashProgressTakes.ridden(m, SWING, skin));
            i++;
        }
    }

    private static void drawCatchMoves(Canvas c) {
        float h = Theme.SCREEN_H / 5f;
        int i = 0;
        for (Chaser ch : Chaser.values()) {
            if (ch == Chaser.CREEPER) {
                fitted(c, i % 2, i / 2, h, "creeper flash (white: " + DashProgressTakes.creeperFlashes(FLASH_GRAB) + ")",
                        DashProgressTakes.chaser(ch, 0f, FLASH_GRAB));
                i++;
            }
            fitted(c, i % 2, i / 2, h, lower(ch) + " catch", DashProgressTakes.chaser(ch, 0f, 1f));
            i++;
        }
        fitted(c, i % 2, i / 2, h, "horse trotting in, head low", DashProgressTakes.trotting(Mount.HORSE, SWING, 1f));
        i++;
        fitted(c, i % 2, i / 2, h, "camel trotting in, head low", DashProgressTakes.trotting(Mount.CAMEL, SWING, 1f));
        i++;
        fitted(c, i % 2, i / 2, h, "camel ducked", DashProgressTakes.ducked(Mount.CAMEL));
    }

    private static final float FLASH_GRAB = 0.3f;

    private static String lower(Enum<?> e) {
        return e.name().toLowerCase(Locale.ROOT);
    }

    private static void fitted(Canvas c, int col, int row, float panelH, String label, List<Box> model) {
        float[] b = bounds(model);
        Vec3 centre = new Vec3((b[0] + b[3]) / 2, (b[1] + b[4]) / 2, (b[2] + b[5]) / 2);
        float aspect = PANEL_W / panelH, halfV = (float) Math.toRadians(22.5), halfH = (float) Math.atan(Math.tan(halfV) * aspect);
        float across = Math.max(b[3] - b[0], b[5] - b[2]), r = across / 2;
        float fit = Math.max(across / 2 / (float) Math.tan(halfH), (b[4] - b[1]) / 2 / (float) Math.tan(halfV));
        Camera cam = new Camera(centre.plus(new Vec3(0.55f, 0.35f, 1f).normalized().times(fit * 1.2f + r)), centre, 45f,
                0.05f, 100f);
        panel(c, col, row, panelH, label, cam, with(track(-4, 4), model));
    }

    private static void drawProps(Canvas c, int first) {
        List<Map.Entry<String, List<List<Box>>>> props = new ArrayList<>(DashTour.props().entrySet());
        float w = Theme.SCREEN_W / 3f, h = Theme.SCREEN_H / 4f;
        for (int i = first; i < Math.min(props.size(), first + PROPS_A_PAGE); i++) {
            int at = i - first;
            List<Box> near = props.get(i).getValue().get(0), far = props.get(i).getValue().get(1);
            float[] b = bounds(near);
            float width = Math.max(b[3] - b[0], b[5] - b[2]) + 0.6f;
            List<Box> both = with(moved(near, 0f, 0f, -width / 2), moved(far, 0f, 0f, width / 2));
            float[] all = bounds(both);
            Vec3 centre = new Vec3((all[0] + all[3]) / 2, (all[1] + all[4]) / 2, (all[2] + all[5]) / 2);
            float aspect = w / h, halfV = (float) Math.toRadians(25), halfH = (float) Math.atan(Math.tan(halfV) * aspect);
            float fit = Math.max((all[5] - all[2]) / 2 / (float) Math.tan(halfH), (all[4] - all[1]) / 2 / (float) Math.tan(halfV));
            float distance = fit * 1.15f + (all[3] - all[0]) / 2;
            Camera cam = new Camera(centre.plus(new Vec3(-1f, 0.35f, -0.1f).normalized().times(distance)), centre, 50f,
                    0.05f, 300f);
            panel(c, at % 3, at / 3, w, h, props.get(i).getKey() + " near | far", cam, both, SKY);
        }
    }

    private static List<Box> moved(List<Box> boxes, float x, float y, float z) {
        Mat4 by = Mat4.translation(x, y, z);
        List<Box> out = new ArrayList<>(boxes.size());
        for (Box b : boxes) out.add(new Box(b.from(), b.to(), by.times(b.transform()), b.faces()));
        return out;
    }

    private static float[] bounds(List<Box> boxes) {
        float[] r = {Float.MAX_VALUE, Float.MAX_VALUE, Float.MAX_VALUE, -Float.MAX_VALUE, -Float.MAX_VALUE, -Float.MAX_VALUE};
        for (Box b : boxes) {
            for (int corner = 0; corner < 8; corner++) {
                Vec3 p = b.transform().transformPoint(new Vec3((corner & 1) == 0 ? b.from().x() : b.to().x(),
                        (corner & 2) == 0 ? b.from().y() : b.to().y(), (corner & 4) == 0 ? b.from().z() : b.to().z()));
                r[0] = Math.min(r[0], p.x());
                r[1] = Math.min(r[1], p.y());
                r[2] = Math.min(r[2], p.z());
                r[3] = Math.max(r[3], p.x());
                r[4] = Math.max(r[4], p.y());
                r[5] = Math.max(r[5], p.z());
            }
        }
        return r;
    }

    private static void panel(Canvas c, int col, int row, String label, Camera camera, List<Box> boxes) {
        panel(c, col, row, PANEL_H, label, camera, boxes);
    }

    private static void panel(Canvas c, int col, int row, float panelH, String label, Camera camera, List<Box> boxes) {
        panel(c, col, row, PANEL_W, panelH, label, camera, boxes, SKY);
    }

    private static void panel(Canvas c, int col, int row, float panelW, float panelH, String label, Camera camera,
                              List<Box> boxes, int sky) {
        float x = col * panelW, y = row * panelH;
        c.fillRect(x, y, panelW, panelH, sky);
        c.scene(x, y, panelW, panelH, new Scene3D(camera, boxes, sky, 190f, 199f));
        c.text(label, x + panelW / 2, y + 6, 11, FontWeight.SEMIBOLD, 0xFF101010, Align.CENTER);
        c.fillRect(x, y, panelW, 1, 0xFF101010);
        c.fillRect(x, y, 1, panelH, 0xFF101010);
    }

    private static List<Box> track() {
        return track(-3, 3);
    }

    private static List<Box> track(int from, int to) {
        List<Box> out = new ArrayList<>();
        for (int z = from; z <= to; z++) {
            out.addAll(DashModels.trackTile(1, z));
            out.addAll(DashModels.groundStrip(0.5f, 1.5f, z));
            out.addAll(DashModels.groundStrip(-1.5f, -0.5f, z));
        }
        return out;
    }

    private static List<Box> pitTrack() {
        List<Box> out = new ArrayList<>();
        for (int z = -3; z <= 5; z++) {
            out.addAll(DashModels.trackTile(1, z, z - 0.5f, 1f));
            out.addAll(DashModels.trackTile(1, z, 1f + GAP_LENGTH, z + 0.5f));
            out.addAll(DashModels.groundStrip(0.5f, 1.5f, z));
            out.addAll(DashModels.groundStrip(-1.5f, -0.5f, z));
        }
        return out;
    }

    @SafeVarargs
    private static List<Box> with(List<Box>... parts) {
        List<Box> out = new ArrayList<>();
        for (List<Box> p : parts) out.addAll(p);
        return out;
    }
}
