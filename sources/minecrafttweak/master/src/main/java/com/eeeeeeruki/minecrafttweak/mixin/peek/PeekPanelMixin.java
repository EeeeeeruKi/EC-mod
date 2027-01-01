package com.eeeeeeruki.minecrafttweak.mixin.peek;

import com.eeeeeeruki.minecrafttweak.client.feature.InventoryPeek;
import net.minecraft.client.gui.screens.inventory.CreativeModeInventoryScreen;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** 押している間だけ開いたインベントリの、枠を描いている間を覚える（その間の画像が半透明になる）。 */
@Mixin({InventoryScreen.class, CreativeModeInventoryScreen.class})
public abstract class PeekPanelMixin {
//#if MC>=260100
    @Inject(method = "extractBackground", at = @At("HEAD"))
//#else
    @Inject(method = "renderBg", at = @At("HEAD"))
//#endif
    private void minecrafttweak$peekPanelStart(CallbackInfo ci) {
        InventoryPeek.startPanel(this);
    }

//#if MC>=260100
    @Inject(method = "extractBackground", at = @At("RETURN"))
//#else
    @Inject(method = "renderBg", at = @At("RETURN"))
//#endif
    private void minecrafttweak$peekPanelEnd(CallbackInfo ci) {
        InventoryPeek.endPanel(this);
    }
}
