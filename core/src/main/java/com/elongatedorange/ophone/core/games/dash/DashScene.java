package com.elongatedorange.ophone.core.games.dash;

import static com.elongatedorange.ophone.core.games.dash.DashGame.CAR_LENGTH;
import static com.elongatedorange.ophone.core.games.dash.DashGame.CHASE_CLOSE;
import static com.elongatedorange.ophone.core.games.dash.DashGame.CHASE_FAR;
import static com.elongatedorange.ophone.core.games.dash.DashGame.MINECART_HALF_LENGTH;
import static com.elongatedorange.ophone.core.games.dash.DashGame.RAMP_LENGTH;
import static com.elongatedorange.ophone.core.games.dash.DashGame.ROOF_Y;

import com.elongatedorange.ophone.core.games.dash.DashGame.Obstacle;
import com.elongatedorange.ophone.core.ui.SkinInfo;
import com.elongatedorange.ophone.core.ui.Theme;
import com.elongatedorange.ophone.core.ui.scene.Box;
import com.elongatedorange.ophone.core.ui.scene.Camera;
import com.elongatedorange.ophone.core.ui.scene.Face;
import com.elongatedorange.ophone.core.ui.scene.FaceUv;
import com.elongatedorange.ophone.core.ui.scene.Mat4;
import com.elongatedorange.ophone.core.ui.scene.PlayerModel;
import com.elongatedorange.ophone.core.ui.scene.PlayerModel.Limbs;
import com.elongatedorange.ophone.core.ui.scene.Scene3D;
import com.elongatedorange.ophone.core.ui.scene.Vec3;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

final class DashScene {
    static final float FOG_START = 35f, FOG_END = 58f;
    static final int BOX_BUDGET = 4000;
    static final float LOOK_BACK = FOG_END + DashScene.EYE_BEHIND;
    private static final float ASPECT = (float) Theme.SCREEN_W / Theme.SCREEN_H;
    static final float ORE_Z = -0.5f, ORE_Y = DashSetPieceModels.Y0 + 1f;
    static final float GAP_LENGTH = 1.6f;

    static final float DIAMOND_SPIN = 0.08f;
    static final float SWING_PHASE = 0.6f, SWING_SIZE = 0.9f;

    private static final float NEAREST_TILE = -6f;
    static final float PROPS_TO = FOG_END;
    private static final float EYE_BEHIND = 4.5f;
    private static final float FARTHEST_TILE = FOG_END - EYE_BEHIND;
    private static final float STRIP_FROM_X = 0.5f, STRIP_TO_X = DashModels.LANE_SPACING - 0.5f;
    static final float STRIP_WIDTH = STRIP_TO_X - STRIP_FROM_X;
    static final float SIDE_START_X = DashModels.LANE_SPACING + 1f;
    private static final float SIDE_REACH_SLOPE = 0.45f, SIDE_REACH_MIN = 5f;
    static final float GROUND_EDGE = groundEdge((float) Math.ceil(FARTHEST_TILE));
    static final float CHASER_SHOWN = CHASE_FAR - 0.5f;
    static final float DROP_CLEAR = 0.2f, SIGHT_CLEAR = 0.02f, EYE_CLEAR = 0.15f, CHEST = 1.1f;
    private static final float CHASER_REACH = 0.7f;
    private static final float MIN_CLOSING = 0.05f;
    private static final float ALLAY_SIDE = 0.75f, ALLAY_UP = 1.1f, ALLAY_AHEAD = 0.2f;
    private static final float ALLAY_CROSS_AHEAD = 0.9f;
    static final Limbs LIE_FLAT = new Limbs(0f, 0f, 0f, 0f, 0f, (float) (Math.PI / 2), 0f);
    static final float LIE_BACK = 0.45f;

