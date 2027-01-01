package com.eeeeeeruki.minecrafttweak.mixin.peek;

import com.eeeeeeruki.minecrafttweak.client.feature.InventoryPeek;
import net.minecraft.client.gui.screens.Screen;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** 押している間だけ開いたインベントリは、後ろを暗くしない。 */
@Mixin(Screen.class)
public abstract class PeekDimMixin {
    @Inject(method = "renderBackground(Lcom/mojang/blaze3d/vertex/PoseStack;)V", at = @At("HEAD"), cancellable = true)
    private void minecrafttweak$peekDim(CallbackInfo ci) {
        if (InventoryPeek.peeking(this)) {
            ci.cancel();
        }
    }
}
