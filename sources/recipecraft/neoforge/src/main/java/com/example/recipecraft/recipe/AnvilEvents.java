package com.example.recipecraft.recipe;

import com.example.recipecraft.RecipeCraft;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.RecipeHolder;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.AnvilUpdateEvent;

/** 金床に置かれたアイテムが金床レシピに合えば、完成品とコストを差し替える。 */
@EventBusSubscriber(modid = RecipeCraft.MODID)
public final class AnvilEvents {
    private AnvilEvents() {
    }

    @SubscribeEvent
    public static void onAnvilUpdate(AnvilUpdateEvent event) {
        Player player = event.getPlayer();
        ItemStack left = event.getLeft();
        ItemStack right = event.getRight();
        if (player == null || left.isEmpty() || right.isEmpty()) {
            return;
        }

        for (RecipeHolder<AnvilRecipe> holder : player.level().getRecipeManager().getAllRecipesFor(ModRecipes.ANVIL_TYPE.get())) {
            AnvilRecipe recipe = holder.value();
            if (!recipe.left.test(left) || !recipe.right.test(right)) {
                continue;
            }
            // 左はスタックごと消費されるので、個数分まとめて作る
            int n = left.getCount();
            int needRight = recipe.rightCount * n;
            ItemStack out = recipe.result.copy();
            out.setCount(recipe.result.getCount() * n);
            if (right.getCount() < needRight || out.getCount() > out.getMaxStackSize()) {
                continue;
            }

            String name = event.getName();
            if (name != null && !name.isBlank() && !name.equals(out.getHoverName().getString())) {
                out.set(DataComponents.CUSTOM_NAME, Component.literal(name));
            }
            event.setOutput(out);
            event.setCost(recipe.cost);
            event.setMaterialCost(needRight);
            return;
        }
    }
}
