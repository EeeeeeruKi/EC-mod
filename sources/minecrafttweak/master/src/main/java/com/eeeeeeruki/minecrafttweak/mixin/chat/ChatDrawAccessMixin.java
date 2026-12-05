//#file-if MC>=12111
package com.eeeeeeruki.minecrafttweak.mixin.chat;

import com.eeeeeeruki.minecrafttweak.client.feature.ChatImages;
import net.minecraft.client.gui.ActiveTextCollector;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.TextAlignment;
import net.minecraft.util.ARGB;
import net.minecraft.util.FormattedCharSequence;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** 1.21.11 から: チャットの行を描く所で、画像の行ならかわりに画像を描く（PicPop の説明が出るように、見えない当たり判定も置く）。
 * いつものチャットを描く所（DrawingBackgroundGraphicsAccess）用。@Shadow を使う mixin は付け先を1つにしないと読み込めないので、
 * チャット画面を開いているとき（DrawingFocusedGraphicsAccess）は ChatDrawFocusedMixin に分けている。
 */
@Mixin(targets = "net.minecraft.client.gui.components.ChatComponent$DrawingBackgroundGraphicsAccess")
public abstract class ChatDrawAccessMixin {
    @Shadow
    @Final
    private GuiGraphics graphics;

    @Shadow
    @Final
    private ActiveTextCollector textRenderer;

    @Shadow
    private ActiveTextCollector.Parameters parameters;

    @Inject(method = "handleMessage(IFLnet/minecraft/util/FormattedCharSequence;)Z", at = @At("HEAD"), cancellable = true)
    private void minecrafttweak$drawImageLine(int y, float opacity, FormattedCharSequence text, CallbackInfoReturnable<Boolean> cir) {
        if (text instanceof ChatImages.ImageLine line) {
            ChatImages.draw(graphics, line, 0, y, ARGB.white(opacity));
            FormattedCharSequence hit = ChatImages.picpopHitbox(line);
            if (hit != null) {
                textRenderer.accept(TextAlignment.LEFT, 0, y, parameters.withOpacity(0f), hit);
            }
            cir.setReturnValue(false);
        }
    }
}
