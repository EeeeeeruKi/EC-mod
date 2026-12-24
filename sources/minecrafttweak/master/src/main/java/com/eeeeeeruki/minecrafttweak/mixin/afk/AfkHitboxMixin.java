//#file-if AFK
package com.eeeeeeruki.minecrafttweak.mixin.afk;

import com.eeeeeeruki.minecrafttweak.client.afk.AfkClient;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** AFK状態の人は狙えないし、押せない（攻撃や右クリックは、うしろのブロックやモブに当たる）。 */
@Mixin(LivingEntity.class)
public abstract class AfkHitboxMixin {
    @Inject(method = {"isPickable", "isPushable"}, at = @At("HEAD"), cancellable = true)
    private void minecrafttweak$afkNoHitbox(CallbackInfoReturnable<Boolean> cir) {
        if (AfkClient.isAwayOnClient((LivingEntity) (Object) this)) {
            cir.setReturnValue(false);
        }
    }
}
