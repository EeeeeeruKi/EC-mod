package com.eeeeeeruki.minecrafttweak.mixin.cooldown;

import com.eeeeeeruki.minecrafttweak.feature.tweaks.CustomCooldownFeature;
import net.minecraft.world.entity.ai.goal.MeleeAttackGoal;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** カスタムクールダウン（敵）。mob の近接攻撃の間隔に倍率をかける。 */
@Mixin(MeleeAttackGoal.class)
public abstract class MeleeAttackGoalMixin {
    @Shadow
    private int ticksUntilNextAttack;

    @Inject(method = "resetAttackCooldown", at = @At("TAIL"))
    private void minecrafttweak$scaleCooldown(CallbackInfo ci) {
        ticksUntilNextAttack = CustomCooldownFeature.scale(ticksUntilNextAttack, CustomCooldownFeature.mobMultiplier());
    }

    @Inject(method = "getAttackInterval", at = @At("RETURN"), cancellable = true)
    private void minecrafttweak$scaleInterval(CallbackInfoReturnable<Integer> cir) {
        double m = CustomCooldownFeature.mobMultiplier();
        if (m != 1.0) {
            cir.setReturnValue(CustomCooldownFeature.scale(cir.getReturnValue(), m));
        }
    }
}
