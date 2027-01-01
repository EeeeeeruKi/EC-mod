//#file-if AUTOTPS
package com.eeeeeeruki.minecrafttweak.mixin.tps;

import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/** TPSの自動調整: 攻撃の溜めのティックを読み書きする。 */
@Mixin(LivingEntity.class)
public interface AutoTpsAttackAccessor {
    @Accessor("attackStrengthTicker")
    int minecrafttweak$getAttackTicks();

    @Accessor("attackStrengthTicker")
    void minecrafttweak$setAttackTicks(int ticks);
}