    record Shown(float lane, float y, float levelY, Limbs limbs, float spin, float chaserGap, float chaserLane,
                 float chaserY, float flap, float flight, float chaserLift, float runnerZ, float chaserKnock,
                 float coverCap, float beamLift, float fov, float chaserDrop, float duck) {
        Shown(float lane, float y, float levelY, Limbs limbs, float spin, float chaserGap, float chaserLane, float chaserY,
              float flap, float flight, float chaserLift, float runnerZ, float chaserKnock) {
            this(lane, y, levelY, limbs, spin, chaserGap, chaserLane, chaserY, flap, flight, chaserLift, runnerZ, chaserKnock,
                    Float.POSITIVE_INFINITY, 0f, DashDirector.FOV_SLOW, 0f, Float.NaN);
        }

        Shown(float lane, float y, float levelY, Limbs limbs, float spin, float chaserGap, float chaserLane, float chaserY,
              float flap, float flight, float chaserLift) {
            this(lane, y, levelY, limbs, spin, chaserGap, chaserLane, chaserY, flap, flight, chaserLift, 0f, 0f);
        }

        Shown(float lane, float y, float levelY, Limbs limbs, float spin, float chaserGap, float chaserLane, float chaserY,
              float flap, float flight) {
            this(lane, y, levelY, limbs, spin, chaserGap, chaserLane, chaserY, flap, flight, chaserNear(chaserGap));
        }
    }

    private DashScene() {}

    static float stride(float spin) {
        return SWING_SIZE * (float) Math.sin(spin * (SWING_PHASE / DIAMOND_SPIN));
    }

    private static float gapAt(List<Obstacle> obstacles, int lane, float z, float ahead) {
        for (Obstacle o : obstacles) {
            float start = drawnZ(o, ahead);
            if (o.kind() == DashGame.Kind.GAP && o.lane() == lane && z + 0.5f > start && z - 0.5f < start + GAP_LENGTH) return start;
        }
        return Float.NaN;
    }

    static float laneX(float lane) { return (1 - lane) * DashModels.LANE_SPACING; }

    static float groundReach(float z) {
        return SIDE_REACH_MIN + SIDE_REACH_SLOPE * Math.max(0f, z + EYE_BEHIND);
    }

    static float groundEdge(float z) {
        float reach = groundReach(z), x = SIDE_START_X;
        while (x + 1f < reach) x += 1f;
        return x + 0.5f;
    }

    static void setPieceBoxes(DashWorld world, float distance, float eyeZ, List<Box> out) {
        float from = eyeZ - 1f, to = PROPS_TO;
        List<DashWorld.SetPiece> pieces = world.setPieces(Math.max(0f, distance + from - SET_PIECE_PAD),
                Math.max(0f, distance + to + SET_PIECE_PAD));
        for (int i = 0, n = pieces.size(); i < n; i++) {
            DashWorld.SetPiece p = pieces.get(i);
            DashSetPieces.boxes(p, DashSetPieces.biomeOf(world, p), p.from() - distance, from, to, out);
        }
    }

    private static final float SET_PIECE_PAD = 1f;

    static float propsFrom(float eyeZ) {
        return eyeZ - DashScenery.MOST_FORWARD - 1f;
    }

    private static float drawnZ(Obstacle o, float ahead) {
        return o.z() - ahead * (1 + o.roll());
    }

    static Camera chase(Shown shown, Chaser chaser) {
        float jumpLift = Math.max(0f, shown.y() - shown.levelY());
        return DashCamera.chase(laneX(shown.lane()), shown.runnerZ(), shown.levelY(), jumpLift, shown.flight(),
                shown.chaserLift(), shown.beamLift(), shown.coverCap(), shown.fov(), chaser);
    }

    static Scene3D build(DashGame game, float ahead, Shown shown, SkinInfo skin) {
        return build(game, ahead, shown, skin, chase(shown, game.loadout().chaser()), null, -1);
    }

