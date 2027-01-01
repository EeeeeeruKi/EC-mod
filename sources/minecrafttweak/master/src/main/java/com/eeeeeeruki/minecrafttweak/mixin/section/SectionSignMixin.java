package com.eeeeeeruki.minecrafttweak.mixin.section;

import com.eeeeeeruki.minecrafttweak.feature.client.SectionCodesFeature;
import net.minecraft.network.protocol.game.ServerboundSignUpdatePacket;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyArg;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.Arrays;
import java.util.List;

/** 看板の文は、サーバーが「§」の書き方を取ってから保存する。機能がオンなら、取る前の文を使う。 */
@Mixin(ServerGamePacketListenerImpl.class)
public abstract class SectionSignMixin {
    @Unique
    private String[] minecrafttweak$signLines;

    @Inject(method = "handleSignUpdate", at = @At("HEAD"))
    private void minecrafttweak$sign(ServerboundSignUpdatePacket packet, CallbackInfo ci) {
//#if MC>=260300
        minecrafttweak$signLines = SectionCodesFeature.on() ? packet.lines().toArray(new String[0]) : null;
//#else
        minecrafttweak$signLines = SectionCodesFeature.on() ? packet.getLines() : null;
//#endif
    }

//#if MC>=11800
    @ModifyArg(method = "handleSignUpdate", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/server/network/ServerGamePacketListenerImpl;filterTextPacket(Ljava/util/List;)Ljava/util/concurrent/CompletableFuture;"))
//#else
    @ModifyArg(method = "handleSignUpdate", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/server/network/ServerGamePacketListenerImpl;filterTextPacket(Ljava/util/List;Ljava/util/function/Consumer;)V"), index = 0)
//#endif
    private List<String> minecrafttweak$signText(List<String> stripped) {
        String[] lines = minecrafttweak$signLines;
        minecrafttweak$signLines = null;
        return lines != null && lines.length == stripped.size() ? Arrays.asList(lines) : stripped;
    }
}
