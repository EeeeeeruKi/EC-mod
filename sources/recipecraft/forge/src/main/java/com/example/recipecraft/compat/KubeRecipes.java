package com.example.recipecraft.compat;

import com.google.gson.JsonObject;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.crafting.RecipeManager;
import org.jetbrains.annotations.Nullable;

import java.util.Map;
import java.util.WeakHashMap;

/**
 * KubeJS のスクリプトが変えた・足したレシピのJSON（{@code compat.kubejs} のプラグインが、読み込みのたびに入れる）。
 * KubeJS のクラスは使っていないので、KubeJS が無くても読み込める。
 */
public final class KubeRecipes {
    /** /reload で RecipeManager が新しくなるので、それぞれ別に覚える。 */
    private static final Map<RecipeManager, Map<ResourceLocation, JsonObject>> BY_MANAGER = new WeakHashMap<>();

    private KubeRecipes() {
    }

    public static synchronized void put(RecipeManager manager, Map<ResourceLocation, JsonObject> recipes) {
        BY_MANAGER.put(manager, recipes);
    }

    /** KubeJS が触っていないレシピなら null。 */
    @Nullable
    public static synchronized JsonObject get(RecipeManager manager, ResourceLocation id) {
        Map<ResourceLocation, JsonObject> recipes = BY_MANAGER.get(manager);
        return recipes == null ? null : recipes.get(id);
    }
}
