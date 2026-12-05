//#file-if MENTION and NEOFORGE
package com.eeeeeeruki.minecrafttweak.mention.network;

import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

/** クライアント → サーバー：「いま返信モードかどうか」 */
public record ReplyStatePayload(boolean replying) implements CustomPacketPayload {
    public static final Type<ReplyStatePayload> TYPE =
            new Type<>(ResourceLocation.fromNamespaceAndPath(com.eeeeeeruki.minecrafttweak.MinecraftTweak.MODID, "reply_state"));

    public static final StreamCodec<ByteBuf, ReplyStatePayload> STREAM_CODEC =
            ByteBufCodecs.BOOL.map(ReplyStatePayload::new, ReplyStatePayload::replying);

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
