package com.example.recipecraft.client.sync;

import mezz.jei.api.constants.RecipeTypes;
import mezz.jei.api.recipe.IRecipeManager;
import mezz.jei.api.recipe.RecipeType;
import mezz.jei.api.runtime.IJeiRuntime;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.crafting.CraftingRecipe;
import net.minecraft.world.item.crafting.Recipe;
import net.minecraft.world.item.crafting.RecipeHolder;
import net.minecraft.world.item.crafting.SmeltingRecipe;
import net.minecraft.world.item.crafting.BlastingRecipe;
import net.minecraft.world.item.crafting.SmokingRecipe;
import net.minecraft.world.item.crafting.CampfireCookingRecipe;
import net.minecraft.world.item.crafting.StonecutterRecipe;
import net.minecraft.world.item.crafting.SmithingRecipe;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** JEI の公式API（IRecipeManager）で、変更のあったレシピだけを隠す／追加する。 */
final class JeiBridge {
    static volatile IJeiRuntime runtime;
    /**
     * 1.21 の RecipeHolder は「IDが同じなら同じレシピ」と判定される。JEI は隠したレシピも一覧に残したまま重複を除くので、
     * 同じIDで追加すると新しいほうが捨てられて、レシピが消えたように見える。
     * そのため、一度隠したIDは、JEI に渡すときだけ別のIDにする。
     */
    private static final Map<ResourceLocation, RecipeHolder<?>> SHOWN = new HashMap<>();
    private static final Set<ResourceLocation> HIDDEN = new HashSet<>();
    private static int serial;

    private JeiBridge() {
    }

    static void setRuntime(IJeiRuntime value) {
        SHOWN.clear();
        HIDDEN.clear();
        runtime = value;
    }

    static boolean isReady() {
        return runtime != null;
    }

    static boolean isSearchFocused() {
        return runtime != null && runtime.getIngredientListOverlay().hasKeyboardFocus();
    }

    static void apply(ClientRecipeSync.Change change) {
        IRecipeManager manager = runtime.getRecipeManager();
        hide(manager, change.old());
        add(manager, change.added());
    }

    @SuppressWarnings({"unchecked", "rawtypes"})
    private static void hide(IRecipeManager manager, List<RecipeHolder<?>> recipes) {
        for (RecipeHolder<?> original : recipes) {
            RecipeHolder<?> shown = SHOWN.remove(original.id());
            RecipeHolder<?> recipe = shown != null ? shown : original;
            RecipeType type = typeOf(manager, recipe.value());
            if (type != null) {
                HIDDEN.add(original.id());
                manager.hideRecipes(type, List.of(recipe));
            }
        }
    }

    @SuppressWarnings({"unchecked", "rawtypes"})
    private static void add(IRecipeManager manager, List<RecipeHolder<?>> recipes) {
        // 種類ごとにまとめて追加する
        List<RecipeType> types = new ArrayList<>();
        List<List<RecipeHolder<?>>> groups = new ArrayList<>();
        for (RecipeHolder<?> recipe : recipes) {
            RecipeType type = typeOf(manager, recipe.value());
            if (type == null) {
                continue;
            }
            int index = types.indexOf(type);
            if (index < 0) {
                types.add(type);
                groups.add(new ArrayList<>());
                index = types.size() - 1;
            }
            groups.get(index).add(shownAs(recipe));
        }
        for (int i = 0; i < types.size(); i++) {
            manager.addRecipes(types.get(i), groups.get(i));
        }
    }

    private static RecipeHolder<?> shownAs(RecipeHolder<?> recipe) {
        if (!HIDDEN.contains(recipe.id())) {
            return recipe;
        }
        RecipeHolder<?> shown = new RecipeHolder<>(recipe.id().withSuffix("/recipecraft_" + ++serial), recipe.value());
        SHOWN.put(recipe.id(), shown);
        return shown;
    }

    /** このレシピを表示する JEI のカテゴリ。無いもの（金床レシピなど）は null。 */
    @SuppressWarnings("rawtypes")
    private static RecipeType typeOf(IRecipeManager manager, Recipe<?> recipe) {
        if (recipe instanceof CraftingRecipe && recipe.getType() == net.minecraft.world.item.crafting.RecipeType.CRAFTING) return RecipeTypes.CRAFTING;
        if (recipe instanceof SmeltingRecipe) return RecipeTypes.SMELTING;
        if (recipe instanceof BlastingRecipe) return RecipeTypes.BLASTING;
        if (recipe instanceof SmokingRecipe) return RecipeTypes.SMOKING;
        if (recipe instanceof CampfireCookingRecipe) return RecipeTypes.CAMPFIRE_COOKING;
        if (recipe instanceof StonecutterRecipe) return RecipeTypes.STONECUTTING;
        if (recipe instanceof SmithingRecipe) return RecipeTypes.SMITHING;
        if (moddedFor != runtime) {
            moddedFor = runtime;
            MODDED.clear();
        }
        return MODDED.computeIfAbsent(recipe.getType(), t -> java.util.Optional.ofNullable(findModded(manager, recipe))).orElse(null);
    }

    /** ほかのmodのレシピ種類 → JEI のカテゴリ。調べた結果を覚えておく（JEI が作り直されたら忘れる）。 */
    private static final java.util.Map<net.minecraft.world.item.crafting.RecipeType<?>, java.util.Optional<RecipeType<?>>> MODDED =
            new java.util.HashMap<>();
    private static IJeiRuntime moddedFor;

    /**
     * ほかのmodのレシピのカテゴリを探す。カテゴリのIDがレシピの種類のIDと同じならそれ
     * （create:mixing など）。違うときは、同じmodで、同じ種類のレシピが入っているカテゴリ（create:splashing → create:fan_washing など）。
     */
    @SuppressWarnings({"unchecked", "rawtypes"})
    private static RecipeType<?> findModded(IRecipeManager manager, Recipe<?> recipe) {
        net.minecraft.resources.ResourceLocation id = net.minecraft.core.registries.BuiltInRegistries.RECIPE_TYPE.getKey(recipe.getType());
        if (id == null) {
            return null;
        }
        RecipeType<?> found = null;
        for (var category : manager.createRecipeCategoryLookup().includeHidden().get().toList()) {
            RecipeType jei = category.getRecipeType();
            if (!jei.getRecipeClass().isAssignableFrom(RecipeHolder.class)) {
                continue;
            }
            if (jei.getUid().equals(id)) {
                return jei;
            }
            if (found == null && jei.getUid().getNamespace().equals(id.getNamespace())) {
                Object first = manager.createRecipeLookup(jei).includeHidden().get().findFirst().orElse(null);
                if (first instanceof RecipeHolder<?> h && h.value().getType() == recipe.getType()) {
                    found = jei;
                }
            }
        }
        return found;
    }
}
