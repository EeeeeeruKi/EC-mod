//#file-if XMAS
package com.eeeeeeruki.minecrafttweak.mixin.xmas;

import com.eeeeeeruki.minecrafttweak.core.ChristmasPeriod;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Mekanism のクリスマス（チャットのあいさつと機械の音）を 12/24〜12/31 に（もとは 12/25 だけ）。日付が変わる時と起動時に決まる。 */
@Pseudo
@Mixin(targets = "mekanism.common.base.holiday.Holiday", remap = false)
public abstract class XmasMekanismMixin {
    @Shadow(remap = false)
    private boolean isToday;

    @Inject(method = "updateIsToday", at = @At("RETURN"), cancellable = true, remap = false, require = 0)
    private void mt$christmas(CallbackInfoReturnable<Boolean> cir) {
        if (getClass().getName().endsWith(".Christmas") && ChristmasPeriod.active()) {
            isToday = true;
            cir.setReturnValue(true);
        }
    }
}
