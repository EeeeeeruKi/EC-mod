package com.eeeeeeruki.callai.mixin;

import com.eeeeeeruki.callai.ChatTap;
import com.eeeeeeruki.callai.CommandRunner;
import net.minecraft.network.chat.ChatType;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.UUID;

/** AIがコマンドを実行したあとにプレイヤーへ届いたメッセージを、AIにも見せるために集める */
@Mixin(ServerPlayer.class)
public abstract class ServerPlayerMixin {
    @Inject(method = "sendMessage(Lnet/minecraft/network/chat/Component;Lnet/minecraft/network/chat/ChatType;Ljava/util/UUID;)V",
            at = @At("HEAD"), cancellable = true, require = 0)
    private void callai$tap(Component message, ChatType type, UUID sender, CallbackInfo ci) {
        if (CommandRunner.isEcho((ServerPlayer) (Object) this, message)) {
            ci.cancel();
            return;
        }
        if (type == ChatType.SYSTEM) ChatTap.record((ServerPlayer) (Object) this, message);
    }
}
