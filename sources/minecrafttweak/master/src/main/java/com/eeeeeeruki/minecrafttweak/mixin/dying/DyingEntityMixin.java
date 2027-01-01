package com.eeeeeeruki.minecrafttweak.mixin.dying;

import com.eeeeeeruki.minecrafttweak.feature.world.DyingHitboxFeature;
//#if MC<12102
import net.minecraft.core.BlockPos;
//#endif
import net.minecraft.world.entity.Entity;
//#if MC<12102
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
//#if MC>=11700
import net.minecraft.world.level.block.state.BlockState;
//#endif
//#endif
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
//#if MC<12102
import org.spongepowered.asm.mixin.injection.Redirect;
//#endif
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** 倒れているモブを、ブロックが「乗った・落ちてきた・中に入った」と数えないようにする。 */
@Mixin(Entity.class)
public abstract class DyingEntityMixin {
    /** 畑や亀の卵に落ちたとき（ほかのmodの畑も同じところを通る）。落ちた高さは、ふつうの着地と同じように0に戻す。 */
    @Inject(method = "checkFallDamage", at = @At("HEAD"), cancellable = true)
    private void minecrafttweak$dyingFall(CallbackInfo ci) {
        Entity self = (Entity) (Object) this;
        if (DyingHitboxFeature.ghost(self)) {
            self.resetFallDistance();
            ci.cancel();
        }
    }

//#if MC>=12102
    /** 1.21.2 からは、乗ったときと中に入ったときの処理が、ここにまとまっている。 */
    @Inject(method = "applyEffectsFromBlocks*", at = @At("HEAD"), cancellable = true)
    private void minecrafttweak$dyingInside(CallbackInfo ci) {
        if (DyingHitboxFeature.ghost((Entity) (Object) this)) {
            ci.cancel();
        }
    }
//#else
//#if MC>=11700
    @Redirect(method = "move", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/level/block/Block;stepOn(Lnet/minecraft/world/level/Level;Lnet/minecraft/core/BlockPos;Lnet/minecraft/world/level/block/state/BlockState;Lnet/minecraft/world/entity/Entity;)V"))
    private void minecrafttweak$dyingStep(Block block, Level level, BlockPos pos, BlockState state, Entity entity) {
        if (!DyingHitboxFeature.ghost(entity)) {
            block.stepOn(level, pos, state, entity);
        }
    }
//#else
    @Redirect(method = "move", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/level/block/Block;stepOn(Lnet/minecraft/world/level/Level;Lnet/minecraft/core/BlockPos;Lnet/minecraft/world/entity/Entity;)V"))
    private void minecrafttweak$dyingStep(Block block, Level level, BlockPos pos, Entity entity) {
        if (!DyingHitboxFeature.ghost(entity)) {
            block.stepOn(level, pos, entity);
        }
    }
//#endif

    @Inject(method = "checkInsideBlocks", at = @At("HEAD"), cancellable = true)
    private void minecrafttweak$dyingInside(CallbackInfo ci) {
        if (DyingHitboxFeature.ghost((Entity) (Object) this)) {
            ci.cancel();
        }
    }
//#endif

    /** 感圧板とトリップワイヤー。 */
    @Inject(method = "isIgnoringBlockTriggers", at = @At("HEAD"), cancellable = true)
    private void minecrafttweak$dyingTriggers(CallbackInfoReturnable<Boolean> cir) {
        if (DyingHitboxFeature.ghost((Entity) (Object) this)) {
            cir.setReturnValue(true);
        }
    }
}
