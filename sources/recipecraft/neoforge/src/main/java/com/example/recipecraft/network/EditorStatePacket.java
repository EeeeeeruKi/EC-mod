package com.example.recipecraft.network;

import com.example.recipecraft.RecipeCraft;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.neoforge.network.handling.IPayloadContext;

/** クライアント → サーバー。レシピエディタを開いた/閉じたことの通知。古い版のクライアントが送ってくるので、受け取るだけで何もしない（消すと古い版と通信がずれる）。 */
public record EditorStatePacket(boolean open) implements CustomPacketPayload {
    public static final Type<EditorStatePacket> TYPE =
            new Type<>(ResourceLocation.fromNamespaceAndPath(RecipeCraft.MODID, "editor_state"));

    public static final StreamCodec<RegistryFriendlyByteBuf, EditorStatePacket> STREAM_CODEC = new StreamCodec<>() {
        @Override
        public EditorStatePacket decode(RegistryFriendlyByteBuf buf) {
            return new EditorStatePacket(buf.readBoolean());
        }

        @Override
        public void encode(RegistryFriendlyByteBuf buf, EditorStatePacket packet) {
            buf.writeBoolean(packet.open);
        }
    };

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }

    public static void handle(EditorStatePacket packet, IPayloadContext context) {
        // 何もしない
    }
}
