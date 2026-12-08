package com.eeeeeeruki.minecrafttweak.mixin.cooldown;

import com.eeeeeeruki.minecrafttweak.feature.tweaks.CustomCooldownFeature;
import net.minecraft.world.entity.ai.goal.RangedAttackGoal;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

/** カスタムクールダウン（敵）。遠距離攻撃（スノーゴーレム・ウィッチ・ウィザーなど）の間隔に倍率をかける。 */
@Mixin(RangedAttackGoal.class)
public abstract class RangedAttackGoalMixin {
//#if MC>=260400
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
//#else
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
//#endif
}
