package com.example.recipecraft.network;

import com.example.recipecraft.client.RecipeMarks;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.network.NetworkEvent;
import net.minecraftforge.network.PacketDistributor;

import java.util.List;
import java.util.function.Supplier;

/**
 * サーバー → クライアント。RecipeCrafter で変えたレシピのID（JEI / EMI に「RecipeCrafterによるレシピ」と出すため）。
 * 別のチャンネルで送るので、これを知らない古い版ともそのまま接続できる（通信番号も変わらない）。
 */
public record MarksPacket(boolean clear, List<ResourceLocation> on, List<ResourceLocation> off) {
    public static void encode(MarksPacket packet, FriendlyByteBuf buf) {
        buf.writeBoolean(packet.clear);
        buf.writeCollection(packet.on, FriendlyByteBuf::writeResourceLocation);
        buf.writeCollection(packet.off, FriendlyByteBuf::writeResourceLocation);
    }

    public static MarksPacket decode(FriendlyByteBuf buf) {
        return new MarksPacket(buf.readBoolean(), buf.readList(FriendlyByteBuf::readResourceLocation),
                buf.readList(FriendlyByteBuf::readResourceLocation));
    }

    /** 相手がこのパケットを知っているか（＝26.12.24 以降の版か）。 */
    public static boolean supported(ServerPlayer player) {
        return player.connection != null && player.connection.connection.channel() != null // 偽プレイヤーには通信が無い
                && NetworkHandler.MARKS.isRemotePresent(player.connection.connection);
    }

    public static void send(ServerPlayer player, MarksPacket packet) {
        if (supported(player)) {
            NetworkHandler.MARKS.send(PacketDistributor.PLAYER.with(() -> player), packet);
        }
    }

    public static void handle(MarksPacket packet, Supplier<NetworkEvent.Context> ctx) {
        NetworkEvent.Context context = ctx.get();
        context.enqueueWork(() -> DistExecutor.unsafeRunWhenOn(Dist.CLIENT,
                () -> () -> RecipeMarks.update(packet.clear, packet.on, packet.off)));
        context.setPacketHandled(true);
    }
}
