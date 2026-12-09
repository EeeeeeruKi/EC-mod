//#file-if DICE_FX
package com.eeeeeeruki.minecrafttweak.client;

import com.eeeeeeruki.minecrafttweak.server.DiceThrow;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import net.neoforged.neoforge.common.NeoForge;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.Random;

/**
 * BCDice のダイスを投げる見た目（クライアント側）。サーバーから届いた目のとおりに、
 * プレイヤーからダイスを投げ、転がって止まると、出た目が上を向く（上に数字も出す）。
 * 形: 4・6・8・10・12・20面と、100面（たくさんの面の球）。10面は十の位（00〜90）と一の位（0〜9）にもなる。
 * 見た目だけでワールドには何も置かない。しばらくすると消える。
 */
public final class DiceEffects {
    private DiceEffects() {
    }

    private static final int MAX_ALIVE = 40;
    private static final int REST_TICKS = 100, SETTLE_TICKS = 8, FADE_TICKS = 10, MAX_FLY_TICKS = 80, MAX_AGE = 400;
    private static final Vector3f UP = new Vector3f(0, 1, 0);
    private static final Vector3f LIGHT = new Vector3f(0.3f, 1f, 0.5f).normalize();
    /** ダイスの色（1つずつ順に変える） */
    private static final int[] BODY = {0xF2EEE4, 0xD84545, 0x3E7BD6, 0x3FAE5A, 0xE6C23A, 0x8E5BD0, 0x2B2B2B, 0xE58A2E};
    private static final List<Die> ALIVE = new ArrayList<>();
    private static final Random RANDOM = new Random();
    private static boolean initialized;

    public static void init() {
        if (initialized) {
            return;
        }
        initialized = true;
        NeoForge.EVENT_BUS.addListener((ClientTickEvent.Post e) -> tick());
        NeoForge.EVENT_BUS.addListener((RenderLevelStageEvent e) -> {
            if (e.getStage() == RenderLevelStageEvent.Stage.AFTER_PARTICLES) {
                render(e.getPoseStack(), e.getCamera(), e.getPartialTick().getGameTimeDeltaPartialTick(false));
            }
        });
        NeoForge.EVENT_BUS.addListener((ClientPlayerNetworkEvent.LoggingOut e) -> ALIVE.clear());
    }

    // ---------------------------------------------------------------- 受け取り

    /** サーバーから届いたダイス（ネットワークのスレッドから呼ばれることもあるので、ゲームのスレッドで作る）。 */
    public static void spawn(byte[] data) {
        JsonObject root;
        try {
            root = JsonParser.parseString(new String(data, StandardCharsets.UTF_8)).getAsJsonObject();
        } catch (RuntimeException e) {
            return;
        }
        Minecraft.getInstance().execute(() -> spawnNow(root));
    }

