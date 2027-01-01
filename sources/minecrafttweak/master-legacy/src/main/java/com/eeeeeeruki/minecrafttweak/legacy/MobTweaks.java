package com.eeeeeeruki.minecrafttweak.legacy;

import com.eeeeeeruki.minecrafttweak.feature.world.ArrowPickupFeature;
import com.eeeeeeruki.minecrafttweak.feature.world.DyingHitboxFeature;
import net.minecraft.entity.Entity;
import net.minecraft.entity.EntityLiving;
import net.minecraft.entity.monster.AbstractSkeleton;
import net.minecraft.entity.projectile.EntityArrow;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.entity.EntityJoinWorldEvent;
import net.minecraftforge.event.entity.living.LivingEvent;
import net.minecraftforge.fml.common.eventhandler.SubscribeEvent;

import java.util.Collections;
import java.util.Map;
import java.util.WeakHashMap;

/**
 * 倒れたモブの当たり判定をなくすのと、スケルトンの矢を拾えるようにするのを、イベントでやる（1.12.2 版）。
 * 当たり判定は、モブの幅と高さを0にしてなくす。足元の点だけが残るので、地面には乗ったままで、
 * 畑（大きさを見て荒らすか決める）も荒らさない。生き返ったら、もとの大きさに戻す。
 */
public final class MobTweaks {
    /** 大きさを0にしたモブ → もとの幅と高さ。クライアントとサーバーの両方のスレッドから使う。 */
    private static final Map<Entity, float[]> SIZES = Collections.synchronizedMap(new WeakHashMap<>());
    private static boolean registered;

    private MobTweaks() {
    }

    public static void register() {
        if (!registered) {
            registered = true;
            MinecraftForge.EVENT_BUS.register(new Handler());
        }
    }

    public static final class Handler {
        @SubscribeEvent
        public void onUpdate(LivingEvent.LivingUpdateEvent event) {
            if (!(event.getEntityLiving() instanceof EntityLiving)) {
                return;
            }
            EntityLiving mob = (EntityLiving) event.getEntityLiving();
            boolean dying = mob.getHealth() <= 0.0F;
            if (!dying && SIZES.isEmpty()) {
                return;
            }
            float[] size = SIZES.get(mob);
            if (dying && size == null && DyingHitboxFeature.INSTANCE != null && DyingHitboxFeature.INSTANCE.isEnabled()) {
                SIZES.put(mob, new float[] {mob.width, mob.height});
                resize(mob, 0.0F, 0.0F);
            } else if (!dying && size != null) {
                SIZES.remove(mob);
                resize(mob, size[0], size[1]);
            }
        }

        private static void resize(EntityLiving mob, float width, float height) {
            mob.width = width;
            mob.height = height;
            mob.setPosition(mob.posX, mob.posY, mob.posZ); // 当たり判定の箱を作り直す
        }

        @SubscribeEvent
        public void onJoin(EntityJoinWorldEvent event) {
            if (event.getWorld().isRemote || !(event.getEntity() instanceof EntityArrow) || !ArrowPickupFeature.on()) {
                return;
            }
            EntityArrow arrow = (EntityArrow) event.getEntity();
            // 1.12.2 で効能付きの矢を撃つのは、ストレイだけ
            if (arrow.shootingEntity instanceof AbstractSkeleton && arrow.pickupStatus == EntityArrow.PickupStatus.DISALLOWED
                    && !(arrow.shootingEntity instanceof net.minecraft.entity.monster.EntityStray
                    && ArrowPickupFeature.banned("entity.minecraft.stray"))) {
                arrow.pickupStatus = EntityArrow.PickupStatus.ALLOWED;
            }
        }
    }
}
