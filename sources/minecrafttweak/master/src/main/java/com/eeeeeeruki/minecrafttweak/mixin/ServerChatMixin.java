//#file-if FABRIC and MC<11900
package com.eeeeeeruki.minecrafttweak.mixin;

import com.eeeeeeruki.minecrafttweak.server.DiceBot;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
//#if MC>=11700
import net.minecraft.server.network.TextFilter;
//#endif
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** 1.19 より前の Fabric には、チャットを受け取ったときのイベントがないので、ここでダイスボットに渡す。 */
@Mixin(ServerGamePacketListenerImpl.class)
public abstract class ServerChatMixin {
    @Shadow
    public ServerPlayer player;

//#if MC>=11700
    @Inject(method = "handleChat(Lnet/minecraft/server/network/TextFilter$FilteredText;)V", at = @At("TAIL"))
    private void minecrafttweak$diceBot(TextFilter.FilteredText text, CallbackInfo ci) {
        String raw = text.getRaw();
//#else
    // 1.16 は文字列のまま受け取る
    @Inject(method = "handleChat(Ljava/lang/String;)V", at = @At("TAIL"))
    private void minecrafttweak$diceBot(String raw, CallbackInfo ci) {
//#endif
        if (!raw.startsWith("/")) {
            DiceBot.onChat(player, raw);
        }
    }
}
