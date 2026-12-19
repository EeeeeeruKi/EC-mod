//#file-if STREAMER
package com.eeeeeeruki.minecrafttweak.mixin.streamer;

import com.eeeeeeruki.minecrafttweak.client.streamer.StreamerMode;
import net.minecraft.client.gui.Font;
import net.minecraft.network.chat.FormattedText;
import net.minecraft.util.FormattedCharSequence;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyVariable;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * 配信者モード: 画面に描く文字すべてで、ほかのプレイヤーの名前とサーバーのアドレスを置きかえる。
 * 描く前（1.21.5 までは renderText、1.21.6 からは prepareText）と、幅を測るところで置きかえる。
 */
@Mixin(Font.class)
public abstract class StreamerFontMixin {
//#if MC>=12106
    private static final String DRAW_STRING = "prepareText(Ljava/lang/String;FFIZI)Lnet/minecraft/client/gui/Font$PreparedText;";
    private static final String DRAW_SEQ = "prepareText(Lnet/minecraft/util/FormattedCharSequence;FFIZI)Lnet/minecraft/client/gui/Font$PreparedText;";
//#elif MC>=12102
    private static final String DRAW_STRING = "renderText(Ljava/lang/String;FFIZLorg/joml/Matrix4f;Lnet/minecraft/client/renderer/MultiBufferSource;Lnet/minecraft/client/gui/Font$DisplayMode;IIZ)F";
    private static final String DRAW_SEQ = "renderText(Lnet/minecraft/util/FormattedCharSequence;FFIZLorg/joml/Matrix4f;Lnet/minecraft/client/renderer/MultiBufferSource;Lnet/minecraft/client/gui/Font$DisplayMode;IIZ)F";
//#elif MC>=11904
    private static final String DRAW_STRING = "renderText(Ljava/lang/String;FFIZLorg/joml/Matrix4f;Lnet/minecraft/client/renderer/MultiBufferSource;Lnet/minecraft/client/gui/Font$DisplayMode;II)F";
    private static final String DRAW_SEQ = "renderText(Lnet/minecraft/util/FormattedCharSequence;FFIZLorg/joml/Matrix4f;Lnet/minecraft/client/renderer/MultiBufferSource;Lnet/minecraft/client/gui/Font$DisplayMode;II)F";
//#else
    private static final String DRAW_STRING = "renderText(Ljava/lang/String;FFIZLcom/mojang/math/Matrix4f;Lnet/minecraft/client/renderer/MultiBufferSource;ZII)F";
    private static final String DRAW_SEQ = "renderText(Lnet/minecraft/util/FormattedCharSequence;FFIZLcom/mojang/math/Matrix4f;Lnet/minecraft/client/renderer/MultiBufferSource;ZII)F";
//#endif
//#if MC>=11904
    private static final String OUTLINE = "drawInBatch8xOutline(Lnet/minecraft/util/FormattedCharSequence;FFIILorg/joml/Matrix4f;Lnet/minecraft/client/renderer/MultiBufferSource;I)V";
//#else
    private static final String OUTLINE = "drawInBatch8xOutline(Lnet/minecraft/util/FormattedCharSequence;FFIILcom/mojang/math/Matrix4f;Lnet/minecraft/client/renderer/MultiBufferSource;I)V";
//#endif

    @Shadow
    public abstract int width(FormattedCharSequence text);

    @ModifyVariable(method = DRAW_STRING, at = @At("HEAD"), argsOnly = true)
    private String minecrafttweak$streamerString(String text) {
        return StreamerMode.filter(text);
    }

    @ModifyVariable(method = {DRAW_SEQ, OUTLINE}, at = @At("HEAD"), argsOnly = true)
    private FormattedCharSequence minecrafttweak$streamerSeq(FormattedCharSequence text) {
        return StreamerMode.filter(text);
    }

    @ModifyVariable(method = "width(Ljava/lang/String;)I", at = @At("HEAD"), argsOnly = true)
    private String minecrafttweak$streamerWidthString(String text) {
        return StreamerMode.filter(text);
    }

    @ModifyVariable(method = "width(Lnet/minecraft/util/FormattedCharSequence;)I", at = @At("HEAD"), argsOnly = true)
    private FormattedCharSequence minecrafttweak$streamerWidthSeq(FormattedCharSequence text) {
        return StreamerMode.filter(text);
    }

    @Inject(method = "width(Lnet/minecraft/network/chat/FormattedText;)I", at = @At("HEAD"), cancellable = true)
    private void minecrafttweak$streamerWidthText(FormattedText text, CallbackInfoReturnable<Integer> cir) {
        FormattedCharSequence replaced = StreamerMode.filterForWidth(text);
        if (replaced != null) {
            cir.setReturnValue(width(replaced));
        }
    }
}
