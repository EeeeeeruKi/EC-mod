package com.eeeeeeruki.minecrafttweak.mixin.arrow;

import com.eeeeeeruki.minecrafttweak.feature.world.ArrowPickupFeature;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
//#if MC>=12111
import net.minecraft.world.entity.monster.skeleton.AbstractSkeleton;
import net.minecraft.world.entity.projectile.arrow.AbstractArrow;
//#else
import net.minecraft.world.entity.monster.AbstractSkeleton;
import net.minecraft.world.entity.projectile.AbstractArrow;
//#endif
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** スケルトンの仲間が撃った矢を、ワールドに出るときに「拾える」にする（矢と一緒に保存されるので、あとで入り直しても拾える）。 */
@Mixin(ServerLevel.class)
public abstract class ArrowSpawnMixin {
    @Inject(method = "addFreshEntity", at = @At("HEAD"))
    private void minecrafttweak$skeletonArrow(Entity entity, CallbackInfoReturnable<Boolean> cir) {
        if (entity instanceof AbstractArrow && ArrowPickupFeature.on()) {
            AbstractArrow arrow = (AbstractArrow) entity;
            if (arrow.pickup == AbstractArrow.Pickup.DISALLOWED && arrow.getOwner() instanceof AbstractSkeleton
                    && !ArrowPickupFeature.banned(arrow.getOwner().getType().getDescriptionId())) {
                arrow.pickup = AbstractArrow.Pickup.ALLOWED;
            }
        }
    }
}
