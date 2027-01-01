//#file-if MC>=11900
package com.eeeeeeruki.minecrafttweak.mixin.gamma;

import com.eeeeeeruki.minecrafttweak.client.feature.Gamma;
import net.minecraft.client.OptionInstance;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** 「明るさ」の設定の値を読むときに、上げた明るさを返す。 */
@Mixin(OptionInstance.class)
public abstract class GammaOptionMixin {
    @Inject(method = "get", at = @At("HEAD"), cancellable = true)
    private void minecrafttweak$gamma(CallbackInfoReturnable<Object> cir) {
        Double value = Gamma.override(this);
        if (value != null) {
            cir.setReturnValue(value);
        }
    }
}
