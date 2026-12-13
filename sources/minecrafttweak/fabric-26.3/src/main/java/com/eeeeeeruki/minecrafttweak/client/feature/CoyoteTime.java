package com.eeeeeeruki.minecrafttweak.client.feature;

import com.eeeeeeruki.minecrafttweak.feature.tweaks.CoyoteTimeFeature;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.phys.Vec3;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;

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
        // プレイヤーの動きの前と後（Fabric にはプレイヤーのティックのイベントがないので、クライアントのティックの前後で見る）
        ClientTickEvents.START_CLIENT_TICK.register(mc -> onTickPre(mc.player));
        ClientTickEvents.END_CLIENT_TICK.register(mc -> onTickPost(mc.player));
    }

    private static boolean enabled() {
        return CoyoteTimeFeature.INSTANCE != null && CoyoteTimeFeature.INSTANCE.isEnabled();
    }

    private static void onTickPost(LocalPlayer player) {
        if (player == null) {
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

    private static void onTickPre(LocalPlayer player) {
        if (player == null || !enabled()) {
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        if (used || player.onGround() || airTicks == 0 || airTicks > CoyoteTimeFeature.INSTANCE.currentTicks()) {
            return;
        }
        if (!mc.options.keyJump.isDown() || mc.gui.screen() != null) {
            return;
        }
        if (player.getAbilities().flying || player.isFallFlying() || player.isPassenger() || player.onClimbable()
                || player.isInWater() || player.isInLava() || player.getDeltaMovement().y > 0) {
            return;
        }
        used = true;
        double power = player.getAttributeValue(Attributes.JUMP_STRENGTH);
        MobEffectInstance jump = player.getEffect(MobEffects.JUMP_BOOST);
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
        player.needsSync = true;
        player.resetFallDistance();
    }
}
