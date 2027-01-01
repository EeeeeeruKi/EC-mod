package com.eeeeeeruki.minecrafttweak.mixin.dying;

import com.eeeeeeruki.minecrafttweak.feature.world.DyingHitboxFeature;
import net.minecraft.world.entity.boss.enderdragon.EnderDragonPart;
import net.minecraft.world.entity.boss.enderdragon.EnderDragon;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** エンダードラゴンは体の部品ごとに判定があるので、部品の側もなくす。 */
@Mixin(EnderDragonPart.class)
public abstract class DyingDragonPartMixin {
    @Shadow
    @Final
    public EnderDragon parentMob;

    @Inject(method = "isPickable", at = @At("HEAD"), cancellable = true)
    private void minecrafttweak$dyingPart(CallbackInfoReturnable<Boolean> cir) {
        if (DyingHitboxFeature.ghost(parentMob)) {
            cir.setReturnValue(false);
        }
    }
}
