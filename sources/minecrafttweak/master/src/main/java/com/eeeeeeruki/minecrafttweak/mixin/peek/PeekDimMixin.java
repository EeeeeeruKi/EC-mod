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
//#if MC>=260100
    @Inject(method = "extractTransparentBackground", at = @At("HEAD"), cancellable = true)
//#elif MC>=12002
    @Inject(method = "renderTransparentBackground", at = @At("HEAD"), cancellable = true)
//#elif MC>=12000
    @Inject(method = "renderBackground", at = @At("HEAD"), cancellable = true)
//#else
    @Inject(method = "renderBackground(Lcom/mojang/blaze3d/vertex/PoseStack;)V", at = @At("HEAD"), cancellable = true)
//#endif
    private void minecrafttweak$peekDim(CallbackInfo ci) {
        if (InventoryPeek.peeking(this)) {
            ci.cancel();
        }
    }
}
