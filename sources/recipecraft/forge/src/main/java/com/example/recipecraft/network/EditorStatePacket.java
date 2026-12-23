package com.example.recipecraft.network;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

/** クライアント → サーバー。レシピエディタを開いた/閉じたことの通知。古い版のクライアントが送ってくるので、受け取るだけで何もしない（消すと古い版と通信がずれる）。 */
public record EditorStatePacket(boolean open) {
    public static void encode(EditorStatePacket packet, FriendlyByteBuf buf) {
        buf.writeBoolean(packet.open);
    }

    public static EditorStatePacket decode(FriendlyByteBuf buf) {
        return new EditorStatePacket(buf.readBoolean());
    }

    public static void handle(EditorStatePacket packet, Supplier<NetworkEvent.Context> ctx) {
        ctx.get().setPacketHandled(true);
    }
}
