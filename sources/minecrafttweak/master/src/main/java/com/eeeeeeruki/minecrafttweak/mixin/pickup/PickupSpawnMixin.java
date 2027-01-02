//#file-if PICKPRIO
package com.eeeeeeruki.minecrafttweak.mixin.pickup;

import com.eeeeeeruki.minecrafttweak.server.pickup.PickupPriority;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.item.ItemEntity;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;

@Mixin(ServerLevel.class)
public abstract class PickupSpawnMixin {
    @Inject(method = "addFreshEntity", at = @At("HEAD"))
    private void minecrafttweak$owner(Entity entity, CallbackInfoReturnable<Boolean> cir) {
        if (entity instanceof ItemEntity) {
            PickupPriority.spawned((ItemEntity) entity);
        }
    }
}
