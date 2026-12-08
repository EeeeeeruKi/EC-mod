package com.eeeeeeruki.minecrafttweak.mixin.cooldown;

import com.eeeeeeruki.minecrafttweak.feature.tweaks.CustomCooldownFeature;
import net.minecraft.world.entity.ai.goal.RangedAttackGoal;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

/** カスタムクールダウン（敵）。遠距離攻撃（スノーゴーレム・ウィッチ・ウィザーなど）の間隔に倍率をかける。 */
@Mixin(RangedAttackGoal.class)
public abstract class RangedAttackGoalMixin {
    // 26.4 から間隔は IntSupplier になったので、倍率をかけた IntSupplier を返す
    @Redirect(method = "tick", at = @At(value = "FIELD", opcode = org.objectweb.asm.Opcodes.GETFIELD,
            target = "Lnet/minecraft/world/entity/ai/goal/RangedAttackGoal;attackIntervalMin:Ljava/util/function/IntSupplier;"))
    private java.util.function.IntSupplier minecrafttweak$min(RangedAttackGoal goal) {
        java.util.function.IntSupplier base = ((RangedAttackGoalAccessor) goal).minecrafttweak$getMin();
        return () -> CustomCooldownFeature.scale(base.getAsInt(), CustomCooldownFeature.mobMultiplier());
    }

    @Redirect(method = "tick", at = @At(value = "FIELD", opcode = org.objectweb.asm.Opcodes.GETFIELD,
            target = "Lnet/minecraft/world/entity/ai/goal/RangedAttackGoal;attackIntervalMax:Ljava/util/function/IntSupplier;"))
    private java.util.function.IntSupplier minecrafttweak$max(RangedAttackGoal goal) {
        java.util.function.IntSupplier base = ((RangedAttackGoalAccessor) goal).minecrafttweak$getMax();
        return () -> CustomCooldownFeature.scale(base.getAsInt(), CustomCooldownFeature.mobMultiplier());
    }
}
