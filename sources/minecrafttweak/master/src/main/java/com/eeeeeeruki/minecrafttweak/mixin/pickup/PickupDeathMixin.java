//#file-if PICKPRIO
package com.eeeeeeruki.minecrafttweak.mixin.pickup;

import com.eeeeeeruki.minecrafttweak.server.pickup.PickupPriority;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;

/** 死んだ時の落とし物: プレイヤーは本人、モブは倒したプレイヤー。 */
@Mixin({LivingEntity.class, ServerPlayer.class})
public abstract class PickupDeathMixin {
    @Inject(method = "die", at = @At("HEAD"))
    private void minecrafttweak$begin(DamageSource source, CallbackInfo ci) {
        LivingEntity self = (LivingEntity) (Object) this;
        if (self.level().isClientSide()) {
            return;
        }
        Entity killer = source.getEntity() instanceof ServerPlayer ? source.getEntity() : self.getKillCredit();
        PickupPriority.push(self instanceof ServerPlayer ? self.getUUID()
                : killer instanceof ServerPlayer ? killer.getUUID() : null);
    }

    @Inject(method = "die", at = @At("RETURN"))
    private void minecrafttweak$end(DamageSource source, CallbackInfo ci) {
        if (!((LivingEntity) (Object) this).level().isClientSide()) {
            PickupPriority.pop();
        }
    }
}