    static Scene3D build(DashGame game, float ahead, Shown shown, SkinInfo skin, Camera camera, DashCast.Frame cast,
                         int crack) {
        float runnerX = laneX(shown.lane());
        List<Obstacle> obstacles = game.visible();
        List<Box> boxes = new ArrayList<>();
        float distance = game.distance() + ahead;
        float eyeZ = chase(shown, game.loadout().chaser()).eye().z();
        DashWorld world = game.world();
        List<DashScenery.Prop> props = new ArrayList<>();
        new DashScenery(world.seed()).slots(world, distance + propsFrom(eyeZ), distance + PROPS_TO, props);
        List<DashWorld.SetPiece> pieces = world.setPieces(Math.max(0f, distance + NEAREST_TILE - 1f),
                distance + FARTHEST_TILE + 1f);
        boolean start = distance < LOOK_BACK + 1f && startTunnel(world);
        float back = start ? Math.max(-LOOK_BACK, seenBack(camera)) : 0f;
        ground(boxes, world, obstacles, distance, ahead, DashScenery.pools(props), pieces, back);
        DashScenery.place(props, distance, boxes);
        setPieceBoxes(world, distance, eyeZ, boxes);
        if (start) {
            if (back < -distance) DashSetPieces.startTunnelBehind(-distance, back, boxes);
            if (ORE_Z + 1f - distance >= -LOOK_BACK) {
                boxes.addAll(DashModels.ore(DashWorld.TRACK_CLEAR_X, ORE_Y, ORE_Z - distance, crack));
            }
        }
        float spin = shown.spin();
        for (Obstacle o : obstacles) {
            float z = drawnZ(o, ahead);
            if (z > FARTHEST_TILE) continue;
            float x = laneX(o.lane());
            float pickupY = o.y() + DashModels.PICKUP_HOVER;
            switch (o.kind()) {
                case MINECART -> boxes.addAll(themeAt(game, o).wall(x, z));
                case LOW_BEAM -> boxes.addAll(themeAt(game, o).beam(x, z));
                case DIAMOND -> boxes.addAll(DashModels.diamond(x, pickupY, z, spin));
                case POWER_UP -> boxes.addAll(DashModels.pickup(o.power(), x, pickupY, z, spin));
                case GAP -> boxes.addAll(themeAt(game, o).gap(x, z, GAP_LENGTH));
                case TRAIN -> boxes.addAll(DashModels.train(x, z, cars(o), o.ramp(), o.roll() > 0f));
            }
        }
        float stride = stride(spin);
        chaser(boxes, game, shown, stride, cast == null ? null : cast.chaser());
        runner(boxes, game, shown, runnerX, stride, skin, cast);
        if (cast != null && !Float.isNaN(cast.swirl())) {
            float x = cast.runner() != null && !Float.isNaN(cast.runner().x()) ? cast.runner().x() : runnerX;
            boxes.addAll(DashModels.swirl(x, shown.y(), shown.runnerZ(), cast.swirl()));
        }
        return new Scene3D(camera, boxes, horizon(game, distance), FOG_START, FOG_END);
    }

    static float seenBack(Camera camera) {
        Vec3 look = camera.target().minus(camera.eye()).normalized();
        float half = (float) Math.atan(Math.tan(Math.toRadians(camera.fovYDegrees() / 2)) * Math.sqrt(1 + ASPECT * ASPECT));
        float fromBack = (float) Math.acos(Math.max(-1f, Math.min(1f, -look.z())));
        float nearest = Math.max(0f, fromBack - half);
        return nearest >= Math.PI / 2 ? camera.eye().z() : camera.eye().z() - FOG_END * (float) Math.cos(nearest);
    }

    private static boolean startTunnel(DashWorld world) {
        List<DashWorld.SetPiece> first = world.setPieces(0f, 1f);
        return !first.isEmpty() && first.get(0).kind() == DashWorld.SetPiece.Kind.START_TUNNEL && first.get(0).from() == 0f;
    }

    private static DashTheme themeAt(DashGame game, Obstacle o) {
        return DashTheme.of(game.biomeOf(o));
    }

    static int horizon(DashGame game, float runnerWorldZ) {
        return DashTheme.horizon(game.world(), runnerWorldZ);
    }

    static int skyTop(DashGame game, float runnerWorldZ) {
        return DashTheme.skyTop(game.world(), runnerWorldZ);
    }

