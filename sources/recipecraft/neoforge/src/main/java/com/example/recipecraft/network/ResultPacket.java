package com.example.recipecraft.network;

import com.example.recipecraft.RecipeCraft;
import com.example.recipecraft.client.ClientPacketHandler;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.neoforge.network.handling.IPayloadContext;

/** サーバー → クライアント。ActionPacket の結果。 */
public record ResultPacket(ActionPacket.Action action, ResourceLocation id, boolean ok,
                           String messageKey, String detail, String json) implements CustomPacketPayload {
    public static final Type<ResultPacket> TYPE =
            new Type<>(ResourceLocation.fromNamespaceAndPath(RecipeCraft.MODID, "result"));

    private static final int MAX_CHARS = 262144;

    public static final StreamCodec<RegistryFriendlyByteBuf, ResultPacket> STREAM_CODEC = new StreamCodec<>() {
        @Override
        public ResultPacket decode(RegistryFriendlyByteBuf buf) {
            return new ResultPacket(
                    buf.readEnum(ActionPacket.Action.class),
                    buf.readResourceLocation(),
                    buf.readBoolean(),
                    buf.readUtf(256),
                    buf.readUtf(2048),
                    buf.readUtf(MAX_CHARS));
        }

        @Override
        public void encode(RegistryFriendlyByteBuf buf, ResultPacket packet) {
            buf.writeEnum(packet.action);
            buf.writeResourceLocation(packet.id);
            buf.writeBoolean(packet.ok);
            buf.writeUtf(packet.messageKey, 256);
            buf.writeUtf(packet.detail, 2048);
            buf.writeUtf(packet.json, MAX_CHARS);
        }
    };

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }

    /** クライアントで実行される（メインスレッド）。 */
    public static void handle(ResultPacket packet, IPayloadContext context) {
        ClientPacketHandler.handle(packet);
    }
}
