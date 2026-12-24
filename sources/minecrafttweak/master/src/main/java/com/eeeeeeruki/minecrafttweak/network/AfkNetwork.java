//#file-if AFK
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

import java.util.UUID;

/** AFKモードの通信。どれも「なくてもいい通信」（optional）。 */
public final class AfkNetwork {
    public static final int OFF = 0;
    public static final int STANDBY = 1;
    public static final int AWAY = 2;
    private static boolean registered;

    private AfkNetwork() {
    }

    /** サーバー → 全員: だれがどの状態か。elapsed は始めてからの tick、total は待機の長さ（tick）。 */
    public record State(UUID player, int state, int elapsed, int total, int opacity) implements CustomPacketPayload {
        public static final Type<State> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(MinecraftTweak.MODID, "afk_state"));
        public static final StreamCodec<FriendlyByteBuf, State> CODEC = StreamCodec.of((buf, p) -> {
            buf.writeUUID(p.player);
            buf.writeVarInt(p.state);
            buf.writeVarInt(p.elapsed);
            buf.writeVarInt(p.total);
            buf.writeVarInt(p.opacity);
        }, buf -> new State(buf.readUUID(), buf.readVarInt(), buf.readVarInt(), buf.readVarInt(), buf.readVarInt()));

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }

    /** プレイヤー → サーバー: 始める（true）か、復帰する（false）。 */
    public record Request(boolean start) implements CustomPacketPayload {
        public static final Type<Request> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(MinecraftTweak.MODID, "afk_request"));
        public static final StreamCodec<FriendlyByteBuf, Request> CODEC = StreamCodec.of(
                (buf, p) -> buf.writeBoolean(p.start), buf -> new Request(buf.readBoolean()));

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
                .playToClient(State.TYPE, State.CODEC, (p, ctx) -> ClientHook.onState(p))
                .playToServer(Request.TYPE, Request.CODEC, (p, ctx) -> {
                    if (ctx.player() instanceof ServerPlayer player) {
                        com.eeeeeeruki.minecrafttweak.server.afk.AfkManager.request(player, p.start());
                    }
                }));
    }

    public static boolean canSend(ServerPlayer player) {
        return player.connection != null && player.connection.hasChannel(State.TYPE);
    }

    public static void send(ServerPlayer player, State state) {
        if (canSend(player)) {
            PacketDistributor.sendToPlayer(player, state);
        }
    }

    private static final class ClientHook {
        static void onState(State state) {
            com.eeeeeeruki.minecrafttweak.client.afk.AfkClient.onState(state);
        }
    }
}