    private static void ground(List<Box> boxes, DashWorld world, List<Obstacle> obstacles, float distance, float ahead,
                               List<DashScenery.Prop> pools, List<DashWorld.SetPiece> pieces, float back) {
        float tiles = (float) Math.floor(distance);
        float scroll = distance - tiles;
        DashWorld.Region region = null;
        int nearest = Math.min((int) NEAREST_TILE, (int) Math.floor(back));
        for (int k = nearest; k <= Math.ceil(FARTHEST_TILE); k++) {
            float z = k - scroll;
            float at = tiles + k;
            boolean before = at < 0f;
            if (k < NEAREST_TILE && !before) continue;
            if (region == null || at < region.from() || at >= region.to()) region = world.regionAt(Math.max(0f, at));
            DashTheme theme = DashTheme.of(region.biome());
            Map<Face, FaceUv> bed = theme.bedFaces();
            for (int lane = 0; lane < DashGame.LANES; lane++) {
                float gap = gapAt(obstacles, lane, z, ahead);
                if (Float.isNaN(gap)) {
                    boxes.addAll(DashModels.trackTile(bed, lane, z, z - 0.5f, z + 0.5f));
                } else {
                    boxes.addAll(DashModels.trackTile(bed, lane, z, z - 0.5f, gap));
                    boxes.addAll(DashModels.trackTile(bed, lane, z, gap + GAP_LENGTH, z + 0.5f));
                }
            }
            DashSetPieces.Ground kind = before ? DashSetPieces.Ground.WALLED : DashSetPieces.Ground.OPEN;
            for (int i = 0, n = pieces.size(); i < n && kind == DashSetPieces.Ground.OPEN; i++) {
                kind = DashSetPieces.groundAt(pieces.get(i), at);
            }
            if (kind == DashSetPieces.Ground.BRIDGE) {
                Biome biome = region.biome();
                Map<Face, FaceUv> strip = DashSetPieceModels.deck(biome, true), column = DashSetPieceModels.deck(biome, false);
                boxes.addAll(DashModels.flatTop(strip, STRIP_FROM_X, STRIP_TO_X, z));
                boxes.addAll(DashModels.flatTop(strip, -STRIP_TO_X, -STRIP_FROM_X, z));
                boxes.addAll(DashModels.flatTop(column, SIDE_START_X - 0.5f, SIDE_START_X + 0.5f, z));
                boxes.addAll(DashModels.flatTop(column, -SIDE_START_X - 0.5f, -SIDE_START_X + 0.5f, z));
                continue;
            }
            boxes.addAll(DashModels.flatTop(theme.stripFaces(), STRIP_FROM_X, STRIP_TO_X, z));
            boxes.addAll(DashModels.flatTop(theme.stripFaces(), -STRIP_TO_X, -STRIP_FROM_X, z));
            boolean pooled = !pools.isEmpty() && region.biome() == Biome.NETHER;
            for (int side = -1; side <= 1; side += 2) {
                float reach = kind == DashSetPieces.Ground.WALLED ? WALLED_REACH : groundReach(z);
                if (pooled) reach = Math.max(reach, poolReach(pools, at, side));
                for (float x = SIDE_START_X; x < reach; x += 1f) {
                    if (pooled && DashScenery.poolCovers(pools, at, side * x)) continue;
                    boolean path = kind == DashSetPieces.Ground.STREET && x < STREET_TO;
                    boxes.addAll(DashModels.flatTop(path ? DashSetPieceModels.PATH : theme.groundFaces(),
                            side * x - 0.5f, side * x + 0.5f, z));
                }
            }
        }
    }

    private static final float WALLED_REACH = DashSetPieceModels.WALL_IN;
    private static final float STREET_TO = SIDE_START_X + 2f;

