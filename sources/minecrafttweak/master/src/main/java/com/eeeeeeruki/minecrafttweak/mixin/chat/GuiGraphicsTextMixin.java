//#file-if MC>=12106 and MC<12111
package com.eeeeeeruki.minecrafttweak.mixin.chat;

import com.eeeeeeruki.minecrafttweak.client.feature.ChatImages;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.util.FormattedCharSequence;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** 1.21.6〜1.21.10: チャットの行は GuiGraphics.drawString で描かれるので、画像の行ならかわりに画像を描く。 */
@Mixin(GuiGraphics.class)
public abstract class GuiGraphicsTextMixin {
    @Inject(method = "drawString(Lnet/minecraft/client/gui/Font;Lnet/minecraft/util/FormattedCharSequence;IIIZ)V",
            at = @At("HEAD"), cancellable = true)
    private void minecrafttweak$drawImageLine(Font font, FormattedCharSequence text, int x, int y, int color, boolean shadow,
                                              CallbackInfo ci) {
        if (text instanceof ChatImages.ImageLine line) {
            ChatImages.draw((GuiGraphics) (Object) this, line, x, y, color);
            ci.cancel();
        }
    }
}
