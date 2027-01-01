//#file-if MC>=12005
package com.eeeeeeruki.minecrafttweak.mixin.arrow;

import com.eeeeeeruki.minecrafttweak.feature.world.ArrowPickupFeature;
import net.minecraft.core.component.DataComponents;
//#if MC>=12111
import net.minecraft.world.entity.projectile.arrow.AbstractArrow;
//#else
import net.minecraft.world.entity.projectile.AbstractArrow;
//#endif
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** ストレイなどの矢には効果が付いていて、そのまま拾うと「ふつうの矢」なのに重ならない。効果を外して、ふつうの矢にする。 */
@Mixin(AbstractArrow.class)
public abstract class ArrowItemMixin {
    @Inject(method = "getPickupItem", at = @At("RETURN"))
    private void minecrafttweak$plainArrow(CallbackInfoReturnable<ItemStack> cir) {
        ItemStack stack = cir.getReturnValue(); // 写しなので、変えても飛んでいる矢には影響しない
        if (ArrowPickupFeature.on() && stack != null && stack.is(Items.ARROW)) {
            stack.remove(DataComponents.POTION_CONTENTS);
        }
    }
}
