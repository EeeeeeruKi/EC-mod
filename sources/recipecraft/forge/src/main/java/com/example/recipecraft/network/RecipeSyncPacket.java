package com.example.recipecraft.network;

import com.example.recipecraft.client.sync.ClientRecipeSync;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.crafting.Recipe;
import net.minecraft.world.item.crafting.RecipeSerializer;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.network.NetworkEvent;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Supplier;

/**
 * サーバー → クライアント。変更のあったレシピだけを送る。
 * <p>
 * {@code ids} の古いレシピを取り除き、{@code added} を追加する（削除されたレシピは ids にだけ入る）。
 * タグは送らないので、JEI/EMI の全体再読み込みは起きない。
 */
public record RecipeSyncPacket(List<ResourceLocation> ids, List<Recipe<?>> added) {

    @SuppressWarnings({"unchecked", "rawtypes"})
    public static void encode(RecipeSyncPacket packet, FriendlyByteBuf buf) {
        buf.writeVarInt(packet.ids.size());
        for (ResourceLocation id : packet.ids) {
            buf.writeResourceLocation(id);
        }
        buf.writeVarInt(packet.added.size());
        for (Recipe<?> recipe : packet.added) {
            RecipeSerializer serializer = recipe.getSerializer();
            buf.writeResourceLocation(BuiltInRegistries.RECIPE_SERIALIZER.getKey(serializer));
            buf.writeResourceLocation(recipe.getId());
            serializer.toNetwork(buf, recipe);
        }
    }

    public static RecipeSyncPacket decode(FriendlyByteBuf buf) {
        int idCount = buf.readVarInt();
        List<ResourceLocation> ids = new ArrayList<>(idCount);
        for (int i = 0; i < idCount; i++) {
            ids.add(buf.readResourceLocation());
        }
        int count = buf.readVarInt();
        List<Recipe<?>> added = new ArrayList<>(count);
        for (int i = 0; i < count; i++) {
            ResourceLocation serializerId = buf.readResourceLocation();
            ResourceLocation recipeId = buf.readResourceLocation();
            RecipeSerializer<?> serializer = BuiltInRegistries.RECIPE_SERIALIZER.getOptional(serializerId)
                    .orElseThrow(() -> new IllegalArgumentException("Unknown recipe serializer: " + serializerId));
            added.add(serializer.fromNetwork(recipeId, buf));
        }
        return new RecipeSyncPacket(ids, added);
    }

    public static void handle(RecipeSyncPacket packet, Supplier<NetworkEvent.Context> ctx) {
        NetworkEvent.Context context = ctx.get();
        context.enqueueWork(() ->
                DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> () -> ClientRecipeSync.handle(packet)));
        context.setPacketHandled(true);
    }
}
