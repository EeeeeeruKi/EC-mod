//#file-if XMAS
package com.eeeeeeruki.minecrafttweak.mixin.xmas;

import com.eeeeeeruki.minecrafttweak.core.ChristmasPeriod;
import net.minecraft.client.renderer.Sheets;
import net.minecraft.client.renderer.blockentity.ChestRenderer;
import net.minecraft.client.resources.model.Material;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.properties.ChestType;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** チェストのプレゼント箱の見た目を 12/31 まで（もとは 12/24〜26）。 */
@Mixin(ChestRenderer.class)
public abstract class XmasChestMixin {
    @Inject(method = "getMaterial", at = @At("HEAD"), cancellable = true)
    private void mt$christmas(BlockEntity blockEntity, ChestType type, CallbackInfoReturnable<Material> cir) {
        if (ChristmasPeriod.active()) {
            cir.setReturnValue(Sheets.chooseMaterial(blockEntity, type, true));
        }
    }
}
