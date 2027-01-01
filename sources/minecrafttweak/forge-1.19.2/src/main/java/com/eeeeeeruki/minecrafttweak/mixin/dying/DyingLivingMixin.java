package com.eeeeeeruki.minecrafttweak.mixin.dying;

import com.eeeeeeruki.minecrafttweak.feature.world.DyingHitboxFeature;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** 倒れているモブを、攻撃や矢が通りぬけ、ほかのエンティティを押さず、ブロックを置くじゃまもしないようにする。 */
@Mixin(LivingEntity.class)
public abstract class DyingLivingMixin {
    @Unique
    private boolean minecrafttweak$ghost;

    @Inject(method = "baseTick", at = @At("HEAD"))
    private void minecrafttweak$dyingTick(CallbackInfo ci) {
        LivingEntity self = (LivingEntity) (Object) this;
        boolean ghost = DyingHitboxFeature.ghost(self);
        if (ghost != minecrafttweak$ghost) { // 生き返るモブもいるので、変わったときに両方向で直す
            minecrafttweak$ghost = ghost;
            self.blocksBuilding = !ghost;
        }
    }

    @Inject(method = "isPickable", at = @At("HEAD"), cancellable = true)
    private void minecrafttweak$dyingPick(CallbackInfoReturnable<Boolean> cir) {
        if (DyingHitboxFeature.ghost((LivingEntity) (Object) this)) {
            cir.setReturnValue(false);
        }
    }

    @Inject(method = "isPushable", at = @At("HEAD"), cancellable = true)
    private void minecrafttweak$dyingPushable(CallbackInfoReturnable<Boolean> cir) {
        if (DyingHitboxFeature.ghost((LivingEntity) (Object) this)) {
            cir.setReturnValue(false);
        }
    }

    @Inject(method = "pushEntities", at = @At("HEAD"), cancellable = true)
    private void minecrafttweak$dyingPush(CallbackInfo ci) {
        if (DyingHitboxFeature.ghost((LivingEntity) (Object) this)) {
            ci.cancel();
        }
    }
}
