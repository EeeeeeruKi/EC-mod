package com.eeeeeeruki.minecrafttweak.mixin;

import com.eeeeeeruki.minecrafttweak.client.feature.ChatImages;
import net.minecraft.client.multiplayer.chat.GuiMessage;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.ChatScreen;
import net.minecraft.network.chat.Style;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.ChatComponent;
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
    private List<GuiMessage.Line> trimmedMessages;

    @Inject(method = "addMessageToDisplayQueue", at = @At("TAIL"))
    private void minecrafttweak$addImageLines(GuiMessage message, CallbackInfo ci) {
        List<FormattedCharSequence> lines = ChatImages.linesFor(message.content(), (ChatComponent) (Object) this);
        if (lines.isEmpty()) {
            return;
        }
        for (FormattedCharSequence line : lines) {
            trimmedMessages.add(0, new GuiMessage.Line(message, line, false));
        }
        while (trimmedMessages.size() > 100) {
            trimmedMessages.remove(trimmedMessages.size() - 1);
        }
    }


}
