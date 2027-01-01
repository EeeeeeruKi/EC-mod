package com.eeeeeeruki.minecrafttweak.mixin.peek;

import com.eeeeeeruki.minecrafttweak.client.feature.InventoryPeek;
import net.minecraft.client.gui.components.EditBox;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** 検索欄などに文字を入力している間は、歩かないようにする。 */
@Mixin(EditBox.class)
public abstract class PeekTextFieldMixin {
//#if MC>=260100
    @Inject(method = "extractWidgetRenderState", at = @At("HEAD"))
//#elif MC>=11904
    @Inject(method = "renderWidget", at = @At("HEAD"))
//#else
    @Inject(method = "renderButton", at = @At("HEAD"))
//#endif
    private void minecrafttweak$peekTyping(CallbackInfo ci) {
        EditBox self = (EditBox) (Object) this;
        if (self.isVisible() && self.canConsumeInput()) {
            InventoryPeek.onTextField();
        }
    }
}