    private static void spawnNow(JsonObject root) {
        Minecraft mc = Minecraft.getInstance();
        ClientLevel level = mc.level;
        if (level == null || !root.has("d")) {
            return;
        }
        Vec3 eye = new Vec3(root.get("x").getAsDouble(), root.get("y").getAsDouble(), root.get("z").getAsDouble());
        float yaw = root.get("yaw").getAsFloat(), pitch = root.get("pitch").getAsFloat();
        Entity thrower = level.getEntity(root.get("e").getAsInt());
        if (thrower != null) {
            eye = thrower.getEyePosition();
            yaw = thrower.getYRot();
            pitch = thrower.getXRot();
        }
        float size = root.has("s") ? Math.max(0.2f, Math.min(2f, root.get("s").getAsFloat())) : 0.75f;
        Vec3 look = Vec3.directionFromRotation(Math.max(-30f, Math.min(pitch, 60f)), yaw);
        Vec3 right = new Vec3(-look.z, 0, look.x).normalize();
        JsonArray list = root.getAsJsonArray("d");
        int n = Math.min(list.size(), 20);
        int color = RANDOM.nextInt(BODY.length);
        for (int i = 0; i < n; i++) {
            JsonElement e = list.get(i);
            if (!e.isJsonArray() || e.getAsJsonArray().size() < 3) {
                continue;
            }
            int sides = e.getAsJsonArray().get(0).getAsInt();
            int value = e.getAsJsonArray().get(1).getAsInt();
            int kind = e.getAsJsonArray().get(2).getAsInt();
            Shape shape = Shape.of(sides, kind);
            if (shape == null) {
                continue;
            }
            int face = shape.faceOf(value, kind);
            if (face < 0) {
                continue;
            }
            if (ALIVE.size() >= MAX_ALIVE) {
                ALIVE.remove(0);
            }
            double side = (i - (n - 1) / 2.0) * size * 0.7;
            Vec3 start = eye.add(look.scale(0.6)).add(0, -0.3, 0).add(right.scale(side));
            Vec3 vel = look.scale(0.32 + RANDOM.nextDouble() * 0.08).add(0, 0.16 + RANDOM.nextDouble() * 0.06, 0)
                    .add(right.scale((RANDOM.nextDouble() - 0.5) * 0.08));
            int body = BODY[(color + (kind == DiceThrow.ONES ? 1 : 0) + (kind == DiceThrow.D100 ? i : 0)) % BODY.length];
            ALIVE.add(new Die(shape, kind, value, face, size, start, vel, body, i * 2));
        }
    }

    // ---------------------------------------------------------------- 動き

    private static void tick() {
        Minecraft mc = Minecraft.getInstance();
        if (ALIVE.isEmpty()) {
            return;
        }
        if (mc.level == null) {
            ALIVE.clear();
            return;
        }
        if (mc.isPaused()) {
            return;
        }
        Iterator<Die> it = ALIVE.iterator();
        while (it.hasNext()) {
            if (!it.next().tick(mc.level)) {
                it.remove();
            }
        }
    }

    /** その場所の当たり判定の上の面の高さ（当たり判定がなければ NaN）。 */
    private static double solidTop(ClientLevel level, double x, double y, double z) {
        BlockPos pos = BlockPos.containing(x, y, z);
        BlockState state = level.getBlockState(pos);
        VoxelShape shape = state.getCollisionShape(level, pos);
        if (shape.isEmpty()) {
            return Double.NaN;
        }
        double top = pos.getY() + shape.max(Direction.Axis.Y);
        double bottom = pos.getY() + shape.min(Direction.Axis.Y);
        return (y <= top && y >= bottom) ? top : Double.NaN;
    }

    private static final class Die {
        final Shape shape;
        final int kind, value, face, body;
        final float size, radius;
        double x, y, z, px, py, pz, vx, vy, vz;
        final Quaternionf rot = new Quaternionf(), prevRot = new Quaternionf(), settleFrom = new Quaternionf(), target = new Quaternionf();
        final Vector3f spin;
        int delay, age, state, stateTicks, still;
        double groundTop, settleFromY, restY;
        boolean onGround, bounced;

        Die(Shape shape, int kind, int value, int face, float size, Vec3 start, Vec3 vel, int body, int delay) {
            this.shape = shape;
            this.kind = kind;
            this.value = value;
            this.face = face;
            this.size = size;
            this.radius = size * 0.5f * shape.collision;
            this.body = body;
            this.delay = delay;
            x = px = start.x;
            y = py = start.y;
            z = pz = start.z;
            vx = vel.x;
            vy = vel.y;
            vz = vel.z;
            rot.rotateXYZ(RANDOM.nextFloat() * 6.28f, RANDOM.nextFloat() * 6.28f, RANDOM.nextFloat() * 6.28f);
            prevRot.set(rot);
            spin = new Vector3f(RANDOM.nextFloat() - 0.5f, RANDOM.nextFloat() - 0.5f, RANDOM.nextFloat() - 0.5f).normalize()
                    .mul(0.35f + RANDOM.nextFloat() * 0.25f);
        }

