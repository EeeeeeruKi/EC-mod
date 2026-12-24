package com.example.recipecraft.server;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.mojang.serialization.JsonOps;
import net.minecraft.resources.RegistryOps;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.item.crafting.Recipe;
import net.minecraft.world.item.crafting.RecipeHolder;
import org.jetbrains.annotations.Nullable;

import java.util.Optional;
import java.util.Set;

/**
 * 「今ゲーム内で使われている中身」のJSON。
 * KubeJS などが変えた・足したレシピは、データパックのファイルとは中身が違う（ファイルが無いこともある）ので、
 * レシピの実体から作る。
 */
public final class CurrentRecipe {
    /** この項目だけなら、KubeJS 用の形ではなくバニラの形で書ける。 */
    private static final Set<String> PLAIN_KEYS =
            Set.of("type", "group", "category", "pattern", "key", "ingredients", "result", "show_notification");

    private CurrentRecipe() {
    }

    /** エディタで開くときのJSON。実体があって、ファイルのままなら、ファイルの書き方をそのまま使う。 */
    public static Optional<JsonObject> json(MinecraftServer server, ResourceLocation id, RecipeHolder<?> recipe) {
        JsonObject now = encode(server, recipe);
        Optional<JsonObject> file = RecipeStore.readOriginal(server, id);
        if (now == null) {
            return file;
        }
        if (file.isPresent()) {
            try {
                Optional<RecipeHolder<?>> parsed = RecipeStore.parse(server, id, file.get());
                if (parsed.isPresent() && now.equals(encode(server, parsed.get()))) {
                    return file;
                }
            } catch (RuntimeException e) {
                // ファイルのほうが読めない。実体から作ったものを使う
            }
        }
        return Optional.of(simplify(now));
    }

    /** 自動IDのレシピを見分けるための、中身のJSON（作れなければ null）。 */
    @Nullable
    public static JsonObject content(MinecraftServer server, ResourceLocation id, RecipeHolder<?> recipe) {
        return encode(server, recipe);
    }

    @Nullable
    private static JsonObject encode(MinecraftServer server, RecipeHolder<?> recipe) {
        try {
            JsonElement json = Recipe.CODEC.encodeStart(
                    RegistryOps.create(JsonOps.INSTANCE, server.registryAccess()), recipe.value()).result().orElse(null);
            return json != null && json.isJsonObject() ? json.getAsJsonObject() : null;
        } catch (RuntimeException e) {
            return null; // 書き出しに対応していないレシピ
        }
    }

    /** KubeJS の作業台レシピで、KubeJS だけの機能を使っていないものは、作業台モードで開けるようにバニラの形にする。 */
    private static JsonObject simplify(JsonObject json) {
        String type = json.get("type").getAsString();
        boolean shaped = type.equals("kubejs:shaped");
        if ((shaped || type.equals("kubejs:shapeless")) && PLAIN_KEYS.containsAll(json.keySet())) {
            json.addProperty("type", shaped ? "minecraft:crafting_shaped" : "minecraft:crafting_shapeless");
        }
        return json;
    }
}
