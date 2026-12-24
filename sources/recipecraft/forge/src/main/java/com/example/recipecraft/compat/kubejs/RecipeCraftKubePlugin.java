package com.example.recipecraft.compat.kubejs;

import com.example.recipecraft.RecipeCraft;
import com.example.recipecraft.compat.KubeRecipes;
import com.google.gson.JsonObject;
import dev.latvian.mods.kubejs.KubeJSPlugin;
import dev.latvian.mods.kubejs.recipe.RecipeJS;
import dev.latvian.mods.kubejs.recipe.RecipesEventJS;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.crafting.Recipe;
import net.minecraft.world.item.crafting.RecipeManager;

import java.util.HashMap;
import java.util.Map;

/** KubeJS が入っているときだけ、KubeJS に読み込まれる（kubejs.plugins.txt）。 */
public class RecipeCraftKubePlugin extends KubeJSPlugin {
    /** KubeJS がレシピを作り終えた直後。ここでしか、スクリプトで作った・変えたレシピのJSONは手に入らない。 */
    @Override
    public void injectRuntimeRecipes(RecipesEventJS event, RecipeManager manager,
                                     Map<ResourceLocation, Recipe<?>> recipesByName) {
        try {
            Map<ResourceLocation, JsonObject> recipes = new HashMap<>();
            for (RecipeJS recipe : event.originalRecipes.values()) {
                if (!recipe.removed && recipe.hasChanged()) {
                    add(recipes, recipe, recipesByName);
                }
            }
            for (RecipeJS recipe : event.addedRecipes) {
                if (!recipe.removed) {
                    add(recipes, recipe, recipesByName);
                }
            }
            KubeRecipes.put(manager, recipes);
        } catch (RuntimeException | LinkageError e) {
            RecipeCraft.LOGGER.error("Could not read the recipes made by KubeJS", e);
        }
    }

    private static void add(Map<ResourceLocation, JsonObject> recipes, RecipeJS recipe,
                            Map<ResourceLocation, Recipe<?>> recipesByName) {
        ResourceLocation id = recipe.getOrCreateId();
        if (recipe.json != null && recipesByName.containsKey(id)) {
            recipes.put(id, recipe.json.deepCopy());
        }
    }
}
