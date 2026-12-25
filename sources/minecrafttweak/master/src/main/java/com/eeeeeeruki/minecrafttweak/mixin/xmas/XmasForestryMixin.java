//#file-if XMAS
package com.eeeeeeruki.minecrafttweak.mixin.xmas;

import com.eeeeeeruki.minecrafttweak.core.ChristmasPeriod;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Coerce;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Forestry の Merry Bee（12/21〜27）を 12/31 まで交配できるようにする。サーバー側の設定で決まる。 */
@Pseudo
@Mixin(targets = "forestry.core.engine.genetics.mutations.MutationConditionTimeLimited", remap = false)
public abstract class XmasForestryMixin {
    @Shadow(remap = false)
    public abstract int getStartMonth();

    @Shadow(remap = false)
    public abstract int getStartDay();

    @Shadow(remap = false)
    public abstract int getEndMonth();

    @Shadow(remap = false)
    public abstract int getEndDay();

    @Inject(method = "modifyChance", at = @At("HEAD"), cancellable = true, remap = false, require = 0)
    private void mt$christmas(Level level, BlockPos pos, @Coerce Object mutation, @Coerce Object genome0,
                              @Coerce Object genome1, @Coerce Object climate, float chance,
                              CallbackInfoReturnable<Float> cir) {
        if (getStartMonth() == 12 && getStartDay() == 21 && getEndMonth() == 12 && getEndDay() == 27
                && ChristmasPeriod.active()) {
            cir.setReturnValue(chance);
        }
    }
}
