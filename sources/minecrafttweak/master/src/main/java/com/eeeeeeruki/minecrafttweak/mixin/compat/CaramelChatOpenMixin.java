//#file-if CARAMEL_NEO
package com.eeeeeeruki.minecrafttweak.mixin.compat;

import com.eeeeeeruki.minecrafttweak.client.CaramelImeGuard;
import net.minecraft.client.Minecraft;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** caramelChat の修正（入力）: チャットを開いたときを覚える（開いたキーの文字が遅れて入るのを防ぐため）。 */
@Mixin(Minecraft.class)
public abstract class CaramelChatOpenMixin {
    @Inject(method = "openChatScreen", at = @At("HEAD"), require = 0)
    private void minecrafttweak$chatOpened(String defaultText, CallbackInfo ci) {
        CaramelImeGuard.chatOpened(defaultText);
    }

    @Inject(method = "runTick", at = @At("HEAD"), require = 0)
    private void minecrafttweak$pollKeys(boolean renderLevel, CallbackInfo ci) {
        com.eeeeeeruki.minecrafttweak.client.CaramelKeyPoller.poll();
    }
}
