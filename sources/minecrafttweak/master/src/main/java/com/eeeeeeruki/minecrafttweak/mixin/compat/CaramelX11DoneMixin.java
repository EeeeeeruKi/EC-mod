//#file-if not LEGACY
package com.eeeeeeruki.minecrafttweak.mixin.compat;

import com.eeeeeeruki.minecrafttweak.client.CaramelImeGuard;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** caramelChat の修正（入力）: caramelChat が変換の終わりにキーの受け取りを Minecraft に戻すときを覚える。 */
@Pseudo
@Mixin(targets = "moe.caramel.chat.driver.arch.x11.X11Controller", remap = false)
public abstract class CaramelX11DoneMixin {
    @Inject(method = "setupKeyboardEvent", at = @At("HEAD"), require = 0, remap = false)
    private static void minecrafttweak$preeditDone(CallbackInfo ci) {
        CaramelImeGuard.preeditDone();
    }
}
