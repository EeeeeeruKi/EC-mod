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
    private void minecrafttweak$guardImeKey(long window, int key, int scancode, int action, int modifiers, CallbackInfo ci) {
        if (action != 0 && CaramelImeGuard.shouldBlock(key)) {
            ci.cancel();
        }
    }
}
