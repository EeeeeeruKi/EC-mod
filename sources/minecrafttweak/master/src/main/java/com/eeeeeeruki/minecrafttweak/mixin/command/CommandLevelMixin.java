//#file-if not LEGACY
package com.eeeeeeruki.minecrafttweak.mixin.command;

import com.eeeeeeruki.minecrafttweak.server.CommandLevels;
import net.minecraft.server.MinecraftServer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** 「コマンドの権限レベル」: サーバーの tick で、指定のあるコマンドの条件を入れ替える。 */
@Mixin(MinecraftServer.class)
public abstract class CommandLevelMixin {
    @Inject(method = "tickServer", at = @At("TAIL"))
    private void mt$commandLevels(CallbackInfo ci) {
        CommandLevels.tick((MinecraftServer) (Object) this);
    }
}
