package com.eeeeeeruki.minecrafttweak.mixin.cooldown;

import net.minecraft.world.entity.ai.goal.RangedAttackGoal;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(RangedAttackGoal.class)
public interface RangedAttackGoalAccessor {
    // 26.4 から間隔は IntSupplier になった
    @Accessor("attackIntervalMin")
    java.util.function.IntSupplier minecrafttweak$getMin();

    @Accessor("attackIntervalMax")
    java.util.function.IntSupplier minecrafttweak$getMax();
}
