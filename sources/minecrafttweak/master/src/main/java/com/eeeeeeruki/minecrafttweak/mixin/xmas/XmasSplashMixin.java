//#file-if XMAS
package com.eeeeeeruki.minecrafttweak.mixin.xmas;

import com.eeeeeeruki.minecrafttweak.core.ChristmasPeriod;
import net.minecraft.client.gui.components.SplashRenderer;
import net.minecraft.client.resources.SplashManager;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** タイトル画面の「Merry X-mas!」を 12/31 まで（もとは 12/24 だけ）。 */
@Mixin(SplashManager.class)
public abstract class XmasSplashMixin {
    @Inject(method = "getSplash", at = @At("HEAD"), cancellable = true)
    private void mt$christmas(CallbackInfoReturnable<SplashRenderer> cir) {
        if (ChristmasPeriod.active()) {
            cir.setReturnValue(SplashRenderer.CHRISTMAS);
        }
    }
}