    static float poolReach(List<DashScenery.Prop> pools, float at, int side) {
        float reach = 0f;
        float halfZ = DashProps.POOL_HALF_Z + DashProps.POOL_RIM, halfX = DashProps.POOL_HALF_X + DashProps.POOL_RIM;
        for (int i = 0, n = pools.size(); i < n; i++) {
            DashScenery.Prop p = pools.get(i);
            if (p.x() * side <= 0f || Math.abs(at - p.z()) >= halfZ + 0.5f) continue;
            reach = Math.max(reach, Math.abs(p.x()) + halfX + 0.5f);
        }
        return reach;
    }

    static float chaserNear(float gap) {
        return Math.max(0f, Math.min(1f, (CHASER_SHOWN - gap) / (CHASER_SHOWN - CHASE_CLOSE)));
    }

    static float drawnChaserGap(DashGame game, float gap) {
        return caught(game) ? CHASE_CLOSE : gap;
    }

    private static boolean caught(DashGame game) {
        return game.end() == DashGame.End.CAUGHT || game.offerCause() == DashGame.End.CAUGHT;
    }

    private static int cars(Obstacle train) {
        return Math.round((train.length() - (train.ramp() ? RAMP_LENGTH : 0f)) / CAR_LENGTH);
    }

    private static void chaser(List<Box> boxes, DashGame game, Shown shown, float stride, DashCast.Chaser cast) {
        Chaser who = game.loadout().chaser();
        if (cast != null) {
            float x = Float.isNaN(cast.x()) ? laneX(shown.chaserLane()) : cast.x();
            Mat4 root = Mat4.translation(x, shown.chaserY(), shown.runnerZ() + cast.z() - DashChasers.back(who));
            boxes.addAll(DashChasers.boxes(who, root, cast.swing(), cast.grab()));
            return;
        }
        if (drawnChaserGap(game, shown.chaserGap()) > CHASER_SHOWN) return;
        Mat4 root = Mat4.translation(laneX(shown.chaserLane()), shown.chaserY(), chaserZ(game, shown));
        boxes.addAll(DashChasers.boxes(who, root, stride));
    }

    static float chaserZ(DashGame game, Shown shown) {
        return shown.runnerZ() - drawnChaserGap(game, shown.chaserGap()) + shown.chaserKnock()
                - DashChasers.back(game.loadout().chaser()) - chaserDrop(game, shown);
    }

    static float chaserDrop(DashGame game, Shown shown) {
        Chaser who = game.loadout().chaser();
        float behind = drawnChaserGap(game, shown.chaserGap()) - shown.chaserKnock() + DashChasers.back(who);
        Vec3 eye = chase(shown, who).eye();
        float need = dropNeeded(game, behind, shown.chaserY(), shown.y(), eye.y(), shown.runnerZ() - eye.z());
        return Math.max(need, shown.chaserDrop());
    }

    static float dropNeeded(DashGame game, float behind, float chaserY, float runnerY, float eyeY, float eyeBack) {
        if (caught(game) && chaserY <= runnerY) return 0f;
        return Math.max(0f, reach(game.loadout().chaser(), chaserY, runnerY + CHEST, eyeY, eyeBack) - behind);
    }

    private static float reach(Chaser who, float chaserY, float chestY, float eyeY, float eyeBack) {
        float most = 0f, from = eyeY - EYE_CLEAR;
        for (float[] box : DashChasers.profile(who)) {
            float top = chaserY + box[1] + SIGHT_CLEAR;
            if (top <= chestY) continue;
            float behindTheEye = eyeBack + box[0] + DROP_CLEAR;
            most = Math.max(most, from <= chestY ? behindTheEye
                    : Math.min(behindTheEye, box[0] + eyeBack * (top - chestY) / (from - chestY)));
        }
        return most;
    }

    private static final float CRASH_CLEAR = 0.05f, SOLID_HALF_W = 0.6f;

