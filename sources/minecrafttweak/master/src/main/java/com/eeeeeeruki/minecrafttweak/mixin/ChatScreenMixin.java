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
//#if MC>=12005
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
//#endif
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * チャット画面。
 * - チャットの画像: 画像を添付しているときは、送信で画像を送る。
 * - セクションの有効化: 「§」の入った文も、このmodの送り方で送る。
 * - チャットの文字数を増やす: 入力欄の上限を変え、256文字を超えた文はこのmodの送り方で送る。
 */
@Mixin(ChatScreen.class)
public abstract class ChatScreenMixin {
//#if MC<11900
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
//#else
    /** セクションの有効化: 使えないサーバーに「§」を送るとキックされるので、履歴から呼び出した文などから取っておく。 */
    @org.spongepowered.asm.mixin.injection.ModifyVariable(method = "handleChatInput", at = @At("HEAD"), argsOnly = true, ordinal = 0)
    private String minecrafttweak$section(String message) {
        return LongChat.outgoing(message);
    }

    @Inject(method = "handleChatInput", at = @At("HEAD"), cancellable = true)
//#if MC>=12005
    private void minecrafttweak$send(String message, boolean addToRecentChat, CallbackInfo ci) {
//#else
    private void minecrafttweak$send(String message, boolean addToRecentChat, CallbackInfoReturnable<Boolean> cir) {
//#endif
        if (ChatImages.onSend(message)) {
//#if MC>=12005
            ci.cancel();
//#else
            cir.setReturnValue(true);
//#endif
            return;
        }
        if (LongChat.onSend(((ChatScreen) (Object) this).normalizeChatMessage(message), addToRecentChat)) {
//#if MC>=12005
            ci.cancel();
//#else
            cir.setReturnValue(true);
//#endif
        }
    }
//#endif

    @ModifyConstant(method = "init", constant = @Constant(intValue = 256))
    private int minecrafttweak$maxLength(int original) {
        return LongChat.maxLength();
    }

//#if MC>=11900
    @Inject(method = "normalizeChatMessage", at = @At("HEAD"), cancellable = true)
    private void minecrafttweak$normalize(String message, CallbackInfoReturnable<String> cir) {
        if (LongChat.enabled()) {
            String s = StringUtils.normalizeSpace(message.trim());
            int max = LongChat.maxLength();
            cir.setReturnValue(s.length() > max ? s.substring(0, max) : s);
        }
    }
//#endif
}
