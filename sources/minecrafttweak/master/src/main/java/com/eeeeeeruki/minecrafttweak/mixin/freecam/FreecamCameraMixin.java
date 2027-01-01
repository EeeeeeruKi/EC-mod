package com.eeeeeeruki.minecrafttweak.mixin.freecam;

import com.eeeeeeruki.minecrafttweak.client.feature.Freecam;
import net.minecraft.client.Camera;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyVariable;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** フリーカメラの間、カメラの場所と向きを差しかえる（三人称の、後ろに下がる動きも止める）。 */
@Mixin(Camera.class)
public abstract class FreecamCameraMixin {
    @ModifyVariable(method = "setPosition(Lnet/minecraft/world/phys/Vec3;)V", at = @At("HEAD"), argsOnly = true)
    private Vec3 minecrafttweak$freecamPosition(Vec3 pos) {
        return Freecam.active() ? Freecam.position() : pos;
    }

//#if not FABRIC and not REFMAP
    @ModifyVariable(method = {"setRotation(FF)V", "setRotation(FFF)V"}, at = @At("HEAD"), argsOnly = true, ordinal = 0)
//#else
    @ModifyVariable(method = "setRotation(FF)V", at = @At("HEAD"), argsOnly = true, ordinal = 0)
//#endif
    private float minecrafttweak$freecamYaw(float yaw) {
        return Freecam.active() ? Freecam.yaw() : yaw;
    }

//#if not FABRIC and not REFMAP
    @ModifyVariable(method = {"setRotation(FF)V", "setRotation(FFF)V"}, at = @At("HEAD"), argsOnly = true, ordinal = 1)
//#else
    @ModifyVariable(method = "setRotation(FF)V", at = @At("HEAD"), argsOnly = true, ordinal = 1)
//#endif
    private float minecrafttweak$freecamPitch(float pitch) {
        return Freecam.active() ? Freecam.pitch() : pitch;
    }

    @Inject(method = "move", at = @At("HEAD"), cancellable = true)
    private void minecrafttweak$freecamMove(CallbackInfo ci) {
        if (Freecam.active()) {
            ci.cancel();
        }
    }
}
