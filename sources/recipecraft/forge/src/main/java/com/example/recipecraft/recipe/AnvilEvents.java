package com.example.recipecraft.recipe;

import com.example.recipecraft.RecipeCraft;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.event.AnvilUpdateEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/** 金床に置かれたアイテムが金床レシピに合えば、完成品とコストを差し替える。 */
@Mod.EventBusSubscriber(modid = RecipeCraft.MODID)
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

        for (AnvilRecipe recipe : player.level().getRecipeManager().getAllRecipesFor(ModRecipes.ANVIL_TYPE.get())) {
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
                out.setHoverName(Component.literal(name));
            }
            event.setOutput(out);
            event.setCost(recipe.cost);
            event.setMaterialCost(needRight);
            return;
        }
    }
}
