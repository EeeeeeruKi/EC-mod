package com.eeeeeeruki.minecrafttweak.mixin;

import com.eeeeeeruki.minecrafttweak.client.feature.ChatImages;
import com.eeeeeeruki.minecrafttweak.client.feature.LongChat;
import net.minecraft.client.gui.screens.ChatScreen;
import org.apache.commons.lang3.StringUtils;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Constant;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyConstant;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * チャット画面。
 * - チャットの画像: 画像を添付しているときは、送信で画像を送る。
 * - セクションの有効化: 「§」の入った文も、このmodの送り方で送る。
 * - チャットの文字数を増やす: 入力欄の上限を変え、256文字を超えた文はこのmodの送り方で送る。
 */
@Mixin(ChatScreen.class)
public abstract class ChatScreenMixin {
    // 1.19 より前: Enter で Screen.sendMessage(String) が呼ばれる
    @org.spongepowered.asm.mixin.injection.Redirect(method = "keyPressed",
            at = @At(value = "INVOKE", target = "Lnet/minecraft/client/gui/screens/ChatScreen;sendMessage(Ljava/lang/String;)V"))
    private void minecrafttweak$send(ChatScreen screen, String message) {
        if (ChatImages.onSend(message)) {
            return;
        }
        if (LongChat.onSend(StringUtils.normalizeSpace(message.trim()), true)) {
            return;
        }
        screen.sendMessage(LongChat.outgoing(message));
    }

    @ModifyConstant(method = "init", constant = @Constant(intValue = 256))
    private int minecrafttweak$maxLength(int original) {
        return LongChat.maxLength();
    }

}
