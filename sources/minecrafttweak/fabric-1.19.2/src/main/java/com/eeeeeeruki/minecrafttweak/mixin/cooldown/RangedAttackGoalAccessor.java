package com.eeeeeeruki.minecrafttweak.mixin.cooldown;

import net.minecraft.world.entity.ai.goal.RangedAttackGoal;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(RangedAttackGoal.class)
public interface RangedAttackGoalAccessor {
    @Accessor("attackIntervalMin")
    int minecrafttweak$getMin();

    @Accessor("attackIntervalMax")
    int minecrafttweak$getMax();
}
