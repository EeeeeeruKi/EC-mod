//#file-if MC>=12111
package com.eeeeeeruki.minecrafttweak.mixin.chat;

import com.eeeeeeruki.minecrafttweak.client.feature.ChatImages;
import net.minecraft.client.gui.ActiveTextCollector;
import net.minecraft.client.gui.TextAlignment;
import net.minecraft.util.FormattedCharSequence;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** 1.21.11 から: チャットのクリック判定で、画像の行は PicPop を開く当たり判定にする。 */
@Mixin(targets = "net.minecraft.client.gui.components.ChatComponent$ClickableTextOnlyGraphicsAccess")
public abstract class ChatClickAccessMixin {
    @Shadow
    @Final
    private ActiveTextCollector output;

    @Inject(method = "handleMessage(IFLnet/minecraft/util/FormattedCharSequence;)Z", at = @At("HEAD"), cancellable = true)
    private void minecrafttweak$imageHitbox(int y, float opacity, FormattedCharSequence text, CallbackInfoReturnable<Boolean> cir) {
        if (text instanceof ChatImages.ImageLine line) {
            FormattedCharSequence hit = ChatImages.picpopHitbox(line);
            if (hit != null) {
                output.accept(TextAlignment.LEFT, 0, y, hit);
            }
            cir.setReturnValue(false);
        }
    }
}
