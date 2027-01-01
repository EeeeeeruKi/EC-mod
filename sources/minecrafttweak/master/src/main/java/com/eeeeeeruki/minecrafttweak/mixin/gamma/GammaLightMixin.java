//#file-if MC<11900
package com.eeeeeeruki.minecrafttweak.mixin.gamma;

import com.eeeeeeruki.minecrafttweak.client.feature.Gamma;
import net.minecraft.client.Options;
import net.minecraft.client.renderer.LightTexture;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

/** 明るさの表を作るときに、上げた明るさを使う。 */
@Mixin(LightTexture.class)
public abstract class GammaLightMixin {
    @Redirect(method = "updateLightTexture", at = @At(value = "FIELD", opcode = 180, target = "Lnet/minecraft/client/Options;gamma:D"))
    private double minecrafttweak$gamma(Options options) {
        return Gamma.value(options.gamma);
    }
}