        boolean visible() {
            return delay <= 0;
        }

        /** false なら消す。 */
        boolean tick(ClientLevel level) {
            if (delay > 0) {
                delay--;
                return true;
            }
            age++;
            px = x;
            py = y;
            pz = z;
            prevRot.set(rot);
            if (age > MAX_AGE || y < level.getMinBuildHeight() - 16) {
                return false;
            }
            switch (state) {
                case 0 -> fly(level);
                case 1 -> {
                    stateTicks++;
                    float t = Math.min(1f, stateTicks / (float) SETTLE_TICKS);
                    float s = t * t * (3 - 2 * t);
                    settleFrom.slerp(target, s, rot);
                    y = settleFromY + (restY - settleFromY) * s;
                    if (stateTicks >= SETTLE_TICKS) {
                        rot.set(target);
                        y = restY;
                        state = 2;
                        stateTicks = 0;
                    }
                }
                case 2 -> {
                    if (++stateTicks >= REST_TICKS) {
                        state = 3;
                        stateTicks = 0;
                    }
                }
                default -> {
                    if (++stateTicks >= FADE_TICKS) {
                        return false;
                    }
                }
            }
            return true;
        }

        private void fly(ClientLevel level) {
            vy -= 0.05;
            vx *= 0.99;
            vz *= 0.99;
            // 縦
            double ny = y + vy;
            double top = vy < 0 ? solidTop(level, x, ny - radius, z) : Double.NaN;
            if (!Double.isNaN(top)) {
                y = top + radius;
                groundTop = top;
                if (Math.abs(vy) < 0.08) {
                    vy = 0;
                    onGround = true;
                } else {
                    vy = -vy * 0.4;
                    onGround = false;
                }
                vx *= 0.7;
                vz *= 0.7;
                spin.mul(0.7f);
                bounced = true;
            } else {
                if (vy > 0 && !Double.isNaN(solidTop(level, x, ny + radius, z))) {
                    vy = 0; // 天井
                } else {
                    y = ny;
                }
                onGround = false;
            }
            // 横
            double nx = x + vx;
            if (!Double.isNaN(solidTop(level, nx + Math.signum(vx) * radius, y - radius * 0.3, z))) {
                vx = -vx * 0.4;
            } else {
                x = nx;
            }
            double nz = z + vz;
            if (!Double.isNaN(solidTop(level, x, y - radius * 0.3, nz + Math.signum(vz) * radius))) {
                vz = -vz * 0.4;
            } else {
                z = nz;
            }
            if (onGround) {
                vx *= 0.8;
                vz *= 0.8;
                spin.mul(0.8f);
            }
            float speed = spin.length();
            if (speed > 1e-4f) {
                new Quaternionf().rotateAxis(speed, spin.x / speed, spin.y / speed, spin.z / speed).mul(rot, rot);
                rot.normalize();
            }
            boolean slow = Math.abs(vx) < 0.01 && Math.abs(vz) < 0.01;
            still = onGround && slow ? still + 1 : 0;
            if (still >= 3 || (age > MAX_FLY_TICKS && bounced)) {
                startSettle();
            }
        }

        /** 出た目の面が真上を向くように回して、地面に置く。 */
        private void startSettle() {
            Vector3f n = shape.faceNormal(face).rotate(rot, new Vector3f());
            new Quaternionf().rotationTo(n, UP).mul(rot, target);
            target.normalize();
            settleFrom.set(rot);
            float scale = size * 0.5f;
            float minY = 0;
            for (Vector3f v : shape.verts) {
                minY = Math.min(minY, v.rotate(target, new Vector3f()).y * scale);
            }
            if (!bounced) {
                groundTop = y - radius;
            }
            restY = groundTop - minY;
            settleFromY = y;
            vx = vy = vz = 0;
            state = 1;
            stateTicks = 0;
        }

