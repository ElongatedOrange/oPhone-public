package com.elongatedorange.ophone.mod.devcheck;

import com.elongatedorange.ophone.core.os.App;
import com.elongatedorange.ophone.core.ui.Align;
import com.elongatedorange.ophone.core.ui.Canvas;
import com.elongatedorange.ophone.core.ui.FontWeight;
import com.elongatedorange.ophone.core.ui.ImageRef;
import com.elongatedorange.ophone.core.ui.Theme;
import com.elongatedorange.ophone.core.ui.scene.Box;
import com.elongatedorange.ophone.core.ui.scene.BoxUv;
import com.elongatedorange.ophone.core.ui.scene.Camera;
import com.elongatedorange.ophone.core.ui.scene.Face;
import com.elongatedorange.ophone.core.ui.scene.FaceUv;
import com.elongatedorange.ophone.core.ui.scene.Mat4;
import com.elongatedorange.ophone.core.ui.scene.Scene3D;
import com.elongatedorange.ophone.core.ui.scene.TextureRef;
import com.elongatedorange.ophone.core.ui.scene.Vec3;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

final class SceneSheet implements App {
    static final String ID = "dev-scenes";

    private static final int SKY_TOP = 0xFF78A7FF;
    private static final int SKY_BOTTOM = 0xFFC0D8FF;
    private static final int GRASS_TINT = 0xFF79C05A;
    private static final int WHITE = 0xFFFFFFFF;
    private static final TextureRef.Block GRAVEL = block("gravel");
    private static final TextureRef.Block TNT_SIDE = block("tnt_side");
    private static final TextureRef.Block TNT_TOP = block("tnt_top");
    private static final TextureRef.Block TNT_BOTTOM = block("tnt_bottom");
    private static final float CLIP_X = 40, CLIP_Y = 560, CLIP_SIZE = 120;

    private final Scene3D main = mainScene();
    private final Scene3D clipped = clippedScene();

    @Override public String id() { return ID; }

    @Override public String title() { return "Scenes"; }

    @Override public ImageRef icon() { return new ImageRef.Builtin("pointer"); }

    @Override
    public void draw(Canvas c, float partialTick) {
        c.gradient(0, 0, Theme.SCREEN_W, Theme.SCREEN_H, SKY_TOP, SKY_BOTTOM);
        c.scene(0, 0, Theme.SCREEN_W, Theme.SCREEN_H, main);
        c.text("scene sheet", Theme.SCREEN_W / 2f, 60, 20, FontWeight.SEMIBOLD, WHITE, Align.CENTER);
        c.pushClip(CLIP_X, CLIP_Y, CLIP_SIZE, CLIP_SIZE);
        c.scene(CLIP_X - CLIP_SIZE / 2, CLIP_Y - CLIP_SIZE / 2, 2 * CLIP_SIZE, 2 * CLIP_SIZE, clipped);
        c.popClip();
        c.text("clipped", CLIP_X + CLIP_SIZE / 2, CLIP_Y + CLIP_SIZE + 8, 14, FontWeight.REGULAR, WHITE, Align.CENTER);
    }

    private static Scene3D mainScene() {
        List<Box> boxes = new ArrayList<>();
        TextureRef.Block grassTop = block("grass_block_top");
        Map<Face, FaceUv> grass = BoxUv.block(block("grass_block_side"), grassTop, block("dirt"), WHITE);
        grass.put(Face.UP, new FaceUv(grassTop, 0, 0, 16, 16, GRASS_TINT));
        boxes.add(cube(-1.3f, 0f, 1f, grass));
        boxes.add(cube(0.3f, 0f, 1f, BoxUv.block(GRAVEL, GRAVEL, GRAVEL, WHITE)));
        boxes.add(new Box(new Vec3(0.3f, 1f, 1f), new Vec3(1.3f, 1f + 1f / 16f, 2f), Mat4.IDENTITY,
                Map.of(Face.UP, new FaceUv(block("rail"), 0, 0, 16, 16, WHITE))));
        boxes.add(cube(-0.5f, 0f, 2.5f, BoxUv.block(TNT_SIDE, TNT_TOP, TNT_BOTTOM, WHITE)));
        TextureRef minecart = new TextureRef.Entity("minecraft:textures/entity/minecart.png", 64, 32);
        boxes.add(new Box(new Vec3(-1f, 0f, -0.25f), new Vec3(1f, 1.5f, 0f), Mat4.IDENTITY,
                BoxUv.faces(minecart, 0, 0, 16, 8, 2, false)));
        boxes.add(new Box(new Vec3(-1.2f, 2.5f, -3f), new Vec3(-0.2f, 3.5f, -2f), Mat4.IDENTITY,
                BoxUv.faces(new TextureRef.Skin(), 0, 0, 8, 8, 8, false)));
        TextureRef.Block missing = new TextureRef.Block("ophone:block/does_not_exist");
        boxes.add(cube(0.2f, 2.5f, -3f, BoxUv.block(missing, missing, missing, WHITE)));
        for (int i = 0; i < 3; i++) {
            boxes.add(cube(2f + i, 0f, -6f - 4f * i, BoxUv.block(GRAVEL, GRAVEL, GRAVEL, WHITE)));
        }
        Camera camera = new Camera(new Vec3(0f, 2.5f, 6f), new Vec3(0f, 0.5f, -2f), 70f, 0.05f, 100f);
        return new Scene3D(camera, boxes, SKY_BOTTOM, 8f, 20f);
    }

    private static Scene3D clippedScene() {
        List<Box> boxes = new ArrayList<>();
        for (int x = -1; x <= 1; x++) {
            for (int y = -1; y <= 1; y++) {
                boxes.add(cube(x, y, 0f, (x + y) % 2 == 0 ? BoxUv.block(TNT_SIDE, TNT_TOP, TNT_BOTTOM, WHITE)
                        : BoxUv.block(GRAVEL, GRAVEL, GRAVEL, WHITE)));
            }
        }
        Camera camera = new Camera(new Vec3(0.5f, 0.5f, 3.6f), new Vec3(0.5f, 0.5f, 0f), 60f, 0.05f, 50f);
        return new Scene3D(camera, boxes, SKY_BOTTOM, 40f, 50f);
    }

    private static Box cube(float x, float y, float z, Map<Face, FaceUv> faces) {
        return new Box(new Vec3(x, y, z), new Vec3(x + 1, y + 1, z + 1), Mat4.IDENTITY, faces);
    }

    private static TextureRef.Block block(String name) {
        return new TextureRef.Block("minecraft:block/" + name);
    }
}
