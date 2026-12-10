//#file-if CHATX
package com.eeeeeeruki.minecrafttweak.mixin.chatx;

import com.eeeeeeruki.minecrafttweak.chat.ChatExtrasServer;
import net.minecraft.network.chat.ChatType;
import net.minecraft.network.chat.PlayerChatMessage;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.players.PlayerList;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.function.Predicate;

/** チャットの追加機能（サーバー）: 全員に流すプレイヤーのチャットを覚える（あとで消せるように）。 */
@Mixin(PlayerList.class)
public abstract class ChatxPlayerListMixin {
//#if MC>=11903
    @Inject(method = "broadcastChatMessage(Lnet/minecraft/network/chat/PlayerChatMessage;Ljava/util/function/Predicate;Lnet/minecraft/server/level/ServerPlayer;Lnet/minecraft/network/chat/ChatType$Bound;)V",
            at = @At("HEAD"))
    private void minecrafttweak$remember(PlayerChatMessage message, Predicate<ServerPlayer> filter, ServerPlayer sender,
                                        ChatType.Bound bound, CallbackInfo ci) {
        ChatExtrasServer.remember(message, sender, bound);
    }
//#else
    @Inject(method = "broadcastChatMessage(Lnet/minecraft/network/chat/PlayerChatMessage;Ljava/util/function/Predicate;Lnet/minecraft/server/level/ServerPlayer;Lnet/minecraft/network/chat/ChatSender;Lnet/minecraft/network/chat/ChatType$Bound;)V",
            at = @At("HEAD"))
    private void minecrafttweak$remember(PlayerChatMessage message, Predicate<ServerPlayer> filter, ServerPlayer sender,
                                        net.minecraft.network.chat.ChatSender chatSender, ChatType.Bound bound, CallbackInfo ci) {
        ChatExtrasServer.remember(message, sender, bound);
    }
//#endif
}
