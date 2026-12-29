package com.eeeeeeruki.minecrafttweak.mixin;

import com.eeeeeeruki.minecrafttweak.client.feature.ChatImages;
import net.minecraft.client.KeyboardHandler;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** チャットの「画像を表示」を押したとき: 文字をコピーするかわりに、その画像を読み込む。 */
@Mixin(KeyboardHandler.class)
public abstract class ClipboardMixin {
    @Inject(method = "setClipboard", at = @At("HEAD"), cancellable = true)
    private void minecrafttweak$loadImage(String text, CallbackInfo ci) {
        if (ChatImages.onClipboard(text)) {
            ci.cancel();
        }
    }
}
