package com.eeeeeeruki.callai.network;

import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

/** クライアント → サーバー：設定画面の操作（JSON） */
public record GuiActionPacket(String json) implements CustomPacketPayload {
    public static final Type<GuiActionPacket> TYPE =
            new Type<>(ResourceLocation.fromNamespaceAndPath("callai", "gui_action"));
    public static final StreamCodec<ByteBuf, GuiActionPacket> STREAM_CODEC =
            ByteBufCodecs.stringUtf8(32767).map(GuiActionPacket::new, GuiActionPacket::json);

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
