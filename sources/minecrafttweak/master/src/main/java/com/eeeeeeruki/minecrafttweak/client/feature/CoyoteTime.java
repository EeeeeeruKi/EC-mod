package com.eeeeeeruki.minecrafttweak.client.feature;

import com.eeeeeeruki.minecrafttweak.feature.tweaks.CoyoteTimeFeature;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
//#if MC>=12005
import net.minecraft.world.entity.ai.attributes.Attributes;
//#endif
import net.minecraft.world.phys.Vec3;
//#if NEO21
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;
//#elif FORGELIKE
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.TickEvent;
//#else
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
//#endif

/**
 * コヨーテタイムの中身。
 * 地面から離れて何ティックたったかを数え、「歩いて落ちた（上に飛んでいない）」ときだけ、
 * 決めたティック数のうちにジャンプボタンが押されていればジャンプさせる。1回落ちるごとに1回だけ。
 */
public final class CoyoteTime {
    private static int airTicks;
    private static boolean used;

    private CoyoteTime() {
    }

    public static void register() {
//#if NEO21
        NeoForge.EVENT_BUS.addListener(CoyoteTime::onTickPre);
        NeoForge.EVENT_BUS.addListener(CoyoteTime::onTickPost);
//#elif FORGELIKE
        MinecraftForge.EVENT_BUS.addListener(CoyoteTime::onTick);
    }

    private static void onTick(TickEvent.PlayerTickEvent event) {
        if (event.side != net.minecraftforge.fml.LogicalSide.CLIENT) {
            return;
        }
        if (event.phase == TickEvent.Phase.START) {
            onTickPre(event);
        } else {
            onTickPost(event);
        }
//#else
        // プレイヤーの動きの前と後（Fabric にはプレイヤーのティックのイベントがないので、クライアントのティックの前後で見る）
        ClientTickEvents.START_CLIENT_TICK.register(mc -> onTickPre(mc.player));
        ClientTickEvents.END_CLIENT_TICK.register(mc -> onTickPost(mc.player));
//#endif
    }

    private static boolean enabled() {
        return CoyoteTimeFeature.INSTANCE != null && CoyoteTimeFeature.INSTANCE.isEnabled();
    }

//#if NEO21
    private static void onTickPost(PlayerTickEvent.Post event) {
        if (!(event.getEntity() instanceof LocalPlayer player)) {
//#elif FORGELIKE
    private static void onTickPost(TickEvent.PlayerTickEvent event) {
        if (!(event.player instanceof LocalPlayer player)) {
//#else
    private static void onTickPost(LocalPlayer player) {
        if (player == null) {
//#endif
            return;
        }
        if (player.onGround()) {
            airTicks = 0;
            used = false;
        } else {
            if (airTicks == 0 && player.getDeltaMovement().y > 0) {
                used = true; // 自分でジャンプして離れた
            }
            airTicks++;
        }
    }

//#if NEO21
    private static void onTickPre(PlayerTickEvent.Pre event) {
        if (!(event.getEntity() instanceof LocalPlayer player) || !enabled()) {
//#elif FORGELIKE
    private static void onTickPre(TickEvent.PlayerTickEvent event) {
        if (!(event.player instanceof LocalPlayer player) || !enabled()) {
//#else
    private static void onTickPre(LocalPlayer player) {
        if (player == null || !enabled()) {
//#endif
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        if (used || player.onGround() || airTicks == 0 || airTicks > CoyoteTimeFeature.INSTANCE.currentTicks()) {
            return;
        }
        if (!mc.options.keyJump.isDown() || mc.screen != null) {
            return;
        }
        if (player.getAbilities().flying || player.isFallFlying() || player.isPassenger() || player.onClimbable()
                || player.isInWater() || player.isInLava() || player.getDeltaMovement().y > 0) {
            return;
        }
        used = true;
//#if MC>=12005
        double power = player.getAttributeValue(Attributes.JUMP_STRENGTH);
//#else
        double power = 0.42; // 1.20.1 のふつうのジャンプの強さ
//#endif
        MobEffectInstance jump = player.getEffect(MobEffects.JUMP);
        if (jump != null) {
            power += 0.1 * (jump.getAmplifier() + 1);
        }
        Vec3 v = player.getDeltaMovement();
        double vx = v.x;
        double vz = v.z;
        if (player.isSprinting()) {
            float rad = player.getYRot() * Mth.DEG_TO_RAD;
            vx += -Mth.sin(rad) * 0.2;
            vz += Mth.cos(rad) * 0.2;
        }
        player.setDeltaMovement(vx, power, vz);
        player.hasImpulse = true;
        player.resetFallDistance();
    }
}
