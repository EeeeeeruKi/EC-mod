package com.eeeeeeruki.minecrafttweak.mixin;

import com.eeeeeeruki.minecrafttweak.client.feature.ChatImages;
//#if not FORGELIKE and MC>=12100 and MC<12106
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
//#endif
import net.minecraft.client.GuiMessage;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.ChatScreen;
import net.minecraft.network.chat.Style;
//#if MC<12005 and MC>=11900
import net.minecraft.client.GuiMessageTag;
//#endif
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.ChatComponent;
//#if MC<12005
import net.minecraft.network.chat.Component;
//#endif
//#if MC<12005 and MC>=11900
import net.minecraft.network.chat.MessageSignature;
//#endif
import net.minecraft.util.FormattedCharSequence;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.List;

/** チャットの画像: メッセージの下に画像の行を足し、その行は文字のかわりに画像を描く。 */
@Mixin(ChatComponent.class)
public abstract class ChatComponentMixin {
    @Shadow
    @Final
//#if MC>=11900
    private List<GuiMessage.Line> trimmedMessages;
//#else
    private List<GuiMessage<FormattedCharSequence>> trimmedMessages;
//#endif

//#if MC<11900
    @Inject(method = "addMessage(Lnet/minecraft/network/chat/Component;IIZ)V", at = @At("TAIL"))
    private void minecrafttweak$addImageLines(Component content, int chatId, int addedTime, boolean onlyTrim, CallbackInfo ci) {
        List<FormattedCharSequence> lines = ChatImages.linesFor(content, (ChatComponent) (Object) this);
//#elif MC>=12005
    @Inject(method = "addMessageToDisplayQueue", at = @At("TAIL"))
    private void minecrafttweak$addImageLines(GuiMessage message, CallbackInfo ci) {
        List<FormattedCharSequence> lines = ChatImages.linesFor(message.content(), (ChatComponent) (Object) this);
//#else
    @Inject(method = "addMessage(Lnet/minecraft/network/chat/Component;Lnet/minecraft/network/chat/MessageSignature;ILnet/minecraft/client/GuiMessageTag;Z)V",
            at = @At("TAIL"))
    private void minecrafttweak$addImageLines(Component content, MessageSignature signature, int addedTime, GuiMessageTag tag,
                                             boolean onlyTrim, CallbackInfo ci) {
        List<FormattedCharSequence> lines = ChatImages.linesFor(content, (ChatComponent) (Object) this);
//#endif
        if (lines.isEmpty()) {
            return;
        }
        for (FormattedCharSequence line : lines) {
//#if MC<11900
            trimmedMessages.add(0, new GuiMessage<>(addedTime, line, chatId));
//#elif MC>=12005
            trimmedMessages.add(0, new GuiMessage.Line(message.addedTime(), line, null, false));
//#else
            trimmedMessages.add(0, new GuiMessage.Line(addedTime, line, null, false));
//#endif
        }
        while (trimmedMessages.size() > 100) {
            trimmedMessages.remove(trimmedMessages.size() - 1);
        }
    }

//#if MC<12106
//#if MC<12000
    // 1.20 より前: チャットの行は Font.drawShadow で描かれる
    @Redirect(method = "render", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/gui/Font;drawShadow(Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/util/FormattedCharSequence;FFI)I"))
    private int minecrafttweak$drawImageLine(Font font, com.mojang.blaze3d.vertex.PoseStack pose, FormattedCharSequence text,
                                            float x, float y, int color) {
        if (text instanceof ChatImages.ImageLine line) {
            ChatImages.draw(new GuiGraphics(pose), line, (int) x, (int) y, color);
            return 0;
        }
        return font.drawShadow(pose, text, x, y, color);
    }
//#elif not FORGELIKE and MC>=12100
    @WrapOperation(method = "render", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/gui/GuiGraphics;drawString(Lnet/minecraft/client/gui/Font;Lnet/minecraft/util/FormattedCharSequence;III)I"))
    private int minecrafttweak$drawImageLine(GuiGraphics graphics, Font font, FormattedCharSequence text, int x, int y, int color,
                                            Operation<Integer> original) {
        if (text instanceof ChatImages.ImageLine line) {
            ChatImages.draw(graphics, line, x, y, color);
            return 0;
        }
        return original.call(graphics, font, text, x, y, color);
    }
//#else
    @Redirect(method = "render", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/gui/GuiGraphics;drawString(Lnet/minecraft/client/gui/Font;Lnet/minecraft/util/FormattedCharSequence;III)I"))
    private int minecrafttweak$drawImageLine(GuiGraphics graphics, Font font, FormattedCharSequence text, int x, int y, int color) {
        if (text instanceof ChatImages.ImageLine line) {
            ChatImages.draw(graphics, line, x, y, color);
            return 0;
        }
        return graphics.drawString(font, text, x, y, color);
    }
//#endif
//#endif

//#if MC>=11900 and MC<12111
    @Shadow
    private double screenToChatX(double x) {
        throw new AssertionError();
    }

    @Shadow
    private double screenToChatY(double y) {
        throw new AssertionError();
    }

    @Shadow
    private int getMessageLineIndexAt(double chatX, double chatY) {
        throw new AssertionError();
    }

    /** PicPop 連携: チャットの画像にマウスを乗せると説明が出て、クリックすると画面の中央に大きく表示する。 */
    @Inject(method = "getClickedComponentStyleAt", at = @At("RETURN"), cancellable = true)
    private void minecrafttweak$picpopImageStyle(double x, double y, CallbackInfoReturnable<Style> cir) {
        if (cir.getReturnValue() != null || !(Minecraft.getInstance().screen instanceof ChatScreen)) {
            return;
        }
        double chatX = screenToChatX(x);
        double chatY = screenToChatY(y);
        int index = getMessageLineIndexAt(chatX, chatY);
        if (index < 0 || index >= trimmedMessages.size()) {
            return;
        }
        Style style = ChatImages.picpopStyle(trimmedMessages.get(index).content(), chatX);
        if (style != null) {
            cir.setReturnValue(style);
        }
    }
//#endif
}