        float scale(float pt) {
            if (state == 3) {
                return Math.max(0f, 1f - (stateTicks + pt) / FADE_TICKS);
            }
            return 1f;
        }
    }

    // ---------------------------------------------------------------- 描く

    private static void render(PoseStack poseStack, Camera camera, float pt) {
        if (ALIVE.isEmpty()) {
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        MultiBufferSource.BufferSource buffers = mc.renderBuffers().bufferSource();
        Font font = mc.font;
        Vec3 cam = camera.getPosition();
        for (Die d : ALIVE) {
            if (!d.visible()) {
                continue;
            }
            double x = d.px + (d.x - d.px) * pt, y = d.py + (d.y - d.py) * pt, z = d.pz + (d.z - d.pz) * pt;
            Quaternionf q = d.state == 0 ? d.prevRot.slerp(d.rot, pt, new Quaternionf()) : new Quaternionf(d.rot);
            float scale = d.size * 0.5f * d.scale(pt);
            if (scale <= 0.001f) {
                continue;
            }
            poseStack.pushPose();
            poseStack.translate(x - cam.x, y - cam.y, z - cam.z);
            poseStack.mulPose(q);
            poseStack.scale(scale, scale, scale);
            drawBody(poseStack, buffers.getBuffer(RenderType.debugQuads()), d, q);
            drawNumbers(poseStack, buffers, font, d);
            poseStack.popPose();
            if (d.state >= 1) {
                drawLabel(poseStack, buffers, font, camera, d, x - cam.x, y - cam.y + d.size * 0.55 * d.scale(pt), z - cam.z);
            }
        }
        buffers.endBatch();
    }

    private static void drawBody(PoseStack poseStack, VertexConsumer vc, Die d, Quaternionf q) {
        Matrix4f m = poseStack.last().pose();
        int r0 = (d.body >> 16) & 0xFF, g0 = (d.body >> 8) & 0xFF, b0 = d.body & 0xFF;
        Shape s = d.shape;
        for (int f = 0; f < s.faces.length; f++) {
            Vector3f n = s.normals[f].rotate(q, new Vector3f());
            float light = 0.55f + 0.45f * Math.max(0f, n.dot(LIGHT));
            int r = (int) (r0 * light), g = (int) (g0 * light), b = (int) (b0 * light);
            int[] poly = s.faces[f];
            Vector3f a = s.verts[poly[0]];
            for (int i = 1; i + 1 < poly.length; i++) {
                Vector3f p1 = s.verts[poly[i]], p2 = s.verts[poly[i + 1]];
                vc.addVertex(m, a.x, a.y, a.z).setColor(r, g, b, 255);
                vc.addVertex(m, p1.x, p1.y, p1.z).setColor(r, g, b, 255);
                vc.addVertex(m, p2.x, p2.y, p2.z).setColor(r, g, b, 255);
                vc.addVertex(m, p2.x, p2.y, p2.z).setColor(r, g, b, 255);
            }
        }
    }

    private static void drawNumbers(PoseStack poseStack, MultiBufferSource buffers, Font font, Die d) {
        Shape s = d.shape;
        boolean dark = ((d.body >> 16 & 0xFF) + (d.body >> 8 & 0xFF) + (d.body & 0xFF)) < 300;
        int color = dark ? 0xFFF2F2F2 : 0xFF1E1E1E;
        for (int f = 0; f < s.faces.length; f++) {
            String label = s.label(f, d.kind, d.face, d.value);
            if (label == null) {
                continue;
            }
            int w = font.width(label);
            float fs = Math.min(s.inradius[f] * 1.05f / 7f, s.inradius[f] * 1.7f / Math.max(1, w));
            poseStack.pushPose();
            Vector3f c = s.centers[f], n = s.normals[f], up = s.ups[f];
            Vector3f right = new Vector3f(up).cross(n);
            poseStack.translate(c.x + n.x * 0.004f, c.y + n.y * 0.004f, c.z + n.z * 0.004f);
            Matrix4f basis = new Matrix4f(
                    right.x, right.y, right.z, 0,
                    up.x, up.y, up.z, 0,
                    n.x, n.y, n.z, 0,
                    0, 0, 0, 1);
            poseStack.mulPose(basis);
            poseStack.scale(fs, -fs, fs);
            font.drawInBatch(label, -w / 2f, -3.5f, color, false, poseStack.last().pose(), buffers,
                    Font.DisplayMode.POLYGON_OFFSET, 0, 0xF000F0);
            poseStack.popPose();
        }
    }

    /** 止まったダイスの上に、出た目を大きく出す（どこから見ても読めるように、こちらを向ける）。 */
    private static void drawLabel(PoseStack poseStack, MultiBufferSource buffers, Font font, Camera camera, Die d, double x, double y, double z) {
        String label = d.shape.valueText(d.kind, d.value);
        poseStack.pushPose();
        poseStack.translate(x, y, z);
        poseStack.mulPose(camera.rotation());
        float s = 0.025f * Math.max(0.8f, d.size * 1.4f) * d.scale(0);
        poseStack.scale(s, -s, s);
        int w = font.width(label);
        font.drawInBatch(label, -w / 2f, 0, 0xFFFFD84A, false, poseStack.last().pose(), buffers,
                Font.DisplayMode.NORMAL, 0x60000000, 0xF000F0);
        poseStack.popPose();
    }

    // ---------------------------------------------------------------- 形

    private static final class Shape {
        final Vector3f[] verts;
        final int[][] faces;
        final Vector3f[] centers, normals, ups;
        final float[] inradius;
        /** 面の数字（null なら書かない） */
        final int[] numbers;
        /** 当たり判定の半径（外接球に対する割合） */
        final float collision;
        final boolean sphere;

        private Shape(Vector3f[] verts, int[][] faces, int[] numbers, float collision, boolean sphere) {
            float max = 0;
            for (Vector3f v : verts) {
                max = Math.max(max, v.length());
            }
            for (Vector3f v : verts) {
                v.div(max); // 外接球の半径を 1 に
            }
            this.verts = verts;
            this.collision = collision;
            this.sphere = sphere;
            int n = faces.length;
            centers = new Vector3f[n];
            normals = new Vector3f[n];
            ups = new Vector3f[n];
            inradius = new float[n];
            int[][] ordered = new int[n][];
            for (int f = 0; f < n; f++) {
                int[] poly = faces[f];
                Vector3f c = new Vector3f();
                for (int i : poly) {
                    c.add(verts[i]);
                }
                c.div(poly.length);
                Vector3f approx = new Vector3f(c).normalize();
                // 外から見て反時計回りに並べる
                Vector3f e1 = new Vector3f(verts[poly[0]]).sub(c).normalize();
                Vector3f e2 = new Vector3f(approx).cross(e1);
                Integer[] idx = new Integer[poly.length];
                for (int i = 0; i < poly.length; i++) {
                    idx[i] = poly[i];
                }
                java.util.Arrays.sort(idx, (a, b) -> Double.compare(angle(verts[a], c, e1, e2), angle(verts[b], c, e1, e2)));
                int[] sorted = new int[poly.length];
                for (int i = 0; i < poly.length; i++) {
                    sorted[i] = idx[i];
                }
                ordered[f] = sorted;
                Vector3f nn = new Vector3f(verts[sorted[1]]).sub(verts[sorted[0]])
                        .cross(new Vector3f(verts[sorted[2]]).sub(verts[sorted[0]])).normalize();
                if (nn.dot(c) < 0) {
                    nn.negate();
                }
                centers[f] = c;
                normals[f] = nn;
                // 数字の上の向き: 面の中心から最初の頂点（10面は頂点のとがった方）
                Vector3f up = new Vector3f(verts[poly[0]]).sub(c);
                up.sub(new Vector3f(nn).mul(up.dot(nn))).normalize();
                ups[f] = up;
                float r = Float.MAX_VALUE;
                for (int i = 0; i < sorted.length; i++) {
                    Vector3f a = verts[sorted[i]], b = verts[sorted[(i + 1) % sorted.length]];
                    r = Math.min(r, distToLine(c, a, b));
                }
                inradius[f] = r;
            }
            this.faces = ordered;
            this.numbers = numbers;
        }

        private static double angle(Vector3f v, Vector3f c, Vector3f e1, Vector3f e2) {
            Vector3f d = new Vector3f(v).sub(c);
            return Math.atan2(d.dot(e2), d.dot(e1));
        }

        private static float distToLine(Vector3f p, Vector3f a, Vector3f b) {
            Vector3f ab = new Vector3f(b).sub(a);
            Vector3f ap = new Vector3f(p).sub(a);
            return new Vector3f(ab).cross(ap).length() / ab.length();
        }

        Vector3f faceNormal(int face) {
            return new Vector3f(normals[face]);
        }

        /** 出た目の面の番号（なければ -1）。 */
        int faceOf(int value, int kind) {
            if (sphere) {
                return value >= 1 && value <= 100 ? 0 : -1;
            }
            int want = kind == DiceThrow.TENS ? value / 10 : value;
            if (kind == DiceThrow.TENS && value % 10 != 0) {
                return -1;
            }
            for (int f = 0; f < numbers.length; f++) {
                int v = numbers[f];
                if (kind == DiceThrow.TENS || kind == DiceThrow.ONES) {
                    v = v % 10; // 10面の 1〜10 を 0〜9 として使う
                }
                if (v == (kind == DiceThrow.NORMAL ? want : want % 10)) {
                    return f;
                }
            }
            return -1;
        }

        String valueText(int kind, int value) {
            if (kind == DiceThrow.TENS) {
                return value == 0 ? "00" : String.valueOf(value);
            }
            return String.valueOf(value);
        }

        /** 面に書く数字。 */
        String label(int f, int kind, int resultFace, int value) {
            if (sphere) {
                return f == resultFace ? String.valueOf(value) : null;
            }
            int v = numbers[f];
            String text;
            if (kind == DiceThrow.TENS) {
                text = (v % 10) == 0 ? "00" : (v % 10) + "0";
            } else if (kind == DiceThrow.ONES) {
                text = String.valueOf(v % 10);
            } else {
                text = String.valueOf(v);
            }
            if (faces.length >= 8 && (text.equals("6") || text.equals("9"))) {
                text = text + ".";
            }
            return text;
        }

        // 形はそれぞれ1回だけ作る
        private static Shape d4, d6, d8, d10, d12, d20, d100;

        static Shape of(int sides, int kind) {
            if (kind == DiceThrow.D100) {
                return d100 != null ? d100 : (d100 = sphere());
            }
            return switch (sides) {
                case 4 -> d4 != null ? d4 : (d4 = tetra());
                case 6 -> d6 != null ? d6 : (d6 = cube());
                case 8 -> d8 != null ? d8 : (d8 = octa());
                case 10 -> d10 != null ? d10 : (d10 = trapezo());
                case 12 -> d12 != null ? d12 : (d12 = dodeca());
                case 20 -> d20 != null ? d20 : (d20 = icosa());
                default -> null;
            };
        }

        private static Shape tetra() {
            Vector3f[] v = {new Vector3f(1, 1, 1), new Vector3f(1, -1, -1), new Vector3f(-1, 1, -1), new Vector3f(-1, -1, 1)};
            int[][] f = {{0, 1, 2}, {0, 1, 3}, {0, 2, 3}, {1, 2, 3}};
            return new Shape(v, f, new int[]{4, 3, 2, 1}, 0.55f, false);
        }

        private static Shape cube() {
            Vector3f[] v = new Vector3f[8];
            for (int i = 0; i < 8; i++) {
                v[i] = new Vector3f((i & 1) == 0 ? -1 : 1, (i & 2) == 0 ? -1 : 1, (i & 4) == 0 ? -1 : 1);
            }
            int[][] f = {{1, 3, 5, 7}, {0, 2, 4, 6}, {2, 3, 6, 7}, {0, 1, 4, 5}, {4, 5, 6, 7}, {0, 1, 2, 3}};
            return new Shape(v, f, new int[]{1, 6, 2, 5, 3, 4}, 0.6f, false); // 向かい合う面の和は 7
        }

        private static Shape octa() {
            Vector3f[] v = {new Vector3f(1, 0, 0), new Vector3f(-1, 0, 0), new Vector3f(0, 1, 0), new Vector3f(0, -1, 0),
                    new Vector3f(0, 0, 1), new Vector3f(0, 0, -1)};
            List<int[]> faces = new ArrayList<>();
            for (int a : new int[]{0, 1}) {
                for (int b : new int[]{2, 3}) {
                    for (int c : new int[]{4, 5}) {
                        faces.add(new int[]{a, b, c});
                    }
                }
            }
            // 向かい合う面の和は 9
            return new Shape(v, faces.toArray(new int[0][]), new int[]{1, 3, 5, 7, 2, 4, 6, 8}, 0.6f, false);
        }

        /** 10面（五角形の台形面体）。上の5面と下の5面で、向かい合う面の和が 11（0〜9 なら 9）。 */
        private static Shape trapezo() {
            float z = 0.10557281f;
            Vector3f[] v = new Vector3f[12];
            v[0] = new Vector3f(0, 1, 0);
            v[1] = new Vector3f(0, -1, 0);
            for (int k = 0; k < 5; k++) {
                double a = Math.toRadians(72 * k), b = Math.toRadians(72 * k + 36);
                v[2 + k] = new Vector3f((float) Math.cos(a), z, (float) Math.sin(a));
                v[7 + k] = new Vector3f((float) Math.cos(b), -z, (float) Math.sin(b));
            }
            int[][] f = new int[10][];
            int[] num = new int[10];
            int[] upper = {10, 4, 8, 2, 6};
            for (int k = 0; k < 5; k++) {
                f[k] = new int[]{0, 2 + k, 7 + k, 2 + (k + 1) % 5};
                f[5 + k] = new int[]{1, 7 + k, 2 + (k + 1) % 5, 7 + (k + 1) % 5};
                num[k] = upper[k];
            }
            for (int k = 0; k < 5; k++) {
                num[5 + k] = 11 - upper[(k + 3) % 5];
            }
            return new Shape(v, f, num, 0.55f, false);
        }

        private static Vector3f[] icosaVerts() {
            float p = (float) ((1 + Math.sqrt(5)) / 2);
            return new Vector3f[]{
                    new Vector3f(-1, p, 0), new Vector3f(1, p, 0), new Vector3f(-1, -p, 0), new Vector3f(1, -p, 0),
                    new Vector3f(0, -1, p), new Vector3f(0, 1, p), new Vector3f(0, -1, -p), new Vector3f(0, 1, -p),
                    new Vector3f(p, 0, -1), new Vector3f(p, 0, 1), new Vector3f(-p, 0, -1), new Vector3f(-p, 0, 1)};
        }

        private static final int[][] ICOSA_FACES = {
                {0, 11, 5}, {0, 5, 1}, {0, 1, 7}, {0, 7, 10}, {0, 10, 11},
                {1, 5, 9}, {5, 11, 4}, {11, 10, 2}, {10, 7, 6}, {7, 1, 8},
                {3, 9, 4}, {3, 4, 2}, {3, 2, 6}, {3, 6, 8}, {3, 8, 9},
                {4, 9, 5}, {2, 4, 11}, {6, 2, 10}, {8, 6, 7}, {9, 8, 1}};

        private static Shape icosa() {
            return new Shape(icosaVerts(), ICOSA_FACES, oppositeNumbers(icosaVerts(), ICOSA_FACES), 0.75f, false);
        }

        /** 12面: 20面の双対（20面の面の中心が頂点）。 */
        private static Shape dodeca() {
            Vector3f[] iv = icosaVerts();
            Vector3f[] v = new Vector3f[20];
            for (int f = 0; f < 20; f++) {
                v[f] = new Vector3f(iv[ICOSA_FACES[f][0]]).add(iv[ICOSA_FACES[f][1]]).add(iv[ICOSA_FACES[f][2]]).div(3);
            }
            int[][] faces = new int[12][];
            for (int vi = 0; vi < 12; vi++) {
                List<Integer> around = new ArrayList<>();
                for (int f = 0; f < 20; f++) {
                    for (int k : ICOSA_FACES[f]) {
                        if (k == vi) {
                            around.add(f);
                        }
                    }
                }
                faces[vi] = around.stream().mapToInt(Integer::intValue).toArray();
            }
            return new Shape(v, faces, oppositeNumbers(v, faces), 0.75f, false);
        }

        /** 100面: 球に近い形（20面を分けて膨らませた 80 面）。数字は出た目の面だけに書く。 */
        private static Shape sphere() {
            Vector3f[] iv = icosaVerts();
            List<Vector3f> verts = new ArrayList<>();
            for (Vector3f v : iv) {
                verts.add(new Vector3f(v).normalize());
            }
            List<int[]> faces = new ArrayList<>();
            java.util.Map<Long, Integer> mid = new java.util.HashMap<>();
            for (int[] t : ICOSA_FACES) {
                int a = midpoint(verts, mid, t[0], t[1]), b = midpoint(verts, mid, t[1], t[2]), c = midpoint(verts, mid, t[2], t[0]);
                faces.add(new int[]{t[0], a, c});
                faces.add(new int[]{t[1], b, a});
                faces.add(new int[]{t[2], c, b});
                faces.add(new int[]{a, b, c});
            }
            // 出た目を書く面（0番）は、まん中の三角（大きめ）にする
            int[][] f = faces.toArray(new int[0][]);
            int[] swap = f[3];
            f[3] = f[0];
            f[0] = swap;
            return new Shape(verts.toArray(new Vector3f[0]), f, new int[f.length], 0.85f, true);
        }

        private static int midpoint(List<Vector3f> verts, java.util.Map<Long, Integer> cache, int a, int b) {
            long key = ((long) Math.min(a, b) << 32) | Math.max(a, b);
            Integer got = cache.get(key);
            if (got != null) {
                return got;
            }
            verts.add(new Vector3f(verts.get(a)).add(verts.get(b)).normalize());
            cache.put(key, verts.size() - 1);
            return verts.size() - 1;
        }

        /** 向かい合う面の和が「面の数 + 1」になるように 1〜n を振る。 */
        private static int[] oppositeNumbers(Vector3f[] v, int[][] faces) {
            int n = faces.length;
            Vector3f[] c = new Vector3f[n];
            for (int f = 0; f < n; f++) {
                c[f] = new Vector3f();
                for (int i : faces[f]) {
                    c[f].add(v[i]);
                }
                c[f].normalize();
            }
            int[] num = new int[n];
            int next = 1;
            for (int f = 0; f < n; f++) {
                if (num[f] != 0) {
                    continue;
                }
                num[f] = next;
                for (int g = 0; g < n; g++) {
                    if (g != f && num[g] == 0 && c[f].dot(c[g]) < -0.999f) {
                        num[g] = n + 1 - next;
                        break;
                    }
                }
                next++;
            }
            return num;
        }
    }
}
