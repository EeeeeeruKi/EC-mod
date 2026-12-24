package com.example.recipecraft.mixin;

import com.example.recipecraft.client.RecipeMarks;
import mezz.jei.api.gui.builder.ITooltipBuilder;
import mezz.jei.api.gui.ingredient.IRecipeSlotView;
import mezz.jei.api.recipe.RecipeIngredientRole;
import net.minecraft.network.chat.Component;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.List;

/**
 * JEI の完成品のツールチップ（「○○によるレシピ」を出している所）に、RecipeCrafter で変えたレシピなら1行足す。
 * JEI は「レシピIDの名前空間」しか見ないので、minecraft:stick のような元のIDのまま変えたレシピには何も出ないため。
 * JEI の作りが変わって見つからなければ、何もしない（require = 0）。
 */
@Pseudo
@Mixin(targets = "mezz.jei.library.gui.recipes.OutputSlotTooltipCallback", remap = false)
public abstract class JeiOutputTooltipMixin {
    @Inject(method = "onRichTooltip", at = @At("HEAD"), remap = false, require = 0)
    private void recipecraft$onRichTooltip(IRecipeSlotView slot, ITooltipBuilder tooltip, CallbackInfo ci) {
        if (slot.getRole() == RecipeIngredientRole.OUTPUT && RecipeMarks.showInJei(this)) {
            tooltip.add(RecipeMarks.label());
        }
    }

    /** 古い JEI 用。 */
    @Inject(method = "onTooltip", at = @At("HEAD"), remap = false, require = 0)
    private void recipecraft$onTooltip(IRecipeSlotView slot, List<Component> tooltip, CallbackInfo ci) {
        if (!RecipeMarks.hasRichTooltip(this) && slot.getRole() == RecipeIngredientRole.OUTPUT && RecipeMarks.showInJei(this)) {
            tooltip.add(RecipeMarks.label());
        }
    }
}
