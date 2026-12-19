//#file-if SAVESCREEN
package com.eeeeeeruki.minecrafttweak.mixin.save;

import com.eeeeeeruki.minecrafttweak.client.save.SaveWatch;
import net.minecraft.server.level.ChunkMap;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** ワールドの保存画面: 強制終了したら、チャンクの保存と書き込み待ちを飛ばす。 */
@Mixin(ChunkMap.class)
public abstract class SaveChunkMapMixin {
    @Inject(method = "saveAllChunks(Z)V", at = @At("HEAD"), cancellable = true)
    private void minecrafttweak$skipChunks(boolean flush, CallbackInfo ci) {
        if (SaveWatch.skipSaving()) {
            ci.cancel();
        }
    }

    @Inject(method = "flushWorker()V", at = @At("HEAD"), cancellable = true)
    private void minecrafttweak$skipFlush(CallbackInfo ci) {
        if (SaveWatch.skipSaving()) {
            ci.cancel();
        }
    }
}
