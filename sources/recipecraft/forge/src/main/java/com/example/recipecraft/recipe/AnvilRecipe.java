package com.example.recipecraft.recipe;

import com.google.gson.JsonObject;
import net.minecraft.core.NonNullList;
import net.minecraft.core.RegistryAccess;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.GsonHelper;
import net.minecraft.world.Container;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.world.item.crafting.Recipe;
import net.minecraft.world.item.crafting.RecipeSerializer;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraft.world.item.crafting.ShapedRecipe;
import net.minecraft.world.level.Level;

/**
 * 金床レシピ（RecipeCrafter 独自）。
 * <pre>
 * {
 *   "type": "recipecraft:anvil",
 *   "left":  { "item": "minecraft:iron_sword" },
 *   "right": { "item": "minecraft:diamond" },
 *   "right_count": 2,
 *   "result": { "item": "minecraft:diamond_sword" },
 *   "cost": 5
 * }
 * </pre>
 * 左の枠はスタックごと消費されるので、左に n 個置くと完成品も n 倍・右の必要数も n 倍になる。
 */
public class AnvilRecipe implements Recipe<Container> {
    private final ResourceLocation id;
    public final Ingredient left;
    public final Ingredient right;
    public final int rightCount;
    public final ItemStack result;
    public final int cost;

    public AnvilRecipe(ResourceLocation id, Ingredient left, Ingredient right, int rightCount, ItemStack result, int cost) {
        this.id = id;
        this.left = left;
        this.right = right;
        this.rightCount = rightCount;
        this.result = result;
        this.cost = cost;
    }

    @Override
    public boolean matches(Container container, Level level) {
        ItemStack r = container.getItem(1);
        return left.test(container.getItem(0)) && right.test(r) && r.getCount() >= rightCount;
    }

    @Override
    public ItemStack assemble(Container container, RegistryAccess access) {
        return result.copy();
    }

    @Override
    public boolean canCraftInDimensions(int width, int height) {
        return true;
    }

    @Override
    public ItemStack getResultItem(RegistryAccess access) {
        return result;
    }

    @Override
    public NonNullList<Ingredient> getIngredients() {
        return NonNullList.of(Ingredient.EMPTY, left, right);
    }

    @Override
    public ItemStack getToastSymbol() {
        return new ItemStack(Items.ANVIL);
    }

    /** レシピ本には出さない（金床にはレシピ本がないため）。 */
    @Override
    public boolean isSpecial() {
        return true;
    }

    @Override
    public ResourceLocation getId() {
        return id;
    }

    @Override
    public RecipeSerializer<?> getSerializer() {
        return ModRecipes.ANVIL_SERIALIZER.get();
    }

    @Override
    public RecipeType<?> getType() {
        return ModRecipes.ANVIL_TYPE.get();
    }

    public static class Serializer implements RecipeSerializer<AnvilRecipe> {
        @Override
        public AnvilRecipe fromJson(ResourceLocation id, JsonObject json) {
            Ingredient left = Ingredient.fromJson(GsonHelper.getNonNull(json, "left"));
            Ingredient right = Ingredient.fromJson(GsonHelper.getNonNull(json, "right"));
            int rightCount = Math.max(1, GsonHelper.getAsInt(json, "right_count", 1));
            ItemStack result = ShapedRecipe.itemStackFromJson(GsonHelper.getAsJsonObject(json, "result"));
            int cost = Math.max(1, GsonHelper.getAsInt(json, "cost", 1));
            return new AnvilRecipe(id, left, right, rightCount, result, cost);
        }

        @Override
        public AnvilRecipe fromNetwork(ResourceLocation id, FriendlyByteBuf buf) {
            Ingredient left = Ingredient.fromNetwork(buf);
            Ingredient right = Ingredient.fromNetwork(buf);
            int rightCount = buf.readVarInt();
            ItemStack result = buf.readItem();
            int cost = buf.readVarInt();
            return new AnvilRecipe(id, left, right, rightCount, result, cost);
        }

        @Override
        public void toNetwork(FriendlyByteBuf buf, AnvilRecipe recipe) {
            recipe.left.toNetwork(buf);
            recipe.right.toNetwork(buf);
            buf.writeVarInt(recipe.rightCount);
            buf.writeItem(recipe.result);
            buf.writeVarInt(recipe.cost);
        }
    }
}
