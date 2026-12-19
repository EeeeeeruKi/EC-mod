//#file-if SAVESCREEN
package com.eeeeeeruki.minecrafttweak.mixin.save;

import com.eeeeeeruki.minecrafttweak.client.save.SaveWatch;
import net.minecraft.world.level.chunk.storage.EntityStorage;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** ワールドの保存画面: 強制終了したら、エンティティの書き込み待ちを飛ばす。 */
@Mixin(EntityStorage.class)
public abstract class SaveEntityStorageMixin {
    @Inject(method = "flush(Z)V", at = @At("HEAD"), cancellable = true)
    private void minecrafttweak$skipFlush(boolean sync, CallbackInfo ci) {
        if (SaveWatch.skipSaving()) {
            ci.cancel();
        }
    }
}