    static float crashFace(List<Obstacle> obstacles, int lane, float speed) {
        float held = Float.POSITIVE_INFINITY, met = Float.NEGATIVE_INFINITY;
        for (Obstacle o : obstacles) {
            if (o.lane() != lane) continue;
            float front, back;
            switch (o.kind()) {
                case MINECART -> { front = o.z() - MINECART_HALF_LENGTH; back = o.z() + MINECART_HALF_LENGTH; }
                case LOW_BEAM -> { front = o.z() - DashCamera.BEAM_HALF_Z; back = o.z() + DashCamera.BEAM_HALF_Z; }
                case TRAIN -> { front = o.z() + (o.ramp() ? RAMP_LENGTH : 0f); back = o.z() + o.length(); }
                default -> { continue; }
            }
            if (front < 0.5f && back > -speed - 0.5f && front > met) {
                met = front;
                held = front - CRASH_CLEAR;
            }
        }
        return held;
    }

    static List<float[]> solids(DashGame game, float ahead) {
        List<float[]> out = new ArrayList<>();
        for (Obstacle o : game.visible()) {
            float x = laneX(o.lane()), z = drawnZ(o, ahead);
            switch (o.kind()) {
                case MINECART -> out.add(new float[] {x - SOLID_HALF_W, 0f, z - MINECART_HALF_LENGTH, x + SOLID_HALF_W,
                        DashGame.WALL_TOP, z + MINECART_HALF_LENGTH});
                case LOW_BEAM -> out.add(new float[] {x - DashCamera.BEAM_HALF_X, 0f, z - DashCamera.BEAM_HALF_Z,
                        x + DashCamera.BEAM_HALF_X, DashCamera.BEAM_HIGH, z + DashCamera.BEAM_HALF_Z});
                case TRAIN -> out.add(new float[] {x - SOLID_HALF_W, 0f, z + (o.ramp() ? RAMP_LENGTH : 0f), x + SOLID_HALF_W,
                        ROOF_Y, z + o.length()});
                default -> { }
            }
        }
        return out;
    }

    static float heldAt(List<Obstacle> obstacles, float ahead, float lane, float z, float y) {
        if (y >= ROOF_Y - DashGame.STEP_UP) return Float.NaN;
        float held = Float.NaN;
        for (int i = 0, n = obstacles.size(); i < n; i++) {
            Obstacle o = obstacles.get(i);
            if (o.kind() != DashGame.Kind.TRAIN || Math.abs(o.lane() - lane) >= CHASER_REACH) continue;
            float front = drawnZ(o, ahead), cars = front + (o.ramp() ? RAMP_LENGTH : 0f);
            if (cars < z && z < front + o.length() && (Float.isNaN(held) || cars < held)) held = cars;
        }
        return held;
    }

    static float faceAhead(List<Obstacle> obstacles, float ahead, int lane, float z, float y) {
        float face = Float.POSITIVE_INFINITY;
        for (int i = 0, n = obstacles.size(); i < n; i++) {
            Obstacle o = obstacles.get(i);
            if (o.lane() != lane) continue;
            float front, back;
            if (o.kind() == DashGame.Kind.MINECART && y < DashGame.WALL_TOP) {
                front = drawnZ(o, ahead) - MINECART_HALF_LENGTH;
                back = front + 2 * MINECART_HALF_LENGTH;
            } else if (o.kind() == DashGame.Kind.TRAIN && y < ROOF_Y - DashGame.STEP_UP) {
                front = drawnZ(o, ahead) + (o.ramp() ? RAMP_LENGTH : 0f);
                back = drawnZ(o, ahead) + o.length();
            } else {
                continue;
            }
            if (back > z && front < face) face = front;
        }
        return face;
    }

    static float chaserNeed(List<Obstacle> obstacles, float lane, float z, float speed, float gapStep, float climb) {
        float need = supportUnder(obstacles, 0f, lane, z);
        for (Obstacle o : obstacles) {
            if (o.kind() != DashGame.Kind.TRAIN || Math.abs(o.lane() - lane) >= CHASER_REACH) continue;
            float cars = o.z() + (o.ramp() ? RAMP_LENGTH : 0f);
            if (cars <= z) continue;
            float closing = Math.max(MIN_CLOSING, speed * (1 + o.roll()) - gapStep);
            float ticks = (cars - z) / closing;
            need = Math.max(need, ROOF_Y - climb * Math.max(0f, ticks - 1f));
        }
        return need;
    }

