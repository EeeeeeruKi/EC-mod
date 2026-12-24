package com.example.recipecraft.recipe;

import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.NonNullList;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.util.ExtraCodecs;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.world.item.crafting.Recipe;
import net.minecraft.world.item.crafting.RecipeInput;
import net.minecraft.world.item.crafting.RecipeSerializer;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraft.world.level.Level;

/**
 * 金床レシピ（RecipeCrafter 独自）。
 * <pre>
 * {
 *   "type": "recipecraft:anvil",
 *   "left":  { "item": "minecraft:iron_sword" },
 *   "right": { "item": "minecraft:diamond" },
 *   "right_count": 2,
 *   "result": { "id": "minecraft:diamond_sword" },
 *   "cost": 5
 * }
 * </pre>
 * 左の枠はスタックごと消費されるので、左に n 個置くと完成品も n 倍・右の必要数も n 倍になる。
 */
public class AnvilRecipe implements Recipe<AnvilRecipe.Input> {
    /** 金床の入力（0=左, 1=右）。 */
    public record Input(ItemStack left, ItemStack right) implements RecipeInput {
        @Override
        public ItemStack getItem(int index) {
            return index == 0 ? left : right;
        }

        @Override
        public int size() {
            return 2;
        }
    }

    public final Ingredient left;
    public final Ingredient right;
    public final int rightCount;
    public final ItemStack result;
    public final int cost;

    public AnvilRecipe(Ingredient left, Ingredient right, int rightCount, ItemStack result, int cost) {
        this.left = left;
        this.right = right;
        this.rightCount = rightCount;
        this.result = result;
        this.cost = cost;
    }

    @Override
    public boolean matches(Input input, Level level) {
        return left.test(input.left()) && right.test(input.right()) && input.right().getCount() >= rightCount;
    }

    @Override
    public ItemStack assemble(Input input, HolderLookup.Provider registries) {
        return result.copy();
    }

    @Override
    public boolean canCraftInDimensions(int width, int height) {
        return true;
    }

    @Override
    public ItemStack getResultItem(HolderLookup.Provider registries) {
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
    public RecipeSerializer<?> getSerializer() {
        return ModRecipes.ANVIL_SERIALIZER.get();
    }

    @Override
    public RecipeType<?> getType() {
        return ModRecipes.ANVIL_TYPE.get();
    }

    public static class Serializer implements RecipeSerializer<AnvilRecipe> {
        private static final MapCodec<AnvilRecipe> CODEC = RecordCodecBuilder.mapCodec(i -> i.group(
                Ingredient.CODEC_NONEMPTY.fieldOf("left").forGetter(r -> r.left),
                Ingredient.CODEC_NONEMPTY.fieldOf("right").forGetter(r -> r.right),
                ExtraCodecs.POSITIVE_INT.optionalFieldOf("right_count", 1).forGetter(r -> r.rightCount),
                ItemStack.STRICT_CODEC.fieldOf("result").forGetter(r -> r.result),
                ExtraCodecs.POSITIVE_INT.optionalFieldOf("cost", 1).forGetter(r -> r.cost)
        ).apply(i, AnvilRecipe::new));

        private static final StreamCodec<RegistryFriendlyByteBuf, AnvilRecipe> STREAM_CODEC = StreamCodec.composite(
                Ingredient.CONTENTS_STREAM_CODEC, r -> r.left,
                Ingredient.CONTENTS_STREAM_CODEC, r -> r.right,
                ByteBufCodecs.VAR_INT, r -> r.rightCount,
                ItemStack.STREAM_CODEC, r -> r.result,
                ByteBufCodecs.VAR_INT, r -> r.cost,
                AnvilRecipe::new);

        @Override
        public MapCodec<AnvilRecipe> codec() {
            return CODEC;
        }

        @Override
        public StreamCodec<RegistryFriendlyByteBuf, AnvilRecipe> streamCodec() {
            return STREAM_CODEC;
        }
    }
}
