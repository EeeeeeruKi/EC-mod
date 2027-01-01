package com.eeeeeeruki.minecrafttweak.mixin.peek;

import com.eeeeeeruki.minecrafttweak.client.feature.InventoryPeek;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** 押しっぱなしのキー（Tab や スペース）が、画面のボタンを動かさないようにする。 */
@Mixin(AbstractContainerScreen.class)
public abstract class PeekScreenMixin {
    @Inject(method = "keyPressed", at = @At("HEAD"), cancellable = true)
    private void minecrafttweak$peekKey(net.minecraft.client.input.KeyEvent event, CallbackInfoReturnable<Boolean> cir) {
        if (InventoryPeek.swallows(event)) {
            cir.setReturnValue(true);
        }
    }
}
