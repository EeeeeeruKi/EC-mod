package com.eeeeeeruki.minecrafttweak.mixin.cooldown;

import com.eeeeeeruki.minecrafttweak.feature.tweaks.CustomCooldownFeature;
import net.minecraft.world.entity.ai.goal.RangedBowAttackGoal;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

/** カスタムクールダウン（敵）。弓を使う mob（スケルトンなど）が次に撃つまでの間隔に倍率をかける。 */
@Mixin(RangedBowAttackGoal.class)
public abstract class RangedBowAttackGoalMixin {
    @Shadow
    private int attackIntervalMin;

    @Redirect(method = "tick", at = @At(value = "FIELD", opcode = org.objectweb.asm.Opcodes.GETFIELD,
            target = "Lnet/minecraft/world/entity/ai/goal/RangedBowAttackGoal;attackIntervalMin:I"))
    private int minecrafttweak$interval(RangedBowAttackGoal goal) {
        return CustomCooldownFeature.scale(attackIntervalMin, CustomCooldownFeature.mobMultiplier());
    }
}
