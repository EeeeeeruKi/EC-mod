//#file-if SAVESCREEN
package com.eeeeeeruki.minecrafttweak.mixin.save;

import com.eeeeeeruki.minecrafttweak.client.save.SaveWatch;
import net.minecraft.server.MinecraftServer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** ワールドの保存画面: 強制終了したら、残りのディメンションの保存を飛ばす。 */
@Mixin(MinecraftServer.class)
public abstract class SaveSkipMixin {
    @Inject(method = "saveAllChunks(ZZZ)Z", at = @At("HEAD"), cancellable = true)
    private void minecrafttweak$skipSave(boolean suppressLog, boolean flush, boolean forced, CallbackInfoReturnable<Boolean> cir) {
        if (SaveWatch.skipSaving()) {
            cir.setReturnValue(false);
        }
    }
}
