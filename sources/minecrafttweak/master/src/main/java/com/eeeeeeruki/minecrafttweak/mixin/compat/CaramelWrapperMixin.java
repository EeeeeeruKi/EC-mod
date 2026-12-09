//#file-if not LEGACY
package com.eeeeeeruki.minecrafttweak.mixin.compat;

import com.eeeeeeruki.minecrafttweak.client.CaramelImeGuard;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * caramelChat の修正（入力）: 日本語入力で変換中（変換前の文字や候補が出ている間）かを覚える。
 * caramelChat はコンパイルのときには使わない（入っていなければこの mixin は使われない）。
 */
@Pseudo
@Mixin(targets = "moe.caramel.chat.wrapper.AbstractIMEWrapper", remap = false)
public abstract class CaramelWrapperMixin {
    @Inject(method = "appendPreviewText", at = @At("HEAD"), require = 0, remap = false)
    private void minecrafttweak$preview(String typing, CallbackInfo ci) {
        CaramelImeGuard.debug("preview \"" + typing + "\"");
        CaramelImeGuard.composing(typing != null && !typing.isEmpty());
    }

    @Inject(method = "insertText", at = @At("HEAD"), cancellable = true, require = 0, remap = false)
    private void minecrafttweak$commit(String input, CallbackInfo ci) {
        if (CaramelImeGuard.shouldDropChar(input)) {
            ci.cancel();
            return;
        }
        CaramelImeGuard.debug("commit \"" + input + "\"");
        CaramelImeGuard.composing(false);
    }

    @Inject(method = "setToNoneStatus", at = @At("HEAD"), require = 0, remap = false)
    private void minecrafttweak$none(CallbackInfo ci) {
        CaramelImeGuard.debug("none");
        CaramelImeGuard.composing(false);
    }

    @Inject(method = "setFocused", at = @At("HEAD"), require = 0, remap = false)
    private void minecrafttweak$focus(boolean focused, CallbackInfo ci) {
        if (!focused) {
            CaramelImeGuard.composing(false);
        }
    }
}
