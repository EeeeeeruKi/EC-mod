//#file-if PICKPRIO
package com.eeeeeeruki.minecrafttweak.mixin.pickup;

import com.eeeeeeruki.minecrafttweak.server.pickup.PickupPriority;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;

@Mixin(ItemEntity.class)
public abstract class PickupTouchMixin {
    @Inject(method = "playerTouch", at = @At("HEAD"), cancellable = true)
    private void minecrafttweak$priority(Player player, CallbackInfo ci) {
        if (PickupPriority.blocked((ItemEntity) (Object) this, player)) {
            ci.cancel();
        }
    }
}
