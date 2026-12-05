//#file-if MENTION and NEOFORGE
package com.eeeeeeruki.minecrafttweak.mention.network;

import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

/** サーバー → クライアント：「AI（name）がいま考え中／返信中／なにもしていない」 */
public record AiStatusPayload(String name, int state) implements CustomPacketPayload {
    public static final Type<AiStatusPayload> TYPE =
            new Type<>(ResourceLocation.fromNamespaceAndPath(com.eeeeeeruki.minecrafttweak.MinecraftTweak.MODID, "ai_status"));

    public static final StreamCodec<ByteBuf, AiStatusPayload> STREAM_CODEC = StreamCodec.composite(
            ByteBufCodecs.STRING_UTF8, AiStatusPayload::name,
            ByteBufCodecs.VAR_INT, AiStatusPayload::state,
            AiStatusPayload::new);

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