    static float supportUnder(List<Obstacle> obstacles, float ahead, float lane, float z) {
        float s = 0f;
        for (Obstacle o : obstacles) {
            if (o.kind() != DashGame.Kind.TRAIN || Math.abs(o.lane() - lane) >= CHASER_REACH) continue;
            float front = drawnZ(o, ahead), cars = front + (o.ramp() ? RAMP_LENGTH : 0f);
            if (o.ramp() && front <= z && z < cars) s = Math.max(s, ROOF_Y * (z - front) / RAMP_LENGTH);
            if (cars <= z && z <= front + o.length()) s = Math.max(s, ROOF_Y);
        }
        return s;
    }

    static float allaySide(float runnerX) {
        return runnerX >= 0f ? -ALLAY_SIDE : Math.min(ALLAY_SIDE, -ALLAY_SIDE - runnerX * (2 * ALLAY_SIDE / DashModels.LANE_SPACING));
    }

    static boolean mounted(DashGame game) {
        return game.riding() && game.powerTicks(PowerUp.ELYTRA) == 0;
    }

    private static void runner(List<Box> boxes, DashGame game, Shown shown, float runnerX, float stride, SkinInfo skin,
                               DashCast.Frame cast) {
        DashCast.Runner as = cast == null ? null : cast.runner();
        DashCast.Steed steed = cast == null ? null : cast.steed();
        Mount ridden = game.loadout().mount();
        boolean mounted = mounted(game);
        float duck = !mounted ? 0f : Float.isNaN(shown.duck()) ? (game.sliding() ? 1f : 0f) : shown.duck();
        if (as != null && !Float.isNaN(as.x())) runnerX = as.x();
        float seat = as != null && !Float.isNaN(as.lift()) ? as.lift() : mounted ? DashMounts.seatY(ridden) : 0f;
        float y = shown.y() + DashMobs.mix(seat, DashMobs.PIG_BELLY_BACK, duck);
        float z = shown.runnerZ();
        if (!game.isProtected() || game.protectedTicks() % 2 == 0 || as != null && as.steady()) {
            float steedX = steed == null ? 0f : steed.x(), steedZ = steed == null ? 0f : steed.z();
            Mat4 mount = Mat4.translation(runnerX + steedX, shown.y(), z + steedZ - DashMounts.seatZ(ridden) * (1f - duck));
            if (steed != null && steed.yaw() != 0f) mount = mount.times(Mat4.rotationY(steed.yaw()));
            if (mounted) boxes.addAll(DashMounts.ducking(ridden, mount, stride, steed == null ? 0f : steed.low(), duck));
            Limbs limbs = as != null && as.limbs() != null ? as.limbs() : shown.limbs();
            Mat4 root = Mat4.translation(runnerX, y, z - LIE_BACK * duck);
            if (as != null && as.yaw() != 0f) root = root.times(Mat4.rotationY(as.yaw()));
            boxes.addAll(PlayerModel.boxes(root, limbs, skin));
            if (as != null && as.pickaxe() > 0f) boxes.add(DashModels.pickaxe(PlayerModel.rightArm(root, limbs), as.pickaxe()));
            if (as != null && as.totem() > 0f) boxes.add(DashModels.totem(PlayerModel.rightArm(root, limbs), as.totem()));
            if (game.powerTicks(PowerUp.ELYTRA) > 0) {
                boxes.addAll(DashMobs.elytraWorn(PlayerModel.bodyRoot(root, limbs), shown.flight()));
            }
        }
        if (game.powerTicks(PowerUp.ALLAY) > 0) {
            float side = allaySide(runnerX);
            float cross = 1f - Math.abs(side) / ALLAY_SIDE;
            Mat4 at = Mat4.translation(runnerX + side, y + ALLAY_UP, z + ALLAY_AHEAD + ALLAY_CROSS_AHEAD * cross);
            boxes.addAll(DashMobs.allay(at, shown.flap()));
        }
    }
}
