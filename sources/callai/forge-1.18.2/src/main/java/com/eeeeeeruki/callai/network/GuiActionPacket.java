package com.eeeeeeruki.callai.network;

import com.eeeeeeruki.callai.GuiData;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

/** クライアント → サーバー：設定画面の操作（JSON） */
public record GuiActionPacket(String json) {
    public static void encode(GuiActionPacket p, FriendlyByteBuf buf) {
        buf.writeUtf(p.json(), 32767);
    }

    public static GuiActionPacket decode(FriendlyByteBuf buf) {
        return new GuiActionPacket(buf.readUtf(32767));
    }

    public static void handle(GuiActionPacket p, Supplier<NetworkEvent.Context> ctx) {
        ctx.get().enqueueWork(() -> {
            ServerPlayer sender = ctx.get().getSender();
            if (sender != null) GuiData.onAction(sender, p.json());
        });
        ctx.get().setPacketHandled(true);
    }
}
