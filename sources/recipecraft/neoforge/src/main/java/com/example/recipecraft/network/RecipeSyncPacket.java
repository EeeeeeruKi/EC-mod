package com.example.recipecraft.network;

import com.example.recipecraft.RecipeCraft;
import com.example.recipecraft.client.sync.ClientRecipeSync;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.crafting.RecipeHolder;
import net.neoforged.neoforge.network.handling.IPayloadContext;

import java.util.List;

/**
 * サーバー → クライアント。変更のあったレシピだけを送る。
 * <p>
 * {@code ids} の古いレシピを取り除き、{@code added} を追加する（削除されたレシピは ids にだけ入る）。
 * タグは送らないので、JEI/EMI の全体再読み込みは起きない。
 */
public record RecipeSyncPacket(List<ResourceLocation> ids, List<RecipeHolder<?>> added)
        implements CustomPacketPayload {
    public static final Type<RecipeSyncPacket> TYPE =
            new Type<>(ResourceLocation.fromNamespaceAndPath(RecipeCraft.MODID, "recipe_sync"));

    public static final StreamCodec<RegistryFriendlyByteBuf, RecipeSyncPacket> STREAM_CODEC = StreamCodec.composite(
            ResourceLocation.STREAM_CODEC.apply(ByteBufCodecs.list()), RecipeSyncPacket::ids,
            RecipeHolder.STREAM_CODEC.apply(ByteBufCodecs.list()), RecipeSyncPacket::added,
            RecipeSyncPacket::new);

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }

    /** クライアントで実行される（メインスレッド）。 */
    public static void handle(RecipeSyncPacket packet, IPayloadContext context) {
        ClientRecipeSync.handle(packet);
    }
}
