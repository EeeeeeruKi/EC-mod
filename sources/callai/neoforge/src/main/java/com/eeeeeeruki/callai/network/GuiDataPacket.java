package com.eeeeeeruki.callai.network;

import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

/** サーバー → クライアント：設定画面に出す今の設定（JSON） */
public record GuiDataPacket(String json) implements CustomPacketPayload {
    public static final Type<GuiDataPacket> TYPE =
            new Type<>(ResourceLocation.fromNamespaceAndPath("callai", "gui_data"));
    public static final StreamCodec<ByteBuf, GuiDataPacket> STREAM_CODEC =
            ByteBufCodecs.stringUtf8(262144).map(GuiDataPacket::new, GuiDataPacket::json);

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
