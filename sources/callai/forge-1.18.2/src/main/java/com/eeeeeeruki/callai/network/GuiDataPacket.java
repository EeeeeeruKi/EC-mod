package com.eeeeeeruki.callai.network;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.loading.FMLEnvironment;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

/** サーバー → クライアント：設定画面に出す今の設定（JSON） */
public record GuiDataPacket(String json) {
    public static void encode(GuiDataPacket p, FriendlyByteBuf buf) {
        buf.writeUtf(p.json(), 262144);
    }

    public static GuiDataPacket decode(FriendlyByteBuf buf) {
        return new GuiDataPacket(buf.readUtf(262144));
    }

    public static void handle(GuiDataPacket p, Supplier<NetworkEvent.Context> ctx) {
        ctx.get().enqueueWork(() -> {
            if (FMLEnvironment.dist == Dist.CLIENT) {
                com.eeeeeeruki.callai.client.ClientGui.onData(p.json());
            }
        });
        ctx.get().setPacketHandled(true);
    }
}
