//#file-if MC>=11900
package com.eeeeeeruki.minecrafttweak.mixin.gamma;

import com.eeeeeeruki.minecrafttweak.client.feature.Gamma;
import net.minecraft.client.Options;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** options.txt に保存するときは、自分の「明るさ」の値を書く。 */
@Mixin(Options.class)
public abstract class GammaSaveMixin {
    @Inject(method = "save", at = @At("HEAD"))
    private void minecrafttweak$gammaSaveStart(CallbackInfo ci) {
        Gamma.saving(true);
    }

    @Inject(method = "save", at = @At("RETURN"))
    private void minecrafttweak$gammaSaveEnd(CallbackInfo ci) {
        Gamma.saving(false);
    }
}
