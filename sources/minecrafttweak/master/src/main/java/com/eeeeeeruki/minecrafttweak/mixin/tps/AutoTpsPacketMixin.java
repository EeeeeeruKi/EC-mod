//#file-if AUTOTPS
package com.eeeeeeruki.minecrafttweak.mixin.tps;

import com.eeeeeeruki.minecrafttweak.server.tps.AutoTps;
import net.minecraft.network.protocol.game.ClientboundTickingStatePacket;
import net.minecraft.world.TickRateManager;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** TPSの自動調整: TT20 がある時は、クライアントには20のままと伝える（入ってきた人にも）。 */
@Mixin(ClientboundTickingStatePacket.class)
public abstract class AutoTpsPacketMixin {
    @Inject(method = "from", at = @At("HEAD"), cancellable = true)
    private static void minecrafttweak$keepClientSpeed(TickRateManager manager,
            CallbackInfoReturnable<ClientboundTickingStatePacket> cir) {
        if (AutoTps.hidesFromClients(manager.tickrate())) {
            cir.setReturnValue(new ClientboundTickingStatePacket(20.0F, manager.isFrozen()));
        }
    }
}
