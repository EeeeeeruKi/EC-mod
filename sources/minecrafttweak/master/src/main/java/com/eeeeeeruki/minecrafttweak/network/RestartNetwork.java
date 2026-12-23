//#file-if RESTART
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

/**
 * 再起動の予告の通信（サーバー → プレイヤー）。なくてもいい通信（optional）。
 * seconds が 1 以上: あと何秒で再起動か。0: いまから再起動（このあと切れたら入りなおす）。-1: 取りやめ。
 */
public final class RestartNetwork {
    private static boolean registered;

    private RestartNetwork() {
    }

    public record Notice(int seconds) implements CustomPacketPayload {
        public static final Type<Notice> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(MinecraftTweak.MODID, "restart_notice"));
        public static final StreamCodec<FriendlyByteBuf, Notice> CODEC = StreamCodec.of(
                (buf, p) -> buf.writeVarInt(p.seconds + 1),
                buf -> new Notice(buf.readVarInt() - 1));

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
                .playToClient(Notice.TYPE, Notice.CODEC, (p, ctx) -> ClientHook.onNotice(p.seconds())));
    }

    /** このプレイヤーに予告を送れるか（twEEk が入っているか）。 */
    public static boolean canSend(ServerPlayer player) {
        return player.connection.hasChannel(Notice.TYPE);
    }

    public static void send(ServerPlayer player, int seconds) {
        PacketDistributor.sendToPlayer(player, new Notice(seconds));
    }

    private static final class ClientHook {
        static void onNotice(int seconds) {
            com.eeeeeeruki.minecrafttweak.client.restart.RestartClient.onNotice(seconds);
        }
    }
}
