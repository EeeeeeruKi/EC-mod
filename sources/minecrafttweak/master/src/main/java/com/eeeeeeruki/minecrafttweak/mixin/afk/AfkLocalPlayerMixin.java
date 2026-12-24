//#file-if AFK
package com.eeeeeeruki.minecrafttweak.mixin.afk;

import com.eeeeeeruki.minecrafttweak.client.afk.AfkClient;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** AFK状態のあいだは、落ちる・流される・ピストンに押されるもふくめて、その場から動かない。 */
@Mixin(LocalPlayer.class)
public abstract class AfkLocalPlayerMixin {
    @Inject(method = "move", at = @At("HEAD"), cancellable = true)
    private void minecrafttweak$afkFixed(MoverType type, Vec3 movement, CallbackInfo ci) {
        if (AfkClient.selfAway()) {
            ((LocalPlayer) (Object) this).setDeltaMovement(Vec3.ZERO);
            ci.cancel();
        }
    }
}
