package com.example.recipecraft.mixin;

import com.example.recipecraft.client.RecipeMarks;
import net.minecraft.client.gui.screens.inventory.tooltip.ClientTooltipComponent;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.List;

/** EMI の完成品のツールチップに、RecipeCrafter で変えた・作ったレシピなら「RecipeCrafterによるレシピ」を足す。 */
@Pseudo
@Mixin(targets = "dev.emi.emi.api.widget.SlotWidget", remap = false)
public abstract class EmiSlotTooltipMixin {
    @Inject(method = "addSlotTooltip", at = @At("HEAD"), remap = false, require = 0)
    private void recipecraft$addSlotTooltip(List<ClientTooltipComponent> list, CallbackInfo ci) {
        if (RecipeMarks.showInEmi(this)) {
            list.add(ClientTooltipComponent.create(RecipeMarks.label().getVisualOrderText()));
        }
    }
}
