//#file-if SAVESCREEN
package com.eeeeeeruki.minecrafttweak.mixin.save;

import com.eeeeeeruki.minecrafttweak.client.save.SaveWatch;
import net.minecraft.world.level.entity.PersistentEntitySectionManager;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** ワールドの保存画面: 強制終了したら、エンティティの保存（読み込みを待つところ）を飛ばす。 */
@Mixin(PersistentEntitySectionManager.class)
public abstract class SaveEntityMixin {
    @Inject(method = "saveAll()V", at = @At("HEAD"), cancellable = true)
    private void minecrafttweak$skipEntities(CallbackInfo ci) {
        if (SaveWatch.skipSaving()) {
            ci.cancel();
        }
    }
}
