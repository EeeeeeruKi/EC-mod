package com.eeeeeeruki.minecrafttweak.mixin.cooldown;

import net.minecraft.world.entity.ai.goal.RangedAttackGoal;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(RangedAttackGoal.class)
public interface RangedAttackGoalAccessor {
//#if MC>=260400
    // 26.4 から間隔は IntSupplier になった
    @Accessor("attackIntervalMin")
    java.util.function.IntSupplier minecrafttweak$getMin();
//#else
    @Accessor("attackIntervalMin")
    int minecrafttweak$getMin();
//#endif

//#if MC>=260400
    @Accessor("attackIntervalMax")
    java.util.function.IntSupplier minecrafttweak$getMax();
//#else
    @Accessor("attackIntervalMax")
    int minecrafttweak$getMax();
//#endif
}
