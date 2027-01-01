//#file-if AUTOTPS
package com.eeeeeeruki.minecrafttweak.mixin.tps;

import com.eeeeeeruki.minecrafttweak.server.tps.AutoTps;
import net.minecraft.server.MinecraftServer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.function.BooleanSupplier;

/** TPSの自動調整: サーバーの1ティックの終わりに調べる。 */
@Mixin(MinecraftServer.class)
public abstract class AutoTpsServerMixin {
    @Inject(method = "tickServer", at = @At("TAIL"))
    private void minecrafttweak$autoTps(BooleanSupplier hasTime, CallbackInfo ci) {
        AutoTps.tick((MinecraftServer) (Object) this);
    }
}
