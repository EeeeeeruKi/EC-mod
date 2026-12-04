package com.eeeeeeruki.minecrafttweak.mixin.cooldown;

import com.eeeeeeruki.minecrafttweak.feature.tweaks.CustomCooldownFeature;
import net.minecraft.world.entity.ai.goal.RangedAttackGoal;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

/** カスタムクールダウン（敵）。遠距離攻撃（スノーゴーレム・ウィッチ・ウィザーなど）の間隔に倍率をかける。 */
@Mixin(RangedAttackGoal.class)
public abstract class RangedAttackGoalMixin {
    @Redirect(method = "tick", at = @At(value = "FIELD", opcode = org.objectweb.asm.Opcodes.GETFIELD,
            target = "Lnet/minecraft/world/entity/ai/goal/RangedAttackGoal;attackIntervalMin:I"))
    private int minecrafttweak$min(RangedAttackGoal goal) {
        return CustomCooldownFeature.scale(((RangedAttackGoalAccessor) goal).minecrafttweak$getMin(), CustomCooldownFeature.mobMultiplier());
    }

    @Redirect(method = "tick", at = @At(value = "FIELD", opcode = org.objectweb.asm.Opcodes.GETFIELD,
            target = "Lnet/minecraft/world/entity/ai/goal/RangedAttackGoal;attackIntervalMax:I"))
    private int minecrafttweak$max(RangedAttackGoal goal) {
        return CustomCooldownFeature.scale(((RangedAttackGoalAccessor) goal).minecrafttweak$getMax(), CustomCooldownFeature.mobMultiplier());
    }
}
