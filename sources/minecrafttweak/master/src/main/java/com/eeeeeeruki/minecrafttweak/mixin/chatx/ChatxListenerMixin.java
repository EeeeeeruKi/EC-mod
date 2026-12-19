//#file-if CHATX
package com.eeeeeeruki.minecrafttweak.mixin.chatx;

import com.eeeeeeruki.minecrafttweak.chat.ChatExtras;
import com.mojang.authlib.GameProfile;
import net.minecraft.client.multiplayer.chat.ChatListener;
import net.minecraft.network.chat.ChatType;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.PlayerChatMessage;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.time.Instant;

/** チャットの追加機能: プレイヤーのチャットを画面に出すとき、誰のどのメッセージかを知らせる。 */
@Mixin(ChatListener.class)
public abstract class ChatxListenerMixin {
//#if MC>=11903
    @Inject(method = "showMessageToPlayer", at = @At("HEAD"))
    private void minecrafttweak$begin(ChatType.Bound bound, PlayerChatMessage message, Component decorated, GameProfile profile,
                                     boolean onlyShowSecure, Instant received, CallbackInfoReturnable<Boolean> cir) {
//#if MC>=12109
        ChatExtras.beginPlayer(message, profile != null ? profile.name() : null);
//#else
        ChatExtras.beginPlayer(message, profile != null ? profile.getName() : null);
//#endif
    }

    @Inject(method = "showMessageToPlayer", at = @At("RETURN"))
    private void minecrafttweak$end(ChatType.Bound bound, PlayerChatMessage message, Component decorated, GameProfile profile,
                                   boolean onlyShowSecure, Instant received, CallbackInfoReturnable<Boolean> cir) {
        ChatExtras.endPlayer();
    }
//#else
    @Inject(method = "showMessageToPlayer", at = @At("HEAD"))
    private void minecrafttweak$begin(ChatType.Bound bound, PlayerChatMessage message, Component decorated,
                                     net.minecraft.client.multiplayer.PlayerInfo info, boolean onlyShowSecure, Instant received,
                                     CallbackInfoReturnable<Boolean> cir) {
        ChatExtras.beginPlayer(message, info != null ? info.getProfile().getName() : null);
    }

    @Inject(method = "showMessageToPlayer", at = @At("RETURN"))
    private void minecrafttweak$end(ChatType.Bound bound, PlayerChatMessage message, Component decorated,
                                   net.minecraft.client.multiplayer.PlayerInfo info, boolean onlyShowSecure, Instant received,
                                   CallbackInfoReturnable<Boolean> cir) {
        ChatExtras.endPlayer();
    }
//#endif
}
