//#file-if XMAS
package com.eeeeeeruki.minecrafttweak.mixin.xmas;

import com.eeeeeeruki.minecrafttweak.core.ChristmasPeriod;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Mekanism の行事。日付が変わる時と起動時に決まる。
 * - クリスマス（チャットのあいさつと機械の音）を 12/24〜12/31 に（もとは 12/25 だけ）。
 * - 1/1〜1/3 は、お正月のあいさつ（もとは 1/1 だけ）と、クリスマスの機械の音。クリスマスのあいさつは出さない。
 */
@Pseudo
@Mixin(targets = "mekanism.common.base.holiday.Holiday", remap = false)
public abstract class XmasMekanismMixin {
    @Shadow(remap = false)
    private boolean isToday;

    @Inject(method = "updateIsToday", at = @At("RETURN"), cancellable = true, remap = false, require = 0)
    private void mt$christmas(CallbackInfoReturnable<Boolean> cir) {
        String name = getClass().getName();
        if (name.endsWith(".Christmas")) {
            if (ChristmasPeriod.active()) {
                isToday = true;
                cir.setReturnValue(true);
            } else if (ChristmasPeriod.newYear()) {
                // true を返すと音が差し替わる。isToday は false のままなので、あいさつは出ない
                cir.setReturnValue(true);
            }
        } else if (name.endsWith(".NewYear") && ChristmasPeriod.newYear()) {
            isToday = true;
            cir.setReturnValue(true);
        }
    }
}
