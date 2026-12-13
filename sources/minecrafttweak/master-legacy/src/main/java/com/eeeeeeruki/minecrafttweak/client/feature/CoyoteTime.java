package com.eeeeeeruki.minecrafttweak.client.feature;

import com.eeeeeeruki.minecrafttweak.feature.tweaks.CoyoteTimeFeature;
import net.minecraft.client.Minecraft;
import net.minecraft.client.entity.EntityPlayerSP;
import net.minecraft.init.MobEffects;
import net.minecraft.potion.PotionEffect;
import net.minecraft.util.math.MathHelper;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.fml.common.eventhandler.SubscribeEvent;
import net.minecraftforge.fml.common.gameevent.TickEvent;
import net.minecraftforge.fml.relauncher.Side;

/**
 * コヨーテタイム: 足場から歩いて落ちたあとも、少しのあいだジャンプできる（1.12.2 版）。
 * 自分でジャンプして離れたときは使わない。
 */
public final class CoyoteTime {
    private static int airTicks;
    private static boolean used;
    private static boolean registered;

    private CoyoteTime() {
    }

    public static void register() {
        if (registered) {
            return;
        }
        registered = true;
        MinecraftForge.EVENT_BUS.register(new Handler());
    }

    public static final class Handler {
        @SubscribeEvent
        public void onTick(TickEvent.PlayerTickEvent event) {
            if (event.side != Side.CLIENT || !(event.player instanceof EntityPlayerSP)) {
                return;
            }
            EntityPlayerSP player = (EntityPlayerSP) event.player;
            if (event.phase == TickEvent.Phase.START) {
                onTickPre(player);
            } else {
                onTickPost(player);
            }
        }
    }

    private static boolean enabled() {
        return CoyoteTimeFeature.INSTANCE != null && CoyoteTimeFeature.INSTANCE.isEnabled();
    }

    private static void onTickPost(EntityPlayerSP player) {
        if (player.onGround) {
            airTicks = 0;
            used = false;
        } else {
            if (airTicks == 0 && player.motionY > 0) {
                used = true; // 自分でジャンプして離れた
            }
            airTicks++;
        }
    }

    private static void onTickPre(EntityPlayerSP player) {
        if (!enabled()) {
            return;
        }
        Minecraft mc = Minecraft.getMinecraft();
        if (used || player.onGround || airTicks == 0 || airTicks > CoyoteTimeFeature.INSTANCE.currentTicks()) {
            return;
        }
        if (!mc.gameSettings.keyBindJump.isKeyDown() || mc.currentScreen != null) {
            return;
        }
        if (player.capabilities.isFlying || player.isElytraFlying() || player.isRiding() || player.isOnLadder()
                || player.isInWater() || player.isInLava() || player.motionY > 0) {
            return;
        }
        used = true;
        double power = 0.42; // ふつうのジャンプの強さ
        PotionEffect jump = player.getActivePotionEffect(MobEffects.JUMP_BOOST);
        if (jump != null) {
            power += 0.1 * (jump.getAmplifier() + 1);
        }
        if (player.isSprinting()) {
            float rad = player.rotationYaw * ((float) Math.PI / 180F);
            player.motionX += -MathHelper.sin(rad) * 0.2;
            player.motionZ += MathHelper.cos(rad) * 0.2;
        }
        player.motionY = power;
        player.isAirBorne = true;
        player.fallDistance = 0;
    }
}
