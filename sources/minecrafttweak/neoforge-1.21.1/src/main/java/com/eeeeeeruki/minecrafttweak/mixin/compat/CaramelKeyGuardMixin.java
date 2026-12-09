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
        boolean block = action != 0 && CaramelImeGuard.shouldBlock(key);
        com.eeeeeeruki.minecrafttweak.client.CaramelKeyPoller.sawKey(key, action);
        if (key == 257 || key == 258 || key == 256 || key == 259 || key == 32) {
            CaramelImeGuard.debugKey(key, action, block);
        }
        if (block) {
            ci.cancel();
        }
    }

    @Inject(method = "charTyped", at = @At("HEAD"), cancellable = true, require = 0)
    private void minecrafttweak$dropOpenKeyChar(long window, int codepoint, int modifiers, CallbackInfo ci) {
        if (CaramelImeGuard.shouldDropChar(new String(Character.toChars(codepoint)))) {
            ci.cancel();
        }
    }
}
