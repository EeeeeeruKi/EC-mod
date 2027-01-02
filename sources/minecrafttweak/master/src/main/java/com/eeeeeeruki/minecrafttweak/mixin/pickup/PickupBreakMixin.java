//#file-if PICKPRIO
package com.eeeeeeruki.minecrafttweak.mixin.pickup;

import com.eeeeeeruki.minecrafttweak.server.pickup.PickupPriority;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.level.ServerPlayerGameMode;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;

@Mixin(ServerPlayerGameMode.class)
public abstract class PickupBreakMixin {
    @Shadow
    @Final
    protected ServerPlayer player;

    @Inject(method = "destroyBlock", at = @At("HEAD"))
    private void minecrafttweak$begin(BlockPos pos, CallbackInfoReturnable<Boolean> cir) {
        PickupPriority.push(player.getUUID());
    }

    @Inject(method = "destroyBlock", at = @At("RETURN"))
    private void minecrafttweak$end(BlockPos pos, CallbackInfoReturnable<Boolean> cir) {
        PickupPriority.pop();
    }
}
