//#file-if XMAS
package com.eeeeeeruki.minecrafttweak.mixin.xmas;

import com.eeeeeeruki.minecrafttweak.core.ChristmasPeriod;
import net.minecraft.client.renderer.Sheets;
import net.minecraft.client.resources.model.Material;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.properties.ChestType;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Coerce;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Quark のチェスト（Lootr 版も）をプレゼント箱の見た目にする。 */
@Pseudo
@Mixin(targets = {
        "org.violetmoon.quark.content.building.client.render.be.VariantChestRenderer",
        "org.violetmoon.quark.integration.lootr.client.LootrVariantChestRenderer"
}, remap = false)
public abstract class XmasQuarkChestMixin {
    @Inject(method = "getMaterial", at = @At("HEAD"), cancellable = true, remap = false, require = 0)
    private void mt$christmas(@Coerce BlockEntity blockEntity, ChestType type, CallbackInfoReturnable<Material> cir) {
        if (ChristmasPeriod.chests()) {
            cir.setReturnValue(Sheets.chooseMaterial(blockEntity, type, true));
        }
    }
}
