package com.eeeeeeruki.minecrafttweak.mixin;

import com.eeeeeeruki.minecrafttweak.client.feature.ChatImages;
import net.minecraft.client.GuiMessage;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.ChatScreen;
import net.minecraft.network.chat.Style;
import net.minecraft.client.gui.Font;
import com.eeeeeeruki.minecrafttweak.compat.GuiGraphics;
import net.minecraft.client.gui.components.ChatComponent;
import net.minecraft.network.chat.Component;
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
    private List<GuiMessage<FormattedCharSequence>> trimmedMessages;

    @Inject(method = "addMessage(Lnet/minecraft/network/chat/Component;IIZ)V", at = @At("TAIL"))
    private void minecrafttweak$addImageLines(Component content, int chatId, int addedTime, boolean onlyTrim, CallbackInfo ci) {
        List<FormattedCharSequence> lines = ChatImages.linesFor(content, (ChatComponent) (Object) this);
        if (lines.isEmpty()) {
            return;
        }
        for (FormattedCharSequence line : lines) {
            trimmedMessages.add(0, new GuiMessage<>(addedTime, line, chatId));
        }
        while (trimmedMessages.size() > 100) {
            trimmedMessages.remove(trimmedMessages.size() - 1);
        }
    }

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

}
