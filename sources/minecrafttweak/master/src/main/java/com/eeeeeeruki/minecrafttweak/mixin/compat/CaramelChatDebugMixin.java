//#file-if CARAMEL_NEO
package com.eeeeeeruki.minecrafttweak.mixin.compat;

import com.eeeeeeruki.minecrafttweak.client.CaramelImeGuard;
import net.minecraft.client.gui.screens.ChatScreen;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** 調査用（beta だけ）: caramelChat で日本語入力中に、チャットの送信や補完がどこから呼ばれたかをログに出す。 */
@Mixin(ChatScreen.class)
public abstract class CaramelChatDebugMixin {
    @Inject(method = "handleChatInput", at = @At("HEAD"), require = 0)
    private void minecrafttweak$debugSend(String message, boolean addToHistory, CallbackInfo ci) {
        trace("chat send \"" + message + "\"");
    }

    @Inject(method = "keyPressed", at = @At("HEAD"), require = 0)
    private void minecrafttweak$debugKey(int key, int scancode, int modifiers, CallbackInfoReturnable<Boolean> cir) {
        if (key == 257 || key == 258 || key == 335) {
            trace("ChatScreen.keyPressed key=" + key);
        }
    }

    private static void trace(String what) {
        if (!CaramelImeGuard.recentlyActive()) {
            return;
        }
        StringBuilder sb = new StringBuilder(what).append(" from:");
        StackTraceElement[] st = Thread.currentThread().getStackTrace();
        for (int i = 2; i < Math.min(st.length, 16); i++) {
            sb.append("\n    at ").append(st[i]);
        }
        CaramelImeGuard.debug(sb.toString());
    }
}
