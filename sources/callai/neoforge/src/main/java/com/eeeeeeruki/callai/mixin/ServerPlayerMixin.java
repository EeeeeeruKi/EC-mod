package com.eeeeeeruki.callai.mixin;

import com.eeeeeeruki.callai.ChatTap;
import com.eeeeeeruki.callai.CommandRunner;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** AIがコマンドを実行したあとにプレイヤーへ届いたメッセージを、AIにも見せるために集める */
@Mixin(ServerPlayer.class)
public abstract class ServerPlayerMixin {
    @Inject(method = "sendSystemMessage(Lnet/minecraft/network/chat/Component;Z)V", at = @At("HEAD"), cancellable = true, require = 0)
    private void callai$tap(Component message, boolean overlay, CallbackInfo ci) {
        if (CommandRunner.isEcho((ServerPlayer) (Object) this, message)) {
            ci.cancel();
            return;
        }
        if (!overlay) ChatTap.record((ServerPlayer) (Object) this, message);
    }
}
