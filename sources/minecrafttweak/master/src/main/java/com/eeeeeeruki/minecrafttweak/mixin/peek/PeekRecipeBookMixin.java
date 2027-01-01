package com.eeeeeeruki.minecrafttweak.mixin.peek;

import com.eeeeeeruki.minecrafttweak.client.feature.InventoryPeek;
import net.minecraft.client.gui.screens.recipebook.RecipeBookComponent;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** 押している間だけ開いたインベントリでは、レシピ本の枠も半透明にする。 */
@Mixin(RecipeBookComponent.class)
public abstract class PeekRecipeBookMixin {
//#if MC>=260100
    @Inject(method = "extractRenderState", at = @At("HEAD"))
//#else
    @Inject(method = "render", at = @At("HEAD"))
//#endif
    private void minecrafttweak$peekBookStart(CallbackInfo ci) {
        InventoryPeek.startPanel(null);
    }

//#if MC>=260100
    @Inject(method = "extractRenderState", at = @At("RETURN"))
//#else
    @Inject(method = "render", at = @At("RETURN"))
//#endif
    private void minecrafttweak$peekBookEnd(CallbackInfo ci) {
        InventoryPeek.endPanel(null);
    }
}
