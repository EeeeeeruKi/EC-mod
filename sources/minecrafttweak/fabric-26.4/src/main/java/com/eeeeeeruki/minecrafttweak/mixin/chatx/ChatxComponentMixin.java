package com.eeeeeeruki.minecrafttweak.mixin.chatx;

import com.eeeeeeruki.minecrafttweak.chat.ChatExtras;
import net.minecraft.client.multiplayer.chat.GuiMessage;
import net.minecraft.client.multiplayer.chat.GuiMessageSource;
import net.minecraft.client.multiplayer.chat.GuiMessageTag;
import net.minecraft.client.gui.components.ChatComponent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MessageSignature;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyVariable;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.List;

/** チャットの追加機能: メッセージの見た目を変え、どの行がどのメッセージかを覚える。 */
@Mixin(ChatComponent.class)
public abstract class ChatxComponentMixin {
    @Shadow
    @Final
    private List<GuiMessage> allMessages;

    @Shadow
    @Final
    private List<GuiMessage.Line> trimmedMessages;

    @ModifyVariable(method = "addMessage(Lnet/minecraft/network/chat/Component;Lnet/minecraft/network/chat/MessageSignature;Lnet/minecraft/client/multiplayer/chat/GuiMessageSource;Lnet/minecraft/client/multiplayer/chat/GuiMessageTag;)V",
            at = @At("HEAD"), argsOnly = true, ordinal = 0)
    private Component minecrafttweak$format(Component content) {
        return ChatExtras.onAdd(content);
    }

    @Inject(method = "addMessage(Lnet/minecraft/network/chat/Component;Lnet/minecraft/network/chat/MessageSignature;Lnet/minecraft/client/multiplayer/chat/GuiMessageSource;Lnet/minecraft/client/multiplayer/chat/GuiMessageTag;)V",
            at = @At("TAIL"))
    private void minecrafttweak$remember(Component content, MessageSignature signature, GuiMessageSource source, GuiMessageTag tag, CallbackInfo ci) {
        ChatExtras.afterAdd(allMessages);
    }

    @Inject(method = "addMessageToDisplayQueue", at = @At("HEAD"))
    private void minecrafttweak$beforeLines(GuiMessage message, CallbackInfo ci) {
        ChatExtras.beforeDisplay(trimmedMessages);
    }

    @Inject(method = "addMessageToDisplayQueue", at = @At("TAIL"))
    private void minecrafttweak$afterLines(GuiMessage message, CallbackInfo ci) {
        ChatExtras.afterDisplay(message, trimmedMessages);
    }
}
