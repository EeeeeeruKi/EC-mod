package com.example.recipecraft.network;

import com.example.recipecraft.client.ClientPacketHandler;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

/** サーバー → クライアント。ActionPacket の結果。 */
public record ResultPacket(ActionPacket.Action action, ResourceLocation id, boolean ok,
                           String messageKey, String detail, String json) {
    private static final int MAX_CHARS = 262144;

    public static void encode(ResultPacket packet, FriendlyByteBuf buf) {
        buf.writeEnum(packet.action);
        buf.writeResourceLocation(packet.id);
        buf.writeBoolean(packet.ok);
        buf.writeUtf(packet.messageKey, 256);
        buf.writeUtf(packet.detail, 2048);
        buf.writeUtf(packet.json, MAX_CHARS);
    }

    public static ResultPacket decode(FriendlyByteBuf buf) {
        return new ResultPacket(
                buf.readEnum(ActionPacket.Action.class),
                buf.readResourceLocation(),
                buf.readBoolean(),
                buf.readUtf(256),
                buf.readUtf(2048),
                buf.readUtf(MAX_CHARS));
    }

    public static void handle(ResultPacket packet, Supplier<NetworkEvent.Context> ctx) {
        NetworkEvent.Context context = ctx.get();
        context.enqueueWork(() ->
                DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> () -> ClientPacketHandler.handle(packet)));
        context.setPacketHandled(true);
    }
}
