//#file-if STREAMER
package com.eeeeeeruki.minecrafttweak.mixin.streamer;

import com.eeeeeeruki.minecrafttweak.client.streamer.StreamerMode;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.DirectJoinServerScreen;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** 配信者モード: 直接接続の画面のアドレス欄を「*」で隠す。 */
@Mixin(DirectJoinServerScreen.class)
public abstract class StreamerDirectJoinMixin {
    @Shadow
    private EditBox ipEdit;

    @Inject(method = "init", at = @At("TAIL"))
    private void minecrafttweak$hideAddress(CallbackInfo ci) {
        StreamerMode.maskAddress(ipEdit);
    }
}
