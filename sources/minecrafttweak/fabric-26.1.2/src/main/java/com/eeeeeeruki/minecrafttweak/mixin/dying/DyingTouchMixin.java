package com.eeeeeeruki.minecrafttweak.mixin.dying;

import com.eeeeeeruki.minecrafttweak.feature.world.DyingHitboxFeature;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** 倒れているモブに、プレイヤーが触れた扱いにしない（スライムなどの、触れると痛い処理）。 */
@Mixin(Player.class)
public abstract class DyingTouchMixin {
    @Inject(method = "touch", at = @At("HEAD"), cancellable = true)
    private void minecrafttweak$dyingTouch(Entity entity, CallbackInfo ci) {
        if (DyingHitboxFeature.ghost(entity)) {
            ci.cancel();
        }
    }
}
