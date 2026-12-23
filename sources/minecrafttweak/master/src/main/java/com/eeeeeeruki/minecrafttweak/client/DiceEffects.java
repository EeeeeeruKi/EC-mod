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
import net.minecraft.resources.ResourceLocation;
import net.minecraft.core.Direction;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.VoxelShape;
import com.eeeeeeruki.minecrafttweak.client.dice.Quaternionf;
import com.eeeeeeruki.minecrafttweak.client.dice.Vector3f;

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
    private static final int REST_TICKS = 100, SETTLE_TICKS = 6, FADE_TICKS = 10, SIM_TICKS = 160, SUBSTEPS = 10;
    private static final float GRAVITY = 0.05f, FRICTION = 0.6f;
    private static final Vector3f LIGHT = new Vector3f(0.3f, 1f, 0.5f).normalize();
    /** ダイスの色（1つずつ順に変える） */
    private static final int[] BODY = {0xF2EEE4, 0xD84545, 0x3E7BD6, 0x3FAE5A, 0xE6C23A, 0x8E5BD0, 0x2B2B2B, 0xE58A2E};
    private static final List<Die> ALIVE = new ArrayList<>();
    private static final Random RANDOM = new Random();
    private static boolean initialized;
    /** この版でダイスを描けるか（描けない版では、投げる計算もしない） */
    private static boolean canRender = true;

    public static void init() {
        if (initialized) {
            return;
        }
        initialized = true;
        // 動かすのは毎 tick（mixin/dice/DiceTickMixin）。描くのは版ごとのイベント。
//#if NEO21 and MC>=12106
        net.neoforged.neoforge.common.NeoForge.EVENT_BUS.addListener(
                (net.neoforged.neoforge.client.event.RenderLevelStageEvent.AfterParticles e) ->
                        render(e.getPoseStack(), Minecraft.getInstance().gameRenderer.getMainCamera(), partialTick()));
//#elif NEO21
        net.neoforged.neoforge.common.NeoForge.EVENT_BUS.addListener((net.neoforged.neoforge.client.event.RenderLevelStageEvent e) -> {
            if (e.getStage() == net.neoforged.neoforge.client.event.RenderLevelStageEvent.Stage.AFTER_PARTICLES) {
                render(e.getPoseStack(), e.getCamera(), partialTick());
            }
        });
//#elif FORGE and MC>=12104
        // Forge 1.21.4 からは、ワールドを描いたあとのイベントがない（ダイスは見えない。音とチャットの結果はそのまま）
        canRender = false;
//#elif FORGE and MC>=12006
        net.minecraftforge.common.MinecraftForge.EVENT_BUS.addListener((net.minecraftforge.client.event.RenderLevelStageEvent e) -> {
            if (e.getStage() == net.minecraftforge.client.event.RenderLevelStageEvent.Stage.AFTER_PARTICLES) {
                PoseStack pose = new PoseStack();
                pose.last().pose().mul(e.getPoseStack());
                render(pose, e.getCamera(), partialTick());
            }
        });
//#elif FORGELIKE and MC>=11900
        net.minecraftforge.common.MinecraftForge.EVENT_BUS.addListener((net.minecraftforge.client.event.RenderLevelStageEvent e) -> {
            if (e.getStage() == net.minecraftforge.client.event.RenderLevelStageEvent.Stage.AFTER_PARTICLES) {
                render(e.getPoseStack(), e.getCamera(), partialTick());
            }
        });
//#elif FORGELIKE
        net.minecraftforge.common.MinecraftForge.EVENT_BUS.addListener((net.minecraftforge.client.event.RenderLevelLastEvent e) ->
                render(e.getPoseStack(), Minecraft.getInstance().gameRenderer.getMainCamera(), partialTick()));
//#else
        net.fabricmc.fabric.api.client.rendering.v1.WorldRenderEvents.AFTER_ENTITIES.register(c -> {
            if (c.matrixStack() != null) {
                render(c.matrixStack(), c.camera(), partialTick());
            }
        });
//#endif
    }

    /** いまのフレームの、tick の間の進み具合（0〜1）。 */
    private static float partialTick() {
        Minecraft mc = Minecraft.getInstance();
//#if MC>=12102
        return mc.getDeltaTracker().getGameTimeDeltaPartialTick(false);
//#elif MC>=12100
        return mc.getTimer().getGameTimeDeltaPartialTick(false);
//#else
        return mc.getFrameTime();
//#endif
    }

    /** 毎 tick（Minecraft.tick の終わり）。 */
    public static void clientTick() {
        if (initialized) {
            tick();
        }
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
        if (level == null) {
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
        if (root.has("snd")) {
            int snd = root.get("snd").getAsInt();
            String name = snd == 1 ? "dice.roll1" : "dice.roll2";
//#if MC>=11903
            net.minecraft.sounds.SoundEvent event = net.minecraft.sounds.SoundEvent.createVariableRangeEvent(
                    ResourceLocation.fromNamespaceAndPath("minecrafttweak", name));
//#else
            net.minecraft.sounds.SoundEvent event = new net.minecraft.sounds.SoundEvent(
                    ResourceLocation.fromNamespaceAndPath("minecrafttweak", name));
//#endif
            level.playLocalSound(eye.x, eye.y - 0.5, eye.z, event, net.minecraft.sounds.SoundSource.PLAYERS, 0.5f,
                    0.95f + RANDOM.nextFloat() * 0.1f, false);
        }
        if (!root.has("d") || !canRender) {
            return;
        }
        float size = root.has("s") ? Math.max(0.2f, Math.min(2f, root.get("s").getAsFloat())) : 0.75f;
        float basePitch = Math.max(-30f, Math.min(pitch, 60f));
        Vec3 look = Vec3.directionFromRotation(basePitch, yaw);
        Vec3 right = new Vec3(-look.z, 0, look.x).normalize();
        JsonArray list = root.getAsJsonArray("d");
        int n = Math.min(list.size(), 20);
        int color = RANDOM.nextInt(BODY.length);
        List<Die> group = new ArrayList<>();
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
            // 投げる向きは少しずつずらす（並んだダイスは外へ広がる）
            double spread = n > 1 ? (i - (n - 1) / 2.0) / Math.max(1, n - 1) : 0;
            float dYaw = (float) (spread * 28 + (RANDOM.nextDouble() - 0.5) * 14);
            float dPitch = (float) ((RANDOM.nextDouble() - 0.5) * 12);
            Vec3 dir = Vec3.directionFromRotation(basePitch + dPitch, yaw + dYaw);
            double side = (i - (n - 1) / 2.0) * size * 1.15;
            Vec3 start = eye.add(look.scale(0.6 + size * 0.3)).add(0, -0.3, 0).add(right.scale(side));
            Vec3 vel = dir.scale(0.19 + RANDOM.nextDouble() * 0.06).add(0, 0.12 + RANDOM.nextDouble() * 0.05, 0);
            int body = BODY[(color + (kind == DiceThrow.ONES ? 1 : 0) + (kind == DiceThrow.D100 ? i : 0)) % BODY.length];
            group.add(new Die(shape, kind, value, face, size, start, vel, body, i * 2));
        }
        if (group.isEmpty()) {
            return;
        }
        simulate(level, group);
        for (Die d : group) {
            if (ALIVE.size() >= MAX_ALIVE) {
                ALIVE.remove(0);
            }
            ALIVE.add(d);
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
        ALIVE.removeIf(d -> !d.tick());
    }

    /**
     * 1回に投げたダイスをまとめて、最後まで先に動かしておく（ダイスどうしもぶつかる）。
     * 止まったときに上を向いた面と、出た目の面が入れかわるように、ダイスの形の対称な回し方を選ぶ
     * （形は同じなので、転がり方は変わらずに、上を向いた面が出た目になる）。
     */
    private static void simulate(ClientLevel level, List<Die> group) {
        Collider collider = new Collider(level);
        int maxDelay = 0;
        for (Die d : group) {
            maxDelay = Math.max(maxDelay, d.delay);
        }
        for (int t = 0; t < maxDelay + SIM_TICKS; t++) {
            boolean moving = false;
            for (int sub = 0; sub < SUBSTEPS; sub++) {
                for (Die d : group) {
                    if (t >= d.delay && !d.resting) {
                        d.step(collider, 1f / SUBSTEPS);
                    }
                }
                collideDice(group, t);
            }
            for (Die d : group) {
                if (t >= d.delay && !d.resting) {
                    d.endTick();
                }
                if (t < d.delay || !d.resting) {
                    moving = true;
                }
            }
            if (!moving) {
                break;
            }
        }
        for (Die d : group) {
            d.finish();
        }
    }

    /** ダイスどうしがめり込んだら押し返す（球として）。 */
    private static void collideDice(List<Die> group, int t) {
        for (int i = 0; i < group.size(); i++) {
            Die a = group.get(i);
            if (t < a.delay) {
                continue;
            }
            for (int j = i + 1; j < group.size(); j++) {
                Die b = group.get(j);
                if (t < b.delay) {
                    continue;
                }
                Vector3f n = new Vector3f(b.pos).sub(a.pos);
                float dist = n.length(), min = a.radius + b.radius;
                if (dist >= min || dist < 1e-5f) {
                    continue;
                }
                n.div(dist);
                float push = (min - dist) * 0.5f;
                if (!a.resting) {
                    a.pos.sub(new Vector3f(n).mul(push));
                }
                if (!b.resting) {
                    b.pos.add(new Vector3f(n).mul(push));
                }
                float vn = new Vector3f(b.vel).sub(a.vel).dot(n);
                if (vn < 0) {
                    float jmp = -1.3f * vn * 0.5f;
                    a.vel.sub(new Vector3f(n).mul(jmp));
                    b.vel.add(new Vector3f(n).mul(jmp));
                    a.resting = false;
                    b.resting = false;
                    a.still = 0;
                    b.still = 0;
                }
            }
        }
    }

    /** ブロックの当たり判定（先に動かす間だけ覚えておく）。 */
    private static final class Collider {
        final ClientLevel level;
        final java.util.Map<Long, List<net.minecraft.world.phys.AABB>> cache = new java.util.HashMap<>();
        final BlockPos.MutableBlockPos mpos = new BlockPos.MutableBlockPos();

        Collider(ClientLevel level) {
            this.level = level;
        }

        List<net.minecraft.world.phys.AABB> boxes(int bx, int by, int bz) {
            long key = BlockPos.asLong(bx, by, bz);
            List<net.minecraft.world.phys.AABB> got = cache.get(key);
            if (got == null) {
                mpos.set(bx, by, bz);
                BlockState state = level.getBlockState(mpos);
                VoxelShape shape = state.getCollisionShape(level, mpos);
                got = shape.isEmpty() ? List.of() : shape.toAabbs();
                cache.put(key, got);
            }
            return got;
        }

        boolean inside(float x, float y, float z) {
            int bx = net.minecraft.util.Mth.floor(x), by = net.minecraft.util.Mth.floor(y), bz = net.minecraft.util.Mth.floor(z);
            for (net.minecraft.world.phys.AABB b : boxes(bx, by, bz)) {
                float lx = x - bx, ly = y - by, lz = z - bz;
                if (lx > b.minX && lx < b.maxX && ly > b.minY && ly < b.maxY && lz > b.minZ && lz < b.maxZ) {
                    return true;
                }
            }
            return false;
        }

        /** 点がブロックにめり込んでいたら、押し出す向きを out に入れて深さを返す（めり込んでいなければ 0）。 */
        float contact(Vector3f p, Vector3f out) {
            int bx = net.minecraft.util.Mth.floor(p.x), by = net.minecraft.util.Mth.floor(p.y), bz = net.minecraft.util.Mth.floor(p.z);
            float lx = p.x - bx, ly = p.y - by, lz = p.z - bz;
            for (net.minecraft.world.phys.AABB b : boxes(bx, by, bz)) {
                if (!(lx > b.minX && lx < b.maxX && ly > b.minY && ly < b.maxY && lz > b.minZ && lz < b.maxZ)) {
                    continue;
                }
                float[] depth = {(float) (b.maxY - ly), (float) (lx - b.minX), (float) (b.maxX - lx),
                        (float) (lz - b.minZ), (float) (b.maxZ - lz), (float) (ly - b.minY)};
                float[][] dir = {{0, 1, 0}, {-1, 0, 0}, {1, 0, 0}, {0, 0, -1}, {0, 0, 1}, {0, -1, 0}};
                // 浅い向きから試して、押し出した先がまたブロックの中なら（床のつなぎ目など）次の向きにする
                Integer[] order = {0, 1, 2, 3, 4, 5};
                java.util.Arrays.sort(order, (a, c) -> Float.compare(depth[a], depth[c]));
                for (int k : order) {
                    float e = depth[k] + 0.002f;
                    if (!inside(p.x + dir[k][0] * e, p.y + dir[k][1] * e, p.z + dir[k][2] * e)) {
                        out.set(dir[k][0], dir[k][1], dir[k][2]);
                        return depth[k];
                    }
                }
                out.set(0, 1, 0);
                return depth[0];
            }
            return 0;
        }
    }

    private static final class Die {
        final Shape shape;
        final int kind, value, face, body;
        final float size, scale, radius, invI;
        int delay;
        // 先に動かす間の状態
        final Vector3f pos = new Vector3f(), vel = new Vector3f(), omega = new Vector3f();
        final Quaternionf rot = new Quaternionf();
        boolean resting, touched;
        int still;
        final List<float[]> frames = new ArrayList<>();
        /** 形の対称な回し方（出た目の面を上に向けるため）。描くときに rot のあとにかける。 */
        final Quaternionf sym = new Quaternionf();
        /** 100面: 上を向いた数字の場所 */
        int topLabel;
        // 再生
        int frame, state, stateTicks;

        Die(Shape shape, int kind, int value, int face, float size, Vec3 start, Vec3 vel, int body, int delay) {
            this.shape = shape;
            this.kind = kind;
            this.value = value;
            this.face = face;
            this.size = size;
            this.scale = size * 0.5f;
            this.radius = scale * shape.collision;
            this.invI = 1f / (0.3f * scale * scale);
            this.body = body;
            this.delay = delay;
            pos.set((float) start.x, (float) start.y, (float) start.z);
            this.vel.set((float) vel.x, (float) vel.y, (float) vel.z);
            rot.rotateXYZ(RANDOM.nextFloat() * 6.28f, RANDOM.nextFloat() * 6.28f, RANDOM.nextFloat() * 6.28f);
            omega.set(RANDOM.nextFloat() - 0.5f, RANDOM.nextFloat() - 0.5f, RANDOM.nextFloat() - 0.5f).normalize()
                    .mul(0.3f + RANDOM.nextFloat() * 0.3f);
            record();
        }

        private void record() {
            frames.add(new float[]{pos.x, pos.y, pos.z, rot.x, rot.y, rot.z, rot.w});
        }

        /** 少しだけ進める（dt は tick 単位）。 */
        void step(Collider collider, float dt) {
            vel.y -= GRAVITY * dt;
            pos.add(new Vector3f(vel).mul(dt));
            float w = omega.length();
            if (w > 1e-6f) {
                new Quaternionf().rotateAxis(w * dt, omega.x / w, omega.y / w, omega.z / w).mul(rot, rot);
                rot.normalize();
            }
            Vector3f corr = new Vector3f(), n = new Vector3f(), r = new Vector3f(), p = new Vector3f();
            boolean contact = false;
            for (Vector3f v : shape.verts) {
                v.rotate(rot, r).mul(scale);
                if (r.y > scale * 0.6f) {
                    continue; // 上の方の角は当たらない
                }
                p.set(pos).add(r);
                float depth = collider.contact(p, n);
                if (depth <= 0) {
                    continue;
                }
                contact = true;
                resolve(r, n);
                corr.x = n.x > 0 ? Math.max(corr.x, n.x * depth) : n.x < 0 ? Math.min(corr.x, n.x * depth) : corr.x;
                corr.y = n.y > 0 ? Math.max(corr.y, n.y * depth) : n.y < 0 ? Math.min(corr.y, n.y * depth) : corr.y;
                corr.z = n.z > 0 ? Math.max(corr.z, n.z * depth) : n.z < 0 ? Math.min(corr.z, n.z * depth) : corr.z;
            }
            pos.add(corr);
            if (contact) {
                touched = true;
                omega.mul(shape.sphere ? 0.97f : 0.992f);
                vel.mul(0.998f);
            } else {
                omega.mul(0.999f);
            }
        }

        /** 角 r（中心から）が面 n にぶつかったときの、はね返りとこすれ。 */
        private void resolve(Vector3f r, Vector3f n) {
            Vector3f vr = new Vector3f(omega).cross(r).add(vel);
            float vn = vr.dot(n);
            if (vn >= 0) {
                return;
            }
            float e = vn < -0.06f ? 0.3f : 0f;
            Vector3f rn = new Vector3f(r).cross(n);
            float j = -(1 + e) * vn / (1 + invI * rn.lengthSquared());
            applyImpulse(r, new Vector3f(n).mul(j));
            // こすれ（摩擦）
            vr = new Vector3f(omega).cross(r).add(vel);
            Vector3f vt = new Vector3f(vr).sub(new Vector3f(n).mul(vr.dot(n)));
            float speed = vt.length();
            if (speed > 1e-6f) {
                Vector3f t = vt.div(speed);
                Vector3f rt = new Vector3f(r).cross(t);
                float jt = speed / (1 + invI * rt.lengthSquared());
                jt = Math.min(jt, FRICTION * j);
                applyImpulse(r, t.mul(-jt));
            }
        }

        private void applyImpulse(Vector3f r, Vector3f impulse) {
            vel.add(impulse);
            omega.add(new Vector3f(r).cross(impulse).mul(invI));
        }

        void endTick() {
            record();
            boolean slow = vel.length() < 0.006f && omega.length() < 0.025f;
            still = touched && slow ? still + 1 : 0;
            touched = false;
            if (still >= 4) {
                resting = true;
            }
            if (pos.y < -2000) {
                resting = true;
            }
        }

        /** 止まったあと: 下の面を床にぴったり付けて、出た目が上を向くように形の回し方を選ぶ。 */
        void finish() {
            // いちばん下を向いている面を、真下に向ける
            int down = 0;
            float best = Float.MAX_VALUE;
            for (int f = 0; f < shape.normals.length; f++) {
                float y = shape.normals[f].rotate(rot, new Vector3f()).y;
                if (y < best) {
                    best = y;
                    down = f;
                }
            }
            float lowest = lowestY(rot);
            Quaternionf target = new Quaternionf().rotationTo(shape.normals[down].rotate(rot, new Vector3f()), new Vector3f(0, -1, 0))
                    .mul(rot).normalize();
            float targetY = pos.y + lowest - lowestY(target);
            Quaternionf from = new Quaternionf(rot);
            float fromY = pos.y;
            float angle = 2f * (float) Math.acos(Math.min(1f, Math.abs(from.dot(target))));
            int steps = angle < 0.03f ? 1 : SETTLE_TICKS;
            for (int i = 1; i <= steps; i++) {
                float t = i / (float) steps;
                float s = t * t * (3 - 2 * t);
                from.slerp(target, s, rot);
                pos.y = fromY + (targetY - fromY) * s;
                if (steps > 1) {
                    record();
                }
            }
            rot.set(target);
            pos.y = targetY;
            if (steps == 1) {
                frames.set(frames.size() - 1, new float[]{pos.x, pos.y, pos.z, rot.x, rot.y, rot.z, rot.w});
            }
            // 上を向いた「結果の向き」
            int top = 0;
            best = -Float.MAX_VALUE;
            for (int i = 0; i < shape.dirs.length; i++) {
                float y = shape.dirs[i].rotate(rot, new Vector3f()).y;
                if (y > best) {
                    best = y;
                    top = i;
                }
            }
            if (shape.sphere) {
                topLabel = top;
            } else {
                Quaternionf s = shape.symmetryTo(face, top);
                if (s != null) {
                    sym.set(s);
                }
            }
        }

        private float lowestY(Quaternionf q) {
            float min = Float.MAX_VALUE;
            Vector3f r = new Vector3f();
            for (Vector3f v : shape.verts) {
                min = Math.min(min, v.rotate(q, r).y * scale);
            }
            return min;
        }

        boolean visible() {
            return delay <= 0;
        }

        /** false なら消す。 */
        boolean tick() {
            if (delay > 0) {
                delay--;
                return true;
            }
            if (frame < frames.size() - 1) {
                frame++;
                return true;
            }
            stateTicks++;
            if (state == 0 && stateTicks >= REST_TICKS) {
                state = 1;
                stateTicks = 0;
            } else if (state == 1 && stateTicks >= FADE_TICKS) {
                return false;
            }
            return true;
        }

        boolean resting() {
            return frame >= frames.size() - 1;
        }

        float fade(float pt) {
            if (state == 1) {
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
            float[] b = d.frames.get(d.frame);
            float[] a = d.resting() || d.frame == 0 ? b : d.frames.get(d.frame - 1);
            float t = d.resting() ? 1f : pt;
            double x = a[0] + (b[0] - a[0]) * t, y = a[1] + (b[1] - a[1]) * t, z = a[2] + (b[2] - a[2]) * t;
            Quaternionf q = new Quaternionf(a[3], a[4], a[5], a[6]).slerp(new Quaternionf(b[3], b[4], b[5], b[6]), t).mul(d.sym);
            float fade = d.fade(pt);
            float scale = d.scale * fade;
            if (scale <= 0.001f) {
                continue;
            }
            poseStack.pushPose();
            poseStack.translate(x - cam.x, y - cam.y, z - cam.z);
            mulPose(poseStack, q);
            poseStack.scale(scale, scale, scale);
//#if MC>=11903
            drawBody(poseStack, buffers.getBuffer(RenderType.debugQuads()), d, q);
//#else
            drawBody(poseStack, buffers.getBuffer(RenderType.lightning()), d, q);
//#endif
            drawNumbers(poseStack, buffers, font, d);
            poseStack.popPose();
            if (d.resting()) {
                drawLabel(poseStack, buffers, font, camera, d, x - cam.x, y - cam.y + (d.scale + 0.12) * fade, z - cam.z);
            }
        }
        buffers.endBatch();
    }

    private static void drawBody(PoseStack poseStack, VertexConsumer vc, Die d, Quaternionf q) {
        var m = poseStack.last().pose();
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
//#if MC>=12100
                vc.addVertex(m, a.x, a.y, a.z).setColor(r, g, b, 255);
                vc.addVertex(m, p1.x, p1.y, p1.z).setColor(r, g, b, 255);
                vc.addVertex(m, p2.x, p2.y, p2.z).setColor(r, g, b, 255);
                vc.addVertex(m, p2.x, p2.y, p2.z).setColor(r, g, b, 255);
//#else
                vc.vertex(m, a.x, a.y, a.z).color(r, g, b, 255).endVertex();
                vc.vertex(m, p1.x, p1.y, p1.z).color(r, g, b, 255).endVertex();
                vc.vertex(m, p2.x, p2.y, p2.z).color(r, g, b, 255).endVertex();
                vc.vertex(m, p2.x, p2.y, p2.z).color(r, g, b, 255).endVertex();
//#endif
            }
        }
    }

    /** 面の上（中心 c、向き n、上の向き up）に文字を書く。 */
    private static void drawText(PoseStack poseStack, MultiBufferSource buffers, Font font, String label, Vector3f c, Vector3f n, Vector3f up,
                                 float fs, int color) {
        int w = font.width(label);
        Vector3f right = new Vector3f(up).cross(n);
        poseStack.pushPose();
        poseStack.translate(c.x + n.x * 0.004f, c.y + n.y * 0.004f, c.z + n.z * 0.004f);
        mulPose(poseStack, Quaternionf.fromBasis(right, up, n));
        poseStack.scale(fs, -fs, fs);
        // 文字の見える部分（右の1ドットのすきまを除く）が、ちょうどまん中に来るように置く
//#if MC>=11904
        font.drawInBatch(label, -(w - 1) / 2f, -3.5f, color, false, poseStack.last().pose(), buffers,
                Font.DisplayMode.POLYGON_OFFSET, 0, 0xF000F0);
//#else
        font.drawInBatch(label, -(w - 1) / 2f, -3.5f, color, false, poseStack.last().pose(), buffers,
                false, 0, 0xF000F0);
//#endif
        poseStack.popPose();
    }

    private static void drawNumbers(PoseStack poseStack, MultiBufferSource buffers, Font font, Die d) {
        Shape s = d.shape;
        boolean dark = ((d.body >> 16 & 0xFF) + (d.body >> 8 & 0xFF) + (d.body & 0xFF)) < 300;
        int color = dark ? 0xFFF2F2F2 : 0xFF1E1E1E;
        if (s.sphere) {
            // 100面: 1〜100 を全部書く。上を向いた場所が出た目になるように番号をずらす
            for (int i = 0; i < s.dirs.length; i++) {
                int v = Math.floorMod(i - d.topLabel + d.value - 1, 100) + 1;
                drawText(poseStack, buffers, font, mark(String.valueOf(v)), s.labelPos[i], s.labelNormal[i], s.labelUp[i],
                        v == 100 ? 0.019f : 0.026f, color);
            }
            return;
        }
        if (s.vertexValues != null) {
            // 4面: 面ごとに、3つの角の近くにその角の数字を書く（上にとがった角の数字が出た目）
            for (int f = 0; f < s.faces.length; f++) {
                Vector3f c = s.centers[f], n = s.normals[f];
                float fs = s.inradius[f] * 0.5f / 7f;
                for (int k : s.faces[f]) {
                    Vector3f toward = new Vector3f(s.verts[k]).sub(c);
                    Vector3f at = new Vector3f(c).add(new Vector3f(toward).mul(0.5f));
                    Vector3f up = toward.normalize();
                    drawText(poseStack, buffers, font, String.valueOf(s.vertexValues[k]), at, n, up, fs, color);
                }
            }
            return;
        }
        for (int f = 0; f < s.faces.length; f++) {
            String label = s.label(f, d.kind);
            float[] fit = s.fit(f, font.width(label));
            Vector3f at = new Vector3f(s.ups[f]).mul(fit[1]).add(s.centers[f]);
            drawText(poseStack, buffers, font, label, at, s.normals[f], s.ups[f], fit[0], color);
        }
    }

    /** 逆さにすると別の数字に見えるもの（6 と 9 など）に点を付ける。 */
    private static String mark(String text) {
        StringBuilder flipped = new StringBuilder();
        for (int i = text.length() - 1; i >= 0; i--) {
            char c = text.charAt(i);
            switch (c) {
                case '0', '1', '8' -> flipped.append(c);
                case '6' -> flipped.append('9');
                case '9' -> flipped.append('6');
                default -> {
                    return text;
                }
            }
        }
        String f = flipped.toString();
        if (f.equals(text) || f.startsWith("0")) {
            return text;
        }
        int v = Integer.parseInt(f);
        return v >= 1 && v <= 100 ? text + "." : text;
    }

    /** 自前の回転を、その版の PoseStack にかける。 */
    private static void mulPose(PoseStack poseStack, Quaternionf q) {
//#if MC>=11903
        poseStack.mulPose(new org.joml.Quaternionf(q.x, q.y, q.z, q.w));
//#else
        poseStack.mulPose(new com.mojang.math.Quaternion(q.x, q.y, q.z, q.w));
//#endif
    }

    /** 止まったダイスの上に、出た目を大きく出す（どこから見ても読めるように、こちらを向ける）。 */
    private static void drawLabel(PoseStack poseStack, MultiBufferSource buffers, Font font, Camera camera, Die d, double x, double y, double z) {
        // 箱と数字を同じ奥行きに描くと、数字が箱に隠れることがある。箱を先に描いて、数字は少し手前に描く
        String label = d.shape.valueText(d.kind, d.value);
        drawLabelLayer(poseStack, buffers, font, camera, d, x, y, z, label, 0x08FFD84A, 0x60000000);
        double near = 0.98;
        drawLabelLayer(poseStack, buffers, font, camera, d, x * near, y * near, z * near, label, 0xFFFFD84A, 0);
    }

    private static void drawLabelLayer(PoseStack poseStack, MultiBufferSource buffers, Font font, Camera camera, Die d,
                                       double x, double y, double z, String label, int color, int background) {
        poseStack.pushPose();
        poseStack.translate(x, y, z);
        poseStack.mulPose(camera.rotation());
        float s = 0.025f * Math.max(0.8f, d.size * 1.4f) * d.fade(0);
        poseStack.scale(s, -s, s);
        int w = font.width(label);
//#if MC>=11904
        font.drawInBatch(label, -w / 2f, -9f, color, false, poseStack.last().pose(), buffers,
                Font.DisplayMode.NORMAL, background, 0xF000F0);
//#else
        font.drawInBatch(label, -w / 2f, -9f, color, false, poseStack.last().pose(), buffers,
                false, background, 0xF000F0);
//#endif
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
        /** 出た目を読む向き（ふつうは面の向き。4面は角の向き、100面は数字の場所） */
        Vector3f[] dirs;
        /** 4面: 角ごとの数字 */
        int[] vertexValues;
        /** 100面: 数字の場所・面の向き・上の向き */
        Vector3f[] labelPos, labelNormal, labelUp;
        private List<Quaternionf> symmetries;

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
            this.dirs = new Vector3f[n];
            for (int f = 0; f < n; f++) {
                dirs[f] = new Vector3f(normals[f]);
            }
        }

        private final java.util.Map<Integer, float[]> fits = new java.util.HashMap<>();

        /**
         * 面 f に、幅 w ドットの数字を書くときの {文字の大きさ, 上下にずらす量}。
         * 文字の四角が面からはみ出さない（ふちから少し離れる）いちばん大きな大きさを、上下の位置も変えながら探す。
         */
        float[] fit(int f, int w) {
            int key = f * 128 + Math.min(w, 127);
            float[] got = fits.get(key);
            if (got != null) {
                return got;
            }
            Vector3f c = centers[f], up = ups[f], right = new Vector3f(up).cross(normals[f]);
            int[] poly = faces[f];
            float[][] p = new float[poly.length][2];
            for (int i = 0; i < poly.length; i++) {
                Vector3f d = new Vector3f(verts[poly[i]]).sub(c);
                p[i][0] = d.dot(right);
                p[i][1] = d.dot(up);
            }
            float a = Math.max(1, w - 1) / 2f, b = 3.5f;
            float best = 0, bestShift = 0;
            for (int step = -25; step <= 25; step++) {
                float shift = step * inradius[f] * 0.02f;
                float max = Float.MAX_VALUE;
                for (int i = 0; i < p.length; i++) {
                    float[] p0 = p[i], p1 = p[(i + 1) % p.length];
                    float ex = p1[0] - p0[0], ey = p1[1] - p0[1];
                    float len = (float) Math.sqrt(ex * ex + ey * ey);
                    float mx = -ey / len, my = ex / len;
                    if (mx * -p0[0] + my * -p0[1] < 0) {
                        mx = -mx;
                        my = -my;
                    }
                    float k = mx * (0 - p0[0]) + my * (shift - p0[1]);
                    if (k <= 0) {
                        max = 0;
                        break;
                    }
                    for (int sx = -1; sx <= 1; sx += 2) {
                        for (int sy = -1; sy <= 1; sy += 2) {
                            float dot = mx * sx * a + my * sy * b;
                            if (dot < 0) {
                                max = Math.min(max, k * 0.86f / -dot);
                            }
                        }
                    }
                }
                // ほぼ同じ大きさなら、まん中に近い方
                if (max > best * 1.01f || (max >= best * 0.99f && Math.abs(shift) < Math.abs(bestShift))) {
                    best = Math.max(best, max);
                    bestShift = shift;
                }
            }
            best = Math.min(best, inradius[f] * 1.3f / 7f);
            got = new float[]{best, bestShift};
            fits.put(key, got);
            return got;
        }

        /** 形を変えない回し方を全部（頂点が頂点に重なる回転）。 */
        private List<Quaternionf> symmetries() {
            if (symmetries != null) {
                return symmetries;
            }
            List<Quaternionf> list = new ArrayList<>();
            Vector3f v0 = verts[0], v1 = null;
            float bestD = Float.MAX_VALUE;
            for (Vector3f v : verts) {
                float dd = v.distance(v0);
                if (dd > 1e-3f && new Vector3f(v).cross(v0).length() > 1e-3f && dd < bestD) {
                    bestD = dd;
                    v1 = v;
                }
            }
            Quaternionf a = frame(v0, v1);
            Quaternionf aInv = new Quaternionf(-a.x, -a.y, -a.z, a.w);
            for (Vector3f u0 : verts) {
                if (Math.abs(u0.length() - v0.length()) > 1e-3f) {
                    continue;
                }
                for (Vector3f u1 : verts) {
                    if (Math.abs(u1.length() - v1.length()) > 1e-3f || Math.abs(u0.distance(u1) - bestD) > 1e-3f
                            || new Vector3f(u1).cross(u0).length() < 1e-3f) {
                        continue;
                    }
                    Quaternionf q = frame(u0, u1).mul(aInv, new Quaternionf()).normalize();
                    boolean ok = true;
                    for (Vector3f v : verts) {
                        Vector3f m = v.rotate(q, new Vector3f());
                        boolean found = false;
                        for (Vector3f w : verts) {
                            if (m.distanceSquared(w) < 1e-5f) {
                                found = true;
                                break;
                            }
                        }
                        if (!found) {
                            ok = false;
                            break;
                        }
                    }
                    if (ok) {
                        list.add(q);
                    }
                }
            }
            return symmetries = list;
        }

        /** 結果の向き from を、結果の向き to に重ねる形の回し方（なければ null）。 */
        Quaternionf symmetryTo(int from, int to) {
            for (Quaternionf q : symmetries()) {
                if (dirs[from].rotate(q, new Vector3f()).dot(dirs[to]) > 0.999f) {
                    return q;
                }
            }
            return null;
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
            if (vertexValues != null) {
                for (int i = 0; i < vertexValues.length; i++) {
                    if (vertexValues[i] == value) {
                        return i;
                    }
                }
                return -1;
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
        String label(int f, int kind) {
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
            Shape s = new Shape(v, f, new int[]{4, 3, 2, 1}, 0.55f, false);
            s.vertexValues = new int[]{1, 2, 3, 4};
            s.dirs = new Vector3f[4];
            for (int i = 0; i < 4; i++) {
                s.dirs[i] = new Vector3f(s.verts[i]).normalize();
            }
            return s;
        }

        private static Shape cube() {
            Vector3f[] v = new Vector3f[8];
            for (int i = 0; i < 8; i++) {
                v[i] = new Vector3f((i & 1) == 0 ? -1 : 1, (i & 2) == 0 ? -1 : 1, (i & 4) == 0 ? -1 : 1);
            }
            int[][] f = {{1, 3, 5, 7}, {0, 2, 4, 6}, {2, 3, 6, 7}, {0, 1, 4, 5}, {4, 5, 6, 7}, {0, 1, 2, 3}};
            Shape s = new Shape(v, f, new int[]{1, 6, 2, 5, 3, 4}, 0.6f, false); // 向かい合う面の和は 7
            // 6面の数字は角ではなく辺の方を上にする（斜めにならないように）
            for (int i = 0; i < s.faces.length; i++) {
                int[] poly = s.faces[i];
                Vector3f up = new Vector3f(s.verts[poly[0]]).add(s.verts[poly[1]]).mul(0.5f).sub(s.centers[i]);
                up.sub(new Vector3f(s.normals[i]).mul(up.dot(s.normals[i]))).normalize();
                s.ups[i] = up;
            }
            return s;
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

        /** 100面: 球に近い形（20面を2回分けて膨らませた 320 面）。1〜100 の数字を全体にちらして書く。 */
        private static Shape sphere() {
            List<Vector3f> verts = new ArrayList<>();
            for (Vector3f v : icosaVerts()) {
                verts.add(new Vector3f(v).normalize());
            }
            List<int[]> faces = new ArrayList<>(java.util.Arrays.asList(ICOSA_FACES));
            for (int round = 0; round < 2; round++) {
                List<int[]> next = new ArrayList<>();
                java.util.Map<Long, Integer> mid = new java.util.HashMap<>();
                for (int[] t : faces) {
                    int a = midpoint(verts, mid, t[0], t[1]), b = midpoint(verts, mid, t[1], t[2]), c = midpoint(verts, mid, t[2], t[0]);
                    next.add(new int[]{t[0], a, c});
                    next.add(new int[]{t[1], b, a});
                    next.add(new int[]{t[2], c, b});
                    next.add(new int[]{a, b, c});
                }
                faces = next;
            }
            int[][] f = faces.toArray(new int[0][]);
            Shape s = new Shape(verts.toArray(new Vector3f[0]), f, new int[f.length], 0.92f, true);
            // 数字の場所: 球の上に、ほぼ等しい間隔で 100 か所
            int count = 100;
            s.dirs = new Vector3f[count];
            s.labelPos = new Vector3f[count];
            s.labelNormal = new Vector3f[count];
            s.labelUp = new Vector3f[count];
            double golden = Math.PI * (3 - Math.sqrt(5));
            for (int i = 0; i < count; i++) {
                double y = 1 - (i + 0.5) * 2.0 / count, r = Math.sqrt(1 - y * y), th = golden * i;
                Vector3f d = new Vector3f((float) (Math.cos(th) * r), (float) y, (float) (Math.sin(th) * r));
                s.dirs[i] = d;
                int best = 0;
                float bd = -2;
                for (int k = 0; k < s.normals.length; k++) {
                    float dot = s.normals[k].dot(d);
                    if (dot > bd) {
                        bd = dot;
                        best = k;
                    }
                }
                Vector3f nn = s.normals[best];
                float t = nn.dot(s.centers[best]) / nn.dot(d);
                s.labelPos[i] = new Vector3f(d).mul(t);
                s.labelNormal[i] = new Vector3f(nn);
                Vector3f up = new Vector3f(0, 1, 0);
                if (Math.abs(nn.y) > 0.95f) {
                    up.set(1, 0, 0);
                }
                up.sub(new Vector3f(nn).mul(up.dot(nn))).normalize();
                s.labelUp[i] = up;
            }
            return s;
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

    /** 2本のベクトルから作る、向きのそろった3本の軸（列）の回転。 */
    private static Quaternionf frame(Vector3f a, Vector3f b) {
        Vector3f e1 = new Vector3f(a).normalize();
        Vector3f e2 = new Vector3f(b).sub(new Vector3f(e1).mul(b.dot(e1))).normalize();
        Vector3f e3 = new Vector3f(e1).cross(e2);
        return Quaternionf.fromBasis(e1, e2, e3);
    }
}
