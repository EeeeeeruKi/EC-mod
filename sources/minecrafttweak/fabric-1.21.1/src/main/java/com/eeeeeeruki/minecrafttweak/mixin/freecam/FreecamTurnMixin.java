package com.eeeeeeruki.minecrafttweak.mixin.freecam;

import com.eeeeeeruki.minecrafttweak.client.feature.Freecam;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** フリーカメラの間は、マウスで体ではなくカメラの向きを変える。 */
@Mixin(Entity.class)
public abstract class FreecamTurnMixin {
    @Inject(method = "turn", at = @At("HEAD"), cancellable = true)
    private void minecrafttweak$freecamTurn(double yaw, double pitch, CallbackInfo ci) {
        if (Freecam.turn(this, yaw, pitch)) {
            ci.cancel();
        }
    }
}
