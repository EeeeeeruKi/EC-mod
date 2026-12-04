package com.eeeeeeruki.minecrafttweak.network;

import com.eeeeeeruki.minecrafttweak.MinecraftTweak;
import com.eeeeeeruki.minecrafttweak.server.LongChatServer;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import com.eeeeeeruki.minecrafttweak.platform.IEventBus;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;

/** 長いチャット・コマンドを送る通信（サーバーにこのmodがなくても入れるよう、なくてもいい通信）。 */
public final class LongChatNetwork {
    public static final int MAX = 8000;
    private static boolean registered;

    private LongChatNetwork() {
    }

    /** 長いチャットかコマンド（プレイヤー → サーバー）。 */
    public record Message(boolean command, String text) implements CustomPacketPayload {
        public static final Type<Message> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(MinecraftTweak.MODID, "long_chat"));
        public static final StreamCodec<FriendlyByteBuf, Message> CODEC = StreamCodec.of(
                (buf, p) -> {
                    buf.writeBoolean(p.command);
                    buf.writeUtf(p.text, MAX);
                },
                buf -> new Message(buf.readBoolean(), buf.readUtf(MAX)));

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
        PayloadTypeRegistry.playC2S().register(Message.TYPE, Message.CODEC);
        ServerPlayNetworking.registerGlobalReceiver(Message.TYPE, (p, ctx) -> {
            ServerPlayer player = ctx.player();
            player.level().getServer().execute(() -> LongChatServer.onMessage(player, p.command(), p.text()));
        });
        ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> LongChatServer.onLogout(handler.getPlayer().getUUID()));
    }

    public static void send(boolean command, String text) {
        ClientHook.send(new Message(command, text));
    }

    private static final class ClientHook {
        static void send(Message m) {
            net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking.send(m);
        }
    }
}
