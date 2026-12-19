//#file-if CHATX
package com.eeeeeeruki.minecrafttweak.mixin.chatx;

import com.eeeeeeruki.minecrafttweak.chat.ChatExtras;
import net.minecraft.client.GuiMessage;
//#if MC>=260100
import net.minecraft.client.multiplayer.chat.GuiMessageSource;
import net.minecraft.client.multiplayer.chat.GuiMessageTag;
//#else
import net.minecraft.client.GuiMessageTag;
//#endif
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

//#if MC>=260100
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
//#else
    @ModifyVariable(method = "addMessage(Lnet/minecraft/network/chat/Component;Lnet/minecraft/network/chat/MessageSignature;Lnet/minecraft/client/GuiMessageTag;)V",
            at = @At("HEAD"), argsOnly = true, ordinal = 0)
    private Component minecrafttweak$format(Component content) {
        return ChatExtras.onAdd(content);
    }

    @Inject(method = "addMessage(Lnet/minecraft/network/chat/Component;Lnet/minecraft/network/chat/MessageSignature;Lnet/minecraft/client/GuiMessageTag;)V",
            at = @At("TAIL"))
    private void minecrafttweak$remember(Component content, MessageSignature signature, GuiMessageTag tag, CallbackInfo ci) {
        ChatExtras.afterAdd(allMessages);
    }
//#endif

//#if MC>=12005
    @Inject(method = "addMessageToDisplayQueue", at = @At("HEAD"))
    private void minecrafttweak$beforeLines(GuiMessage message, CallbackInfo ci) {
        ChatExtras.beforeDisplay(trimmedMessages);
    }

    @Inject(method = "addMessageToDisplayQueue", at = @At("TAIL"))
    private void minecrafttweak$afterLines(GuiMessage message, CallbackInfo ci) {
        ChatExtras.afterDisplay(message, trimmedMessages);
    }
//#else
    // 1.20.5 より前: 行を作るのとメッセージを覚えるのが1つのメソッド（onlyTrim なら行を作り直すだけ）
    @Inject(method = "addMessage(Lnet/minecraft/network/chat/Component;Lnet/minecraft/network/chat/MessageSignature;ILnet/minecraft/client/GuiMessageTag;Z)V",
            at = @At("HEAD"))
    private void minecrafttweak$beforeLines(Component content, MessageSignature signature, int addedTime, GuiMessageTag tag,
                                           boolean onlyTrim, CallbackInfo ci) {
        ChatExtras.beforeDisplay(trimmedMessages);
    }

    @Inject(method = "addMessage(Lnet/minecraft/network/chat/Component;Lnet/minecraft/network/chat/MessageSignature;ILnet/minecraft/client/GuiMessageTag;Z)V",
            at = @At("TAIL"))
    private void minecrafttweak$afterLines(Component content, MessageSignature signature, int addedTime, GuiMessageTag tag,
                                          boolean onlyTrim, CallbackInfo ci) {
        GuiMessage owner = null;
        if (!onlyTrim && !allMessages.isEmpty()) {
            owner = allMessages.get(0);
        } else {
            for (GuiMessage m : allMessages) {
                if (m.content() == content && m.addedTime() == addedTime) {
                    owner = m;
                    break;
                }
            }
        }
        if (owner != null) {
            ChatExtras.afterDisplay(owner, trimmedMessages);
        }
    }
//#endif
}
