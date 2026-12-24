//#file-if AFK
package com.eeeeeeruki.minecrafttweak.mixin.afk;

import com.eeeeeeruki.minecrafttweak.feature.world.AfkFeature;
import com.eeeeeeruki.minecrafttweak.server.afk.AfkRules;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.network.ServerCommonPacketListenerImpl;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** AFK状態の人へは、2 tick 分のデータをまとめて送る（中身は減らさない）。 */
@Mixin(ServerCommonPacketListenerImpl.class)
public abstract class AfkFlushMixin {
    @Shadow
    @Final
    protected MinecraftServer server;

    @Inject(method = "resumeFlushing", at = @At("HEAD"), cancellable = true)
    private void minecrafttweak$afkHalfRate(CallbackInfo ci) {
        if ((server.getTickCount() & 1) == 1 && (Object) this instanceof ServerGamePacketListenerImpl game
                && AfkRules.isAway(game.player) && AfkFeature.get(AfkFeature.INSTANCE.halfRate, true)) {
            ci.cancel();
        }
    }
}
