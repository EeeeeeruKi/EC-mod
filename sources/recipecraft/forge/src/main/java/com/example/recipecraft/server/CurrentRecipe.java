package com.example.recipecraft.server;

import com.example.recipecraft.compat.KubeRecipes;
import com.google.gson.JsonObject;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.item.crafting.Recipe;
import org.jetbrains.annotations.Nullable;

import java.util.Optional;

/**
 * 「今ゲーム内で使われている中身」のJSON。
 * KubeJS が変えた・足したレシピは、データパックのファイルとは中身が違う（ファイルが無いこともある）ので、
 * KubeJS が作ったJSONを使う。1.20.1 のレシピは実体からJSONに戻せないため、それ以外はファイルの中身。
 */
public final class CurrentRecipe {
    private CurrentRecipe() {
    }

    /** エディタで開くときのJSON。 */
    public static Optional<JsonObject> json(MinecraftServer server, ResourceLocation id, Recipe<?> recipe) {
        JsonObject made = KubeRecipes.get(server.getRecipeManager(), id);
        return made != null ? Optional.of(made.deepCopy()) : RecipeStore.readOriginal(server, id);
    }

    /** 自動IDのレシピを見分けるための、中身のJSON（分からなければ null）。 */
    @Nullable
    public static JsonObject content(MinecraftServer server, ResourceLocation id, Recipe<?> recipe) {
        return KubeRecipes.get(server.getRecipeManager(), id);
    }
}
