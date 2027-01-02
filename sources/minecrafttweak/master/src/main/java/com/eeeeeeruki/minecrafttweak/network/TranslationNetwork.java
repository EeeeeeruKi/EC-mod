//#file-if TEXTRA
package com.eeeeeeruki.minecrafttweak.network;

import com.eeeeeeruki.minecrafttweak.MinecraftTweak;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;

import java.util.function.BiConsumer;

/** サーバーで翻訳した日本語をクライアントに送る通信（なくてもいい通信）。 */
public final class TranslationNetwork {
    private static final int MAX = 1 << 20;
    private static boolean registered;
    /** クライアントで受け取る側（専用サーバーでは null のまま）。 */
    public static BiConsumer<Boolean, byte[]> client;

    private TranslationNetwork() {
    }

    /** active: サーバーが翻訳しているか。data: gzip した JSON（名前空間 → キー → 訳）。 */
    public record Lang(boolean active, byte[] data) implements CustomPacketPayload {
        public static final Type<Lang> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(MinecraftTweak.MODID, "server_lang"));
        public static final StreamCodec<FriendlyByteBuf, Lang> CODEC = StreamCodec.of(
                (buf, p) -> {
                    buf.writeBoolean(p.active);
                    buf.writeByteArray(p.data);
                },
                buf -> new Lang(buf.readBoolean(), buf.readByteArray(MAX)));

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }

    public static void register(IEventBus modBus) {
        if (registered) {
            return;
        }
        registered = true;
        modBus.addListener((RegisterPayloadHandlersEvent e) -> e.registrar("1").optional()
                .playToClient(Lang.TYPE, Lang.CODEC, (p, ctx) -> {
                    if (client != null) {
                        client.accept(p.active(), p.data());
                    }
                }));
    }

    public static void send(ServerPlayer player, boolean active, byte[] data) {
        if (player.connection.hasChannel(Lang.TYPE)) {
            PacketDistributor.sendToPlayer(player, new Lang(active, data));
        }
    }
}
