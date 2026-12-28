package com.eeeeeeruki.minecrafttweak.mixin.compat;

import com.eeeeeeruki.minecrafttweak.client.CaramelImeGuard;
import net.minecraft.client.KeyboardHandler;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** caramelChat の修正（入力）: 日本語入力の変換を決めたキーが、そのままチャットに届かないようにする。 */
@Mixin(KeyboardHandler.class)
public abstract class CaramelKeyGuardMixin {
    @Inject(method = "keyPress", at = @At("HEAD"), cancellable = true)
    private void minecrafttweak$guardImeKey(long window, int action, net.minecraft.client.input.KeyEvent event, CallbackInfo ci) {
        boolean block = action != 0 && CaramelImeGuard.shouldBlock(event.key());
        if (event.key() == 257 || event.key() == 258 || event.key() == 256 || event.key() == 259 || event.key() == 32) {
            CaramelImeGuard.debugKey(event.key(), action, block);
        }
        if (block) {
            ci.cancel();
        }
    }
}
