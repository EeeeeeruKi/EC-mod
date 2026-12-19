//#file-if STREAMER
package com.eeeeeeruki.minecrafttweak.mixin.streamer;

import com.eeeeeeruki.minecrafttweak.client.streamer.StreamerMode;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.EditServerScreen;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** 配信者モード: サーバーの追加・編集の画面のアドレス欄を「*」で隠す（入力はそのままできる）。 */
@Mixin(EditServerScreen.class)
public abstract class StreamerAddressMixin {
    @Shadow
    private EditBox ipEdit;

    @Inject(method = "init", at = @At("TAIL"))
    private void minecrafttweak$hideAddress(CallbackInfo ci) {
        StreamerMode.maskAddress(ipEdit);
    }
}
