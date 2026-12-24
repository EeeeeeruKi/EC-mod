package com.example.recipecraft.network;

import com.example.recipecraft.RecipeCraft;
import com.example.recipecraft.client.RecipeMarks;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.handling.IPayloadContext;

import java.util.List;

/**
 * サーバー → クライアント。RecipeCrafter で変えたレシピのID（JEI / EMI に「RecipeCrafterによるレシピ」と出すため）。
 * 無くてもよい（optional）パケットなので、これを知らない古い版ともそのまま接続できる。
 */
public record MarksPacket(boolean clear, List<ResourceLocation> on, List<ResourceLocation> off) implements CustomPacketPayload {
    public static final Type<MarksPacket> TYPE =
            new Type<>(ResourceLocation.fromNamespaceAndPath(RecipeCraft.MODID, "marks"));

    public static final StreamCodec<RegistryFriendlyByteBuf, MarksPacket> STREAM_CODEC = StreamCodec.composite(
            ByteBufCodecs.BOOL, MarksPacket::clear,
            ResourceLocation.STREAM_CODEC.apply(ByteBufCodecs.list()), MarksPacket::on,
            ResourceLocation.STREAM_CODEC.apply(ByteBufCodecs.list()), MarksPacket::off,
            MarksPacket::new);

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }

    /** 相手がこのパケットを知っているか（＝26.12.24 以降の版か）。 */
    public static boolean supported(ServerPlayer player) {
        return player.connection != null && player.connection.getConnection().channel() != null // 偽プレイヤーには通信が無い
                && player.connection.hasChannel(TYPE);
    }

    public static void send(ServerPlayer player, MarksPacket packet) {
        if (supported(player)) {
            PacketDistributor.sendToPlayer(player, packet);
        }
    }

    public static void handle(MarksPacket packet, IPayloadContext context) {
        context.enqueueWork(() -> RecipeMarks.update(packet.clear, packet.on, packet.off));
    }
}
